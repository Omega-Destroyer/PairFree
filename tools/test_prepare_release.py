"""The release preparation's arithmetic and file edits (tools/prepare_release.py)."""
import tempfile
import unittest
from pathlib import Path

import prepare_release as pr


class PrepareRelease(unittest.TestCase):
    def test_a_new_vendor_raises_the_minor_version(self):
        self.assertEqual((0, 24, 0), pr.bump((0, 23, 1), "vendor"))

    def test_models_and_fixes_raise_the_patch_version(self):
        self.assertEqual((0, 23, 2), pr.bump((0, 23, 1), "models"))
        self.assertEqual((0, 23, 2), pr.bump((0, 23, 1), "fix"))

    def test_version_code_rule(self):
        self.assertEqual(24000, pr.code((0, 24, 0)))
        self.assertEqual(1_002_003, pr.code((1, 2, 3)))

    def test_the_tree_carries_the_current_version_in_every_place(self):
        v = ".".join(map(str, pr.current()))
        self.assertIn(f"Latest release: v{v}", (pr.ROOT / "README.md").read_text(encoding="utf-8"))
        self.assertIn(f'APP_VERSION = "{v}"', pr.APP_VERSION.read_text(encoding="utf-8"))
        self.assertIn(f"versionCode = {pr.code(pr.current())}", pr.GRADLE.read_text(encoding="utf-8"))

    def test_rewrite_keeps_line_endings_and_refuses_missing_text(self):
        with tempfile.TemporaryDirectory() as d:
            f = Path(d) / "a.txt"
            f.write_bytes(b"one\r\ntwo 1\r\n")
            pr.rewrite_file = None
            pr.ROOT, old_root = Path(d), pr.ROOT
            try:
                pr.rewrite(f, [("two 1", "two 2")], False)
                self.assertEqual(b"one\r\ntwo 2\r\n", f.read_bytes())
                with self.assertRaises(SystemExit):
                    pr.rewrite(f, [("absent", "x")], False)
            finally:
                pr.ROOT = old_root

    def test_notes_list_only_the_newly_tried_models(self):
        before = [("A", 5, "One, Two"), ("B", 3, "\u2014")]
        now = [("A", 5, "One, Three, Two"), ("B", 3, "\u2014"), ("C", 1, "Four")]
        self.assertEqual([("A", "Three"), ("C", "Four")], pr.newly_tried(before, now))

    def test_dry_run_changes_nothing(self):
        before = pr.GRADLE.read_bytes()
        pr.main(["moondrop", "--dry-run", "--drafts", str(Path(tempfile.gettempdir()) / "pf-drafts-test")])
        self.assertEqual(before, pr.GRADLE.read_bytes())


if __name__ == "__main__":
    unittest.main()
