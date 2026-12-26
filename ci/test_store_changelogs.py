#!/usr/bin/env python3
"""Unit tests for ci/complete-release-pr.py and scripts/check-store-changelogs.py."""
import importlib.util
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


def load_module(name, path):
    spec = importlib.util.spec_from_file_location(name, path)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


complete = load_module('complete_release_pr', ROOT / 'ci/complete-release-pr.py')
checker = load_module('check_store_changelogs', ROOT / 'scripts/check-store-changelogs.py')
beta_gen = load_module('generate_beta_changelogs', ROOT / 'ci/generate-beta-changelogs.py')

SAMPLE_CHANGELOG = """# Changelog

## [1.3.0](https://github.com/lirelle-reader/lirelle/compare/v1.2.1...v1.3.0) (2026-12-22)

### Features

* **car:** switch profiles from Android Auto ([#106](https://example.com/106)) ([ef0643c](https://example.com/ef0643c))
* **ios:** add native swipe-back gesture ([#242](https://example.com/242)) ([1234567](https://example.com/1234567))
* **reader:** support custom margins ([#200](https://example.com/200)) ([abcdef0](https://example.com/abcdef0))

### Fixes

* **chromecast:** hide cast button offline ([#120](https://example.com/120)) ([3f39eb9](https://example.com/3f39eb9))
* **carplay:** restore queue order ([#290](https://example.com/290)) ([9999999](https://example.com/9999999))
* fix crash on empty shelf ([#291](https://example.com/291)) ([8888888](https://example.com/8888888))
"""

ANDROID_ONLY_CHANGELOG = """# Changelog

## [1.3.1](https://github.com/lirelle-reader/lirelle/compare/v1.3.0...v1.3.1) (2026-12-23)

### Fixes

* **car:** handle launching Android Auto when signed out ([#133](https://example.com/133)) ([9d0668b](https://example.com/9d0668b))
"""


