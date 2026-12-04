"""One-off: lifts the simple entries of the Android app's words tables (ui/SettingRows.kt) into each brand's data/<brand>/rows.json (docs/ROWS_CLEANUP.md, phase 2).

    python tools/migrate_rows.py [--dry-run]

A simple entry is a line of one of these tables that maps keys to one string and nothing else:
    settingTitle, settingNote   "key", "key2" -> stringResource(R.string.name)
    groupNote                   "key" -> stringResource(R.string.name)
    groupTitle                  "key" -> R.string.name
    actionStart, actionStop     "key" -> R.string.name
The keys go to the brand their prefix names (hw_ to huawei, dell_ to dell, ...), the unprefixed ones to data/shared/rows.json; the line is deleted from
SettingRows.kt and the brand's file in android/core registers its rows (`override val rows`). Everything the golden snapshot (LegacyWordsGoldenTest) covers
must still say the same afterwards; entries that are not simple stay in SettingRows.kt for hand work. Removed with the legacy tables in phase 3.
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SETTING_ROWS = ROOT / "android/app/src/main/kotlin/io/github/omegadestroyer/pairfree/ui/SettingRows.kt"
BRANDS_DIR = ROOT / "android/core/src/main/kotlin/io/github/omegadestroyer/pairfree/brands"

# key prefix -> (data folder, Kotlin class prefix, brand file)
PREFIXES = {
    "hw_": ("huawei", "Huawei"), "jbl_": ("jbl", "Jbl"), "sc_": ("soundcore", "Soundcore"), "a3954_": ("soundcore", "Soundcore"), "a3959_": ("soundcore", "Soundcore"),
    "ca_": ("cambridge", "Cambridge"), "sh_": ("sennheiser", "Sennheiser"), "baseus_": ("baseus", "Baseus"), "sk_": ("skullcandy", "Skullcandy"),
    "dell_": ("dell", "Dell"), "bose_": ("bose", "Bose"), "op_": ("oneplus", "Oneplus"), "oneplus_": ("oneplus", "Oneplus"), "ef_": ("earfun", "Earfun"),
    "sp_": ("soundpeats", "Soundpeats"), "nt_": ("nothing", "Nothing"), "fairbuds_": ("fairbuds", "Fairbuds"), "qcy_": ("qcy", "Qcy"), "moondrop_": ("moondrop", "Moondrop"),
}
SKIP_PREFIXES = ("jb_",)  # Jabra's words are generated from its own data (tools/gen_jabra_strings.py)
KEYS = r'((?:"[^"]+"(?:, )?)+)'

# table name in rows.json -> (start marker, end marker, arm pattern)
REGIONS = {
    "titles": ("private fun settingTitle(", "@Composable\nprivate fun touchTitle(", re.compile(r"^    " + KEYS + r" -> stringResource\(R\.string\.(\w+)\)$")),
    "notes": ("private fun settingNote(", "@Composable\nprivate fun jblP5Title(", re.compile(r"^    " + KEYS + r" -> stringResource\(R\.string\.(\w+)\)$")),
    "group_notes": ("private fun groupNote(", "@Composable\nprivate fun ultButtonTitle(", re.compile(r"^    " + KEYS + r" -> stringResource\(R\.string\.(\w+)\)$")),
    "groups": ("private fun groupTitle(", "@Composable\nprivate fun groupNote(", re.compile(r"^        " + KEYS + r" -> R\.string\.(\w+)$")),
    "action_start": ("private fun actionStart(key: String): Int = when", "private fun actionStop(key: String): Int", re.compile(r"^    " + KEYS + r" -> R\.string\.(\w+)$")),
    "action_stop": ("private fun actionStop(key: String): Int = when", None, re.compile(r"^    " + KEYS + r" -> R\.string\.(\w+)$")),
}


def owner(key):
    for prefix in SKIP_PREFIXES:
        if key.startswith(prefix):
            return None
    for prefix, (folder, _) in PREFIXES.items():
        if key.startswith(prefix):
            return folder
    return "shared"


def main():
    dry = "--dry-run" in sys.argv
    text = SETTING_ROWS.read_bytes().decode("utf-8")
    crlf = "\r\n" in text
    text = text.replace("\r\n", "\n")
    found = {}  # folder -> table -> key -> name
    remove = []  # (start, end) character ranges of lines to delete
    for table, (start_marker, end_marker, pattern) in REGIONS.items():
        a = text.index(start_marker)
        b = text.index(end_marker, a) if end_marker else len(text)
        pos = a
        for line in text[a:b].splitlines(True):
            m = pattern.match(line.rstrip("\n"))
            if m:
                keys = re.findall(r'"([^"]+)"', m.group(1))
                folders = {owner(k) for k in keys}
                if None not in folders:
                    for k in keys:
                        found.setdefault(owner(k), {}).setdefault(table, {}).setdefault(k, m.group(2))
                    remove.append((pos, pos + len(line)))
            pos += len(line)
    summary = {folder: {t: len(v) for t, v in tables.items()} for folder, tables in sorted(found.items())}
    print(json.dumps(summary, indent=1))
    if dry:
        return 0
    for folder, tables in found.items():
        path = ROOT / "data" / folder / "rows.json"
        rows = json.loads(path.read_text(encoding="utf-8")) if path.exists() else {"brand": folder}
        if folder == "shared":
            rows.update({"class": "Shared", "shared": True})
        else:
            rows.setdefault("class", next(c for f, c in PREFIXES.values() if f == folder))
            rows["prefix"] = sorted({p for p, (f, _) in PREFIXES.items() if f == folder})
        for table, entries in tables.items():
            merged = dict(rows.get(table, {}))
            for key, name in entries.items():
                merged.setdefault(key, name)
            rows[table] = dict(sorted(merged.items()))
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(rows, indent=2, ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")
    for a, b in sorted(remove, reverse=True):
        text = text[:a] + text[b:]
    SETTING_ROWS.write_bytes((text.replace("\n", "\r\n") if crlf else text).encode("utf-8"))
    # each brand's spec hands its rows to the lookup
    for folder in found:
        if folder in ("shared", "moondrop"):
            continue
        cls = next(c for f, c in PREFIXES.values() if f == folder)
        file = BRANDS_DIR / f"{cls}.kt"
        source = file.read_bytes().decode("utf-8")
        if "override val rows" in source:
            continue
        nl = "\r\n" if "\r\n" in source else "\n"
        m = re.search(r"^    override val officialApp = .*$", source, flags=re.M)
        line = f"    override val rows get() = io.github.omegadestroyer.pairfree.rows.{cls}Rows.data"
        source = source[:m.end()] + nl + nl + line + source[m.end():]
        file.write_bytes(source.encode("utf-8"))
    return 0


if __name__ == "__main__":
    sys.exit(main())
