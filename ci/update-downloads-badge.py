#!/usr/bin/env python3
"""Aggregate cumulative Lirelle downloads and emit a Shields.io endpoint JSON.

Combines:
- GitHub Releases APK downloads (stable releases and dev-* pre-releases,
  preserving counts of pruned development pre-releases in state.json)
- Google Play Store cumulative "Install events" from the Play Console GCS bulk
  reports bucket (when PLAY_STATS_SERVICE_ACCOUNT_JSON and PLAY_STATS_BUCKET
  are configured)
- Optional F-Droid download metrics (when FDROID_STATS_URL is configured)
"""

from __future__ import annotations

import argparse
import csv
import datetime as dt
import io
import json
import os
import sys
import urllib.error
import urllib.request
from pathlib import Path
from typing import Any

DEFAULT_REPO = "lirelle-reader/lirelle"
DEFAULT_PACKAGE = "app.tfdn.lirelle"
USER_AGENT = "lirelle-downloads-badge"
PLAY_START_YEAR_MONTH = (2026, 11)
GCS_READ_ONLY_SCOPE = "https://www.googleapis.com/auth/devstorage.read_only"


def format_count(count: int) -> str:
    """Format a non-negative download count in compact Shields.io style."""
    if count < 0:
        count = 0
    if count < 1_000:
        return str(count)
    if count < 999_950:
        formatted = f"{count / 1_000:.1f}".rstrip("0").rstrip(".")
        return f"{formatted}k"
    formatted = f"{count / 1_000_000:.1f}".rstrip("0").rstrip(".")
    return f"{formatted}M"


def normalize_bucket_name(raw_bucket: str) -> str:
    """Accept either a bare bucket name or a gs://bucket[/...] URI."""
    bucket = raw_bucket.strip()
    if bucket.startswith("gs://"):
        bucket = bucket[len("gs://") :]
    return bucket.split("/", 1)[0].strip()


def decode_play_csv(raw_bytes: bytes) -> str:
    """Decode a Google Play Console CSV report (UTF-16LE/BE or UTF-8)."""
    if raw_bytes.startswith((b"\xff\xfe", b"\xfe\xff")) or b"\x00" in raw_bytes[:200]:
        return raw_bytes.decode("utf-16")
    return raw_bytes.decode("utf-8-sig")


def parse_play_install_events(csv_blobs: list[bytes]) -> int:
    """Sum daily 'Install events' across Play Console overview CSV reports."""
    daily_events: dict[str, int] = {}
    anonymous_total = 0

    for raw_bytes in csv_blobs:
        text = decode_play_csv(raw_bytes)
        lines = [line for line in text.splitlines() if line.strip()]
        if not lines:
            continue

        delimiter = "\t" if "\t" in lines[0] and "," not in lines[0] else ","
        reader = csv.DictReader(io.StringIO("\n".join(lines)), delimiter=delimiter)
        if not reader.fieldnames:
            continue

        header_map = {name.strip().lower(): name for name in reader.fieldnames if name}
        events_col = header_map.get("install events")
        if events_col is None:
            continue
        date_col = header_map.get("date")

        for row in reader:
            raw_val = (row.get(events_col) or "").strip().replace(",", "")
            if not raw_val:
                continue
            try:
                value = int(raw_val)
            except ValueError:
                continue
            if date_col and (date_val := (row.get(date_col) or "").strip()):
                daily_events[date_val] = value
            else:
                anonymous_total += value

    return sum(daily_events.values()) + anonymous_total


def fetch_github_release_downloads(repo: str, token: str | None) -> dict[str, int]:
    """Fetch APK download counts for every non-draft GitHub release."""
    counts: dict[str, int] = {}
    page = 1

    while True:
        url = f"https://api.github.com/repos/{repo}/releases?per_page=100&page={page}"
        headers = {
            "Accept": "application/vnd.github+json",
            "User-Agent": USER_AGENT,
        }
        if token:
            headers["Authorization"] = f"Bearer {token}"

        request = urllib.request.Request(url, headers=headers)
        with urllib.request.urlopen(request, timeout=30) as response:
            releases = json.loads(response.read().decode("utf-8"))

        if not releases:
            break

        for release in releases:
            if release.get("draft"):
                continue
            tag = release.get("tag_name")
            if not tag:
                continue
            apk_downloads = sum(
                int(asset.get("download_count", 0))
                for asset in release.get("assets", [])
                if str(asset.get("name", "")).lower().endswith(".apk")
            )
            counts[tag] = apk_downloads

        if len(releases) < 100:
            break
        page += 1

    return counts


def merge_github_releases(previous: dict[str, int], current: dict[str, int]) -> dict[str, int]:
    """Merge release download counts using high-water marks so pruned dev-* releases are kept."""
    merged = {str(tag): int(count) for tag, count in previous.items()}
    for tag, count in current.items():
        merged[tag] = max(merged.get(tag, 0), int(count))
    return dict(sorted(merged.items()))


def iter_report_months(start: tuple[int, int], end: tuple[int, int]) -> list[str]:
    """Return YYYYMM strings inclusively from start (year, month) to end (year, month)."""
    months: list[str] = []
    year, month = start
    end_year, end_month = end
    while (year, month) <= (end_year, end_month):
        months.append(f"{year:04d}{month:02d}")
        if month == 12:
            year += 1
            month = 1
        else:
            month += 1
    return months


