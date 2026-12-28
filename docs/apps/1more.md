---
layout: page
title: "Open-source 1MORE app alternative"
description: "PairFree is a free, open-source Android, Windows and Linux app that controls 1MORE earbuds and headphones without 1MORE's app: no account, no internet access."
permalink: /open-source-1more-app/
---

PairFree is a free, open-source Android, Windows and Linux app that controls 1MORE earbuds and headphones without 1MORE's app: no account, no internet access.

PairFree does not need 1MORE's own app to run, but only one app can hold the control connection to the earbuds at a time, so close 1MORE's own app first.

## What you can control

Each model shows only the settings it has:

- Battery for each earbud and the case, and noise control: the kind of noise cancelling and of transparency.
- The equalizer: the model's preset sounds and, on models with one, a curve of your own; spatial audio.
- What a double and a triple tap do, two devices at once, and the connection mode.
- The NANO's light, and finding a lost earbud.

## On Windows and Linux too

Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program (no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings. 1MORE is covered.

PairFree for Linux is the same program, drawn with GTK 4 and a system-tray icon. It needs GTK 4 and BlueZ, with the earbuds paired in the system's Bluetooth settings. The few models it cannot open yet are listed in [docs/LINUX.md](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/LINUX.md).

<p><img src="https://omega-destroyer.github.io/PairFree/screenshots/android-home.png" width="250" alt="PairFree on Android: Home"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/android-sound.png" width="250" alt="PairFree on Android: Sound"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/windows-home.png" width="420" alt="PairFree on Windows: Home"></p>

## 1MORE models

PairFree knows 48 1MORE models. No model of this brand has been tried on real earbuds with PairFree yet; support comes from the brand's own app and reports.

1MORE support is read from 1MORE's own app. It has not been tried with PairFree yet.

If your model is not marked as tried, a device report from you adds it: see [how to help](https://github.com/Omega-Destroyer/PairFree#help-add-your-model).

## What works on each 1MORE model

<div style="overflow-x:auto">
48 models by their Bluetooth name, from 1MORE's own product list as 1MORE's app downloads it (fetched once on 2026-10-18). 2 of them go through Tuya's platform instead, which PairFree does not control.

<b>Tested</b>: tried with PairFree. <b>Not tested</b>: from 1MORE's app and product list alone. A device report from any model helps (<a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Help add your model</a>).

<table>
<tr><th>Model</th><th>Product</th><th>Type</th><th>Noise control</th><th>Also</th><th>Status</th></tr>
<tr><td>1MORE Aero</td><td><code>ES903</code></td><td>Earbuds</td><td>ANC (adaptive, strong, mild, wind), transparency (pass-through)</td><td>two devices, spatial audio, pause when taken out, voice commands, EQ presets, custom EQ, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE AERO Q32</td><td><code>AERO Q32</code></td><td>Earbuds</td><td>ANC, transparency</td><td>game mode, LDAC, two devices, spatial audio, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE ColorBuds 2</td><td><code>ES602</code></td><td>Earbuds</td><td>ANC, transparency</td><td>spatial audio, pause when taken out, EQ presets, touch controls</td><td>Not tested</td></tr>
<tr><td>1MORE ComfoBuds 2</td><td><code>ES303</code></td><td>Earbuds</td><td>—</td><td>game mode, spatial audio, pause when taken out, EQ presets, custom EQ, touch controls</td><td>Not tested</td></tr>
<tr><td>1MORE ComfoBuds Mini</td><td><code>ES603</code></td><td>Earbuds</td><td>ANC (strong, mild, wind), transparency</td><td>pause when taken out, sleep detection, touch controls</td><td>Not tested</td></tr>
<tr><td>1MORE ComfoBuds Pro</td><td><code>ES901</code></td><td>Earbuds</td><td>ANC (strong, mild, wind), transparency</td><td>spatial audio, pause when taken out, EQ presets, touch controls</td><td>Not tested</td></tr>
<tr><td>1MORE EVO</td><td><code>EH902</code></td><td>Earbuds</td><td>ANC (adaptive, strong, mild, wind), transparency (pass-through, voice enhancement)</td><td>LDAC, two devices, pause when taken out, voice commands, EQ presets, custom EQ, touch controls</td><td>Not tested</td></tr>
<tr><td>1MORE Fit</td><td><code>EF906</code></td><td>Earbuds</td><td>—</td><td>game mode, two devices, spatial audio, pause when taken out, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE Fit SE</td><td><code>EF606</code></td><td>Earbuds</td><td>—</td><td>spatial audio, custom EQ, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE G50</td><td><code>G50</code></td><td>Headphones</td><td>—</td><td>game mode, LDAC, two devices, spatial audio, EQ presets, custom EQ</td><td>Not tested</td></tr>
<tr><td>1MORE HQ20</td><td><code>HQ20</code></td><td>Headphones</td><td>—</td><td>game mode, two devices, hear your own voice, volume limit, EQ presets, custom EQ</td><td>Not tested</td></tr>
<tr><td>1MORE HQ31</td><td><code>HQ31</code></td><td>Headphones</td><td>ANC, transparency</td><td>game mode, LDAC, two devices, spatial audio, EQ presets, custom EQ</td><td>Not tested</td></tr>
<tr><td>1MORE HQ36</td><td><code>HQ36</code></td><td>Headphones</td><td>ANC, transparency</td><td>game mode, LDAC, two devices, EQ presets, custom EQ</td><td>Not tested</td></tr>
<tr><td>1MORE HQ51</td><td><code>HQ51</code></td><td>Headphones</td><td>ANC, transparency</td><td>game mode, LDAC, two devices, spatial audio, EQ presets, custom EQ</td><td>Not tested</td></tr>
<tr><td>1MORE HQ60</td><td><code>HQ60</code></td><td>Headphones</td><td>ANC, transparency</td><td>game mode, LDAC, two devices, spatial audio, EQ presets, custom EQ</td><td>Not tested</td></tr>
<tr><td>1MORE NANO</td><td><code>S200</code></td><td>Headphones</td><td>—</td><td>two devices, EQ presets</td><td>Not tested</td></tr>
<tr><td>1MORE PistonBuds Pro</td><td><code>EC302</code></td><td>Earbuds</td><td>ANC (strong, wind), transparency</td><td>game mode, spatial audio, pause when taken out, EQ presets, custom EQ, touch controls</td><td>Not tested</td></tr>
<tr><td>1MORE PistonBuds PRO Q30</td><td><code>EC305</code></td><td>Earbuds</td><td>ANC (adaptive, strong, mild, wind), transparency</td><td>game mode, two devices, spatial audio, EQ presets, custom EQ, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE Q12</td><td><code>Q12</code></td><td>Earbuds</td><td>—</td><td>game mode, two devices, EQ presets, custom EQ, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE Q21</td><td><code>Q21</code></td><td>Earbuds</td><td>ANC, transparency</td><td>game mode, LDAC, two devices, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE Q22</td><td><code>Q22</code></td><td>Earbuds</td><td>ANC, transparency</td><td>game mode, LDAC, two devices, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE Q50</td><td><code>Q50</code></td><td>Earbuds</td><td>ANC (strong, mild, wind), transparency</td><td>game mode, LDAC, two devices, pause when taken out, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE S-31</td><td><code>S-31</code></td><td>Earbuds</td><td>—</td><td>EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE S10AI</td><td><code>S10AI</code></td><td>Earbuds</td><td>—</td><td>game mode, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE S10S</td><td><code>S10S</code></td><td>Earbuds</td><td>—</td><td>game mode, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE S11</td><td><code>S11</code></td><td>Earbuds</td><td>—</td><td>game mode, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE S12</td><td><code>S12</code></td><td>Earbuds</td><td>—</td><td>game mode, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE S15</td><td><code>S15</code></td><td>Earbuds</td><td>—</td><td>game mode, LDAC, two devices, spatial audio, EQ presets, custom EQ, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE S20</td><td><code>S20</code></td><td>Earbuds</td><td>—</td><td>game mode, LDAC, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE S20NOVA</td><td><code>S20NOVA</code></td><td>Earbuds</td><td>—</td><td>game mode, LDAC, two devices, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE S20PRO</td><td><code>S20PRO</code></td><td>Earbuds</td><td>—</td><td>game mode, LDAC, two devices, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE S20Ultra</td><td><code>S20Ultra</code></td><td>Earbuds</td><td>—</td><td>game mode, LDAC, two devices, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE S21</td><td><code>S21</code></td><td>Earbuds</td><td>—</td><td>game mode, LDAC, two devices, spatial audio, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE S21Air</td><td><code>S21Air</code></td><td>Earbuds</td><td>—</td><td>game mode, LDAC, two devices, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE S22</td><td><code>S22</code></td><td>Earbuds</td><td>—</td><td>game mode, LDAC, two devices, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE S22Ultra</td><td><code>S22Ultra</code></td><td>Earbuds</td><td>—</td><td>game mode, LDAC, two devices, EQ presets, touch controls (each earbud)</td><td>Not supported (Tuya)</td></tr>
<tr><td>1MORE S25</td><td><code>S25</code></td><td>Earbuds</td><td>—</td><td>game mode, LDAC, two devices, spatial audio, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE S31</td><td><code>S31</code></td><td>Earbuds</td><td>—</td><td>spatial audio, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE S32</td><td><code>S32</code></td><td>Earbuds</td><td>—</td><td>game mode, EQ presets, touch controls</td><td>Not tested</td></tr>
<tr><td>1MORE S51</td><td><code>S51</code></td><td>Earbuds</td><td>—</td><td>game mode, two devices, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE S52</td><td><code>S52</code></td><td>Earbuds</td><td>—</td><td>—</td><td>Not supported (Tuya)</td></tr>
<tr><td>1MORE S70</td><td><code>S70</code></td><td>Earbuds</td><td>—</td><td>game mode, two devices, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE S90</td><td><code>S90</code></td><td>Earbuds</td><td>ANC (adaptive, strong, mild, wind), transparency (pass-through, voice enhancement)</td><td>game mode, LDAC, two devices, pause when taken out, EQ presets, touch controls (each earbud)</td><td>Not tested</td></tr>
<tr><td>1MORE SonoFlow</td><td><code>HC905</code></td><td>Headphones</td><td>ANC, transparency</td><td>two devices, EQ presets, custom EQ</td><td>Not tested</td></tr>
<tr><td>1MORE SonoFlow QC30</td><td><code>SonoFlow QC30</code></td><td>Headphones</td><td>ANC, transparency</td><td>game mode, LDAC, two devices, spatial audio, EQ presets, custom EQ</td><td>Not tested</td></tr>
<tr><td>1MORE SonoFlow S</td><td><code>HC905S</code></td><td>Headphones</td><td>ANC, transparency</td><td>game mode, LDAC, two devices, spatial audio, EQ presets, custom EQ</td><td>Not tested</td></tr>
<tr><td>1MORE SonoFlow SE</td><td><code>HC306</code></td><td>Headphones</td><td>ANC, transparency</td><td>two devices, EQ presets, custom EQ</td><td>Not tested</td></tr>
<tr><td>1MORE Z30</td><td><code>Z30</code></td><td>Earbuds</td><td>—</td><td>—</td><td>Not tested</td></tr>
</table>
</div>

The same list is on [GitHub](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/devices/1more.md).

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
