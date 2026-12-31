"""Writes PairFree's web site, the GitHub Pages site built from docs/ (docs/_config.yml): a home page and one
landing page per brand, so that searches such as "open source Soundcore app" find a real page with a title and a
description, not a file in the repository.

usage: python tools/gen_site.py          (rewrites docs/index.md, docs/apps/*.md and the README's list of the brand pages)

The text for each brand is written here from what the brand's page under docs/devices/ says. Model counts and which
models have been tried come from the README's generated brand table, so they follow the device pages. A test
(tools/test_site.py) fails while the pages are out of date.
"""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SITE = "https://omega-destroyer.github.io/PairFree"
REPO = "https://github.com/Omega-Destroyer/PairFree"

# slug: the page's address is /open-source-<slug>-app/. name: what people call it. app: the official app it stands in for.
BRANDS = [
    dict(
        slug="soundpeats", page="soundpeats", name="SOUNDPEATS", app="PeatsAudio (the SOUNDPEATS app)",
        title="Open-source SOUNDPEATS app (a PeatsAudio alternative)",
        lead="PairFree is a free, open-source Android, Windows and Linux app for SOUNDPEATS earbuds. It does what PeatsAudio, the official app, does, without an account or internet access.",
        does=[
            "Battery for each earbud and the case.",
            "Noise control: off, noise cancelling and transparency, with their scenes and levels where the model has them.",
            "The equalizer: the model's own presets and your own saved curves, and a hearing test that builds a curve for you.",
            "Game mode, LDAC and LE Audio, two devices at once, the ear tip fit test, find my earbuds and water drain.",
            "Touch controls and the settings only some models have, such as spatial audio, Dolby and dynamic bass.",
        ],
        notes="SOUNDPEATS earbuds are the project's origin: the owner's H3 and Air5 Pro+ are tested in every feature, and users' reports cover the C30 and the TRUEFREE Clip C10.",
    ),
    dict(
        slug="soundcore", page="soundcore", name="Soundcore", app="the Soundcore app",
        title="Open-source Soundcore app (for Anker Soundcore earbuds)",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls Soundcore (Anker) earbuds and headphones without the Soundcore app: no account, no internet access.",
        does=[
            "Battery for each earbud and the case, and noise control (sound modes).",
            "The equalizer: Soundcore's presets and your own curves, on every model that has an equalizer.",
            "Touch controls and touch tone, game mode, LDAC and two devices at once, where the model has them.",
            "The Sleep A20's sleep timer.",
        ],
        notes="Soundcore support is built on OpenSCQ30, the open-source Soundcore app by Kyle Scheuing (GPL-3.0-or-later), and checked against recordings from real earbuds.",
    ),
    dict(
        slug="bose", page="bose", name="Bose", app="the Bose Music app",
        title="Open-source Bose app (a Bose Music alternative)",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls Bose headphones and earbuds without the Bose Music app. It never signs in to Bose and never contacts Bose's servers.",
        does=[
            "Battery for each earbud and the case, or for the headphones.",
            "Listening modes (Quiet, Aware and the modes you set up in Bose's app) and the noise cancelling level.",
            "Tone control (bass, mid and treble) and immersive audio.",
            "What the shortcut button does, the auto-off timer, two devices at once, and pause when taken off.",
        ],
        notes="Bose support is built from Bose's own app and checked against an open-source project that was used with seven Bose models. QuietComfort Earbuds (2024), which use the separate Bose QC Earbuds app, have been tested on Android with Quiet, Aware and Off, factory EQ presets, sidetone, low latency and tap shortcuts.",
    ),
    dict(
        slug="jbl", page="jbl", name="JBL", app="the JBL Headphones app",
        title="Open-source JBL Headphones app alternative",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls JBL earbuds and headphones without the JBL Headphones app: no account, no internet access.",
        does=[
            "Battery, and noise control: noise cancelling, Ambient Aware and TalkThru, with adaptive noise cancelling where the model has it.",
            "The equalizer for every model, with JBL's presets and a curve of your own on ten bands.",
            "Smart Audio & Video, 3D spatial sound, SafeSound, balance and Hi-Res audio, where the model has them.",
            "Touch controls on many models, including the Live Buds 3 and other Airoha-chip earbuds.",
        ],
        notes="JBL support is read from JBL's own app. A user's Live Buds 3 has been tried with PairFree.",
    ),
    dict(
        slug="sony", page="sony", name="Sony", app="the Sony | Sound Connect app",
        title="Open-source Sony headphones app (a Sound Connect alternative)",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls Sony earbuds and headphones without Sony | Sound Connect: no account, no internet access.",
        does=[
            "Battery, and noise control: noise cancelling and ambient sound, with the ambient level, voice focus and speak-to-chat.",
            "The equalizer, with the model's presets and, where it allows one, a curve of your own; Clear Bass and DSEE upscaling.",
            "What each touch sensor or button does, from the choices the model lists.",
            "The connection mode, automatic power-off, pause when taken off, voice guidance and two devices at once.",
        ],
        notes="Sony support is read from Sony's own app and checked against Gadgetbridge's Sony support. Each model says itself what it has when PairFree connects. It has not been tried on Sony earbuds or headphones yet; two ULT Field speakers have been read.",
    ),
    dict(
        slug="galaxy-buds", page="samsung", name="Samsung Galaxy Buds", app="Galaxy Wearable",
        title="Open-source Galaxy Buds app (without Galaxy Wearable)",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls Samsung Galaxy Buds without Galaxy Wearable, and on any Android phone: no account, no internet access.",
        does=[
            "Battery and noise control (noise cancelling and ambient sound).",
            "The equalizer: Samsung's presets on every model, and a nine-band custom curve on the Buds3 and later.",
            "Touch controls: what touch and hold does.",
            "Ambient sound level, extra loud, voice focus, noise cancelling level, voice detect, the fit test and find my earbuds.",
        ],
        notes="Galaxy Buds support is built on GalaxyBudsClient (GPLv3) and Samsung's own plugin for the Buds4 family. It has not been tried on any Galaxy Buds yet: nobody on the project owns a pair.",
    ),
    dict(
        slug="airpods-beats", page="apple", name="AirPods and Beats", app="", close=False,
        title="Open-source AirPods app for Android (noise control and settings)",
        lead="PairFree is a free, open-source Android app for the settings of AirPods and Beats on Apple's chips, built from the LibrePods project's work: no account, no internet access.",
        does=[
            "Battery for each AirPod and the case.",
            "Listening modes: off, noise cancelling, transparency and adaptive, and Conversation Awareness.",
            "Press speed, press and hold duration, swipe to change volume, automatic ear detection and Personalized Volume, where the AirPods report them.",
        ],
        notes="AirPods keep their settings on a Bluetooth channel that Android refused on most phones until Android 17. PairFree does not try it on a phone that is not known to open it, and it has not worked on a real pair yet: see the AirPods page for which phones.",
    ),
    dict(
        slug="nothing", page="nothing", name="Nothing and CMF", app="the Nothing X app",
        title="Open-source Nothing X app alternative (Nothing Ear and CMF Buds)",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls Nothing and CMF earbuds and headphones without the Nothing X app: no account, no internet access.",
        does=[
            "Battery, noise control (off, noise cancelling and transparency) and the noise cancelling strength.",
            "The equalizer: presets and a curve of your own; bass boost, spatial audio and head tracking on the headphones.",
            "What each tap, double tap, triple tap and hold does on each earbud, the case dial and the headphones' controls.",
            "Low lag mode, in-ear detection, and the codec the earbuds offer.",
        ],
        notes="Nothing support is read from Nothing X and checked against two open-source projects tried on four Nothing and CMF models. It has not been tried with PairFree yet.",
    ),
    dict(
        slug="pixel-buds", page="pixel", name="Google Pixel Buds", app="the Pixel Buds app",
        title="Open-source Pixel Buds app (for Android phones that are not Pixels)",
        lead="PairFree is a free, open-source Android, Windows and Linux app for Google Pixel Buds: no account, no internet access, and it does not need a Pixel phone.",
        does=[
            "Battery for each earbud and the case.",
            "Noise control on the Pixel Buds Pro, Pro 2 and 2a, and adaptive noise control on the Pro 2.",
            "The equalizer on the Pro, Pro 2 and 2a: Google's presets and a curve of your own over five bands.",
            "Press and hold actions, conversation detection, volume EQ and balance, where the model has them.",
        ],
        notes="A user's Pixel Buds Pro answered every setting PairFree reads. The other models have not been tried.",
    ),
    dict(
        slug="qcy", page="qcy", name="QCY", app="the QCY app",
        title="Open-source QCY app alternative",
        lead="PairFree is a free, open-source Android and Windows app that controls QCY earbuds and headphones without the QCY app: no account, no internet access.",
        does=[
            "Battery for each earbud and the case, and noise control with its scenes and strength.",
            "The equalizer, as a curve of your own over the bands the earbuds report.",
            "What each tap, double tap, triple tap and hold does, game mode and its sound effects, in-ear detection, LDAC, two devices at once, the timed power-off and turning off after a disconnect, where the model has them.",
            "The newer rows, on the models whose panel lists them: head control (a nod answers a call, a shake rejects it), AI noise cancelling with what to do for each activity and noise level, spatial audio with head tracking, find my earbuds with the phone's sound, and pairing a new phone.",
            "Both of QCY's protocols: QCY's own, and the one used on JieLi chips.",
        ],
        notes="QCY support is read from QCY's own app. It has not been tried with PairFree yet.",
    ),
    dict(
        slug="1more", page="1more", name="1MORE", app="1MORE's own app",
        title="Open-source 1MORE app alternative",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls 1MORE earbuds and headphones without 1MORE's app: no account, no internet access.",
        does=[
            "Battery for each earbud and the case, and noise control: the kind of noise cancelling and of transparency.",
            "The equalizer: the model's preset sounds and, on models with one, a curve of your own; spatial audio.",
            "What a double and a triple tap do, two devices at once, and the connection mode.",
            "The NANO's light, and finding a lost earbud.",
        ],
        notes="1MORE support is read from 1MORE's own app. It has not been tried with PairFree yet.",
    ),
    dict(
        slug="earfun", page="earfun", name="EarFun", app="the EarFun Audio app",
        title="Open-source EarFun app alternative (EarFun Audio)",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls EarFun earbuds and headphones without the EarFun Audio app: no account, no internet access.",
        does=[
            "Battery for each earbud and the case, and noise control: the kind of noise cancelling and of ambient sound.",
            "The equalizer: EarFun's presets and a curve of your own.",
            "What each tap and hold does, game mode, two devices at once, sound quality (LDAC, aptX), and voice prompts.",
            "Auto power-off, pausing when you take the earbuds out, and finding a lost earbud.",
        ],
        notes="EarFun support is read from EarFun's own app and checked against Gadgetbridge's EarFun support. It has not been tried with PairFree yet.",
    ),
    dict(
        slug="cambridge", page="cambridge", name="Cambridge Audio", app="the Melomania app",
        title="Open-source Cambridge Audio Melomania app alternative",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls Cambridge Audio's Melomania 1+ and Melomania Touch earbuds without the Melomania app: no account, no internet access.",
        does=[
            "Battery for each earbud, and on the Touch ambient sound and its level.",
            "The equalizer: six presets and five gain bands from -6 to +6 dB.",
            "Which touch functions are on, the voice guidance language, and the codec the earbuds offer (SBC, AAC, aptX).",
        ],
        notes="Cambridge Audio support is read from the Melomania app (2.8.12) and its commands were checked against the official app run on a virtual earbud. It has not been tried with PairFree on real earbuds yet. The newer Melomania Connect models (A100, M100, P100) are not covered.",
    ),
    dict(
        slug="sennheiser", page="sennheiser", name="Sennheiser", app="Sennheiser Smart Control",
        title="Open-source Sennheiser Smart Control alternative",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls Sennheiser's Momentum, Accentum and CX earbuds and headphones that speak GAIA v3 without Smart Control: no account, no internet access.",
        does=[
            "Battery for each earbud and the case.",
            "Noise control (off, noise cancelling, transparency), anti-wind and adaptive noise cancelling.",
            "Answering calls automatically, comfort call, on-head detection, smart pause, low latency mode, and locking the touch controls.",
        ],
        notes="Sennheiser support is read from Sennheiser Smart Control 4.9.4 and Smart Control Plus 1.6.3. It has not been tried with PairFree on any product yet. The older models on other protocols (Momentum 3, PXC 550, HD 450 and others) are not covered.",
    ),
    dict(
        slug="jabra", page="jabra", name="Jabra", app="Jabra Sound+",
        title="Open-source Jabra Sound+ alternative",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls Jabra's Elite and Evolve2 earbuds and headphones that speak Jabra's own protocol without Sound+: no account, no internet access.",
        does=[
            "Battery for each earbud and the case.",
            "Noise control (off, noise cancelling, HearThrough) with its levels, and the modes the button cycles through.",
            "The equalizer with Sound+'s presets, the button functions, sidetone and the voice prompt language.",
        ],
        notes="Jabra support is read from Jabra Sound+ 5.22.0. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="skullcandy", page="skullcandy", name="Skullcandy", app="the Skullcandy app",
        title="Open-source Skullcandy app alternative",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls Skullcandy earbuds and headphones without the Skullcandy app: no account, no internet access.",
        does=[
            "Battery for each earbud and the case, and noise control (off, noise cancelling, transparency) with its strength where the model has it.",
            "The equalizer: the earbuds' own presets and your own curve, on the models that have one, shown as the earbuds hold it.",
            "Gaming mode, multipoint, wear detection and the touch and button controls, where the model has them.",
            "The Crusher 1080 ANC's Auracast receiver, and a link to Tile on the models that carry Tile.",
        ],
        notes="Skullcandy support is read from the Skullcandy app 5.0.6 and its SDK. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="baseus", page="baseus", name="Baseus", app="the Baseus app",
        title="Open-source Baseus app alternative",
        lead="PairFree is a free, open-source app for adjusting supported Baseus audio devices over Bluetooth on Android, Windows and Linux, without an account.",
        does=[
            "Battery, noise modes and cancellation strength.",
            "Eight-band custom EQ, presets, spatial audio and bass boost.",
            "Button assignments, sleep mode, volume limit and connection settings.",
        ],
        notes="Baseus coverage comes from the Android 2.18.0 app and public configuration. A Bass BC1 owner verified low latency, notification buttons, bass boost and spatial modes on firmware 3.0.15. That version now uses the reported mapping without calibration. Bowie MH1 and Bowie MC2 NC have virtual test results.",
    ),
    dict(
        slug="dell", page="dell", name="Dell Audio", app="Dell Audio",
        title="Open-source Dell Audio app alternative",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls Dell headsets, earbuds and speakerphone without the Dell Audio app: no account, no internet access.",
        does=[
            "Battery, noise control and transparency levels, on the models that have them.",
            "The equalizer: the headset's presets and your own curve with each band's frequency and Q, saved to the device.",
            "Wear detection, sidetone, microphone noise cancelling, busy light and automatic power off, as the device reports them.",
            "The EB525's press controls and case, and a find sound on the models that have one.",
        ],
        notes="Dell support is read from the Dell Audio app 1.2.0. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="fairbuds", page="fairbuds", name="Fairphone", app="Fairbuds",
        title="Open-source Fairbuds app alternative",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls Fairphone's Fairbuds, Fairbuds 2 and Fairbuds XL without the Fairbuds app: no account, no internet access.",
        does=[
            "Battery, and on the Fairbuds 2 noise control with its levels.",
            "The equalizer: the earbuds' presets and your own curve, with each band's frequency and Q on the Fairbuds 2 and XL.",
            "Noise control, wear detection and find on the original Fairbuds with firmware 6.5, which the Fairbuds app does not offer.",
            "Find my earbuds on the Fairbuds 2, and the XL's indicator light and voice prompts.",
        ],
        notes="Fairphone support is read from the Fairbuds app 5.3.0 and the firmware it carries. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="moondrop", page="moondrop", name="Moondrop", app="Moondrop",
        title="Open-source Moondrop app alternative",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls Moondrop's earbuds and headphones (the Space Travel 2, Golden Ages, Pill, Pudding and the rest of the app's Bluetooth range) without the Moondrop app: no account, no internet access.",
        does=[
            "Battery for each earbud and the case.",
            "Touch controls (Touch V2, V3 and V4), noise control with its wind switch, strength and button cycle, and the equalizer with presets and a gain for each band.",
            "Wear detection, LED, dual-device connection, spatial audio, dual-mic ENC, channel swap, auto sleep, knock detection, battery saver, EQ post-gain, codec switches, find, and the white noise on the earbuds.",
        ],
        notes="Moondrop support is read from the Moondrop app 2.28.0c-261203ai and from the Mooncontroller project's hardware reports. It has not been tried with PairFree on any product yet; the equalizer and the app's other controls are researched and built one at a time.",
    ),
    dict(
        slug="huawei", page="huawei", name="Huawei", app="HUAWEI Audio Connect (formerly AI Life)",
        title="Open-source HUAWEI AI Life alternative for FreeBuds",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls Huawei FreeBuds, FreeClip, FreeLace, FreeArc and Eyewear without HUAWEI AI Life: no account, no internet access.",
        does=[
            "Battery for each earbud and the case, and noise control with its levels where the model has it.",
            "The equalizer: the earbuds' own sounds, your own curves where the model keeps them, and the saved ones.",
            "Touch, pinch and swipe controls, wear detection, low latency, two devices at once and the paired devices.",
            "The newer models' spatial audio, head gestures, find my earbuds, rest reminders and case prompt sounds.",
        ],
        notes="Huawei support is read from Huawei's own apps (HUAWEI Audio Connect 2.0.7.390, and AI Life 11.0.2.305 for the oldest models), checked against LibreBuds, HuaweiPods and OpenFreebuds. A HUAWEI Eyewear 2 has been tried with PairFree on Linux (reads and device report); the other models have not been tried yet.",
    ),
    dict(
        slug="oneplus", page="oneplus", name="OnePlus, OPPO and realme", app="HeyMelody and realme Link",
        title="HeyMelody and realme Link alternative for earbuds",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls OnePlus, OPPO, realme and DIZO earbuds without HeyMelody or realme Link: no account, no internet access.",
        does=[
            "Battery for each earbud and the case.",
            "Noise control: off, noise cancelling with its levels and transparency, on the models that have them.",
            "The equalizer presets each model offers, custom equalizers, touch controls, game mode, dynamic bass and the other switches each model has.",
        ],
        notes="OnePlus and OPPO support is read from HeyMelody (117.6.6) and realme and DIZO support from realme Link (5.8.811.2814), which are the same protocol; both were checked against the official apps, and the OnePlus side against PairFree run on virtual earbuds. None of the realme and DIZO models has been tried on real earbuds yet.",
    ),
    dict(
        slug="yandex", page="yandex", name="Yandex", app="Alice AI",
        title="Open-source Alice AI alternative",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls Yandex Drops without the Alice AI app: no account, no internet access.",
        does=[
            "Battery for each earbud and the case.",
            "Noise control: off, noise cancelling, adaptive and transparency.",
            "The assistant's auto start, its wake phrase and the voice commands the earbuds act on without the phone.",
            "Touch controls for each earbud, in-ear detection and connecting to two devices at once.",
            "The equalizer, when the earbuds name their bands.",
        ],
        notes="Yandex support is read from the Alice AI app (26.33.0) and from a recording of it with a pair of Drops, and checked against PairFree run on virtual earbuds. It has not been tried with PairFree on real earbuds yet; most of the settings are built from the messages the app handles, not from a screen of it.",
    ),
    dict(
        slug="beyerdynamic", page="beyerdynamic", name="Beyerdynamic", app="beyerdynamic and MIY",
        title="Open-source Beyerdynamic app alternative",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls Beyerdynamic headphones and earbuds without the beyerdynamic and MIY apps: no account, no internet access.",
        does=[
            "Battery for each earbud and the case, and noise control with its strength, adaptive mode, transparency level and wind noise reduction where the model has them.",
            "The equalizer: the model's presets and a curve of your own, with its band gains from the app's own tables.",
            "Voice prompts with their language and volume, sidetone, low-latency mode, LED brightness, auto power-off, wearing detection, LE Audio and Dolby spatial sound with head tracking where the model has them.",
            "Button assignments, as MIY or the beyerdynamic app lists them for the product, and the lighter MIY settings: Mimi personalization and the EarPatron listening monitor.",
        ],
        notes="Beyerdynamic support is read from MIY 2.10.0.1928 and the newer beyerdynamic app: the legacy property protocol, BHP over GAIA v1 and v3/v4, and the newer controller protocol. It has not been tried on any device yet.",
    ),
    dict(
        slug="teufel", page="teufel", name="Teufel", app="Teufel Go",
        title="Open-source Teufel Go alternative",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls Teufel earbuds and headphones without the Teufel Go app: no account, no internet access.",
        does=[
            "Battery, charging and noise control: off, noise cancelling and transparency, with conversation mode, adaptive noise cancelling and the ANC level and button where the model has them.",
            "The EQ pad with its named points on the GAIA and RACE models that have it, and the REAL BLUE PRO 2's three-band equalizer and presets; dynamic bass, Dynamore and Mimi Profile on/off and intensity where the model has them.",
            "Touch controls for each earbud, including the call gestures and the ANC button; the auto-off timer, two devices at once, smart pause, system sounds, voice assistant and auto play.",
            "The product colour and firmware version, shown read-only.",
        ],
        notes="Teufel support is read from the Teufel Go app (1.20): GAIA v3, GAIA v1 and Airoha RACE over classic Bluetooth. The ten Teufel speakers in the app are recorded and held as future work, and Mimi personalisation profiles and the Mimi hearing test need Mimi's servers. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="motorola", page="motorola", name="Motorola", app="Moto Buds",
        title="Open-source Moto Buds alternative",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls Motorola Moto Buds earbuds without the Moto Buds app: no account, no internet access.",
        does=[
            "Battery of each earbud and the case, and noise control: off, transparency, adaptive and noise cancelling, with adaptive hearing where the model has it.",
            "The equalizer with Brilliant treble, Bass boost, Vocal boost and Balanced presets, a custom curve with your own frequencies and Q, and Reset.",
            "Spatial audio with head tracking, Hi-Res Mode, Low Latency Mode, Volume boost, Auto Volume, Bass Enhancement and Leakage Compensation.",
            "Gestures for each earbud, incl. the both-earbuds long press and head gestures, dual connection, case recording, LE Audio, in-ear detection, sound recognition, maximum volume protection, voice enhancement, conversation awareness, the fit test and find my earbuds.",
        ],
        notes="Motorola support is read from the Moto Buds app (2.001.01.24): eight Moto Buds models over Motorola's MIPP PDU protocol on classic Bluetooth. Audio Share, Moto AI, Live translation, Ambient sounds, Crystal Talk, Find Hub and the guided gesture tutorial steps are not built; firmware update is never sent. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="kz", page="kz", name="KZ", app="KZ Audio",
        title="Open-source KZ Audio alternative",
        lead="PairFree is a free, open-source Android and Windows app that controls KZ earbuds and headphones without the KZ Audio app: no account, no internet access.",
        does=[
            "Battery of each earbud and the case, and noise control: off, noise cancelling, transparency and, over GAIA v1/v2, adaptive and wind modes, with the level of the current mode.",
            "Equalizer: seven presets and a custom curve on ten bands over JieLi RCSP (presets Natural, Rock, Pop, Classical, Jazz, Country and Custom), or the user equalizer over the earbuds' own bands on GAIA v3; high and bass, volume and prompt volume.",
            "Left and right button actions on JieLi, playback controls, find headphones and prompt tone on GAIA v1/v2, device name, microphone channel, game mode, dual connection, in-ear detection, LED settings, language, charging state and firmware version.",
        ],
        notes="KZ support is read from the KZ Audio app (1.0.8): KZ Carol and KZ Carol Pro, over JieLi RCSP or Qualcomm GAIA. The app's JieLi native authentication layer, the vendor server's product tables, GAIA v1/v2 tables the app does not name and the GAIA v3 ANC plugin are not built; firmware update, factory reset and reboot are never sent. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="xiaomi", page="xiaomi", name="Xiaomi", app="Xiaomi Earbuds",
        title="Open-source Xiaomi Earbuds alternative",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls Xiaomi earbuds and headphones without the Xiaomi Earbuds app: no account, no internet access.",
        does=[
            "Battery of each earbud and the case, the firmware version, and noise control (off, noise cancelling, transparency) with its level.",
            "The equalizer modes the app names, and a custom equalizer on the bands the earbuds report.",
            "Touch controls for each side (single, double, triple, long press and slide) and the modes a long press cycles through.",
            "Spatial audio with head tracking, two devices at once, in-ear detection, voice detection, low latency, adaptive sound and volume.",
            "Find my earbuds (after a warning) and the ear tip fit test.",
        ],
        notes="Xiaomi support is read from the Xiaomi Earbuds app. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="tozo", page="tozo", name="TOZO", app="TOZO Tech",
        title="Open-source TOZO Tech alternative",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls TOZO earbuds and headphones without the TOZO Tech app: no account, no internet access.",
        does=[
            "Battery of each earbud and the noise control (off, noise cancelling, transparency, adaptive, wind, leisure and custom pattern with its level), with the modes of the product's own list.",
            "The ten-band equalizer with the app's 32 presets, the senior parametric curve and Airoha's equalizer coefficients where the product has them.",
            "Every touch gesture of both earbuds with the actions the product's version of the app allows.",
            "Game mode, wear detection, two devices at once, LDAC, voice wake-up, spatial sound with head tracking and its calibration, volume balance, the start-up mode and the nod and shake call switch.",
        ],
        notes="TOZO support is read from the TOZO Tech app (5.5.2), for the 189 earbuds on its unified Bluetooth LE protocol. The speakers, the smart charging case's screen, the products on the app's Airoha serial and JuXin stacks, the ear fit test and the voice assistants (they need TOZO's servers) are not built; firmware update, factory reset and power off are never sent. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="walkers", page="walkers", name="Walker's", app="Walker's Link",
        title="Open-source Walker's Link alternative",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls Walker's electronic earmuffs and earbuds without the Walker's Link app: no account, no internet access.",
        does=[
            "Battery, the ambient volume and, on the models that have it, the balance between the left and right ear.",
            "Listening Mode (Universal, Clear Voice, HF Boost, Power Boost) and Auto Off.",
            "On the Disrupter: Listening Focus, Max Protection or Life Style with noise cancelling, and a ten-band equalizer with preamp.",
            "On the walkie-talkie muffs: main, sub and priority channel, VOX sensitivity and saved channel presets. The radio itself is not touched.",
        ],
        notes="Walker's support is read from the Walker's Link app (6.0.4): the Razor, Firemax BT, Recon BT and XCel muffs, the walkie-talkie muffs, the Silencer BT, Silencer BT 2.0, Razor XV 3.0, ATACS, Raptor, Restrictor BT, Disrupter and Suppressor earbuds. The Shotsync wristband, the Bullseye cameras and the walkie-talkie radio are not covered, and firmware update and restore defaults are never sent. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="epos", page="epos", name="EPOS", app="EPOS Connect",
        title="Open-source EPOS Connect alternative",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls EPOS headsets and earbuds without the EPOS Connect app: no account, no internet access.",
        does=[
            "Battery and charging, noise cancelling, TalkThrough and their levels, on the models that have them.",
            "Sound presets, the Director preset's boost, spatial, reverb and loudness settings, sidetone, call enhancement, the audio limiter and media mode.",
            "Call and wear settings, voice prompts and their language, busylight, smart pause, two devices at once and auto power off.",
        ],
        notes="EPOS support is read from the EPOS Connect app (2.5.0): the ADAPT, IMPACT and MB 660 headsets, the ADAPT E1 earbuds and the C20 and C50. Speakerphones are not covered, and factory reset, pairing list changes and firmware update are never sent. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="honor", page="honor", name="HONOR", app="HONOR AI Space",
        title="Open-source HONOR AI Space alternative",
        lead="PairFree is a free, open-source Android, Windows and Linux app that controls HONOR earbuds and headphones without HONOR AI Space: no account, no internet access.",
        does=[
            "Battery for each earbud and the case, noise cancelling with its strength and the awareness mode.",
            "The earbuds' own sounds, tap, pinch, hold and swipe controls, and the switches such as game mode, spatial audio, wear detection and voice wake-up.",
            "Two devices at once with the paired devices, find my earbuds, the ear tip fit test, and on the CuBuds, music and wallpapers for the case.",
        ],
        notes="HONOR support is read from the HONOR AI Space app (10.63.11.300) and the product files its own content network serves, for 91 earbuds and headphones; speakers are not covered. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="boat", page="boat", name="boAt", app="boAt Hearables",
        title="Open-source boAt Hearables alternative",
        lead="PairFree is a free, open-source Android and Windows app that controls boAt earbuds and headphones without the boAt Hearables app: no account, no internet access.",
        does=[
            "Battery for each earbud and the case, firmware, noise cancelling and ambient sound with the profiles or strength a model has.",
            "The equalizer with boAt's presets and your own curve, and tap, hold and swipe controls.",
            "Beast Mode, in-ear detection, two devices at once, spatial audio, Dolby, head tracking and Mimi's switch, where the model has them.",
        ],
        notes="boAt support is read from the boAt Hearables app. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="goboult", page="goboult", name="GOBOULT", app="Goboult Amp",
        title="Open-source Goboult Amp alternative",
        lead="PairFree is a free, open-source Android and Windows app that controls GOBOULT earbuds and headphones without the Goboult Amp app: no account, no internet access.",
        does=[
            "Battery for each earbud and the case, and the firmware version",
            "Noise cancelling, transparency and their strength, where the earbuds have them",
            "The equalizer with the app's presets and your own curve, and bass, vocal and treble quick tune",
            "Buttons, in-ear detection, game mode, the indicator light and finding an earbud by sound",
        ],
        notes="GOBOULT support is read from the Goboult Amp app. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="technics", page="technics", name="Technics", app="Technics Audio Connect",
        title="Open-source Technics Audio Connect alternative",
        lead="PairFree is a free, open-source Android and Windows app that controls Technics earbuds and headphones without the Technics Audio Connect app: no account, no internet access.",
        does=[
            "Battery for each earbud and the case, firmware, noise cancelling and ambient sound with their levels, adaptive noise cancelling and the cancelling optimization.",
            "The equalizer with the app's presets, your own curve and saving it to a custom slot, with five or eight bands by model.",
            "Touch and button assignments, wearing detection, multipoint, LDAC, LE Audio, spatial audio, voice guidance, the ear tip fit test and Auracast, where the model has them.",
        ],
        notes="Technics support is read from the Technics Audio Connect app (5.0.1), for the nine earbuds and headphones it drives. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="hoco", page="hoco", name="HOCO", app="hoco.music",
        title="Open-source hoco.music alternative",
        lead="PairFree is a free, open-source Android and Windows app that controls HOCO earbuds and headphones without the hoco.music app: no account, no internet access.",
        does=[
            "Battery for each earbud and the case, and the firmware version",
            "Noise mode, where the earbuds have it",
            "The equalizer with four presets and your own curve",
            "Buttons with their labels, finding an earbud, renaming, wear detection, and on the sleep models the sleep mode, its timer and whether a sound is playing",
        ],
        notes="HOCO support is read from the hoco.music app. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="lenovo", page="lenovo", name="Lenovo", app="Smart Wearable+ or Smart Wearable",
        title="Open-source Smart Wearable+ or Smart Wearable alternative",
        lead="PairFree is a free, open-source Android and Windows app that controls Lenovo earbuds and headphones without the Smart Wearable+ or Smart Wearable app: no account, no internet access.",
        does=[
            "Battery for each earbud and the case, firmware, equalizer presets and your own curve, and finding an earbud by sound, on the Lenovo PS-1551B.",
            "Battery, firmware, the equalizer, field effect, auto power off, prompt language, low latency, handset gain and microphone gain, favourite lists and button assignments, on Lenovo G40, LEGION GH500, S40, S20 and QD700.",
            "No account and no server: every setting is read from and written to the earbuds themselves over Bluetooth.",
        ],
        notes="Lenovo support is read from the Smart Wearable+ and Smart Wearable apps. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="shokz", page="shokz", name="Shokz", app="Shokz",
        title="Open-source Shokz alternative",
        lead="PairFree is a free, open-source Android and Windows app that controls Shokz earbuds and headphones without the Shokz app: no account, no internet access.",
        does=[
            "Battery for each earbud and the case, firmware, a two-device switch and pairing mode, and the equalizer with the app's presets and your own curve.",
            "Noise reduction, head tracking, Dolby, prompts, auto power-off, push-to-talk app compatibility, the metronome and renaming the earbuds, where the model has them.",
            "Buttons and gestures, press and touch sensitivity, and OpenSwim's swim key shortcuts, where the model has them.",
        ],
        notes="Shokz support is read from the Shokz app. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="philips", page="philips", name="Philips", app="Philips Headphones",
        title="Open-source Philips Headphones alternative",
        lead="PairFree is a free, open-source Android and Windows app that controls Philips earbuds and headphones without the Philips Headphones app: no account, no internet access.",
        does=[
            "Battery for each earbud and the case (or one reading on headphones), firmware and chipset, noise control (off, high, low, adaptive, wind, Awareness) and a six-band equalizer on the models whose chip is not Airoha's.",
            "Touch lock, side tone, low latency mode, multipoint, LDAC, dynamic bass, spatial audio, the bone-conduction microphone, automatic ear detection, auto power off and the voice assistant switch, where the model has them.",
            "No account and no server: every setting is read from and written to the earbuds themselves over Bluetooth.",
        ],
        notes="Philips support is read from the Philips Headphones app. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="ugreen", page="ugreen", name="UGREEN", app="UGREEN",
        title="Open-source UGREEN alternative",
        lead="PairFree is a free, open-source Android and Windows app that controls UGREEN earbuds and headphones without the UGREEN app: no account, no internet access.",
        does=[
            "Batteries, firmware, noise cancelling with depth and a custom level, and transparency",
            "Game mode, wind noise reduction, spatial audio and dual device connection",
            "High-resolution audio, audio sharing with up to two phones, and wear detection",
            "13 named EQ presets, touch and physical key gestures, voice prompts, AI switches and reminders",
        ],
        notes="UGREEN support is read from the UGREEN app's own bundled protocol schema. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="edifier", page="edifier", name="Edifier", app="Edifier Connect",
        title="Open-source Edifier Connect alternative",
        lead="PairFree is a free, open-source Android and Windows app that controls Edifier earbuds and headphones without the Edifier Connect app: no account, no internet access.",
        does=[
            "Battery for a true wireless pair or a single headphone, the Bluetooth name and address, LDAC and LHDC, hearing protection and play/pause when worn.",
            "Voice prompts, wind noise reduction, two-device connection, powering off with no audio, the status light, and an auto power-off timer you can read and cancel, where the model has them.",
            "Powering off and disconnecting, each behind an on-screen confirmation.",
        ],
        notes="Edifier support is read from the Edifier Connect app. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="vivo", page="vivo", name="Vivo", app="vivo TWS",
        title="Open-source vivo TWS alternative",
        lead="PairFree is a free, open-source Android and Windows app that controls Vivo earbuds and headphones without the vivo TWS app: no account, no internet access.",
        does=[
            "Noise control mode (off, cancelling, transparency, adaptive) and its cancelling depth, and single-earbud noise cancelling, where the model has them.",
            "Hearing protection, low latency gaming mode, wear detection, drop alert, automatic left/right detection, adaptive volume and wind noise reduction.",
            "Conversation awareness, speech detection, quick voice assistant wake and spatial audio, where the model has them.",
        ],
        notes="Vivo support is read from the vivo TWS app. It has not been tried with PairFree on any product yet.",
    ),
    dict(
        slug="denon", page="denon", name="Denon", app="Denon Headphones",
        title="Open-source Denon Headphones alternative",
        lead="PairFree is a free, open-source app for Android, Windows and Linux. It supports listening profiles, noise control and touch assignments on Denon PerL and PerL Pro, plus settings on the AH-C500W and AH-C840NCW.",
        does=[
            "PerL and PerL Pro: check firmware, battery levels, the primary earbud and the connection between the earbuds.",
            "On either PerL model, enter your externally provisioned device key on the Sound tab to switch saved profiles, compare Personalised and Neutral, adjust Immersion and output gain, choose noise control and assign gestures. You can also set ear detection and voice prompt volume. PairFree works offline and forgets the key on disconnect.",
            "PerL Pro adds spatial audio, Multi-point and Music Takeover. Firmware 450203 or later also supports the five-band equaliser for the active listening profile.",
            "AH-C500W and AH-C840NCW: check the codec, tap assignments and saved equaliser gains, set auto-pause, and switch touch controls, the equaliser, Multi-point, Music Takeover and LE Audio on or off where supported.",
            "On the AH models, change noise control when the earbuds report it, enter discoverable mode or rename the pair.",
        ],
        notes="We verified profile and Personalised mode changes, an equaliser gain edit and restoration on PerL Pro firmware 450215 over Windows Bluetooth. The standard PerL and AH models still need hardware testing.",
    ),
]