class CompleteReleasePrTests(unittest.TestCase):
    def test_scope_filtering_android(self):
        out = complete.notes_from_changelog(SAMPLE_CHANGELOG, '1.3.0', platform='android', locale='en-US')
        self.assertIn('Switch profiles from Android Auto', out)
        self.assertIn('Support custom margins', out)
        self.assertIn('Hide cast button offline', out)
        self.assertIn('Fix crash on empty shelf', out)
        self.assertNotIn('swipe-back', out)
        self.assertNotIn('queue order', out)

    def test_scope_filtering_ios(self):
        out = complete.notes_from_changelog(SAMPLE_CHANGELOG, '1.3.0', platform='ios', locale='en-US')
        self.assertIn('Add native swipe-back gesture', out)
        self.assertIn('Support custom margins', out)
        self.assertIn('Restore queue order', out)
        self.assertIn('Fix crash on empty shelf', out)
        self.assertNotIn('Android Auto', out)
        self.assertNotIn('cast button', out)

    def test_single_platform_release_uses_locale_fallback(self):
        en_ios = complete.notes_from_changelog(ANDROID_ONLY_CHANGELOG, '1.3.1', platform='ios', locale='en-US')
        fr_ios = complete.notes_from_changelog(ANDROID_ONLY_CHANGELOG, '1.3.1', platform='ios', locale='fr-FR')
        self.assertEqual(en_ios, 'Fixes and improvements.\n')
        self.assertEqual(fr_ios, 'Corrections et améliorations.\n')

    def test_android_limit_drops_trailing_empty_header(self):
        long_item = 'a' * 460
        changelog = (
            '## [1.4.0] (2026-12-25)\n\n'
            '### Features\n\n'
            f'* {long_item}\n\n'
            '### Fixes\n\n'
            '* short fix that does not fit under 500\n'
        )
        out = complete.notes_from_changelog(changelog, '1.4.0', platform='android', locale='en-US')
        self.assertLessEqual(len(out), 500)
        self.assertNotIn('Fixes', out)

    def test_preserves_manual_edits_and_renames_on_version_code_bump(self):
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            subprocess.run(['git', 'init', '-b', 'main'], cwd=repo, check=True, capture_output=True)
            subprocess.run(['git', 'config', 'user.email', 'test@example.com'], cwd=repo, check=True)
            subprocess.run(['git', 'config', 'user.name', 'Test'], cwd=repo, check=True)

            ios_en = repo / 'fastlane/metadata/ios/en-US/release_notes.txt'
            ios_fr = repo / 'fastlane/metadata/ios/fr-FR/release_notes.txt'
            ios_en.parent.mkdir(parents=True)
            ios_fr.parent.mkdir(parents=True)
            ios_en.write_text('Old EN notes.\n')
            ios_fr.write_text('Anciennes notes FR.\n')
            subprocess.run(['git', 'add', '.'], cwd=repo, check=True)
            subprocess.run(['git', 'commit', '-m', 'init'], cwd=repo, check=True, capture_output=True)
            subprocess.run(['git', 'update-ref', 'refs/remotes/origin/main', 'HEAD'], cwd=repo, check=True)

            android_dirs = {
                'en-US': repo / 'fastlane/metadata/android/en-US/changelogs',
                'fr-FR': repo / 'fastlane/metadata/android/fr-FR/changelogs',
            }
            ios_files = {'en-US': ios_en, 'fr-FR': ios_fr}

            # First run generates drafts for code 1080 and commits them as the release bot.
            complete.write_android_changelogs(
                1080, SAMPLE_CHANGELOG, '1.3.0', root=repo, changelogs_by_locale=android_dirs
            )
            complete.write_ios_release_notes(
                SAMPLE_CHANGELOG, '1.3.0', root=repo, notes_by_locale=ios_files
            )
            self.assertTrue((android_dirs['en-US'] / '1080.txt').exists())
            self.assertIn('Support custom margins', ios_en.read_text())
            subprocess.run(['git', 'add', '.'], cwd=repo, check=True)
            subprocess.run(
                ['git', '-c', 'user.name=lirelle-release[bot]', 'commit', '-m', 'bot draft'],
                cwd=repo, check=True, capture_output=True,
            )

            # A new bullet arrives in CHANGELOG.md while drafts are still bot-only -> unedited drafts refresh!
            updated_changelog = SAMPLE_CHANGELOG + '* **reader:** add sepia contrast toggle ([#292](https://example.com/292)) ([7777777](https://example.com/7777777))\n'
            complete.write_android_changelogs(
                1080, updated_changelog, '1.3.0', root=repo, changelogs_by_locale=android_dirs
            )
            complete.write_ios_release_notes(
                updated_changelog, '1.3.0', root=repo, notes_by_locale=ios_files
            )
            self.assertIn('Add sepia contrast toggle', (android_dirs['en-US'] / '1080.txt').read_text())
            self.assertIn('Add sepia contrast toggle', ios_en.read_text())
            subprocess.run(['git', 'add', '.'], cwd=repo, check=True)
            subprocess.run(
                ['git', '-c', 'user.name=lirelle-release[bot]', 'commit', '-m', 'bot refresh'],
                cwd=repo, check=True, capture_output=True,
            )

            # Simulate human polish + French translation committed by a maintainer.
            (android_dirs['fr-FR'] / '1080.txt').write_text('Nouvelles marges personnalisées.\n')
            ios_fr.write_text('Nouvelles marges et geste retour.\n')
            subprocess.run(['git', 'add', '.'], cwd=repo, check=True)
            subprocess.run(
                ['git', '-c', 'user.name=Maintainer', 'commit', '-m', 'translate FR'],
                cwd=repo, check=True, capture_output=True,
            )

            # Next run with bumped versionCode 1081:
            # - Human-edited fr-FR is renamed (Android) and preserved (iOS).
            # - Unedited en-US refreshes to the new versionCode with latest changelog.
            complete.write_android_changelogs(
                1081, updated_changelog, '1.3.0', root=repo, changelogs_by_locale=android_dirs
            )
            complete.write_ios_release_notes(
                updated_changelog, '1.3.0', root=repo, notes_by_locale=ios_files
            )
            self.assertFalse((android_dirs['fr-FR'] / '1080.txt').exists())
            self.assertEqual((android_dirs['fr-FR'] / '1081.txt').read_text(), 'Nouvelles marges personnalisées.\n')
            self.assertEqual(ios_fr.read_text(), 'Nouvelles marges et geste retour.\n')
            self.assertIn('Add sepia contrast toggle', (android_dirs['en-US'] / '1081.txt').read_text())


