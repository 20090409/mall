"""Real HTTP concurrency acceptance, restricted to a labelled, separate test database.

Never targets port 8088. No test data is deleted. Reports contain no credentials.
This runs HTTP virtual users, not WeChat GUI instances or real WeChat payments.
"""
from __future__ import annotations

import argparse
from collections import Counter, defaultdict
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime, timezone
from decimal import Decimal
import hashlib
import json
import math
import os
from pathlib import Path
import platform
import random
import re
import secrets
import sys
import threading
import time
from urllib.parse import quote, urlparse

import pymysql
import requests
from requests.adapters import HTTPAdapter

ROOT = Path(__file__).resolve().parents[1]
READ_ENDPOINTS = {"schools", "products", "search", "product_detail", "bundles", "settings",
                  "cart_read", "addresses", "orders", "order_detail"}
WRITE_ENDPOINTS = {"cart_add", "cart_edit", "order_create", "order_retry", "mock_pay", "payment_retry"}


def properties(path):
    result = {}
    for line in Path(path).read_text(encoding="utf-8-sig").splitlines():
        if "=" in line and not line.lstrip().startswith(("#", "!")):
            key, value = line.split("=", 1)
            result[key.strip()] = value.strip()
    return result


def percentile(values, q):
    """Nearest-rank percentile; all request observations, including failures."""
    if not values:
        return None
    ordered = sorted(values)
    return round(ordered[max(0, math.ceil(len(ordered) * q) - 1)], 2)


def summarize(rows, duration=None):
    if not rows:
        return {"requests": 0, "successes": 0, "errors": 0, "rateLimited": 0}
    elapsed = duration if duration is not None else max(r["ended"] for r in rows) - min(r["started"] for r in rows)
    latencies = [r["ms"] for r in rows]
    errors = sum(not r["ok"] for r in rows)
    return {"requests": len(rows), "successes": len(rows)-errors, "errors": errors,
            "errorRatePercent": round(100*errors/len(rows), 4),
            "rateLimited": sum(r["status"] == 429 for r in rows),
            "p50Ms": percentile(latencies, .50), "p95Ms": percentile(latencies, .95),
            "p99Ms": percentile(latencies, .99), "maxMs": round(max(latencies), 2),
            "durationSeconds": round(elapsed, 3),
            "requestsPerSecond": round(len(rows)/elapsed, 2) if elapsed else 0,
            "httpStatuses": dict(Counter(str(r["status"]) for r in rows)),
            "responseBytes": sum(r["bytes"] for r in rows)}


class RequestFailed(RuntimeError):
    pass


class Recorder:
    def __init__(self):
        self.rows = []
        self.lock = threading.Lock()

    def add(self, row):
        with self.lock:
            self.rows.append(row)

    def report(self):
        phases = defaultdict(list)
        for row in self.rows:
            phases[row["phase"]].append(row)
        output = {}
        for name, rows in phases.items():
            grouped = defaultdict(list)
            for row in rows:
                grouped[row["endpoint"]].append(row)
            output[name] = {**summarize(rows),
                            "endpoints": {key: summarize(values) for key, values in sorted(grouped.items())}}
        return output


