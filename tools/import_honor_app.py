"""Builds data/honor/devices.json from HONOR AI Space (com.hihonor.magichome) and the product files HONOR's content network serves it.

    python tools/import_honor_app.py SERVER_DUMP [--out data/honor/devices.json]

SERVER_DUMP is server_dump/honor: the app's product lists and, per product, its uiconfig.json, profile.json and service_text.json, fetched by plain GET with no
account, key or identifier (the research script outside the repo, E:/Builds/research/honor-tools/fetch_honor.py). The content network keeps them under three
folders (the app's own content base URLs): magichomeoversea, HCEPBusiness and HCEP, asked in that order.

What comes from where (docs/honor/PROTOCOL.md):
* The products the server holds a uiconfig.json for are the app's "eco" plugin products: the controls its screens show, the property each control reads and writes
  (service index, property index) and the values offered. Nothing of them is typed here.
* The products the app handles with its first audio plugin (L001, L003, L008, L010, L012, LE7P, L013) have no uiconfig; their features are read from the plugin's
  support_<id>.json files, per-product code branches and gesture fragments, and are written out below with the evidence.
* HONOR FlyPods 3 and HONOR Magic Earbuds (walrus) keep what HUAWEI's apps say of them.
Speakers are held (owner, 2026-10-30) and other makers' products HONOR's app also lists (Sony, 1MORE) are their own brands.
"""
import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BASES = ("magichomeoversea", "HCEPBusiness", "HCEP")
LISTS = ("magichomeoversea/product_list/product_list.json", "HCEPBusiness/product_list/product_list.json",
         "HCEP/product_list/product_list.json", "HCEP/product_list/Bluetooth_product_list.json")

# Speakers, other makers, test entries and toys in HONOR's lists. TE6I is "HONOR CHOICE Sound 2 Pro": its uiconfig has a microphone, function and Auracast keys, a speaker.
SKIP = {"L523", "AMBD", "R3YG", "TE6I", "E53K", "HG6Z", "JX4J", "YQIB", "BF1L", "KB8J", "M81T", "BAXB", "KLBZ", "I9R0", "BFCO", "F6YS", "XAYI", "SFYZ", "TPZD",
        "N5PQ", "X9MA", "NSFM", "MS2H", "ASXV", "SAB0", "NZ4P", "LJIA", "LF80", "RWB6"}
# Entries whose names another entry carries (the X2's licensed copies and the older A Pro record) or that hold only an engineering codename.
ALIAS_OF = {"0604": "0603", "L515": "0603", "WB6D": "HJPZ"}
CODENAME_ONLY = {"B3ER", "RZH9", "CETY", "HX5Q", "X62L"}
# Shown names where the lists' first HONOR name is not the product's kind.
SHOWN = {"L521": "HONOR CHOICE AM61 Pro"}
# Names the app's lists accept that carry no brand word.
EXTRA_ALIASES = {"L521": ["Hi-Fi Sport AM68", "AM68"]}

SWITCHES = {
    "gameMode": "hn_game_mode", "game_mode": "hn_game_mode", "SpaceAudioSwitch": "hn_spatial", "SpaceSound": "hn_spatial", "DynamicBass": "hn_dynamic_bass",
    "voiceWakeUp": "hn_voice_wake", "voice_wake_up": "hn_voice_wake", "VoiceWakeUpSwitch": "hn_voice_wake", "earHealth": "hn_ear_health",
    "ear_health": "hn_ear_health", "SpaceSurroundSwitch": "hn_surround", "HighQualitySwitch": "hn_high_quality", "LDACSwitch": "hn_ldac", "LHDCSwitch": "hn_lhdc",
    "WearDetect": "hn_wear", "WearDetection": "hn_wear", "wear_detection": "hn_wear", "DualConnect": "hn_dual", "AdaptiveANC": "hn_adaptive_anc",
    "AdaptiveLoudness": "hn_adaptive_loudness", "DropAlert": "hn_drop_alert", "FallingRemind": "hn_drop_alert", "earAdaptation": "hn_ear_adapt",
    "SaveANCMode": "hn_save_anc", "DynamicEQ": "hn_dynamic_eq", "NightRun": "hn_night_run", "NodAnswerCall": "hn_nod_answer", "HeadTracking": "hn_head_tracking",
}

