"""Safety and measurement checks for the load generator, without HTTP or MySQL."""
import argparse
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from load_test import Client, RequestFailed, Runner, percentile, summarize


def args(url="http://127.0.0.1:18089", properties=None):
    return argparse.Namespace(users=2, base_url=url, server_properties=properties, expected_run_id="test-marker", timeout=45)


class LoadGeneratorChecks(unittest.TestCase):
    def test_reject_live_port_before_reading_credentials_or_http(self):
        runner = Runner(args("http://127.0.0.1:8088"))
        with patch("load_test.properties") as read, patch("load_test.requests.Session.request") as http:
            with self.assertRaises(ValueError):
                runner.guard()
            read.assert_not_called()
            http.assert_not_called()

    def test_reject_remote_server(self):
        runner = Runner(args("https://example.org:18089"))
        with self.assertRaises(ValueError):
            runner.guard()

    def test_reject_real_database_even_on_test_port(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder)/"test.properties"
            path.write_text("spring.datasource.url=jdbc:mysql://127.0.0.1:3306/xiaofu_mall\n", encoding="utf-8")
            runner = Runner(args(properties=path))
            with patch("load_test.requests.Session.request") as http:
                with self.assertRaises(ValueError):
                    runner.guard()
                http.assert_not_called()

    def test_reject_mismatched_config_marker(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder)/"test.properties"
            path.write_text("spring.datasource.url=jdbc:mysql://127.0.0.1:3306/xiaofu_mall_loadtest_demo\n"
                            "xiaofu.load-test-run-id=another-run\n", encoding="utf-8")
            runner = Runner(args(properties=path))
            with patch("load_test.requests.Session.request") as http:
                with self.assertRaises(ValueError):
                    runner.guard()
                http.assert_not_called()

    def test_percentiles_and_errors_include_slow_failed_requests(self):
        rows = [{"started": 1, "ended": 2, "ms": 10, "ok": True, "status": 200, "bytes": 30},
                {"started": 1, "ended": 3, "ms": 2000, "ok": False, "status": 429, "bytes": 20}]
        result = summarize(rows)
        self.assertEqual(result["p95Ms"], 2000)
        self.assertEqual(result["errors"], 1)
        self.assertEqual(result["rateLimited"], 1)
        self.assertEqual(result["requestsPerSecond"], 1)
        self.assertEqual(result["errorRatePercent"], 50)
        self.assertEqual(percentile([1, 2, 3, 4], .5), 2)

    def test_ownership_business_denial_is_not_confused_with_successful_data_read(self):
        class BusinessDenial:
            status_code, content, ok = 200, b'{"code":0}', True

            def json(self):
                return {"code": 0, "msg": "订单不存在", "data": None}

        runner = Runner(args())
        client = Client(runner, 0)
        with patch.object(client.session, "request", return_value=BusinessDenial()):
            self.assertIsNone(client.request("GET", "/api/user/orders/another-user", "verification", "denied", expected_denial=True))
            with self.assertRaises(RequestFailed):
                client.request("GET", "/api/user/orders/another-user", "steady", "order_detail")
        self.assertTrue(runner.recorder.rows[0]["ok"])
        self.assertFalse(runner.recorder.rows[1]["ok"])


if __name__ == "__main__":
    unittest.main()
