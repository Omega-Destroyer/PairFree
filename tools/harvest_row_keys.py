"""Harvests the candidate row keys and option values for the golden snapshot of the settings rows' words (docs/ROWS_CLEANUP.md, phase 0).

    python tools/harvest_row_keys.py

The golden snapshot records what the words lookups of the Android app (as the desktop's generated copy runs them) say for every key and option the app can meet,
so the migration of the per-brand tables into data/<brand>/rows.json can be proved to change nothing. A lookup is evaluated for every candidate; only
the results that differ from "no words known" are kept, so the candidates need not be exact: any quoted identifier-like text of the protocol sources
and the data files is a candidate.

Writes android/core/src/test/resources/rows/keys.txt (candidate keys), options.txt (candidate option values). This tool and the legacy harness are
removed when the last brand has moved (phase 3); the golden file stays.
"""
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "android/core/src/test/resources/rows"
PROTOCOL = ROOT / "android/protocol/src/main/kotlin"
SETTING_ROWS = ROOT / "android/app/src/main/kotlin/io/github/omegadestroyer/pairfree/ui/SettingRows.kt"

TOKEN = re.compile(r'"([A-Za-z0-9][A-Za-z0-9_:+.\-]{0,47})"')
RSTRING = re.compile(r'R\.string\.\w+')


def tokens_of(text):
    return set(TOKEN.findall(text))


def main():
    protocol = set()
    for path in PROTOCOL.rglob("*.kt"):
        protocol |= tokens_of(path.read_text(encoding="utf-8", errors="replace"))
    rows = SETTING_ROWS.read_text(encoding="utf-8").replace("\r\n", "\n")
    rows = RSTRING.sub("", rows)
    table = tokens_of(rows)
    data = set()
    for path in (ROOT / "data").glob("*/*.json"):
        if "reports" in path.parts or path.name in ("rows.json",):
            continue
        try:
            doc = json.loads(path.read_text(encoding="utf-8"))
        except Exception:
            continue
        stack = [doc]
        while stack:
            item = stack.pop()
            if isinstance(item, dict):
                for k, v in item.items():
                    if k in ("id", "key", "name") and isinstance(v, str):
                        data.add(v)
                    stack.append(v)
            elif isinstance(item, list):
                stack.extend(item)
    keys = {t for t in protocol | table | data if re.fullmatch(r"[a-z][a-z0-9_]*", t)}
    keys |= {f"{p}{i}" for p in ("baseus_alarm_switch_", "baseus_alarm_edit_", "baseus_anc_cycle_", "baseus_peer_link_", "baseus_peer_forget_",
                                  "jbl_av_band_", "eq_", "nt_eq_gain_", "nt_eq_hz_", "nt_eq_q_", "hw_eq_", "sh_nautilus_") for i in range(0, 12)}
    keys |= {f"eq_{hz}" for hz in (31, 62, 63, 100, 125, 160, 250, 500, 1000, 2000, 4000, 8000, 16000, 12000, 64, 80, 200, 400, 800, 1600, 3150, 6300)}
    keys |= {f"ef_cycle_{side}_{mode}" for side in ("left", "right") for mode in ("off", "ambient", "anc", "wind", "adaptive")}
    keys |= {f"touch_{g}_{s}" for g in ("single", "double", "triple", "hold", "turn", "double_call", "triple_call", "swipe", "slide") for s in ("left", "right", "whole", "case", "dial")}
    keys |= {f"baseus_gesture_{b}_{p}" for b in ("left", "right", "case", "both") for p in ("single", "double", "triple", "hold")}
    keys |= {f"jbl_p5_{pl}_{g}" for pl in ("left", "right", "case") for g in ("single", "double", "triple", "hold")}
    keys |= {f"ef_button_{b}_{g}" for b in ("left", "right") for g in ("single", "double", "triple", "hold")}
    gestures = ("single", "double", "triple", "hold", "double_hold", "double_call", "triple_call", "hold_call", "single_button", "hold_button", "single_roller", "hold_roller", "single_slider", "turn")
    keys |= {f"touch_{g}_{s}" for g in gestures for s in ("left", "right", "whole", "case", "dial")}
    keys |= {f"jbl_p5_{pl}_{g}" for pl in ("left", "right", "multiFunctionalButton", "ancButton", "touchPanel")
             for g in ("tap", "doubleTap", "tripleTap", "tapAndHold", "press", "doublePress", "triplePress", "pressAndHold")}
    keys |= {f"ef_button_{b}_{g}" for b in ("plus", "minus", "nc") for g in ("single", "double", "hold", "single_call", "hold_call", "triple")}
    keys |= {f"baseus_gesture_{b}_{p}" for b in range(0, 6) for p in range(0, 4)}
    keys |= {f"baseus_anc_cycle_{k}_{v}" for k in range(0, 4) for v in range(0, 4)}
    keys |= {f"bose_button_{n}" for n in range(0, 9)}
    keys |= {f"sony_gs_{t}" for t in ("TOUCH_PANEL_SETTING", "FACETAP_SETTING", "SELECTABLE_FACETAP_SETTING", "SIDETONE_SETTING", "TWS_ONE_SIDE_USE_NCASM_SETTING", "TAP_SENSITIVITY_SETTING", "VOICE_GUIDANCE_SETTING", "OTHER_SETTING")}
    keys |= {"sony_gs_raw:Some title", "sony_gs_NC_OPTIMIZER", "sony_gs_Wind_noise", "bose_button_left", "ult_button_bass", "ult_button_treble"}
    rows_options = set()
    for path in (ROOT / "data").glob("*/rows.json"):
        rows = json.loads(path.read_text(encoding="utf-8"))
        for entries in rows.get("options", {}).values():
            rows_options |= {o for o in entries if o not in ("*", "#", "@any")}
        rows_options |= set(rows.get("option_any", {}))
    table |= rows_options
    options = {t for t in protocol | table if len(t) <= 32} | {str(n) for n in range(-30, 131)}
    options |= {str(n) for n in (150, 180, 200, 240, 300, 360, 400, 480, 600, 900, 1200, 1800, 3600, 7200)}
    options -= {""}
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / "keys.txt").write_text("\n".join(sorted(keys)) + "\n", encoding="utf-8", newline="\n")
    (OUT / "options.txt").write_text("\n".join(sorted(options)) + "\n", encoding="utf-8", newline="\n")
    print(f"{len(keys)} candidate keys, {len(options)} candidate options")


if __name__ == "__main__":
    main()