class CheckStoreChangelogsTests(unittest.TestCase):
    def test_rejects_apple_forbidden_terms_on_ios(self):
        errs = checker.check_text('ios/en-US/release_notes.txt', 'Works great with Chromecast.\n', 4000, checker.IOS_FORBIDDEN)
        self.assertTrue(any('Chromecast' in e for e in errs))

    def test_rejects_ios_terms_on_android(self):
        errs = checker.check_text('android/en-US/changelogs/1080.txt', 'Added CarPlay support.\n', 500, checker.ANDROID_FORBIDDEN)
        self.assertTrue(any('CarPlay' in e for e in errs))

    def test_rejects_over_limit(self):
        errs = checker.check_text('android/en-US/changelogs/1080.txt', 'x' * 501, 500, checker.ANDROID_FORBIDDEN)
        self.assertTrue(any('500' in e for e in errs))

    def test_release_pr_requires_french_translation_and_ios_update(self):
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            subprocess.run(['git', 'init', '-b', 'main'], cwd=repo, check=True, capture_output=True)
            subprocess.run(['git', 'config', 'user.email', 'test@example.com'], cwd=repo, check=True)
            subprocess.run(['git', 'config', 'user.name', 'Test'], cwd=repo, check=True)

            (repo / 'gradle.properties').write_text('lirelle.versionCode=1080\n')
            for loc, content in (('en-US', 'Initial release.\n'), ('fr-FR', 'Première version.\n')):
                p = repo / f'fastlane/metadata/ios/{loc}/release_notes.txt'
                p.parent.mkdir(parents=True)
                p.write_text(content)
            subprocess.run(['git', 'add', '.'], cwd=repo, check=True)
            subprocess.run(['git', 'commit', '-m', 'init'], cwd=repo, check=True, capture_output=True)
            subprocess.run(['git', 'update-ref', 'refs/remotes/origin/main', 'HEAD'], cwd=repo, check=True)

            # Untranslated Android FR + unchanged iOS notes should fail release PR check.
            for loc in ('en-US', 'fr-FR'):
                p = repo / f'fastlane/metadata/android/{loc}/changelogs/1080.txt'
                p.parent.mkdir(parents=True)
                p.write_text('Custom margins.\n')
            errs = checker.validate_repo(repo, release_pr=True)
            self.assertTrue(any('translate to French' in e for e in errs))
            self.assertTrue(any('unchanged from main' in e for e in errs))

            # Translate Android FR and update iOS EN+FR -> passes!
            (repo / 'fastlane/metadata/android/fr-FR/changelogs/1080.txt').write_text('Marges personnalisées.\n')
            (repo / 'fastlane/metadata/ios/en-US/release_notes.txt').write_text('Custom margins.\n')
            (repo / 'fastlane/metadata/ios/fr-FR/release_notes.txt').write_text('Marges personnalisées.\n')
            self.assertEqual(checker.validate_repo(repo, release_pr=True), [])

            # Consecutive Android-only release: unchanged generic fallback on iOS is allowed.
            (repo / 'fastlane/metadata/ios/en-US/release_notes.txt').write_text('Fixes and improvements.\n')
            (repo / 'fastlane/metadata/ios/fr-FR/release_notes.txt').write_text('Corrections et améliorations.\n')
            subprocess.run(['git', 'add', '.'], cwd=repo, check=True)
            subprocess.run(['git', 'commit', '-m', 'fallback'], cwd=repo, check=True, capture_output=True)
            subprocess.run(['git', 'update-ref', 'refs/remotes/origin/main', 'HEAD'], cwd=repo, check=True)
            self.assertEqual(checker.validate_repo(repo, release_pr=True), [])


