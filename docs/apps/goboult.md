---
layout: page
title: "Open-source Goboult Amp alternative"
description: "PairFree is a free, open-source Android and Windows app that controls GOBOULT earbuds and headphones without the Goboult Amp app: no account, no internet access."
permalink: /open-source-goboult-app/
---

PairFree is a free, open-source Android and Windows app that controls GOBOULT earbuds and headphones without the Goboult Amp app: no account, no internet access.

PairFree does not need Goboult Amp to run, but only one app can hold the control connection to the earbuds at a time, so close Goboult Amp first.

## What you can control

Each model shows only the settings it has:

- Battery for each earbud and the case, and the firmware version
- Noise cancelling, transparency and their strength, where the earbuds have them
- The equalizer with the app's presets and your own curve, and bass, vocal and treble quick tune
- Buttons, in-ear detection, game mode, the indicator light and finding an earbud by sound

## On Windows and Linux too

Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program (no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings. GOBOULT is covered.

PairFree for Linux is the same program, drawn with GTK 4 and a system-tray icon. It needs GTK 4 and BlueZ, with the earbuds paired in the system's Bluetooth settings. The few models it cannot open yet are listed in [docs/LINUX.md](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/LINUX.md).

<p><img src="https://omega-destroyer.github.io/PairFree/screenshots/android-home.png" width="250" alt="PairFree on Android: Home"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/android-sound.png" width="250" alt="PairFree on Android: Sound"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/windows-home.png" width="420" alt="PairFree on Windows: Home"></p>

## GOBOULT models

PairFree knows 30 GOBOULT models. No model of this brand has been tried on real earbuds with PairFree yet; support comes from the brand's own app and reports.

GOBOULT support is read from the Goboult Amp app. It has not been tried with PairFree on any product yet.

If your model is not marked as tried, a device report from you adds it: see [how to help](https://github.com/Omega-Destroyer/PairFree#help-add-your-model).

## What works on each GOBOULT model

<div style="overflow-x:auto">
<table>
<tr><th>Model</th><th>Control link</th><th>Status</th></tr>
<tr><td>Z40 Pro V2.0</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>Z40</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>Astra/UFO</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>Mustang Dyno</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>M80</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>Mustang Dash/Derby</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>Klarity 3</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>Mustang Torq</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>Z40 Pro V2 ANC</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>Tenet</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>M80-7106F6</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>M80-7103D6</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>M82-7103D6</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>M82-5726F</td><td>Bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>MKJT21-7103D6</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>Y58-7103D8</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>Y1 v2.0</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>S49-7103anc</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>S42-7103D-ENC</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>Raven</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>Earl</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>ANChor</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>FluidX</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>FluidX Pro</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>Q</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>Q Mustang</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>Mustang Thunder</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>Soniq</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>Flex-暂时不用</td><td>Bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Mustang Sprint</td><td>JieLi</td><td>Awaiting hardware test</td></tr>
</table>
</div>

The same list is on [GitHub](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/devices/goboult.md).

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
- [Teufel](https://omega-destroyer.github.io/PairFree/open-source-teufel-app/)
- [Motorola](https://omega-destroyer.github.io/PairFree/open-source-motorola-app/)
- [KZ](https://omega-destroyer.github.io/PairFree/open-source-kz-app/)
- [Xiaomi](https://omega-destroyer.github.io/PairFree/open-source-xiaomi-app/)
- [TOZO](https://omega-destroyer.github.io/PairFree/open-source-tozo-app/)
- [Walker's](https://omega-destroyer.github.io/PairFree/open-source-walkers-app/)
- [EPOS](https://omega-destroyer.github.io/PairFree/open-source-epos-app/)
- [HONOR](https://omega-destroyer.github.io/PairFree/open-source-honor-app/)
- [boAt](https://omega-destroyer.github.io/PairFree/open-source-boat-app/)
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
