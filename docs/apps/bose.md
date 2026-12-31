---
layout: page
title: "Open-source Bose app (a Bose Music alternative)"
description: "PairFree is a free, open-source Android, Windows and Linux app that controls Bose headphones and earbuds without the Bose Music app. It never signs in to Bose and never contacts Bose's servers."
permalink: /open-source-bose-app/
---

PairFree is a free, open-source Android, Windows and Linux app that controls Bose headphones and earbuds without the Bose Music app. It never signs in to Bose and never contacts Bose's servers.

PairFree does not need the Bose Music app to run, but only one app can hold the control connection to the earbuds at a time, so close the Bose Music app first.

## What you can control

Each model shows only the settings it has:

- Battery for each earbud and the case, or for the headphones.
- Listening modes (Quiet, Aware and the modes you set up in Bose's app) and the noise cancelling level.
- Tone control (bass, mid and treble) and immersive audio.
- What the shortcut button does, the auto-off timer, two devices at once, and pause when taken off.

## On Windows and Linux too

Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program (no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings. Bose is covered.

PairFree for Linux is the same program, drawn with GTK 4 and a system-tray icon. It needs GTK 4 and BlueZ, with the earbuds paired in the system's Bluetooth settings. The few models it cannot open yet are listed in [docs/LINUX.md](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/LINUX.md). Bose over USB-C is Windows-only.

<p><img src="https://omega-destroyer.github.io/PairFree/screenshots/android-home.png" width="250" alt="PairFree on Android: Home"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/android-sound.png" width="250" alt="PairFree on Android: Sound"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/windows-home.png" width="420" alt="PairFree on Windows: Home"></p>

## Bose models

PairFree knows 22 Bose models. Models that have been tried on real earbuds: QC Ultra 2 HP, QuietComfort Earbuds (2024), QuietComfort Headphones.

Bose support is built from Bose's own app and checked against an open-source project that was used with seven Bose models. QuietComfort Earbuds (2024), which use the separate Bose QC Earbuds app, have been tested on Android with Quiet, Aware and Off, factory EQ presets, sidetone, low latency and tap shortcuts.

If your model is not marked as tried, a device report from you adds it: see [how to help](https://github.com/Omega-Destroyer/PairFree#help-add-your-model).

## What works on each Bose model

<div style="overflow-x:auto">
22 models, by the names and product ids Bose's own app gives them. Each device reports its available settings when PairFree connects. The 2024 QuietComfort Earbuds use a separate Bluetooth protocol and are identified by their services and model name.

<b>Tested</b> (3): tried with PairFree. <b>bosectl</b> (6): <a href="https://github.com/aaronsb/bosectl">bosectl</a> (commit <code>70570b2</code>) was tried on it, with the messages PairFree sends; its notes do not say which QC35 it was, so both are marked. <b>Not tested</b>: from Bose's app alone. A device report from any model helps (<a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Help add your model</a>).

<table>
<tr><th>Model</th><th>Product</th><th>Type</th><th>Status</th></tr>
<tr><td>QuietComfort 35</td><td><code>400C</code></td><td>Headphones</td><td>bosectl</td></tr>
<tr><td>QuietComfort 35 Series 2</td><td><code>4020</code></td><td>Headphones</td><td>bosectl</td></tr>
<tr><td>NC 700 Headphones</td><td><code>4024</code></td><td>Headphones</td><td>Not tested</td></tr>
<tr><td>QC 45</td><td><code>4039</code></td><td>Headphones</td><td>bosectl</td></tr>
<tr><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/bose/reports/4075_1.0.6.txt">QuietComfort Headphones</a></td><td><code>4075</code></td><td>Headphones</td><td>Tested</td></tr>
<tr><td>QC Ultra Headphones</td><td><code>4066</code></td><td>Headphones</td><td>Not tested</td></tr>
<tr><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/bose/reports/4082_10.12.14_usb.txt">QC Ultra 2 HP</a></td><td><code>4082</code></td><td>Headphones</td><td>Tested</td></tr>
<tr><td>QC 2 HP</td><td><code>4083</code></td><td>Headphones</td><td>Not tested</td></tr>
<tr><td>SoundSport Free</td><td><code>4018</code></td><td>Earbuds</td><td>Not tested</td></tr>
<tr><td>Sport Earbuds</td><td><code>402D</code></td><td>Earbuds</td><td>Not tested</td></tr>
<tr><td>QuietComfort Earbuds</td><td><code>402F</code></td><td>Earbuds</td><td>bosectl</td></tr>
<tr><td>Sport Open Earbuds</td><td><code>403A</code></td><td>Earbuds</td><td>Not tested</td></tr>
<tr><td>QC Earbuds II</td><td><code>4064</code></td><td>Earbuds</td><td>Not tested</td></tr>
<tr><td>Ultra Open Earbuds</td><td><code>4068</code></td><td>Earbuds</td><td>bosectl</td></tr>
<tr><td>QC Ultra Earbuds</td><td><code>4072</code></td><td>Earbuds</td><td>Not tested</td></tr>
<tr><td>QC Ultra 2 Earbuds</td><td><code>4062</code></td><td>Earbuds</td><td>bosectl</td></tr>
<tr><td>Ultra Open 2 Earbuds</td><td><code>4089</code></td><td>Earbuds</td><td>Not tested</td></tr>
<tr><td>Sport Open Earbuds</td><td><code>4097</code></td><td>Earbuds</td><td>Not tested</td></tr>
<tr><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/bose/reports/0023_1.3.3.txt">QuietComfort Earbuds (2024)</a></td><td><code>0023</code></td><td>Earbuds</td><td>Tested</td></tr>
<tr><td>SoundSport</td><td><code>4012</code></td><td>Neckband</td><td>Not tested</td></tr>
<tr><td>SoundSport Pulse</td><td><code>4013</code></td><td>Neckband</td><td>Not tested</td></tr>
<tr><td>QuietControl 30</td><td><code>4014</code></td><td>Neckband</td><td>Not tested</td></tr>
</table>
</div>

The same list is on [GitHub](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/devices/bose.md).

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
