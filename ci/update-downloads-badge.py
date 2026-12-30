#!/usr/bin/env python3
"""Aggregate cumulative Lirelle downloads and emit a Shields.io endpoint JSON.

Combines:
- GitHub Releases APK downloads (stable releases and dev-* pre-releases,
  preserving counts of pruned development pre-releases in state.json)
- Google Play Store cumulative "Install events" from the Play Console GCS bulk
  reports bucket (when PLAY_STATS_SERVICE_ACCOUNT_JSON and PLAY_STATS_BUCKET
  are configured; excludes update events)
- Apple App Store daily summary sales reports (first-time downloads and
  redownloads, excluding updates) via the App Store Connect API (when ASC_*
  secrets and ASC_VENDOR_NUMBER are configured)
- Apple TestFlight unique installed testers via the App Store Connect API (when
  ASC_* secrets are configured, persisting anonymized tester ID hashes so
  departed testers remain counted)
- Optional F-Droid download metrics (when FDROID_STATS_URL is configured)
"""

from __future__ import annotations

import argparse
import base64
import csv
import datetime as dt
import gzip
import hashlib
import io
import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from typing import Any

DEFAULT_REPO = "lirelle-reader/lirelle"
DEFAULT_PACKAGE = "app.tfdn.lirelle"
DEFAULT_APPLE_APP_ID = "6848706037"
USER_AGENT = "lirelle-downloads-badge"
PLAY_START_YEAR_MONTH = (2026, 11)
GCS_READ_ONLY_SCOPE = "https://www.googleapis.com/auth/devstorage.read_only"

ASC_API_BASE = "https://api.appstoreconnect.apple.com"
APPSTORE_START_DATE = dt.date(2026, 12, 1)
APPSTORE_MAX_LOOKBACK_DAYS = 365
APPSTORE_REFRESH_DAYS = 4
APPSTORE_DEFAULT_REPORT_VERSION = "1_1"
APPSTORE_DOWNLOAD_PRODUCT_TYPES = frozenset({"1", "1F", "1T", "3", "3F", "3T"})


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


def _parse_optional_int(raw_value: str | None) -> int | None:
    cleaned = (raw_value or "").strip().replace(",", "")
    if not cleaned:
        return None
    try:
        return int(cleaned)
    except ValueError:
        return None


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
            value = _parse_optional_int(row.get(events_col))
            if value is None:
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


