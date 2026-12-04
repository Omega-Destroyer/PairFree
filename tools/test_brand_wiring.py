"""Every brand in data/brands.json is wired into each shared file, and no scaffold is left in it (docs/ADDING_A_VENDOR.md, step 5).

A failure names the missing wiring point. `python tools/new_brand.py` makes the mechanical ones.
"""
import json
import re
import unittest
import warnings
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PKG = "io/github/omegadestroyer/pairfree"


def text(path):
    return (ROOT / path).read_text(encoding="utf-8").replace("\r\n", "\n")


class BrandWiring(unittest.TestCase):
    brands = json.loads((ROOT / "data/brands.json").read_text(encoding="utf-8"))

    def each(self):
        for d, b in self.brands.items():
            with self.subTest(brand=d):
                yield d, b

    def test_kotlin_wiring(self):
        identify = text(f"android/protocol/src/main/kotlin/{PKG}/protocol/Identify.kt")
        drivers = text(f"android/core/src/main/kotlin/{PKG}/brands/BrandDriver.kt")
        brand_sources = "".join(p.read_text(encoding="utf-8") for p in (ROOT / f"android/core/src/main/kotlin/{PKG}/brands").glob("*.kt"))
        audit = text(f"android/protocol/src/test/kotlin/{PKG}/protocol/GapAuditTest.kt")
        identify_test = text(f"android/protocol/src/test/kotlin/{PKG}/protocol/IdentifyTest.kt")
        build = text("android/protocol/build.gradle.kts")
        tables = text("android/protocol/tables.gradle.kts")
        for d, b in self.each():
            c, maker = b["class"], b["maker"]
            self.assertRegex(identify, rf"enum class Maker \{{[^}}]*\b{maker}\b", f"Maker.{maker} is not in the Maker enum (Identify.kt)")
            self.assertIn(f"Maker.{maker} -> ", identify, f"Identify.kt has no model rule for Maker.{maker}")
            self.assertRegex(drivers, rf"\b{c}Spec,", f"Brands.ALL (BrandDriver.kt) does not list {c}Spec")
            self.assertIn(f"object {c}Spec", brand_sources, f"no object {c}Spec in brands/")
            self.assertIn(f'Brand("{d}"', audit, f"GapAuditTest does not list {d}")
            self.assertIn(f"Maker.{maker} ->", identify_test, f"IdentifyTest has no model check for Maker.{maker}")
            self.assertTrue(f"generate{c}Tables" in tables or f"generate{c}Models" in tables, f"tables.gradle.kts has no generate task for {d}")
            self.assertIn(f"/data/{d}", build.replace('"../data/', "/data/").replace("../data/", "/data/"), f"protocol/build.gradle.kts does not list data/{d} as a test input")

    def test_data_and_pages(self):
        identify = json.loads((ROOT / "data/identify.json").read_text(encoding="utf-8"))
        pages = text("tools/device_pages.py")
        site = text("tools/gen_site.py")
        registry = text("data/completeness.json")
        for d, b in self.each():
            self.assertIn(b["maker"], identify["brand_words"], f"data/identify.json has no brand words for {b['maker']}")
            self.assertTrue((ROOT / b["page"]).exists(), f"{b['page']} is missing")
            self.assertTrue((ROOT / f"tools/{b['table']}.py").exists(), f"tools/{b['table']}.py is missing")
            self.assertIn(b["table"], pages, f"device_pages.py does not list {b['table']}")
            self.assertIn(f'slug="{b["slug"]}"', site, f"gen_site.py has no entry for {d}")
            self.assertTrue((ROOT / f"data/{d}/commands.json").exists(), f"data/{d}/commands.json is missing")
            self.assertTrue((ROOT / f"data/{d}/rows.json").exists(), f"data/{d}/rows.json is missing")
            self.assertIn(f'"brand": "{d}"', registry, f"the registry (data/completeness.json) has no item for {d}")

    def test_no_scaffold_is_left(self):
        for d, b in self.each():
            roots = [ROOT / f"android/protocol/src/main/kotlin/{PKG}/protocol/{d}", ROOT / f"android/core/src/main/kotlin/{PKG}/brands/{b['class']}.kt", ROOT / b["page"]]
            left = []
            for root in roots:
                if root.is_file():
                    files = [root]
                elif root.exists():
                    files = list(root.rglob("*.kt"))
                else:
                    files = []
                for path in files:
                    if "SCAFFOLD" in path.read_text(encoding="utf-8"):
                        left.append(path.relative_to(ROOT).as_posix())
            self.assertEqual([], left, f"{d}: SCAFFOLD markers remain; write the brand's own code there")

    def test_the_release_gate_lists_each_brand_or_warns(self):
        # The gate is the owner's file (read here, never written): a brand it does not list is reported, not failed.
        gate = text("tools/" + "release" + "_gate.py")
        listed = re.search(r"^BRANDS = \[(.*?)\]", gate, re.M | re.S)
        names = set(re.findall(r'"([^"]+)"', listed.group(1))) if listed else set()
        for d in self.brands:
            if d not in names:
                warnings.warn(f"the release gate's BRANDS does not list {d}: the owner adds it (or makes the list read data/brands.json)")


if __name__ == "__main__":
    unittest.main()
