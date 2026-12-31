---
layout: page
title: "Open-source Sony headphones app (a Sound Connect alternative)"
description: "PairFree is a free, open-source Android, Windows and Linux app that controls Sony earbuds and headphones without Sony | Sound Connect: no account, no internet access."
permalink: /open-source-sony-app/
---

PairFree is a free, open-source Android, Windows and Linux app that controls Sony earbuds and headphones without Sony | Sound Connect: no account, no internet access.

PairFree does not need the Sony | Sound Connect app to run, but only one app can hold the control connection to the earbuds at a time, so close the Sony | Sound Connect app first.

## What you can control

Each model shows only the settings it has:

- Battery, and noise control: noise cancelling and ambient sound, with the ambient level, voice focus and speak-to-chat.
- The equalizer, with the model's presets and, where it allows one, a curve of your own; Clear Bass and DSEE upscaling.
- What each touch sensor or button does, from the choices the model lists.
- The connection mode, automatic power-off, pause when taken off, voice guidance and two devices at once.

## On Windows and Linux too

Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program (no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings. Sony is covered.

PairFree for Linux is the same program, drawn with GTK 4 and a system-tray icon. It needs GTK 4 and BlueZ, with the earbuds paired in the system's Bluetooth settings. The few models it cannot open yet are listed in [docs/LINUX.md](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/LINUX.md).

<p><img src="https://omega-destroyer.github.io/PairFree/screenshots/android-home.png" width="250" alt="PairFree on Android: Home"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/android-sound.png" width="250" alt="PairFree on Android: Sound"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/windows-home.png" width="420" alt="PairFree on Windows: Home"></p>

## Sony models

PairFree knows 25 Sony models. Models that have been tried on real earbuds: ULT WEAR, WF-1000XM5, WF-1000XM6, WF-C500, WH-1000XM2, WH-1000XM4, WH-XB910N, WI-C100.

Sony support is read from Sony's own app and checked against Gadgetbridge's Sony support. Each model says itself what it has when PairFree connects. It has not been tried on Sony earbuds or headphones yet; two ULT Field speakers have been read.

If your model is not marked as tried, a device report from you adds it: see [how to help](https://github.com/Omega-Destroyer/PairFree#help-add-your-model).

## What works on each Sony model

<div style="overflow-x:auto">
25 models. Sony's earbuds and headphones say themselves what they have when PairFree connects, so every model gets what it lists, and a model missing here works the same once the phone shows Sony's service for it. <b>Table set</b> is the one the model answered with in <a href="https://codeberg.org/Freeyourgadget/Gadgetbridge">Gadgetbridge</a>'s notes (commit <code>53e478e</code>); PairFree reads it from the earbuds either way.

<b>Tested</b> (8): tried with PairFree. <b>Not tested</b>: from Sony's app and Gadgetbridge alone. A device report from any model helps (<a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Help add your model</a>).

<table>
<tr><th>Model</th><th>Type</th><th>Table set</th><th>Status</th><th>Name from</th></tr>
<tr><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/sony/reports/WH-1000XM2_4.5.2_issue558.txt">WH-1000XM2</a></td><td>Headphones</td><td>—</td><td>Tested</td><td>Gadgetbridge</td></tr>
<tr><td>WH-1000XM3</td><td>Headphones</td><td>1</td><td>Not tested</td><td>Gadgetbridge</td></tr>
<tr><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/sony/reports/WH-1000XM4_3.0.1.txt">WH-1000XM4</a></td><td>Headphones</td><td>1</td><td>Tested</td><td>Gadgetbridge</td></tr>
<tr><td>WH-1000XM5</td><td>Headphones</td><td>2</td><td>Not tested</td><td>Gadgetbridge</td></tr>
<tr><td>WH-1000XM6</td><td>Headphones</td><td>—</td><td>Not tested</td><td>Gadgetbridge</td></tr>
<tr><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/sony/reports/WH-XB910N_1.3.1_issue565.txt">WH-XB910N</a></td><td>Headphones</td><td>2</td><td>Tested</td><td>Sony's app</td></tr>
<tr><td>WH-CH720N</td><td>Headphones</td><td>—</td><td>Not tested</td><td>Gadgetbridge</td></tr>
<tr><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/sony/reports/ULT-WEAR_2.1.6_issue522.txt">ULT WEAR</a></td><td>Headphones</td><td>—</td><td>Tested</td><td>Gadgetbridge</td></tr>
<tr><td>WF-1000XM3</td><td>Earbuds</td><td>—</td><td>Not tested</td><td>Gadgetbridge</td></tr>
<tr><td>WF-1000XM4</td><td>Earbuds</td><td>2</td><td>Not tested</td><td>Gadgetbridge</td></tr>
<tr><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/sony/reports/WF-1000XM5_6.1.0.txt">WF-1000XM5</a></td><td>Earbuds</td><td>2</td><td>Tested</td><td>Gadgetbridge</td></tr>
<tr><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/sony/reports/WF-1000XM6_0.11.2.txt">WF-1000XM6</a></td><td>Earbuds</td><td>—</td><td>Tested</td><td>Sony's app</td></tr>
<tr><td>WF-SP800N</td><td>Earbuds</td><td>1</td><td>Not tested</td><td>Gadgetbridge</td></tr>
<tr><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/sony/reports/WF-C500_1.0.4.txt">WF-C500</a></td><td>Earbuds</td><td>2</td><td>Tested</td><td>Gadgetbridge</td></tr>
<tr><td>WF-C510</td><td>Earbuds</td><td>—</td><td>Not tested</td><td>Gadgetbridge</td></tr>
<tr><td>WF-C700N</td><td>Earbuds</td><td>—</td><td>Not tested</td><td>Gadgetbridge</td></tr>
<tr><td>WF-C710N</td><td>Earbuds</td><td>—</td><td>Not tested</td><td>Gadgetbridge</td></tr>
<tr><td>LinkBuds</td><td>Earbuds</td><td>2</td><td>Not tested</td><td>Gadgetbridge</td></tr>
<tr><td>LinkBuds S</td><td>Earbuds</td><td>2</td><td>Not tested</td><td>Gadgetbridge</td></tr>
<tr><td>LinkBuds UC</td><td>Earbuds</td><td>—</td><td>Not tested</td><td>Sony's app</td></tr>
<tr><td>LinkBuds Open</td><td>Earbuds</td><td>—</td><td>Not tested</td><td>Sony's app</td></tr>
<tr><td>LinkBuds Fit</td><td>Earbuds</td><td>—</td><td>Not tested</td><td>Sony's app</td></tr>
<tr><td>LinkBuds Clip</td><td>Earbuds</td><td>—</td><td>Not tested</td><td>Sony's app</td></tr>
<tr><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/sony/reports/WI-C100_1.0.5_issue576.txt">WI-C100</a></td><td>Neckband</td><td>—</td><td>Tested</td><td>Gadgetbridge</td></tr>
<tr><td>WI-SP600N</td><td>Neckband</td><td>1</td><td>Not tested</td><td>Gadgetbridge</td></tr>
</table>
</div>

The same list is on [GitHub](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/devices/sony.md).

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
