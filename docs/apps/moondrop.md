---
layout: page
title: "Open-source Moondrop app alternative"
description: "PairFree is a free, open-source Android, Windows and Linux app that controls Moondrop's earbuds and headphones (the Space Travel 2, Golden Ages, Pill, Pudding and the rest of the app's Bluetooth range) without the Moondrop app: no account, no internet access."
permalink: /open-source-moondrop-app/
---

PairFree is a free, open-source Android, Windows and Linux app that controls Moondrop's earbuds and headphones (the Space Travel 2, Golden Ages, Pill, Pudding and the rest of the app's Bluetooth range) without the Moondrop app: no account, no internet access.

PairFree does not need Moondrop to run, but only one app can hold the control connection to the earbuds at a time, so close Moondrop first.

## What you can control

Each model shows only the settings it has:

- Battery for each earbud and the case.
- Touch controls (Touch V2, V3 and V4), noise control with its wind switch, strength and button cycle, and the equalizer with presets and a gain for each band.
- Wear detection, LED, dual-device connection, spatial audio, dual-mic ENC, channel swap, auto sleep, knock detection, battery saver, EQ post-gain, codec switches, find, and the white noise on the earbuds.

## On Windows and Linux too

Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program (no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings. Moondrop is covered.

PairFree for Linux is the same program, drawn with GTK 4 and a system-tray icon. It needs GTK 4 and BlueZ, with the earbuds paired in the system's Bluetooth settings. The few models it cannot open yet are listed in [docs/LINUX.md](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/LINUX.md).

<p><img src="https://omega-destroyer.github.io/PairFree/screenshots/android-home.png" width="250" alt="PairFree on Android: Home"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/android-sound.png" width="250" alt="PairFree on Android: Sound"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/windows-home.png" width="420" alt="PairFree on Windows: Home"></p>

## Moondrop models

PairFree knows 80 Moondrop models. Models that have been tried on real earbuds: Space Travel 2, MOONDROP PILL.

Moondrop support is read from the Moondrop app 2.28.0c-261203ai and from the Mooncontroller project's hardware reports. It has not been tried with PairFree on any product yet; the equalizer and the app's other controls are researched and built one at a time.

If your model is not marked as tried, a device report from you adds it: see [how to help](https://github.com/Omega-Destroyer/PairFree#help-add-your-model).

## What works on each Moondrop model

<div style="overflow-x:auto">
<table>
<tr><th>Model</th><th>Control link</th><th>PairFree controls</th><th>Status</th></tr>
<tr><td>Space Travel 2</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them, noise control (off, anc, transparency), DAC gain</td><td>Hardware tested</td></tr>
<tr><td>BIANCA:STIGMATA</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>H.I.D.E.404_Klukai</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>LAPLACE-OBA-Ⅱ</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>Me 163 Komet MOCA</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>Moondrop Alice</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP Dots</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP EDGE</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP EDGE 2</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP EVO 2</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>Moondrop Golden Ages</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>Moondrop Golden Ages 2</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them, noise control (off, anc, transparency)</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP littlewhite</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP MIRAGE</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP MOCA</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP MOON TRAVEL</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>Moondrop Nekocake</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>Moondrop Nekocake Acht Acht Limited</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>Moondrop Nekocake QBZ-191</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP PILL</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Hardware tested</td></tr>
<tr><td>MOONDROP Pudding</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>Moondrop PUNISHING;GRAY RAVEN</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>Moondrop SINGER HEADPHONE</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>Moondrop Space Travel</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>Moondrop Sparks</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP Sparxie</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>Moondrop SUSANOO TWS</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP The Garden</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>Moondrop U.C.T.S.</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP Ultrasonic</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP Voyager</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP x YASUNO KIYONO</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP XIANGXIANG</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>PANDAER Open Air Pill</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>PANDAER Space Travel 2</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>Pill Gotoh Hitori</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>Pill Ijichi Nijika</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>Pill Kita Ikuyo</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>Pill Yamada Ryo</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>PUNISHING:GRAY RAVEN</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>ROBIN&#x27;S EARPHONES</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>SINGER HEADPHONE</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>Space Force</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>SPACE TRAVEL 2 ULTRA</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>SUSANOO TWS</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>ZZZ-ANGELS-OWS</td><td>Bluetooth LE or serial, tried in turn</td><td>Battery, touch controls where the earbuds list them</td><td>Awaiting hardware test</td></tr>
<tr><td>BLUE ROSE</td><td>USB (Windows, Linux)</td><td>Battery, switches, ANC V3, touch, prompt tones, post-gain and equalizer</td><td>Awaiting hardware test</td></tr>
<tr><td>CDSP</td><td>USB (Windows, Linux)</td><td>Five-band equalizer</td><td>Awaiting hardware test</td></tr>
<tr><td>CHU2 DSP</td><td>USB (Windows, Linux)</td><td>Five-band equalizer</td><td>Awaiting hardware test</td></tr>
<tr><td>DAWN PRO2</td><td>USB (Windows, Linux)</td><td>Battery, switches, ANC V3, touch, prompt tones, post-gain and equalizer</td><td>Awaiting hardware test</td></tr>
<tr><td>ddHiFi DSP IEM - Memory</td><td>USB (Windows, Linux)</td><td>Battery, switches, ANC V3, touch, prompt tones, post-gain and equalizer</td><td>Awaiting hardware test</td></tr>
<tr><td>Deco Audio System</td><td>USB (Windows, Linux)</td><td>Battery, switches, ANC V3, touch, prompt tones, post-gain and equalizer</td><td>Awaiting hardware test</td></tr>
<tr><td>DISCDREAM</td><td>USB (Windows, Linux)</td><td>Not built yet</td><td>Awaiting hardware test</td></tr>
<tr><td>DUSK-SP</td><td>USB (Windows, Linux)</td><td>Not built yet</td><td>Awaiting hardware test</td></tr>
<tr><td>E.S.combo</td><td>USB (Windows, Linux)</td><td>Battery, switches, ANC V3, touch, prompt tones, post-gain and equalizer</td><td>Awaiting hardware test</td></tr>
<tr><td>ECHO-B</td><td>USB (Windows, Linux)</td><td>Not built yet</td><td>Awaiting hardware test</td></tr>
<tr><td>Echo-BP</td><td>USB (Windows, Linux)</td><td>Not built yet</td><td>Awaiting hardware test</td></tr>
<tr><td>FreeDSP</td><td>USB (Windows, Linux)</td><td>Not built yet</td><td>Awaiting hardware test</td></tr>
<tr><td>FreeDSP Mini</td><td>USB (Windows, Linux)</td><td>Battery, switches, ANC V3, touch, prompt tones, post-gain and equalizer</td><td>Awaiting hardware test</td></tr>
<tr><td>FreeDSP Pro</td><td>USB (Windows, Linux)</td><td>Battery, switches, ANC V3, touch, prompt tones, post-gain and equalizer</td><td>Awaiting hardware test</td></tr>
<tr><td>INN Deco75-DH Audio</td><td>USB (Windows, Linux)</td><td>Battery, switches, ANC V3, touch, prompt tones, post-gain and equalizer</td><td>Awaiting hardware test</td></tr>
<tr><td>MAY</td><td>USB (Windows, Linux)</td><td>Not built yet</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP CDSP</td><td>USB (Windows, Linux)</td><td>Five-band equalizer</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP Click</td><td>USB (Windows, Linux)</td><td>Not built yet</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP DAWN 3.5</td><td>USB (Windows, Linux)</td><td>Not built yet</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP DAWN 4.4</td><td>USB (Windows, Linux)</td><td>Not built yet</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP DAWN PRO</td><td>USB (Windows, Linux)</td><td>Not built yet</td><td>Awaiting hardware test</td></tr>
<tr><td>Moondrop DHA15</td><td>USB (Windows, Linux)</td><td>Battery, switches, ANC V3, touch, prompt tones, post-gain and equalizer</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP Gaming Maestro</td><td>USB (Windows, Linux)</td><td>Not built yet</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP GM01 Pro</td><td>USB (Windows, Linux)</td><td>Not built yet</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP JIU</td><td>USB (Windows, Linux)</td><td>Five-band equalizer</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP Marigold</td><td>USB (Windows, Linux)</td><td>Battery, switches, ANC V3, touch, prompt tones, post-gain and equalizer</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP Moonriver2 Ti</td><td>USB (Windows, Linux)</td><td>Not built yet</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP Nicebuds DSP</td><td>USB (Windows, Linux)</td><td>Not built yet</td><td>Awaiting hardware test</td></tr>
<tr><td>Moondrop Old Fashioned</td><td>USB (Windows, Linux)</td><td>Five-band equalizer</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP Position</td><td>USB (Windows, Linux)</td><td>Battery, switches, ANC V3, touch, prompt tones, post-gain and equalizer</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP Rays</td><td>USB (Windows, Linux)</td><td>Battery, switches, ANC V3, touch, prompt tones, post-gain and equalizer</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONDROP X AG Rays</td><td>USB (Windows, Linux)</td><td>Battery, switches, ANC V3, touch, prompt tones, post-gain and equalizer</td><td>Awaiting hardware test</td></tr>
<tr><td>MOONRIVER 3</td><td>USB (Windows, Linux)</td><td>Battery, switches, ANC V3, touch, prompt tones, post-gain and equalizer</td><td>Awaiting hardware test</td></tr>
<tr><td>Starlight</td><td>USB (Windows, Linux)</td><td>Not built yet</td><td>Awaiting hardware test</td></tr>
</table>
</div>

The same list is on [GitHub](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/devices/moondrop.md).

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