# Property id -> row key. "Press10S" is left out: its only other value makes the case hold restore factory settings (never offered).
GESTURES = {
    "CallTapTwice": "hn_call_tap2", "CallTapTwiceLeft": "hn_call_tap2_left", "CallTapTwiceRight": "hn_call_tap2_right", "DoubleClickCalling": "hn_call_tap2",
    "NoCallTapTwiceLeft": "hn_tap2_left", "NoCallTapTwiceRight": "hn_tap2_right", "DoubleClickNoCallingLeft": "hn_tap2_left",
    "DoubleClickNoCallingRight": "hn_tap2_right",
    "NoCallTap3TimesLeft": "hn_tap3_left", "NoCallTap3TimesRight": "hn_tap3_right", "Tap3TimesLeft": "hn_tap3_left", "Tap3TimesRight": "hn_tap3_right",
    "TripleClickLeft": "hn_tap3_left", "TripClickRight": "hn_tap3_right", "TripleClickRight": "hn_tap3_right",
    "TripleClickNoCallingLeft": "hn_tap3_left", "TripleClickNoCallingRight": "hn_tap3_right",
    "CallPress2S": "hn_call_hold", "LongPressInCalling": "hn_call_hold", "NoCallPress2S": "hn_hold", "LongPressNoCalling": "hn_hold",
    "not_calling_press": "hn_hold", "LongPressNoCallingLeft": "hn_hold_left", "LongPressNoCallingRight": "hn_hold_right",
    "PlayAudioPress2SLeft": "hn_music_hold_left", "PlayAduioPress2SRight": "hn_music_hold_right", "MusicPress2SLeft": "hn_music_hold_left",
    "MusicPress2SRight": "hn_music_hold_right", "PlayAudioPressHoldLeft": "hn_music_hold_left", "PlayAudioPressHoldRight": "hn_music_hold_right",
    "PinchAndHold2S": "hn_pinch_hold", "PinchAndHoldLeft": "hn_pinch_hold_left", "PinchAndHoldRight": "hn_pinch_hold_right",
    "NoCallPinchTwiceLeft": "hn_pinch2_left", "NoCallPinchTwiceRight": "hn_pinch2_right", "NoCallPinch3TimesLeft": "hn_pinch3_left",
    "NoCallPinch3TimesRight": "hn_pinch3_right", "click_two_times_left": "hn_pinch2_left", "click_two_times_right": "hn_pinch2_right",
    "click_three_times": "hn_pinch3", "ClickLevelSettingLeft": "hn_sensitivity_left", "ClickLevelSettingRight": "hn_sensitivity_right",
    "SlideTitle": "hn_swipe", "oneClickPWRkey": "hn_power_key", "Press5S": "hn_case_hold",
}

