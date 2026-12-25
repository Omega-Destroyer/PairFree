#!/usr/bin/env python3
"""Tests for tools/gen_vendor_strings.py. No Gradle or Android SDK needed.

Run from the repo root:  python -m unittest discover -s tools -v
"""
import contextlib
import io
import pathlib
import shutil
import sys
import tempfile
import unittest

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import gen_vendor_strings  # noqa: E402


class Generator(unittest.TestCase):
    def setUp(self):
        self.dir = pathlib.Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.dir, True)
        self.strings = self.dir / "strings.xml"
        self.strings.write_text(
            '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n</resources>\n', encoding="utf-8", newline="\n"
        )
        self.kotlin = self.dir / "VendorNames.kt"
        self.tsv = self.dir / "vendor-names.tsv"
        self.tsv.write_text(
            "own\tBass Boost\tPairFree\n"
            "vendor\tDeep Bass\tSoundcore\n"
            "vendor\tVocal\tSoundcore\n",
            encoding="utf-8",
            newline="\n",
        )
        self.original = (gen_vendor_strings.STRINGS, gen_vendor_strings.KOTLIN, gen_vendor_strings.LISTS)
        gen_vendor_strings.STRINGS = self.strings
        gen_vendor_strings.KOTLIN = self.kotlin
        gen_vendor_strings.LISTS = []
        self.addCleanup(self.restore)

    def restore(self):
        gen_vendor_strings.STRINGS, gen_vendor_strings.KOTLIN, gen_vendor_strings.LISTS = self.original

    def run_tool(self, *args):
        old_argv = sys.argv
        sys.argv = ["gen_vendor_strings.py", *(str(arg) for arg in args)]
        try:
            with contextlib.redirect_stdout(io.StringIO()) as out:
                gen_vendor_strings.main()
            return out.getvalue()
        finally:
            sys.argv = old_argv

    def test_writes_both_files_from_a_small_tsv(self):
        out = self.run_tool(self.tsv)

        xml = self.strings.read_text(encoding="utf-8")
        kotlin = self.kotlin.read_text(encoding="utf-8")
        self.assertIn('<string name="preset_name_bass_boost">Bass Boost</string>', xml)
        self.assertIn('<string name="vendor_deep_bass">Deep Bass</string>', xml)
        self.assertIn("<!-- Soundcore -->", xml)
        self.assertIn('"Bass Boost" to R.string.preset_name_bass_boost,', kotlin)
        self.assertIn('"Deep Bass" to R.string.vendor_deep_bass,', kotlin)
        self.assertIn("1 names of PairFree's own and 2 of the vendors'", out)

    def test_check_accepts_current_files_and_rejects_stale_ones(self):
        self.run_tool(self.tsv)
        self.assertIn("Up to date", self.run_tool("--check", self.tsv))

        self.strings.write_text(self.strings.read_text(encoding="utf-8").replace("Bass Boost", "Changed"), encoding="utf-8")
        with self.assertRaises(SystemExit) as caught:
            self.run_tool("--check", self.tsv)
        self.assertIn("Out of date", str(caught.exception))

    def test_check_does_not_write(self):
        self.run_tool(self.tsv)
        before = (self.strings.read_bytes(), self.kotlin.read_bytes())

        self.run_tool("--check", self.tsv)

        self.assertEqual(before, (self.strings.read_bytes(), self.kotlin.read_bytes()))

    def test_keys_are_stable_and_xml_escaped(self):
        rows = [("own", "Bass Boost", "PairFree"), ("vendor", "Bass & Boost", "Soundcore")]
        keys = gen_vendor_strings.keys([(kind, name) for kind, name, _ in rows])

        self.assertEqual("preset_name_bass_boost", keys["Bass Boost"])
        self.assertEqual("vendor_bass_and_boost", keys["Bass & Boost"])
        self.assertEqual("A &amp; B", gen_vendor_strings.xml_text("A & B"))
        self.assertEqual("\\@name", gen_vendor_strings.xml_text("@name"))
        self.assertEqual('A \\"\\$B\\"', gen_vendor_strings.kotlin_text('A "$B"'))

    def test_a_new_name_does_not_move_an_old_names_key(self):
        self.run_tool(self.tsv)
        self.tsv.write_text(self.tsv.read_text(encoding="utf-8") + "vendor\tVOCAL\tTechnics\n", encoding="utf-8", newline="\n")

        self.run_tool(self.tsv)

        kotlin = self.kotlin.read_text(encoding="utf-8")
        self.assertIn('"Vocal" to R.string.vendor_vocal,', kotlin)
        self.assertIn('"VOCAL" to R.string.vendor_vocal_2,', kotlin)
        self.assertIn("Up to date", self.run_tool("--check", self.tsv))

    def test_reads_each_non_empty_tsv_row(self):
        self.assertEqual(
            [("own", "Bass Boost", "PairFree"), ("vendor", "Deep Bass", "Soundcore"), ("vendor", "Vocal", "Soundcore")],
            gen_vendor_strings.read_list(self.tsv),
        )


if __name__ == "__main__":
    unittest.main()
