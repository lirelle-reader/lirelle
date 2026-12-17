#!/usr/bin/env python3
"""Unit tests for ci/update-downloads-badge.py."""

from __future__ import annotations

import importlib.util
import unittest
from pathlib import Path

MODULE_PATH = Path(__file__).resolve().parent / "update-downloads-badge.py"
SPEC = importlib.util.spec_from_file_location("update_downloads_badge", MODULE_PATH)
assert SPEC is not None and SPEC.loader is not None
mod = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(mod)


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
            "2026-11-30,app.tfdn.lirelle,3,5,1\n"
            "2026-12-01,app.tfdn.lirelle,8,10,2\n"
        ).encode("utf-8-sig")

        # 2026-11-29 (7) + 2026-11-30 updated to (5) + 2026-12-01 (10) = 22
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


if __name__ == "__main__":
    unittest.main()
