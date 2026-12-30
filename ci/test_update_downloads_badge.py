#!/usr/bin/env python3
"""Unit tests for ci/update-downloads-badge.py."""

from __future__ import annotations

import base64
import datetime as dt
import gzip
import importlib.util
import io
import json
import unittest
import urllib.error
from pathlib import Path
from unittest import mock

try:
    from cryptography.hazmat.primitives import hashes, serialization
    from cryptography.hazmat.primitives.asymmetric import ec
    from cryptography.hazmat.primitives.asymmetric.utils import encode_dss_signature

    HAS_CRYPTOGRAPHY = True
except ImportError:
    HAS_CRYPTOGRAPHY = False

MODULE_PATH = Path(__file__).resolve().parent / "update-downloads-badge.py"
SPEC = importlib.util.spec_from_file_location("update_downloads_badge", MODULE_PATH)
assert SPEC is not None and SPEC.loader is not None
mod = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(mod)


class _FakeHttpResponse:
    def __init__(self, body: bytes) -> None:
        self._body = body

    def read(self) -> bytes:
        return self._body

    def __enter__(self) -> "_FakeHttpResponse":
        return self

    def __exit__(self, *args: object) -> bool:
        return False


def _make_http_error(url: str, code: int, body: str = "") -> urllib.error.HTTPError:
    return urllib.error.HTTPError(
        url=url,
        code=code,
        msg=f"HTTP {code}",
        hdrs=None,  # type: ignore[arg-type]
        fp=io.BytesIO(body.encode("utf-8")),
    )


def _b64url_decode(segment: str) -> bytes:
    padding = "=" * (-len(segment) % 4)
    return base64.urlsafe_b64decode(segment + padding)