def _b64url_encode(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode("ascii")


def build_asc_jwt(
    key_id: str,
    issuer_id: str,
    key_content: str,
    now: int | None = None,
    ttl_seconds: int = 900,
) -> str:
    """Create an ES256-signed App Store Connect API JWT."""
    from cryptography.hazmat.primitives import hashes, serialization
    from cryptography.hazmat.primitives.asymmetric import ec
    from cryptography.hazmat.primitives.asymmetric.utils import decode_dss_signature

    raw_key = key_content.strip()
    if "BEGIN" in raw_key:
        pem_bytes = raw_key.replace("\\n", "\n").encode("utf-8")
    else:
        pem_bytes = base64.b64decode(raw_key)

    private_key = serialization.load_pem_private_key(pem_bytes, password=None)
    if not isinstance(private_key, ec.EllipticCurvePrivateKey):
        raise ValueError("App Store Connect private key must be an EC key")

    issued_at = int(time.time()) if now is None else int(now)
    header = {"alg": "ES256", "kid": key_id, "typ": "JWT"}
    payload = {
        "iss": issuer_id,
        "iat": issued_at,
        "exp": issued_at + ttl_seconds,
        "aud": "appstoreconnect-v1",
    }

    header_b64 = _b64url_encode(json.dumps(header, separators=(",", ":")).encode("utf-8"))
    payload_b64 = _b64url_encode(json.dumps(payload, separators=(",", ":")).encode("utf-8"))
    signing_input = f"{header_b64}.{payload_b64}".encode("ascii")

    der_signature = private_key.sign(signing_input, ec.ECDSA(hashes.SHA256()))
    r, s = decode_dss_signature(der_signature)
    raw_signature = r.to_bytes(32, "big") + s.to_bytes(32, "big")

    return f"{header_b64}.{payload_b64}.{_b64url_encode(raw_signature)}"


def parse_appstore_sales_report(raw_bytes: bytes, app_id: str) -> int:
    """Sum App Store download units (first-time and redownloads, excluding updates) for app_id."""
    data = gzip.decompress(raw_bytes) if raw_bytes.startswith(b"\x1f\x8b") else raw_bytes
    text = data.decode("utf-8-sig")
    lines = [line for line in text.splitlines() if line.strip()]
    if not lines:
        return 0

    reader = csv.DictReader(io.StringIO("\n".join(lines)), delimiter="\t")
    if not reader.fieldnames:
        return 0

    header_map = {name.strip().lower(): name for name in reader.fieldnames if name}
    app_col = header_map.get("apple identifier")
    type_col = header_map.get("product type identifier")
    units_col = header_map.get("units")
    if not (app_col and type_col and units_col):
        return 0

    total = 0
    for row in reader:
        if (row.get(app_col) or "").strip() != app_id:
            continue
        product_type = (row.get(type_col) or "").strip().upper()
        if product_type not in APPSTORE_DOWNLOAD_PRODUCT_TYPES:
            continue
        units = _parse_optional_int(row.get(units_col))
        if units is not None and units > 0:
            total += units
    return total


def extract_latest_report_version(error_body: str) -> str | None:
    """Extract the expected sales report schema version from an ASC 400 error body."""
    match = re.search(r"latest version for this report is \[?(\d+_\d+)\]?", error_body, re.IGNORECASE)
    return match.group(1) if match else None


def iter_appstore_dates_to_fetch(
    prev_daily: dict[str, int],
    today: dt.date,
    start_date: dt.date = APPSTORE_START_DATE,
) -> list[dt.date]:
    """Return sorted report dates that need fetching (missing days + recent refresh window)."""
    earliest = max(start_date, today - dt.timedelta(days=APPSTORE_MAX_LOOKBACK_DAYS))
    latest = today - dt.timedelta(days=1)
    if earliest > latest:
        return []

    refresh_cutoff = today - dt.timedelta(days=APPSTORE_REFRESH_DAYS)
    dates: list[dt.date] = []
    current = earliest
    while current <= latest:
        if current >= refresh_cutoff or current.isoformat() not in prev_daily:
            dates.append(current)
        current += dt.timedelta(days=1)
    return dates


def fetch_appstore_downloads(
    jwt_token: str,
    vendor_number: str,
    app_id: str,
    prev_daily: dict[str, int],
    today: dt.date | None = None,
) -> dict[str, int]:
    """Fetch daily App Store summary sales reports and merge counts into prev_daily."""
    merged = {str(date_str): int(count) for date_str, count in prev_daily.items()}
    today_date = dt.datetime.now(dt.timezone.utc).date() if today is None else today
    refresh_cutoff = today_date - dt.timedelta(days=APPSTORE_REFRESH_DAYS)
    version = APPSTORE_DEFAULT_REPORT_VERSION

    headers = {
        "Authorization": f"Bearer {jwt_token}",
        "Accept": "application/a-gzip",
        "User-Agent": USER_AGENT,
    }

    for report_date in iter_appstore_dates_to_fetch(merged, today_date):
        date_str = report_date.isoformat()
        for attempt in range(2):
            params = {
                "filter[frequency]": "DAILY",
                "filter[reportDate]": date_str,
                "filter[reportSubType]": "SUMMARY",
                "filter[reportType]": "SALES",
                "filter[vendorNumber]": vendor_number,
                "filter[version]": version,
            }
            query = urllib.parse.urlencode(params, safe="[]")
            url = f"{ASC_API_BASE}/v1/salesReports?{query}"
            request = urllib.request.Request(url, headers=headers)
            try:
                with urllib.request.urlopen(request, timeout=30) as response:
                    payload = response.read()
                units = parse_appstore_sales_report(payload, app_id)
                merged[date_str] = max(merged.get(date_str, 0), units)
                break
            except urllib.error.HTTPError as exc:
                if exc.code == 400 and attempt == 0:
                    error_body = ""
                    try:
                        error_body = exc.read().decode("utf-8", errors="replace")
                    except OSError:
                        pass
                    latest_version = extract_latest_report_version(error_body)
                    if latest_version and latest_version != version:
                        version = latest_version
                        continue
                    raise
                if exc.code == 404:
                    if report_date < refresh_cutoff:
                        merged.setdefault(date_str, 0)
                    break
                raise

    return dict(sorted(merged.items()))


def anonymize_tester_id(tester_id: str) -> str:
    """Return a short SHA-256 digest so raw Apple tester IDs are never stored publicly."""
    return hashlib.sha256(tester_id.encode("utf-8")).hexdigest()[:16]


def _asc_get_json(url: str, headers: dict[str, str]) -> dict[str, Any]:
    request = urllib.request.Request(url, headers=headers)
    with urllib.request.urlopen(request, timeout=30) as response:
        return json.loads(response.read().decode("utf-8"))


def fetch_testflight_testers(
    jwt_token: str,
    app_id: str,
    prev_testers: list[str],
) -> list[str]:
    """Fetch TestFlight testers in INSTALLED state and merge anonymized ID hashes."""
    seen = {str(item).strip() for item in prev_testers if str(item).strip()}
    headers = {
        "Authorization": f"Bearer {jwt_token}",
        "Accept": "application/json",
        "User-Agent": USER_AGENT,
    }

    encoded_app_id = urllib.parse.quote(app_id, safe="")
    next_url: str | None = (
        f"{ASC_API_BASE}/v1/betaTesters?filter[apps]={encoded_app_id}"
        "&fields[betaTesters]=state&limit=200"
    )
    while next_url:
        page = _asc_get_json(next_url, headers)
        page_data = page.get("data", [])
        if isinstance(page_data, list):
            for item in page_data:
                if not isinstance(item, dict):
                    continue
                tester_id = str(item.get("id") or "").strip()
                if not tester_id:
                    continue
                attrs = item.get("attributes") if isinstance(item.get("attributes"), dict) else {}
                if str(attrs.get("state") or "").upper() == "INSTALLED":
                    seen.add(anonymize_tester_id(tester_id))
        links = page.get("links")
        next_url = links.get("next") if isinstance(links, dict) else None

    return sorted(seen)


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


def _read_http_error_summary(exc: urllib.error.HTTPError) -> str:
    try:
        body = exc.read().decode("utf-8", errors="replace").strip()
    except OSError:
        return ""
    return " ".join(body.split())[:300]


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--badge-out", type=Path, required=True, help="Output path for Shields.io JSON")
    parser.add_argument("--state-file", type=Path, required=True, help="Input/output path for state JSON")
    parser.add_argument("--repo", default=os.environ.get("GITHUB_REPOSITORY", DEFAULT_REPO))
    parser.add_argument("--package", default=os.environ.get("PLAY_PACKAGE_NAME", DEFAULT_PACKAGE))
    parser.add_argument("--apple-app-id", default=os.environ.get("APPLE_APP_ID", DEFAULT_APPLE_APP_ID))
    args = parser.parse_args(argv)

    prev_state = load_state(args.state_file)
    prev_sources = prev_state.get("sources", {})
    prev_gh_releases = prev_state.get("github_releases", {})
    prev_appstore_daily = {str(k): int(v) for k, v in prev_state.get("appstore_daily", {}).items()}
    prev_testflight_testers = [str(item) for item in prev_state.get("testflight_testers", [])]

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

    asc_key_id = os.environ.get("ASC_KEY_ID", "").strip()
    asc_issuer_id = os.environ.get("ASC_ISSUER_ID", "").strip()
    asc_key_content = os.environ.get("ASC_KEY_CONTENT", "").strip()
    asc_vendor_number = os.environ.get("ASC_VENDOR_NUMBER", "").strip()

    merged_appstore_daily = dict(prev_appstore_daily)
    merged_testflight_testers = sorted(set(prev_testflight_testers))

    if asc_key_id and asc_issuer_id and asc_key_content:
        asc_jwt = build_asc_jwt(asc_key_id, asc_issuer_id, asc_key_content)

        if asc_vendor_number:
            try:
                merged_appstore_daily = fetch_appstore_downloads(
                    asc_jwt,
                    asc_vendor_number,
                    args.apple_app_id,
                    prev_appstore_daily,
                )
            except urllib.error.HTTPError as exc:
                if exc.code in {401, 403}:
                    detail = _read_http_error_summary(exc)
                    print(
                        f"::warning::App Store sales reports returned HTTP {exc.code}; "
                        f"keeping previous App Store state. {detail}",
                        file=sys.stderr,
                    )
                else:
                    raise
        else:
            print(
                "Warning: ASC_VENDOR_NUMBER is unset; keeping previous App Store total.",
                file=sys.stderr,
            )

        try:
            merged_testflight_testers = fetch_testflight_testers(
                asc_jwt,
                args.apple_app_id,
                prev_testflight_testers,
            )
        except urllib.error.HTTPError as exc:
            if exc.code in {401, 403}:
                detail = _read_http_error_summary(exc)
                print(
                    f"::warning::TestFlight beta testers returned HTTP {exc.code}; "
                    f"keeping previous TestFlight state. {detail}",
                    file=sys.stderr,
                )
            else:
                raise
    else:
        print(
            "Warning: ASC_KEY_ID, ASC_ISSUER_ID, or ASC_KEY_CONTENT is unset; "
            "keeping previous App Store and TestFlight totals.",
            file=sys.stderr,
        )

    appstore_total = (
        sum(merged_appstore_daily.values())
        if merged_appstore_daily
        else int(prev_sources.get("appstore", 0))
    )
    testflight_total = (
        len(merged_testflight_testers)
        if merged_testflight_testers
        else int(prev_sources.get("testflight", 0))
    )

    fdroid_url = os.environ.get("FDROID_STATS_URL", "").strip()
    if fdroid_url:
        fdroid_total = max(int(prev_sources.get("fdroid", 0)), fetch_fdroid_downloads(fdroid_url))
    else:
        fdroid_total = int(prev_sources.get("fdroid", 0))

    total = github_total + play_total + fdroid_total + appstore_total + testflight_total
    badge = build_badge_payload(total)
    new_sources = {
        "github": github_total,
        "play": play_total,
        "fdroid": fdroid_total,
        "appstore": appstore_total,
        "testflight": testflight_total,
    }
    unchanged = (
        prev_state.get("total") == total
        and prev_state.get("sources") == new_sources
        and prev_state.get("github_releases") == merged_gh_releases
        and prev_appstore_daily == merged_appstore_daily
        and sorted(set(prev_testflight_testers)) == merged_testflight_testers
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
        "appstore_daily": merged_appstore_daily,
        "testflight_testers": merged_testflight_testers,
    }

    args.badge_out.parent.mkdir(parents=True, exist_ok=True)
    args.state_file.parent.mkdir(parents=True, exist_ok=True)
    args.badge_out.write_text(json.dumps(badge, indent=2) + "\n", encoding="utf-8")
    args.state_file.write_text(json.dumps(new_state, indent=2) + "\n", encoding="utf-8")

    print(
        "Downloads updated: "
        f"total={total} ("
        f"github={github_total}, "
        f"play={play_total}, "
        f"fdroid={fdroid_total}, "
        f"appstore={appstore_total}, "
        f"testflight={testflight_total}"
        f") -> {badge['message']}"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
