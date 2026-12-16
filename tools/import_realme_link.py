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
    "ITEM_POWER_SAVING_MODE": 5,
    "ITEM_AUTO_ANSWER": 8,
    "ITEM_NOISE_CONTROL_STRENGTHEN_VOICE": 9,
    "ITEM_GOLDEN_HEARING": 11,
    "ITEM_PERSONALIZATION_HEARING": 11,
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
    # The Buds Air 3's two levels (IotHeadsetManager.D: the app's 1 and 8; TLHeadsetConnectionImp.O5 writes them as the wire values 8 and 4, the bits of indices 3 and 2)
    "ITEM_NOISE_LEVEL_STRONG": (3, "strong"),
    "ITEM_NOISE_LEVEL_WEAK": (2, "light"),
}
# The 0406 values (TLHeadsetConnectionImp.T5 maps the app's 2, 1, 4, 8 to 0, 1, 2, 3; the strings are realme Link's English ones)
PRESETS4 = [(0, "Nature Balance"), (1, "Bass Boost"), (2, "Clear Vocals"), (3, "Clear Bass")]
PRESETS3 = [(0, "Balanced"), (1, "Bass Boost+"), (2, "Bright")]
DEFAULT_FREQS = [62, 250, 1000, 4000, 8000, 16000]
# Items that open another screen on the phone, a store or another app, or are not a setting of the earbuds (listed in the doc, never written)
PHONE_SIDE = {
    "ITEM_TAKE_PHOTO", "ITEM_TAKE_PHOTO_ASSIST", "ITEM_AUTO_POWER_OFF", "ITEM_FIND_EARBUDS", "ITEM_PERSONALIZED_THEME", "ITEM_DOLBY_ATMOS", "ITEM_DIRAC", "ITEM_OREALITY_AUDIO",
    "ITEM_WHITE_NOISE", "ITEM_AI_ASSIST", "ITEM_AI_TRANSLATE", "ITEM_GESTURE_OPERATION", "ITEM_BRIGHTNESS_PLACEHOLDER",
}


# ---- The older models of realme Link are not files: HeadsetLocalRusConfigManager builds their item lists in code, one list for each family
# (getViewItems(name) picks the family by name). The families below are those code lists written as the same item trees the files hold.
# Only the models of the TL stack (this protocol) are here: the Buds Air and Air Neo (VENDOR_LD, Airoha) and the Buds Q family and Wireless Pro
# (VENDOR_WM, a serial protocol of its own) are other protocols (docs/oneplus/PROTOCOL.md, section 14).
def item(t, *subs, keys=None, **extra):
    d = {"itemType": t}
    if subs:
        d["subItems"] = list(subs)
    if keys is not None:
        d["keyAction"] = {"optionValues": keys}
    d.update(extra)
    return d


def keyset(group, actions, options):
    return item(group, *[item(a, keys=options) for a in actions])


PP, NX, PV, AS, NC, GM, OFF = ("VALUE_PLAY_PAUSE", "VALUE_NEXT_SONG", "VALUE_PRE_SONG", "VALUE_AUDIO_ASSISTANT", "VALUE_NOISE_REDUCTION", "VALUE_GAME_MODEL", "VALUE_OFF")
VU, VD, CD = ("VALUE_VOLUME_INCREASE", "VALUE_VOLUME_REDUCE", "VALUE_CHANGE_DEVICE")
DBL, TRI, HOLD, ONE = ("ITEM_ACTION_DOUBLE_CLICK", "ITEM_ACTION_TRI_CLICK", "ITEM_ACTION_LONG_CLICK_1S", "ITEM_ACTION_SINGLE_CLICK")
NOISE3 = item("GROUP_NOISE_CONTROL", item("GROUP_NOISE_CONTROL_MODE", item("ITEM_NOISE_REDUCTION"), item("ITEM_NOISE_NORMAL"), item("ITEM_NOISE_TRANSPARENT")),
              item("GROUP_NOISE_CONTROL_CYCLE", item("ITEM_NOISE_REDUCTION"), item("ITEM_NOISE_NORMAL"), item("ITEM_NOISE_TRANSPARENT")))
SOUND3 = item("GROUP_SOUND_EFFECT", item("GROUP_SOUND_EFFECT_MODE", item("ITEM_LOW_SOUND_ENHANCE"), item("ITEM_DYNAMIC"), item("ITEM_BRIGHTNESS")), item("ITEM_SOUND_ENHANCE"))
GAME = item("GROUP_MODE", item("ITEM_GAME_MODE"))