# The app's Chinese value names (profile.json and service_text zh_CN; the English files mistranslate some) -> PairFree's option words.
OPTION_WORDS = [
    ("接听/挂断电话", "hn_opt_answer"), ("接听电话/挂断电话", "hn_opt_answer"), ("接听电话", "hn_opt_answer"),
    ("拒接/挂断电话", "hn_opt_reject"), ("拒接来电", "hn_opt_reject"), ("拒接电话", "hn_opt_reject"),
    ("播放音乐/暂停音乐", "hn_opt_play_pause"), ("播放/暂停", "hn_opt_play_pause"),
    ("下一首", "hn_opt_next"), ("下一曲", "hn_opt_next"), ("上一首", "hn_opt_previous"), ("上一曲", "hn_opt_previous"),
    ("唤醒语音助手", "hn_opt_assistant"),
    ("播放媒体音频时调高音量", "hn_opt_volume_up"), ("播放音频时调高音量", "hn_opt_volume_up"), ("增大音量", "hn_opt_volume_up"), ("调高音量", "hn_opt_volume_up"),
    ("播放媒体音频时调低音量", "hn_opt_volume_down"), ("播放音频时调低音量", "hn_opt_volume_down"), ("减少音量", "hn_opt_volume_down"), ("调低音量", "hn_opt_volume_down"),
    ("增大/减少音量", "hn_opt_volume"),
    ("游戏模式/普通模式", "hn_opt_game_mode"), ("切换连接设备", "hn_opt_switch_device"), ("语音输入", "hn_opt_voice_input"),
    ("AI 录音", "hn_opt_ai_recording"), ("AI录音", "hn_opt_ai_recording"),
    ("降噪控制", "hn_opt_noise"), ("噪声控制", "hn_opt_noise"), ("非来电状态，捏住耳机", "hn_opt_noise"),
    ("开始配对", "hn_opt_pair"),
    ("调低二档", "hn_opt_level_1"), ("调低一档", "hn_opt_level_2"), ("默认", "hn_opt_level_3"), ("调高一档", "hn_opt_level_4"), ("调高二档", "hn_opt_level_5"),
    ("无", "hn_opt_none"), ("关闭", "hn_opt_none"),
]
AWARENESS_WORDS = {"环境透传": "hn_ambient", "人声增强": "hn_voice_boost", "强化人声": "hn_voice_boost"}
LEVEL_WORDS = {"轻度": "hn_cozy", "中度": "hn_moderate", "深度": "hn_ultra", "智能": "hn_intelligent", "极深（避免在瞬时噪声环境下使用）": "hn_ultimate"}
# The app's Chinese sound names -> the English names it shows (service_text en where it has one).
EQ_WORDS = {
    "经典原声": "Classical", "原声": "Default", "标准": "Standard", "爵士": "Jazz", "自然": "Natural", "低音增强": "Bass boost", "浑厚低音": "Rich bass",
    "摇滚": "Rock", "乡村": "Country", "人声增强": "Voice boost", "增强人声": "Enhance voices", "运动增强": "Workout boost", "舞曲": "Dance",
    "高音增强": "Treble boost", "明亮高音": "Treble booster", "流行": "Pop", "澎湃低音": "Bass booster", "温暖人声": "Warm", "古典": "Classical",
    "头部追踪空间音频（需先关闭LDAC）": "Head-tracking spatial audio", "静态空间音频（需先关闭LDAC）": "Fixed spatial audio", "人声": "Vocal", "重低音": "Super bass",
}


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


class Unknown(Exception):
    pass


def words_of(text: str) -> str:
    return (text or "").split("\n")[0].strip()


def option_word(zh: str) -> str:
    text = words_of(zh)
    for name, key in OPTION_WORDS:
        if text == name:
            return key
    raise Unknown(f"no option word for {zh!r}")


def product_names(dump: Path) -> dict:
    out: dict = {}
    for name in LISTS:
        data = load(dump / name)
        items = data.get("ble_product_list") if isinstance(data, dict) else data
        for item in items:
            entry = out.setdefault(item["prodId"], {"names": [], "regex": []})
            for field, key in (("prodName", "names"), ("nameRegex", "regex")):
                value = item.get(field)
                if value and value not in entry[key]:
                    entry[key].append(value)
    return out


def alternatives(pattern: str) -> list:
    """The Bluetooth names one nameRegex of the app's accepts."""
    text = pattern.strip("^$")
    if text.startswith("(?=(") and text.endswith(")"):
        text = text[4:].rstrip(")$")
    return [part.strip() for part in text.split("|") if part.strip()]


BRANDED = ("HONOR", "荣耀", "Earbuds ", "Mousebuds")


