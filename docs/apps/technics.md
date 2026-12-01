---
layout: page
title: "Open-source Technics Audio Connect alternative"
description: "PairFree is a free, open-source Android and Windows app for Technics earbuds and headphones. It controls paired devices over Bluetooth."
permalink: /open-source-technics-app/
---

PairFree is a free, open-source Android and Windows app for Technics earbuds and headphones. It controls paired devices over Bluetooth.

PairFree does not need Technics Audio Connect to run, but only one app can hold the control connection to the earbuds at a time, so close Technics Audio Connect first.

## What you can control

Each model shows only the settings it has:

- Battery, noise cancellation and ambient sound on supported models.
- EQ presets, custom EQ preview, and saving to a device slot, with five or eight bands depending on the model.
- Earbud gestures, headset button assignments, and settings including wear detection, multipoint and spatial audio when available.

## On Windows too

Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program (no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings. Technics is covered.

<p><img src="https://omega-destroyer.github.io/PairFree/screenshots/android-home.png" width="250" alt="PairFree on Android: Home"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/android-sound.png" width="250" alt="PairFree on Android: Sound"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/windows-home.png" width="420" alt="PairFree on Windows: Home"></p>

## Technics models

PairFree knows 9 Technics models. No model of this brand has been tried on real earbuds with PairFree yet; support comes from the brand's own app and reports.

Technics support comes from Audio Connect 5.0.1. The model table lists the Android emulator checks. Testing on physical Technics devices is pending.

If your model is not marked as tried, a device report from you adds it: see [how to help](https://github.com/Omega-Destroyer/PairFree#help-add-your-model).

## What works on each Technics model

<div style="overflow-x:auto">
<table>
<tr><th>Model</th><th>Type</th><th>PairFree controls</th><th>Validation</th></tr>
<tr><td>EAH-AZ70W</td><td>Earbuds</td><td>noise cancellation, Ambient sound, EQ presets, battery and firmware, custom EQ with device save</td><td>Awaiting hardware test</td></tr>
<tr><td>EAH-A800</td><td>Headphones</td><td>noise cancellation, Ambient sound, EQ presets, battery and firmware, custom EQ with device save</td><td>Awaiting hardware test</td></tr>
<tr><td>EAH-AZ60</td><td>Earbuds</td><td>noise cancellation, Ambient sound, EQ presets, battery and firmware, custom EQ with device save</td><td>Awaiting hardware test</td></tr>
<tr><td>EAH-AZ40</td><td>Earbuds</td><td>Ambient sound, EQ presets, battery and firmware, custom EQ with device save</td><td>Awaiting hardware test</td></tr>
<tr><td>EAH-AZ80</td><td>Earbuds</td><td>noise cancellation, Ambient sound, EQ presets, battery and firmware, custom EQ with device save</td><td>Virtual Android test</td></tr>
<tr><td>EAH-AZ60M2</td><td>Earbuds</td><td>noise cancellation, Ambient sound, EQ presets, battery and firmware, custom EQ with device save</td><td>Awaiting hardware test</td></tr>
<tr><td>EAH-AZ40M2</td><td>Earbuds</td><td>noise cancellation, Ambient sound, EQ presets, battery and firmware, custom EQ with device save</td><td>Awaiting hardware test</td></tr>
<tr><td>EAH-AZ100</td><td>Earbuds</td><td>noise cancellation, Ambient sound, EQ presets, battery and firmware, custom EQ with device save</td><td>Virtual Android test</td></tr>
<tr><td>EAH-A1000</td><td>Headphones</td><td>noise cancellation, Ambient sound, EQ presets, battery and firmware, custom EQ with device save</td><td>Virtual Android test</td></tr>
</table>
</div>

The same list is on [GitHub](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/devices/technics.md).

## Why use PairFree

- **No account and no internet.** The app has no internet permission, so it cannot go online.
- **One app for several brands.** The same screens for every brand, instead of one app per pair of earbuds.
- **Open source.** GPL-3.0; the protocol is documented in the repository with tests, so anyone can check what the app sends to the earbuds.
- **Small and quick:** about 7 MB on Android and 22 MB on Windows, and reproducible: the published APK can be rebuilt from the source.
- **On Windows as well as Android,** where most of these brands have no app at all.

## Get PairFree

On Android, PairFree is on [F-Droid](https://f-droid.org/packages/io.github.omegadestroyer.pairfree/) and on the [GitHub releases page](https://github.com/Omega-Destroyer/PairFree/releases/latest); it needs Android 12 or later. On Windows 10 or 11, download `PairFree.exe` from the same releases page and run it.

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
- [Huawei and Honor](https://omega-destroyer.github.io/PairFree/open-source-huawei-app/)
- [OnePlus and OPPO](https://omega-destroyer.github.io/PairFree/open-source-oneplus-app/)

---

PairFree is an independent project. It is not affiliated with or endorsed by SOUNDPEATS, Anker, Samsung, Sony, Bose, Harman (JBL), Apple, Nothing, Google, QCY, 1MORE, EarFun, Cambridge Audio, Sennheiser, Jabra, Skullcandy, Huawei, Honor, OnePlus or OPPO; the names are used to say which earbuds it works with.
