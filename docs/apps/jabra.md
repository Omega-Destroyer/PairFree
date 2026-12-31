---
layout: page
title: "Open-source Jabra Sound+ alternative"
description: "PairFree is a free, open-source Android, Windows and Linux app that controls Jabra's Elite and Evolve2 earbuds and headphones that speak Jabra's own protocol without Sound+: no account, no internet access."
permalink: /open-source-jabra-app/
---

PairFree is a free, open-source Android, Windows and Linux app that controls Jabra's Elite and Evolve2 earbuds and headphones that speak Jabra's own protocol without Sound+: no account, no internet access.

PairFree does not need Jabra Sound+ to run, but only one app can hold the control connection to the earbuds at a time, so close Jabra Sound+ first.

## What you can control

Each model shows only the settings it has:

- Battery for each earbud and the case.
- Noise control (off, noise cancelling, HearThrough) with its levels, and the modes the button cycles through.
- The equalizer with Sound+'s presets, the button functions, sidetone and the voice prompt language.

## On Windows and Linux too

Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program (no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings. Jabra is covered.

PairFree for Linux is the same program, drawn with GTK 4 and a system-tray icon. It needs GTK 4 and BlueZ, with the earbuds paired in the system's Bluetooth settings. The few models it cannot open yet are listed in [docs/LINUX.md](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/LINUX.md).

<p><img src="https://omega-destroyer.github.io/PairFree/screenshots/android-home.png" width="250" alt="PairFree on Android: Home"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/android-sound.png" width="250" alt="PairFree on Android: Sound"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/windows-home.png" width="420" alt="PairFree on Windows: Home"></p>

## Jabra models

PairFree knows 34 Jabra models. Models that have been tried on real earbuds: Jabra Elite 7 Active, Jabra Elite 85t, Jabra Elite Active 75t.

Jabra support is read from Jabra Sound+ 5.22.0. It has not been tried with PairFree on any product yet.

If your model is not marked as tried, a device report from you adds it: see [how to help](https://github.com/Omega-Destroyer/PairFree#help-add-your-model).

## What works on each Jabra model

<div style="overflow-x:auto">
<table>
<tr><th>Model</th><th>Kind</th><th>Product id</th><th>Shown</th><th>Status</th></tr>
<tr><td>Jabra Connect 5t</td><td>earbuds</td><td>9501</td><td>battery, noise control, modes on the button, equalizer, sidetone, on-head detection, answer, mute and pause when put on or taken off, button</td><td>Not tested</td></tr>
<tr><td>Jabra Elite 10</td><td>earbuds</td><td>11846</td><td>battery, noise control, noise levels, modes on the button, equalizer, sidetone, button functions, automatic switch-off, pause music when taken off, on-head detection, voice prompts, voice language, call sound, mute reminder, mute when taken off, answer when put on, Spotify one tap, spatial sound</td><td>Not tested</td></tr>
<tr><td>Jabra Elite 10 Gen 2</td><td>earbuds</td><td>11865</td><td>battery, noise control, noise levels, modes on the button, equalizer, sidetone, button functions, automatic switch-off, pause music when taken off, on-head detection, voice prompts, voice language, call sound, mute reminder, mute when taken off, answer when put on, wind noise reduction, automatic volume adjustment, HearThrough with one earbud, Spotify one tap, spatial sound</td><td>Not tested</td></tr>
<tr><td>Jabra Elite 2</td><td>earbuds</td><td>9441</td><td>battery, equalizer, sidetone, on-head detection, answer, mute and pause when put on or taken off, button</td><td>Not tested</td></tr>
<tr><td>Jabra Elite 3</td><td>earbuds</td><td>9442</td><td>battery, equalizer, sidetone, on-head detection, answer, mute and pause when put on or taken off, button</td><td>Not tested</td></tr>
<tr><td>Jabra Elite 3 Active</td><td>earbuds</td><td>9493</td><td>battery, noise control, modes on the button, equalizer, sidetone, on-head detection, answer, mute and pause when put on or taken off, button</td><td>Not tested</td></tr>
<tr><td>Jabra Elite 4</td><td>earbuds</td><td>11848</td><td>battery, noise control, modes on the button, equalizer, sidetone, on-head detection, answer, mute and pause when put on or taken off, button</td><td>Not tested</td></tr>
<tr><td>Jabra Elite 4 Active</td><td>earbuds</td><td>9446</td><td>battery, noise control, modes on the button, equalizer, sidetone, on-head detection, answer, mute and pause when put on or taken off, button</td><td>Not tested</td></tr>
<tr><td>Jabra Elite 45e</td><td>neckband</td><td>9347</td><td>battery, equalizer, sidetone, voice prompts, voice language, call sound, announce the caller</td><td>Not tested</td></tr>
<tr><td>Jabra Elite 45h</td><td>headset</td><td>9381</td><td>battery, equalizer, sidetone, automatic switch-off, voice prompts, voice language, call sound, mute reminder, button sounds</td><td>Not tested</td></tr>
<tr><td>Jabra Elite 5</td><td>earbuds</td><td>9458</td><td>battery, noise control, modes on the button, equalizer, sidetone, on-head detection, answer, mute and pause when put on or taken off, button</td><td>Not tested</td></tr>
<tr><td>Jabra Elite 65e</td><td>neckband</td><td>13655</td><td>battery, noise control, equalizer, sidetone, voice prompts, voice language, vibration</td><td>Not tested</td></tr>
<tr><td>Jabra Elite 65t</td><td>earbuds</td><td>9342</td><td>battery, HearThrough, equalizer, sidetone, voice prompts, voice language, call sound, announce the caller</td><td>Not tested</td></tr>
<tr><td>Jabra Elite 7 Active</td><td>earbuds</td><td>9447</td><td>battery, noise control, noise levels, modes on the button, equalizer, sidetone, button functions, automatic switch-off, pause music when taken off, on-head detection, voice prompts, voice language, call sound, mute reminder, mute when taken off, answer when put on</td><td>Tested</td></tr>
<tr><td>Jabra Elite 7 Pro</td><td>earbuds</td><td>9439</td><td>battery, noise control, noise levels, modes on the button, equalizer, sidetone, button functions, automatic switch-off, pause music when taken off, on-head detection, voice prompts, voice language, call sound, mute reminder, mute when taken off, answer when put on</td><td>Not tested</td></tr>
<tr><td>Jabra Elite 7 Sport</td><td>earbuds</td><td>9494</td><td>battery, noise control, noise levels, modes on the button, equalizer, sidetone, button functions, automatic switch-off, pause music when taken off, on-head detection, voice prompts, voice language, call sound, mute reminder, mute when taken off, answer when put on</td><td>Not tested</td></tr>
<tr><td>Jabra Elite 75t</td><td>earbuds</td><td>9383</td><td>battery, noise control, noise levels, modes on the button, equalizer, sidetone, button functions, automatic switch-off, voice prompts, voice language, call sound, mute reminder</td><td>Not tested</td></tr>
<tr><td>Jabra Elite 8 Active</td><td>earbuds</td><td>11847</td><td>battery, noise control, noise levels, modes on the button, equalizer, sidetone, button functions, automatic switch-off, pause music when taken off, on-head detection, voice prompts, voice language, call sound, mute reminder, mute when taken off, answer when put on, Spotify one tap, spatial sound</td><td>Not tested</td></tr>
<tr><td>Jabra Elite 8 Active Gen 2</td><td>earbuds</td><td>11866</td><td>battery, noise control, noise levels, modes on the button, equalizer, sidetone, button functions, automatic switch-off, pause music when taken off, on-head detection, voice prompts, voice language, call sound, mute reminder, mute when taken off, answer when put on, wind noise reduction, automatic volume adjustment, HearThrough with one earbud, Spotify one tap, spatial sound</td><td>Not tested</td></tr>
<tr><td>Jabra Elite 85h</td><td>headset</td><td>9355</td><td>battery, noise control, equalizer, sidetone, automatic switch-off, pause music when taken off, on-head detection, voice prompts, voice language, call sound, mute reminder, mute when taken off, answer when put on</td><td>Not tested</td></tr>
<tr><td>Jabra Elite 85t</td><td>earbuds</td><td>9421</td><td>battery, noise control, noise levels, modes on the button, equalizer, sidetone, button functions, automatic switch-off, voice prompts, voice language, call sound, mute reminder</td><td>Tested</td></tr>
<tr><td>Jabra Elite Active 45e</td><td>neckband</td><td>9362</td><td>battery, equalizer, sidetone, voice prompts, voice language, call sound</td><td>Not tested</td></tr>
<tr><td>Jabra Elite Active 65t</td><td>earbuds</td><td>9353</td><td>battery, HearThrough, equalizer, sidetone, voice prompts, voice language, call sound, announce the caller</td><td>Not tested</td></tr>
<tr><td>Jabra Elite Active 75t</td><td>earbuds</td><td>9420</td><td>battery, noise control, noise levels, modes on the button, equalizer, sidetone, button functions, automatic switch-off, voice prompts, voice language, call sound, mute reminder</td><td>Tested</td></tr>
<tr><td>Jabra Elite Flex</td><td>headset</td><td>9520</td><td>battery, noise control, noise levels, modes on the button, equalizer, sidetone, automatic switch-off, pause music when taken off, voice prompts, voice language, call sound, mute reminder, busy light, button sounds, reject a waiting call</td><td>Not tested</td></tr>
<tr><td>Jabra Evolve 65e</td><td>neckband</td><td>9358</td><td>battery, HearThrough, equalizer, sidetone, voice prompts, voice language, call sound, mute reminder, busy light, vibration, button sounds, reject a waiting call</td><td>Not tested</td></tr>
<tr><td>Jabra Evolve 65t</td><td>earbuds</td><td>9367</td><td>battery, HearThrough, equalizer, sidetone, voice prompts, voice language, call sound, announce the caller</td><td>Not tested</td></tr>
<tr><td>Jabra Evolve2 55</td><td>headset</td><td>9459, 9461, 9462, 9464, 9490, 9492</td><td>battery, noise control, noise levels, equalizer, sidetone, automatic switch-off, voice prompts, voice language, call sound, mute reminder, busy light, button sounds, reject a waiting call</td><td>Not tested</td></tr>
<tr><td>Jabra Evolve2 65</td><td>headset</td><td>9379, 9395, 9397, 9399</td><td>battery, equalizer, sidetone, automatic switch-off, pause music when taken off, voice prompts, voice language, call sound, mute reminder, busy light, button sounds, reject a waiting call</td><td>Not tested</td></tr>
<tr><td>Jabra Evolve2 65 Flex</td><td>headset</td><td>9495, 9497, 9507, 9509</td><td>battery, noise control, noise levels, modes on the button, equalizer, sidetone, automatic switch-off, pause music when taken off, voice prompts, voice language, call sound, mute reminder, busy light, button sounds, reject a waiting call</td><td>Not tested</td></tr>
<tr><td>Jabra Evolve2 75</td><td>headset</td><td>9433, 9435</td><td>battery, noise control, noise levels, modes on the button, equalizer, sidetone, automatic switch-off, pause music when taken off, on-head detection, voice prompts, voice language, call sound, mute reminder, mute when taken off, busy light, button sounds, reject a waiting call</td><td>Not tested</td></tr>
<tr><td>Jabra Evolve2 85</td><td>headset</td><td>9401, 9403</td><td>battery, noise control, equalizer, sidetone, automatic switch-off, pause music when taken off, on-head detection, voice prompts, voice language, call sound, mute reminder, mute when taken off, busy light, button sounds, reject a waiting call</td><td>Not tested</td></tr>
<tr><td>Jabra Evolve2 Buds</td><td>earbuds</td><td>9483, 9484</td><td>battery, noise control, noise levels, modes on the button, equalizer, sidetone, button functions, automatic switch-off, pause music when taken off, on-head detection, voice prompts, voice language, call sound, mute reminder, mute when taken off, answer when put on</td><td>Not tested</td></tr>
<tr><td>Jabra Speak2 75</td><td>speaker</td><td>9455, 9457</td><td>battery, equalizer, automatic switch-off, voice prompts, voice language, reject a waiting call, Bluetooth</td><td>Not tested</td></tr>
</table>
</div>

The same list is on [GitHub](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/devices/jabra.md).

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