def translated(name: str) -> str:
    """A shown name for a product HONOR's lists name in Chinese only: the brand and the kind of thing in English, the model's own word kept."""
    text = name
    for chinese, english in (("荣耀亲选头戴耳机", "HONOR CHOICE Headphones "), ("荣耀亲选耳机", "HONOR CHOICE Earbuds "), ("荣耀亲选", "HONOR CHOICE "), ("荣耀 ", "HONOR "),
                             ("荣耀", "HONOR "), ("开放式耳机", " Open Earbuds "), ("典藏版", " Collector's Edition"), ("钱包款", " Wallet Edition"), ("尊享版", " Premium"), ("耳机", " Earbuds ")):
        text = text.replace(chinese, english)
    return " ".join(text.split())


KINDS = ("Earbuds", "EarBuds", "Headphones", "Fly", "Clip", "Glasses", "Buds", "buds")


def names_of(entry: dict) -> tuple:
    """A product's shown name and the Bluetooth names it is known by: the first HONOR name its lists accept, else the list's own name."""
    accepted = []
    for pattern in entry["regex"]:
        for name in alternatives(pattern):
            if name not in accepted and name.startswith(BRANDED):
                accepted.append(name)
    shown = next((n for n in accepted if n.startswith("HONOR") and any(kind in n for kind in KINDS)), None)
    if shown is None:
        shown = next((n for n in entry["names"] if n.startswith("HONOR")), None) or translated(entry["names"][0])
    spoken = translated(shown)
    return spoken, [n for n in accepted if " ".join(n.split()) != spoken]


def props_of(data: dict) -> dict:
    """property id -> (service index, property index, values) of a profile or service_text file."""
    out = {}
    for service in data.get("serviceList", []):
        for prop in service.get("propertyList", []):
            out[prop["id"]] = (service.get("index"), prop.get("index"), prop.get("valueList") or prop.get("enumList") or [])
    return out


def merged_profile(profile: dict, supplement: list) -> dict:
    """The app replaces a profile's service with the uiconfig's supplement of the same id, or adds it."""
    services = list(profile.get("serviceList", []))
    for extra in supplement or []:
        for at, service in enumerate(services):
            if service.get("id") == extra.get("id"):
                services[at] = extra
                break
        else:
            services.append(extra)
    return {"serviceList": services}


def panels_of(ui: dict) -> list:
    panels = list(ui.get("panel", []))
    for extra in ui.get("ui_config_supplement") or []:
        for at, panel in enumerate(panels):
            if panel.get("id") == extra.get("id"):
                panels[at] = extra
                break
        else:
            panels.append(extra)
    return panels


class Files:
    def __init__(self, dump: Path, pid: str, base: str):
        self.base = dump / base / pid
        profile = self.base / "profile.json"
        texts = [self.base / "zh_CN" / "service_text.json", self.base / "en" / "service_text.json"]
        self.ui = load(self.base / "uiconfig" / "uiconfig.json")
        source = load(profile) if profile.is_file() else load(next(t for t in texts if t.is_file()))
        self.indexes = props_of(merged_profile(source, self.ui.get("profile_supplement")))
        # The Chinese names of the values: the profile, or the Chinese text file; the supplement's own where it replaces a service.
        self.zh = dict(self.indexes)
        zh_text = self.base / "zh_CN" / "service_text.json"
        if not profile.is_file() and zh_text.is_file():
            for key, value in props_of(load(zh_text)).items():
                if key in self.zh and value[2]:
                    self.zh[key] = (self.zh[key][0], self.zh[key][1], value[2])

    def at(self, prop: str) -> str:
        service, index, _ = self.indexes[prop]
        return f"{service}.{index}"

    def values(self, prop: str) -> list:
        return [(int(v["value"]), v.get("description") or v.get("enumName") or "") for v in self.zh.get(prop, (0, 0, []))[2]]


GESTURE_TYPES = ("earphone_shortcut_two_ears_option", "earphone_shortcut_two_option", "earphone_shortcut_title_option", "earphone_shortcut_multiple_option")


