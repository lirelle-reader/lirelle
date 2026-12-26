#!/usr/bin/env python3
"""Completes release-please's pull request with what the stores read in the tagged commit (#26, #286).

Run on the release PR's branch, with main fetched as origin/main:
- gradle.properties gets lirelle.versionCode, the versionCode the release will have once squashed into main (F-Droid's
  update check reads it; the build itself still counts main's commits, and the release workflow checks both agree);
- fastlane/metadata/android/{en-US,fr-FR}/changelogs/<versionCode>.txt get Android-filtered plain-text notes (<= 500
  chars, Google Play & F-Droid limit);
- fastlane/metadata/ios/{en-US,fr-FR}/release_notes.txt get iOS-filtered plain-text notes (<= 4000 chars, App Store
  limit).

Manual edits made on the release PR branch are preserved:
- Android: if versionCode advances while the release PR is open, the existing PR-only changelog is renamed rather than
  overwritten.
- iOS: if release_notes.txt already differs from origin/main, it is left untouched.
Pass --force to regenerate all four store files from CHANGELOG.md.
"""
import argparse
import json
import re
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PROPERTIES = ROOT / 'gradle.properties'
ANDROID_CHANGELOGS = {
    'en-US': ROOT / 'fastlane/metadata/android/en-US/changelogs',
    'fr-FR': ROOT / 'fastlane/metadata/android/fr-FR/changelogs',
}
IOS_RELEASE_NOTES = {
    'en-US': ROOT / 'fastlane/metadata/ios/en-US/release_notes.txt',
    'fr-FR': ROOT / 'fastlane/metadata/ios/fr-FR/release_notes.txt',
}
# What users care about; release-please's other sections (docs, a version forced with Release-As) are left out.
SECTIONS = ('Features', 'Fixes', 'Performance')
ANDROID_LIMIT = 500
IOS_LIMIT = 4000
ANDROID_ONLY_SCOPES = frozenset({'android', 'car', 'chromecast', 'fdroid', 'play'})
IOS_ONLY_SCOPES = frozenset({'ios', 'carplay', 'airplay', 'appstore', 'testflight'})
FALLBACK_NOTES = {
    'en-US': 'Fixes and improvements.\n',
    'fr-FR': 'Corrections et améliorations.\n',
}
BOT_AUTHOR = 'lirelle-release[bot]'


def git(*args, cwd=ROOT):
    return subprocess.run(['git', *args], cwd=cwd, capture_output=True, text=True, check=True).stdout.strip()


def was_edited_by_human(rel_path, cwd=ROOT):
    """True if rel_path has uncommitted changes or a non-bot commit on origin/main..HEAD."""
    status = subprocess.run(
        ['git', 'status', '--porcelain', '--', rel_path],
        cwd=cwd, capture_output=True, text=True,
    )
    if status.returncode == 0 and status.stdout.strip():
        return True
    log = subprocess.run(
        ['git', 'log', '--follow', '--format=%an', 'origin/main..HEAD', '--', rel_path],
        cwd=cwd, capture_output=True, text=True,
    )
    if log.returncode != 0:
        return False
    authors = [a.strip() for a in log.stdout.splitlines() if a.strip()]
    return any(author != BOT_AUTHOR for author in authors)


def version_code(cwd=ROOT):
    # The squash merge of this pull request adds one non-merge commit to main's reachable history.
    return 1010 + int(git('rev-list', '--count', '--no-merges', 'origin/main', cwd=cwd)) + 1


def write_code(code, properties=PROPERTIES):
    text = properties.read_text()
    line = f'lirelle.versionCode={code}'
    if re.search(r'^lirelle\.versionCode=\d+$', text, re.M):
        updated = re.sub(r'^lirelle\.versionCode=\d+$', line, text, flags=re.M)
    else:
        updated = text.replace(
            '# x-release-please-end\n',
            '# x-release-please-end\n'
            "# The release's versionCode, written in release-please's pull request by .github/workflows/release-pr.yml\n"
            '# for F-Droid\'s update check. The build counts main\'s commits; the release workflow checks both agree.\n'
            f'{line}\n', 1)
    if updated != text:
        properties.write_text(updated)
        print(f'gradle.properties: {line}')


def parse_item(raw_item):
    """Return (scope_or_none, plain_text) for a single CHANGELOG.md bullet."""
    text = re.sub(r'\s*\(\[[^\]]*\]\([^)]*\)\)', '', raw_item)  # ([#12](…)) ([4da75f4](…))
    text = re.sub(r'\[([^\]]*)\]\([^)]*\)', r'\1', text)  # any other link: its words
    scope = None
    scoped = re.match(r'^\*\*([^*]+):\*\*\s*(.*)$', text)
    if scoped:
        scope = scoped.group(1).strip().lower()
        text = scoped.group(2)
    text = text.strip()
    if text:
        text = f'{text[0].upper()}{text[1:]}'
    return scope, text


