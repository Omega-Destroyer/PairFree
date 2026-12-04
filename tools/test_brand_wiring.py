"""Every brand in data/brands.json is wired into each shared file, and no scaffold is left in it (docs/ADDING_A_VENDOR.md, step 5).

A failure names every missing wiring point of every brand at once. `python tools/new_brand.py` makes the mechanical ones.

The older brands predate some of these checks. Where one of them lacks a wiring point, the brand's entry in data/brands.json lists the check's code under
`deviations` (code to reason): the test accepts exactly those and fails when a brand has a gap it does not list, and when a listed deviation has been fixed (remove it then).
A new brand lists none.
"""
import json
import re
import unittest
import warnings
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PKG = "io/github/omegadestroyer/pairfree"
CODES = {
    "maker": "Maker.X is not in the Maker enum (Identify.kt)",
    "identify_model": "Identify.kt's model rule does not name Maker.X",
    "brands_all": "Brands.ALL (BrandDriver.kt) does not list the spec",
    "spec": "no spec object in brands/",
    "gap_audit": "GapAuditTest does not list the brand",
    "identify_test": "IdentifyTest has no check for Maker.X",
    "gradle_task": "tables.gradle.kts has no generate task",
    "test_input": "protocol/build.gradle.kts does not list data/<brand> as a test input",
    "brand_words": "data/identify.json has no brand words",
    "page": "the device page is missing",
    "table_script": "the table generator script is missing",
    "device_pages": "device_pages.py does not list the table generator",
    "site": "gen_site.py has no entry",
    "commands_json": "data/<brand>/commands.json is missing",
    "registry_item": "data/completeness.json has no item for the brand",
}


def text(path):
    return (ROOT / path).read_text(encoding="utf-8").replace("\r\n", "\n")


def gaps(d, b, files):
    """The codes of the wiring points brand [d] lacks."""
    c, maker = b["class"], b["maker"]
    out = set()
    if not re.search(rf"enum class Maker \{{[^}}]*\b{maker}\b", files["identify"]):
        out.add("maker")
    if not re.search(rf"\bMaker\.{maker}\b", files["identify"].split("private fun modelName")[1]):
        out.add("identify_model")
    if not re.search(rf"\b{c}Spec,", files["drivers"]):
        out.add("brands_all")
    if f"object {c}Spec" not in files["specs"]:
        out.add("spec")
    if f'Brand("{b.get("id", d)}"' not in files["audit"]:
        out.add("gap_audit")
    if not re.search(rf"\bMaker\.{maker}\b", files["identify_test"]):
        out.add("identify_test")
    if f"generate{c}Tables" not in files["tables"] and f"generate{c}Models" not in files["tables"]:
        out.add("gradle_task")
    if f"/data/{d}" not in files["build"].replace('"../data/', "/data/").replace("../data/", "/data/"):
        out.add("test_input")
    if b["maker"] not in files["identify_json"]["brand_words"]:
        out.add("brand_words")
    if not (ROOT / b["page"]).exists():
        out.add("page")
    if not (ROOT / f"tools/{b['table']}.py").exists():
        out.add("table_script")
    if b["table"] not in files["pages"]:
        out.add("device_pages")
    if f'slug="{b["slug"]}"' not in files["site"]:
        out.add("site")
    if not (ROOT / f"data/{d}/commands.json").exists():
        out.add("commands_json")
    if f'"brand": "{d}"' not in files["registry"]:
        out.add("registry_item")
    return out


class BrandWiring(unittest.TestCase):
    brands = json.loads((ROOT / "data/brands.json").read_text(encoding="utf-8"))

    def files(self):
        brands_dir = ROOT / f"android/core/src/main/kotlin/{PKG}/brands"
        return {
            "identify": text(f"android/protocol/src/main/kotlin/{PKG}/protocol/Identify.kt"),
            "drivers": text(f"android/core/src/main/kotlin/{PKG}/brands/BrandDriver.kt"),
            "specs": "".join(p.read_text(encoding="utf-8") for p in brands_dir.glob("*.kt")),
            "audit": text(f"android/protocol/src/test/kotlin/{PKG}/protocol/GapAuditTest.kt"),
            "identify_test": text(f"android/protocol/src/test/kotlin/{PKG}/protocol/IdentifyTest.kt"),
            "build": text("android/protocol/build.gradle.kts"),
            "tables": text("android/protocol/tables.gradle.kts"),
            "identify_json": json.loads((ROOT / "data/identify.json").read_text(encoding="utf-8")),
            "pages": text("tools/device_pages.py"),
            "site": text("tools/gen_site.py"),
            "registry": text("data/completeness.json"),
        }

    def test_every_brand_is_wired(self):
        files = self.files()
        problems = []
        for d, b in self.brands.items():
            found = gaps(d, b, files)
            allowed = set(b.get("deviations", {}))
            for code in sorted(found - allowed):
                problems.append(f"{d}: {CODES[code]} [{code}]")
            for code in sorted(allowed - found):
                problems.append(f"{d}: deviation {code} is listed in data/brands.json but the brand has no such gap now: remove it")
            for code in sorted(allowed - set(CODES)):
                problems.append(f"{d}: unknown deviation {code}")
            for code, reason in b.get("deviations", {}).items():
                if len(reason) < 20:
                    problems.append(f"{d}: deviation {code} needs its reason (what was checked, and what is open)")
        self.assertEqual([], problems, "wire the brand in (python tools/new_brand.py does the mechanical edits)")

    def test_the_registry_lists_every_brand(self):
        """A spec in Brands.ALL is in data/brands.json: the checks only cover the brands it lists."""
        drivers = text(f"android/core/src/main/kotlin/{PKG}/brands/BrandDriver.kt")
        listed = set(re.findall(r"\b(\w+)Spec,", drivers.split("val ALL")[1].split("}")[0]))
        registered = {b["class"] for b in self.brands.values()}
        self.assertEqual(set(), listed - registered, "specs in Brands.ALL that data/brands.json does not list: add the brand's entry")

    def test_no_scaffold_is_left(self):
        left = []
        for d, b in self.brands.items():
            roots = [ROOT / f"android/protocol/src/main/kotlin/{PKG}/protocol/{d}", ROOT / f"android/core/src/main/kotlin/{PKG}/brands/{b['class']}.kt", ROOT / b["page"]]
            for root in roots:
                files = [root] if root.is_file() else list(root.rglob("*.kt")) if root.exists() else []
                for path in files:
                    if "SCAFFOLD" in path.read_text(encoding="utf-8"):
                        left.append(f"{d}: SCAFFOLD in {path.relative_to(ROOT).as_posix()}")
        self.assertEqual([], left, "write the brand's own code where a SCAFFOLD marker is")

    def test_the_release_gate_reads_the_registry(self):
        """The gate (the owner's file, read here, never written) should check every brand: it reads data/brands.json. Until it does, a brand it does not list is reported, not failed."""
        gate = text("tools/" + "release" + "_gate.py")
        if "brands.json" in gate:
            return
        listed = re.search(r"^BRANDS = \[(.*?)\]", gate, re.M | re.S)
        names = set(re.findall(r'"([^"]+)"', listed.group(1))) if listed else set()
        for d in sorted(set(self.brands) - names):
            warnings.warn(f"the release gate's BRANDS does not list {d}: it should read data/brands.json (the change is prepared in E:/Builds/releases/gate-brands-registry)")


if __name__ == "__main__":
    unittest.main()
