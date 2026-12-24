"""Where each command PairFree can send came from (owner, 2026-12-22).

The vendor's own app is the source of every command (CLAUDE.md, Sources). A command whose table entry names an open-source project as its
`source` (OpenSCQ30 and the like) has to be found in the vendor's app too, or be listed as unverified with what was searched.

`data/<brand>/command_evidence.json` holds, per brand:
  evidence    {command id: [{"app": version, "file": path in the decompile, "note": optional}]}   where the app defines the command
  unverified  {command id: "unverified: ...; checked: ..."}                                  the app was searched and does not hold it
  semantics   {command id: text}                                                            where the number is in the app but means something else

`python tools/provenance_audit.py` lists what is missing and what is unverified; `tools/test_provenance.py` fails on the first.
Finding a command by its number shows that the app has it, not that a given model's body layout is the same: a model's own class
still has to be read for that, and what that read finds goes into `semantics` or the brand's protocol doc.
"""
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DATA = os.path.join(ROOT, "data")

# `source` values that say the vendor's own app is where the command was read.
APP_SOURCES = {"soundcore_app", "vendor_app", "app", "maestro_a", "maestro_b"}  # Pixel's two are the app's own transports
# `source` values that name an open-source project or a recording: these need evidence from the app.
OPEN_SOURCES = {"openscq30", "gadgetbridge", "librepods", "pbpctrl"}


def entries(node, out):
    if isinstance(node, dict):
        if "source" in node and ("id" in node or "name" in node):
            out.append(node)
        for value in node.values():
            entries(value, out)
    elif isinstance(node, list):
        for value in node:
            entries(value, out)
    return out


def brand_files():
    for brand in sorted(os.listdir(DATA)):
        path = os.path.join(DATA, brand, "commands.json")
        if os.path.isfile(path):
            yield brand, path


def load(path):
    with open(path, encoding="utf-8") as f:
        return json.load(f)


def audit():
    """Returns (problems, unverified): problems are what a test fails on, unverified is what is still open."""
    problems = []
    unverified = []
    for brand, path in brand_files():
        found = entries(load(path), [])
        if not found:
            continue
        evidence_path = os.path.join(DATA, brand, "command_evidence.json")
        evidence = load(evidence_path) if os.path.isfile(evidence_path) else {}
        have = evidence.get("evidence", {})
        listed = evidence.get("unverified", {})
        ids = set()
        for e in found:
            name = str(e.get("id") or e.get("name"))
            source = str(e.get("source"))
            ids.add(name)
            if source in APP_SOURCES:
                continue
            if source not in OPEN_SOURCES:
                problems.append(f"{brand}: command {name} has the source '{source}', which is neither an app source nor a listed open-source one (tools/provenance_audit.py)")
                continue
            if name in have and name in listed:
                problems.append(f"{brand}: command {name} is both in evidence and in unverified")
            elif name in have:
                for item in have[name]:
                    if not item.get("app") or not item.get("file"):
                        problems.append(f"{brand}: command {name}: an evidence item needs 'app' and 'file'")
            elif name in listed:
                reason = listed[name]
                unverified.append((brand, name, reason))
                if not (reason.startswith("unverified:") and "checked:" in reason):
                    problems.append(f"{brand}: command {name}: the reason must start with 'unverified:' and say 'checked: ...'")
            else:
                problems.append(f"{brand}: command {name} comes from '{source}' and is neither in evidence nor in unverified of command_evidence.json")
        for name in list(have) + list(listed):
            if name not in ids:
                problems.append(f"{brand}: command_evidence.json names {name}, which commands.json does not have")
    return problems, unverified


def main():
    problems, unverified = audit()
    for p in problems:
        print("PROBLEM", p)
    for brand, name, reason in unverified:
        print(f"UNVERIFIED {brand}: {name}: {reason[:120]}")
    print(f"{len(problems)} problems, {len(unverified)} unverified")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