def lr(opts_dbl, opts_hold, both, actions=(DBL, TRI, HOLD)):
    out = [keyset("GROUP_KEY_LEFT", actions, opts_dbl), keyset("GROUP_KEY_RIGHT", actions, opts_dbl)]
    if both:
        out.append(keyset("GROUP_KEY_LEFT_RIGHT", (HOLD,), both))
    return out


FAMILIES = {
    "Cheetah": [NOISE3, SOUND3, GAME, item("GROUP_OTHER", item("ITEM_WEAR_DETECT"), item("ITEM_AUTO_ANSWER"), item("ITEM_KEY_SETTING"))]
        + lr([PP, NX, PV, AS, NC, GM, OFF], None, [PP, NX, PV, AS, NC, GM, OFF]),
    "Titan": [NOISE3, SOUND3, GAME, item("GROUP_OTHER", item("ITEM_AUTO_ANSWER"), item("ITEM_KEY_SETTING"))]
        + lr([PP, NX, PV, AS, NC, GM, OFF], None, [PP, NX, PV, AS, NC, GM, OFF]),
    "WildGoose": [NOISE3, item("GROUP_SOUND_EFFECT", item("GROUP_SOUND_EFFECT_MODE_BASS_ONLY"), item("ITEM_SOUND_ENHANCE")), GAME,
                  item("GROUP_OTHER", item("ITEM_WEAR_DETECT"), item("ITEM_KEY_SETTING"))] + lr([PP, NX, PV, AS, NC, OFF], None, None, (DBL, TRI)),
    "Lambo": [item("GROUP_NOISE_CONTROL", item("GROUP_NOISE_CONTROL_MODE", item("ITEM_NOISE_REDUCTION"), item("ITEM_NOISE_NORMAL"), item("ITEM_NOISE_TRANSPARENT")),
                   item("GROUP_NOISE_LEVEL", item("ITEM_NOISE_LEVEL_STRONG"), item("ITEM_NOISE_LEVEL_WEAK")), item("GROUP_NOISE_CONTROL_CYCLE", item("ITEM_NOISE_REDUCTION"), item("ITEM_NOISE_NORMAL"), item("ITEM_NOISE_TRANSPARENT")), item("ITEM_NOISE_CONTROL_WIND_NOISE")),
              item("GROUP_SOUND_EFFECT", item("GROUP_SOUND_EFFECT_MODE", item("ITEM_LOW_SOUND_ENHANCE"), item("ITEM_DYNAMIC"), item("ITEM_BRIGHTNESS")), item("ITEM_PERSONALIZATION_HEARING"), item("ITEM_SOUND_ENHANCE"), item("ITEM_DOLBY_ATMOS")),
              GAME, item("GROUP_OTHER", item("ITEM_DOUBLE_DEVICE_CONNECT"), item("ITEM_PERSONALIZED_THEME"), item("ITEM_COMPACTNESS_DETECT"), item("ITEM_WEAR_DETECT"), item("ITEM_AUTO_ANSWER"), item("ITEM_KEY_SETTING")),
              keyset("GROUP_KEY_LEFT", (DBL, TRI), [PP, NX, PV, AS, GM, OFF]), keyset("GROUP_KEY_LEFT", (HOLD,), [PP, NX, PV, AS, NC, GM, OFF]),
              keyset("GROUP_KEY_RIGHT", (DBL, TRI), [PP, NX, PV, AS, GM, OFF]), keyset("GROUP_KEY_RIGHT", (HOLD,), [PP, NX, PV, AS, NC, GM, OFF]),
              keyset("GROUP_KEY_LEFT_RIGHT", (HOLD,), [PP, NX, PV, AS, NC, GM, OFF])],
    "Storm": [SOUND3, GAME, item("GROUP_OTHER", item("ITEM_KEY_SETTING"))] + lr([PP, NX, PV, VU, VD, AS, OFF], None, [GM, OFF]),
    "Cater": [SOUND3, GAME, item("GROUP_OTHER", item("ITEM_KEY_SETTING"))] + lr([PP, NX, PV, AS, OFF], None, [GM, OFF]),
    "Rock": [SOUND3, GAME, item("GROUP_OTHER", item("ITEM_KEY_SETTING"), item("ITEM_PERSONALIZED_THEME"))] + lr([PP, NX, PV, VU, VD, AS, OFF], None, [GM, OFF]),
    "KFC": [item("GROUP_SOUND_EFFECT", item("GROUP_SOUND_EFFECT_MODE_GRID", item("ITEM_PURE_VOICE"), item("ITEM_PURE_RAW"), item("ITEM_BASS_PURE"), item("ITEM_BASS_FAT")), item("ITEM_CUSTOM_EQ"), item("ITEM_SOUND_ENHANCE")),
            GAME, item("GROUP_OTHER", item("ITEM_TAKE_PHOTO_ASSIST"), item("ITEM_DOUBLE_DEVICE_CONNECT"), item("ITEM_KEY_SETTING"), item("ITEM_PERSONALIZED_THEME"), item("ITEM_FIND_EARBUDS"))]
        + lr([PP, NX, PV, VU, VD, AS, OFF], None, [GM, OFF]),
    "Golden": [NOISE3, item("GROUP_SOUND_EFFECT", item("GROUP_SOUND_EFFECT_MODE", item("ITEM_LOW_SOUND_ENHANCE"), item("ITEM_DYNAMIC"), item("ITEM_BRIGHTNESS")), item("ITEM_SOUND_ENHANCE"), item("ITEM_DOLBY_ATMOS")),
               GAME, item("GROUP_BATTERY", item("ITEM_POWER_SAVING_MODE")), item("GROUP_OTHER", item("ITEM_AUTO_ANSWER"), item("ITEM_KEY_SETTING"), item("ITEM_AUTO_POWER_OFF")),
               keyset("GROUP_FK_KEY", (ONE, DBL, TRI, HOLD), [PP, NX, PV, AS, OFF]),
               item("GROUP_KEY_NOISE", item(ONE, keys=[NC]), *[item(a, keys=[CD, GM, OFF]) for a in (DBL, TRI, HOLD)])],
    "Paris": [SOUND3, GAME, item("GROUP_OTHER", item("ITEM_AUTO_ANSWER"), item("ITEM_KEY_SETTING"))] + lr([PP, NX, PV, CD, AS, GM, OFF], None, [PP, NX, PV, CD, AS, GM, OFF]),
    "ParisPro": [NOISE3, SOUND3, GAME, item("GROUP_OTHER", item("ITEM_AUTO_ANSWER"), item("ITEM_KEY_SETTING"))] + lr([PP, NX, PV, AS, NC, GM, OFF], None, [PP, NX, PV, AS, NC, GM, OFF]),
    "Python": [item("GROUP_SOUND_EFFECT", item("GROUP_SOUND_EFFECT_MODE_GRID", item("ITEM_PURE_VOICE"), item("ITEM_PURE_RAW"), item("ITEM_BASS_PURE"), item("ITEM_BASS_FAT")), item("ITEM_SOUND_ENHANCE")),
               GAME, item("GROUP_OTHER", item("ITEM_AUTO_ANSWER"), item("ITEM_KEY_SETTING")), keyset("GROUP_FK_KEY", (ONE, DBL, TRI, HOLD), [PP, NX, PV, AS, CD, GM, OFF])],
}
FAMILIES["PythonPlus"] = FAMILIES["Python"]
# family -> (the app's names, neck or true wireless, standard serial port?, ids from HeadsetUtil.c)
LEGACY = [
    ("Cheetah", ["realme Buds Air 2", "DIZO GoPods"], "tws", True, {}),
    ("Titan", ["realme Buds Air 2 Neo", "realme Buds Q2 TWS", "DIZO GoPods Neo"], "tws", True, {}),
    ("WildGoose", ["realme Buds Air Pro"], "tws", True, {}),
    ("Lambo", ["realme Buds Air 3"], "tws", False, {"realme Buds Air 3": "060812"}),
    ("Storm", ["realme Buds Air 3 Neo", "realme Buds Air 3 Lite"], "tws", False, {"realme Buds Air 3 Neo": "061812"}),
    ("Cater", ["realme Buds Q2s"], "tws", False, {"realme Buds Q2s": "060C12"}),
    ("Rock", ["realme Buds T100", "realme TechLife Buds T100"], "tws", False, {"realme Buds T100": "061412"}),
    ("KFC", ["realme Buds Q3"], "tws", True, {}),
    ("Golden", ["realme Buds Wireless 2"], "neck", True, {}),
    ("Paris", ["DIZO Buds Z", "DIZO Buds P"], "tws", False, {}),
    ("ParisPro", ["DIZO Buds Z Pro"], "tws", True, {}),
    ("Python", ["realme Buds Wireless 2 Neo", "DIZO Wireless", "DIZO Wireless Power", "DIZO Wireless Active", "DIZO Wireless Pro", "DIZO Wireless Dash"], "neck", False, {"realme Buds Wireless 2 Neo": "C70A6D"}),
    ("PythonPlus", ["realme Buds Wireless 2S"], "neck", False, {"realme Buds Wireless 2S": "050412"}),
]