class Client:
    def __init__(self, runner, index):
        self.runner = runner
        self.index = index
        self.session = requests.Session()
        self.session.trust_env = False
        # One outstanding HTTP request per virtual user; no automatic retries.
        self.session.mount("http://", HTTPAdapter(pool_connections=1, pool_maxsize=1, max_retries=0))
        self.session.mount("https://", HTTPAdapter(pool_connections=1, pool_maxsize=1, max_retries=0))
        self.token = None
        self.user_id = None
        self.device_id = "load-" + runner.run_key + "-device-" + str(index).zfill(3)
        self.username = "lt_" + runner.run_key[:20] + "_" + str(index).zfill(3)
        self.password = secrets.token_urlsafe(20)
        self.address_id = None
        self.orders = []
        self.cycles = 0
        self.failures = []
        self.random = random.Random(index + 98137)

    def request(self, method, path, phase, endpoint, body=None, expected_denial=False):
        started = time.perf_counter()
        status, business_code, count, message, data = 0, None, 0, "", None
        try:
            response = self.session.request(method, self.runner.args.base_url + path, json=body,
                                            headers={"Authorization": "Bearer " + self.token} if self.token else {},
                                            timeout=(10, self.runner.args.timeout))
            status, count = response.status_code, len(response.content)
            value = response.json()
            business_code = value.get("code")
            message = str(value.get("msg") or "")[:180]
            data = value.get("data")
            accepted = response.ok and business_code == 1
            denied = (status in (400, 401, 403, 404) or (status == 200 and business_code == 0)) and not accepted
            ok = denied if expected_denial else accepted
        except (requests.RequestException, ValueError, AttributeError) as exc:
            ok = False
            # Exception repr may include request bodies; only record its safe type.
            message = type(exc).__name__
        ended = time.perf_counter()
        self.runner.recorder.add({"phase": phase, "endpoint": endpoint, "method": method,
                                  "path": path, "userIndex": self.index, "started": started, "ended": ended,
                                  "ms": (ended-started)*1000, "status": status, "code": business_code,
                                  "ok": ok, "expectedDenial": expected_denial, "bytes": count, "message": message})
        if not ok:
            raise RequestFailed(f"{phase}/{endpoint}: HTTP {status}, code {business_code}, {message}")
        return data

    def login(self, phase, standard=False):
        if standard:
            path = "/api/user/auth/login"
            body = {"username": self.username, "password": self.password}
        else:
            path = "/api/user/auth/dev-login"
            body = {"deviceId": self.device_id, "nickname": "并发压测用户" + str(self.index)}
        data = self.request("POST", path, phase, "password_login" if standard else "dev_login", body)
        previous = self.user_id
        self.token, self.user_id = data["token"], data["user"]["id"]
        if previous and previous != self.user_id:
            raise AssertionError("Repeated login returned a different user identity")
        return self.user_id

    def think(self):
        time.sleep(self.random.uniform(self.runner.args.think_min_ms, self.runner.args.think_max_ms)/1000)

    def step(self, method, path, endpoint, body=None):
        result = self.request(method, path, "steady", endpoint, body)
        self.think()
        return result


