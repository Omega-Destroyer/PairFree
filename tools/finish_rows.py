"""One-off: moves what is left of the legacy words tables into data/<brand>/rows.json (docs/ROWS_CLEANUP.md, phase 2): the titles that are not a plain name
(read from the golden snapshot), and the sets and level formats SettingRows.kt kept by hand (confirmations, harmless, information in words, links, text entry,
tones, levels, prefixes). Removed with the legacy tables in phase 3.

    python tools/finish_rows.py
"""
import json
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import migrate_rows as m  # noqa: E402

ROOT = m.ROOT
GOLDEN = ROOT / "android/core/src/test/resources/rows/rows_golden.tsv"
STRINGS = ROOT / "android/app/src/main/res/values/strings.xml"

# keys built from numbers or names the earbuds report: a prefix rule, a formatter in the brand's file, or the lookup's own (eq_<hz>)
DYNAMIC = ("baseus_alarm_", "baseus_peer_", "baseus_shutter_", "baseus_anc_cycle_", "baseus_gesture_", "eq_", "sony_gs_", "ult_button_", "jbl_av_band_", "nt_eq_gain_", "bose_button_")

PREFIX_TITLES = {
    "baseus": {"baseus_alarm_switch_": "{last}", "baseus_alarm_edit_": "setting_baseus_alarm_edit({last})", "baseus_peer_link_": "setting_baseus_peer_connection",
               "baseus_shutter_": "setting_baseus_shutter", "baseus_anc_cycle_": "{last:0=action_off;1=anc_cancelling;*=anc_transparency}"},
    "bose": {"bose_button_": "setting_bose_button_shortcut"},
    "jbl": {"jbl_av_band_": "setting_jbl_av_band({tail+1})"},
    "nothing": {"nt_eq_gain_": "setting_nt_eq_gain({tail})"},
}
EXACT_TITLES = {"bose": {"bose_button_3": "setting_bose_button_shortcut_side(@right)", "bose_button_4": "setting_bose_button_shortcut_side(@left)"}}

BALANCE = ["setting_balance_left", "setting_balance_right", "setting_balance_middle"]
EXTRA = {
    "baseus": {
        "action_start_prefixes": {"baseus_peer_forget_": "setting_baseus_peer_forget", "baseus_alarm_edit_": "{title}"},
        "action_stop_prefixes": {"baseus_alarm_edit_": "{title}"},
        "text_dialogs": {"baseus_alarm_time": {"hint": "setting_baseus_alarm_time_hint", "confirm": "setting_baseus_alarm_save", "initial_value": True}},
        "confirm": {"actions": {"baseus_alarm_delete": {"body": "setting_baseus_alarm_delete_body"}, "baseus_tip_reset": {"body": "setting_baseus_tip_reset_body"}},
                    "action_prefixes": {"baseus_peer_forget_": {"body": "setting_baseus_peer_forget_body"}}},
    },
    "dell": {
        "confirm": {"actions": {"dell_save_eq": {"body": "setting_dell_save_eq_warning"}, "dell_create_eq": {"body": "setting_dell_create_eq_confirm"},
                                "dell_find_sound": {"body": "setting_dell_find_sound_warning", "only_when_inactive": True}},
                    "harmless": ["dell_create_eq", "dell_find_sound"]},
        "information_words": ["dell_case_charging", "dell_conversation_focus", "dell_eq_custom", "dell_eq_save_status"],
    },
    "fairbuds": {"confirm": {"actions": {"fairbuds_find": {"body": "setting_fairbuds_find_warning", "only_when_inactive": True}}, "harmless": ["fairbuds_find"]}},
    "sennheiser": {
        "confirm": {"choices": {"sh_peer_delete": {"body": "setting_sh_peer_delete_body({o})", "confirm": "setting_sh_peer_delete_confirm"}},
                    "actions": {"sh_personalized_reset": {"body": "setting_sh_personalized_reset_body"}}},
        "information_word_prefixes": ["sh_wear", "sh_fit_"],
        "behaviours": {"sh_fit_test": "fit_tone", "sh_auracast_source": "information_pair"},
    },
    "bose": {"confirm": {"choices": {"bose_peer_delete": {"body": "setting_sh_peer_delete_body({o})", "confirm": "setting_sh_peer_delete_confirm"}}}},
    "soundcore": {
        "confirm": {"choices": {"sc_peer_delete": {"body": "setting_sh_peer_delete_body({o})", "confirm": "setting_sh_peer_delete_confirm"},
                                "sc_dongle_remove": {"body": "setting_sh_peer_delete_body({o})", "confirm": "setting_sh_peer_delete_confirm"}},
                    "actions": {"sc_neck_clear": {"body": "setting_sc_neck_clear_body"}, "sc_hear_id_delete": {"body": "setting_sc_hear_id_delete_body"}}},
        "information_words": ["sc_personal_anc_result"], "information_word_prefixes": ["sc_calibrate_"],
        "behaviours": {"find_phone": "find_tone"},
        "levels": {"sc_volume_limit_db": {"kind": "format", "name": "db"}, "a3954_volume_limit_db": {"kind": "format", "name": "db"},
                   "sc_volume_balance": {"kind": "balance", "middle": "zero", "names": BALANCE, "origin": True}},
    },
    "huawei": {
        "confirm": {"choices": {"hw_eq_delete": {"body": "setting_hw_eq_delete_body({o})", "confirm": "setting_hw_eq_delete_confirm"}},
                    "actions": {"hw_pair_new": {"body": "setting_hw_pair_new_body"}}},
        "information_words": ["hw_sleep_state"],
    },
    "jbl": {
        "confirm": {"actions": {"jbl_case_saver_remove": {"body": "setting_jbl_case_saver_remove_body"}}},
        "information_words": ["jbl_canal_result", "jbl_seal_left", "jbl_seal_right", "jbl_noise_left", "jbl_noise_right"],
        "levels": {"jbl_case_screen_time": {"kind": "scaled", "scale": 5, "zero": "setting_jbl_case_never", "name": "setting_jbl_case_seconds"},
                   "jbl_psap_balance": {"kind": "balance", "middle": "half", "names": BALANCE}},
    },
    "pixel": {"links": {"find_hub": "https://www.google.com/android/find"}},
    "skullcandy": {"links": {"sk_tile": "https://play.google.com/store/apps/details?id=com.thetileapp.tile"}},
    "nothing": {
        "levels": {"nt_eq_hz": {"kind": "format", "name": "hz"}, "nt_eq_q": {"kind": "tenths"}, **{f"nt_eq_gain_{n}": {"kind": "half_db", "name": "db"} for n in range(1, 9)}},
    },
    "shared": {
        "confirm": {"actions": {"restart": {"body": "setting_restart_body"}, "power_off": {"body": "setting_power_off_body"}}},
        "information_words": ["codec_in_use"],
        "levels": {"balance": {"kind": "balance", "middle": "half", "names": BALANCE, "origin": True},
                   "clear_bass": {"kind": "signed", "origin": True}, "eq_bass": {"kind": "signed", "origin": True}, "eq_low_mid": {"kind": "signed", "origin": True},
                   "eq_mid": {"kind": "signed", "origin": True}, "eq_high_mid": {"kind": "signed", "origin": True}, "eq_treble": {"kind": "signed", "origin": True},
                   "ambient_custom_tone": {"kind": "tone5", "middle": "half", "names": ["setting_tone_softer", "setting_tone_soft", "setting_tone_neutral", "setting_tone_clear", "setting_tone_clearer"]}},
        "level_prefixes": {"eq_": {"origin": True}},
    },
}


