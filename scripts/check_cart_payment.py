"""Cart/payment acceptance against an explicitly marked, isolated local MySQL API.

Refuses production port 8088 and databases outside xiaofu_mall_loadtest_*.
Writes only unique test users' carts/orders through HTTP; SQL transactions are read-only.
"""
from __future__ import annotations

import argparse
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from decimal import Decimal
import hashlib
import json
from pathlib import Path
import re
import secrets
import threading
import time
from urllib.parse import urlparse

import pymysql
import requests

ROOT = Path(__file__).resolve().parents[1]


def properties(path):
    values = {}
    for line in Path(path).read_text(encoding="utf-8-sig").splitlines():
        if "=" in line and not line.lstrip().startswith(("#", "!")):
            key, value = line.split("=", 1)
            values[key.strip()] = value.strip()
    return values


class Acceptance:
    def __init__(self, args):
        self.args = args
        self.base = args.base_url.rstrip("/")
        self.ready = False
        self.db_options = None
        self.sessions = []
        self.count = 0
        self.lock = threading.Lock()
        self.run_key = datetime.now().strftime("%Y%m%d%H%M%S") + "-" + secrets.token_hex(4)
        self.report = {"result": "RUNNING", "startedAtUtc": datetime.now(timezone.utc).isoformat(),
                       "scope": "Isolated real MySQL HTTP; MOCK payment only",
                       "scenarios": [], "productionPortAccessed": False, "directSqlWrites": 0}

    def session(self):
        session = requests.Session()
        session.trust_env = False
        self.sessions.append(session)
        return session

    def api(self, session, method, path, body=None, token=None):
        if method != "GET" and not self.ready:
            raise ValueError("API writes are disabled until isolation checks pass")
        response = session.request(method, self.base + "/api" + path, json=body,
                                   headers={"Authorization": "Bearer " + token} if token else {}, timeout=(5, 15))
        with self.lock:
            self.count += 1
        if response.status_code != 200:
            raise AssertionError(f"Unexpected HTTP status {response.status_code} at {path}")
        payload = response.json()
        if payload.get("code") != 1:
            raise AssertionError(f"Business request failed at {path}, code {payload.get('code')}")
        return payload.get("data")

    def sql(self, sql, params=None):
        with pymysql.connect(**self.db_options, cursorclass=pymysql.cursors.DictCursor, autocommit=False) as conn:
            with conn.cursor() as cursor:
                cursor.execute("SET TRANSACTION READ ONLY")
                cursor.execute("START TRANSACTION READ ONLY")
                cursor.execute(sql, params)
                rows = cursor.fetchall()
            conn.rollback()
        return rows

    def guard(self):
        target = urlparse(self.base)
        if target.scheme not in ("http", "https") or target.hostname not in ("127.0.0.1", "localhost", "::1"):
            raise ValueError("Only a local isolated test server is allowed")
        if target.port in (None, 8088) or target.path not in ("", "/") or target.username or target.password or target.query or target.fragment:
            raise ValueError("An explicit non-8088 test port and plain server origin are mandatory")
        self.report["baseUrl"] = self.base
        values = properties(self.args.server_properties)
        db = urlparse(values.get("spring.datasource.url", "").removeprefix("jdbc:"))
        database = db.path.lstrip("/")
        if db.scheme != "mysql" or db.hostname not in ("127.0.0.1", "localhost", "::1") or not re.fullmatch(r"xiaofu_mall_loadtest_[A-Za-z0-9_]+", database):
            raise ValueError("Only a local xiaofu_mall_loadtest_<suffix> MySQL database is accepted")
        if str(target.port) != values.get("server.port"):
            raise ValueError("Target API port does not match the isolated server configuration")
        run_id = values.get("xiaofu.load-test-run-id")
        if not run_id or (self.args.expected_run_id and self.args.expected_run_id != run_id):
            raise ValueError("Isolated server run marker is missing or mismatched")
        health = self.api(self.session(), "GET", "/health")
        if health.get("loadTest") is not True or health.get("loadTestRunId") != run_id or health.get("paymentMode") != "MOCK":
            raise ValueError("Target health identity must exactly match the isolated MOCK server configuration")
        self.db_options = {"host": db.hostname, "port": db.port or 3306, "database": database,
                           "user": values["spring.datasource.username"], "password": values["spring.datasource.password"],
                           "charset": "utf8mb4", "connect_timeout": 5, "read_timeout": 15, "write_timeout": 15}
        assert self.sql("SELECT DATABASE() AS name")[0]["name"] == database
        self.ready = True
        self.report.update(isolatedDatabase=database, testRunId=run_id, isolationVerified=True)

    def catalog_hash(self):
        catalog = {table: self.sql("SELECT * FROM `" + table + "` ORDER BY id")
                   for table in ("school", "product", "sku", "uniform_bundle", "store_setting")}
        return hashlib.sha256(json.dumps(catalog, sort_keys=True, ensure_ascii=False, default=str).encode()).hexdigest()

    def user(self, scenario):
        session = self.session()
        result = self.api(session, "POST", "/user/auth/dev-login",
                          {"deviceId": "cart-payment-" + self.run_key + "-" + scenario, "nickname": "购物车付款回归"})
        return session, result["token"], result["user"]["id"]

    def add(self, user, sku, quantity):
        return self.api(user[0], "POST", "/user/cart", {"skuId": sku["id"], "quantity": quantity}, user[1])["id"]

    def cart(self, user):
        return self.api(user[0], "GET", "/user/cart", token=user[1])

    def edit(self, user, cart, **data):
        return self.api(user[0], "PUT", "/user/cart/" + cart, data, user[1])

    def order(self, user, cart):
        return self.api(user[0], "POST", "/user/orders", {"cartItemIds": [cart], "deliveryMethod": "PICKUP",
                                                         "idempotencyKey": "cart-order-" + secrets.token_hex(12)}, user[1])

    def pay(self, user, order_id, session=None):
        return self.api(session or user[0], "POST", "/user/orders/" + order_id + "/mock-pay",
                        {"idempotencyKey": "cart-pay-" + secrets.token_hex(12)}, user[1])

    def detail(self, user, order):
        return self.api(user[0], "GET", "/user/orders/" + order["id"], token=user[1])

    def check_price(self, current, original):
        assert Decimal(str(current["amount"])) == Decimal(str(original["amount"])), "Order amount changed after checkout"
        assert [(x["skuId"], x["quantity"], Decimal(str(x["unitPrice"]))) for x in current["items"]] == [
            (x["skuId"], x["quantity"], Decimal(str(x["unitPrice"]))) for x in original["items"]], "Order item snapshot changed"

    def passed(self, name, **details):
        self.report["scenarios"].append({"name": name, "result": "PASS", **details})
        print("PASS " + name, flush=True)

    def run(self):
        self.guard()
        before = self.catalog_hash()
        probe = self.session()
        products = self.api(probe, "GET", "/public/products?schoolId=s01")
        candidates = [(product, sku) for product in products for sku in product["skus"]
                      if str(sku["size"]) == "155" and sku["enabled"] and sku["stockStatus"] != "缺货" and Decimal(str(sku["price"])) > 0]
        assert len(candidates) >= 3, "Three actually available 155 SKUs are required"
        product, sku = next((p, s) for p, s in candidates if p["id"] == "p01")
        other = [s for p, s in candidates if p["id"] != product["id"]][:2]
        self.report["merchandise"] = {"productId": product["id"], "skuId": sku["id"], "size": sku["size"], "unitPrice": sku["price"]}

        user = self.user("unpaid-cancel")
        cart = self.add(user, sku, 2)
        saved = self.cart(user)
        order = self.order(user, cart)
        assert order["status"] == "UNPAID" and self.cart(user) == saved, "Submitting an unpaid order cleared or changed the cart"
        self.check_price(self.detail(user, order), order)
        self.api(user[0], "POST", "/user/orders/" + order["id"] + "/cancel", token=user[1])
        assert self.cart(user) == saved, "Cancelling an unpaid order changed the cart"
        self.passed("Submitted unpaid order and cancellation both preserve cart", orderStatus="CANCELLED", cartQuantity=2)

        user = self.user("precise-payment")
        purchased = self.add(user, sku, 2)
        unselected = self.add(user, other[0], 1)
        self.edit(user, unselected, selected=False)
        order = self.order(user, purchased)
        later = self.add(user, other[1], 3)
        paid = self.pay(user, order["id"])
        remaining = {x["id"]: x for x in self.cart(user)}
        assert paid["status"] == "PAID" and set(remaining) == {unselected, later}, "Payment removed unrelated cart rows"
        assert not remaining[unselected]["selected"] and remaining[unselected]["quantity"] == 1 and remaining[later]["quantity"] == 3
        self.check_price(self.detail(user, order), order)
        self.passed("Payment consumes only the submitted cart row", preservedUnselectedRows=1, preservedLaterRows=1)

        user = self.user("repeat-payment")
        cart = self.add(user, sku, 1)
        order = self.order(user, cart)
        self.pay(user, order["id"])
        assert not self.cart(user)
        replacement = self.add(user, sku, 3)
        assert replacement != cart
        self.pay(user, order["id"])
        remaining = self.cart(user)
        assert len(remaining) == 1 and remaining[0]["id"] == replacement and remaining[0]["quantity"] == 3, "Duplicate payment consumed a replacement cart row"
        assert self.sql("SELECT COUNT(*) AS count FROM payment_event WHERE order_id=%s", (order["id"],))[0]["count"] == 1
        self.check_price(self.detail(user, order), order)
        self.passed("Duplicate payment preserves newly readded merchandise", paymentEvents=1, replacementQuantity=3)

        user = self.user("overlapping-concurrent")
        cart = self.add(user, sku, 2)
        first = self.order(user, cart)
        self.edit(user, cart, quantity=4)
        second = self.order(user, cart)
        self.edit(user, cart, quantity=6)
        barrier = threading.Barrier(2)
        sessions = [self.session(), self.session()]

        def concurrent_payment(order, session):
            barrier.wait(timeout=5)
            return self.pay(user, order["id"], session)

        with ThreadPoolExecutor(max_workers=2) as pool:
            a = pool.submit(concurrent_payment, first, sessions[0])
            b = pool.submit(concurrent_payment, second, sessions[1])
            assert a.result(timeout=20)["status"] == b.result(timeout=20)["status"] == "PAID"
        remaining = self.cart(user)
        assert len(remaining) == 1 and remaining[0]["id"] == cart and remaining[0]["quantity"] == 2, "Overlapping payments consumed additional units twice"
        snapshots = self.sql("SELECT order_id,quantity,remaining_quantity FROM order_cart_item WHERE order_id IN (%s,%s)", (first["id"], second["id"]))
        assert len(snapshots) == 2 and sorted(x["quantity"] for x in snapshots) == [2, 4] and all(x["remaining_quantity"] == 0 for x in snapshots)
        for original in (first, second):
            self.check_price(self.detail(user, original), original)
            self.pay(user, original["id"])
            assert self.sql("SELECT COUNT(*) AS count FROM payment_event WHERE order_id=%s", (original["id"],))[0]["count"] == 1
        assert self.cart(user)[0]["quantity"] == 2
        self.passed("Real MySQL concurrent overlapping payments consume shared units once", orderQuantities=[2, 4], cartQuantityBeforePayment=6, remainingQuantity=2, immutableOrderPrices=True)

        after = self.catalog_hash()
        assert before == after, "Acceptance altered school/product/SKU/bundle/store data"
        self.report.update(result="PASS", isolatedTestUsers=4, catalogHashBefore=before, catalogHashAfter=after,
                           catalogUnchanged=True, orderPriceSnapshotsUnchanged=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url", default="http://127.0.0.1:18089")
    parser.add_argument("--server-properties", type=Path, default=ROOT / ".runtime/load-config-optimized.properties")
    parser.add_argument("--expected-run-id")
    parser.add_argument("--output", type=Path, default=ROOT / ".runtime/cart-payment-mysql-acceptance.json")
    args = parser.parse_args()
    acceptance = Acceptance(args)
    started = time.perf_counter()
    try:
        acceptance.run()
    except Exception as error:
        acceptance.report.update(result="FAIL", errorType=type(error).__name__)
        # Never serialize exception bodies, HTTP auth headers, private properties, or tokens.
        print("FAIL " + type(error).__name__, flush=True)
    finally:
        for session in acceptance.sessions:
            session.close()
        acceptance.report.update(finishedAtUtc=datetime.now(timezone.utc).isoformat(), httpRequests=acceptance.count,
                                 durationSeconds=round(time.perf_counter() - started, 3))
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(acceptance.report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(str(args.output), flush=True)
    return 0 if acceptance.report["result"] == "PASS" else 1


if __name__ == "__main__":
    raise SystemExit(main())
