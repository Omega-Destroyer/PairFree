"""Checks a vendor research package (package v1) before anyone builds from it.

    python tools/check_research.py <folder>                  # a `submission/` folder, or a pull request's data/<vendor>/research
    # (for data/<vendor>/research the four markdown files may sit in docs/<vendor>/ beside it: both layouts are read)
    python tools/check_research.py --brand moondrop           # docs/moondrop and data/moondrop/research of this repository
    python tools/check_research.py --brand moondrop --prompt  # also print a prompt to paste back to the contributor's model
    python tools/check_research.py <folder> --legacy          # the older six-file package: missing v1 files are warnings

The package is described in `.github/vendor-research/INSTRUCTIONS.md`. Exit code 1 when there is an error.
Errors are what stops an integration; warnings are what the integrator will have to read from the app itself.
"""
import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

MARKDOWN = ("FINDINGS.md", "PROTOCOL.md", "settings.md", "OPEN.md")
JSON_V0 = ("models.json", "commands.json")
JSON_V1 = ("controls.json", "routing.json", "vectors.json")
STATUSES = {"read", "inferred", "emulated", "recorded"}
KINDS = {"earbuds", "headphones", "speaker", "dac", "dongle", "case", "other"}
CONTROL_KINDS = {"toggle", "choice", "level", "action", "gesture_map", "text", "info", "eq", "list"}
TRANSPORTS = {"classic", "ble", "usb-hid", "usb-control", "speaker-ble", "wifi", "other"}
VIA = {"name", "service", "sku", "server", "usb-product-string", "usb-id", "manual", "none"}
DANGEROUS = re.compile(r"factory.?reset|reboot|restart|power.?off|shut.?down|firmware|ota\b|upgrade|update.?mode|format|erase|wipe|delete|unpair|clear.?pair", re.I)

# What must not be in a package (docs/vendor-research INSTRUCTIONS.md, hard rules and step 5).
SECRET = re.compile(r"-----BEGIN (?:[A-Z ]+ )?(?:PRIVATE KEY|CERTIFICATE)-----|\b(?:api[_-]?key|secret|passwd|password|bearer)\b\s*[:=]\s*\S{8,}", re.I)
ADDRESS = re.compile(r"\b(?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}\b")
CODE = re.compile(r"^\s*(?:import (?:android|java|kotlin|javax)\.|\.(?:class|method|field|end method|locals)\b|package [a-z]+\.[a-z.]+;|public (?:final )?(?:static )?(?:class|void|int|byte)\b)", re.M)
MAX_BYTES = 1_000_000

# Words that mark a value, label or unit the research left to the integrator ("labels require a UI table"). The app's screens and string tables hold them.
UNRESOLVED = re.compile(
    r"labels?\s+(?:require|need|not\s+(?:established|asserted|named|known|inferred|fixed)|unknown|unresolved)"
    r"|(?:require|needs?)s?\s+(?:a\s+)?(?:UI|model|screen)\s+(?:table|metadata|map|label)"
    r"|no\s+(?:stock\s+)?(?:Flutter|UI|screen)[^.;|]{0,40}label"
    r"|names?\s+(?:of|for)\s+[^.;|]{0,30}not\s+(?:inferred|established|known)"
    r"|units?\s+(?:unresolved|unknown|not\s+established|not\s+named)"
    r"|raw\s+(?:index|value|byte)[^.;|]{0,30}no\s+(?:labels?|scale)"
    r"|no\s+universal\s+(?:mode\s+)?labels?|not\s+universally\s+labelled",
    re.I,
)


class Report:
    def __init__(self):
        self.items = []

    def add(self, severity, where, message, ask=None):
        self.items.append({"severity": severity, "where": where, "message": message, "ask": ask or message})

    def error(self, where, message, ask=None):
        self.add("error", where, message, ask)

    def warn(self, where, message, ask=None):
        self.add("warn", where, message, ask)

    @property
    def errors(self):
        return [i for i in self.items if i["severity"] == "error"]


