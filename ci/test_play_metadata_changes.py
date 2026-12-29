#!/usr/bin/env python3
"""Unit tests for ci/detect-play-metadata-changes.py."""
import contextlib
import importlib.util
import io
import json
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


def write_asset(root, rel_path, content='data'):
    path = Path(root) / 'fastlane/metadata/android' / rel_path
    path.parent.mkdir(parents=True, exist_ok=True)
    if isinstance(content, bytes):
        path.write_bytes(content)
    else:
        path.write_text(content, encoding='utf-8')
    return path


def seed_listing(root):
    write_asset(root, 'en-US/title.txt', 'Lirelle\n')
    write_asset(root, 'en-US/short_description.txt', 'Books and audiobooks.\n')
    write_asset(root, 'fr-FR/full_description.txt', 'Livres et livres audio.\n')
    write_asset(root, 'fr-FR/video.txt', 'https://example.com/video\n')
    write_asset(root, 'en-US/images/icon.png', b'icon-bytes')
    write_asset(root, 'fr-FR/images/featureGraphic.png', b'feature-bytes')
    write_asset(root, 'en-US/images/phoneScreenshots/1.jpg', b'shot-1')
    write_asset(root, 'fr-FR/images/wearScreenshots/1.jpg', b'wear-1')


class ComputeBucketHashesTests(unittest.TestCase):
    def test_changelogs_do_not_change_any_hash(self):
        with tempfile.TemporaryDirectory() as tmp:
            seed_listing(tmp)
            before = detector.compute_bucket_hashes(root=tmp)
            write_asset(tmp, 'en-US/changelogs/1156.txt', 'Release notes.\n')
            write_asset(tmp, 'fr-FR/changelogs/1156.txt', 'Notes de version.\n')
            after = detector.compute_bucket_hashes(root=tmp)
            self.assertEqual(before, after)

    def test_text_listing_change_affects_metadata_only(self):
        with tempfile.TemporaryDirectory() as tmp:
            seed_listing(tmp)
            before = detector.compute_bucket_hashes(root=tmp)
            write_asset(tmp, 'en-US/title.txt', 'Lirelle Reader\n')
            after = detector.compute_bucket_hashes(root=tmp)
            self.assertNotEqual(before['metadata'], after['metadata'])
            self.assertEqual(before['images'], after['images'])
            self.assertEqual(before['screenshots'], after['screenshots'])

    def test_graphic_change_affects_images_only(self):
        with tempfile.TemporaryDirectory() as tmp:
            seed_listing(tmp)
            before = detector.compute_bucket_hashes(root=tmp)
            write_asset(tmp, 'en-US/images/icon.png', b'icon-bytes-v2')
            after = detector.compute_bucket_hashes(root=tmp)
            self.assertEqual(before['metadata'], after['metadata'])
            self.assertNotEqual(before['images'], after['images'])
            self.assertEqual(before['screenshots'], after['screenshots'])

    def test_screenshot_add_delete_and_rename_affect_screenshots_only(self):
        with tempfile.TemporaryDirectory() as tmp:
            seed_listing(tmp)
            initial = detector.compute_bucket_hashes(root=tmp)

            # Add
            added_path = write_asset(tmp, 'en-US/images/phoneScreenshots/2.jpg', b'shot-2')
            after_add = detector.compute_bucket_hashes(root=tmp)
            self.assertEqual(initial['metadata'], after_add['metadata'])
            self.assertEqual(initial['images'], after_add['images'])
            self.assertNotEqual(initial['screenshots'], after_add['screenshots'])

            # Rename (reordering matters for Play screenshots)
            renamed_path = added_path.with_name('3.jpg')
            added_path.rename(renamed_path)
            after_rename = detector.compute_bucket_hashes(root=tmp)
            self.assertNotEqual(after_add['screenshots'], after_rename['screenshots'])

            # Delete restores initial hash
            renamed_path.unlink()
            after_delete = detector.compute_bucket_hashes(root=tmp)
            self.assertEqual(initial, after_delete)

    def test_unexpected_file_fails_safe_to_metadata(self):
        with tempfile.TemporaryDirectory() as tmp:
            seed_listing(tmp)
            before = detector.compute_bucket_hashes(root=tmp)
            write_asset(tmp, 'en-US/custom.json', '{}')
            after = detector.compute_bucket_hashes(root=tmp)
            self.assertNotEqual(before['metadata'], after['metadata'])
            self.assertEqual(before['images'], after['images'])
            self.assertEqual(before['screenshots'], after['screenshots'])

    def test_missing_metadata_dir_returns_empty_hashes(self):
        with tempfile.TemporaryDirectory() as tmp:
            first = detector.compute_bucket_hashes(root=tmp)
            second = detector.compute_bucket_hashes(root=tmp)
            self.assertEqual(first, second)
            self.assertEqual(set(first.keys()), {'metadata', 'images', 'screenshots'})


