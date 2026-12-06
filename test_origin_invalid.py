"""Test origin=11111 through the running frontend's HTTP proxy.

Run: python test_origin_invalid.py
Optional: python test_origin_invalid.py --base-url http://localhost:5173 --timeout 30
Uses only the Python standard library; does not automate browser interactions.
Writes the request, responses and verdict to test-results/origin-invalid.json.
"""

import argparse
import json
from pathlib import Path
import time
import unittest
from urllib.error import HTTPError
from urllib.parse import quote
from urllib.request import Request, urlopen


BASE_URL = "http://localhost:5173"
TIMEOUT = 30.0
REPORT = Path(__file__).resolve().parent / "test-results" / "origin-invalid.json"


class InvalidOriginTest(unittest.TestCase):
    def http(self, path, payload=None):
        request = Request(
            BASE_URL + path,
            data=None if payload is None else json.dumps(payload).encode("utf-8"),
            headers={"Content-Type": "application/json", "X-User-Id": "invalid-origin-test"},
            method="GET" if payload is None else "POST",
        )
        try:
            response = urlopen(request, timeout=min(TIMEOUT, 10))
        except HTTPError as error:
            response = error
        with response:
            status = response.code
            text = response.read().decode("utf-8")
        if path == "/":
            return status, text
        try:
            return status, json.loads(text)
        except json.JSONDecodeError:
            self.fail(f"{path}: expected JSON, got HTTP {status}: {text[:200]}")

    def test_numeric_origin_is_rejected_without_generating_an_itinerary(self):
        # Match the page's other default fields so origin is the only changed input.
        payload = {
            "origin": "11111", "destination": "杭州", "startDate": "2026-10-01",
            "days": 3, "budget": 5000, "maxNightlyPrice": 600,
            "preferences": "西湖、文化景点、节奏均衡", "maxRounds": 3,
            "mustVisit": ["灵隐寺"],
        }
        report = {"baseUrl": BASE_URL, "input": payload, "verdict": "ERROR"}
        try:
            status, html = self.http("/")
            self.assertEqual(status, 200, "Frontend is unavailable")
            self.assertIn('id="root"', html, "URL is not the expected frontend")
            status, meta = self.http("/api/meta")
            self.assertEqual(status, 200, "Backend proxy is unavailable")
            self.assertIsInstance(meta, dict)

            status, response = self.http("/api/plan/ask", payload)
            report["submission"] = {"status": status, "body": response}
            self.assertIsInstance(response, dict)
            if status in (400, 422):
                # A validation error about another field must not pass this case.
                message = response.get("message", "")
                self.assertRegex(message, r"出发地|origin")
                self.assertRegex(message, r"无效|非法|城市|不合法|不支持|invalid|valid|unsupported")
                report["handling"] = "input_validation"
            else:
                self.assertEqual(status, 202, "Expected validation rejection or a planning session")
                session_id = response.get("sessionId")
                self.assertIsInstance(session_id, str)
                self.assertTrue(session_id)
                report["sessionId"] = session_id
                deadline = time.monotonic() + TIMEOUT
                while True:
                    status, snapshot = self.http("/api/plan/" + quote(session_id, safe=""))
                    report["snapshot"] = snapshot
                    self.assertEqual(status, 200, "Session could not be read")
                    self.assertIsInstance(snapshot, dict)
                    if snapshot.get("state") in ("CLOSED", "AWAITING_USER"):
                        break
                    if time.monotonic() >= deadline:
                        self.fail("Invalid origin did not reach a terminal state before timeout")
                    time.sleep(0.25)

                self.assertEqual(snapshot.get("state"), "CLOSED")
                self.assertIsNone(snapshot.get("error"), "An internal error is not a valid rejection")
                result = snapshot.get("result")
                self.assertIsInstance(result, dict)
                self.assertIn(result.get("terminalState"), ("INFEASIBLE", "UNSUPPORTED"))
                self.assertIsNone(result.get("tripPlan"), "Invalid origin produced an itinerary")
                self.assertEqual(result.get("roundsUsed"), 0, "Invalid origin reached generation")
                reason = result.get("reason", "")
                self.assertRegex(reason, r"出发地|往返航班|航班事实|origin")
                events = snapshot.get("events", [])
                self.assertFalse(any(e.get("type") in ("ROUND_STARTED", "GENERATION_COMPLETED")
                                     for e in events), "Invalid origin entered a generation round")
                report["handling"] = "preflight_rejection"
                report["note"] = "Safely stopped; this does not prove numeric city input validation exists."
            report["verdict"] = "PASS"
        except AssertionError as error:
            report["verdict"] = "FAIL"
            report["error"] = str(error)
            raise
        except Exception as error:
            report["error"] = f"{type(error).__name__}: {error}"
            raise
        finally:
            REPORT.parent.mkdir(parents=True, exist_ok=True)
            REPORT.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
            print(f"\nReport: {REPORT}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url", default=BASE_URL)
    parser.add_argument("--timeout", type=float, default=TIMEOUT)
    args = parser.parse_args()
    if args.timeout <= 0:
        parser.error("--timeout must be positive")
    BASE_URL = args.base_url.rstrip("/")
    TIMEOUT = args.timeout
    unittest.main(argv=[__file__], verbosity=2)
