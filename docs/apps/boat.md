---
layout: page
title: "Open-source boAt Hearables alternative"
description: "PairFree is a free, open-source Android and Windows app that controls boAt earbuds and headphones without the boAt Hearables app: no account, no internet access."
permalink: /open-source-boat-app/
---

PairFree is a free, open-source Android and Windows app that controls boAt earbuds and headphones without the boAt Hearables app: no account, no internet access.

PairFree does not need boAt Hearables to run, but only one app can hold the control connection to the earbuds at a time, so close boAt Hearables first.

## What you can control

Each model shows only the settings it has:

- Battery for each earbud and the case, firmware, noise cancelling and ambient sound with the profiles or strength a model has.
- The equalizer with boAt's presets and your own curve, and tap, hold and swipe controls.
- Beast Mode, in-ear detection, two devices at once, spatial audio, Dolby, head tracking and Mimi's switch, where the model has them.

## On Windows and Linux too

Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program (no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings. boAt is covered.

PairFree for Linux is the same program, drawn with GTK 4 and a system-tray icon. It needs GTK 4 and BlueZ, with the earbuds paired in the system's Bluetooth settings. The few models it cannot open yet are listed in [docs/LINUX.md](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/LINUX.md).

<p><img src="https://omega-destroyer.github.io/PairFree/screenshots/android-home.png" width="250" alt="PairFree on Android: Home"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/android-sound.png" width="250" alt="PairFree on Android: Sound"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/windows-home.png" width="420" alt="PairFree on Windows: Home"></p>

## boAt models

PairFree knows 80 boAt models. Models that have been tried on real earbuds: Airdopes 800.

boAt support is read from the boAt Hearables app. It has not been tried with PairFree on any product yet.

If your model is not marked as tried, a device report from you adds it: see [how to help](https://github.com/Omega-Destroyer/PairFree#help-add-your-model).

## What works on each boAt model

<div style="overflow-x:auto">
<table>
<tr><th>Model</th><th>Control link</th><th>Status</th></tr>
<tr><td>Nirvana Crystl</td><td>wuqi</td><td>Awaiting hardware test</td></tr>
<tr><td>Nirvana Ion</td><td>wuqi</td><td>Awaiting hardware test</td></tr>
<tr><td>Nirvana Ion ANC</td><td>wuqi</td><td>Awaiting hardware test</td></tr>
<tr><td>Nirvana Ion ANC Pro</td><td>wuqi</td><td>Awaiting hardware test</td></tr>
<tr><td>Nirvana Iris</td><td>wuqi</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz 150 Pro</td><td>wuqi</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz 255 ANC</td><td>wuqi</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz Trinity Gen 2</td><td>wuqi</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz Trinity Grande</td><td>wuqi</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes 300</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes 800</td><td>bes</td><td>Hardware tested</td></tr>
<tr><td>Airdopes 800 HiDef</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Prime 300</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Prime 412</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Prime 413</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Prime 511</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Prime 512</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Prime 701 ANC</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Prime 800D</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Prime Raga</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Prime Supreme</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Supreme</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Ultra Pro</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>NIRVANA NEBULA</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>NIRVANA ZENITH</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Nirvana Ion ANC 2</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Nirvana Ivy</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Nirvana Ivy Pro</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Nirvana Space 2</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Nirvana X TWS</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Nirvana Zenith Pro</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz 210 ANC</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz 255 Z Plus</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz 650 Pro</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz Prime 205</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz Prime 255Z</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz Prime 415</td><td>bes</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz 301 ANC</td><td>jieli</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz 512 ANC</td><td>jieli</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz 551 ANC Pro</td><td>jieli</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz Plus 550 ANC</td><td>jieli</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz Zen ANC</td><td>jieli</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Flex 454 ANC</td><td>airoha</td><td>Awaiting hardware test</td></tr>
<tr><td>Nirvana 525ANC</td><td>airoha</td><td>Awaiting hardware test</td></tr>
<tr><td>Nirvana Lucid</td><td>airoha</td><td>Awaiting hardware test</td></tr>
<tr><td>Nirvana Space</td><td>airoha</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz 255 Pro+</td><td>airoha</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz 330 Pro</td><td>airoha</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz 333</td><td>airoha</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz 333 Pro</td><td>airoha</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes 172</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes 341ANC</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes 393ANC</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes 423 ANC</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes 441</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Clip</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Harry Potter</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Plus 221</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Plus 222</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Plus 223</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Plus 224</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Plus 421 ANC</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Plus 422 ANC</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Plus Aura</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Plus Neo</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Plus Nova</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Plus Spark ANC</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Plus Wave</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Prime 513 ANC</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Prime 700 ANC</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Prime 702 ANC</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes ProClip</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Airdopes Stride</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Nirvana Crown</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Nirvana Eutopia 2 ANC</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Nirvana Ion V2</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz 255 Max</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz 351 ANC</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Rockerz Plus 450 ANC</td><td>bluetrum</td><td>Awaiting hardware test</td></tr>
<tr><td>Nirvana Eutopia</td><td>ceva</td><td>Awaiting hardware test</td></tr>
</table>
</div>

The same list is on [GitHub](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/devices/boat.md).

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
