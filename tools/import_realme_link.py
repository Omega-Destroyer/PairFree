"""Turn realme Link's bundled per-model configs into data/oneplus/realme.json: the facts PairFree uses, not the vendor's files.

realme Link (5.8.811.2814) holds one plain JSON per model in assets/headsetRusConfig/, named by the device name encoded with the app's own
ConstantEncrypt. The decoding of those names (the key is a constant in the app) is done outside the repo by a script that writes
`configs_decoded.json` (device name -> the file's JSON); this tool reads that file and keeps only the facts: which items a model shows, the
noise modes, the equalizer, the switches (feature ids the app writes with `0403`), the touch gestures with the function lists the app allows.
Nothing of the app or its key is committed (docs/oneplus/PROTOCOL.md, section 14).

    python tools/import_realme_link.py E:\\Builds\\research\\realme-2026-12-15\\configs_decoded.json

The value tables below are read from realme Link's code (`ParamsConverter.A`, `TLHeadsetConnectionImp.O5` and `T5`, `ItemFactory`), not from open-source projects.
"""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "data" / "oneplus" / "realme.json"

# VALUE_* option -> (key the screens know, byte the key write carries): ParamsConverter.A
FUNCTIONS = {
    "VALUE_PLAY_PAUSE": ("play_pause", 1),
    "VALUE_NEXT_SONG": ("next", 6),
    "VALUE_PRE_SONG": ("previous", 5),
    "VALUE_AUDIO_ASSISTANT": ("voice_assistant", 3),
    "VALUE_NOISE_REDUCTION": ("noise_control", 8),
    "VALUE_GAME_MODEL": ("game_mode", 17),
    "VALUE_CHANGE_DEVICE": ("switch_device", 13),
    "VALUE_VOLUME_INCREASE": ("volume_up", 11),
    "VALUE_VOLUME_REDUCE": ("volume_down", 12),
    "VALUE_AI_ASSIST": ("ai_ask", 31),
    "VALUE_AI_TRANSLATE_CONVERSATION": ("ai_translate_conversation", 26),
    "VALUE_AI_TRANSLATE_LIVE": ("ai_translate_live", 27),
    "VALUE_OFF": ("none", 0),
}
# ITEM_ACTION_* -> (gesture, button action byte): ItemFactory.e
ACTIONS = {
    "ITEM_ACTION_SINGLE_CLICK": ("single", 1),
    "ITEM_ACTION_DOUBLE_CLICK": ("double", 2),
    "ITEM_ACTION_TRI_CLICK": ("triple", 3),
    "ITEM_ACTION_LONG_CLICK_1S": ("hold", 4),
}
# GROUP_KEY_* -> (side, device type, button, gesture prefix): ParamsConverter.r
GROUPS = {
    "GROUP_KEY_LEFT": ("left", 1, 1, ""),
    "GROUP_KEY_RIGHT": ("right", 2, 1, ""),
    "GROUP_KEY_LEFT_RIGHT": ("whole", 4, 1, "both_"),
    "GROUP_FK_KEY": ("whole", 1, 1, ""),
    "GROUP_KEY_NOISE": ("whole", 1, 4, "noise_"),
}
# Items that are the plain on/off switches (`0403`, feature id): TLHeadsetConnectionImp.J3 and its settingType table
SWITCH_ITEMS = {
    "ITEM_WEAR_DETECT": 4,
    "ITEM_SMART_PLAY_PAUSE": 4,
    "ITEM_AUTO_ANSWER": 8,
    "ITEM_NOISE_CONTROL_STRENGTHEN_VOICE": 9,
    "ITEM_GOLDEN_HEARING": 11,
    "ITEM_NOISE_CONTROL_PERSONALIZATION": 12,
    "ITEM_DOUBLE_DEVICE_CONNECT_CONFIG": 17,
    "ITEM_DOUBLE_DEVICE_CONNECT": 17,
    "ITEM_TRIBBLE_DEVICE_CONNECT_CONFIG": 17,
    "ITEM_HIGH_QUALITY_SOUND": 24,
    "ITEM_HI_RES_MODE": 24,
    "ITEM_NOISE_CONTROL_WIND_NOISE": 26,
    "ITEM_3D_SOUND_EFFECT": 27,
    "ITEM_DYNAMIC_LOW_SOUND_SWITCH": 29,
    "ITEM_FIND_PHONE": 38,
    "ITEM_VIRTUAL_BASS": 54,
}
# ANC strength items: (index, kind). The wire value is 1 << index (TLHeadsetConnectionImp.O5: app 1 -> 0x08, 4 -> 0x02, 8 -> 0x04, 16 -> 0x10, 32 -> 0x20, 2 -> 0x01)
LEVELS = {
    "ITEM_DEEP_REDUCTION": (3, "strong"),
    "ITEM_MEDIUM_REDUCTION": (4, "moderate"),
    "ITEM_LIGHT_REDUCTION": (2, "light"),
    "ITEM_SMART_REDUCTION": (5, "smart"),
}
# The 0406 values (TLHeadsetConnectionImp.T5 maps the app's 2, 1, 4, 8 to 0, 1, 2, 3; the strings are realme Link's English ones)
PRESETS4 = [(0, "Nature Balance"), (1, "Bass Boost"), (2, "Clear Vocals"), (3, "Clear Bass")]
PRESETS3 = [(0, "Balanced"), (1, "Bass Boost+"), (2, "Bright")]
DEFAULT_FREQS = [62, 250, 1000, 4000, 8000, 16000]
# Items that open another screen on the phone, a store or another app, or are not a setting of the earbuds (listed in the doc, never written)
PHONE_SIDE = {
    "ITEM_TAKE_PHOTO", "ITEM_TAKE_PHOTO_ASSIST", "ITEM_PERSONALIZED_THEME", "ITEM_DOLBY_ATMOS", "ITEM_DIRAC", "ITEM_OREALITY_AUDIO",
    "ITEM_WHITE_NOISE", "ITEM_AI_ASSIST", "ITEM_AI_TRANSLATE", "ITEM_GESTURE_OPERATION", "ITEM_BRIGHTNESS_PLACEHOLDER",
}


