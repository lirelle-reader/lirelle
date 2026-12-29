#!/usr/bin/env python3
"""Detect Google Play store metadata, graphic, and screenshot changes since the previous release tag.

Used by `release.yml` and `play-publish.yml` to pass accurate `--skip_upload_metadata`,
`--skip_upload_images`, and `--skip_upload_screenshots` flags to `fastlane supply` so unchanged
store listings are not re-written on Google Play during app-only releases.

Changelogs (`<locale>/changelogs/*.txt`) are intentionally ignored here because they belong to
the uploaded AAB release rather than the main store listing.
"""
import argparse
import subprocess
import sys
from pathlib import Path, PurePosixPath

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_METADATA_DIR = 'fastlane/metadata/android'
RELEASE_TAG_PATTERN = 'v[0-9]*.[0-9]*.[0-9]*'


def find_previous_release_tag(head='HEAD', cwd=ROOT):
    """Return the nearest reachable vX.Y.Z tag strictly before `head`, or None."""
    res = subprocess.run(
        ['git', 'describe', '--tags', '--abbrev=0', '--match', RELEASE_TAG_PATTERN, f'{head}^'],
        cwd=cwd, capture_output=True, text=True,
    )
    if res.returncode == 0 and res.stdout.strip():
        return res.stdout.strip()
    return None


def list_changed_files(base_ref, head='HEAD', metadata_dir=DEFAULT_METADATA_DIR, cwd=ROOT):
    """Return changed file paths under `metadata_dir` between `base_ref` and `head`, or None on error."""
    res = subprocess.run(
        ['git', 'diff', '--no-renames', '--name-only', f'{base_ref}..{head}', '--', metadata_dir],
        cwd=cwd, capture_output=True, text=True,
    )
    if res.returncode != 0:
        return None
    return [line.strip() for line in res.stdout.splitlines() if line.strip()]


def classify_changes(changed_paths, metadata_dir=DEFAULT_METADATA_DIR):
    """Classify changed paths under `metadata_dir` into metadata, images, and screenshots booleans."""
    changed = {'metadata': False, 'images': False, 'screenshots': False}
    prefix = PurePosixPath(metadata_dir)

    for raw_path in changed_paths:
        path = PurePosixPath(raw_path)
        try:
            rel = path.relative_to(prefix)
        except ValueError:
            continue
        parts = rel.parts
        if not parts:
            continue

        if len(parts) >= 2 and parts[1] == 'changelogs':
            continue
        if len(parts) == 2 and parts[1].endswith('.txt'):
            changed['metadata'] = True
        elif len(parts) == 3 and parts[1] == 'images':
            changed['images'] = True
        elif len(parts) >= 4 and parts[1] == 'images':
            changed['screenshots'] = True
        elif len(parts) >= 2 and parts[1] == 'images':
            # Fail-safe for unexpected layout inside images/.
            changed['images'] = True
            changed['screenshots'] = True
        else:
            # Fail-safe for unexpected files under fastlane/metadata/android/.
            changed['metadata'] = True

    return changed


def detect_skip_flags(base_ref=None, head='HEAD', metadata_dir=DEFAULT_METADATA_DIR, cwd=ROOT):
    """Return (skip_flags, resolved_base, changed_files).

    Fails safe (all skip flags False) if no previous release tag exists or git diff fails.
    """
    resolved_base = base_ref or find_previous_release_tag(head=head, cwd=cwd)
    if resolved_base is None:
        return {'metadata': False, 'images': False, 'screenshots': False}, None, None

    changed_files = list_changed_files(resolved_base, head=head, metadata_dir=metadata_dir, cwd=cwd)
    if changed_files is None:
        return {'metadata': False, 'images': False, 'screenshots': False}, resolved_base, None

    changed = classify_changes(changed_files, metadata_dir=metadata_dir)
    skip = {key: not value for key, value in changed.items()}
    return skip, resolved_base, changed_files


def _bool_str(value):
    return 'true' if value else 'false'


def main(argv=None):
    parser = argparse.ArgumentParser(
        description='Detect Google Play metadata, graphic, and screenshot changes since the previous release tag.',
    )
    parser.add_argument('--base', help='Base git ref/tag (defaults to nearest reachable vX.Y.Z tag before --head).')
    parser.add_argument('--head', default='HEAD', help='Head git ref (default: HEAD).')
    parser.add_argument('--metadata-dir', default=DEFAULT_METADATA_DIR, help='Android Fastlane metadata directory.')
    parser.add_argument('--format', choices=('env', 'flags'), default='env', help='Output format (default: env).')
    args = parser.parse_args(argv)

    skip, resolved_base, changed_files = detect_skip_flags(
        base_ref=args.base,
        head=args.head,
        metadata_dir=args.metadata_dir,
    )

    if resolved_base is None:
        print('No previous vX.Y.Z release tag found; uploading all store listing assets (fail-safe).', file=sys.stderr)
    elif changed_files is None:
        print(
            f'git diff failed against {resolved_base}; uploading all store listing assets (fail-safe).',
            file=sys.stderr,
        )
    else:
        print(
            f'base={resolved_base} head={args.head} changed={len(changed_files)} '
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
