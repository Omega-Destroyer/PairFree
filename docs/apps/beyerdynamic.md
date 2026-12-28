---
layout: page
title: "Open-source Beyerdynamic app alternative"
description: "PairFree is a free, open-source Android, Windows and Linux app that controls Beyerdynamic headphones and earbuds without the beyerdynamic and MIY apps: no account, no internet access."
permalink: /open-source-beyerdynamic-app/
---

PairFree is a free, open-source Android, Windows and Linux app that controls Beyerdynamic headphones and earbuds without the beyerdynamic and MIY apps: no account, no internet access.

PairFree does not need beyerdynamic and MIY to run, but only one app can hold the control connection to the earbuds at a time, so close beyerdynamic and MIY first.

## What you can control

Each model shows only the settings it has:

- Battery for each earbud and the case, and noise control with its strength, adaptive mode, transparency level and wind noise reduction where the model has them.
- The equalizer: the model's presets and a curve of your own, with its band gains from the app's own tables.
- Voice prompts with their language and volume, sidetone, low-latency mode, LED brightness, auto power-off, wearing detection, LE Audio and Dolby spatial sound with head tracking where the model has them.
- Button assignments, as MIY or the beyerdynamic app lists them for the product, and the lighter MIY settings: Mimi personalization and the EarPatron listening monitor.

## On Windows and Linux too

Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program (no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings. Beyerdynamic is covered.

PairFree for Linux is the same program, drawn with GTK 4 and a system-tray icon. It needs GTK 4 and BlueZ, with the earbuds paired in the system's Bluetooth settings. The few models it cannot open yet are listed in [docs/LINUX.md](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/LINUX.md).

<p><img src="https://omega-destroyer.github.io/PairFree/screenshots/android-home.png" width="250" alt="PairFree on Android: Home"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/android-sound.png" width="250" alt="PairFree on Android: Sound"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/windows-home.png" width="420" alt="PairFree on Windows: Home"></p>

## Beyerdynamic models

PairFree knows 22 Beyerdynamic models. No model of this brand has been tried on real earbuds with PairFree yet; support comes from the brand's own app and reports.

Beyerdynamic support is read from MIY 2.10.0.1928 and the newer beyerdynamic app: the legacy property protocol, BHP over GAIA v1 and v3/v4, and the newer controller protocol. It has not been tried on any device yet.

If your model is not marked as tried, a device report from you adds it: see [how to help](https://github.com/Omega-Destroyer/PairFree#help-add-your-model).

## What works on each Beyerdynamic model

<div style="overflow-x:auto">
| Model | Vendor app | Transport | Verification |
|---|---|---|---|
| AMIRON 100 | beyerdynamic | Custom RFCOMM | App-derived |
| VERIO 200 | beyerdynamic | GAIA over standard RFCOMM | Virtual (PairFree Android) |
| AMIRON 300 | beyerdynamic | Custom RFCOMM | App-derived |
| AVENTHO 300 | beyerdynamic | GAIA over vendor RFCOMM | App-derived |
| AVENTHO 200 | beyerdynamic | GAIA over vendor RFCOMM | Virtual (PairFree Android) |
| AVENTHO 100 | beyerdynamic | GAIA over vendor RFCOMM | App-derived |
| AMIRON 200 | beyerdynamic | Custom RFCOMM | App-derived |
| AMIRON ZERO | beyerdynamic | Custom RFCOMM | Virtual (PairFree Android) |
| MMX 150 wireless | beyerdynamic | Custom RFCOMM | App-derived |
| MMX 230 wireless | beyerdynamic | GAIA over vendor RFCOMM | App-derived |
| AVENTHO Y | beyerdynamic | Custom RFCOMM | App-derived |
| MMX 100 wireless | beyerdynamic | Custom RFCOMM | App-derived |
| MMX 130 wireless | beyerdynamic | Custom RFCOMM | App-derived |
| Amiron wireless | MIY | Property discovery over RFCOMM or BLE | Virtual (PairFree Android) |
| Aventho wireless | MIY | Property discovery over RFCOMM or BLE | Virtual (PairFree Android) |
| Blue Byrd | MIY | Property discovery over RFCOMM or BLE | App-derived |
| Lagoon ANC | MIY | Property discovery over RFCOMM or BLE | App-derived |
| Xelento wireless | MIY | Property discovery over RFCOMM or BLE | App-derived |
| Blue Byrd (2nd gen.) | MIY | BHP over GAIA RFCOMM | App-derived |
| Blue Byrd ANC (2nd gen.) | MIY | BHP over GAIA RFCOMM | App-derived |
| Xelento wireless (2nd gen.) | MIY | BHP over GAIA RFCOMM | App-derived |
| Free BYRD | MIY | BHP over GAIA RFCOMM | Virtual (PairFree Android) |
</div>

The same list is on [GitHub](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/devices/beyerdynamic.md).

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
- [Baseus](https://omega-destroyer.github.io/PairFree/open-source-baseus-app/)
- [Dell Audio](https://omega-destroyer.github.io/PairFree/open-source-dell-app/)
- [Fairphone](https://omega-destroyer.github.io/PairFree/open-source-fairbuds-app/)
- [Moondrop](https://omega-destroyer.github.io/PairFree/open-source-moondrop-app/)
- [Huawei](https://omega-destroyer.github.io/PairFree/open-source-huawei-app/)
- [OnePlus, OPPO and realme](https://omega-destroyer.github.io/PairFree/open-source-oneplus-app/)
- [Yandex](https://omega-destroyer.github.io/PairFree/open-source-yandex-app/)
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
