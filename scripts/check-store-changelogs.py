#!/usr/bin/env python3
"""Validate Android (Google Play / F-Droid) and iOS (App Store) store changelogs (#286).

Checks run on every pull request:
- iOS release_notes.txt (en-US, fr-FR): non-empty, <= 4000 chars, no Apple-forbidden cross-platform terms
  (Guideline 2.3.10: Android, Google Play, F-Droid, Chromecast, Android Auto, APK, AAB, Wear OS).
- Android changelogs/*.txt (en-US, fr-FR): non-empty, <= 500 chars, no iOS-only terms (iOS, iPadOS, App Store,
  TestFlight, CarPlay, AirPlay, iPhone, iPad).

Additional checks on release PRs (when --release-pr is passed or GITHUB_HEAD_REF == 'release-please--branches--main'):
- Both Android en-US and fr-FR changelogs exist for lirelle.versionCode.
- Neither Android nor iOS fr-FR notes remain identical to en-US (catches untranslated drafts).
- Both iOS en-US and fr-FR release_notes.txt were updated from origin/main (unless set to the generic fallback).
"""
import argparse
import os
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ANDROID_LIMIT = 500
IOS_LIMIT = 4000
LOCALES = ('en-US', 'fr-FR')

IOS_FORBIDDEN = (
    (re.compile(r'\bandroid\b', re.I), 'Android'),
    (re.compile(r'\bgoogle\s+play\b', re.I), 'Google Play'),
    (re.compile(r'\bplay\s+store\b', re.I), 'Play Store'),
    (re.compile(r'\bf-?droid\b', re.I), 'F-Droid'),
    (re.compile(r'\bchromecast\b', re.I), 'Chromecast'),
    (re.compile(r'\bandroid\s+auto\b', re.I), 'Android Auto'),
    (re.compile(r'\bapk\b', re.I), 'APK'),
    (re.compile(r'\baab\b', re.I), 'AAB'),
    (re.compile(r'\bwear\s+os\b', re.I), 'Wear OS'),
)

ANDROID_FORBIDDEN = (
    (re.compile(r'\bios\b', re.I), 'iOS'),
    (re.compile(r'\bipados\b', re.I), 'iPadOS'),
    (re.compile(r'\bapp\s+store\b', re.I), 'App Store'),
    (re.compile(r'\btestflight\b', re.I), 'TestFlight'),
    (re.compile(r'\bcarplay\b', re.I), 'CarPlay'),
    (re.compile(r'\bairplay\b', re.I), 'AirPlay'),
    (re.compile(r'\biphone\b', re.I), 'iPhone'),
    (re.compile(r'\bipad\b', re.I), 'iPad'),
)

FALLBACK_NOTES = {
    'en-US': 'Fixes and improvements.',
    'fr-FR': 'Corrections et améliorations.',
}


def check_text(rel_path, text, limit, forbidden):
    errors = []
    if not text.strip():
        errors.append(f'{rel_path}: must not be empty')
        return errors
    if len(text) > limit:
        errors.append(f'{rel_path}: {len(text)} chars exceeds store limit of {limit}')
    for pattern, label in forbidden:
        if pattern.search(text):
            errors.append(f'{rel_path}: contains forbidden cross-platform term "{label}"')
    return errors


def git_show_optional(ref_path, cwd=ROOT):
    for ref in ('origin/main', 'main'):
        res = subprocess.run(['git', 'show', f'{ref}:{ref_path}'], cwd=cwd, capture_output=True, text=True)
        if res.returncode == 0:
            return res.stdout
    return None


def read_version_code(root=ROOT):
    props = (root / 'gradle.properties').read_text()
    match = re.search(r'^lirelle\.versionCode=(\d+)$', props, re.M)
    return match.group(1) if match else None


def validate_repo(root=ROOT, release_pr=False):
    errors = []

    # 1. Always validate all iOS release_notes.txt files.
    for locale in LOCALES:
        path = root / f'fastlane/metadata/ios/{locale}/release_notes.txt'
        rel = path.relative_to(root).as_posix()
        if not path.exists():
            errors.append(f'{rel}: missing file')
            continue
        errors.extend(check_text(rel, path.read_text(), IOS_LIMIT, IOS_FORBIDDEN))

    # 2. Always validate all existing Android changelogs/*.txt files.
    for locale in LOCALES:
        directory = root / f'fastlane/metadata/android/{locale}/changelogs'
        if not directory.exists():
            continue
        for path in sorted(directory.glob('*.txt')):
            rel = path.relative_to(root).as_posix()
            errors.extend(check_text(rel, path.read_text(), ANDROID_LIMIT, ANDROID_FORBIDDEN))

    if not release_pr:
        return errors

    # 3. Release-PR-only checks.
    code = read_version_code(root)
    if not code:
        errors.append('gradle.properties: missing lirelle.versionCode on release PR')
    else:
        android_texts = {}
        for locale in LOCALES:
            path = root / f'fastlane/metadata/android/{locale}/changelogs/{code}.txt'
            rel = path.relative_to(root).as_posix()
            if not path.exists():
                errors.append(f'{rel}: missing Android changelog for versionCode {code}')
            else:
                android_texts[locale] = path.read_text().strip()
        if len(android_texts) == 2 and android_texts['fr-FR'] == android_texts['en-US']:
            errors.append(
                f'fastlane/metadata/android/fr-FR/changelogs/{code}.txt: '
                'still identical to en-US — translate to French before merging the release PR'
            )

    ios_texts = {}
    for locale in LOCALES:
        path = root / f'fastlane/metadata/ios/{locale}/release_notes.txt'
        if not path.exists():
            continue
        rel = path.relative_to(root).as_posix()
        text = path.read_text()
        ios_texts[locale] = text.strip()
        main_text = git_show_optional(rel, cwd=root)
        if main_text is not None and text == main_text and text.strip() != FALLBACK_NOTES[locale]:
            errors.append(f'{rel}: unchanged from main — update iOS release notes before merging the release PR')
    if len(ios_texts) == 2 and ios_texts['fr-FR'] == ios_texts['en-US']:
        errors.append(
            'fastlane/metadata/ios/fr-FR/release_notes.txt: '
            'still identical to en-US — translate to French before merging the release PR'
        )

    return errors


def main(argv=None):
    parser = argparse.ArgumentParser(description='Validate Android and iOS store changelogs.')
    parser.add_argument(
        '--release-pr',
        action='store_true',
        help='Also run release-PR completeness and translation checks.',
    )
    args = parser.parse_args(argv)
    release_pr = args.release_pr or os.environ.get('GITHUB_HEAD_REF') == 'release-please--branches--main'

    errors = validate_repo(ROOT, release_pr=release_pr)
    if errors:
        for err in errors:
            print(f'ERROR: {err}', file=sys.stderr)
        return 1
    print('Store changelogs OK' + (' (release PR checks included)' if release_pr else ''))
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