QUESTIONS = [
    (
        "Is there an open-source app for my earbuds?",
        "Yes, for the brands above. PairFree is one open-source app (GPL-3.0) that talks directly to the earbuds over Bluetooth, "
        "so one app can replace the Soundcore, Bose Music, JBL Headphones, Sony Sound Connect, Galaxy Wearable, Nothing X, PeatsAudio, "
        "QCY, 1MORE, EarFun, Melomania, Sennheiser Smart Control, Jabra Sound+, Skullcandy, HUAWEI AI Life, HONOR AI Space and HeyMelody, beyerdynamic and MIY apps, on Android, on Windows and on Linux.",
    ),
    (
        "Does it work without an account or internet?",
        "Yes. The app does not have the internet permission, so it cannot go online, and there is nothing to sign up for. "
        "Nothing leaves your phone unless you share a device report or an equalizer profile yourself.",
    ),
    (
        "Does it work with every model of a brand?",
        "It lists every model its sources describe, and each model shows only the settings it has. Most models have not been tried "
        "on real earbuds yet: their support comes from the brands' own apps and from other open-source projects. Each brand's page "
        "says which models have been tried, and a device report from your own earbuds helps the next person.",
    ),
    (
        "Can I use PairFree and the brand's own app together?",
        "Not at the same time: only one app can hold the control connection to a pair of earbuds. Close the brand's own app first.",
    ),
    (
        "Is there a Windows or Linux app for my earbuds?",
        "Almost none of these brands makes one, and PairFree for Windows and Linux fills the gap: noise cancelling, the equalizer, "
        "touch controls and the rest, from a window with a tray icon. The Windows program needs Windows 10 (1809) or 11, 64-bit. The Linux "
        "program needs GTK 4 and BlueZ. Every brand is there except AirPods and the Beats on Apple's chips, which neither system gives "
        "programs a way to reach; on Linux, the models that need a Bluetooth LE scan, the second try of a JBL, Sennheiser or Baseus model that falls back to LE, and Bose over USB-C are not there yet.",
    ),
    (
        "Which phones and PCs does it need?",
        "Android 12 or later, Windows 10 (version 1809) or 11, or a Linux desktop with GTK 4 and BlueZ. AirPods need Android 17, or one of the few phones on Android 16 that already open their settings channel.",
    ),
    (
        "Where do I get it?",
        "The Android app is on F-Droid and on the GitHub releases page (the same APK, signed with the same key). The Windows program, PairFree.exe, "
        "and the Linux tarball, PairFree-<version>-linux-x86_64.tar.gz, are on the GitHub releases page.",
    ),
]