def from_uiconfig(files: Files, notes: list, pid: str) -> dict:
    out: dict = {"features": []}
    switches: dict = {}
    mutex: dict = {}
    gestures: list = []
    seen_gestures = set()
    for panel in panels_of(files.ui):
        for tab in panel.get("tab", []):
            tab_id = str(tab.get("id"))
            if panel.get("id") == "double_connect":
                if tab_id == "double_connect_priority":
                    out["features"].append("priority")
                if tab_id == "double_connect_smart_connect":
                    out["features"].append("multi_switch")
            for control in tab.get("control", []):
                kind, cid, props = control.get("type"), control.get("id"), control.get("property") or []
                if kind == "earphone_noise" and props and props[0] in files.indexes:
                    removed = control.get("no_function")
                    modes = [0, 1, 2]
                    if removed in ("Awareness", "pass_through"):
                        modes.remove(2)
                    out["noise"] = modes
                    levels = {str(v): LEVEL_WORDS[words_of(z)] for v, z in files.values(props[0]) if words_of(z) in LEVEL_WORDS}
                    if len(levels) > 1:
                        out["levels"] = levels
                elif kind == "earphone_awareness" and props and props[0] in files.indexes:
                    options = {str(v): AWARENESS_WORDS[words_of(z)] for v, z in files.values(props[0]) if words_of(z) in AWARENESS_WORDS}
                    if len(options) > 1:
                        out["awareness"] = {"at": files.at(props[0]), "options": options}
                elif kind == "earphone_eq" and props:
                    eq = {}
                    for value, zh in files.values(props[0]):
                        if words_of(zh) not in EQ_WORDS:
                            raise Unknown(f"no sound name for {zh!r}")
                        name = EQ_WORDS[words_of(zh)]
                        if name in eq.values():
                            name = f"{name} {value}"
                        eq[str(value)] = name
                    if eq:
                        out["eq"] = eq
                elif kind == "earphone_double_connect" or (cid == "double_connect" and kind is None):
                    out["features"].append("double_connect")
                elif cid == "preset_entry_find_ear":
                    out["features"].append("find")
                elif kind == "earphone_case":
                    out["features"].append("case")
                elif kind in ("earphone_setting_switch", "entry_main_setting_switch") and props:
                    prop = props[0]
                    if prop not in SWITCHES:
                        raise Unknown(f"no switch key for {prop!r}")
                    if prop not in files.indexes:
                        notes.append(f"{pid}: switch {prop} has no index in the product's profile")
                        continue
                    switches[SWITCHES[prop]] = files.at(prop)
                    others = [SWITCHES[m] for m in control.get("mutex_list") or [] if m in SWITCHES]
                    if others:
                        mutex[SWITCHES[prop]] = others
                elif kind in GESTURE_TYPES:
                    for prop in props:
                        if prop == "Press10S":
                            continue
                        if prop not in GESTURES:
                            raise Unknown(f"no gesture key for {prop!r}")
                        values = files.values(prop)
                        if prop not in files.indexes or len(values) < 2:
                            continue
                        key = GESTURES[prop]
                        if key in seen_gestures:
                            continue
                        seen_gestures.add(key)
                        options = {str(v): option_word(z) for v, z in values}
                        gestures.append({"key": key, "at": files.at(prop), "options": options})
    if any(g["options"].get(v) == "hn_opt_noise" for g in gestures if g["key"] == "hn_hold" for v in g["options"]):
        out["features"].append("noise_cycle")
    if switches:
        out["switches"] = switches
    if mutex:
        out["mutex"] = mutex
    if gestures:
        out["gestures"] = gestures
    return out