class UpdateDownloadsBadgeTests(unittest.TestCase):
    def test_format_count(self) -> None:
        self.assertEqual(mod.format_count(0), "0")
        self.assertEqual(mod.format_count(42), "42")
        self.assertEqual(mod.format_count(999), "999")
        self.assertEqual(mod.format_count(1_000), "1k")
        self.assertEqual(mod.format_count(1_250), "1.2k")
        self.assertEqual(mod.format_count(12_340), "12.3k")
        self.assertEqual(mod.format_count(999_950), "1M")
        self.assertEqual(mod.format_count(1_500_000), "1.5M")

    def test_normalize_bucket_name(self) -> None:
        self.assertEqual(mod.normalize_bucket_name("pubsite_prod_rev_12345"), "pubsite_prod_rev_12345")
        self.assertEqual(
            mod.normalize_bucket_name("gs://pubsite_prod_rev_12345/stats/installs/"),
            "pubsite_prod_rev_12345",
        )

    def test_parse_play_install_events_utf16_and_dedup(self) -> None:
        month1 = (
            "Date,Package Name,Daily Device Installs,Install events,Update events\n"
            "2026-11-29,app.tfdn.lirelle,5,7,0\n"
            "2026-11-30,app.tfdn.lirelle,3,4,1\n"
        ).encode("utf-16")
        month2 = (
            "Date,Package Name,Daily Device Installs,Install events,Update events\n"
            "2026-11-30,app.tfdn.lirelle,3,5,2\n"
            "2026-12-01,app.tfdn.lirelle,8,10,3\n"
        ).encode("utf-8-sig")

        # Update events are excluded: 2026-11-29 (7) + 2026-11-30 updated to (5) + 2026-12-01 (10) = 22
        self.assertEqual(mod.parse_play_install_events([month1, month2]), 22)

    def test_merge_github_releases_preserves_pruned_prereleases(self) -> None:
        previous = {
            "dev-0.6.0+1001": 12,
            "v0.6.0": 40,
        }
        current = {
            "v0.6.0": 45,
            "dev-0.6.1+1015": 8,
        }
        merged = mod.merge_github_releases(previous, current)
        self.assertEqual(
            merged,
            {
                "dev-0.6.0+1001": 12,
                "dev-0.6.1+1015": 8,
                "v0.6.0": 45,
            },
        )
        self.assertEqual(sum(merged.values()), 65)

    def test_iter_report_months(self) -> None:
        self.assertEqual(
            mod.iter_report_months((2026, 11), (2027, 2)),
            ["202611", "202612", "202701", "202702"],
        )

    def test_parse_appstore_sales_report_gzip_and_plain(self) -> None:
        header = "Provider\tApple Identifier\tProduct Type Identifier\tUnits\tTitle"
        rows = [
            f"APPLE\t6848706037\t1\t1\tLirelle",
            f"APPLE\t6848706037\t1F\t4\tLirelle",
            f"APPLE\t6848706037\t1T\t2\tLirelle",
            f"APPLE\t6848706037\t3\t1\tLirelle",
            f"APPLE\t6848706037\t3F\t3\tLirelle",
            f"APPLE\t6848706037\t3T\t1\tLirelle",
            f"APPLE\t6848706037\t7\t2\tLirelle",
            f"APPLE\t6848706037\t7F\t5\tLirelle",
            f"APPLE\t6848706037\t7T\t1\tLirelle",
            f"APPLE\t6848706037\tIA1\t10\tIn-app purchase",
            f"APPLE\t6848706037\t1F\t-2\tRefund",
            f"APPLE\t9999999999\t1F\t99\tOther app",
        ]
        tsv_bytes = ("\n".join([header, *rows])).encode("utf-8")
        # Only first-time (1/1F/1T) and redownloads (3/3F/3T): 1+4+2 + 1+3+1 = 12 (updates 7/7F/7T excluded)
        self.assertEqual(mod.parse_appstore_sales_report(tsv_bytes, "6848706037"), 12)
        self.assertEqual(mod.parse_appstore_sales_report(gzip.compress(tsv_bytes), "6848706037"), 12)

    def test_extract_latest_report_version(self) -> None:
        self.assertEqual(
            mod.extract_latest_report_version(
                "The version parameter you have specified is invalid. The latest version for this report is 1_2."
            ),
            "1_2",
        )
        self.assertEqual(
            mod.extract_latest_report_version(
                "The latest version for this report is [1_3]"
            ),
            "1_3",
        )
        self.assertIsNone(mod.extract_latest_report_version("Unrelated error"))

    def test_iter_appstore_dates_to_fetch(self) -> None:
        today = dt.date(2026, 12, 10)
        # Historical settled dates in prev_daily are skipped; missing dates and last 4 days are fetched.
        prev_daily = {
            "2026-12-01": 2,
            "2026-12-02": 0,
            "2026-12-04": 5,
            "2026-12-07": 3,
        }
        dates = mod.iter_appstore_dates_to_fetch(prev_daily, today, start_date=dt.date(2026, 12, 1))
        self.assertEqual(
            [d.isoformat() for d in dates],
            ["2026-12-03", "2026-12-05", "2026-12-06", "2026-12-07", "2026-12-08", "2026-12-09"],
        )

        # Lookback is capped at 365 days.
        far_today = dt.date(2028, 6, 1)
        capped = mod.iter_appstore_dates_to_fetch({}, far_today, start_date=dt.date(2026, 12, 1))
        self.assertEqual(capped[0], far_today - dt.timedelta(days=365))
        self.assertEqual(capped[-1], far_today - dt.timedelta(days=1))

    def test_fetch_appstore_downloads_handles_404_and_version_retry(self) -> None:
        today = dt.date(2026, 12, 10)
        tsv = (
            "Provider\tApple Identifier\tProduct Type Identifier\tUnits\n"
            "APPLE\t6848706037\t1F\t4\n"
            "APPLE\t6848706037\t7F\t6\n"
        ).encode("utf-8")
        gz = gzip.compress(tsv)
        prev_daily = {
            "2026-12-01": 3,
            "2026-12-02": 1,
            "2026-12-03": 0,
            "2026-12-04": 2,
            "2026-12-07": 8,
        }
        seen_urls: list[str] = []

        def fake_urlopen(req: object, timeout: int = 30) -> _FakeHttpResponse:
            url = req.full_url  # type: ignore[attr-defined]
            seen_urls.append(url)
            if "reportDate]=2026-12-05" in url:
                raise _make_http_error(url, 404)
            if "reportDate]=2026-12-06" in url:
                if "filter[version]=1_1" in url:
                    raise _make_http_error(
                        url,
                        400,
                        "The latest version for this report is 1_2.",
                    )
                return _FakeHttpResponse(gz)
            if "reportDate]=2026-12-07" in url:
                raise _make_http_error(url, 404)
            if "reportDate]=2026-12-08" in url:
                return _FakeHttpResponse(gz)
            if "reportDate]=2026-12-09" in url:
                raise _make_http_error(url, 404)
            raise AssertionError(f"Unexpected URL: {url}")

        with mock.patch("urllib.request.urlopen", side_effect=fake_urlopen):
            result = mod.fetch_appstore_downloads(
                jwt_token="dummy",
                vendor_number="80000001",
                app_id="6848706037",
                prev_daily=prev_daily,
                today=today,
            )

        self.assertEqual(
            result,
            {
                "2026-12-01": 3,
                "2026-12-02": 1,
                "2026-12-03": 0,
                "2026-12-04": 2,
                "2026-12-05": 0,
                "2026-12-06": 4,
                "2026-12-07": 8,
                "2026-12-08": 4,
            },
        )
        # 2026-12-08 should reuse upgraded version 1_2 directly without hitting 1_1 again.
        self.assertTrue(any("reportDate]=2026-12-08" in u and "filter[version]=1_2" in u for u in seen_urls))

    def test_fetch_appstore_downloads_preserves_403_error_body(self) -> None:
        today = dt.date(2026, 12, 10)
        err = _make_http_error(
            "https://api.appstoreconnect.apple.com/v1/salesReports",
            403,
            "Access denied: missing Sales role",
        )
        with mock.patch("urllib.request.urlopen", side_effect=err):
            with self.assertRaises(urllib.error.HTTPError) as ctx:
                mod.fetch_appstore_downloads(
                    jwt_token="dummy",
                    vendor_number="80000001",
                    app_id="6848706037",
                    prev_daily={},
                    today=today,
                )
        self.assertEqual(ctx.exception.code, 403)
        self.assertEqual(mod._read_http_error_summary(ctx.exception), "Access denied: missing Sales role")

    def test_fetch_testflight_testers_paginates_filters_installed_and_preserves_previous(self) -> None:
        prev_hash = mod.anonymize_tester_id("tester-departed")
        prev_testers = [prev_hash]

        def fake_urlopen(req: object, timeout: int = 30) -> _FakeHttpResponse:
            url = req.full_url  # type: ignore[attr-defined]
            if url.endswith("filter[apps]=6848706037&fields[betaTesters]=state&limit=200"):
                return _FakeHttpResponse(
                    json.dumps(
                        {
                            "data": [
                                {"id": "tester-1", "attributes": {"state": "INSTALLED"}},
                                {"id": "tester-2", "attributes": {"state": "ACCEPTED"}},
                                {"id": "tester-3", "attributes": {"state": "INVITED"}},
                            ],
                            "links": {"next": "https://api.appstoreconnect.apple.com/v1/betaTesters?page=2"},
                        }
                    ).encode("utf-8")
                )
            if url == "https://api.appstoreconnect.apple.com/v1/betaTesters?page=2":
                return _FakeHttpResponse(
                    json.dumps(
                        {
                            "data": [
                                {"id": "tester-1", "attributes": {"state": "INSTALLED"}},
                                {"id": "tester-4", "attributes": {"state": "INSTALLED"}},
                                {"id": "tester-5", "attributes": {"state": "REVOKED"}},
                            ],
                            "links": {},
                        }
                    ).encode("utf-8")
                )
            raise AssertionError(f"Unexpected URL: {url}")

        with mock.patch("urllib.request.urlopen", side_effect=fake_urlopen):
            result = mod.fetch_testflight_testers("dummy", "6848706037", prev_testers)

        expected = sorted(
            [
                prev_hash,
                mod.anonymize_tester_id("tester-1"),
                mod.anonymize_tester_id("tester-4"),
            ]
        )
        self.assertEqual(result, expected)
        self.assertEqual(len(result), 3)
        for digest in result:
            self.assertEqual(len(digest), 16)
            self.assertNotIn("tester-", digest)

    @unittest.skipUnless(HAS_CRYPTOGRAPHY, "cryptography not installed")
    def test_build_asc_jwt_signs_and_supports_raw_and_base64_pem(self) -> None:
        private_key = ec.generate_private_key(ec.SECP256R1())
        public_key = private_key.public_key()
        pem_bytes = private_key.private_bytes(
            encoding=serialization.Encoding.PEM,
            format=serialization.PrivateFormat.PKCS8,
            encryption_algorithm=serialization.NoEncryption(),
        )
        pem_text = pem_bytes.decode("utf-8")
        pem_b64 = base64.b64encode(pem_bytes).decode("ascii")

        for key_input in (pem_text, pem_text.replace("\n", "\\n"), pem_b64):
            token = mod.build_asc_jwt(
                key_id="KEY1234567",
                issuer_id="00000000-0000-0000-0000-000000000000",
                key_content=key_input,
                now=1_700_000_000,
                ttl_seconds=600,
            )
            header_b64, payload_b64, sig_b64 = token.split(".")
            header = json.loads(_b64url_decode(header_b64).decode("utf-8"))
            payload = json.loads(_b64url_decode(payload_b64).decode("utf-8"))
            raw_sig = _b64url_decode(sig_b64)

            self.assertEqual(header, {"alg": "ES256", "kid": "KEY1234567", "typ": "JWT"})
            self.assertEqual(
                payload,
                {
                    "iss": "00000000-0000-0000-0000-000000000000",
                    "iat": 1_700_000_000,
                    "exp": 1_700_000_600,
                    "aud": "appstoreconnect-v1",
                },
            )
            self.assertEqual(len(raw_sig), 64)
            r = int.from_bytes(raw_sig[:32], "big")
            s = int.from_bytes(raw_sig[32:], "big")
            der_sig = encode_dss_signature(r, s)
            public_key.verify(
                der_sig,
                f"{header_b64}.{payload_b64}".encode("ascii"),
                ec.ECDSA(hashes.SHA256()),
            )


if __name__ == "__main__":
    unittest.main()
