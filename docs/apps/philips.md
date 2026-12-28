---
layout: page
title: "Open-source Philips Headphones alternative"
description: "PairFree is a free, open-source Android and Windows app that controls Philips earbuds and headphones without the Philips Headphones app: no account, no internet access."
permalink: /open-source-philips-app/
---

PairFree is a free, open-source Android and Windows app that controls Philips earbuds and headphones without the Philips Headphones app: no account, no internet access.

PairFree does not need Philips Headphones to run, but only one app can hold the control connection to the earbuds at a time, so close Philips Headphones first.

## What you can control

Each model shows only the settings it has:

- Battery for each earbud and the case (or one reading on headphones), firmware and chipset, noise control (off, high, low, adaptive, wind, Awareness) and a six-band equalizer on the models whose chip is not Airoha's.
- Touch lock, side tone, low latency mode, multipoint, LDAC, dynamic bass, spatial audio, the bone-conduction microphone, automatic ear detection, auto power off and the voice assistant switch, where the model has them.
- No account and no server: every setting is read from and written to the earbuds themselves over Bluetooth.

## On Windows and Linux too

Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program (no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings. Philips is covered.

PairFree for Linux is the same program, drawn with GTK 4 and a system-tray icon. It needs GTK 4 and BlueZ, with the earbuds paired in the system's Bluetooth settings. The few models it cannot open yet are listed in [docs/LINUX.md](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/LINUX.md).

<p><img src="https://omega-destroyer.github.io/PairFree/screenshots/android-home.png" width="250" alt="PairFree on Android: Home"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/android-sound.png" width="250" alt="PairFree on Android: Sound"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/windows-home.png" width="420" alt="PairFree on Windows: Home"></p>

## Philips models

PairFree knows 93 Philips models. No model of this brand has been tried on real earbuds with PairFree yet; support comes from the brand's own app and reports.

Philips support is read from the Philips Headphones app. It has not been tried with PairFree on any product yet.

If your model is not marked as tried, a device report from you adds it: see [how to help](https://github.com/Omega-Destroyer/PairFree#help-add-your-model).

## What works on each Philips model

<div style="overflow-x:auto">
<table>
<tr><th>Model</th><th>Control link</th><th>Status</th></tr>
<tr><td>Philips Fidelio L3</td><td>ble</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips Fidelio L4</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Fidelio L4 SE</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Fidelio L5</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips Fidelio T1</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips Fidelio T2</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAJT60</td><td>ble</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT8505</td><td>ble</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT5505</td><td>ble</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAE4205</td><td>ble</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH9505</td><td>ble</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH5205</td><td>ble</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAA4205</td><td>ble</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT3216</td><td>ble</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAK4206</td><td>ble</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAN7506</td><td>ble</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAA7306</td><td>ble</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAA6606</td><td>ble</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT5506</td><td>ble</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH8506</td><td>ble</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT5556</td><td>ble</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH8856</td><td>ble</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT8506</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAA7507</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH4209</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT2139</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH5209</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT3509</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT3519</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT2149</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT2159</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAA6709</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAA6219</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT3217</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT4507</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAK4607</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT3508</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH7508</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT1158</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT3518</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAA5508</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAA5608</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAA6708</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAA7607</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT6908</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH6509</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH8507</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAK4200</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT5000</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAQ2000</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT3559</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT2520</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH2000</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAK5500</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT2000</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT2500</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT7000</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH8000</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH8000E</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT6000</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT6100</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH5219</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH5500</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH6529</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH2500</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT1500</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT1510</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH7000</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>The Ringo Duo</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH8100E</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT2200</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH2400</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAQ5030</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT2600</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAL9000</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT1300</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH6000</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT2100</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT3000</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH4000</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH4500</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH4600</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT1000</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAQ4000</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>The Buds</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAK6000</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAL8000</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAL7500</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAH5800</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAT4000</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAQ3000</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips E8</td><td>classic</td><td>Awaiting hardware test</td></tr>
<tr><td>Philips TAQ2050</td><td>classic</td><td>Awaiting hardware test</td></tr>
</table>
</div>

The same list is on [GitHub](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/devices/philips.md).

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
- [GOBOULT](https://omega-destroyer.github.io/PairFree/open-source-goboult-app/)
- [Technics](https://omega-destroyer.github.io/PairFree/open-source-technics-app/)
- [HOCO](https://omega-destroyer.github.io/PairFree/open-source-hoco-app/)
- [Lenovo](https://omega-destroyer.github.io/PairFree/open-source-lenovo-app/)
- [Shokz](https://omega-destroyer.github.io/PairFree/open-source-shokz-app/)
- [UGREEN](https://omega-destroyer.github.io/PairFree/open-source-ugreen-app/)
- [Edifier](https://omega-destroyer.github.io/PairFree/open-source-edifier-app/)
- [Vivo](https://omega-destroyer.github.io/PairFree/open-source-vivo-app/)
- [Denon](https://omega-destroyer.github.io/PairFree/open-source-denon-app/)

---

PairFree is an independent project. It is not affiliated with or endorsed by SOUNDPEATS, Anker, Samsung, Sony, Bose, Harman (JBL), Apple, Nothing, Google, QCY, 1MORE, EarFun, Cambridge Audio, Sennheiser, Jabra, Skullcandy, Huawei, Honor, OnePlus or OPPO; the names are used to say which earbuds it works with.
