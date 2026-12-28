---
layout: page
title: "Open-source hoco.music alternative"
description: "PairFree is a free, open-source Android and Windows app that controls HOCO earbuds and headphones without the hoco.music app: no account, no internet access."
permalink: /open-source-hoco-app/
---

PairFree is a free, open-source Android and Windows app that controls HOCO earbuds and headphones without the hoco.music app: no account, no internet access.

PairFree does not need hoco.music to run, but only one app can hold the control connection to the earbuds at a time, so close hoco.music first.

## What you can control

Each model shows only the settings it has:

- Battery for each earbud and the case, and the firmware version
- Noise mode, where the earbuds have it
- The equalizer with four presets and your own curve
- Buttons with their labels, finding an earbud, renaming, wear detection, and on the sleep models the sleep mode, its timer and whether a sound is playing

## On Windows and Linux too

Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program (no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings. HOCO is covered.

PairFree for Linux is the same program, drawn with GTK 4 and a system-tray icon. It needs GTK 4 and BlueZ, with the earbuds paired in the system's Bluetooth settings. The few models it cannot open yet are listed in [docs/LINUX.md](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/LINUX.md).

<p><img src="https://omega-destroyer.github.io/PairFree/screenshots/android-home.png" width="250" alt="PairFree on Android: Home"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/android-sound.png" width="250" alt="PairFree on Android: Sound"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/windows-home.png" width="420" alt="PairFree on Windows: Home"></p>

## HOCO models

PairFree knows 39 HOCO models. No model of this brand has been tried on real earbuds with PairFree yet; support comes from the brand's own app and reports.

HOCO support is read from the hoco.music app. It has not been tried with PairFree on any product yet.

If your model is not marked as tried, a device report from you adds it: see [how to help](https://github.com/Omega-Destroyer/PairFree#help-add-your-model).

## What works on each HOCO model

<div style="overflow-x:auto">
<table>
<tr><th>Model</th><th>Control link</th><th>Status</th></tr>
<tr><td>EQ27</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EQ33</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EQ5</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>W68</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>W53 Plus</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EQ34 Plus</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>W63</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EQ2 Plus</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>W35 Air</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>W35 Max</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EQ35</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EA8</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EQ32</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EQ100</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EQ36</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>W69</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>W73</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EQ37</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EA15</td><td>Classic Bluetooth serial (RFCOMM)</td><td>Awaiting hardware test</td></tr>
<tr><td>W75</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>W76</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EQ38</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EQ101</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EA12</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EQ43</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EQ2 Plus</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EQ30</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>W35</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EQ44</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EQ41</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EA16</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EA17</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EA18</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>W74</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EQ2</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EQ42</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>W126</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>W79</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
<tr><td>EQ52</td><td>Bluetrum or JieLi</td><td>Awaiting hardware test</td></tr>
</table>
</div>

The same list is on [GitHub](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/devices/hoco.md).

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
- [Lenovo](https://omega-destroyer.github.io/PairFree/open-source-lenovo-app/)
- [Shokz](https://omega-destroyer.github.io/PairFree/open-source-shokz-app/)
- [Philips](https://omega-destroyer.github.io/PairFree/open-source-philips-app/)
- [UGREEN](https://omega-destroyer.github.io/PairFree/open-source-ugreen-app/)
- [Edifier](https://omega-destroyer.github.io/PairFree/open-source-edifier-app/)
- [Vivo](https://omega-destroyer.github.io/PairFree/open-source-vivo-app/)
- [Denon](https://omega-destroyer.github.io/PairFree/open-source-denon-app/)

---

PairFree is an independent project. It is not affiliated with or endorsed by SOUNDPEATS, Anker, Samsung, Sony, Bose, Harman (JBL), Apple, Nothing, Google, QCY, 1MORE, EarFun, Cambridge Audio, Sennheiser, Jabra, Skullcandy, Huawei, Honor, OnePlus or OPPO; the names are used to say which earbuds it works with.