NOT_AFFILIATED = (
    "PairFree is an independent project. It is not affiliated with or endorsed by SOUNDPEATS, Anker, Samsung, Sony, Bose, "
    "Harman (JBL), Apple, Nothing, Google, QCY, 1MORE, EarFun, Cambridge Audio, Sennheiser, Jabra, Skullcandy, Huawei, Honor, OnePlus or OPPO; the names are used to say which earbuds it works with."
)


def summary():
    """{page: (models, tried)} from the README's generated brand table."""
    text = (ROOT / "README.md").read_text(encoding="utf-8")
    rows = {}
    for m in re.finditer(r"^\| \[[^\]]+\]\(docs/devices/([\w]+)\.md\) \| (\d+) \| (.+?) \|$", text, re.M):
        rows[m.group(1)] = (int(m.group(2)), m.group(3).strip())
    return rows


def features_table(page):
    """The brand's table from its device page (what works on each model), with its links made absolute for the site."""
    text = (ROOT / "docs" / "devices" / f"{page}.md").read_text(encoding="utf-8").replace("\r\n", "\n")
    m = re.search(r"<!-- \S+-table:start[^>]*-->\n(.*?)<!-- \S+-table:end", text, re.S)
    table = re.sub(r'href="(?:\.\./)+', f'href="{REPO}/blob/main/', m.group(1).strip())
    return f'<div style="overflow-x:auto">\n{table}\n</div>'


