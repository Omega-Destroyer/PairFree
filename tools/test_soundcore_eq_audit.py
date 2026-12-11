"""The equalizer audit of the Soundcore brand (owner, 2026-12-11).

The H30i's equalizer was reported open (issue #337, registry item soundcore-a3012-h30i-equalizer) although PairFree offered it from
0.18.1: a sentence in the model's notes still said "No equalizer is offered". These tests catch that class of miss for every model:

* `data/soundcore/app_eq.json` (made by `tools/soundcore_app_eq.py` from the Soundcore app's restored code) says which models the app
  gives an equalizer; each of them has `eq`, `eq_normalized` or `eq_row` in `devices.json`, or an `eq_blocked` line that says
  "blocked: <reason>; checked: <what was opened and what it showed>".
* a model PairFree offers an equalizer for is in that list as reading one, or says in `eq.note` why not.
* a model's notes never say it has no equalizer while it has one.
"""
import json
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEVICES = json.loads((ROOT / "data" / "soundcore" / "devices.json").read_text(encoding="utf-8"))["devices"]
APP = json.loads((ROOT / "data" / "soundcore" / "app_eq.json").read_text(encoding="utf-8"))["models"]

OFFERS = ("eq", "eq_normalized", "eq_row")
DENIAL = re.compile(r"\bno equali[sz]er\b|equali[sz]er[^.]{0,40}\b(?:is|are) not (?:offered|built)|none is offered", re.I)


def offers(model):
    return [k for k in OFFERS if k in model]


class SoundcoreEqAudit(unittest.TestCase):
    def test_every_model_is_in_the_app_table(self):
        self.assertEqual(sorted(m["model"] for m in DEVICES), sorted(APP))

    def test_a_model_the_app_gives_an_equalizer_has_one(self):
        missing = []
        for m in DEVICES:
            if APP[m["model"]]["reads_eq"] and not offers(m):
                blocked = m.get("eq_blocked", "")
                if not (blocked.startswith("blocked:") and "checked:" in blocked):
                    missing.append(f"{m['model']} {m['names'][0]}: {APP[m['model']]['evidence']}")
        self.assertEqual([], missing, "the app stores an equalizer for these models and PairFree offers none (build it, or write eq_blocked as 'blocked: <reason>; checked: <what was opened>')")

    def test_a_model_with_a_blocker_has_no_equalizer(self):
        for m in DEVICES:
            if "eq_blocked" in m:
                self.assertFalse(offers(m), f"{m['model']} has an equalizer now: delete its eq_blocked")

    def test_an_equalizer_has_a_source_in_the_app_table(self):
        for m in DEVICES:
            app = APP[m["model"]]
            if offers(m) and app["reads_eq"] is not True:
                self.assertTrue(m.get("eq", {}).get("note") or m.get("eq_why"), f"{m['model']} offers an equalizer but the app table says {app['reads_eq']}: say why in eq.note or eq_why")

    def test_a_model_the_app_gives_none_offers_none(self):
        for m in DEVICES:
            if APP[m["model"]]["reads_eq"] is False:
                self.assertFalse(offers(m), f"{m['model']}: the app's parser stores no equalizer")

    def test_notes_do_not_deny_an_equalizer_the_model_has(self):
        for m in DEVICES:
            notes = m.get("notes", "")
            notes = " ".join(notes) if isinstance(notes, list) else notes
            if offers(m) and DENIAL.search(notes):
                self.fail(f"{m['model']} offers an equalizer but its notes deny one: {DENIAL.search(notes).group(0)!r}")

    def test_the_docs_do_not_deny_an_equalizer_either(self):
        text = (ROOT / "docs" / "soundcore" / "PROTOCOL.md").read_text(encoding="utf-8")
        for m in DEVICES:
            if not offers(m):
                continue
            for name in [m["model"]] + m["names"]:
                for line in text.splitlines():
                    if name in line and DENIAL.search(line):
                        self.fail(f"docs/soundcore/PROTOCOL.md denies an equalizer for {name}: {line.strip()[:160]}")


if __name__ == "__main__":
    unittest.main()