# HONOR AI Space 10.63.11.300's first audio plugin (com.hihonor.audioassistantplugin, assets/plugins/audioassistantplugin.jar): support_<id>.json, the gesture
# fragments the screens use per product (productfeature/quicksetting) and the per-product branches (L001 slide, L008 Milan pinches, L013 Thor hold, no levels
# on ZB05/L012/LE7P: commonutils.utils.d.y()). Its reads decide what is shown: a command is listed where the product's screens read it.
LEVELS_FULL = {"0": "hn_cozy", "1": "hn_moderate", "2": "hn_ultra", "3": "hn_intelligent"}
APP_EQ = {"0": "Standard", "1": "Vocal", "2": "Pop", "3": "Super bass", "4": "Default", "5": "Bass boost", "6": "Treble boost", "7": "Classical",
          "8": "Bass booster", "9": "Warm", "10": "Treble booster"}
PLUGIN = {
    "L001": {"name": "HONOR Earbuds 3 Pro", "aliases": ["荣耀Earbuds 3 Pro"], "noise": [0, 1, 2], "levels": LEVELS_FULL,
             "features": ["chosen_level", "cmd_wear", "cmd_voice_wake", "cmd_ear_health", "ai_awareness", "double_connect", "priority", "multi_switch", "find", "fit",
                          "cmd_double_tap", "cmd_triple_tap", "cmd_hold", "noise_cycle"]},
    "L003": {"name": "HONOR Earbuds 2 Lite", "aliases": ["HONOR Earbuds SE", "荣耀 Earbuds 2 SE"], "noise": [0, 1, 2],
             "features": ["cmd_wear", "cmd_voice_wake", "cmd_ear_health", "ai_awareness", "cmd_double_tap", "cmd_hold", "noise_cycle"]},
    "L008": {"name": "HONOR Earbuds X3", "aliases": ["Earbuds X3"], "noise": [0, 1, 2],
             "levels": {k: v for k, v in LEVELS_FULL.items() if k != "3"}, "eq": APP_EQ,
             "features": ["eq_list", "cmd_game", "milan_pinch"]},
    "L010": {"name": "HONOR Earbuds X3i", "aliases": ["Earbuds X3i", "Earbuds X3 SE", "Earbuds X3 Lite", "HONOR Earbuds X3 Lite", "HONOR Earbuds X3 SE"],
             "eq": APP_EQ, "features": ["eq_list", "cmd_double_tap", "cmd_triple_tap"]},
    "L012": {"name": "HONOR Earbuds 3i", "aliases": ["荣耀Earbuds 3i"], "noise": [0, 1, 2], "eq": APP_EQ,
             "features": ["eq_list", "cmd_wear", "cmd_voice_wake", "cmd_ear_health", "ai_awareness", "find", "cmd_double_tap", "cmd_hold", "noise_cycle"]},
    "LE7P": {"name": "HONOR Earbuds 3i Premium", "aliases": ["荣耀Earbuds 3i 尊享版"], "noise": [0, 1, 2], "eq": APP_EQ,
             "features": ["eq_list", "cmd_wear", "cmd_voice_wake", "cmd_ear_health", "ai_awareness", "find", "cmd_double_tap", "cmd_hold", "noise_cycle"]},
    "L013": {"name": "HONOR Earbuds X5", "aliases": ["荣耀Earbuds X5"], "eq": APP_EQ,
             "features": ["eq_list", "double_connect", "cmd_wear", "cmd_voice_wake", "cmd_ear_health", "find", "cmd_double_tap", "side_hold"]},
}
# HONOR's app lists these two walrus products; their gestures are read as HUAWEI's AI Life plugin reads them (docs/huawei/PROTOCOL.md section 8).
WALRUS = [
    {"id": "ZB02", "name": "HONOR FlyPods 3", "aliases": ["FlyPods 3", "HUAWEI Walrus", "Walrus-AT020"], "source": "HONOR AI Space config.json; HUAWEI AI Life",
     "features": ["walrus"]},
    {"id": "ZB04", "name": "HONOR Magic Earbuds", "aliases": ["Magic Earbuds"], "source": "HUAWEI Audio Connect", "features": ["walrus"]},
]