def shots(*names):
    imgs = " ".join(f'<img src="{SITE}/screenshots/{n}.png" width="{w}" alt="{alt}">' for n, w, alt in names)
    return f"<p>{imgs}</p>"


WINDOWS_BLURB = (
    "Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program "
    "(no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. "
    "It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings."
)

WINDOWS_NOT_APPLE = "AirPods and the Beats on Apple's chips are not on Windows: Windows gives programs no way to open their settings channel."

LINUX_BLURB = (
    "PairFree for Linux is the same program, drawn with GTK 4 and a system-tray icon. It needs GTK 4 and BlueZ, with the earbuds "
    "paired in the system's Bluetooth settings. The few models it cannot open yet are listed in [docs/LINUX.md]"
    f"({REPO}/blob/main/docs/LINUX.md)."
)

LINUX_NOT_APPLE = "AirPods and the Beats on Apple's chips are not on Linux either: PairFree has no Linux implementation of their settings channel."
LINUX_BOSE_USB = "Bose over USB-C is Windows-only."
LINUX_QCY = "QCY earbuds cannot be opened on Linux yet: their protocol needs a Bluetooth LE scan that the Linux build does not do."
LINUX_SKULLCANDY = "Skullcandy's Qualcomm models cannot be opened on Linux yet: they need a Bluetooth LE scan that the Linux build does not do."
LINUX_LE_FALLBACK = "A JBL, Sennheiser or Baseus model whose first attempt fails and falls back to Bluetooth LE cannot be opened on Linux yet."


