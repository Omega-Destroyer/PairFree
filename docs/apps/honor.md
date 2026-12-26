---
layout: page
title: "Open-source HONOR AI Space alternative"
description: "PairFree is a free, open-source Android, Windows and Linux app that controls HONOR earbuds and headphones without HONOR AI Space: no account, no internet access."
permalink: /open-source-honor-app/
---

PairFree is a free, open-source Android, Windows and Linux app that controls HONOR earbuds and headphones without HONOR AI Space: no account, no internet access.

PairFree does not need HONOR AI Space to run, but only one app can hold the control connection to the earbuds at a time, so close HONOR AI Space first.

## What you can control

Each model shows only the settings it has:

- Battery for each earbud and the case, noise cancelling with its strength and the awareness mode.
- The earbuds' own sounds, tap, pinch, hold and swipe controls, and the switches such as game mode, spatial audio, wear detection and voice wake-up.
- Two devices at once with the paired devices, find my earbuds, the ear tip fit test, and on the CuBuds, music and wallpapers for the case.

## On Windows and Linux too

Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program (no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings. HONOR is covered.

PairFree for Linux is the same program, drawn with GTK 4 and a system-tray icon. It needs GTK 4 and BlueZ, with the earbuds paired in the system's Bluetooth settings. The few models it cannot open yet are listed in [docs/LINUX.md](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/LINUX.md).

<p><img src="https://omega-destroyer.github.io/PairFree/screenshots/android-home.png" width="250" alt="PairFree on Android: Home"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/android-sound.png" width="250" alt="PairFree on Android: Sound"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/windows-home.png" width="420" alt="PairFree on Windows: Home"></p>

## HONOR models

PairFree knows 91 HONOR models. Models that have been tried on real earbuds: HONOR Earbuds 3 Pro.

HONOR support is read from the HONOR AI Space app (10.63.11.300) and the product files its own content network serves, for 91 earbuds and headphones; speakers are not covered. It has not been tried with PairFree on any product yet.

If your model is not marked as tried, a device report from you adds it: see [how to help](https://github.com/Omega-Destroyer/PairFree#help-add-your-model).

## What works on each HONOR model

<div style="overflow-x:auto">
<table>
<tr><th>Model</th><th>PairFree controls</th><th>Evidence</th><th>Status</th></tr>
<tr><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/honor/reports/IRO-T10_6.0.0.178_issue513.txt">HONOR Earbuds 3 Pro</a></td><td>Battery, Noise control, Gestures, Device settings, Two devices, Find earbuds, Fit test</td><td>App</td><td>Tested</td></tr>
<tr><td>HONOR Earbuds 2 Lite</td><td>Battery, Noise control, Gestures, Device settings</td><td>App</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds X3</td><td>Battery, Noise control, Gestures, EQ presets, Device settings</td><td>App</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds X3i</td><td>Battery, Gestures, EQ presets</td><td>App</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds 3i</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Find earbuds</td><td>App</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds 3i Premium</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Find earbuds</td><td>App</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds X5</td><td>Battery, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App</td><td>Not tried on any device</td></tr>
<tr><td>HONOR FlyPods 3</td><td>Battery, Gestures</td><td>App</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Magic Earbuds</td><td>Battery, Gestures</td><td>App</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds X2</td><td>Battery, Noise control, Gestures, EQ presets, Device settings</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Life FlyClip Ravel</td><td>Battery, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Life FlyPods Bizet</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds X8i</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds X9 Collector&#x27;s Edition</td><td>Battery, Gestures, EQ presets, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds E6i</td><td>Battery, Gestures, EQ presets, Device settings, Two devices</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds 5e</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Life FlyClip 3 Wallet Edition</td><td>Battery, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds Clip 2 Pro</td><td>Battery, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds X7e</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR WIN Earbuds</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds X7 Play</td><td>Battery, Gestures, EQ presets, Device settings, Two devices</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE CuBuds</td><td>Battery, Gestures, EQ presets, Device settings, Two devices, Case music and wallpaper</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds A2 Premium</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE MouseBuds Pro</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Life FlyClip Orth</td><td>Battery, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds S7</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Life FlyClip Melotti B</td><td>Battery, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Headphones 3</td><td>Battery, EQ presets, Device settings, Two devices</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds clip</td><td>Battery, Gestures, EQ presets, Device settings</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds A</td><td>Battery, Gestures, EQ presets, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Mousebuds2 Pro AI</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds S8 Pro</td><td>Battery, Gestures, EQ presets, Device settings, Two devices</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds S3</td><td>Battery, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds Open</td><td>Battery, Gestures, EQ presets, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Headphones 2</td><td>Battery, Noise control, EQ presets, Device settings, Two devices</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds X7 Pro</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds Open 3</td><td>Battery, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds A Pro</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds H7 Active</td><td>Battery, Gestures, EQ presets, Device settings</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds X5 Pro LE</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds X9</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds 4</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE AI 4G Earbuds</td><td>Battery, Gestures, EQ presets, Device settings, Two devices</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Mousebuds Pro AI</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds X10</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds Clip (KYR1)</td><td>Battery, Gestures, EQ presets, Device settings</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE AM61 Pro</td><td>Battery, Noise control, Gestures, EQ presets</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds S3 Collector&#x27;s Edition</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds X7 Lite</td><td>Battery, Noise control, Gestures, EQ presets, Device settings</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR EarClip X5</td><td>Battery, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds X10 Play</td><td>Battery, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds S8</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Life FlyPods Couperin</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Life FlyPods X10i</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Headphones Lite</td><td>Battery, EQ presets, Device settings, Two devices</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE EarBuds 10 Pro</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds X8</td><td>Battery, Gestures, EQ presets, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds Clip</td><td>Battery, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Life FlyClip Pro</td><td>Battery, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds A2 Collector&#x27;s Edition</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds S</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds X7</td><td>Battery, Gestures, EQ presets, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds X5 Lite</td><td>Battery, Gestures, EQ presets</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds Clip Pro</td><td>Battery, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Headphones 3 Pro</td><td>Battery, Noise control, EQ presets, Device settings, Two devices</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Headphones Brahms</td><td>Battery, Noise control, EQ presets, Device settings, Two devices</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds E6</td><td>Battery, Noise control, Gestures, EQ presets, Device settings</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE FlyClip 2i</td><td>Battery, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds X7e Active</td><td>Battery, Gestures, EQ presets, Device settings, Two devices</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Headphones</td><td>Battery, EQ presets, Device settings</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds X7i (SZ4Z)</td><td>Battery, Gestures, EQ presets, Device settings</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds X10 Pro</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Audio Glasses</td><td>Battery, EQ presets, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds X5e</td><td>Battery, Gestures, EQ presets, Device settings</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Open-Ear Earbuds</td><td>Battery, Gestures, EQ presets</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds X5 Pro</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE TiinLab Open Earbuds 2</td><td>Battery, Gestures, EQ presets</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE FlyClip 2s</td><td>Battery, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds X8</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Headphones Max</td><td>Battery, Noise control, EQ presets, Device settings, Two devices</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Life FlyOpen 3</td><td>Battery, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds X7i</td><td>Battery, Noise control, Gestures, EQ presets, Device settings</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Headphones Pro</td><td>Battery, Noise control, EQ presets, Device settings</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Life FlyPods Biezt-H</td><td>Catalogue entry</td><td>Product list</td><td>Catalogue only</td></tr>
<tr><td>HONOR Life FlyClip Melotti A</td><td>Battery, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds X10 Lite</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds Perfume</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE Earbuds X5</td><td>Battery, Noise control, Gestures, EQ presets</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Earbuds X6</td><td>Battery, Gestures, EQ presets, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR Life FlyClip Vivaldi</td><td>Battery, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
<tr><td>HONOR CHOICE EarBuds S10</td><td>Battery, Noise control, Gestures, EQ presets, Device settings, Two devices, Find earbuds</td><td>App and its server files</td><td>Not tried on any device</td></tr>
</table>
</div>

The same list is on [GitHub](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/devices/honor.md).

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