def notes_from_changelog(changelog, version, platform, locale='en-US', limit=None):
    """Extract platform-filtered plain-text notes for `version` from `changelog`."""
    if limit is None:
        limit = ANDROID_LIMIT if platform == 'android' else IOS_LIMIT
    excluded_scopes = IOS_ONLY_SCOPES if platform == 'android' else ANDROID_ONLY_SCOPES

    match = re.search(rf'^## \[?{re.escape(version)}\]?.*?$(.*?)(?=^## |\Z)', changelog, re.M | re.S)
    if not match:
        raise SystemExit(f'no section {version} in CHANGELOG.md')

    lines, section = [], None
    pending_header = None
    for raw in match.group(1).splitlines():
        heading = re.match(r'^### (.+)$', raw)
        if heading:
            section = heading.group(1).strip()
            pending_header = section if section in SECTIONS else None
            continue
        item = re.match(r'^\* (.+)$', raw)
        if item and section in SECTIONS:
            scope, text = parse_item(item.group(1))
            if not text or (scope and scope in excluded_scopes):
                continue
            if pending_header is not None:
                lines.append(pending_header)
                pending_header = None
            lines.append(f'• {text}')

    kept = []
    for line in lines:
        # The final newline counts too.
        if len('\n'.join(kept + [line])) + 1 > limit:
            break
        kept.append(line)
    # A section's name left with none of its lines under it goes.
    while kept and not kept[-1].startswith('•'):
        kept.pop()
    if not kept:
        return FALLBACK_NOTES[locale]
    return '\n'.join(kept) + '\n'


def write_android_changelogs(code, changelog, version, force=False, root=ROOT, changelogs_by_locale=None):
    if changelogs_by_locale is None:
        changelogs_by_locale = ANDROID_CHANGELOGS
    for locale, directory in changelogs_by_locale.items():
        directory.mkdir(parents=True, exist_ok=True)
        rel_dir = directory.relative_to(root).as_posix()
        res = subprocess.run(
            ['git', 'ls-tree', '--name-only', 'origin/main', f'{rel_dir}/'],
            cwd=root, capture_output=True, text=True,
        )
        on_main = set(res.stdout.splitlines()) if res.returncode == 0 else set()
        pr_only = sorted(
            p for p in directory.glob('*.txt')
            if p.relative_to(root).as_posix() not in on_main
        )
        target = directory / f'{code}.txt'
        target_rel = target.relative_to(root).as_posix()

        if not force and target.exists() and was_edited_by_human(target_rel, cwd=root):
            # Manually edited for this versionCode; keep it and remove any older PR-only drafts.
            for old in pr_only:
                if old != target:
                    old.unlink()
                    print(f'removed {old.relative_to(root)}')
            continue

        if not force and not target.exists() and pr_only:
            latest = pr_only[-1]
            latest_rel = latest.relative_to(root).as_posix()
            if was_edited_by_human(latest_rel, cwd=root):
                # versionCode advanced after manual edits: rename to preserve them.
                latest.rename(target)
                print(f'renamed {latest.relative_to(root)} -> {target.relative_to(root)}')
                for old in pr_only[:-1]:
                    old.unlink()
                    print(f'removed {old.relative_to(root)}')
                continue

        for old in pr_only:
            if old != target:
                old.unlink()
                print(f'removed {old.relative_to(root)}')

        text = notes_from_changelog(changelog, version, platform='android', locale=locale)
        if not target.exists() or target.read_text() != text:
            target.write_text(text)
            print(f'{target.relative_to(root)}:\n{text}')


def write_ios_release_notes(changelog, version, force=False, root=ROOT, notes_by_locale=None):
    if notes_by_locale is None:
        notes_by_locale = IOS_RELEASE_NOTES
    for locale, path in notes_by_locale.items():
        path.parent.mkdir(parents=True, exist_ok=True)
        rel_path = path.relative_to(root).as_posix()
        current_content = path.read_text() if path.exists() else None

        if not force and current_content is not None and was_edited_by_human(rel_path, cwd=root):
            # Manually edited on this release PR branch; keep manual edits intact.
            continue

        text = notes_from_changelog(changelog, version, platform='ios', locale=locale)
        if current_content != text:
            path.write_text(text)
            print(f'{rel_path}:\n{text}')


def main(argv=None):
    parser = argparse.ArgumentParser(description='Complete release-please PR with versionCode and store changelogs.')
    parser.add_argument('--force', action='store_true', help='Regenerate store changelogs even if already edited.')
    args = parser.parse_args(argv)

    version = json.loads((ROOT / '.release-please-manifest.json').read_text())['.']
    changelog = (ROOT / 'CHANGELOG.md').read_text()
    code = version_code()
    write_code(code)
    write_android_changelogs(code, changelog, version, force=args.force)
    write_ios_release_notes(changelog, version, force=args.force)


if __name__ == '__main__':
    main()
