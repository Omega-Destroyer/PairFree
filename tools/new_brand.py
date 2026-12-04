"""Wires a new vendor into PairFree's shared files and writes the brand's compile-ready skeleton (docs/ADDING_A_VENDOR.md, step 5).

    python tools/new_brand.py acme --maker ACME --name "Acme" --app "Acme Audio" --word Acme [--class Acme] [--contributor "@someone, pull request #N, the research"]

Every edit is idempotent (running it twice changes nothing) and anchored on text that exists in the shared files; an anchor that is not found is reported, never
guessed. What it does:

  shared files   Maker enum, Identify.kt (service and model rules), data/identify.json (brand words), Brands.ALL, the table generator task and source
                 directory, GapAuditTest, IdentifyTest, device_pages.py, gen_site.py, gen_social_preview.py, README and F-Droid brand lists, CONTRIBUTORS.md,
                 data/brands.json (the list tools/test_brand_wiring.py checks), data/completeness.json (the brand's build item)
  new files      tools/gen_<brand>_table.py, docs/devices/<brand>.md, data/<brand>/rows.json, data/<brand>/commands.json (if absent), the session and brand
                 skeletons: android/protocol/.../<brand>/<Class>Session.kt and android/core/.../brands/<Class>.kt

The skeletons say `SCAFFOLD` where the integrator writes the brand's own code; tools/test_brand_wiring.py fails while any remains.
"""
import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PKG = "io.github.omegadestroyer.pairfree"
PKG_DIR = "io/github/omegadestroyer/pairfree"
IDENTIFY = ROOT / f"android/protocol/src/main/kotlin/{PKG_DIR}/protocol/Identify.kt"
BRAND_DRIVER = ROOT / f"android/core/src/main/kotlin/{PKG_DIR}/brands/BrandDriver.kt"
GAP_AUDIT = ROOT / f"android/protocol/src/test/kotlin/{PKG_DIR}/protocol/GapAuditTest.kt"
IDENTIFY_TEST = ROOT / f"android/protocol/src/test/kotlin/{PKG_DIR}/protocol/IdentifyTest.kt"
TABLES = ROOT / "android/protocol/tables.gradle.kts"
PROTOCOL_BUILD = ROOT / "android/protocol/build.gradle.kts"

report = []


def note(status, what):
    report.append(f"{status:8} {what}")


def read(path):
    raw = path.read_bytes().decode("utf-8")
    return raw.replace("\r\n", "\n"), "\r\n" if "\r\n" in raw else "\n"


def write(path, text, nl):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(text.replace("\n", nl).encode("utf-8"))


def edit(path, label, already, change):
    """Applies `change(text) -> text or None` unless `already` (a string or a test) holds; reports what happened."""
    text, nl = read(path)
    if (already in text) if isinstance(already, str) else already(text):
        note("already", f"{label}")
        return
    new = change(text)
    if new is None:
        note("MISSING", f"{label}: anchor not found in {path.relative_to(ROOT)}")
        return
    write(path, new, nl)
    note("done", label)


def insert_after_last(text, pattern, line):
    matches = list(re.finditer(pattern, text, re.M))
    if not matches:
        return None
    end = matches[-1].end()
    return text[:end] + "\n" + line + text[end:]


def create(path, content, label=None):
    if path.exists():
        note("already", label or str(path.relative_to(ROOT)))
        return
    write(path, content, "\n")
    note("created", label or str(path.relative_to(ROOT)))


# ---- the brand-specific text -------------------------------------------------------------------------------------------------------------------------

