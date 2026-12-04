"""data/<brand>/rows.json and the files made from it (tools/gen_brand_rows.py)."""
import json
import unittest
from pathlib import Path

import gen_brand_rows as g

ROOT = Path(__file__).resolve().parent.parent
SETTING_ROWS = ROOT / "android/app/src/main/kotlin/io/github/omegadestroyer/pairfree/ui/SettingRows.kt"


class BrandRows(unittest.TestCase):
    def test_the_generated_files_are_up_to_date(self):
        strings, files, problems = g.outputs()
        self.assertEqual([], problems)
        for path, content in [(g.STRINGS, strings)] + sorted(files.items()):
            self.assertEqual(content, path.read_bytes().decode("utf-8").replace("\r\n", "\n"), f"{path.name} is stale: run python tools/gen_brand_rows.py")

    def test_every_rows_file_names_its_brand_and_only_its_own_keys(self):
        for path in (ROOT / "data").glob("*/rows.json"):
            rows = json.loads(path.read_text(encoding="utf-8"))
            self.assertEqual(path.parent.name, rows["brand"])
            if rows.get("shared"):
                continue  # the vocabulary several brands use (anc, balance, ...): its keys name no brand
            prefixes = tuple([path.parent.name] + list(rows.get("prefix", [])))
            for table in ("titles", "action_start", "action_stop", "notes"):  # group keys are often generic names (noise_button), so not checked
                for key in rows.get(table, {}):
                    self.assertTrue(key.startswith(prefixes), f"{path}: {table}[{key}] does not start with the brand's prefixes {prefixes}")

    def test_a_migrated_brand_has_no_line_in_the_shared_screen_file(self):
        text = SETTING_ROWS.read_text(encoding="utf-8")
        for path in (ROOT / "data").glob("*/rows.json"):
            if not json.loads(path.read_text(encoding="utf-8")).get("complete"):
                continue  # an older brand migrated in part: its remaining lines move when it is next touched
            rows = json.loads(path.read_text(encoding="utf-8"))
            for prefix in [path.parent.name + "_"] + list(rows.get("prefix", [])):
                self.assertNotIn(f'"{prefix}', text, f"{path.parent.name} is migrated: its keys belong in {path}, not in SettingRows.kt")


if __name__ == "__main__":
    unittest.main()
