"""The feature audit of the Soundcore brand (owner, 2026-12-11, after the H30i's equalizer was built but its notes said it was not).

`test_soundcore_eq_audit.py` does this for the equalizer. This one does it for the other settings a model's entry can hold:

* a feature the entry has (a state field, a button group with a reset, a feature id) is never denied in the model's notes
  ("not offered", "not confirmed", "not built", "does not read"...) or in a line of docs/soundcore/PROTOCOL.md that names the model;
* a model the Soundcore app serves with the shared touch-control screen has the reset its Reset footer sends (`04 82`), unless the
  app has no such screen for it (`REPORTLESS` below names the models read and why).
"""
import json
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEVICES = json.loads((ROOT / "data" / "soundcore" / "devices.json").read_text(encoding="utf-8"))["devices"]
PROTOCOL = (ROOT / "docs" / "soundcore" / "PROTOCOL.md").read_text(encoding="utf-8")

# Models with touch controls and no reset: the Soundcore app (5.0.35) has no controls screen for them (A3909MainActivity, which A3909ProductModel and
# A3910ProductModel return, has no route to TwsCustomUIActivity or a custom-controls activity; the Liberty 2's A3913ProduceModel is the same family),
# so there is no Reset footer to copy. Every other model with a button group has one (2026-12-12, each model's own main activity read).
NO_CONTROLS_SCREEN = {"A3909", "A3910", "A3913"}

# feature -> (words that name it in prose, how to tell the model has it)
FEATURES = {
    "touch tone": (r"touch tone|tap tone", lambda m: has_field(m, "touch_tone")),
    "low battery prompt": (r"low[- ]battery (?:prompt|alert)", lambda m: has_field(m, "low_battery_prompt")),
    "auto power-off prompt": (r"auto power-off prompt|power-off prompt", lambda m: has_field(m, "auto_power_off_prompt")),
    "mode switch prompt": (r"mode switch prompt|switching modes", lambda m: has_field(m, "listening_mode_prompt")),
    "sleep timer": (r"sleep timer", lambda m: "sleep_timer" in features(m)),
    "alarms": (r"\balarms?\b", lambda m: "sleep_alarms" in features(m)),
    "listening mode": (r"listening mode|sleep mode", lambda m: has_field(m, "listening_mode")),
    "touch controls reset": (r"\breset\b[^.]{0,60}(?:defaults|touch)|\b04 82\b", lambda m: m.get("buttons", {}).get("reset") is True),
    "noise cycle": (r"noise[- ](?:control )?cycle|cycle byte", lambda m: has_field(m, "sound_mode_cycle") or "ambient_sound_mode_cycle_flags" in features(m)),
}
DENIAL = re.compile(
    r"not (?:yet )?(?:offered|confirmed|built|read|shown|implemented|used)|does not (?:offer|read|show|have|send)|no (?:reset|alarm|cycle)|"
    r"(?:was|were|is|are) not (?:recorded|offered|built|read)|PairFree does not offer",
    re.I,
)


def features(m):
    return set(m.get("openscq30", {}).get("features", [])) | set(m.get("soundcore_app", {}).get("features", [])) | set(m.get("extra_features", []))


def has_field(m, name):
    return any(f[0].removeprefix("optional:") == name for f in m.get("state", []))


def notes_of(m):
    notes = m.get("notes", "")
    return " ".join(notes) if isinstance(notes, list) else notes


def sentences(text):
    return [s for s in re.split(r"(?<=[.;])\s+|\n", text) if s.strip()]


class SoundcoreFeatureAudit(unittest.TestCase):
    def test_the_notes_do_not_deny_a_feature_the_model_has(self):
        problems = []
        for m in DEVICES:
            for s in sentences(notes_of(m)):
                for name, (words, has) in FEATURES.items():
                    if has(m) and re.search(words, s, re.I) and DENIAL.search(s):
                        problems.append(f"{m['model']} has {name}: notes say {s.strip()[:170]!r}")
        self.assertEqual([], problems)

    def test_the_buttons_note_does_not_deny_a_reset_the_model_has(self):
        for m in DEVICES:
            b = m.get("buttons", {})
            if b.get("reset") and DENIAL.search(b.get("note", "") if re.search(r"reset", b.get("note", ""), re.I) else ""):
                self.fail(f"{m['model']} offers the reset but its buttons note denies it: {b['note'][:160]!r}")

    def test_the_protocol_doc_does_not_deny_a_feature_by_model_name(self):
        problems = []
        lines = PROTOCOL.splitlines()
        for m in DEVICES:
            names = [m["model"]] + m.get("names", [])
            for i, line in enumerate(lines):
                if not any(re.search(r"\b" + re.escape(n) + r"\b", line) for n in names):
                    continue
                for name, (words, has) in FEATURES.items():
                    if has(m) and re.search(words, line, re.I) and DENIAL.search(line):
                        problems.append(f"{m['model']} has {name}; PROTOCOL.md line {i + 1}: {line.strip()[:160]!r}")
        self.assertEqual([], problems)

    def test_every_model_with_touch_controls_has_the_reset_the_app_gives_them(self):
        missing = [m["model"] for m in DEVICES if m.get("buttons", {}).get("groups") and not m["buttons"].get("reset") and m["model"] not in NO_CONTROLS_SCREEN]
        self.assertEqual([], missing, "the app's shared controls screen ends in a Reset footer (04 82): set buttons.reset, or name the model in NO_CONTROLS_SCREEN with what was read")

    def test_a_model_with_a_reset_has_touch_controls(self):
        for m in DEVICES:
            if m.get("buttons", {}).get("reset"):
                self.assertTrue(m["buttons"].get("groups"), f"{m['model']}: reset without a button group")