SESSION = '''package {pkg}.protocol.{d}

import {pkg}.protocol.EarbudState
import {pkg}.protocol.Fed
import {pkg}.protocol.Pacing
import {pkg}.protocol.SessionTalk
import {pkg}.protocol.SettingGroup

/**
 * SCAFFOLD: {name}'s conversation, written from the research in docs/{d}/ (docs/ADDING_A_VENDOR.md, step 4). The message is the brand's own frame as bytes;
 * [allowed] is a closed list of what may be sent; the settings rows come from [groups]. Copy the structure of the reference brand for this protocol family.
 */
public class {c}Session(public val model: {c}Model?) : SessionTalk<ByteArray>() {{
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = 3_000L, gapMs = 20L)

    override val groups: List<SettingGroup> get() = emptyList()

    override fun start(): List<ByteArray> = emptyList()

    override fun allowed(message: ByteArray): Boolean = false

    override fun bytes(message: ByteArray): ByteArray = message

    override fun feed(bytes: ByteArray): Fed = Fed(false)
}}
'''

BRAND = '''package {pkg}.brands

import {pkg}.bluetooth.Brand
import {pkg}.bluetooth.ControlLink
import {pkg}.bluetooth.Paired
import {pkg}.protocol.EarbudState
import {pkg}.protocol.Model
import {pkg}.protocol.{d}.{c}Model
import {pkg}.protocol.{d}.{c}Models
import {pkg}.protocol.{d}.{c}Session

/**
 * SCAFFOLD: {name} ({app}), written from the research in docs/{d}/. Recognised by the model names of the app's tables and, as a fallback, by the brand word, so an
 * unlisted product still gets what its features offer. Not tried on any device.
 */
object {c}Spec : BrandSpec(Brand.{maker}) {{
    override val officialApp = "{app}"

    /** The words and confirmations of the brand's rows: data/{d}/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.{c}Rows.data

    override val offersRecording: Boolean get() = false

    private fun product(device: Paired): {c}Model? = {c}Models.ALL.firstOrNull {{ it.name == device.model }} ?: {c}Models.fromName(device.name)

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {{
        val known = {c}Models.fromName(name)
        if (known == null && !name.contains("{word}", ignoreCase = true)) return null
        return Paired(address, name, brand, null, known?.name)
    }}

    override fun model(device: Paired, state: EarbudState): Model? = null // SCAFFOLD: the shared model record the screens use

    override fun driver(device: Paired, host: DriverHost): BrandDriver = {c}Driver(host, product(device))
}}

private class {c}Driver(host: DriverHost, private val product: {c}Model?) : TalkDriver<ByteArray, {c}Session>(host) {{
    override fun talk(opened: ControlLink): {c}Session = {c}Session(product)
}}
'''

COMMANDS = {"_about": "SCAFFOLD: the curated table NAME's code is generated from (tools/new_brand.py): the app's features and commands, the models and the wire constants. See data/moondrop/commands.json.",
            "wire": {}, "features": {}, "commands": [], "models": []}

ROWS = {"brand": None, "class": None, "prefix": [], "strings": {}, "titles": {}, "title_prefixes": {}, "notes": {}, "groups": {}, "group_notes": {}, "options": {}, "option_keys": {}, "option_prefixes": {},
        "action_start": {}, "action_stop": {}, "levels": {}, "links": {}, "information_words": [], "behaviours": {}, "text_dialogs": {},
        "confirm": {"choices": {}, "actions": {}, "harmless": []}}

TABLE_PY = '''"""Generate the {name} device page's table from data/{d}/commands.json."""
import json
from html import escape

import device_pages

PAGE = device_pages.PAGES / "{d}.md"
START = "<!-- {d}-table:start (generated by tools/gen_{u}_table.py) -->"
END = "<!-- {d}-table:end -->"


def models():
    return json.loads((device_pages.ROOT / "data/{d}/commands.json").read_text(encoding="utf-8")).get("models", [])


def summary():
    rows = models()
    return {{"brand": "{name}", "models": len(rows), "tested": [row["name"] for row in rows if row.get("tested")]}}


def table():
    rows = []
    for row in models():
        status = "Hardware tested" if row.get("tested") else "Awaiting hardware test"
        cells = (row["name"], ", ".join(row.get("transport") if isinstance(row.get("transport"), list) else [str(row.get("transport", ""))]), status)
        rows.append("<tr>" + "".join(f"<td>{{escape(cell)}}</td>" for cell in cells) + "</tr>")
    headers = "<tr><th>Model</th><th>Control link</th><th>Status</th></tr>"
    return "\\n".join([START, "<table>", headers, *rows, "</table>", END])


if __name__ == "__main__":
    device_pages.main()
'''