def load(folder: Path | None, brand: str | None):
    """The package's files by name: from one folder, or from docs/<brand> and data/<brand>/research of the repository."""
    sources = [folder] if folder else [ROOT / "docs" / brand, ROOT / "data" / brand / "research"]
    # A pull request puts the markdown in docs/<vendor>/ and the JSON in data/<vendor>/research/ (the contributor README says so): read both.
    if folder and folder.resolve().name == "research" and folder.resolve().parent.parent.name == "data":
        resolved = folder.resolve()
        sources.append(resolved.parent.parent.parent / "docs" / resolved.parent.name)
    files = {}
    for source in sources:
        if not source.is_dir():
            continue
        for path in source.iterdir():
            if path.is_file() and path.name in MARKDOWN + JSON_V0 + JSON_V1 and path.name not in files:
                files[path.name] = path
    return files, sources


def rows_of(data, *keys):
    """The list of rows of a JSON file: the first of `keys` that holds a list, or the top-level list."""
    if isinstance(data, list):
        return data
    for key in keys:
        if isinstance(data.get(key), list):
            return data[key]
    return []


def evidence_ok(row):
    ev = row.get("evidence")
    return bool(ev) and (isinstance(ev, str) and ev.strip() or isinstance(ev, list) and any(str(e).strip() for e in ev))


