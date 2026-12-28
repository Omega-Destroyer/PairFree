---
layout: page
title: "Open-source EPOS Connect alternative"
description: "PairFree is a free, open-source Android, Windows and Linux app that controls EPOS headsets and earbuds without the EPOS Connect app: no account, no internet access."
permalink: /open-source-epos-app/
---

PairFree is a free, open-source Android, Windows and Linux app that controls EPOS headsets and earbuds without the EPOS Connect app: no account, no internet access.

PairFree does not need EPOS Connect to run, but only one app can hold the control connection to the earbuds at a time, so close EPOS Connect first.

## What you can control

Each model shows only the settings it has:

- Battery and charging, noise cancelling, TalkThrough and their levels, on the models that have them.
- Sound presets, the Director preset's boost, spatial, reverb and loudness settings, sidetone, call enhancement, the audio limiter and media mode.
- Call and wear settings, voice prompts and their language, busylight, smart pause, two devices at once and auto power off.

## On Windows and Linux too

Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program (no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings. EPOS is covered.

PairFree for Linux is the same program, drawn with GTK 4 and a system-tray icon. It needs GTK 4 and BlueZ, with the earbuds paired in the system's Bluetooth settings. The few models it cannot open yet are listed in [docs/LINUX.md](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/LINUX.md).

<p><img src="https://omega-destroyer.github.io/PairFree/screenshots/android-home.png" width="250" alt="PairFree on Android: Home"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/android-sound.png" width="250" alt="PairFree on Android: Sound"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/windows-home.png" width="420" alt="PairFree on Windows: Home"></p>

## EPOS models

PairFree knows 22 EPOS models. No model of this brand has been tried on real earbuds with PairFree yet; support comes from the brand's own app and reports.

EPOS support is read from the EPOS Connect app (2.5.0): the ADAPT, IMPACT and MB 660 headsets, the ADAPT E1 earbuds and the C20 and C50. Speakerphones are not covered, and factory reset, pairing list changes and firmware update are never sent. It has not been tried with PairFree on any product yet.

If your model is not marked as tried, a device report from you adds it: see [how to help](https://github.com/Omega-Destroyer/PairFree#help-add-your-model).

## What works on each EPOS model

<div style="overflow-x:auto">
<table>
<tr><th>Model</th><th>Bluetooth name</th><th>PairFree controls</th><th>Status</th></tr>
<tr><td>ADAPT E1</td><td>EPOS ADAPT E1</td><td>Battery, noise cancelling and TalkThrough, sound presets, sidetone, audio limiter, smart pause, voice prompts</td><td>Awaiting hardware test</td></tr>
<tr><td>IMPACT 1060T ANC</td><td>EPOS IMPACT 1060T ANC</td><td>Battery, noise cancelling and TalkThrough, sidetone, audio limiter, smart pause, call and boom arm settings, voice prompts, busylight, auto power off</td><td>Awaiting hardware test</td></tr>
<tr><td>IMPACT 1060 ANC</td><td>EPOS IMPACT 1060 ANC</td><td>Battery, noise cancelling and TalkThrough, sidetone, audio limiter, smart pause, call and boom arm settings, voice prompts, busylight, auto power off</td><td>Awaiting hardware test</td></tr>
<tr><td>IMPACT 1060</td><td>EPOS IMPACT 1060</td><td>Battery, sidetone, audio limiter, smart pause, call and boom arm settings, voice prompts, busylight, auto power off</td><td>Awaiting hardware test</td></tr>
<tr><td>IMPACT 1060T</td><td>EPOS IMPACT 1060T</td><td>Battery, sidetone, audio limiter, smart pause, call and boom arm settings, voice prompts, busylight, auto power off</td><td>Awaiting hardware test</td></tr>
<tr><td>IMPACT 1030</td><td>EPOS IMPACT 1030</td><td>Battery, sidetone, audio limiter, smart pause, call and boom arm settings, voice prompts, busylight, auto power off</td><td>Awaiting hardware test</td></tr>
<tr><td>IMPACT 1030T</td><td>EPOS IMPACT 1030T</td><td>Battery, sidetone, audio limiter, smart pause, call and boom arm settings, voice prompts, busylight, auto power off</td><td>Awaiting hardware test</td></tr>
<tr><td>ADAPT 660 AMC</td><td>EPOS ADAPT 660 AMC</td><td>Battery, noise cancelling state and amount, sound presets, sidetone, audio limiter, call enhancement, smart pause, voice prompts, two devices</td><td>Awaiting hardware test</td></tr>
<tr><td>ADAPT 660</td><td>LE-EPOS ADAPT 660 / EPOS ADAPT 660 / ADAPT 660 / LE-ADAPT 660</td><td>Battery, noise cancelling state and amount, sound presets, sidetone, audio limiter, call enhancement, smart pause, voice prompts, two devices</td><td>Awaiting hardware test</td></tr>
<tr><td>ADAPT 660 c</td><td>LE-EPOS ADAPT 660 c / EPOS ADAPT 660 c / ADAPT 660 c / LE-ADAPT 660 c</td><td>Battery, noise cancelling state and amount, sound presets, sidetone, audio limiter, call enhancement, smart pause, voice prompts, two devices</td><td>Awaiting hardware test</td></tr>
<tr><td>MB 660</td><td>MB 660 / LE MB 660</td><td>Battery, noise cancelling state and amount, sound presets, sidetone, audio limiter, call enhancement, smart pause, voice prompts, two devices</td><td>Awaiting hardware test</td></tr>
<tr><td>MB 660 MS</td><td>MB 660 MS / LE MB 660 MS</td><td>Battery, noise cancelling state and amount, sound presets, sidetone, audio limiter, call enhancement, smart pause, voice prompts, two devices</td><td>Awaiting hardware test</td></tr>
<tr><td>ADAPT 230</td><td>LE EPOS ADAPT 230 / LE-EPOS ADAPT 230 / EPOS ADAPT 230 / ADAPT 230 / LE-ADAPT 230</td><td>Battery, sidetone, audio limiter, voice prompts, auto power off</td><td>Awaiting hardware test</td></tr>
<tr><td>ADAPT 260</td><td>LE EPOS ADAPT 260 / LE-EPOS ADAPT 260 / EPOS ADAPT 260 / ADAPT 260 / LE-ADAPT 260</td><td>Battery, sidetone, audio limiter, voice prompts, auto power off</td><td>Awaiting hardware test</td></tr>
<tr><td>ADAPT 360</td><td>LE EPOS ADAPT 360 / LE-EPOS ADAPT 360 / EPOS ADAPT 360 / ADAPT 360 / LE-ADAPT 360</td><td>Battery, noise cancelling switch and amount, sidetone, audio limiter, voice prompts, auto power off</td><td>Awaiting hardware test</td></tr>
<tr><td>ADAPT 460</td><td>LE EPOS ADAPT 460 / LE EPOS ADAPT 460T / LE-EPOS ADAPT 460 / EPOS ADAPT 460 / EPOS ADAPT 460T / ADAPT 460 / LE-ADAPT 460</td><td>Battery, noise cancelling switch and amount, sidetone, audio limiter, voice prompts, auto power off</td><td>Awaiting hardware test</td></tr>
<tr><td>ADAPT 560</td><td>LE EPOS ADAPT 560 / LE-EPOS ADAPT 560 / EPOS ADAPT 560 / ADAPT 560 / LE-ADAPT 560</td><td>Battery, noise cancelling switch and amount, sidetone, audio limiter, voice prompts, auto power off</td><td>Awaiting hardware test</td></tr>
<tr><td>C20</td><td>EPOS C20 / LE-EPOS C20 / LE EPOS C20 / EPOS ADAPT C20 / C20 / LE-C20</td><td>Battery, sidetone, audio limiter, voice prompts, auto power off</td><td>Awaiting hardware test</td></tr>
<tr><td>C50</td><td>LE-EPOS C50 / LE EPOS C50 / EPOS ADAPT C50 / C50 / LE-C50 / EPOS C50</td><td>Battery, noise cancelling switch and amount, sidetone, audio limiter, voice prompts, auto power off</td><td>Awaiting hardware test</td></tr>
<tr><td>IMPACT 500</td><td>EPOS IMPACT 560T / EPOS IMPACT 560 / EPOS IMPACT 500 / EPOS IMPACT 500T</td><td>Battery, noise cancelling and TalkThrough, sidetone, audio limiter, call and boom arm settings, voice prompts, busylight, auto power off</td><td>Awaiting hardware test</td></tr>
<tr><td>IMPACT 400</td><td>EPOS IMPACT 400</td><td>Battery, noise cancelling and TalkThrough, sidetone, audio limiter, busylight</td><td>Awaiting hardware test</td></tr>
<tr><td>IMPACT 1000</td><td>EPOS IMPACT 1000</td><td>Battery, noise cancelling and TalkThrough, sidetone, audio limiter, smart pause, call and boom arm settings, voice prompts, busylight, auto power off</td><td>Awaiting hardware test</td></tr>
</table>
</div>

The same list is on [GitHub](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/devices/epos.md).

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
