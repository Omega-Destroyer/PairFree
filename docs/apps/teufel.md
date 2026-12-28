---
layout: page
title: "Open-source Teufel Go alternative"
description: "PairFree is a free, open-source Android, Windows and Linux app that controls Teufel earbuds and headphones without the Teufel Go app: no account, no internet access."
permalink: /open-source-teufel-app/
---

PairFree is a free, open-source Android, Windows and Linux app that controls Teufel earbuds and headphones without the Teufel Go app: no account, no internet access.

PairFree does not need Teufel Go to run, but only one app can hold the control connection to the earbuds at a time, so close Teufel Go first.

## What you can control

Each model shows only the settings it has:

- Battery, charging and noise control: off, noise cancelling and transparency, with conversation mode, adaptive noise cancelling and the ANC level and button where the model has them.
- The EQ pad with its named points on the GAIA and RACE models that have it, and the REAL BLUE PRO 2's three-band equalizer and presets; dynamic bass, Dynamore and Mimi Profile on/off and intensity where the model has them.
- Touch controls for each earbud, including the call gestures and the ANC button; the auto-off timer, two devices at once, smart pause, system sounds, voice assistant and auto play.
- The product colour and firmware version, shown read-only.

## On Windows and Linux too

Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program (no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings. Teufel is covered.

PairFree for Linux is the same program, drawn with GTK 4 and a system-tray icon. It needs GTK 4 and BlueZ, with the earbuds paired in the system's Bluetooth settings. The few models it cannot open yet are listed in [docs/LINUX.md](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/LINUX.md).

<p><img src="https://omega-destroyer.github.io/PairFree/screenshots/android-home.png" width="250" alt="PairFree on Android: Home"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/android-sound.png" width="250" alt="PairFree on Android: Sound"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/windows-home.png" width="420" alt="PairFree on Windows: Home"></p>

## Teufel models

PairFree knows 24 Teufel models. No model of this brand has been tried on real earbuds with PairFree yet; support comes from the brand's own app and reports.

Teufel support is read from the Teufel Go app (1.20): GAIA v3, GAIA v1 and Airoha RACE over classic Bluetooth. The ten Teufel speakers in the app are recorded and held as future work, and Mimi personalisation profiles and the Mimi hearing test need Mimi's servers. It has not been tried with PairFree on any product yet.

If your model is not marked as tried, a device report from you adds it: see [how to help](https://github.com/Omega-Destroyer/PairFree#help-add-your-model).

## What works on each Teufel model

<div style="overflow-x:auto">
<table>
<tr><th>Model</th><th>Kind</th><th>Protocol</th><th>What PairFree shows</th><th>Status</th></tr>
<tr><td>AIRY SPORTS</td><td>Earbuds</td><td>GAIA v1</td><td>battery, charging, EQ pad (EQ Explorer), voice assistant, auto play, auto-off timer, firmware version</td><td>Not tried on any device</td></tr>
<tr><td>AIRY SPORTS TWS 2</td><td>Earbuds</td><td>Airoha RACE</td><td>battery of each earbud, noise control, EQ pad (EQ Explorer), multipoint, touch controls, auto-off timer, colour, firmware version</td><td>Not tried on any device</td></tr>
<tr><td>AIRY TWS 2</td><td>Earbuds</td><td>Airoha RACE</td><td>battery of each earbud, noise control, EQ pad (EQ Explorer), multipoint, auto-off timer, colour, firmware version</td><td>Not tried on any device</td></tr>
<tr><td>AIRY TWS PRO</td><td>Earbuds</td><td>GAIA v3</td><td>battery of each earbud, charging, noise control, adaptive noise cancelling, EQ pad (EQ Explorer), smart pause, multipoint, system sounds, touch controls and volume slider, auto-off timer, colour, firmware version</td><td>Not tried on any device</td></tr>
<tr><td>REAL BLUE</td><td>Headphones</td><td>GAIA v1</td><td>battery, charging, EQ pad (EQ Explorer), system sounds, auto-off timer, firmware version</td><td>Not tried on any device</td></tr>
<tr><td>REAL BLUE IN</td><td>Earbuds</td><td>GAIA v1</td><td>battery, charging, EQ pad (EQ Explorer), system sounds, voice assistant, auto play, auto-off timer, firmware version</td><td>Not tried on any device</td></tr>
<tr><td>REAL BLUE NC</td><td>Headphones</td><td>GAIA v1</td><td>battery, charging, noise control, EQ pad (EQ Explorer), system sounds, auto-off timer, firmware version</td><td>Not tried on any device</td></tr>
<tr><td>REAL BLUE NC 3</td><td>Headphones</td><td>Airoha RACE</td><td>battery, charging, noise control (off, ANC, transparency, conversation), EQ pad (EQ Explorer), multipoint, system sounds, voice assistant, auto-off timer, colour, firmware version</td><td>Not tried on any device</td></tr>
<tr><td>REAL BLUE PRO</td><td>Headphones</td><td>GAIA v1</td><td>battery, charging, noise control, ANC level, ANC button, EQ pad (EQ Explorer), dynamic bass, Dynamore, Mimi Profile on/off and intensity, smart pause, system sounds, voice assistant, touch controls and call controls, auto-off timer, firmware version</td><td>Not tried on any device</td></tr>
<tr><td>REAL BLUE PRO 2</td><td>Headphones</td><td>Airoha RACE</td><td>battery, charging, noise control, adaptive noise cancelling, 3-band equalizer with presets, dynamic bass, Mimi Profile on/off and intensity, smart pause, multipoint, system sounds, voice assistant, touch controls and call controls, auto-off timer, colour, firmware version</td><td>Not tried on any device</td></tr>
<tr><td>REAL BLUE TWS 2</td><td>Earbuds</td><td>Airoha RACE</td><td>battery of each earbud, noise control, EQ pad (EQ Explorer), auto-off timer, colour, firmware version</td><td>Not tried on any device</td></tr>
<tr><td>REAL BLUE TWS 3</td><td>Earbuds</td><td>Airoha RACE</td><td>battery of each earbud, noise control, EQ pad (EQ Explorer), smart pause, multipoint, touch controls, auto-off timer, colour, firmware version</td><td>Not tried on any device</td></tr>
<tr><td>SUPREME IN</td><td>Earbuds</td><td>GAIA v1</td><td>battery, charging, EQ pad (EQ Explorer), voice assistant, auto play, auto-off timer, firmware version</td><td>Not tried on any device</td></tr>
<tr><td>SUPREME ON</td><td>Headphones</td><td>GAIA v1</td><td>battery, charging, EQ pad (EQ Explorer), smart pause, voice assistant, auto-off timer, firmware version</td><td>Not tried on any device</td></tr>
<tr><td>F x T ROCKSTER CROSS 2</td><td>Speaker</td><td>GAIA v1 (speaker)</td><td>—</td><td>Recorded; speakers are not built yet</td></tr>
<tr><td>F x T ROCKSTER NEO</td><td>Speaker</td><td>GAIA v1 (speaker)</td><td>—</td><td>Recorded; speakers are not built yet</td></tr>
<tr><td>MOTIV GO 2</td><td>Speaker</td><td>GAIA v1 (speaker)</td><td>—</td><td>Recorded; speakers are not built yet</td></tr>
<tr><td>MYND</td><td>Speaker</td><td>GAIA v1 (speaker)</td><td>—</td><td>Recorded; speakers are not built yet</td></tr>
<tr><td>ROCKSTER 2</td><td>Speaker</td><td>GAIA v1 (speaker)</td><td>—</td><td>Recorded; speakers are not built yet</td></tr>
<tr><td>ROCKSTER AIR 2</td><td>Speaker</td><td>GAIA v1</td><td>—</td><td>Recorded; speakers are not built yet</td></tr>
<tr><td>ROCKSTER CROSS 2</td><td>Speaker</td><td>GAIA v1 (speaker)</td><td>—</td><td>Recorded; speakers are not built yet</td></tr>
<tr><td>ROCKSTER EDGE</td><td>Speaker</td><td>GAIA v1 (speaker)</td><td>—</td><td>Recorded; speakers are not built yet</td></tr>
<tr><td>ROCKSTER GO 2</td><td>Speaker</td><td>GAIA v1 (speaker)</td><td>—</td><td>Recorded; speakers are not built yet</td></tr>
<tr><td>ROCKSTER NEO</td><td>Speaker</td><td>GAIA v1 (speaker)</td><td>—</td><td>Recorded; speakers are not built yet</td></tr>
</table>
</div>

The same list is on [GitHub](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/devices/teufel.md).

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
- [Beyerdynamic](https://omega-destroyer.github.io/PairFree/open-source-beyerdynamic-app/)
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
