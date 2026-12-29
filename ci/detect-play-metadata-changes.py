#!/usr/bin/env python3
"""Track synced Google Play store listing assets via SHA-256 content hashes.

Used by `release.yml` and `play-publish.yml` with a `state.json` file persisted on the orphan
`play-store-state` branch. Comparing against hashes recorded only after a successful
`fastlane supply` upload ensures:
- Unchanged listing metadata, graphics, or screenshots are skipped on app-only releases.
- Failed or disabled Play uploads never advance the baseline, so the next release retries.
- Suffixed prerelease tags (e.g. `v1.1.0-rc.1`) can never mask unpublished listing changes.

Changelogs (`<locale>/changelogs/*.txt`) are intentionally ignored here because they belong to
the uploaded AAB release rather than the main store listing.
"""
import argparse
import hashlib
import json
import sys
from pathlib import Path, PurePosixPath

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_METADATA_DIR = 'fastlane/metadata/android'
BUCKETS = ('metadata', 'images', 'screenshots')
STATE_VERSION = 1


def classify_relative_path(rel_path):
    """Return the tuple of asset buckets affected by a path relative to `metadata_dir`."""
    parts = PurePosixPath(rel_path).parts
    if not parts:
        return ()

    if len(parts) >= 2 and parts[1] == 'changelogs':
        return ()
    if len(parts) == 2 and parts[1].endswith('.txt'):
        return ('metadata',)
    if len(parts) == 3 and parts[1] == 'images':
        return ('images',)
    if len(parts) >= 4 and parts[1] == 'images':
        return ('screenshots',)
    if len(parts) >= 2 and parts[1] == 'images':
        # Fail-safe for unexpected layout inside images/.
        return ('images', 'screenshots')
    # Fail-safe for unexpected files under fastlane/metadata/android/.
    return ('metadata',)


def compute_bucket_hashes(metadata_dir=DEFAULT_METADATA_DIR, root=ROOT):
    """Compute deterministic SHA-256 digests for metadata, images, and screenshots."""
    base = Path(root) / metadata_dir
    entries = {bucket: [] for bucket in BUCKETS}

    if base.is_dir():
        for file_path in base.rglob('*'):
            if not file_path.is_file():
                continue
            rel_posix = file_path.relative_to(base).as_posix()
            for bucket in classify_relative_path(rel_posix):
                entries[bucket].append((rel_posix, file_path))

    hashes = {}
    for bucket in BUCKETS:
        digest = hashlib.sha256()
        for rel_posix, file_path in sorted(entries[bucket], key=lambda item: item[0]):
            data = file_path.read_bytes()
            digest.update(rel_posix.encode('utf-8'))
            digest.update(b'\0')
            digest.update(str(len(data)).encode('ascii'))
            digest.update(b'\0')
            digest.update(data)
            digest.update(b'\0')
        hashes[bucket] = digest.hexdigest()

    return hashes


def load_state(state_file):
    """Load recorded state dict from `state_file`, or return None if missing or invalid."""
    if not state_file:
        return None
    path = Path(state_file)
    try:
        data = json.loads(path.read_text(encoding='utf-8'))
    except (OSError, json.JSONDecodeError):
        return None
    if not isinstance(data, dict) or data.get('version') != STATE_VERSION:
        return None
    return data


def write_state(state_file, hashes):
    """Write versioned bucket hashes to `state_file`."""
    path = Path(state_file)
    path.parent.mkdir(parents=True, exist_ok=True)
    payload = {'version': STATE_VERSION, **{bucket: hashes[bucket] for bucket in BUCKETS}}
    path.write_text(json.dumps(payload, indent=2, sort_keys=True) + '\n', encoding='utf-8')


def detect_skip_flags(state_file=None, metadata_dir=DEFAULT_METADATA_DIR, root=ROOT):
    """Return (skip_flags, current_hashes, recorded_state).

    Fails safe (all skip flags False) when `state_file` is missing or invalid.
    """
    current = compute_bucket_hashes(metadata_dir=metadata_dir, root=root)
    recorded = load_state(state_file)
    if recorded is None:
        return {bucket: False for bucket in BUCKETS}, current, None

    skip = {
        bucket: isinstance(recorded.get(bucket), str) and recorded[bucket] == current[bucket]
        for bucket in BUCKETS
    }
    return skip, current, recorded


def _bool_str(value):
    return 'true' if value else 'false'


def main(argv=None):
    parser = argparse.ArgumentParser(
        description='Compare or record SHA-256 hashes of Google Play store listing assets.',
    )
    parser.add_argument('--metadata-dir', default=DEFAULT_METADATA_DIR, help='Android Fastlane metadata directory.')
    parser.add_argument('--state-file', help='Path to the persisted state.json file.')
    parser.add_argument('--format', choices=('env', 'flags'), default='env', help='Output format (default: env).')
    parser.add_argument(
        '--write-state',
        action='store_true',
        help='Write current asset hashes to --state-file after a successful upload.',
    )
    args = parser.parse_args(argv)

    if args.write_state:
        if not args.state_file:
            parser.error('--state-file is required with --write-state')
        hashes = compute_bucket_hashes(metadata_dir=args.metadata_dir)
        write_state(args.state_file, hashes)
        print(f'Recorded Play Store listing hashes to {args.state_file}.', file=sys.stderr)
        return

    skip, _current, recorded = detect_skip_flags(
        state_file=args.state_file,
        metadata_dir=args.metadata_dir,
    )

    if recorded is None:
        print('No valid Play Store state found; uploading all store listing assets (fail-safe).', file=sys.stderr)
    else:
        print(
            f'state={args.state_file} '
            f'skip_metadata={_bool_str(skip["metadata"])} '
            f'skip_images={_bool_str(skip["images"])} '
            f'skip_screenshots={_bool_str(skip["screenshots"])}',
            file=sys.stderr,
        )

    if args.format == 'env':
        print(f'SKIP_UPLOAD_METADATA={_bool_str(skip["metadata"])}')
        print(f'SKIP_UPLOAD_IMAGES={_bool_str(skip["images"])}')
        print(f'SKIP_UPLOAD_SCREENSHOTS={_bool_str(skip["screenshots"])}')
    else:
        print(
            f'--skip_upload_metadata {_bool_str(skip["metadata"])} '
            f'--skip_upload_images {_bool_str(skip["images"])} '
            f'--skip_upload_screenshots {_bool_str(skip["screenshots"])}',
        )


if __name__ == '__main__':
    main()