def merge(target, extra):
    for key, value in extra.items():
        if isinstance(value, dict):
            merge(target.setdefault(key, {}), value)
        elif isinstance(value, list):
            merged = list(target.get(key, []))
            merged += [v for v in value if v not in merged]
            target[key] = merged if key == "names" else sorted(merged)
        else:
            target[key] = value


def classify(result, key, names):
    if result in names:
        return result
    mt = re.fullmatch(r"([A-Za-z0-9_]+)\((.*)\)", result)
    if not mt or mt.group(1) not in names:
        return "=" + result if re.fullmatch(r"[A-Za-z0-9 +./-]{1,40}", result) else None
    name, raw = mt.groups()
    tail = key[len(key.rstrip("0123456789")):]
    args = []
    for arg in raw.split(","):
        if arg in names and not arg.isdigit():
            args.append("@" + arg)
        elif tail and arg == str(int(tail)):
            args.append("{tail}")
        elif tail and arg == str(int(tail) + 1):
            args.append("{tail+1}")
        elif arg.lstrip("-").isdigit():
            args.append(arg)
        else:
            return None
    return f"{name}({','.join(args)})"


def main():
    names = set(re.findall(r'<string name="([^"]+)"', STRINGS.read_text(encoding="utf-8")))
    have = set()
    rows_by = {}
    for path in (ROOT / "data").glob("*/rows.json"):
        rows_by[path.parent.name] = json.loads(path.read_text(encoding="utf-8"))
        have |= set(rows_by[path.parent.name].get("titles", {}))
    found = {}
    skipped = []
    for line in GOLDEN.read_text(encoding="utf-8").splitlines():
        f = line.split("\t")
        if f[0] != "T" or f[1] in have or f[1].startswith("jb_") or f[1].startswith(DYNAMIC):
            continue
        spec = classify(f[2], f[1], names)
        if spec is None:
            skipped.append((f[1], f[2]))
        else:
            folder = m.owner(f[1])
            found.setdefault(folder, {})[f[1]] = spec
    for folder, titles in sorted(found.items()):
        rows_by[folder].setdefault("titles", {}).update(titles)
        print(f"{folder}: {len(titles)} titles")
    for folder in list(PREFIX_TITLES) + list(EXACT_TITLES) + list(EXTRA):
        if folder not in rows_by:
            cls = {"pixel": "Pixel"}.get(folder) or next(c for f, c in m.PREFIXES.values() if f == folder)
            rows_by[folder] = {"brand": folder, "class": cls}
            if folder != "pixel":
                rows_by[folder]["prefix"] = sorted({p for p, (f, _) in m.PREFIXES.items() if f == folder})
    for folder, titles in PREFIX_TITLES.items():
        rows_by[folder].setdefault("title_prefixes", {}).update(titles)
    for folder, titles in EXACT_TITLES.items():
        rows_by[folder].setdefault("titles", {}).update(titles)
    for folder, extra in EXTRA.items():
        merge(rows_by[folder], extra)
    for folder, rows in rows_by.items():
        path = ROOT / "data" / folder / "rows.json"
        path.write_text(json.dumps(rows, indent=2, ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")
    for folder in rows_by:
        if folder in ("shared", "moondrop"):
            continue
        cls = rows_by[folder]["class"]
        file = m.BRANDS_DIR / f"{cls}.kt"
        source = file.read_bytes().decode("utf-8")
        if "override val rows" in source:
            continue
        nl = chr(13) + chr(10) if chr(13) in source else chr(10)
        mt = re.search(r"^    override val officialApp = .*$", source, flags=re.M)
        line = f"    override val rows get() = io.github.omegadestroyer.pairfree.rows.{cls}Rows.data"
        file.write_bytes((source[:mt.end()] + nl + nl + line + source[mt.end():]).encode("utf-8"))
    print("skipped", skipped[:20])


if __name__ == "__main__":
    main()
