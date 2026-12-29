#!/usr/bin/env python3
"""Unit tests for ci/detect-play-metadata-changes.py."""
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


detector = load_module('detect_play_metadata_changes', ROOT / 'ci/detect-play-metadata-changes.py')


def init_git_repo(repo):
    subprocess.run(['git', 'init', '-b', 'main'], cwd=repo, check=True, capture_output=True)
    subprocess.run(['git', 'config', 'user.email', 'test@example.com'], cwd=repo, check=True)
    subprocess.run(['git', 'config', 'user.name', 'Test'], cwd=repo, check=True)
    subprocess.run(['git', 'config', 'tag.gpgsign', 'false'], cwd=repo, check=True)
    subprocess.run(['git', 'config', 'tag.forceSignAnnotated', 'false'], cwd=repo, check=True)
    subprocess.run(['git', 'config', 'commit.gpgsign', 'false'], cwd=repo, check=True)


def commit_file(repo, rel_path, content, message):
    path = repo / rel_path
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content)
    subprocess.run(['git', 'add', rel_path], cwd=repo, check=True)
    subprocess.run(['git', 'commit', '-m', message], cwd=repo, check=True, capture_output=True)


class ClassifyChangesTests(unittest.TestCase):
    def test_changelogs_only_ignored(self):
        paths = [
            'fastlane/metadata/android/en-US/changelogs/1156.txt',
            'fastlane/metadata/android/fr-FR/changelogs/1156.txt',
        ]
        self.assertEqual(
            detector.classify_changes(paths),
            {'metadata': False, 'images': False, 'screenshots': False},
        )

    def test_text_listing_files_set_metadata_only(self):
        paths = [
            'fastlane/metadata/android/en-US/title.txt',
            'fastlane/metadata/android/en-US/short_description.txt',
            'fastlane/metadata/android/fr-FR/full_description.txt',
            'fastlane/metadata/android/fr-FR/video.txt',
        ]
        self.assertEqual(
            detector.classify_changes(paths),
            {'metadata': True, 'images': False, 'screenshots': False},
        )

    def test_graphic_files_set_images_only(self):
        paths = [
            'fastlane/metadata/android/en-US/images/icon.png',
            'fastlane/metadata/android/fr-FR/images/featureGraphic.png',
        ]
        self.assertEqual(
            detector.classify_changes(paths),
            {'metadata': False, 'images': True, 'screenshots': False},
        )

    def test_screenshot_files_set_screenshots_only(self):
        paths = [
            'fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg',
            'fastlane/metadata/android/en-US/images/sevenInchScreenshots/5.jpg',
            'fastlane/metadata/android/fr-FR/images/tenInchScreenshots/5.jpg',
            'fastlane/metadata/android/fr-FR/images/wearScreenshots/1.jpg',
        ]
        self.assertEqual(
            detector.classify_changes(paths),
            {'metadata': False, 'images': False, 'screenshots': True},
        )

    def test_mixed_changes(self):
        paths = [
            'fastlane/metadata/android/en-US/full_description.txt',
            'fastlane/metadata/android/en-US/images/wearScreenshots/1.jpg',
            'fastlane/metadata/android/en-US/changelogs/1200.txt',
        ]
        self.assertEqual(
            detector.classify_changes(paths),
            {'metadata': True, 'images': False, 'screenshots': True},
        )

    def test_empty_list(self):
        self.assertEqual(
            detector.classify_changes([]),
            {'metadata': False, 'images': False, 'screenshots': False},
        )

    def test_unexpected_file_fails_safe_to_metadata(self):
        self.assertEqual(
            detector.classify_changes(['fastlane/metadata/android/en-US/custom.json']),
            {'metadata': True, 'images': False, 'screenshots': False},
        )


class DetectSkipFlagsTests(unittest.TestCase):
    def test_no_previous_release_tag_fails_safe(self):
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            init_git_repo(repo)
            commit_file(repo, 'app.txt', 'v0', 'init')
            commit_file(repo, 'app.txt', 'v1', 'feat: change')

            skip, base, files = detector.detect_skip_flags(cwd=repo)
            self.assertEqual(skip, {'metadata': False, 'images': False, 'screenshots': False})
            self.assertIsNone(base)
            self.assertIsNone(files)

    def test_code_and_changelogs_only_ignores_beta_tag(self):
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            init_git_repo(repo)
            commit_file(repo, 'fastlane/metadata/android/en-US/title.txt', 'Lirelle\n', 'init')
            subprocess.run(['git', 'tag', 'v1.0.0'], cwd=repo, check=True)

            commit_file(repo, 'app.txt', 'beta change', 'feat: beta')
            subprocess.run(['git', 'tag', 'beta-1.0.0.1'], cwd=repo, check=True)

            commit_file(
                repo,
                'fastlane/metadata/android/en-US/changelogs/1010.txt',
                'Bug fixes.\n',
                'chore: release 1.0.1',
            )

            skip, base, files = detector.detect_skip_flags(cwd=repo)
            self.assertEqual(base, 'v1.0.0')
            self.assertEqual(skip, {'metadata': True, 'images': True, 'screenshots': True})
            self.assertEqual(files, ['fastlane/metadata/android/en-US/changelogs/1010.txt'])

    def test_head_tagged_with_new_release_diffs_against_previous_tag(self):
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            init_git_repo(repo)
            commit_file(repo, 'fastlane/metadata/android/en-US/title.txt', 'Lirelle\n', 'init')
            subprocess.run(['git', 'tag', 'v1.1.0'], cwd=repo, check=True)

            commit_file(
                repo,
                'fastlane/metadata/android/en-US/images/wearScreenshots/1.jpg',
                'img-bytes',
                'docs: add wear screenshot',
            )
            subprocess.run(['git', 'tag', 'v1.2.0'], cwd=repo, check=True)

            skip, base, _ = detector.detect_skip_flags(cwd=repo)
            self.assertEqual(base, 'v1.1.0')
            self.assertEqual(skip, {'metadata': True, 'images': True, 'screenshots': False})

    def test_deleted_screenshot_triggers_screenshot_upload(self):
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            init_git_repo(repo)
            rel = 'fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg'
            commit_file(repo, rel, 'img-bytes', 'init')
            subprocess.run(['git', 'tag', 'v1.0.0'], cwd=repo, check=True)

            subprocess.run(['git', 'rm', rel], cwd=repo, check=True, capture_output=True)
            subprocess.run(['git', 'commit', '-m', 'docs: remove screenshot'], cwd=repo, check=True, capture_output=True)

            skip, base, _ = detector.detect_skip_flags(cwd=repo)
            self.assertEqual(base, 'v1.0.0')
            self.assertEqual(skip, {'metadata': True, 'images': True, 'screenshots': False})


if __name__ == '__main__':
    unittest.main()