class Runner:
    def __init__(self, args):
        self.args = args
        self.recorder = Recorder()
        self.run_key = datetime.now().strftime("%m%d%H%M%S") + secrets.token_hex(3)
        self.clients = [Client(self, i) for i in range(args.users)]
        self.password_clients = [Client(self, i+args.users) for i in range(args.users)]
        self.checks, self.failures, self.phase_notes = [], [], {}
        self.db_options, self.db_name, self.server_properties = None, None, None
        self.before = None
        self.product, self.sku, self.bundle = None, None, None
        self.started = datetime.now(timezone.utc).isoformat()
        self.steady_wall = None

    def check(self, name, condition, detail=None):
        self.checks.append({"name": name, "pass": bool(condition), "detail": detail})
        print(("PASS " if condition else "FAIL ") + name, flush=True)
        if not condition:
            self.failures.append(name)

    def connect(self):
        return pymysql.connect(**self.db_options, cursorclass=pymysql.cursors.DictCursor,
                               autocommit=False, read_timeout=30, write_timeout=30)

    def read_sql(self, sql, params=None):
        with self.connect() as conn:
            with conn.cursor() as cursor:
                cursor.execute("SET TRANSACTION READ ONLY")
                cursor.execute("START TRANSACTION READ ONLY")
                cursor.execute(sql, params)
                rows = cursor.fetchall()
                conn.rollback()
                return rows

    def guard(self):
        parsed = urlparse(self.args.base_url)
        if parsed.scheme not in ("http", "https") or parsed.hostname not in ("127.0.0.1", "localhost", "::1"):
            raise ValueError("Only a separate loopback test server is allowed")
        if parsed.port in (None, 8088) or parsed.path not in ("", "/") or parsed.username or parsed.password:
            raise ValueError("An explicit non-8088 test port is mandatory; no URL credentials or path")
        values = properties(self.args.server_properties)
        db = urlparse(values.get("spring.datasource.url", "").removeprefix("jdbc:"))
        database = db.path.lstrip("/")
        if db.scheme != "mysql" or not re.fullmatch(r"xiaofu_mall_loadtest_[A-Za-z0-9_]+", database):
            raise ValueError("Test JDBC database must be named xiaofu_mall_loadtest_<suffix>")
        if db.hostname not in ("localhost", "127.0.0.1", "::1"):
            raise ValueError("Only local isolated MySQL test databases are permitted")
        if values.get("xiaofu.load-test-run-id") != self.args.expected_run_id:
            raise ValueError("Private server-properties test run marker mismatch")
        self.server_properties, self.db_name = values, database
        self.db_options = {"host": db.hostname, "port": db.port or 3306, "database": database,
                           "user": values["spring.datasource.username"], "password": values["spring.datasource.password"],
                           "charset": "utf8mb4", "connect_timeout": 10}
        probe = Client(self, -1)
        health = probe.request("GET", "/api/health", "preparation", "health")
        if health.get("loadTest") is not True or health.get("loadTestRunId") != self.args.expected_run_id:
            raise ValueError("Target API has no exact matching explicit load-test identity")
        if health.get("paymentMode") != "MOCK":
            raise ValueError("Only explicit MOCK payment mode is allowed")
        self.read_sql("SELECT id FROM school WHERE id=%s", (self.args.expected_school_id,))
        self.check("Separate non-8088 API and marked isolated MySQL database", True,
                   {"database": database, "baseUrl": self.args.base_url, "runId": self.args.expected_run_id})
        self.before = self.snapshot_catalog()
        products = probe.request("GET", self.products_url(), "preparation", "products")
        if self.args.product_id:
            products = [p for p in products if p["id"] == self.args.product_id]
        self.product = next((p for p in products if any(s.get("enabled") and s["stockStatus"] != "缺货" for s in p["skus"])), None)
        if not self.product:
            raise ValueError("No published enabled in-stock product exists in the isolated school")
        self.sku = next(s for s in self.product["skus"] if s.get("enabled") and s["stockStatus"] != "缺货")
        self.check("One hot product is shared by all virtual users", True,
                   {"schoolId": self.args.expected_school_id, "productId": self.product["id"],
                    "skuId": self.sku["id"], "size": self.sku["size"], "price": self.sku["price"]})

    def products_url(self):
        return "/api/public/products?schoolId=" + quote(self.args.expected_school_id)

    def snapshot_catalog(self):
        products = self.read_sql("SELECT * FROM product ORDER BY id")
        skus = self.read_sql("SELECT * FROM sku ORDER BY id")
        schools = self.read_sql("SELECT * FROM school ORDER BY id")
        bundles = self.read_sql("SELECT * FROM uniform_bundle ORDER BY id")
        canonical = json.dumps({"products": products, "skus": skus, "schools": schools, "bundles": bundles},
                               ensure_ascii=False, sort_keys=True, default=str)
        return {"sha256": hashlib.sha256(canonical.encode()).hexdigest(), "products": len(products),
                "schools": len(schools), "bundles": len(bundles),
                "skus": len(skus), "stockStatuses": {s["id"]: s["stock_status"] for s in skus}}

    def burst(self, clients, phase, standard=False, sentinels=0):
        print(f"START {phase}: {len(clients)} synchronized clients, {sentinels} additional browse probes", flush=True)
        barrier = threading.Barrier(len(clients)+sentinels+1)
        stop = threading.Event()
        result = []

        def login(client):
            barrier.wait(timeout=60)
            try:
                return client.login(phase, standard)
            except Exception as exc:
                client.failures.append(str(exc))
                return None

        def sentinel(index):
            client = Client(self, -1000-index)
            barrier.wait(timeout=60)
            while not stop.is_set():
                try:
                    client.request("GET", self.products_url(), "password_browse_sentinel", "products")
                except RequestFailed:
                    pass
                stop.wait(self.args.think_min_ms/1000)

        start = time.perf_counter()
        with ThreadPoolExecutor(max_workers=len(clients)+sentinels) as pool:
            futures = [pool.submit(login, client) for client in clients]
            probes = [pool.submit(sentinel, i) for i in range(sentinels)]
            barrier.wait(timeout=60)
            released = time.perf_counter()
            for future in as_completed(futures):
                result.append(future.result())
            stop.set()
            for future in probes:
                future.result()
        self.phase_notes[phase] = {"virtualUsers": len(clients), "barrier": True,
                                   "additionalBrowseProbes": sentinels,
                                   "wallSeconds": round(time.perf_counter()-released, 3),
                                   "threadStartupSeconds": round(released-start, 3),
                                   "successfulDistinctUsers": len(set(x for x in result if x))}
        self.check(phase + ": every distinct client logged in successfully", len(result) == len(clients) and
                   all(result) and len(set(result)) == len(clients), self.phase_notes[phase])

    def prepare_password_accounts(self):
        print("PREPARE standard password accounts (BCrypt registration, excluded from measured login burst)", flush=True)
        def register(client):
            data = client.request("POST", "/api/user/auth/register", "preparation", "register",
                                  {"username": client.username, "password": client.password,
                                   "nickname": "密码登录压测用户"+str(client.index)})
            client.user_id = data["user"]["id"]
            # Registration token is intentionally discarded; password burst must authenticate.
            return client.user_id
        with ThreadPoolExecutor(max_workers=2) as pool:
            list(pool.map(register, self.password_clients))

    def prepare_addresses(self):
        def add(client):
            data = client.request("POST", "/api/user/addresses", "preparation", "address_create",
                                  {"recipient": "压测用户"+str(client.index), "phone": "13800000000",
                                   "region": "隔离压测地区", "detail": "测试地址，不用于配送", "isDefault": True})
            client.address_id = data["id"]
        with ThreadPoolExecutor(max_workers=min(10, self.args.users)) as pool:
            list(pool.map(add, self.clients))

    def steady(self):
        if not all(client.token for client in self.clients):
            self.check("Steady phase has all authenticated virtual users", False)
            return
        self.prepare_addresses()
        print(f"START steady: {self.args.users} active HTTP users for {self.args.duration}s, "
              f"think {self.args.think_min_ms}-{self.args.think_max_ms}ms after each request", flush=True)
        barrier = threading.Barrier(self.args.users+1)
        window = {}

        def worker(client):
            barrier.wait(timeout=60)
            while time.perf_counter() < window["end"]:
                try:
                    self.cycle(client)
                    client.cycles += 1
                except Exception as exc:
                    client.failures.append(str(exc))
                    # No hidden HTTP retry. Recover the user's own cart before a new flow.
                    try:
                        rows = client.request("GET", "/api/user/cart", "recovery", "cart_read")
                        for row in rows:
                            client.request("DELETE", "/api/user/cart/"+row["id"], "recovery", "cart_delete")
                    except RequestFailed:
                        pass
                    client.think()

        with ThreadPoolExecutor(max_workers=self.args.users) as pool:
            futures = [pool.submit(worker, client) for client in self.clients]
            # Set deadline before releasing all waiting workers.
            start = time.perf_counter()
            window["end"] = start + self.args.duration
            barrier.wait(timeout=60)
            for future in as_completed(futures):
                future.result()
        self.steady_wall = time.perf_counter()-start
        self.phase_notes["steady"] = {"virtualUsers": self.args.users, "plannedActiveSeconds": self.args.duration,
                                      "actualWallSecondsIncludingDrain": round(self.steady_wall, 3),
                                      "thinkTimeMs": [self.args.think_min_ms, self.args.think_max_ms],
                                      "completedCycles": sum(c.cycles for c in self.clients),
                                      "minimumCyclesPerUser": min(c.cycles for c in self.clients),
                                      "maximumCyclesPerUser": max(c.cycles for c in self.clients),
                                      "successfulOrders": sum(len(c.orders) for c in self.clients),
                                      "concurrencyModel": "Closed-loop, one real HTTP request at a time per user; complete in-flight flow after deadline"}
        self.check("Every virtual user completed live business flows", all(c.cycles for c in self.clients), self.phase_notes["steady"])

    def cycle(self, client):
        schools = client.step("GET", "/api/public/schools", "schools")
        assert any(s["id"] == self.args.expected_school_id for s in schools), "Selected school missing"
        products = client.step("GET", self.products_url(), "products")
        assert products and all(p["schoolId"] == self.args.expected_school_id for p in products), "School isolation failed"
        found = client.step("GET", self.products_url()+"&keyword="+quote(self.product["name"][:2]), "search")
        assert any(p["id"] == self.product["id"] for p in found), "Search lost known product"
        detail = client.step("GET", "/api/public/products/"+self.product["id"]+"?schoolId="+quote(self.args.expected_school_id), "product_detail")
        assert detail["id"] == self.product["id"], "Wrong detail product"
        cart = client.step("POST", "/api/user/cart", "cart_add", {"skuId": self.sku["id"], "quantity": 1})
        cart = client.step("PUT", "/api/user/cart/"+cart["id"], "cart_edit", {"quantity": 2, "selected": True})
        rows = client.step("GET", "/api/user/cart", "cart_read")
        assert len(rows) == 1 and rows[0]["id"] == cart["id"] and rows[0]["quantity"] == 2, "Cart owner/quantity mismatch"
        addresses = client.step("GET", "/api/user/addresses", "addresses")
        assert len(addresses) == 1 and addresses[0]["id"] == client.address_id, "Address owner isolation failed"
        body = {"cartItemIds": [cart["id"]], "addressId": client.address_id, "deliveryMethod": "PICKUP",
                "remark": "ISOLATED_LOAD_TEST_"+self.run_key, "idempotencyKey": self.run_key+":"+str(client.index)+":"+str(client.cycles)}
        order = client.step("POST", "/api/user/orders", "order_create", body)
        assert Decimal(str(order["amount"])) == Decimal(str(self.sku["price"]))*2, "Server price mismatch"
        assert order["schoolId"] == self.args.expected_school_id, "Order school isolation failed"
        # Record as soon as the creation succeeded so verification also covers partial failed flows.
        client.orders.append(order["id"])
        retry = client.step("POST", "/api/user/orders", "order_retry", body)
        assert retry["id"] == order["id"], "Duplicate order created for identical idempotency key"
        if self.args.mock_pay:
            pay_body = {"idempotencyKey": "pay:"+self.run_key+":"+order["id"]}
            paid = client.step("POST", "/api/user/orders/"+order["id"]+"/mock-pay", "mock_pay", pay_body)
            retry_paid = client.step("POST", "/api/user/orders/"+order["id"]+"/mock-pay", "payment_retry", pay_body)
            assert paid["status"] == retry_paid["status"] == "PAID", "Payment retry failed"
        orders = client.step("GET", "/api/user/orders", "orders")
        assert set(o["id"] for o in orders) == set(client.orders), "Order list leaked or lost another user's order"
        fetched = client.step("GET", "/api/user/orders/"+order["id"], "order_detail")
        assert fetched["id"] == order["id"] and len(fetched["items"]) == 1 and fetched["items"][0]["quantity"] == 2, "Order snapshot mismatch"

    def verify(self):
        after = self.snapshot_catalog()
        self.check("Catalog metadata and every manual stock state stayed unchanged", self.before["sha256"] == after["sha256"],
                   {"beforeSha256": self.before["sha256"], "afterSha256": after["sha256"], "skuCount": after["skus"]})
        dev_ids = [c.user_id for c in self.clients if c.user_id]
        standard_ids = [c.user_id for c in self.password_clients if c.user_id]
        if standard_ids:
            marks = ",".join(["%s"]*len(standard_ids))
            users = self.read_sql("SELECT id,password_hash FROM app_user WHERE id IN ("+marks+")", standard_ids)
            costs = {row["password_hash"][4:6] for row in users if row["password_hash"].startswith(("$2a$", "$2b$", "$2y$"))}
            self.check("All prepared standard password accounts retain BCrypt cost 11", len(users) == len(standard_ids) and
                       costs == {"11"} and all(row["password_hash"].startswith(("$2a$11$", "$2b$11$", "$2y$11$")) for row in users))
        self.check("Device and password accounts are isolated identities", not(set(dev_ids) & set(standard_ids)))
        expected_orders = {o for c in self.clients for o in c.orders}
        if not dev_ids:
            return
        marks = ",".join(["%s"]*len(dev_ids))
        orders = self.read_sql("SELECT id,user_id,idempotency_key,amount,status FROM mall_order WHERE user_id IN ("+marks+")", dev_ids)
        keys = {(o["user_id"], o["idempotency_key"]) for o in orders}
        self.check("SQL order count matches real acknowledged unique creations; no duplicates", len(orders) == len(expected_orders) == len(keys) and {o["id"] for o in orders} == expected_orders,
                   {"orders": len(orders), "acknowledged": len(expected_orders), "uniqueKeys": len(keys)})
        expected_by_user = {c.user_id: set(c.orders) for c in self.clients}
        self.check("Every order remains owned by its originating virtual user", all(o["id"] in expected_by_user.get(o["user_id"], set()) for o in orders))
        payments = self.read_sql("SELECT pe.order_id,pe.amount FROM payment_event pe JOIN mall_order mo ON mo.id=pe.order_id WHERE mo.user_id IN ("+marks+")", dev_ids)
        self.check("MOCK payment ledger has no duplicate event or unexpected payment", len({p["order_id"] for p in payments}) == len(payments) and
                   (len(payments) == len(orders) if self.args.mock_pay else len(payments) == 0),
                   {"paymentEvents": len(payments), "mockPayEnabled": self.args.mock_pay})
        if self.args.mock_pay:
            self.check("Payment amounts equal server order totals", sum(p["amount"] for p in payments) == sum(o["amount"] for o in orders))
        addresses = self.read_sql("SELECT id,user_id FROM user_address WHERE user_id IN ("+marks+")", dev_ids)
        owned_addresses = {c.address_id: c.user_id for c in self.clients if c.address_id}
        self.check("Address rows remain isolated per user", len(addresses) == len(owned_addresses) and all(owned_addresses.get(a["id"]) == a["user_id"] for a in addresses))
        def ownership(client):
            other = self.clients[(client.index+1) % len(self.clients)]
            if other.orders:
                client.request("GET", "/api/user/orders/"+other.orders[0], "verification", "cross_user_order_denied", expected_denial=True)
        with ThreadPoolExecutor(max_workers=min(10, self.args.users)) as pool:
            list(pool.map(ownership, self.clients))
        self.check("Cross-user order reads are explicitly denied", True)

    def evaluate_slos(self):
        rows = self.recorder.rows
        measured = [r for r in rows if r["phase"] not in ("preparation", "verification", "recovery")]
        self.check("Measured HTTP/business error rate is zero (429 is an error)", bool(measured) and all(r["ok"] for r in measured))
        rules = [("dev_first_login", None, self.args.dev_login_p95_ms),
                 ("dev_repeat_login", None, self.args.dev_login_p95_ms),
                 ("password_login", None, self.args.password_login_p95_ms),
                 ("password_browse_sentinel", None, self.args.browse_p95_ms),
                 ("steady", READ_ENDPOINTS, self.args.browse_p95_ms),
                 ("steady", WRITE_ENDPOINTS, self.args.write_p95_ms)]
        for phase, endpoints, limit in rules:
            selected = [r for r in rows if r["phase"] == phase and (endpoints is None or r["endpoint"] in endpoints)]
            if selected:
                p95 = percentile([r["ms"] for r in selected], .95)
                label = phase + (" browse" if endpoints == READ_ENDPOINTS else " write" if endpoints else "")
                self.check(label+f" p95 <= {limit}ms", p95 <= limit, {"p95Ms": p95, "limitMs": limit, "requests": len(selected)})
        for endpoint in sorted(READ_ENDPOINTS | WRITE_ENDPOINTS):
            selected = [r for r in rows if r["phase"] == "steady" and r["endpoint"] == endpoint]
            if selected:
                limit = self.args.browse_p95_ms if endpoint in READ_ENDPOINTS else self.args.write_p95_ms
                p95 = percentile([r["ms"] for r in selected], .95)
                self.check("steady / "+endpoint+f" p95 <= {limit}ms", p95 <= limit,
                           {"p95Ms": p95, "limitMs": limit, "requests": len(selected)})
        # Successful requests without errors are insufficient if assertion-bearing business flows failed.
        errors = [f for c in self.clients+self.password_clients for f in c.failures]
        self.check("No login, ownership, pricing or business-flow assertion failures", not errors,
                   {"count": len(errors), "examples": errors[:10]})

    def environment(self):
        version = self.read_sql("SELECT VERSION() AS version")[0]["version"] if self.db_options else None
        keys = ["server.tomcat.threads.max", "server.tomcat.threads.min-spare", "server.tomcat.max-connections",
                "server.tomcat.accept-count", "spring.datasource.hikari.maximum-pool-size",
                "spring.datasource.hikari.minimum-idle", "spring.datasource.hikari.connection-timeout",
                "xiaofu.max-concurrent-requests", "xiaofu.password-workers", "xiaofu.password-wait-millis",
                "xiaofu.catalog-cache-ttl-seconds"]
        return {"os": platform.platform(), "processor": platform.processor(), "logicalCpuCount": os.cpu_count(),
                "python": platform.python_version(), "requests": requests.__version__, "mysql": version,
                "serverConfiguration": {key: self.server_properties[key] for key in keys if key in (self.server_properties or {})},
                "sameHostGeneratorAndServer": True}

    def save(self):
        phases = self.recorder.report()
        failures = [{k: row[k] for k in ("phase", "endpoint", "method", "path", "userIndex", "ms", "status", "code", "message")}
                    for row in self.recorder.rows if not row["ok"]]
        try:
            environment = self.environment()
        except Exception:
            environment = {"note": "Environment collection unavailable; no credentials printed"}
        activity = []
        for client in self.clients:
            rows = [r for r in self.recorder.rows if r["phase"] == "steady" and r["userIndex"] == client.index]
            activity.append({"userIndex": client.index, "requests": len(rows), "completedCycles": client.cycles,
                             "orders": len(client.orders), "errors": sum(not r["ok"] for r in rows),
                             "activeRequestSpanSeconds": round(max(r["ended"] for r in rows)-min(r["started"] for r in rows), 3) if rows else 0})
        report = {"result": "PASS" if not self.failures else "FAIL", "label": self.args.label,
                  "profile": "full-100-user-acceptance" if self.args.users == 100 and self.args.duration >= 60 and self.args.phases == "all" else "partial-or-debug-run",
                  "startedAtUtc": self.started, "finishedAtUtc": datetime.now(timezone.utc).isoformat(),
                  "baseUrl": self.args.base_url, "isolatedDatabase": self.db_name,
                  "testRunId": self.args.expected_run_id, "reportRunKey": self.run_key,
                  "scope": "100 means independent HTTP virtual users, not 100 WeChat GUI instances; no real payment, no real stock counts",
                  "virtualUsers": self.args.users, "plannedSteadySeconds": self.args.duration,
                  "thinkTimeMs": [self.args.think_min_ms, self.args.think_max_ms], "timeoutSeconds": self.args.timeout,
                  "mockPay": self.args.mock_pay, "phases": phases, "phaseNotes": self.phase_notes,
                  "dataSet": {"initialSchools": self.before["schools"], "initialProducts": self.before["products"],
                              "initialSkus": self.before["skus"], "initialBundles": self.before["bundles"]} if self.before else None,
                  "businessUserActivity": activity,
                  "checks": self.checks, "failedChecks": self.failures, "environment": environment,
                  "sampleErrors": failures[:30], "errorObservations": len(failures),
                  "percentileMethod": "Nearest rank; all observations, including failed requests; no automatic request retries",
                  "dataRetention": "No deletion; accounts, addresses, carts, unpaid/optional MOCK-paid orders remain only in the isolated test database"}
        output = self.args.output or ROOT / ".runtime" / ("load-test-"+self.args.label+"-"+self.run_key+".json")
        output = Path(output)
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_text(json.dumps(report, ensure_ascii=False, indent=2, default=str)+"\n", encoding="utf-8")
        markdown = render_markdown(report)
        output.with_suffix(".md").write_text(markdown, encoding="utf-8")
        print("Report: "+str(output), flush=True)
        return report

    def run(self):
        try:
            self.guard()
            phases = set(self.args.phases.split(","))
            if "all" in phases or "dev" in phases or "steady" in phases:
                self.burst(self.clients, "dev_first_login")
                self.burst(self.clients, "dev_repeat_login")
            if "all" in phases or "password" in phases:
                self.prepare_password_accounts()
                self.burst(self.password_clients, "password_login", standard=True, sentinels=self.args.browse_sentinels)
            if "all" in phases or "steady" in phases:
                self.steady()
            self.verify()
            self.evaluate_slos()
        except Exception as exc:
            # Do not emit SQL/JDBC/password details through broad exception repr.
            self.failures.append("Run interrupted: "+type(exc).__name__)
            print("FAIL run interrupted: "+type(exc).__name__, flush=True)
        return self.save()


