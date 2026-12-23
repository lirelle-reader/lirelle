#!/usr/bin/env python3
"""Generate platform-filtered beta changelogs from recent commits (#297).

Used during beta builds on `main` (before `release-please` cuts a stable release):
- Android Google Play Open Testing (`--track beta`): writes temporary (untracked)
  `fastlane/metadata/android/{en-US,fr-FR}/changelogs/<versionCode>.txt` (<= 500 chars).
- iOS TestFlight Public Beta: writes a plain-text changelog file (<= 3800 chars) passed via
  `TESTFLIGHT_CHANGELOG`.

Filters out platform-exclusive scopes and forbidden cross-platform terms so generated notes
always comply with Apple App Store / Google Play guidelines.
"""
import argparse
import re
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ANDROID_LIMIT = 500
IOS_LIMIT = 3800
ANDROID_ONLY_SCOPES = frozenset({'android', 'car', 'chromecast', 'fdroid', 'play'})
IOS_ONLY_SCOPES = frozenset({'ios', 'carplay', 'airplay', 'appstore', 'testflight'})

IOS_FORBIDDEN = (
    re.compile(r'\bandroid\b', re.I),
    re.compile(r'\bgoogle\s+play\b', re.I),
    re.compile(r'\bplay\s+store\b', re.I),
    re.compile(r'\bf-?droid\b', re.I),
    re.compile(r'\bchromecast\b', re.I),
    re.compile(r'\bandroid\s+auto\b', re.I),
    re.compile(r'\bapk\b', re.I),
    re.compile(r'\baab\b', re.I),
    re.compile(r'\bwear\s+os\b', re.I),
)

ANDROID_FORBIDDEN = (
    re.compile(r'\bios\b', re.I),
    re.compile(r'\bipados\b', re.I),
    re.compile(r'\bapp\s+store\b', re.I),
    re.compile(r'\btestflight\b', re.I),
    re.compile(r'\bcarplay\b', re.I),
    re.compile(r'\bairplay\b', re.I),
    re.compile(r'\biphone\b', re.I),
    re.compile(r'\bipad\b', re.I),
)

FALLBACK_NOTES = {
    'en-US': 'Beta build — fixes and improvements.\n',
    'fr-FR': 'Version bêta — corrections et améliorations.\n',
}

CONVENTIONAL_RE = re.compile(r'^(feat|fix|perf)(?:\(([^)]+)\))?!?:\s*(.+)$', re.I)


def find_previous_tag(cwd=ROOT):
    """Return the nearest reachable beta-* or v* tag before HEAD, or None."""
    res = subprocess.run(
        ['git', 'describe', '--tags', '--abbrev=0', '--match', 'beta-*', '--match', 'v*', 'HEAD^'],
        cwd=cwd, capture_output=True, text=True,
    )
    if res.returncode == 0 and res.stdout.strip():
        return res.stdout.strip()
    return None


def read_commit_subjects(since_tag=None, cwd=ROOT, max_fallback=20):
    """Return non-merge commit subjects since `since_tag` (or last `max_fallback` commits)."""
    cmd = ['git', 'log', '--no-merges', '--format=%s']
    if since_tag:
        cmd.append(f'{since_tag}..HEAD')
    else:
        cmd.extend(['-n', str(max_fallback), 'HEAD'])
    res = subprocess.run(cmd, cwd=cwd, capture_output=True, text=True)
    if res.returncode != 0:
        return []
    return [line.strip() for line in res.stdout.splitlines() if line.strip()]


def parse_commit_subject(subject):
    """Return (commit_type, scope_or_none, clean_text) or None for non-user-facing commits."""
    match = CONVENTIONAL_RE.match(subject.strip())
    if not match:
        return None
    commit_type = match.group(1).lower()
    scope = match.group(2).strip().lower() if match.group(2) else None
    text = re.sub(r'\s*\(#\d+\)\s*$', '', match.group(3)).strip()
    if not text:
        return None
    text = f'{text[0].upper()}{text[1:]}'
    return commit_type, scope, text


def build_beta_notes(subjects, platform, locale='en-US', limit=None):
    """Build platform-filtered plain-text beta notes from commit subjects."""
    if limit is None:
        limit = ANDROID_LIMIT if platform == 'android' else IOS_LIMIT
    excluded_scopes = IOS_ONLY_SCOPES if platform == 'android' else ANDROID_ONLY_SCOPES
    forbidden = ANDROID_FORBIDDEN if platform == 'android' else IOS_FORBIDDEN

    lines = []
    seen = set()
    for subject in subjects:
        parsed = parse_commit_subject(subject)
        if not parsed:
            continue
        _commit_type, scope, text = parsed
        if scope and scope in excluded_scopes:
            continue
        if any(pattern.search(text) for pattern in forbidden):
            continue
        if text in seen:
            continue
        seen.add(text)
        lines.append(f'• {text}')

    kept = []
    for line in lines:
        if len('\n'.join(kept + [line])) + 1 > limit:
            break
        kept.append(line)

    if not kept:
        return FALLBACK_NOTES[locale]
    return '\n'.join(kept) + '\n'


def write_android_beta_changelogs(android_metadata_dir, version_code, subjects):
    """Write temporary Android beta changelogs for en-US and fr-FR."""
    base = Path(android_metadata_dir)
    for locale in ('en-US', 'fr-FR'):
        target = base / locale / 'changelogs' / f'{version_code}.txt'
        target.parent.mkdir(parents=True, exist_ok=True)
        notes = build_beta_notes(subjects, platform='android', locale=locale)
        target.write_text(notes)
        print(f'{target}:\n{notes}')


def write_ios_beta_changelog(ios_out_path, subjects):
    """Write the iOS TestFlight beta changelog file."""
    target = Path(ios_out_path)
    target.parent.mkdir(parents=True, exist_ok=True)
    notes = build_beta_notes(subjects, platform='ios', locale='en-US')
    target.write_text(notes)
    print(f'{target}:\n{notes}')


def main(argv=None):
    parser = argparse.ArgumentParser(description='Generate platform-filtered beta changelogs from git commits.')
    parser.add_argument('--android-dir', help='Path to fastlane/metadata/android directory.')
    parser.add_argument('--version-code', help='Android versionCode for <versionCode>.txt filenames.')
    parser.add_argument('--ios-out', help='Output file path for iOS TestFlight beta changelog.')
    args = parser.parse_args(argv)

    since_tag = find_previous_tag()
    subjects = read_commit_subjects(since_tag)

    if args.android_dir:
        if not args.version_code:
            raise SystemExit('--version-code is required with --android-dir')
        write_android_beta_changelogs(args.android_dir, args.version_code, subjects)

    if args.ios_out:
        write_ios_beta_changelog(args.ios_out, subjects)


if __name__ == '__main__':
    main()