def url(slug):
    return f"{SITE}/open-source-{slug}-app/"


def brand_page(b, models, tried):
    status = (
        f"Models that have been tried on real earbuds: {tried}." if tried not in ("—", "") else
        "No model of this brand has been tried on real earbuds with PairFree yet; support comes from the brand's own app and reports."
    )
    bullets = "\n".join(f"- {x}" for x in b["does"])
    close = (
        f"PairFree does not need {b['app']} to run, but only one app can hold the control connection to the earbuds at a time, "
        f"so close {b['app']} first.\n\n" if b.get("close", True) else ""
    )
    other = "\n".join(f"- [{o['name']}]({url(o['slug'])})" for o in BRANDS if o is not b)
    windows = WINDOWS_BLURB + (" " + WINDOWS_NOT_APPLE if b["slug"] == "airpods-beats" else f" {b['name']} is covered.")
    linux = LINUX_BLURB + {
        "airpods-beats": " " + LINUX_NOT_APPLE,
        "bose": " " + LINUX_BOSE_USB,
        "qcy": " " + LINUX_QCY,
        "skullcandy": " " + LINUX_SKULLCANDY,
        "jbl": " " + LINUX_LE_FALLBACK,
        "sennheiser": " " + LINUX_LE_FALLBACK,
        "baseus": " " + LINUX_LE_FALLBACK,
    }.get(b["slug"], "")
    pics = shots(("android-home", 250, "PairFree on Android: Home"), ("android-sound", 250, "PairFree on Android: Sound"),
                 ("windows-home", 420, "PairFree on Windows: Home"))
    table = features_table(b["page"])
    return f"""---
layout: page
title: "{b['title']}"
description: "{b['lead']}"
permalink: /open-source-{b['slug']}-app/
---

{b['lead']}

{close}## What you can control

Each model shows only the settings it has:

{bullets}

## On Windows and Linux too

{windows}

{linux}

{pics}

## {b['name']} models

PairFree knows {models} {b['name']} models. {status}

{b['notes']}

If your model is not marked as tried, a device report from you adds it: see [how to help]({REPO}#help-add-your-model).

## What works on each {b['name']} model

{table}

The same list is on [GitHub]({REPO}/blob/main/docs/devices/{b['page']}.md).

## Why use PairFree

- **No account and no internet.** The app has no internet permission, so it cannot go online.
- **One app for several brands.** The same screens for every brand, instead of one app per pair of earbuds.
- **Open source.** GPL-3.0; the protocol is documented in the repository with tests, so anyone can check what the app sends to the earbuds.
- **Small and quick:** about 8 MB on Android and 26 MB on Windows and Linux, and reproducible: the published APK can be rebuilt from the source.
- **On Windows and Linux as well as Android,** where most of these brands have no app at all.

## Get PairFree

On Android, PairFree is on [F-Droid](https://f-droid.org/packages/io.github.omegadestroyer.pairfree/) and on the [GitHub releases page]({REPO}/releases/latest); it needs Android 12 or later. On Windows 10 or 11, download `PairFree.exe` from the same releases page and run it. On Linux, download `PairFree-<version>-linux-x86_64.tar.gz` from the releases page, unpack it and run `./install.sh` or `./PairFree`.

## Other brands

PairFree controls earbuds of other brands too:

{other}

---

{NOT_AFFILIATED}
"""