def render_markdown(report):
    lines = ["# 校服商城 HTTP 并发验收报告", "", f"结果：**{report['result']}**，标签：`{report['label']}`。",
             f"时间：{report['startedAtUtc']} 至 {report['finishedAtUtc']}。",
             f"隔离地址：{report['baseUrl']}；隔离库：`{report['isolatedDatabase']}`。", "",
             f"本次为 {report['virtualUsers']} 个独立 HTTP 虚拟用户，不代表 {report['virtualUsers']} 台微信图形界面或真实手机。",
             f"稳定业务阶段计划 {report['plannedSteadySeconds']} 秒，每个请求后随机等待 {report['thinkTimeMs'][0]}–{report['thinkTimeMs'][1]} 毫秒。",
             "所有用户操作同一款商品/尺码，购物车和地址按用户隔离；重复提交订单校验同一个幂等键。",
             "密码账号预先低并发注册，不计入登录突发延迟；密码登录与额外公开浏览探针同时进行。",
             "吞吐为闭环用户模型实测值，包含正常思考时间。没有隐藏 HTTP 自动重试。失败请求也计入延迟分位数。", "",
             "| 阶段 | 请求数 | 错误 | 429 | p50 ms | p95 ms | p99 ms | 最大 ms | 请求/秒 |", "|---|---:|---:|---:|---:|---:|---:|---:|---:|"]
    for name, value in report["phases"].items():
        lines.append(f"| {name} | {value['requests']} | {value['errors']} | {value['rateLimited']} | {value.get('p50Ms')} | {value.get('p95Ms')} | {value.get('p99Ms')} | {value.get('maxMs')} | {value.get('requestsPerSecond')} |")
    lines += ["", "## 分端点测量", "", "| 阶段 / 端点 | 请求数 | 错误 | p50 ms | p95 ms | p99 ms | 最大 ms | 请求/秒 |", "|---|---:|---:|---:|---:|---:|---:|---:|"]
    for phase, value in report["phases"].items():
        for endpoint, stats in value["endpoints"].items():
            lines.append(f"| {phase} / {endpoint} | {stats['requests']} | {stats['errors']} | {stats.get('p50Ms')} | {stats.get('p95Ms')} | {stats.get('p99Ms')} | {stats.get('maxMs')} | {stats.get('requestsPerSecond')} |")
    lines += ["", "## 数据与正确性验收", ""]
    for check in report["checks"]:
        lines.append("- "+("通过" if check["pass"] else "失败")+"："+check["name"]+("；`"+json.dumps(check["detail"], ensure_ascii=False, default=str)+"`" if check.get("detail") is not None else ""))
    lines += ["", "## 阶段与环境", "", "```json", json.dumps({"phaseNotes": report["phaseNotes"], "environment": report["environment"]}, ensure_ascii=False, indent=2), "```", "",
              "未调用真实微信支付。三态库存保持人工设置，没有件数扣减。压测数据留在隔离库，脚本不自动删除数据。",
              "本机压测不能证明公网网络、真实微信登录/支付、其他硬件或更多用户下的性能；生成器与服务端同机也会竞争 CPU。", ""]
    if report["sampleErrors"]:
        lines += ["## 失败样本", "", "```json", json.dumps(report["sampleErrors"], ensure_ascii=False, indent=2), "```", ""]
    return "\n".join(lines)