def legacy_configs():
    """The older models as configs in the shape of the files', named by the app's own device names."""
    out = {}
    for family, names, form, standard, ids in LEGACY:
        for n in names:
            slug = "legacy-" + "".join(c if c.isalnum() else "-" for c in n.lower()).strip("-")
            out[n] = {
                "androidConfig": {"modelId": ids.get(n, slug), "sppUUIDType": "TYPE_DEFAULT" if standard else "TYPE_SELF_PROTOCOL"},
                # HeadsetAttr's defaults are FREE_STYLE; the Buds Air 3 sets STANDARD itself (getProductAttr)
                "productAttr": {"deviceType": "TYPE_NECK" if form == "neck" else "TYPE_TWS", "noiseControlProtocol": "PROTOCOL_STANDARD" if family == "Lambo" else "PROTOCOL_FREE_STYLE"},
                "viewItems": FAMILIES[family], "family": family,
            }
    return out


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
    types = {"ITEM_NOISE_CLOSE" if t == "ITEM_NOISE_NORMAL" else t for t in types}
    modes = [t for t in ("ITEM_NOISE_REDUCTION", "ITEM_NOISE_CLOSE", "ITEM_NOISE_TRANSPARENT") if t in types]
    if modes:
        children = [{"index": LEVELS[t][0], "type": LEVELS[t][1]} for t in ("ITEM_SMART_REDUCTION", "ITEM_DEEP_REDUCTION", "ITEM_MEDIUM_REDUCTION", "ITEM_LIGHT_REDUCTION", "ITEM_NOISE_LEVEL_STRONG", "ITEM_NOISE_LEVEL_WEAK") if t in types]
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
    elif "GROUP_SOUND_EFFECT_MODE_BASS_ONLY" in types:
        eq = {"family": 4, "presets": [{"index": 0, "name": "Balanced"}, {"index": 1, "name": "Bass Boost+"}]}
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
    # The two hearing tests (docs/oneplus/PROTOCOL.md section 14): Golden Sound is a slider after an ear scan, Hear ID asks "heard it?"
    if "ITEM_GOLDEN_HEARING" in types:
        d["hearing"] = "realme"
        d["ear_scan"] = True
    elif "ITEM_PERSONALIZATION_HEARING" in types:
        d["hearing"] = "ask"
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