def build(dump: Path) -> tuple:
    names = product_names(dump)
    notes: list = []
    products = []
    for pid, fixed in PLUGIN.items():
        products.append({"id": pid, "name": fixed["name"], "aliases": fixed["aliases"], "form": "EARBUDS", "source": "HONOR AI Space plugin",
                         **{k: v for k, v in fixed.items() if k not in ("name", "aliases")}})
    for fixed in WALRUS:
        products.append({"form": "EARBUDS", **fixed})
    taken = set(PLUGIN) | {p["id"] for p in WALRUS}
    for pid in sorted(names):
        if pid in taken or pid in SKIP or pid in CODENAME_ONLY or pid in ALIAS_OF:
            continue
        base = next((b for b in BASES if (dump / b / pid / "uiconfig" / "uiconfig.json").is_file()), None)
        name, aliases = names_of(names[pid])
        for source, target in ALIAS_OF.items():
            if target == pid and source in names:
                aliases += [n for n in names_of(names[source])[1] if n not in aliases]
        if pid in SHOWN:
            aliases = [n for n in aliases if n != SHOWN[pid]]
            name = SHOWN[pid]
        aliases += EXTRA_ALIASES.get(pid, [])
        if pid == "0603":
            name, aliases = "HONOR Earbuds X2", ["Earbuds X2"]
        form = "HEADPHONES" if "Headphones" in name else "EARBUDS"
        product = {"id": pid, "name": name, "aliases": aliases, "form": form}
        if base is None:
            notes.append(f"{pid} {name}: in HONOR's list, no product files on any of its three content folders")
            product.update({"source": "HONOR product list", "features": ["report_only"]})
        else:
            product["source"] = f"server {base}"
            product.update(from_uiconfig(Files(dump, pid, base), notes, pid))
        products.append(product)
    # A Bluetooth name two products claim belongs to the one listed first; a shown name said twice gets the product's id. A product whose lists accept
    # its shown name as a Bluetooth name claims it before one that only has it as a list's title.
    claimed: dict = {}
    by_right = sorted(products, key=lambda p: 0 if p["id"] in PLUGIN or p["id"] not in names or any(
        p["name"] == alternative for pattern in names[p["id"]]["regex"] for alternative in alternatives(pattern)) else 1)
    for product in by_right:
        if product["name"].casefold() in claimed:
            notes.append(f"{product['id']}: shown name {product['name']!r} is also {claimed[product['name'].casefold()]}'s")
            product["name"] = f"{product['name']} ({product['id']})"
        claimed[product["name"].casefold()] = product["id"]
    for product in products:
        kept = []
        for alias in product["aliases"]:
            if claimed.get(alias.casefold(), product["id"]) != product["id"]:
                notes.append(f"{product['id']}: alias {alias!r} belongs to {claimed[alias.casefold()]}")
                continue
            claimed[alias.casefold()] = product["id"]
            kept.append(alias)
        product["aliases"] = kept
    return products, notes


ABOUT = ("HONOR's earbuds and headphones, from HONOR AI Space 10.63.11.300 (com.hihonor.magichome) and the product files its content network serves it without "
         "sign-in (tools/import_honor_app.py; docs/honor/PROTOCOL.md). 'at' is the service and property index of the app's property commands (01 3A read, 01 39 write); "
         "'features' are what the product's screens use. No product has been tried with PairFree.")


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("dump", type=Path, help="server_dump/honor")
    parser.add_argument("--out", type=Path, default=ROOT / "data" / "honor" / "devices.json")
    args = parser.parse_args(argv)
    products, notes = build(args.dump)
    args.out.parent.mkdir(parents=True, exist_ok=True)
    existing = load(args.out) if args.out.is_file() else {}
    reports = {p["id"]: p.get("reports") for p in existing.get("products", []) if p.get("reports")}
    for product in products:
        if product["id"] in reports:
            product["reports"] = reports[product["id"]]
    text = json.dumps({"_about": ABOUT, "products": products}, ensure_ascii=False, indent=1) + "\n"
    args.out.write_bytes(text.encode("utf-8"))
    for note in notes:
        print(note)
    print(f"{len(products)} products")
    return 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main())