def check(files: dict, legacy: bool = False) -> Report:
    r = Report()
    texts = {}
    for name, path in files.items():
        raw = path.read_bytes()
        if len(raw) > MAX_BYTES:
            r.error(name, f"{name} is {len(raw)} bytes; a package file is at most 1 MB", f"{name} is too large; keep it under 1 MB and describe, do not paste.")
        text = raw.decode("utf-8", errors="replace")
        texts[name] = text
        if SECRET.search(text):
            r.error(name, "looks like a key, token or password", f"{name}: remove anything that looks like a key, token, password or certificate.")
        if ADDRESS.search(text):
            r.error(name, "holds a Bluetooth address", f"{name}: remove every Bluetooth address (xx:xx:xx:xx:xx:xx).")
        if CODE.search(text):
            r.error(name, "holds pasted code (Java, Kotlin or smali)", f"{name}: remove pasted or decompiled code; describe what it does.")

    for name in MARKDOWN + JSON_V0:
        if name not in files:
            r.error(name, "missing", f"Add {name} (see INSTRUCTIONS.md, step 4).")
    for name in JSON_V1:
        if name not in files:
            (r.warn if legacy else r.error)(name, "missing (package v1)", f"Add {name}: it is part of package v1 (INSTRUCTIONS.md, step 4).")

    data = {}
    for name in JSON_V0 + JSON_V1:
        if name in files:
            try:
                data[name] = json.loads(texts[name])
            except json.JSONDecodeError as e:
                r.error(name, f"not valid JSON: {e}", f"{name} is not valid JSON ({e}); fix it.")

    # OPEN.md: every block carries what was checked.
    open_text = texts.get("OPEN.md", "")
    for number, line in enumerate(open_text.splitlines(), 1):
        if "blocked:" in line.lower() and "checked:" not in line.lower():
            r.error("OPEN.md", f"line {number}: 'blocked:' without 'checked:'", f"OPEN.md line {number}: every blocker must read 'blocked: <reason>; checked: <what you opened and what it showed>'.")

    for number, line in enumerate(texts.get("settings.md", "").splitlines(), 1):
        hit = UNRESOLVED.search(line)
        if hit and line.lstrip().startswith("|"):
            label = line.strip("| ").split("|")[1].strip() if line.count("|") > 2 else f"line {number}"
            (r.warn if legacy else r.error)("settings.md", f"{label}: unresolved ({hit.group(0).strip()!r})", f"settings.md '{label}': the row says '{hit.group(0).strip()}'. Read the app's screens and give the labels, values or unit.")

    # Links between the markdown files resolve.
    for name in MARKDOWN:
        for ref in re.findall(r"\]\(([^)#]+)(?:#[^)]*)?\)", texts.get(name, "")):
            if ref.startswith(("http://", "https://", "mailto:")):
                continue
            if Path(ref).name not in files and not (ROOT / "docs").joinpath(ref).exists():
                r.warn(name, f"link {ref} does not resolve", f"{name}: the link {ref} points at a file that is not in the package.")

    commands = rows_of(data.get("commands.json", {}), "commands")
    report_unresolved = r.warn if legacy else r.error
    ids = []
    for c in commands:
        cid = c.get("id")
        ids.append(cid)
        if not cid:
            r.error("commands.json", "a row without id", "commands.json: every row needs an id.")
            continue
        if not evidence_ok(c):
            r.error("commands.json", f"{cid}: no evidence", f"commands.json {cid}: give the evidence (class and method, resource, native symbol and offset).")
        if c.get("status") not in STATUSES:
            r.error("commands.json", f"{cid}: status must be one of {sorted(STATUSES)}", f"commands.json {cid}: status must be read, inferred, emulated or recorded.")
        if c.get("direction") not in {"read", "write", "notification", "unresolved"}:
            r.warn("commands.json", f"{cid}: direction {c.get('direction')!r}", f"commands.json {cid}: direction must be read, write or notification.")
        blob = " ".join(str(c.get(k, "")) for k in ("payload", "values", "reply", "note", "meaning"))
        hit = UNRESOLVED.search(blob)
        if hit and not c.get("unused_reason"):
            report_unresolved("commands.json", f"{cid}: unresolved label, value or unit ({hit.group(0).strip()!r})", f"commands.json {cid}: the layout says '{hit.group(0).strip()}'. Read the app's screen code and string tables and give the labels, value table or unit (controls.json), or write 'blocked: <reason>; checked: <what you opened>'.")
        if c.get("direction") == "write" and DANGEROUS.search(str(c.get("name", ""))) and c.get("never_send") is not True:
            r.error("commands.json", f"{cid} ({c.get('name')}): looks dangerous but is not marked never_send", f"commands.json {cid}: a command named like a reset, power, update or delete must say never_send: true, or say why it is safe.")
    if len(set(i for i in ids if i)) != len([i for i in ids if i]):
        r.error("commands.json", "duplicate command ids", "commands.json: every command id is unique.")

    models = rows_of(data.get("models.json", {}), "models")
    for m in models:
        name = m.get("name")
        if not name:
            r.error("models.json", "a model without a name", "models.json: every model needs a name.")
            continue
        if not evidence_ok(m):
            r.error("models.json", f"{name}: no evidence", f"models.json {name}: give the evidence.")
        if m.get("status") not in STATUSES:
            r.error("models.json", f"{name}: status", f"models.json {name}: status must be read, inferred, emulated or recorded.")
        if m.get("kind") not in KINDS:
            r.error("models.json", f"{name}: kind {m.get('kind')!r}", f"models.json {name}: kind must be one of {sorted(KINDS)}.")

    # Routing: every product has a transport, a protocol, and a way the app identifies it.
    routing = data.get("routing.json")
    if routing is not None:
        products = rows_of(routing, "products")
        routed = set()
        if not products:
            r.error("routing.json", "no products", "routing.json: list every product with its transport, protocol and identification.")
        for p in products:
            name = p.get("name")
            routed.add(name)
            for field in ("transport", "protocol"):
                if not p.get(field):
                    r.error("routing.json", f"{name}: no {field}", f"routing.json {name}: say its {field}.")
            for t in (p.get("transport") if isinstance(p.get("transport"), list) else [p.get("transport")]):
                if t and t not in TRANSPORTS:
                    r.warn("routing.json", f"{name}: transport {t!r}", f"routing.json {name}: transport should be one of {sorted(TRANSPORTS)}.")
            ident = p.get("identify") or {}
            if ident.get("via") not in VIA:
                r.error("routing.json", f"{name}: identify.via missing or unknown", f"routing.json {name}: say how the app tells this product apart (identify.via: one of {sorted(VIA)}) and give the names, UUIDs, ids or the server request.")
            if not evidence_ok(p) or p.get("status") not in STATUSES:
                r.error("routing.json", f"{name}: evidence or status", f"routing.json {name}: give evidence and status.")
        if "identification" not in routing and isinstance(routing, dict):
            r.warn("routing.json", "no identification summary", "routing.json: add an 'identification' paragraph saying how the app finds its product among the paired or connected devices.")
        for m in models:
            if m.get("name") not in routed and m.get("kind") != "speaker":
                r.warn("routing.json", f"model {m.get('name')} has no route", f"routing.json: add a route for the model {m.get('name')}.")

    # Controls: layouts without labels are not finished.
    controls = rows_of(data.get("controls.json", {}), "controls")
    referenced = set()
    for c in controls:
        cid = c.get("id")
        kind = c.get("kind")
        if not cid:
            r.error("controls.json", "a control without id", "controls.json: every control needs an id.")
            continue
        if kind not in CONTROL_KINDS:
            r.error("controls.json", f"{cid}: kind {kind!r}", f"controls.json {cid}: kind must be one of {sorted(CONTROL_KINDS)}.")
        if not str(c.get("label", "")).strip():
            r.error("controls.json", f"{cid}: no label", f"controls.json {cid}: give the app's own English label (or 'none shown' and where the app names it).")
        if not evidence_ok(c) or c.get("status") not in STATUSES:
            r.error("controls.json", f"{cid}: evidence or status", f"controls.json {cid}: give evidence and status.")
        for key in ("read", "write"):
            for command in c.get(key) or []:
                referenced.add(command)
                if command not in ids and ids:
                    r.error("controls.json", f"{cid}: {key} command {command} is not in commands.json", f"controls.json {cid}: the command {command} is not in commands.json.")
        values = c.get("values")
        if kind in {"toggle", "choice"} and not (isinstance(values, dict) and values and all(str(v).strip() for v in values.values())):
            r.error("controls.json", f"{cid}: no value table with labels", f"controls.json {cid}: give every value with the app's label (values: raw -> label), and which order the UI lists them in.")
        if kind == "gesture_map":
            slots = c.get("slots")
            actions = c.get("actions")
            if not (isinstance(slots, list) and slots and all(str(s.get("label", "")).strip() for s in slots)):
                r.error("controls.json", f"{cid}: gesture slots without labels", f"controls.json {cid}: list every gesture or button slot in payload order with the app's label for each.")
            if not (isinstance(actions, dict) and actions and all(str(v).strip() for v in actions.values())):
                r.error("controls.json", f"{cid}: no action table", f"controls.json {cid}: give the action table (raw -> app label) the screen offers, per feature version.")
        if kind == "level" and not all(k in c for k in ("min", "max")):
            r.error("controls.json", f"{cid}: level without min and max", f"controls.json {cid}: give min, max and unit.")
        if not c.get("models"):
            r.warn("controls.json", f"{cid}: no models", f"controls.json {cid}: say which models or feature versions have it ('all' if every one).")
    if controls:
        for cid in ids:
            c = next((x for x in commands if x.get("id") == cid), {})
            if cid and cid not in referenced and not c.get("unused_reason") and not c.get("never_send") and c.get("direction") != "notification":
                r.warn("commands.json", f"{cid}: used by no control and no unused_reason", f"commands.json {cid}: name the control that uses it (controls.json read/write), or give unused_reason.")

    # What the first hand-in most often lacks (owner, 2026-12-09, after the realme package): ids, per-model features, one protocol table per family.
    protocols = sorted({p.get("protocol") for p in rows_of(routing, "products")} - {None, ""}) if routing is not None else []
    if models and not legacy:
        bare = [m.get("name") for m in models if not m.get("product_ids") and not m.get("product_id_source") and m.get("kind") != "speaker"]
        if bare:
            r.warn("models.json", f"{len(bare)} models have no product_ids ({', '.join(str(b) for b in bare[:3])}...)",
                   "models.json: give each model's product id (what the earbuds answer, or the id the app maps their name to), or product_id_source saying the app reads it from the device at run time.")
        if all(len([f for f in (m.get("features") or []) if f]) <= 1 for m in models):
            r.warn("models.json", "no model has features beyond one tag",
                   "models.json: give each model's feature list (the screens and items the app shows for it: noise modes, EQ presets, gesture menus, switches). A route name alone is not a feature list.")
    if routing is not None and any(c.get("kind") == "eq" for c in rows_of(data.get("controls.json", {}), "controls")):
        if all(str(p.get("eq_route") or "none").lower() == "none" for p in rows_of(routing, "products")):
            r.warn("routing.json", "every product has eq_route none although controls.json has an equalizer", "routing.json: say, per product, how its equalizer is reached (eq_route).")
    for c in rows_of(data.get("controls.json", {}), "controls"):
        if c.get("status") == "inferred" and isinstance(c.get("values"), dict) and c.get("values"):
            r.warn("controls.json", f"{c.get('id')}: the value table is inferred", f"controls.json {c.get('id')}: read the value table from the screen code and the wire bytes (status read), do not infer it.")
    findings = texts.get("FINDINGS.md", "")
    for m in re.finditer(r"\b(\d+)\s+(?:TL\s+)?commands?\b", findings):
        if commands and abs(int(m.group(1)) - len(commands)) > 0 and "recorded" not in m.group(0):
            r.warn("FINDINGS.md", f"says {m.group(1)} commands but commands.json holds {len(commands)}", "FINDINGS.md and commands.json disagree on the number of commands: account for every id (INSTRUCTIONS.md step 2.5).")
            break
    protocol_text = texts.get("PROTOCOL.md", "").lower() + texts.get("OPEN.md", "").lower()
    for family in protocols:
        if len(protocols) > 1 and family.lower() not in protocol_text:
            r.warn("PROTOCOL.md", f"protocol family {family!r} is routed but not described",
                   f"PROTOCOL.md: describe the {family} family (its framing, service UUID and commands), or write 'blocked: <reason>; checked: <what you opened>' in OPEN.md for it.")

    # Vectors: hand-built frames and native outputs the tests can load.
    vectors = rows_of(data.get("vectors.json", {}), "vectors")
    if "vectors.json" in data and not vectors:
        r.error("vectors.json", "no vectors", "vectors.json: give at least the worked example frames of PROTOCOL.md, in the fixed shape (name, input, bytes, evidence, status).")
    for v in vectors:
        name = v.get("name", "?")
        hexbytes = str(v.get("bytes", "")).replace(" ", "")
        if not re.fullmatch(r"(?:[0-9A-Fa-f]{2})+", hexbytes):
            r.error("vectors.json", f"{name}: bytes is not hex", f"vectors.json {name}: bytes must be hexadecimal.")
        if not evidence_ok(v) or v.get("status") not in STATUSES:
            r.error("vectors.json", f"{name}: evidence or status", f"vectors.json {name}: give evidence and status.")
    return r


