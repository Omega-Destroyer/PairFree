"""One-off: derives the `options` tables of data/<brand>/rows.json from what the legacy option lookup says (docs/ROWS_CLEANUP.md, phase 2).

    python tools/derive_option_tables.py EXPORT_DIR [--dry-run]

EXPORT_DIR holds option_export.tsv, written by `gradlew :core:test --tests "*LegacyOptionExport*" -PexportDir=EXPORT_DIR`: for every candidate key the result
of the legacy lookup for an option nobody names (`S`), for a number nobody names (`N`) and for each option whose result differs from the key-less one (`O`),
and the key-less results (`B`). Each result is read as: the option itself (`{o}`), the option humanised (`{H}`), the name of a string, or a name with
arguments (`name(a,b)`; an argument is `{o}`, `{n}` the option as a number, `{n+1}`, or `{band}` the number after "band"). A key whose results are not all of
these keeps its legacy lines. Keys of one brand with the same table share it; keys sharing a prefix with every candidate of that prefix become an
`option_prefixes` entry. The key-less results go to data/shared/rows.json as `option_any`.
"""
import collections
import json
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import migrate_rows as m  # noqa: E402

ROOT = m.ROOT
STRINGS = ROOT / "android/app/src/main/res/values/strings.xml"
SENTINEL = "zz_unknown_option"
NUMBER = "987654"


def string_names():
    text = STRINGS.read_text(encoding="utf-8")
    return {n: ("%d" in body and "%s" not in body) for n, body in re.findall(r'<string name="([^"]+)"[^>]*>(.*?)</string>', text, flags=re.S)}


def humanize(option):
    return option.replace("_", " ")[:1].upper() + option.replace("_", " ")[1:] if option else option


def classify(result, option, names):
    """The spec of a result for an option, or None when it is not one of the forms."""
    if result == option:
        return "{o}"
    if result != option and result == humanize(option):
        return "{H}"
    if result in names:
        return result
    mt = re.fullmatch(r"([A-Za-z0-9_]+)\((.*)\)", result)
    if not mt or mt.group(1) not in names:
        return "=" + result if re.fullmatch(r"[A-Za-z0-9 +./-]{1,40}", result) else None  # a literal, not localised (codec names)
    name, raw = mt.groups()
    out = []
    digits = option.lstrip("-").isdigit()
    tail = re.sub(r"^\D+", "", option)
    for arg in raw.split(","):
        if arg == option:
            out.append("{n}" if names[name] and digits else "{o}")
        elif digits and arg == str(int(option)):
            out.append("{n}")
        elif digits and arg == str(int(option) + 1):
            out.append("{n+1}")
        elif tail.isdigit() and not digits and arg == str(int(tail)):
            out.append("{tail}")
        elif arg.lstrip("-").isdigit():
            out.append(arg)
        else:
            return None
    return f"{name}({','.join(out)})"


def main():
    export = Path(sys.argv[1]) / "option_export.tsv"
    dry = "--dry-run" in sys.argv
    names = string_names()
    sentinel, number = {}, {}
    entries = collections.defaultdict(dict)
    any_option = {}
    for line in export.read_text(encoding="utf-8").splitlines():
        parts = line.split("\t")
        if parts[0] == "B":
            any_option[parts[1]] = parts[2]
        elif parts[0] == "S":
            sentinel[parts[1]] = parts[2]
        elif parts[0] == "N":
            number[parts[1]] = parts[2]
        elif parts[0] == "O":
            entries[parts[1]][parts[2]] = parts[3]
    keys = [k for k in sentinel if not k.startswith("moondrop_") and not k.startswith("jb_")]
    tables = {}
    skipped = []
    for key in keys:
        default = classify(sentinel[key], SENTINEL, names)
        numeric = classify(number[key], NUMBER, names)
        if default is None or numeric is None or ("(" in sentinel[key] and False):
            skipped.append((key, sentinel[key], number[key]))
            continue
        table = {}
        table["*"] = [default]  # always written: a key with a table never falls through to the key-less words
        same = [o for o in any_option if o not in entries[key]]  # options whose words the key's own lines do not change
        if len(same) == len(any_option) and same:
            table["@any"] = ["{any}"]  # the shared words win for those options (legacy order: their lines come first)
        elif same:
            for o in same:
                table[o] = ["{any}"]
        if numeric != default:
            table["#"] = [numeric]
        bad = False
        for option, result in entries[key].items():
            spec = classify(result, option, names)
            if spec is None:
                bad = True
                skipped.append((key, f"{option}", result))
                break
            base = table.get("#", table.get("*", ["{o}"]))[0] if option.lstrip("-").isdigit() else table.get("*", ["{o}"])[0]
            if spec != base:
                table[option] = [spec]
        if bad:
            continue
        if table:
            tables[key] = table
    # the key-less results
    shared_any = {}
    for option, result in any_option.items():
        spec = classify(result, option, names)
        if spec is not None:
            shared_any[option] = [spec]
        else:
            skipped.append(("~", option, result))
    # group by brand folder, share identical tables, prefix-group
    by_folder = collections.defaultdict(dict)
    for key, table in tables.items():
        by_folder[m.owner(key)][key] = table
    candidate_keys = [k for k in (ROOT / "android/core/src/test/resources/rows/keys.txt").read_text(encoding="utf-8").split() if not k.startswith("jb_")]
    report = {}
    for folder, ktables in sorted(by_folder.items()):
        groups = collections.defaultdict(list)
        for key, table in ktables.items():
            groups[json.dumps(table, sort_keys=True)].append(key)
        options, option_keys, option_prefixes = {}, {}, {}
        for n, (blob, group) in enumerate(sorted(groups.items(), key=lambda kv: sorted(kv[1])[0])):
            name = "t_" + sorted(group)[0]
            options[name] = json.loads(blob)
            group = sorted(group)
            prefix = None
            if len(group) >= 3:
                common = group[0]
                for k in group[1:]:
                    while not k.startswith(common):
                        common = common[:-1]
                common = common[:common.rfind("_") + 1] if "_" in common else ""
                if len(common) >= 4 and all(c in group or not c.startswith(common) for c in candidate_keys):
                    prefix = common
            if prefix:
                option_prefixes[prefix] = name
            else:
                for k in group:
                    option_keys[k] = name
        report[folder] = (len(ktables), len(options), len(option_keys), len(option_prefixes))
        if dry:
            continue
        path = ROOT / "data" / folder / "rows.json"
        rows = json.loads(path.read_text(encoding="utf-8"))
        rows["options"] = dict(sorted(options.items()))
        rows["option_keys"] = dict(sorted(option_keys.items()))
        rows["option_prefixes"] = dict(sorted(option_prefixes.items()))
        if folder == "shared":
            rows["option_any"] = dict(sorted(shared_any.items()))
        path.write_text(json.dumps(rows, indent=2, ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")
    print("folder: keys, tables, option_keys, option_prefixes")
    for folder, r in report.items():
        print(f"  {folder}: {r}")
    print(f"skipped {len(skipped)}:")
    for s in skipped[:60]:
        print("  ", s)


if __name__ == "__main__":
    main()