class StateAndSkipFlagsTests(unittest.TestCase):
    def test_missing_state_file_fails_safe(self):
        with tempfile.TemporaryDirectory() as tmp:
            seed_listing(tmp)
            skip, _, recorded = detector.detect_skip_flags(state_file=Path(tmp) / 'missing.json', root=tmp)
            self.assertEqual(skip, {'metadata': False, 'images': False, 'screenshots': False})
            self.assertIsNone(recorded)

    def test_invalid_json_and_wrong_version_fail_safe(self):
        with tempfile.TemporaryDirectory() as tmp:
            seed_listing(tmp)
            state_path = Path(tmp) / 'state.json'

            state_path.write_text('{not valid json', encoding='utf-8')
            skip, _, recorded = detector.detect_skip_flags(state_file=state_path, root=tmp)
            self.assertEqual(skip, {'metadata': False, 'images': False, 'screenshots': False})
            self.assertIsNone(recorded)

            state_path.write_text(json.dumps({'version': 999, 'metadata': 'abc'}), encoding='utf-8')
            skip, _, recorded = detector.detect_skip_flags(state_file=state_path, root=tmp)
            self.assertEqual(skip, {'metadata': False, 'images': False, 'screenshots': False})
            self.assertIsNone(recorded)

    def test_partial_state_only_reuploads_missing_bucket(self):
        with tempfile.TemporaryDirectory() as tmp:
            seed_listing(tmp)
            hashes = detector.compute_bucket_hashes(root=tmp)
            state_path = Path(tmp) / 'state.json'
            state_path.write_text(
                json.dumps({'version': 1, 'metadata': hashes['metadata'], 'images': hashes['images']}),
                encoding='utf-8',
            )
            skip, _, recorded = detector.detect_skip_flags(state_file=state_path, root=tmp)
            self.assertIsNotNone(recorded)
            self.assertEqual(skip, {'metadata': True, 'images': True, 'screenshots': False})

    def test_round_trip_and_failed_upload_retry(self):
        with tempfile.TemporaryDirectory() as tmp:
            seed_listing(tmp)
            state_path = Path(tmp) / 'state/state.json'

            # Record hashes after successful upload.
            hashes = detector.compute_bucket_hashes(root=tmp)
            detector.write_state(state_path, hashes)
            skip, _, _ = detector.detect_skip_flags(state_file=state_path, root=tmp)
            self.assertEqual(skip, {'metadata': True, 'images': True, 'screenshots': True})

            # Adding only a changelog leaves all skip flags True.
            write_asset(tmp, 'en-US/changelogs/1200.txt', 'Fixes.\n')
            skip, _, _ = detector.detect_skip_flags(state_file=state_path, root=tmp)
            self.assertEqual(skip, {'metadata': True, 'images': True, 'screenshots': True})

            # Editing full_description without writing state simulates a failed Play upload:
            # metadata stays False across subsequent runs until write_state succeeds.
            write_asset(tmp, 'fr-FR/full_description.txt', 'Nouvelle description.\n')
            skip, _, _ = detector.detect_skip_flags(state_file=state_path, root=tmp)
            self.assertEqual(skip, {'metadata': False, 'images': True, 'screenshots': True})

            skip_retry, _, _ = detector.detect_skip_flags(state_file=state_path, root=tmp)
            self.assertEqual(skip_retry, {'metadata': False, 'images': True, 'screenshots': True})

            # After retry succeeds and state is updated, all buckets skip again.
            detector.write_state(state_path, detector.compute_bucket_hashes(root=tmp))
            skip_after, _, _ = detector.detect_skip_flags(state_file=state_path, root=tmp)
            self.assertEqual(skip_after, {'metadata': True, 'images': True, 'screenshots': True})

            # Adding a Wear screenshot flips only screenshots to False.
            write_asset(tmp, 'en-US/images/wearScreenshots/2.jpg', b'wear-2')
            skip_wear, _, _ = detector.detect_skip_flags(state_file=state_path, root=tmp)
            self.assertEqual(skip_wear, {'metadata': True, 'images': True, 'screenshots': False})

    def test_cli_env_flags_and_write_state(self):
        with tempfile.TemporaryDirectory() as tmp:
            meta_dir = Path(tmp) / 'fastlane/metadata/android'
            seed_listing(tmp)
            state_path = Path(tmp) / 'state.json'

            err = io.StringIO()
            with contextlib.redirect_stderr(err), self.assertRaises(SystemExit) as ctx:
                detector.main(['--write-state', '--metadata-dir', str(meta_dir)])
            self.assertNotEqual(ctx.exception.code, 0)

            out_write = io.StringIO()
            err_write = io.StringIO()
            with contextlib.redirect_stdout(out_write), contextlib.redirect_stderr(err_write):
                detector.main(['--write-state', '--metadata-dir', str(meta_dir), '--state-file', str(state_path)])
            self.assertEqual(out_write.getvalue(), '')
            self.assertTrue(state_path.is_file())

            out_env = io.StringIO()
            with contextlib.redirect_stdout(out_env), contextlib.redirect_stderr(io.StringIO()):
                detector.main(['--metadata-dir', str(meta_dir), '--state-file', str(state_path), '--format', 'env'])
            self.assertEqual(
                out_env.getvalue(),
                'SKIP_UPLOAD_METADATA=true\nSKIP_UPLOAD_IMAGES=true\nSKIP_UPLOAD_SCREENSHOTS=true\n',
            )

            out_flags = io.StringIO()
            with contextlib.redirect_stdout(out_flags), contextlib.redirect_stderr(io.StringIO()):
                detector.main(['--metadata-dir', str(meta_dir), '--state-file', str(state_path), '--format', 'flags'])
            self.assertEqual(
                out_flags.getvalue().strip(),
                '--skip_upload_metadata true --skip_upload_images true --skip_upload_screenshots true',
            )


if __name__ == '__main__':
    unittest.main()