# realme Link's Airoha models (headset/ld, vendor VENDOR_LD): the touch functions are the app's UI values, written as the key records' function strings (docs/oneplus/PROTOCOL.md, section 15).
LD_FUNCTIONS = [("play_pause", 1), ("next", 2), ("previous", 3), ("voice_assistant", 4), ("none", 0)]


def airoha_devices():
    """realme Buds Air and Air Neo from getAirFunctionList and getAirNeoFunctionList (HeadsetLocalRusConfigManager)."""
    out = []
    for name, names, neo in (("realme Buds Air", ["realme Buds Air", "realme Buds Air-GFP"], False), ("realme Buds Air Neo", ["realme Buds Air Neo"], True)):
        touch = []
        for side, dev in (("left", 1), ("right", 2)):
            for gesture, action in (("double", 2), ("triple", 3), ("hold", 4)):
                touch.append({"gesture": gesture, "action_byte": action, "button": 1, "device_type": dev, "side": side, "functions": [{"key": k, "wire": w} for k, w in LD_FUNCTIONS]})
        d = {"id": "ld-" + name.lower().replace(" ", "-"), "name": name, "names": names, "brand": "realme", "hidden": False, "transport": "ld", "form": "tws", "noise_write_type": 1, "touch": touch, "noise_cycle": False}
        if neo:
            d["features"] = {"gameMode": 1}
            d["dynamic_bass"] = True
            d["volume_enhancer"] = True
        out.append(d)
    return out