def home(rows):
    brands = "\n".join(
        f"- [{b['title']}]({url(b['slug'])}): {rows.get(b['page'], (0, ''))[0]} {b['name']} models" for b in BRANDS
    )
    total = sum(v[0] for v in rows.values())
    faq = "\n\n".join(f"### {q}\n\n{a}" for q, a in QUESTIONS)
    return f"""---
layout: page
title: "PairFree: open-source earbud app for Android, Windows and Linux"
description: "A free, open-source app for Android, Windows and Linux that controls earbuds and headphones of many brands: Soundcore, Bose, JBL, Sony, Galaxy Buds, AirPods, Nothing, Pixel Buds, SOUNDPEATS, QCY, Jabra, Sennheiser, Skullcandy and more. No account, no internet."
permalink: /
---

PairFree is a free, open-source app for **Android, Windows and Linux** that replaces the brand-specific apps for wireless earbuds and headphones with one light, fast one. It talks to your earbuds directly over Bluetooth to set noise cancelling, the equalizer, touch controls and more. It has no account, no internet access and no ads.

## Now on Windows and Linux

{WINDOWS_BLURB} {WINDOWS_NOT_APPLE}

{shots(("windows-home", 420, "PairFree on Windows: Home"), ("windows-sound", 420, "PairFree on Windows: Sound"))}

## On Linux

{LINUX_BLURB} {LINUX_NOT_APPLE}

## On Android

{shots(("android-home", 250, "PairFree on Android: Home"), ("android-sound", 250, "PairFree on Android: Sound"), ("widget", 400, "The home screen widget"), ("notification", 400, "The status notification"))}

The screens, the device drawings and the widget follow the look you choose:

{shots(("look-studio-light", 250, "The Studio Light look"), ("look-material-you", 250, "The Material You look"), ("look-sketchbook", 250, "The Sketchbook look"))}

It covers {total} models from {len(BRANDS)} brands. Pick yours:

{brands}

## What it controls

Each model shows only what it has: the battery of each earbud and the case, noise control (off, noise cancelling, transparency, adaptive) with its scenes and levels, the equalizer with the brand's presets and your own curves, touch controls, game mode, LDAC and LE Audio, two devices at once, the ear tip fit test, find my earbuds, a home screen widget and a status notification, and the settings only one brand has.

## Why PairFree

- **No account, no internet.** The Android app does not have the internet permission, so it cannot go online.
- **One app to replace a drawer full of them.** Every brand gets the same screens.
- **Open source** (GPL-3.0), with every protocol documented in the repository and tested.
- **Reproducible builds:** the published APK can be rebuilt from the source and checked byte for byte.
- **Grows with its users:** a device report from your earbuds adds your model for everyone ([how to help]({REPO}#help-add-your-model); the people who have are thanked in [CONTRIBUTORS.md]({REPO}/blob/main/CONTRIBUTORS.md)).

## Get PairFree

On Android, PairFree is on [F-Droid](https://f-droid.org/packages/io.github.omegadestroyer.pairfree/) and on the [GitHub releases page]({REPO}/releases/latest). On Windows 10 or 11, download `PairFree.exe` from the same page and run it. On Linux, download `PairFree-<version>-linux-x86_64.tar.gz`, unpack it and run `./install.sh` or `./PairFree`. The source is at [github.com/Omega-Destroyer/PairFree]({REPO}).

## Questions

{faq}

---

{NOT_AFFILIATED}
"""