def walk(items):
    for i in items:
        yield i
        yield from walk(i.get("subItems", []))


def brand_of(name):
    return "DIZO" if name.startswith("DIZO") else "realme"


def model(name, cfg):
    items = list(walk(cfg["viewItems"]))
    types = {i["itemType"] for i in items}
    attr = cfg.get("productAttr", {})
    android = cfg.get("androidConfig", {})
    d = {"id": android.get("modelId") or "dizo-z-power", "name": name, "names": [name], "brand": brand_of(name), "hidden": False}
    d["transport"] = "spp" if android.get("sppUUIDType") == "TYPE_DEFAULT" else "tl"
    d["form"] = "neck" if attr.get("deviceType") == "TYPE_NECK" else "tws"
    modes = [t for t in ("ITEM_NOISE_REDUCTION", "ITEM_NOISE_CLOSE", "ITEM_NOISE_TRANSPARENT") if t in types]
    if modes:
        children = [{"index": LEVELS[t][0], "type": LEVELS[t][1]} for t in ("ITEM_SMART_REDUCTION", "ITEM_DEEP_REDUCTION", "ITEM_MEDIUM_REDUCTION", "ITEM_LIGHT_REDUCTION") if t in types]
        noise = []
        if "ITEM_NOISE_REDUCTION" in modes:
            noise.append({"index": 3, "type": "noise_cancelling", "children": children})
        if "ITEM_NOISE_CLOSE" in modes:
            noise.append({"index": 0, "type": "off", "children": []})
        if "ITEM_NOISE_TRANSPARENT" in modes:
            noise.append({"index": 1, "type": "transparency", "children": []})
        d["noise"] = noise
    d["noise_write_type"] = 1 if attr.get("noiseControlProtocol") == "PROTOCOL_STANDARD" else 2
    eq = None
    if "ITEM_SOUND_EFFECT_CONFIG" in types or "GROUP_SOUND_EFFECT_MODE_GRID" in types:
        eq = {"family": 4, "presets": [{"index": i, "name": n} for i, n in PRESETS4]}
    elif "GROUP_SOUND_EFFECT_MODE" in types:
        eq = {"family": 4, "presets": [{"index": i, "name": n} for i, n in PRESETS3]}
    if eq is not None:
        custom = "ITEM_SOUND_EFFECT_CONFIG" in types or "ITEM_CUSTOM_EQ" in types
        eq["custom"] = custom
        if custom:
            eq["frequencies"] = attr.get("customEqFreq") or DEFAULT_FREQS
            eq["slots"] = 3
        d["eq"] = eq
    switches = sorted({SWITCH_ITEMS[t] for t in types if t in SWITCH_ITEMS})
    if switches:
        d["switches"] = switches
    features = {}
    if "ITEM_GAME_MODE" in types:
        features["gameMode"] = 1
    if "ITEM_SEARCH_HEADSET" in types:
        features["heyFindDevice"] = 1
    if features:
        d["features"] = features
    if "ITEM_COMPACTNESS_DETECT" in types:
        d["fit_test"] = True
    if "ITEM_DYNAMIC_SOUND_EFFECT" in types:
        d["bass"] = "bands3"
    elif "ITEM_DYNAMIC_LOW_SOUND" in types:
        d["bass"] = "single"
    if "ITEM_SOUND_ENHANCE" in types:
        d["volume_enhancer"] = True
    touch = []
    cycle = False
    for g in items:
        if g["itemType"] not in GROUPS:
            continue
        side, dev, button, prefix = GROUPS[g["itemType"]]
        for a in g.get("subItems", []):
            if a["itemType"] not in ACTIONS:
                continue
            gesture, action = ACTIONS[a["itemType"]]
            fns = []
            for v in a.get("keyAction", {}).get("optionValues", []):
                if v in FUNCTIONS:
                    k, w = FUNCTIONS[v]
                    fns.append({"key": k, "wire": w})
                    cycle = cycle or w == 8
            if len(fns) < 2:
                continue
            touch.append({"gesture": prefix + gesture, "action_byte": action, "button": button, "device_type": dev, "side": side, "functions": fns})
    if touch:
        d["touch"] = touch
    d["noise_cycle"] = bool(modes) and (cycle or "GROUP_NOISE_CONTROL_CYCLE" in types)
    d["phone_side"] = sorted(t for t in types if t in PHONE_SIDE or t in ("ITEM_MORE",))
    return d


def main():
    src = Path(sys.argv[1])
    cfgs = json.loads(src.read_text(encoding="utf-8"))
    devices = [model(n, c) for n, c in cfgs.items()]
    out = {
        "_about": "realme and DIZO earbuds from realme Link 5.8.811.2814's bundled per-model configs and its code (docs/oneplus/PROTOCOL.md, section 14): per model the transport, the noise modes with their protocol indices (the wire value is 1 << index), the equalizer presets and custom equalizer, the switches (feature ids written with 0403), the touch gestures with the functions the app allows, and flags for the bass, volume and fit screens. Facts only, written by tools/import_realme_link.py; the app and its files stay outside the repo. Source analysis only: no realme model has been tried with PairFree.",
        "devices": devices,
    }
    OUT.write_text(json.dumps(out, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")
    print(len(devices), "models ->", OUT)


if __name__ == "__main__":
    main()