def prompt(report: Report, brand: str) -> str:
    out = [
        f"Your {brand} research package was checked against PairFree's package v1 (PairFree/.github/vendor-research/INSTRUCTIONS.md). "
        "Please fix each point below from the vendor's app (not from memory), update the files, run `python PairFree/tools/check_research.py submission/` until it reports no error, "
        "and say in a comment on the pull request what you changed. Do not add code, keys, firmware or personal data."
    ]
    by_file = {}
    for item in report.items:
        by_file.setdefault(item["where"], []).append(item)
    for where, items in sorted(by_file.items()):
        out.append(f"\n{where}")
        for item in items:
            out.append(f"- [{item['severity']}] {item['ask']}")
    return "\n".join(out) + "\n"


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("folder", nargs="?", type=Path)
    p.add_argument("--brand")
    p.add_argument("--legacy", action="store_true")
    p.add_argument("--prompt", action="store_true")
    p.add_argument("--json", action="store_true")
    args = p.parse_args(argv)
    if not args.folder and not args.brand:
        p.error("give a folder or --brand")
    files, sources = load(args.folder, args.brand)
    if not files:
        print("no package files found in " + ", ".join(str(s) for s in sources))
        return 2
    report = check(files, legacy=args.legacy)
    if args.json:
        print(json.dumps(report.items, indent=2))
    else:
        for item in report.items:
            print(f"{item['severity'].upper():5} {item['where']}: {item['message']}")
        print(f"\n{len(report.errors)} errors, {len(report.items) - len(report.errors)} warnings in {len(files)} files")
    if args.prompt and report.items:
        print("\n----- paste this to the contributor's model -----\n" + prompt(report, args.brand or args.folder.name))
    return 1 if report.errors else 0


if __name__ == "__main__":
    sys.exit(main())