SITE_LINKS = re.compile(r"(<!-- site-links:start[^\n]*-->\n)(.*?)(<!-- site-links:end -->)", re.S)


def readme(rows):
    """The README with the list of the brands' web pages filled in between its markers (other text is left as it is)."""
    text = (ROOT / "README.md").read_text(encoding="utf-8").replace("\r\n", "\n")
    links = "\n".join(f"- [{b['title']}]({url(b['slug'])})" for b in BRANDS)
    block = f"Each brand also has a page on the [web site]({SITE}/):\n\n{links}\n"
    return SITE_LINKS.sub(lambda m: m.group(1) + block + m.group(3), text, count=1)


def build():
    rows = summary()
    pages = {"docs/index.md": home(rows), "README.md": readme(rows)}
    for b in BRANDS:
        models, tried = rows[b["page"]]
        pages[f"docs/apps/{b['slug']}.md"] = brand_page(b, models, tried)
    return pages


if __name__ == "__main__":
    for rel, text in build().items():
        path = ROOT / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        # The README keeps the line endings it has.
        newline = "\r\n" if rel == "README.md" and b"\r\n" in path.read_bytes() else "\n"
        path.write_text(text, encoding="utf-8", newline=newline)
    print(f"{len(build())} files written (docs/ and the README's brand links)")