def fetch_play_downloads(
    service_account_json: str,
    bucket_name: str,
    package_name: str,
) -> int:
    """Read monthly installs overview CSVs from the Play Console GCS bucket."""
    from google.api_core.exceptions import Forbidden, NotFound
    from google.cloud import storage  # Lazy import: optional when Play creds are unset.
    from google.oauth2 import service_account

    normalized_bucket = normalize_bucket_name(bucket_name)
    prefix = f"stats/installs/installs_{package_name}_"

    sa_info = json.loads(service_account_json)
    creds = service_account.Credentials.from_service_account_info(
        sa_info,
        scopes=[GCS_READ_ONLY_SCOPE],
    )
    client = storage.Client(credentials=creds, project=sa_info.get("project_id"))
    bucket = client.bucket(normalized_bucket)

    csv_payloads: list[bytes] = []
    try:
        blobs = sorted(
            (
                blob
                for blob in bucket.list_blobs(prefix=prefix)
                if blob.name.endswith("_overview.csv")
            ),
            key=lambda b: b.name,
        )
        csv_payloads = [blob.download_as_bytes() for blob in blobs]
    except Forbidden:
        print(
            "storage.objects.list denied on Play bucket; falling back to direct monthly CSV reads.",
            file=sys.stderr,
        )
        now = dt.datetime.now(dt.timezone.utc)
        for ym in iter_report_months(PLAY_START_YEAR_MONTH, (now.year, now.month)):
            blob = bucket.blob(f"{prefix}{ym}_overview.csv")
            try:
                csv_payloads.append(blob.download_as_bytes())
            except NotFound:
                continue

    return parse_play_install_events(csv_payloads)


def fetch_fdroid_downloads(stats_url: str) -> int:
    """Fetch total F-Droid downloads from a JSON metrics endpoint."""
    request = urllib.request.Request(stats_url, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(request, timeout=30) as response:
        payload = json.loads(response.read().decode("utf-8"))
    if isinstance(payload, dict) and "total_downloads" in payload:
        return int(payload["total_downloads"])
    raise ValueError(f"Unexpected F-Droid stats payload from {stats_url}")


def load_state(state_path: Path) -> dict[str, Any]:
    if not state_path.exists():
        return {}
    return json.loads(state_path.read_text(encoding="utf-8"))


def build_badge_payload(total: int) -> dict[str, Any]:
    return {
        "schemaVersion": 1,
        "label": "downloads",
        "message": format_count(total),
        "color": "blue",
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--badge-out", type=Path, required=True, help="Output path for Shields.io JSON")
    parser.add_argument("--state-file", type=Path, required=True, help="Input/output path for state JSON")
    parser.add_argument("--repo", default=os.environ.get("GITHUB_REPOSITORY", DEFAULT_REPO))
    parser.add_argument("--package", default=os.environ.get("PLAY_PACKAGE_NAME", DEFAULT_PACKAGE))
    args = parser.parse_args(argv)

    prev_state = load_state(args.state_file)
    prev_sources = prev_state.get("sources", {})
    prev_gh_releases = prev_state.get("github_releases", {})

    gh_token = os.environ.get("GH_TOKEN") or os.environ.get("GITHUB_TOKEN")
    current_gh_releases = fetch_github_release_downloads(args.repo, gh_token)
    merged_gh_releases = merge_github_releases(prev_gh_releases, current_gh_releases)
    github_total = sum(merged_gh_releases.values())

    play_sa_json = os.environ.get("PLAY_STATS_SERVICE_ACCOUNT_JSON", "").strip()
    play_bucket = os.environ.get("PLAY_STATS_BUCKET", "").strip()
    if play_sa_json and play_bucket:
        play_total = fetch_play_downloads(play_sa_json, play_bucket, args.package)
    else:
        play_total = int(prev_sources.get("play", 0))
        print(
            "Warning: PLAY_STATS_SERVICE_ACCOUNT_JSON or PLAY_STATS_BUCKET is unset; "
            f"keeping Play total at {play_total}.",
            file=sys.stderr,
        )

    fdroid_url = os.environ.get("FDROID_STATS_URL", "").strip()
    if fdroid_url:
        fdroid_total = max(int(prev_sources.get("fdroid", 0)), fetch_fdroid_downloads(fdroid_url))
    else:
        fdroid_total = int(prev_sources.get("fdroid", 0))

    total = github_total + play_total + fdroid_total
    badge = build_badge_payload(total)
    new_sources = {
        "github": github_total,
        "play": play_total,
        "fdroid": fdroid_total,
    }
    unchanged = (
        prev_state.get("total") == total
        and prev_state.get("sources") == new_sources
        and prev_state.get("github_releases") == merged_gh_releases
    )
    updated_at = (
        prev_state["updated_at"]
        if unchanged and "updated_at" in prev_state
        else dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    )
    new_state = {
        "updated_at": updated_at,
        "total": total,
        "sources": new_sources,
        "github_releases": merged_gh_releases,
    }

    args.badge_out.parent.mkdir(parents=True, exist_ok=True)
    args.state_file.parent.mkdir(parents=True, exist_ok=True)
    args.badge_out.write_text(json.dumps(badge, indent=2) + "\n", encoding="utf-8")
    args.state_file.write_text(json.dumps(new_state, indent=2) + "\n", encoding="utf-8")

    print(
        f"Downloads updated: total={total} (github={github_total}, play={play_total}, fdroid={fdroid_total}) "
        f"-> {badge['message']}"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
