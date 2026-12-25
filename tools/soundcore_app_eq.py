"""Which Soundcore models the vendor's own app gives an equalizer (owner, 2026-12-11, after the H30i's equalizer was
reported open although PairFree had offered it since 0.18.1: a stale sentence in the model's notes said otherwise).

The fact is read from the Soundcore app 5.0.35's restored code, outside the repo: a model's state parser (its
`AnalysisService`, or for the oldest models its `DeviceManager`) either stores the equalizer the earbuds report
(`setEqIndex`, `setCurEqValues`, `setCustomEqValues`, `setEqType`, `setEqCmdMode`) or never mentions one. The result is
`data/soundcore/app_eq.json`; `tools/test_soundcore_eq_audit.py` fails when a model the app gives an equalizer has none in
`devices.json` (`eq`, `eq_normalized` or `eq_row`) without a "blocked: ...; checked: ..." line, when a model that has one
is not in the app's list, and when a model's notes say it has none while it has.

usage:
    python tools/soundcore_app_eq.py RESEARCH_DIR            print the table
    python tools/soundcore_app_eq.py RESEARCH_DIR --write    write data/soundcore/app_eq.json

RESEARCH_DIR is the owner's restored-app folder (E:/Builds/research/soundcore-full-protocol-2026-11-13: its `live-jadx/sources`
and `per-model-analysis/model-protocol-routes.json`). Nothing of it is copied into the repo, only class names and the verdict.
"""
import json
import re
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
DEVICES = REPO / "data" / "soundcore" / "devices.json"
OUT = REPO / "data" / "soundcore" / "app_eq.json"
TOKENS = re.compile(r"setEqIndex|setCurEqValues|setCustomEqValues|setEqType|setEqCmdMode")

# Models the registry holds without parser classes: what was read instead.
NO_PARSER = {
    "D1102": "SDK-only registry entry (D1102ProductProfile); the AeroClip 2 Pro's screens are the D1105's, whose parser stores an equalizer",
    "D1302": "SDK-only registry entry (D1302ProductProfile); the Sleep Earbuds 4 Pro's app screens are the D1303's, whose parser stores none",
    "A3031": "not among the 165 registered keys of 5.0.35; the Vortex is read from Soundcore 2.9.9's A3951 manager, which stores an equalizer",
    "A3969": "its registry route names no parser of its own; docs/soundcore/PROTOCOL.md section 14 reads it with the A3948 classes (A3948MainActivity), whose parser stores an equalizer",
    "A300B": "not a registered key of 5.0.35 (the Q21i NC is the app's A3004311 family); read as the Q20i's, whose parser stores an equalizer",
}
# For those, the verdict taken from the model they are read as.
NO_PARSER_VERDICT = {"A3969": True, "D1102": True, "D1302": False, "A3031": True, "A300B": True}


def read_class(root, cls):
    p = root / "live-jadx" / "sources" / (cls.replace(".", "/") + ".java")
    return p.read_text(encoding="utf-8", errors="replace") if p.exists() else None


def table(root):
    routes = json.loads((root / "per-model-analysis" / "model-protocol-routes.json").read_text(encoding="utf-8"))["models"]
    by = {r["model"]: r for r in routes if "model" in r}
    devices = json.loads(DEVICES.read_text(encoding="utf-8"))["devices"]
    out = {}
    for d in devices:
        code = d["model"]
        route = by.get(code)
        classes = (route.get("explicit_parsers") or route.get("manager_classes") or []) if route else []
        sources = [(c, read_class(root, c)) for c in classes]
        sources = [(c, s) for c, s in sources if s is not None]
        if code in NO_PARSER:
            sources = []
        if sources:
            hits = {c.split(".")[-1]: sorted(set(TOKENS.findall(s))) for c, s in sources}
            reads = any(hits.values())
            via = next(((k, v[0]) for k, v in hits.items() if v), (sources[0][0].split(".")[-1], None))
            out[code] = {
                "reads_eq": reads,
                "parser": via[0],
                "evidence": f"{via[0]} calls {via[1]}" if reads else f"{via[0]} never stores an equalizer",
            }
        else:
            out[code] = {"reads_eq": NO_PARSER_VERDICT.get(code), "parser": None, "evidence": NO_PARSER.get(code, "no parser class in the restored registry")}
    return out


def main(argv):
    if not argv:
        print(__doc__)
        return 2
    root = Path(argv[0])
    result = table(root)
    if "--write" in argv:
        doc = {
            "_about": "Whether the Soundcore app 5.0.35 stores an equalizer for each model (docs/soundcore/PROTOCOL.md, 'The equalizer audit'); made by tools/soundcore_app_eq.py from the owner's restored app, checked by tools/test_soundcore_eq_audit.py. Class and method names only.",
            "models": result,
        }
        OUT.write_text(json.dumps(doc, indent=2, ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")
    for code, v in result.items():
        print(f"{code:8} {str(v['reads_eq']):6} {v['evidence']}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