# The models whose Soundcore app (3.3.0 and 5.0.35) has an LDAC screen: the "sound quality" page (`A3952SoundQualityActivity`, `A3956SoundQualityActivity`,
# `SoundQualityActivity`, `A3953SoundActivity`, the `SoundModeModel` row of the more screens, the Liberty 4 Pro's and Liberty 5's main screens). A model here
# must read LDAC: a state field `ldac`, or `ldac_read` for the A3951 family, whose LDAC is a reply of its own (`01 7F`). Found missing on 2026-12-15: the
# Liberty 4 NC (A3947: `A3947AnalysisService` sets LDAC from the byte after the wear detection byte, `A3947MoreActivity.llSoundMode` opens the
# screen), the Space 2 Pro and Pro Max (D1406, D1407: record 27 bit 2, `D1406MoreDataProvider` routes `SoundModeModel` to `A3956SoundQualityActivity`),
# and the Liberty 2 Pro+ and Liberty Air 2 Pro (A3930, A3951: `A3951MainVM.hasLDAC`, `A3951MoreVM.initLdac`, `SoundQualityActivity`).
# The other models whose analysis service sets LDAC have no screen for it (their code only reads it to grey out game mode or the dual device list).
APP_OFFERS_LDAC = {
    "A3035", "A3040", "A3062", "A3871", "A3875", "A3936", "A3947", "A3930", "A3951", "A3952", "A3953", "A3954", "A3957",
    "D1202", "D1202C", "D1203", "D1204", "D1205", "D1206", "D1402", "D1406", "D1407",
}


class SoundcoreLdacAudit(unittest.TestCase):
    def test_every_model_whose_app_has_an_ldac_screen_reads_ldac(self):
        by_model = {m["model"]: m for m in DEVICES}
        missing = []
        for code in sorted(APP_OFFERS_LDAC):
            m = by_model.get(code)
            if m is None:
                missing.append(f"{code}: no entry")
            elif not (has_field(m, "ldac") or "ldac_read" in features(m)):
                missing.append(f"{code}: the app has an LDAC screen but the entry reads no LDAC (state field ldac, or ldac_read)")
        self.assertEqual([], missing)

    def test_the_notes_do_not_say_a_model_with_ldac_has_none(self):
        problems = []
        for m in DEVICES:
            if not (has_field(m, "ldac") or "ldac_read" in features(m)):
                continue
            for s in sentences(notes_of(m)):
                if re.search(r"\bno LDAC\b|LDAC (?:is )?not (?:offered|built|read)|does not (?:offer|have) LDAC", s, re.I):
                    problems.append(f"{m['model']}: {s.strip()[:160]!r}")
        self.assertEqual([], problems)

    def test_a_model_that_excludes_a_feature_with_ldac_reads_ldac(self):
        for m in DEVICES:
            if m.get("ldac_excludes"):
                self.assertTrue(has_field(m, "ldac") or "ldac_read" in features(m), f"{m['model']}: ldac_excludes without an LDAC state")


# State fields that are structure, a read-only value or read through another table, so no row names them.
STRUCTURAL = {
    "skip", "tws_status", "dual_battery", "dual_battery_level", "dual_firmware", "serial", "firmware", "equalizer", "single_battery",
    "case_battery", "battery_level", "single_battery_charging_first", "buttons", "sound_modes",
    "button_action", "call_buttons", "single_buttons", "slide_buttons", "button_enables", "single_buttons_new",  # touch groups: devices.json buttons.groups lists the fields it reads
    "basic_hear_id", "custom_hear_id", "hear_id", "gender", "age_range", "hear_id_state", "hear_id_time", "hear_id_status",  # HearID, by SoundcoreHearingId
    "color", "case_firmware",  # a device colour and a firmware text, shown by no setting
}


class SoundcoreFieldAudit(unittest.TestCase):
    def test_every_state_field_is_read_by_a_row_or_has_an_open_item(self):
        """The failure of 2026-12-12: fields the layouts held for years (wind noise, auto play/pause, Dolby...) that no row read and no item named."""
        kotlin = ""
        for folder in ("android/protocol/src/main/kotlin", "android/core/src/main/kotlin"):
            for path in (ROOT / folder).rglob("*.kt"):
                kotlin += path.read_text(encoding="utf-8", errors="ignore")
        items = json.loads((ROOT / "data" / "completeness.json").read_text(encoding="utf-8"))["items"]
        named = " ".join(i["what"] + " " + " ".join(r["what"] for r in i.get("read", [])) for i in items if i["brand"] == "soundcore")
        unread = {}
        for m in DEVICES:
            for f in m.get("state", []):
                name = f[0].removeprefix("optional:")
                if name in STRUCTURAL or f'"{name}"' in kotlin or name in named:
                    continue
                unread.setdefault(name, []).append(m["model"])
        self.assertEqual({}, unread, "no row reads these state fields: build the row, or add a data/completeness.json item whose text names the field")


if __name__ == "__main__":
    unittest.main()