# realme Link's serial models (headset/wm, vendor VENDOR_WM): the items come from getOneMoreTwsFunctionList (Buds Q, Qs, Q2, Q2 Neo, GoPods D) and getLotusFunctionList
# (Buds Wireless Pro); the key functions are the app's five (play or pause, next, previous, assistant, none) and the sound effect values 1, 2 and 4 (ItemFactory).
WM_SOUND = [(1, "Bass Boost+"), (2, "Balanced"), (4, "Bright")]


def wm_devices():
    out = []
    fns = [{"key": k, "wire": w} for k, w in LD_FUNCTIONS]
    both = [{"key": "game_mode", "wire": 7}, {"key": "none", "wire": 0}]
    anc = [{"key": "switch_device", "wire": 6}, {"key": "game_mode", "wire": 7}, {"key": "none", "wire": 0}]

    def earbuds_touch():
        touch = []
        for side, dev in (("left", 1), ("right", 2)):
            for gesture, action in (("double", 2), ("triple", 3), ("hold", 4)):
                touch.append({"gesture": gesture, "action_byte": action, "button": 1, "device_type": dev, "side": side, "functions": fns})
        touch.append({"gesture": "hold_both", "action_byte": 4, "button": 3, "device_type": 3, "side": "whole", "functions": both})
        return touch

    def neckband_touch():
        touch = [{"gesture": g, "action_byte": a, "button": 4, "device_type": 3, "side": "fk", "functions": fns} for g, a in (("single", 1), ("double", 2), ("triple", 3), ("hold", 4))]
        touch += [{"gesture": g, "action_byte": a, "button": 5, "device_type": 3, "side": "anc", "functions": anc} for g, a in (("double", 2), ("triple", 3), ("hold", 4))]
        return touch

    for name, family, names, brand in (
        ("realme Buds Q", "q", ["realme Buds Q"], "realme"),
        ("realme Buds Qs", "qs", ["realme Buds Qs"], "realme"),
        ("realme Buds Q2", "q2", ["realme Buds Q2"], "realme"),
        ("realme Buds Q2 Neo", "q2", ["realme Buds Q2 Neo"], "realme"),
        ("DIZO GoPods D", "q2", ["DIZO GoPods D"], "DIZO"),
        ("realme Buds Wireless Pro", "pro", ["realme Buds Wireless Pro"], "realme"),
    ):
        d = {"id": "wm-" + name.lower().replace(" ", "-"), "name": name, "names": names, "brand": brand, "hidden": False, "transport": "wm", "wm": family, "form": "neckband" if family == "pro" else "tws",
             "noise_write_type": 1, "touch": neckband_touch() if family == "pro" else earbuds_touch(), "noise_cycle": family == "pro", "features": {"gameMode": 1}}
        if family == "qs":
            d["dynamic_bass"] = True
            d["volume_enhancer"] = True
        if family in ("q2", "pro"):
            d["eq"] = {"family": 4, "presets": [{"index": i, "name": n} for i, n in WM_SOUND]}
        if family == "pro":
            d["dynamic_bass"] = True
            d["volume_enhancer"] = True
            d["noise"] = [{"index": 3, "type": "noise_cancelling", "children": []}, {"index": 0, "type": "off", "children": []}, {"index": 1, "type": "transparency", "children": []}]
        out.append(d)
    return out


def main():
    src = Path(sys.argv[1])
    cfgs = json.loads(src.read_text(encoding="utf-8"))
    cfgs.update({n: c for n, c in legacy_configs().items() if n not in cfgs})
    devices = [model(n, c) for n, c in cfgs.items()] + airoha_devices() + wm_devices()
    out = {
        "_about": "realme and DIZO earbuds from realme Link 5.8.811.2814's bundled per-model configs and its code (docs/oneplus/PROTOCOL.md, section 14): per model the transport, the noise modes with their protocol indices (the wire value is 1 << index), the equalizer presets and custom equalizer, the switches (feature ids written with 0403), the touch gestures with the functions the app allows, and flags for the bass, volume and fit screens. Facts only, written by tools/import_realme_link.py; the app and its files stay outside the repo. Source analysis only: no realme model has been tried with PairFree.",
        "devices": devices,
    }
    OUT.write_text(json.dumps(out, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")
    print(len(devices), "models ->", OUT)


if __name__ == "__main__":
    main()
