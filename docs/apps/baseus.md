---
layout: page
title: "Open-source Baseus app alternative"
description: "PairFree is a free, open-source app for adjusting supported Baseus audio devices over Bluetooth on Android, Windows and Linux, without an account."
permalink: /open-source-baseus-app/
---

PairFree is a free, open-source app for adjusting supported Baseus audio devices over Bluetooth on Android, Windows and Linux, without an account.

PairFree does not need the Baseus app to run, but only one app can hold the control connection to the earbuds at a time, so close the Baseus app first.

## What you can control

Each model shows only the settings it has:

- Battery, noise modes and cancellation strength.
- Eight-band custom EQ, presets, spatial audio and bass boost.
- Button assignments, sleep mode, volume limit and connection settings.

## On Windows and Linux too

Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program (no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings. Baseus is covered.

PairFree for Linux is the same program, drawn with GTK 4 and a system-tray icon. It needs GTK 4 and BlueZ, with the earbuds paired in the system's Bluetooth settings. The few models it cannot open yet are listed in [docs/LINUX.md](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/LINUX.md). A JBL, Sennheiser or Baseus model whose first attempt fails and falls back to Bluetooth LE cannot be opened on Linux yet.

<p><img src="https://omega-destroyer.github.io/PairFree/screenshots/android-home.png" width="250" alt="PairFree on Android: Home"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/android-sound.png" width="250" alt="PairFree on Android: Sound"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/windows-home.png" width="420" alt="PairFree on Windows: Home"></p>

## Baseus models

PairFree knows 140 Baseus models. Models that have been tried on real earbuds: Baseus Bass BC1.

Baseus coverage comes from the Android 2.18.0 app and public configuration. A Bass BC1 owner verified low latency, notification buttons, bass boost and spatial modes on firmware 3.0.15. That version now uses the reported mapping without calibration. Bowie MH1 and Bowie MC2 NC have virtual test results.

If your model is not marked as tried, a device report from you adds it: see [how to help](https://github.com/Omega-Destroyer/PairFree#help-add-your-model).

## What works on each Baseus model

<div style="overflow-x:auto">
| Model | Transport | Controls | Verification |
|---|---|---|---|
| AeQur 30 Air | BA/AA over GATT | Battery and firmware, custom EQ, presets, lighting effects | App-derived |
| AeQur DS10 | BA/AA over GATT | Battery and firmware, custom EQ, presets, lighting effects | App-derived |
| AeQur G10 | BA/AA over GATT | Battery and firmware, spatial modes, custom EQ, presets, button assignments, lighting effects | App-derived |
| AeQur GH02 | BA/AA over GATT | Battery and firmware, spatial modes, custom EQ, presets, lighting effects | App-derived |
| AeQur N10 | BA/AA over GATT | Battery and firmware, desktop mode, spatial modes, custom EQ, presets, lighting effects | App-derived |
| AeQur VO20 | BA/AA over GATT | Battery and firmware, custom EQ, presets, lighting effects | App-derived |
| AirGo 1 Ring | BA/AA over GATT | Battery and firmware, spatial modes, custom EQ, presets, button assignments | App-derived |
| AirGo AG20 | BA/AA over GATT | Battery and firmware, custom EQ, presets, button assignments | App-derived |
| AirGo AS01 | BA/AA over GATT | Battery and firmware, custom EQ, presets, button assignments | App-derived |
| AirNora 2 | BA/AA over GATT | Battery and firmware, noise modes, wear detection, spatial modes, custom EQ, presets, button assignments | App-derived |
| AirNora 3 | BA/AA over GATT | Battery and firmware, spatial modes, custom EQ, presets, button assignments | App-derived |
| Baseus AirNora | BA/AA over GATT | Battery and firmware | App-derived |
| Baseus AS01 | BA/AA over RFCOMM | Battery and firmware, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus AS01 Air | 78 9C over RFCOMM | Battery and firmware, spatial modes, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Bass 1+ | BA/AA over RFCOMM | Battery and firmware, custom EQ, presets, button assignments | App-derived |
| Baseus Bass BC1 | BA/AA over RFCOMM | Battery and firmware, multipoint and saved devices, custom EQ, presets, button assignments, find earbuds, low latency, spatial modes and bass boost (automatic on 3.0.15) | Tried on hardware |
| Baseus Bass BC1 Lite | 78 9C over RFCOMM | Battery and firmware, spatial modes, multipoint and saved devices, custom EQ, presets, button assignments | App-derived |
| Baseus Bass BC1 星光版 | 78 9C over RFCOMM | Battery and firmware, spatial modes, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Bass BC2 | 78 9C over RFCOMM | Battery and firmware, spatial modes, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Bass BC2s | 78 9C over RFCOMM | Battery and firmware, spatial modes, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Bass BD1 | BA/AA over RFCOMM | Battery and firmware, custom EQ, presets, button assignments | App-derived |
| Baseus Bass BF1 | BA/AA over RFCOMM | Battery and firmware, spatial modes, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Bass BF1 Lite | 78 9C over RFCOMM | Battery and firmware, spatial modes, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Bass BH1 | BA/AA over RFCOMM | Battery and firmware, spatial modes, sleep switch, volume limit, multipoint and saved devices, custom EQ, presets, button assignments | App-derived |
| Baseus Bass BH1 Air | BA/AA over RFCOMM | Battery and firmware, spatial modes, noise modes, low latency, multipoint and saved devices, custom EQ, presets, button assignments | App-derived |
| Baseus Bass BH1 Lite | BA/AA over RFCOMM | Battery and firmware, spatial modes, sleep switch, volume limit, multipoint and saved devices, custom EQ, presets, button assignments | App-derived |
| Baseus Bass BH1 NC | BA/AA over RFCOMM | Battery and firmware, spatial modes, noise modes, low latency, sleep switch, volume limit, multipoint and saved devices, custom EQ, presets, button assignments | App-derived |
| Baseus Bass BP1 NC | 78 9C over RFCOMM | Battery and firmware, spatial modes, noise modes, low latency, sleep switch, custom EQ, button assignments | App-derived |
| Baseus Bass BP1 Pro | BA/AA over RFCOMM | Battery and firmware, spatial modes, noise modes, low latency, multipoint and saved devices, custom EQ, presets, button assignments, dynamic sound | App-derived |
| Baseus Bass BP1 Ultra | 78 9C over RFCOMM | Battery and firmware, spatial modes, noise modes, low latency, sleep switch, volume limit, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Bass BS1 | BA/AA over RFCOMM | Battery and firmware, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Bass BS1 Lite | BA/AA over RFCOMM | Battery and firmware, custom EQ, button assignments | App-derived |
| Baseus Bass BS1 NC | BA/AA over RFCOMM | Battery and firmware, spatial modes, noise modes, low latency, multipoint and saved devices, custom EQ, presets, button assignments | App-derived |
| Baseus Bass BS2 Lite | BA/AA over RFCOMM | Battery and firmware, multipoint and saved devices, custom EQ, presets, button assignments | App-derived |
| Baseus Bass BS2 NC | 78 9C over RFCOMM | Battery and firmware, spatial modes, noise modes, low latency, sleep switch, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Bass E19s | BA/AA over RFCOMM | Battery and firmware, multipoint and saved devices, custom EQ, presets, button assignments | App-derived |
| Baseus Bass EH10 NC | BA/AA over RFCOMM | Battery and firmware, spatial modes, noise modes, low latency, sleep switch, volume limit, multipoint and saved devices, custom EQ, presets, button assignments | App-derived |
| Baseus Bass EP10 NC | 78 9C over RFCOMM | Battery and firmware, spatial modes, noise modes, low latency, sleep switch, custom EQ, button assignments | App-derived |
| Baseus Bass EP10 Pro | BA/AA over RFCOMM | Battery and firmware, spatial modes, noise modes, low latency, multipoint and saved devices, custom EQ, presets, button assignments, dynamic sound | App-derived |
| Baseus Bass EP10 Ultra | 78 9C over RFCOMM | Battery and firmware, spatial modes, noise modes, low latency, sleep switch, volume limit, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Bass GH03 | 78 9C over RFCOMM | Battery and firmware, spatial modes, low latency, bass boost, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Bass TWS 1 | BA/AA over RFCOMM | Battery and firmware, multipoint and saved devices, custom EQ, presets, button assignments | App-derived |
| Baseus Bass W04 | 78 9C over RFCOMM | Battery and firmware, spatial modes, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Bass WM01s | 78 9C over RFCOMM | Battery and firmware, spatial modes, low latency, sleep switch, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Bass WM02s | 78 9C over RFCOMM | Battery and firmware, spatial modes, low latency, sleep switch, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus BH1 NC Lite | 78 9C over RFCOMM | Battery and firmware, spatial modes, noise modes, low latency, sleep switch, volume limit, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Bowie E3 2025 | BA/AA over RFCOMM | Battery and firmware, custom EQ, presets, button assignments | App-derived |
| Baseus Bowie M3s | BA/AA over RFCOMM | Battery and firmware, spatial modes, noise modes, low latency, multipoint and saved devices, custom EQ, button assignments, dynamic sound | App-derived |
| Baseus Bowie M4s | 78 9C over RFCOMM | Battery and firmware, spatial modes, noise modes, low latency, sleep switch, volume limit, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Bowie MA10s | BA/AA over RFCOMM | Battery and firmware, noise modes, low latency, spatial modes, custom EQ, presets, button assignments | App-derived |
| Baseus Bowie MC1 | BA/AA over RFCOMM | Battery and firmware, custom EQ, presets, button assignments | App-derived |
| Baseus Bowie MC1 Pro | BA/AA over RFCOMM | Battery and firmware, multipoint and saved devices, custom EQ, presets, button assignments | App-derived |
| Baseus Bowie MC2 | 78 9C over RFCOMM | Battery and firmware, spatial modes, low latency, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Bowie MC2 Air | BA/AA over RFCOMM | Battery and firmware, spatial modes, low latency, multipoint and saved devices, custom EQ, presets, button assignments | App-derived |
| Baseus Bowie MC2 NC | 78 9C over RFCOMM | Battery and firmware, spatial modes, noise modes and ANC scenes, low latency, multipoint and saved devices, custom EQ, button assignments | Tested virtually |
| Baseus Bowie MC2 S | BA/AA over RFCOMM | Battery and firmware, spatial modes, low latency, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Bowie MC2 S 先锋版 | BA/AA over RFCOMM | Battery and firmware, spatial modes, low latency, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Bowie MF1 | BA/AA over RFCOMM | Battery and firmware, spatial modes, custom EQ, presets, button assignments | App-derived |
| Baseus Bowie MH1 | BA/AA over RFCOMM | Battery, firmware, noise control and scenes, wind reduction, seven presets, eight-band EQ, spatial audio, bass boost, button assignments, low latency, LDAC, multipoint, volume limit, sleep mode | Tested virtually |
| Baseus Bowie MP1 | 78 9C over RFCOMM | Battery and firmware, spatial modes, noise modes, low latency, multipoint and saved devices, custom EQ, presets, button assignments | App-derived |
| Baseus Bowie MS1 | 78 9C over RFCOMM | Battery and firmware, spatial modes, noise modes, low latency, sleep switch, volume limit, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus BowieE2 | BA/AA over GATT | Battery and firmware, button assignments | App-derived |
| Baseus BowieE3 | BA/AA over GATT | Battery and firmware, button assignments | App-derived |
| Baseus BowieE8 | BA/AA over GATT | Battery and firmware, wear detection, button assignments | App-derived |
| Baseus E9 | BA/AA over GATT | Battery and firmware, wear detection, custom EQ, presets, button assignments | App-derived |
| Baseus EH10 NC Lite | 78 9C over RFCOMM | Battery and firmware, spatial modes, noise modes, low latency, sleep switch, volume limit, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Eli 15i Fit | BA/AA over RFCOMM | Battery and firmware, spatial modes, custom EQ, presets, button assignments | App-derived |
| Baseus Eli Sport 1 | BA/AA over GATT | Battery and firmware, custom EQ, button assignments | Service discovery required |
| Baseus Eli Sport2 | BA/AA over RFCOMM | Battery and firmware, spatial modes, multipoint and saved devices, custom EQ, presets, button assignments | App-derived |
| Baseus EX | BA/AA over GATT | Battery and firmware, wear detection, custom EQ, presets, button assignments | Service discovery required |
| Baseus Inspire XC1 | 78 9C over RFCOMM | Battery and firmware, spatial modes, low latency, LDAC, enhanced battery life, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Inspire XH1 | 78 9C over RFCOMM | Battery and firmware, spatial modes, noise modes, low latency, sleep switch, volume limit, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus Inspire XP1 | 78 9C over RFCOMM | Battery and firmware, spatial modes, noise modes and ANC scenes, low latency, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus NoraClip Air | BA/AA over RFCOMM | Battery and firmware, spatial modes, low latency, multipoint and saved devices, custom EQ, button assignments | App-derived |
| Baseus P1 | BA/AA over GATT | Battery and firmware, custom EQ, presets | App-derived |
| Baseus P1 Lite | BA/AA over GATT | Battery and firmware, custom EQ, presets | App-derived |
| Baseus P1x | BA/AA over GATT | Battery and firmware, custom EQ, presets | App-derived |
| Baseus Sleep SK1 | 55 AA over RFCOMM | Battery, alarm schedules and ringtone preview, sleep volume mode, auto power-off, EQ presets, Android sleep audio timer | Tested virtually |
| Baseus Storm 1 | BA/AA over GATT | Battery and firmware, noise modes and ANC scenes, wear detection, presets, button assignments | App-derived |
| Baseus Storm 3 | BA/AA over GATT | Battery and firmware, noise modes and ANC scenes, wear detection, custom EQ, presets, button assignments | App-derived |
| Baseus W04 Pro | BA/AA over GATT | Battery and firmware, button assignments | App-derived |
| Baseus W04+Pro | BA/AA over GATT | Battery and firmware, wear detection, button assignments | App-derived |
| Baseus W05Lite | BA/AA over GATT | Battery and firmware, button assignments | App-derived |
| Baseus WM02 | BA/AA over GATT | Battery and firmware, button assignments | App-derived |
| Baseus WM02+ | BA/AA over GATT | Battery and firmware, button assignments | App-derived |
| BaseusEncokW04 | BA/AA over GATT | Battery and firmware, button assignments | App-derived |
| BaseusEncokW11 | BA/AA over GATT | Battery and firmware, button assignments | App-derived |
| BaseusEncokW12 | BA/AA over GATT | Battery and firmware, button assignments | App-derived |
| Bass E12x | BA/AA over GATT | Battery and firmware, custom EQ, button assignments | App-derived |
| Bowie  H1S | BA/AA over GATT | Battery and firmware, noise modes, low latency, spatial modes, custom EQ, presets, button assignments | App-derived |
| Bowie 10 Max | BA/AA over GATT | Battery and firmware, noise modes, low latency, spatial modes, custom EQ, presets, button assignments | App-derived |
| Bowie 30 | BA/AA over GATT | Battery and firmware, noise modes, custom EQ, presets, button assignments | App-derived |
| Bowie 30 Max | BA/AA over GATT | Battery and firmware, noise modes, spatial modes, presets | App-derived |
| Bowie 35 | BA/AA over GATT | Battery and firmware, noise modes, custom EQ, presets, button assignments | App-derived |
| Bowie 35 Max | BA/AA over GATT | Battery and firmware, noise modes, spatial modes, custom EQ | Service discovery required |
| Bowie D05 | BA/AA over GATT | Battery and firmware, spatial modes, custom EQ, presets, button assignments | App-derived |
| Bowie E10 | BA/AA over GATT | Battery and firmware, custom EQ, presets, button assignments | App-derived |
| Bowie E12 | BA/AA over GATT | Battery and firmware, custom EQ, presets, button assignments | App-derived |
| Bowie E13 | BA/AA over GATT | Battery and firmware, custom EQ, presets, button assignments | App-derived |
| Bowie E5 | BA/AA over GATT | Battery and firmware, custom EQ, presets, button assignments | App-derived |
| Bowie E5x | BA/AA over GATT | Battery and firmware, custom EQ, presets, button assignments | App-derived |
| Bowie EZ10 | BA/AA over GATT | Battery and firmware, custom EQ, presets, button assignments | App-derived |
| Bowie H1 | BA/AA over GATT | Battery and firmware, noise modes, custom EQ, presets, button assignments | App-derived |
| Bowie H1 Pro | BA/AA over GATT | Battery and firmware, noise modes, spatial modes, custom EQ, presets | App-derived |
| Bowie H1i | BA/AA over GATT | Battery and firmware, spatial modes, custom EQ, presets, button assignments | App-derived |
| Bowie H1s | BA/AA over GATT | Battery and firmware, spatial modes, noise modes, low latency, custom EQ, presets, button assignments | App-derived |
| Bowie H1s Pro | BA/AA over GATT | Battery and firmware, noise modes, spatial modes | App-derived |
| Bowie H2 | BA/AA over GATT | Battery and firmware, noise modes and ANC scenes, wear detection, button assignments | App-derived |
| Bowie M1 | BA/AA over GATT | Battery and firmware, noise modes, wear detection, custom EQ, presets, button assignments | App-derived |
| Bowie M2 | BA/AA over GATT | Battery and firmware, noise modes, wear detection, custom EQ, presets, button assignments | App-derived |
| Bowie M2+ | BA/AA over GATT | Battery and firmware, noise modes, wear detection, custom EQ, presets, button assignments | App-derived |
| Bowie M2s | BA/AA over GATT | Battery and firmware, noise modes, wear detection, spatial modes, custom EQ, presets, button assignments | App-derived |
| Bowie M2s Pro | BA/AA over GATT | Battery and firmware, spatial modes, noise modes, wear detection, custom EQ, presets, button assignments | App-derived |
| Bowie M3 | BA/AA over GATT | Battery and firmware, noise modes, wear detection, spatial modes, custom EQ, presets, button assignments | App-derived |
| Bowie MA10 | BA/AA over GATT | Battery and firmware, noise modes, custom EQ, presets, button assignments | App-derived |
| Bowie MA10 Pro | BA/AA over GATT | Battery and firmware, noise modes, low latency, spatial modes, custom EQ, presets, button assignments | App-derived |
| Bowie MA20 | BA/AA over GATT | Battery and firmware, noise modes, custom EQ, presets, button assignments | App-derived |
| Bowie MA20 Pro | BA/AA over GATT | Battery and firmware, noise modes, low latency, spatial modes, custom EQ, presets, button assignments | App-derived |
| Bowie MZ10 | BA/AA over GATT | Battery and firmware, noise modes, wear detection, custom EQ, presets, button assignments | App-derived |
| Bowie P1 | BA/AA over GATT | Battery and firmware, button assignments | Service discovery required |
| Bowie U2 | BA/AA over GATT | Battery and firmware, custom EQ, presets, button assignments | App-derived |
| Bowie U2 Pro | BA/AA over GATT | Battery and firmware, noise modes, custom EQ, presets, button assignments | App-derived |
| Bowie W04 | BA/AA over GATT | Battery and firmware, spatial modes, custom EQ, presets, button assignments | App-derived |
| Bowie W04 Plus | BA/AA over GATT | Battery and firmware, noise modes, wear detection, spatial modes, custom EQ, presets, button assignments | App-derived |
| Bowie W04 Pro | BA/AA over GATT | Battery and firmware, spatial modes, custom EQ, presets, button assignments | App-derived |
| Bowie W04+ | BA/AA over GATT | Battery and firmware, wear detection, button assignments | App-derived |
| Bowie WM01 | BA/AA over GATT | Battery and firmware, custom EQ, presets, button assignments | App-derived |
| Bowie WM01Plus | BA/AA over GATT | Battery and firmware, custom EQ, presets, button assignments | App-derived |
| Bowie WM03 | BA/AA over GATT | Battery and firmware, spatial modes, custom EQ, presets, button assignments | App-derived |
| Bowie WM05 | BA/AA over GATT | Battery and firmware, noise modes, wear detection, custom EQ, presets, button assignments | App-derived |
| Bowie WX5 | BA/AA over GATT | Battery and firmware, spatial modes, custom EQ, presets, button assignments | App-derived |
| Bowie WX5 Pro | BA/AA over GATT | Battery and firmware, spatial modes, custom EQ, button assignments | Service discovery required |
| C-Mic CM10 | BA/AA over GATT | Battery and firmware, wear detection, button assignments | App-derived |
| Eli 10i Fit | BA/AA over GATT | Battery and firmware, custom EQ, button assignments | App-derived |
| Eli 1i Fit | BA/AA over GATT | Battery and firmware, custom EQ, button assignments | App-derived |
| Eli Fit | BA/AA over GATT | Battery and firmware, custom EQ, presets, button assignments | App-derived |
| Eli Sport 1 | BA/AA over GATT | Battery and firmware, custom EQ, presets, button assignments | App-derived |
| Encok WM01 | BA/AA over GATT | Battery and firmware | App-derived |
| M2s Ultra | BA/AA over GATT | Battery and firmware, noise modes, wear detection, spatial modes, custom EQ, presets, button assignments | App-derived |
| Storm 5 | BA/AA over GATT | Battery and firmware, spatial modes, custom EQ, button assignments | Service discovery required |
</div>

The same list is on [GitHub](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/devices/baseus.md).

## Why use PairFree

- **No account and no internet.** The app has no internet permission, so it cannot go online.
- **One app for several brands.** The same screens for every brand, instead of one app per pair of earbuds.
- **Open source.** GPL-3.0; the protocol is documented in the repository with tests, so anyone can check what the app sends to the earbuds.
- **Small and quick:** about 8 MB on Android and 26 MB on Windows and Linux, and reproducible: the published APK can be rebuilt from the source.
- **On Windows and Linux as well as Android,** where most of these brands have no app at all.

## Get PairFree

On Android, PairFree is on [F-Droid](https://f-droid.org/packages/io.github.omegadestroyer.pairfree/) and on the [GitHub releases page](https://github.com/Omega-Destroyer/PairFree/releases/latest); it needs Android 12 or later. On Windows 10 or 11, download `PairFree.exe` from the same releases page and run it. On Linux, download `PairFree-<version>-linux-x86_64.tar.gz` from the releases page, unpack it and run `./install.sh` or `./PairFree`.

## Other brands

PairFree controls earbuds of other brands too:

- [SOUNDPEATS](https://omega-destroyer.github.io/PairFree/open-source-soundpeats-app/)
- [Soundcore](https://omega-destroyer.github.io/PairFree/open-source-soundcore-app/)
- [Bose](https://omega-destroyer.github.io/PairFree/open-source-bose-app/)
- [JBL](https://omega-destroyer.github.io/PairFree/open-source-jbl-app/)
- [Sony](https://omega-destroyer.github.io/PairFree/open-source-sony-app/)
- [Samsung Galaxy Buds](https://omega-destroyer.github.io/PairFree/open-source-galaxy-buds-app/)
- [AirPods and Beats](https://omega-destroyer.github.io/PairFree/open-source-airpods-beats-app/)
- [Nothing and CMF](https://omega-destroyer.github.io/PairFree/open-source-nothing-app/)
- [Google Pixel Buds](https://omega-destroyer.github.io/PairFree/open-source-pixel-buds-app/)
- [QCY](https://omega-destroyer.github.io/PairFree/open-source-qcy-app/)
- [1MORE](https://omega-destroyer.github.io/PairFree/open-source-1more-app/)
- [EarFun](https://omega-destroyer.github.io/PairFree/open-source-earfun-app/)
- [Cambridge Audio](https://omega-destroyer.github.io/PairFree/open-source-cambridge-app/)
- [Sennheiser](https://omega-destroyer.github.io/PairFree/open-source-sennheiser-app/)
- [Jabra](https://omega-destroyer.github.io/PairFree/open-source-jabra-app/)
- [Skullcandy](https://omega-destroyer.github.io/PairFree/open-source-skullcandy-app/)
- [Dell Audio](https://omega-destroyer.github.io/PairFree/open-source-dell-app/)
- [Fairphone](https://omega-destroyer.github.io/PairFree/open-source-fairbuds-app/)
- [Moondrop](https://omega-destroyer.github.io/PairFree/open-source-moondrop-app/)
- [Huawei](https://omega-destroyer.github.io/PairFree/open-source-huawei-app/)
- [OnePlus, OPPO and realme](https://omega-destroyer.github.io/PairFree/open-source-oneplus-app/)
- [Yandex](https://omega-destroyer.github.io/PairFree/open-source-yandex-app/)
- [Beyerdynamic](https://omega-destroyer.github.io/PairFree/open-source-beyerdynamic-app/)
- [Teufel](https://omega-destroyer.github.io/PairFree/open-source-teufel-app/)
- [Motorola](https://omega-destroyer.github.io/PairFree/open-source-motorola-app/)
- [KZ](https://omega-destroyer.github.io/PairFree/open-source-kz-app/)
- [Xiaomi](https://omega-destroyer.github.io/PairFree/open-source-xiaomi-app/)
- [TOZO](https://omega-destroyer.github.io/PairFree/open-source-tozo-app/)
- [Walker's](https://omega-destroyer.github.io/PairFree/open-source-walkers-app/)
- [EPOS](https://omega-destroyer.github.io/PairFree/open-source-epos-app/)
- [HONOR](https://omega-destroyer.github.io/PairFree/open-source-honor-app/)
- [boAt](https://omega-destroyer.github.io/PairFree/open-source-boat-app/)
- [GOBOULT](https://omega-destroyer.github.io/PairFree/open-source-goboult-app/)
- [Technics](https://omega-destroyer.github.io/PairFree/open-source-technics-app/)
- [HOCO](https://omega-destroyer.github.io/PairFree/open-source-hoco-app/)
- [Lenovo](https://omega-destroyer.github.io/PairFree/open-source-lenovo-app/)
- [Shokz](https://omega-destroyer.github.io/PairFree/open-source-shokz-app/)
- [Philips](https://omega-destroyer.github.io/PairFree/open-source-philips-app/)
- [UGREEN](https://omega-destroyer.github.io/PairFree/open-source-ugreen-app/)
- [Edifier](https://omega-destroyer.github.io/PairFree/open-source-edifier-app/)
- [Vivo](https://omega-destroyer.github.io/PairFree/open-source-vivo-app/)
- [Denon](https://omega-destroyer.github.io/PairFree/open-source-denon-app/)

---

PairFree is an independent project. It is not affiliated with or endorsed by SOUNDPEATS, Anker, Samsung, Sony, Bose, Harman (JBL), Apple, Nothing, Google, QCY, 1MORE, EarFun, Cambridge Audio, Sennheiser, Jabra, Skullcandy, Huawei, Honor, OnePlus or OPPO; the names are used to say which earbuds it works with.