def parse_args():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url", required=True)
    parser.add_argument("--server-properties", type=Path, required=True)
    parser.add_argument("--expected-run-id", required=True)
    parser.add_argument("--expected-school-id", default="s01")
    parser.add_argument("--product-id", default="p01")
    parser.add_argument("--users", type=int, default=100)
    parser.add_argument("--duration", type=int, default=60)
    parser.add_argument("--think-min-ms", type=int, default=200)
    parser.add_argument("--think-max-ms", type=int, default=500)
    parser.add_argument("--timeout", type=int, default=45)
    parser.add_argument("--browse-sentinels", type=int, default=30)
    parser.add_argument("--dev-login-p95-ms", type=int, default=1500)
    parser.add_argument("--password-login-p95-ms", type=int, default=5000)
    parser.add_argument("--browse-p95-ms", type=int, default=800)
    parser.add_argument("--write-p95-ms", type=int, default=1500)
    parser.add_argument("--mock-pay", action="store_true")
    parser.add_argument("--phases", choices=("all", "dev", "password", "steady"), default="all")
    parser.add_argument("--label", default="acceptance")
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    args.base_url = args.base_url.rstrip("/")
    if not 2 <= args.users <= 1000 or args.duration < 1 or not 0 < args.think_min_ms <= args.think_max_ms:
        parser.error("users 2..1000, duration >=1, and positive ordered think times required")
    if args.browse_sentinels < 0 or args.timeout < 1 or not re.fullmatch(r"[A-Za-z0-9_.-]{1,64}", args.label):
        parser.error("Invalid sentinel count, timeout or output label")
    return args


if __name__ == "__main__":
    args = parse_args()
    result = Runner(args).run()
    sys.exit(0 if result["result"] == "PASS" else 1)