class BetaChangelogsAndVersionCodeTests(unittest.TestCase):
    def test_beta_notes_filter_platforms_and_pass_store_checker(self):
        subjects = [
            'feat(car): add profile switcher in Android Auto (#106)',
            'feat(ios): add native swipe-back gesture (#242)',
            'fix: prevent Chromecast crash on disconnect (#250)',
            'fix: restore TestFlight feedback link (#251)',
            'feat(reader): custom sepia contrast (#260)',
            'chore(deps): bump kotlin to 2.3.0 (#261)',
        ]
        android_notes = beta_gen.build_beta_notes(subjects, platform='android', locale='en-US')
        self.assertIn('Add profile switcher in Android Auto', android_notes)
        self.assertIn('Prevent Chromecast crash on disconnect', android_notes)
        self.assertIn('Custom sepia contrast', android_notes)
        self.assertNotIn('swipe-back', android_notes)
        self.assertNotIn('TestFlight', android_notes)
        self.assertNotIn('bump kotlin', android_notes)
        self.assertEqual(
            checker.check_text('android/en-US/changelogs/1200.txt', android_notes, 500, checker.ANDROID_FORBIDDEN),
            [],
        )

        ios_notes = beta_gen.build_beta_notes(subjects, platform='ios', locale='en-US')
        self.assertIn('Add native swipe-back gesture', ios_notes)
        self.assertIn('Custom sepia contrast', ios_notes)
        self.assertNotIn('Android Auto', ios_notes)
        self.assertNotIn('Chromecast', ios_notes)
        self.assertNotIn('bump kotlin', ios_notes)
        self.assertEqual(
            checker.check_text('ios/en-US/release_notes.txt', ios_notes, 4000, checker.IOS_FORBIDDEN),
            [],
        )

    def test_beta_notes_fallback_when_no_user_facing_commits(self):
        subjects = ['chore: refactor CI', 'docs: update README']
        self.assertEqual(
            beta_gen.build_beta_notes(subjects, platform='android', locale='en-US'),
            'Beta build — fixes and improvements.\n',
        )
        self.assertEqual(
            beta_gen.build_beta_notes(subjects, platform='android', locale='fr-FR'),
            'Version bêta — corrections et améliorations.\n',
        )

    def test_version_code_counts_non_merge_commits_across_merge(self):
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            subprocess.run(['git', 'init', '-b', 'main'], cwd=repo, check=True, capture_output=True)
            subprocess.run(['git', 'config', 'user.email', 'test@example.com'], cwd=repo, check=True)
            subprocess.run(['git', 'config', 'user.name', 'Test'], cwd=repo, check=True)

            (repo / 'f.txt').write_text('0\n')
            subprocess.run(['git', 'add', '.'], cwd=repo, check=True)
            subprocess.run(['git', 'commit', '-m', 'init'], cwd=repo, check=True, capture_output=True)

            subprocess.run(['git', 'checkout', '-b', 'develop'], cwd=repo, check=True, capture_output=True)
            for i in range(1, 4):
                (repo / 'f.txt').write_text(f'{i}\n')
                subprocess.run(['git', 'add', '.'], cwd=repo, check=True)
                subprocess.run(['git', 'commit', '-m', f'feat: step {i}'], cwd=repo, check=True, capture_output=True)

            # develop now has 4 non-merge commits (init + 3 features) -> count = 4.
            subprocess.run(['git', 'checkout', 'main'], cwd=repo, check=True, capture_output=True)
            subprocess.run(
                ['git', 'merge', '--no-ff', 'develop', '-m', 'chore: merge develop'],
                cwd=repo, check=True, capture_output=True,
            )
            subprocess.run(['git', 'update-ref', 'refs/remotes/origin/main', 'HEAD'], cwd=repo, check=True)

            # main has 4 reachable non-merge commits (merge commit is ignored) -> next release PR = 1010 + 4 + 1 = 1015.
            self.assertEqual(complete.version_code(cwd=repo), 1015)


if __name__ == '__main__':
    unittest.main()