PAGE = '''# {name} devices

SCAFFOLD: what PairFree shows for {name} ({app}), which models were tried (none yet), and what is not covered. The table is generated from `data/{d}/commands.json`.

<!-- {d}-table:start (generated by tools/gen_{u}_table.py) -->
<!-- {d}-table:end -->

See the [protocol notes](../{d}/PROTOCOL.md) for packet layouts and source evidence.
'''

SITE = '''    dict(
        slug="{d}", page="{d}", name="{name}", app="{app}",
        title="Open-source {app} alternative",
        lead="PairFree is a free, open-source Android and Windows app that controls {name} earbuds and headphones without the {app} app: no account, no internet access.",
        does=[
            "SCAFFOLD: what PairFree controls for {name}.",
        ],
        notes="{name} support is read from the {app} app. It has not been tried with PairFree on any product yet.",
    ),
'''

GENERIC_GENERATOR = '''
/** Writes a brand's wire constants, features, commands and models from data/<brand>/commands.json (written by tools/new_brand.py). */
abstract class GenerateBrandTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:Input
    abstract val brandClass: Property<String>

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val data = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        val b = brandClass.get()
        fun str(v: Any?) = "\\"" + (v as String).replace("\\\\", "\\\\\\\\").replace("\\"", "\\\\\\"").replace("$", "\\\\$") + "\\""
        fun num(v: Any?) = (v as Number).toInt()
        @Suppress("UNCHECKED_CAST")
        val wire = (data["wire"] as Map<String, Any?>?) ?: emptyMap()
        @Suppress("UNCHECKED_CAST")
        val features = (data["features"] as Map<String, Any?>?) ?: emptyMap()
        @Suppress("UNCHECKED_CAST")
        val commands = (data["commands"] as List<Map<String, Any?>>?) ?: emptyList()
        @Suppress("UNCHECKED_CAST")
        val models = (data["models"] as List<Map<String, Any?>>?) ?: emptyList()
        val out = StringBuilder()
        out.appendLine("// Generated from data/${b.lowercase()}/commands.json by the generate${b}Tables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        out.appendLine("public object ${b}Wire {")
        for ((k, v) in wire) out.appendLine(if (v is String) "    public const val ${k.uppercase()}: String = ${str(v)}" else "    public const val ${k.uppercase()}: Int = ${num(v)}")
        for ((k, v) in features) out.appendLine("    public const val FEATURE_${k.uppercase()}: Int = ${num(v)}")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** One command: [get] is the read's number (or the only one), [set] the write's, [notification] the number the change is notified with. */")
        out.appendLine("public class ${b}Command(public val id: String, public val feature: Int, public val get: Int, public val set: Int?, public val notification: Int?)")
        out.appendLine()
        out.appendLine("public object ${b}Commands {")
        out.appendLine("    public val ALL: List<${b}Command> = listOf(")
        for (c in commands) {
            val f = c["feature"]
            val feature = if (f is String) num(features.getValue(f)) else num(f ?: 0)
            out.appendLine("        ${b}Command(${str(c["id"])}, $feature, ${num(c["command"])}, ${c["set"]?.let { num(it).toString() } ?: "null"}, ${c["notification"]?.let { num(it).toString() } ?: "null"}),")
        }
        out.appendLine("    )")
        for (c in commands) out.appendLine("    public const val ${(c["id"] as String).uppercase().replace(Regex("[^A-Z0-9]"), "_")}: String = ${str(c["id"])}")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("public class ${b}Model(public val name: String, public val names: List<String>, public val transport: String, public val chip: String, public val kind: String)")
        out.appendLine()
        out.appendLine("public object ${b}Models {")
        out.appendLine("    public val ALL: List<${b}Model> = listOf(")
        for (m in models) {
            @Suppress("UNCHECKED_CAST")
            val names = ((m["bluetooth_names"] as List<String>?) ?: listOf(m["name"] as String)).joinToString(", ", "listOf(", ")") { str(it) }
            val transport = m["transport"].let { if (it is List<*>) it.firstOrNull() as String? else it as String? } ?: ""
            out.appendLine("        ${b}Model(${str(m["name"])}, $names, ${str(transport)}, ${str((m["chip"] as String?) ?: "")}, ${str((m["kind"] as String?) ?: "earbuds")}),")
        }
        out.appendLine("    )")
        out.appendLine()
        out.appendLine("    /** The product whose Bluetooth name is [name] (case and surrounding space do not count), or null. */")
        out.appendLine("    public fun fromName(name: String): ${b}Model? = ALL.firstOrNull { m -> m.names.any { it.equals(name.trim(), ignoreCase = true) } }")
        out.appendLine("}")
        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("${b}Tables.kt").writeText(out.toString())
    }
}
'''


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("dir", help="the brand's folder name, lower case (data/<dir>, docs/<dir>)")
    p.add_argument("--maker", required=True, help="the Maker enum constant, for example ACME")
    p.add_argument("--name", required=True, help="the brand as people know it")
    p.add_argument("--app", required=True, help="the official app's name")
    p.add_argument("--word", help="the brand word in Bluetooth names (default: --name)")
    p.add_argument("--class", dest="cls", help="the Kotlin class prefix (default: the folder name capitalised)")
    p.add_argument("--contributor", help="the line for CONTRIBUTORS.md: 'handle, pull request #N, what was sent'")
    a = p.parse_args(argv)
    d, u = a.dir, a.dir.replace("-", "_")
    c = a.cls or "".join(part.capitalize() for part in re.split(r"[-_]", d))
    word = a.word or a.name
    fmt = dict(pkg=PKG, d=d, u=u, c=c, name=a.name, app=a.app, maker=a.maker, word=word)

    # Identify.kt: the enum, the service rule (no service of its own), the model rule, the import.
    edit(IDENTIFY, "Maker enum", f", {a.maker} " if False else (lambda t: re.search(rf"enum class Maker \{{[^}}]*\b{a.maker}\b", t) is not None),
         lambda t: re.sub(r"(enum class Maker \{[^}]*?)(\s*\})", rf"\1, {a.maker}\2", t, count=1))
    edit(IDENTIFY, "Identify: no service of its own", lambda t: f"Maker.{a.maker}" in t.split("private fun modelName")[0],
         lambda t: re.sub(r"(^\s*Maker\.SOUNDPEATS[^\n]*?) -> false", rf"\1, Maker.{a.maker} -> false", t, count=1, flags=re.M) if "-> false" in t else None)
    edit(IDENTIFY, "Identify: model rule", f"Maker.{a.maker} -> {c}Models",
         lambda t: t.replace("        Maker.SAMSUNG, Maker.BOSE -> false", f"        Maker.{a.maker} -> {c}Models.fromName(name) != null\n        Maker.SAMSUNG, Maker.BOSE -> false", 1) if "        Maker.SAMSUNG, Maker.BOSE -> false" in t else None)

    def add_import(t):
        line = f"import {PKG}.protocol.{d}.{c}Models"
        imports = list(re.finditer(r"^import .*$", t, re.M))
        for m in imports:
            if m.group(0) > line:
                return t[:m.start()] + line + "\n" + t[m.start():]
        return t[:imports[-1].end()] + "\n" + line + t[imports[-1].end():] if imports else None
    edit(IDENTIFY, "Identify: import", f"{c}Models\n", add_import)

    edit(ROOT / "data/identify.json", "identify.json brand word", f'"{a.maker}":',
         lambda t: re.sub(r"(\"brand_words\": \{.*?)(\s*\n  \})", lambda m: m.group(1) + f',\n    "{a.maker}": ["{word}"]' + m.group(2), t, count=1, flags=re.S))

    def brands_all(t):
        m = re.search(r"val ALL: List<BrandSpec> by lazy \{\n\s*listOf\(\n(.*?)\n(\s*)\)\n", t, re.S)
        return None if not m else t[:m.end(1)] + f"\n            {c}Spec," + t[m.end(1):]
    edit(BRAND_DRIVER, "Brands.ALL", f"{c}Spec", brands_all)

    edit(GAP_AUDIT, "GapAuditTest brand", f'Brand("{d}"',
         lambda t: t.replace("        Brand(\"huawei\"", f'        Brand("{d}", "{d}", listOf("{c}Commands"), "{d}", listOf("{c}")),\n        Brand("huawei"', 1) if 'Brand("huawei"' in t else None)
    edit(IDENTIFY_TEST, "IdentifyTest model check", f"Maker.{a.maker} ->",
         lambda t: insert_after_last(t, r"^\s+Maker\.[A-Z0-9_]+ -> assertEquals\(model, .*$", f"                    Maker.{a.maker} -> assertEquals(model, {PKG}.protocol.{d}.{c}Models.fromName(name)?.name, name)"))

    # The table generator task and its source directory.
    edit(TABLES, "generic table generator class", "abstract class GenerateBrandTables", lambda t: t.rstrip("\n") + "\n" + GENERIC_GENERATOR)
    edit(TABLES, f"generate{c}Tables task", f"generate{c}Tables",
         lambda t: t.rstrip("\n") + f'''

val generate{c}Tables = tasks.register<GenerateBrandTables>("generate{c}Tables") {{
    commandsJson = rootProject.layout.projectDirectory.file("../data/{d}/commands.json")
    brandClass = "{c}"
    packageName = "{PKG}.protocol.{d}"
    outputDir = layout.buildDirectory.dir("generated/{d}")
}}
''')
    edit(PROTOCOL_BUILD, f"srcDir generate{c}Tables", f'tasks.named("generate{c}Tables")',
         lambda t: t.replace('    kotlin.srcDir(tasks.named("generateDellModels"))', f'    kotlin.srcDir(tasks.named("generate{c}Tables"))\n    kotlin.srcDir(tasks.named("generateDellModels"))', 1) if 'tasks.named("generateDellModels")' in t else None)
    edit(PROTOCOL_BUILD, f"test input data/{d}", f'data/{d}"',
         lambda t: t.replace('    inputs.dir(rootProject.layout.projectDirectory.dir("../data/sennheiser")).withPathSensitivity(PathSensitivity.RELATIVE)', f'    inputs.dir(rootProject.layout.projectDirectory.dir("../data/{d}")).withPathSensitivity(PathSensitivity.RELATIVE)\n    inputs.dir(rootProject.layout.projectDirectory.dir("../data/sennheiser")).withPathSensitivity(PathSensitivity.RELATIVE)', 1)
         if '../data/sennheiser")' in t else None)

    # Python tools and pages.
    edit(ROOT / "tools/device_pages.py", "device_pages import", f"import gen_{u}_table\n",
         lambda t: t.replace("    import gen_models_table\n", f"    import gen_models_table\n    import gen_{u}_table\n", 1) if "    import gen_models_table\n" in t else None)
    edit(ROOT / "tools/device_pages.py", "device_pages list", f"gen_{u}_table]",
         lambda t: re.sub(r"(return \[gen_models_table[^\]]*)\]", rf"\1, gen_{u}_table]", t, count=1))
    edit(ROOT / "tools/gen_site.py", "gen_site entry", f'slug="{d}"',
         lambda t: re.sub(r"(BRANDS = \[.*?\n)(\])", lambda m: m.group(1) + SITE.format(**fmt) + m.group(2), t, count=1, flags=re.S))
    edit(ROOT / "tools/gen_social_preview.py", "social preview name", f'"{a.name}"',
         lambda t: re.sub(r"(BRANDS = \[[^\]]*?)\]", rf'\1, "{a.name}"]', t, count=1))
    create(ROOT / f"tools/gen_{u}_table.py", TABLE_PY.format(**fmt))
    create(ROOT / f"docs/devices/{d}.md", PAGE.format(**fmt))

    def readme_list(t):
        m = re.search(r"(OnePlus, OPPO[^\n]*?),? (\w[\w ]*?) or (\w[\w ]*?)\.", t)
        if not m:
            return None
        return t[:m.start()] + f"{m.group(1)}, {m.group(2)}, {m.group(3)} or {a.name}." + t[m.end():]
    for path in (ROOT / "README.md", ROOT / "fastlane/metadata/android/en-US/full_description.txt"):
        edit(path, f"{path.name} brand list", lambda t: f" or {a.name}." in t, readme_list)
    edit(ROOT / "fastlane/metadata/android/en-US/full_description.txt", "F-Droid brand line", f"• {a.name}:",
         lambda t: insert_after_last(t, r"^• .*$", f"• {a.name}: models, none tried yet"))
    if a.contributor:
        edit(ROOT / "CONTRIBUTORS.md", "CONTRIBUTORS.md", a.contributor.split(",")[0].strip(), lambda t: t.rstrip("\n") + f"\n| {a.contributor} |\n")

    # New files.
    create(ROOT / f"android/protocol/src/main/kotlin/{PKG_DIR}/protocol/{d}/{c}Session.kt", SESSION.format(**fmt))
    create(ROOT / f"android/core/src/main/kotlin/{PKG_DIR}/brands/{c}.kt", BRAND.format(**fmt))
    cj = json.loads(json.dumps(COMMANDS).replace("{name}", a.name))
    create(ROOT / f"data/{d}/commands.json", json.dumps(cj, indent=2) + "\n")
    rows = dict(ROWS)
    rows["brand"] = d
    rows["class"] = c
    rows["prefix"] = [f"{d}_"]
    create(ROOT / f"data/{d}/rows.json", json.dumps(rows, indent=2) + "\n")
    subprocess.run([sys.executable, str(ROOT / "tools/gen_brand_rows.py")], check=True)  # the brand's Kotlin file the spec above reads

    # The registry list the wiring test checks, and the brand's build item.
    brands = json.loads((ROOT / "data/brands.json").read_text(encoding="utf-8")) if (ROOT / "data/brands.json").exists() else {}
    if d not in brands:
        brands[d] = {"maker": a.maker, "name": a.name, "class": c, "page": f"docs/devices/{d}.md", "slug": d, "table": f"gen_{u}_table"}
        write(ROOT / "data/brands.json", json.dumps(brands, indent=2) + "\n", "\n")
        note("done", "data/brands.json")
    else:
        note("already", "data/brands.json")
    reg = ROOT / "data/completeness.json"
    data = json.loads(reg.read_text(encoding="utf-8"))
    if not any(i["id"] == f"{d}-brand-build" for i in data["items"]):
        data["items"].append({"id": f"{d}-brand-build", "brand": d, "models": [f"All {a.name} products"], "status": "open",
                              "what": f"{a.name} is scaffolded (tools/new_brand.py): the session, the brand and the data are to be written from docs/{d}/ (docs/ADDING_A_VENDOR.md).",
                              "reported": "research pull request", "needs": "The integration itself; no user input.", "read": [], "evidence": []})
        reg.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        note("done", "completeness.json build item")
    else:
        note("already", "completeness.json build item")

    print("\n".join(report))
    return 1 if any(line.startswith("MISSING") for line in report) else 0


if __name__ == "__main__":
    sys.exit(main())
