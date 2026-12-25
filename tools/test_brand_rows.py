"""data/<brand>/rows.json and the files made from it (tools/gen_brand_rows.py, docs/ROWS_CLEANUP.md)."""
import json
import re
import unittest
from pathlib import Path

import gen_brand_rows as g

ROOT = Path(__file__).resolve().parent.parent
PKG = "io/github/omegadestroyer/pairfree"
# The files every platform's screens share: they name no brand (the words are data, the brand-specific code is in the brand's own file).
SHARED_UI = [
    ROOT / f"android/app/src/main/kotlin/{PKG}/ui/SettingRows.kt",
    ROOT / "desktop/ui/src/commonMain/kotlin/Rows.kt",
    ROOT / "desktop/shell/src/commonMain/kotlin/SettingWords.kt",
    ROOT / f"android/core/src/main/kotlin/{PKG}/rows/RowWords.kt",
]


def rows_files():
    return {path.parent.name: json.loads(path.read_text(encoding="utf-8")) for path in sorted((ROOT / "data").glob("*/rows.json"))}


class BrandRows(unittest.TestCase):
    def test_the_generated_files_are_up_to_date(self):
        strings, files, problems = g.outputs()
        self.assertEqual([], problems)
        for path, content in [(g.STRINGS, strings)] + sorted(files.items()):
            self.assertEqual(content, path.read_bytes().decode("utf-8").replace("\r\n", "\n"), f"{path.name} is stale: run python tools/gen_brand_rows.py")

    def test_every_rows_file_names_its_brand_and_only_its_own_keys(self):
        for folder, rows in rows_files().items():
            self.assertEqual(folder, rows["brand"])
            if rows.get("shared"):
                continue  # the vocabulary several brands use (anc, balance, ...): its keys name no brand
            prefixes = tuple([folder] + list(rows.get("prefix", [])))
            for table in ("titles", "action_start", "action_stop", "notes", "blocked_notes"):  # group keys are often generic names (noise_button), so not checked
                for key in rows.get(table, {}):
                    self.assertTrue(key.startswith(prefixes), f"data/{folder}/rows.json: {table}[{key}] does not start with the brand's prefixes {prefixes}")

    def test_the_shared_screen_files_name_no_brand(self):
        """Every brand's keys are in its rows.json: a key of any brand in a shared screen file is a table that has not moved."""
        for folder, rows in rows_files().items():
            if rows.get("shared") or not rows.get("complete"):
                continue
            for path in SHARED_UI:
                text = path.read_text(encoding="utf-8")
                for prefix in [folder + "_"] + list(rows.get("prefix", [])):
                    self.assertNotIn(f'"{prefix}', text, f"{folder} is migrated: its keys belong in data/{folder}/rows.json, not in {path.name}")

    def test_every_brand_with_rows_hands_them_to_the_lookup(self):
        """A rows.json no brand spec reads would be words nobody sees."""
        for folder, rows in rows_files().items():
            if rows.get("shared"):
                continue
            cls = g.class_name(folder, rows)
            specs = "".join(p.read_text(encoding="utf-8") for p in (ROOT / f"android/core/src/main/kotlin/{PKG}/brands").glob("*.kt"))
            self.assertRegex(specs, rf"override val rows get\(\) = io\.github\.omegadestroyer\.pairfree\.rows\.{cls}Rows\.data", f"{cls}Spec does not register data/{folder}/rows.json")

    def test_no_word_is_typed_in_kotlin_for_a_row(self):
        """The words stay in strings.xml: a spec names a string, so it needs no letters of its own beyond the spec's own forms."""
        for folder, rows in rows_files().items():
            for table in ("titles", "title_prefixes", "notes", "blocked_notes", "action_start", "action_stop", "group_notes"):
                for key, spec in rows.get(table, {}).items():
                    if spec.startswith("="):
                        self.assertTrue(re.fullmatch(r"=[A-Za-z0-9 +./-]{1,40}", spec), f"data/{folder}/rows.json: {table}[{key}] is a text of its own that is not a product name or a unit: put it in strings.xml")


if __name__ == "__main__":
    unittest.main()
