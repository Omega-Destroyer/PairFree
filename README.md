# PairFree: open-source app for earbuds and headphones, on Android, Windows and Linux

PairFree is a free, open-source app that controls wireless earbuds and headphones of many brands from one place, on **Android, Windows and Linux**. It
is an alternative to the Soundcore, Bose Music, JBL Headphones, Sony | Sound Connect, Galaxy Wearable, Nothing X, PeatsAudio (SOUNDPEATS), QCY,
1MORE, EarFun, Melomania (Cambridge Audio), Sennheiser Smart Control, Jabra Sound+, Skullcandy, HUAWEI AI Life, HONOR AI Space, HeyMelody (OnePlus and OPPO), Baseus,
Dell Audio, Fairbuds, Walker's Link, EPOS Connect, boAt Hearables and Goboult Amp apps, and a way to change AirPods and Pixel Buds settings on Android: noise cancelling, the equalizer, touch controls and more,
with no account and no internet.

## Why this project exists

- **Interoperability.** Earbuds and headphones are sold as ordinary Bluetooth devices, but the settings that make them worth buying live behind
  the maker's phone app. On a computer, or on a phone the maker did not plan for, they work as plain audio and nothing more. PairFree speaks the same
  control protocol the maker's app does, so the same settings work on Android, Windows and Linux.
- **One app for many devices.** Whoever owns earbuds from more than one maker, or a household that does, otherwise installs one app per brand, each
  with its own account, permissions, updates and look. PairFree gives every brand the same screens.
- **Your devices, your data.** No account, no analytics, no server in between, and on Android not even the internet permission. The settings of a
  device you own should not depend on a company's server or on an app that may one day be withdrawn.
- **In the open.** Every protocol is documented, the code is GPL-licensed, and the way the protocols were worked out, and why that is lawful
  interoperability work, is written down: see [Is this allowed?](#is-this-allowed).

## Now on Windows and Linux

**Almost none of these earbuds and headphones has an app for Windows.** Their settings (noise cancelling, the equalizer, touch controls) can only be
changed from a phone, and a PC is left with plain Bluetooth audio. PairFree for Windows and Linux changes that: one small program, no installer, that
does what the Android app does for the same earbuds, in a window made for a mouse, with a tray icon for the battery and quick switches.
[Everything about the Windows program is on its page](docs/WINDOWS.md), and [the Linux one's is here](docs/LINUX.md).

## Get it

| | |
|---|---|
| **Android** 12 or later | [F-Droid](https://f-droid.org/packages/io.github.omegadestroyer.pairfree/) or the [GitHub releases](https://github.com/Omega-Destroyer/PairFree/releases/latest) (the same signed APK) |
| **Windows** 10 or 11, 64-bit | `PairFree.exe` from the [GitHub releases](https://github.com/Omega-Destroyer/PairFree/releases/latest). Put it anywhere and run it. |
| **Linux**, 64-bit, with GTK 4 and BlueZ | `PairFree-<version>-linux-<x86_64 or aarch64>.AppImage` (no installation, its own GTK 4 and BlueZ) or `PairFree-<version>-linux-x86_64.tar.gz` (uses the system's libraries and has `install.sh`) from the [GitHub releases](https://github.com/Omega-Destroyer/PairFree/releases/latest). See [PairFree for Linux](docs/LINUX.md). |

Latest release: v0.45.0. Your earbuds must be paired in the phone's or computer's Bluetooth settings first. A few brands need a newer Android:
AirPods need Android 17, or one of the few phones on Android 16 that already open their settings channel
([AirPods and Beats](docs/devices/apple.md)); they are not on Windows or Linux.

## Why PairFree

- **No account, no internet.** Nothing to sign up for. The Android app does not even have the internet permission.
- **Nothing leaves your phone or computer** unless you share it yourself, such as a device report or an equalizer profile. No ads, no analytics, no
  crash reports. (The Windows and Linux programs ask once whether they may look for updates on GitHub, and do nothing else online.)
- **One app instead of a drawer full of them.** Every brand gets the same screens.
- **Light and quick.** About 8 MB on Android and 26 MB on Windows and Linux (7 MB to download for the Linux tarball), with no login and no server to wait for.
- **Open source** (GPL-3.0), with every protocol documented and tested, and reproducible Android builds.
- **Your look.** Four are built in, and they follow through the screens, the device drawings and the widget (below).
- **Your equalizer, as files.** Save your own curves, and export and share them.

## What it controls

Each model shows only what it has:

- Battery for each earbud and the case.
- Noise control: off, noise cancelling, transparency or ambient sound, with their scenes and levels.
- The equalizer: the brand's presets, your own curves and saved profiles, and on many models each band's frequency and Q.
- Touch controls: what each tap and hold does on each earbud, and turning touch off.
- Game mode, two devices at once, LDAC and LE Audio.
- The ear tip fit test and a seal check, find my earbuds, voice prompts and water drain.
- Hearing tests that turn what you hear into an equalizer curve, and an A/B sound finder that tunes a curve by asking which of two sounds you prefer.
- Settings only one brand has, such as Sony's speak-to-chat, Bose's listening modes, JBL's TalkThru or the AirPods' Conversation Awareness.

## On Android

<p>
  <img src="docs/screenshots/android-home.png" width="250" alt="Home: battery for each earbud and the case, noise control and scenes, the sound profile and quick switches">
  <img src="docs/screenshots/android-sound.png" width="250" alt="Sound: the equalizer with a saved profile">
</p>

Home shows the battery and the quick switches; Sound is the equalizer. Controls (touch controls) and Device (the earbuds' own settings, the tests and the
report) are the other two tabs. Screenshots with a SOUNDPEATS H3, using replies recorded from real earbuds.

Outside the app, a **home screen widget** and a **status notification** switch noise control and equalizer profiles without opening it:

<p>
  <img src="docs/screenshots/widget.png" width="400" alt="The home screen widget: the battery and buttons for noise control and equalizer profiles">
  <img src="docs/screenshots/notification.png" width="400" alt="The status notification: the battery and buttons for noise control and game mode">
</p>

## On Windows

<p>
  <img src="docs/screenshots/windows-home.png" width="420" alt="PairFree on Windows, Home: battery, noise control and quick switches">
  <img src="docs/screenshots/windows-sound.png" width="420" alt="PairFree on Windows, Sound: the equalizer with its graph and profiles">
</p>

The same screens and the same earbuds' settings, laid out for a window: a sidebar for the tabs, a draggable equalizer graph, and a tray icon with the
battery and a menu for noise control and equalizer profiles. Settings live in one readable file, `PairFree.toml`, beside the program. It needs Windows 10
(version 1809) or 11 and the earbuds paired in Windows' Bluetooth settings; every brand is there except AirPods and the Beats on Apple's chips, which
Windows gives programs no way to reach. See [PairFree for Windows](docs/WINDOWS.md).
On Windows, the Bose QuietComfort Ultra Headphones (2nd Gen) can also be set over their USB-C cable.

## On Linux

New in 0.23.0, contributed by [@YoannDev90](https://github.com/YoannDev90) ([pull request #94](https://github.com/Omega-Destroyer/PairFree/pull/94)): the same
screens and the same earbuds' settings, drawn with GTK 4, on X11 and Wayland, with a tray icon on desktops that show one and the settings in one readable file
under `~/.config/pairfree/`. Download `PairFree-<version>-linux-x86_64.AppImage` from the releases, make it executable and run it: it carries its own
GTK 4, BlueZ and Cairo, so there is nothing to install. Or download `PairFree-<version>-linux-x86_64.tar.gz`, unpack it and run `./PairFree`, or run
`./install.sh`, which checks the libraries it needs (apt, dnf, zypper and pacman are known; missing ones are installed through `sudo` after asking) and installs
PairFree to `~/.local` with a menu entry (no root needed for the files). Or, in a terminal, the one-liner, pinned to a release's tag, which fetches that
installer from this repository and, with it, that release's tarball and its signature, and installs only when the signature verifies against PairFree's
release key:

```
curl -fsSL https://raw.githubusercontent.com/Omega-Destroyer/PairFree/v0.45.0/tools/install_linux.sh | sh
```

The tarball needs GTK 4 and BlueZ, which every mainstream desktop has; the AppImage brings both with it. The earbuds must be paired in the system's Bluetooth settings.
It talks to the earbuds over BlueZ, both the classic serial channel most brands use and Bluetooth LE command services.

**Left out for now:** QCY (its protocol is read one characteristic at a time, which the Linux build does not do yet), AirPods and the Beats on
Apple's chips, Bose over USB-C. The Bluetooth LE scan is there, so JBL, Sennheiser and Baseus models that need it and Skullcandy's
Qualcomm models can be found. Stock GNOME shows no tray icons without an extension, and without a tray, closing the window ends
PairFree. A JBL Endurance Peak 4 has been tried on real earbuds with an earlier build; the release builds were checked to start on Ubuntu 24.04, Debian 13 and
Fedora 44. [PairFree for Linux](docs/LINUX.md) has the details.

## Looks

The screens, the device drawings and the widget follow the look you choose: Studio (dark, the default), Studio Light, **Material You** (your phone's own
colours; on Windows, its accent colour; on Linux, its light or dark setting) and **Sketchbook** (hand-drawn). A new look is one file added by pull request ([docs/LOOKS.md](docs/LOOKS.md)).

<p>
  <img src="docs/screenshots/look-studio-light.png" width="250" alt="The Studio Light look">
  <img src="docs/screenshots/look-material-you.png" width="250" alt="The Material You look">
  <img src="docs/screenshots/look-sketchbook.png" width="250" alt="The Sketchbook look">
</p>

## Supported brands

Each brand has a page listing every model PairFree knows and what works on each. Most models have not been tried on real earbuds yet: their support
comes from the brands' own apps, other open-source projects and the reports of people who own them, and each page says which ones have been tried.

<!-- devices-summary:start (generated by tools/device_pages.py; do not edit) -->
| Brand | Models | Tried on real earbuds |
|-------|--------|-----------------------|
| [SOUNDPEATS](docs/devices/soundpeats.md) | 88 | Air4 Pro, Air5 Pro+, Aura Nebula, C30, Clip1, H3, POP Clip2, T3 Pro, TRUEFREE Clip C10 |
| [Soundcore (Anker)](docs/devices/soundcore.md) | 83 | AeroClip, Liberty 4 NC, Life Note 3i, Note 3i, Life Tune, Tune, Life Tune XR, Motion+, P30i, R50i NC, Q20I, Sleep A20, Space A40, soundcore H30i, soundcore P42i |
| [Samsung Galaxy Buds](docs/devices/samsung.md) | 16 | Buds FE, Buds3 Pro |
| [Sony](docs/devices/sony.md) | 25 | ULT WEAR, WF-1000XM5, WF-1000XM6, WF-C500, WH-1000XM2, WH-1000XM4, WH-XB910N, WI-C100 |
| [Bose](docs/devices/bose.md) | 22 | QC Ultra 2 HP, QuietComfort Earbuds (2024), QuietComfort Headphones |
| [JBL](docs/devices/jbl.md) | 112 | Endurance Peak 4, Live Buds 3, TUNE BUDS, Tour One M3, Tour Pro 3, Wave Beam 2, Wave Buds 2 |
| [AirPods and Beats](docs/devices/apple.md) | 30 | AirPods Max 2, AirPods Pro 2 (USB-C), AirPods Pro 3 |
| [Nothing and CMF](docs/devices/nothing.md) | 26 | CMF Buds 2a, CMF Buds Neo, CMF Buds Pro 2, Nothing Ear, Nothing Ear (3) (B201), Nothing Ear (open), Nothing Headphone (1), Nothing Headphone (a) |
| [Google Pixel Buds](docs/devices/pixel.md) | 5 | Pixel Buds Pro |
| [QCY](docs/devices/qcy.md) | 194 | QCY H3 Pro, QCY MeloBuds N30, QCY MeloBuds N65, QCY MeloBuds Pro, QCY T13 ANC2, QCY T18 |
| [1MORE](docs/devices/1more.md) | 48 | — |
| [EarFun](docs/devices/earfun.md) | 27 | — |
| [Cambridge Audio](docs/devices/cambridge.md) | 8 | — |
| [OnePlus, OPPO and realme](docs/devices/oneplus.md) | 119 | OPPO Enco Buds2 Pro, OnePlus Buds 4, OnePlus Nord Buds 3 Pro, realme Buds Air7, realme Buds T200 Lite, realme Buds T300, realme Buds T310 |
| [Sennheiser](docs/devices/sennheiser.md) | 29 | Momentum 4 Wireless, Momentum 5 Wireless |
| [Jabra](docs/devices/jabra.md) | 34 | Jabra Elite 7 Active, Jabra Elite 85t, Jabra Elite Active 75t |
| [Skullcandy](docs/devices/skullcandy.md) | 56 | — |
| [Huawei](docs/devices/huawei.md) | 49 | FreeBuds 5i, HUAWEI Eyewear 2 |
| [Baseus](docs/devices/baseus.md) | 140 | Baseus Bass BC1 |
| [Dell Audio](docs/devices/dell.md) | 9 | EB525 |
| [Fairphone](docs/devices/fairbuds.md) | 5 | — |
| [Moondrop](docs/devices/moondrop.md) | 80 | Space Travel 2, MOONDROP PILL |
| [Yandex](docs/devices/yandex.md) | 1 | — |
| [Beyerdynamic](docs/devices/beyerdynamic.md) | 22 | — |
| [Teufel](docs/devices/teufel.md) | 24 | — |
| [Motorola](docs/devices/motorola.md) | 8 | moto buds 2 |
| [KZ](docs/devices/kz.md) | 2 | — |
| [Xiaomi](docs/devices/xiaomi.md) | 36 | — |
| [TOZO](docs/devices/tozo.md) | 189 | — |
| [Walker's](docs/devices/walkers.md) | 15 | Suppressor |
| [EPOS](docs/devices/epos.md) | 22 | C20 |
| [HONOR](docs/devices/honor.md) | 91 | HONOR Earbuds 3 Pro |
| [boAt](docs/devices/boat.md) | 80 | Airdopes 800 |
| [GOBOULT](docs/devices/goboult.md) | 30 | — |
| [Technics](docs/devices/technics.md) | 9 | — |
| [HOCO](docs/devices/hoco.md) | 39 | — |
| [Lenovo](docs/devices/lenovo.md) | 16 | — |
| [Shokz](docs/devices/shokz.md) | 25 | — |
| [Philips](docs/devices/philips.md) | 93 | Philips TAT3509 |
| [UGREEN](docs/devices/ugreen.md) | 14 | UGREEN ClipBuds Pro2 |
| [Edifier](docs/devices/edifier.md) | 231 | — |
| [Vivo](docs/devices/vivo.md) | 21 | — |
| [Denon](docs/devices/denon.md) | 4 | Denon PerL Pro |
| **Total: 43 brands** | **2177** | **84 tried** |
<!-- devices-summary:end -->

## Help add your model

Own earbuds or headphones that are not marked as tried? One report from you adds your model for everyone. A **device report** is a short text listing what your
earbuds say they can do and what they answered, with serial numbers and addresses hidden. It lets the project confirm your model works, correct settings that
differ, and credit you in [CONTRIBUTORS.md](CONTRIBUTORS.md).

**To send one:**

1. Connect your earbuds in PairFree and open the **Device** tab.
2. Tap **Copy device report**.
3. [Open a new issue](https://github.com/Omega-Destroyer/PairFree/issues/new) and paste it. Say what worked and what did not.

If PairFree cannot connect, the connect screen has **Copy connection report**: paste that instead. If your earbuds are paired but PairFree does not list them
at all, the same screen has **Missing your earbuds?**: pick the device and it copies what Android says about it (the address and your name masked) for the issue.

### Record from the official app

Want to help more? If the brand's own app works with your earbuds, PairFree can record what that app sends when you change a setting, which shows exactly how
to set it. In PairFree, open the Device tab and tap **Record from the official app**; it walks you through it in about ten minutes, with no computer. It reads
the Bluetooth log only on your phone and the report it makes has no names or addresses. **Do not attach the Android bug report itself to the issue**: issues
are public, and a bug report holds far more than Bluetooth messages.

## Translating PairFree

PairFree's text is in one file, and a translation is a copy of it with the texts changed; the app then offers the language by itself. A partial translation works:
what it lacks shows in English. See [docs/TRANSLATING.md](docs/TRANSLATING.md).

## For developers

How it is built, what is in the repository, running the tests and the PC probe: [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md). The design is in
[docs/DESIGN.md](docs/DESIGN.md) and each brand's protocol in `docs/<brand>/PROTOCOL.md`.

## Brand websites

<!-- site-links:start (generated by tools/gen_site.py; do not edit) -->
Each brand also has a page on the [web site](https://omega-destroyer.github.io/PairFree/):

- [Open-source SOUNDPEATS app (a PeatsAudio alternative)](https://omega-destroyer.github.io/PairFree/open-source-soundpeats-app/)
- [Open-source Soundcore app (for Anker Soundcore earbuds)](https://omega-destroyer.github.io/PairFree/open-source-soundcore-app/)
- [Open-source Bose app (a Bose Music alternative)](https://omega-destroyer.github.io/PairFree/open-source-bose-app/)
- [Open-source JBL Headphones app alternative](https://omega-destroyer.github.io/PairFree/open-source-jbl-app/)
- [Open-source Sony headphones app (a Sound Connect alternative)](https://omega-destroyer.github.io/PairFree/open-source-sony-app/)
- [Open-source Galaxy Buds app (without Galaxy Wearable)](https://omega-destroyer.github.io/PairFree/open-source-galaxy-buds-app/)
- [Open-source AirPods app for Android (noise control and settings)](https://omega-destroyer.github.io/PairFree/open-source-airpods-beats-app/)
- [Open-source Nothing X app alternative (Nothing Ear and CMF Buds)](https://omega-destroyer.github.io/PairFree/open-source-nothing-app/)
- [Open-source Pixel Buds app (for Android phones that are not Pixels)](https://omega-destroyer.github.io/PairFree/open-source-pixel-buds-app/)
- [Open-source QCY app alternative](https://omega-destroyer.github.io/PairFree/open-source-qcy-app/)
- [Open-source 1MORE app alternative](https://omega-destroyer.github.io/PairFree/open-source-1more-app/)
- [Open-source EarFun app alternative (EarFun Audio)](https://omega-destroyer.github.io/PairFree/open-source-earfun-app/)
- [Open-source Cambridge Audio Melomania app alternative](https://omega-destroyer.github.io/PairFree/open-source-cambridge-app/)
- [Open-source Sennheiser Smart Control alternative](https://omega-destroyer.github.io/PairFree/open-source-sennheiser-app/)
- [Open-source Jabra Sound+ alternative](https://omega-destroyer.github.io/PairFree/open-source-jabra-app/)
- [Open-source Skullcandy app alternative](https://omega-destroyer.github.io/PairFree/open-source-skullcandy-app/)
- [Open-source Baseus app alternative](https://omega-destroyer.github.io/PairFree/open-source-baseus-app/)
- [Open-source Dell Audio app alternative](https://omega-destroyer.github.io/PairFree/open-source-dell-app/)
- [Open-source Fairbuds app alternative](https://omega-destroyer.github.io/PairFree/open-source-fairbuds-app/)
- [Open-source Moondrop app alternative](https://omega-destroyer.github.io/PairFree/open-source-moondrop-app/)
- [Open-source HUAWEI AI Life alternative for FreeBuds](https://omega-destroyer.github.io/PairFree/open-source-huawei-app/)
- [HeyMelody and realme Link alternative for earbuds](https://omega-destroyer.github.io/PairFree/open-source-oneplus-app/)
- [Open-source Alice AI alternative](https://omega-destroyer.github.io/PairFree/open-source-yandex-app/)
- [Open-source Beyerdynamic app alternative](https://omega-destroyer.github.io/PairFree/open-source-beyerdynamic-app/)
- [Open-source Teufel Go alternative](https://omega-destroyer.github.io/PairFree/open-source-teufel-app/)
- [Open-source Moto Buds alternative](https://omega-destroyer.github.io/PairFree/open-source-motorola-app/)
- [Open-source KZ Audio alternative](https://omega-destroyer.github.io/PairFree/open-source-kz-app/)
- [Open-source Xiaomi Earbuds alternative](https://omega-destroyer.github.io/PairFree/open-source-xiaomi-app/)
- [Open-source TOZO Tech alternative](https://omega-destroyer.github.io/PairFree/open-source-tozo-app/)
- [Open-source Walker's Link alternative](https://omega-destroyer.github.io/PairFree/open-source-walkers-app/)
- [Open-source EPOS Connect alternative](https://omega-destroyer.github.io/PairFree/open-source-epos-app/)
- [Open-source HONOR AI Space alternative](https://omega-destroyer.github.io/PairFree/open-source-honor-app/)
- [Open-source boAt Hearables alternative](https://omega-destroyer.github.io/PairFree/open-source-boat-app/)
- [Open-source Goboult Amp alternative](https://omega-destroyer.github.io/PairFree/open-source-goboult-app/)
- [Open-source Technics Audio Connect alternative](https://omega-destroyer.github.io/PairFree/open-source-technics-app/)
- [Open-source hoco.music alternative](https://omega-destroyer.github.io/PairFree/open-source-hoco-app/)
- [Open-source Smart Wearable+ or Smart Wearable alternative](https://omega-destroyer.github.io/PairFree/open-source-lenovo-app/)
- [Open-source Shokz alternative](https://omega-destroyer.github.io/PairFree/open-source-shokz-app/)
- [Open-source Philips Headphones alternative](https://omega-destroyer.github.io/PairFree/open-source-philips-app/)
- [Open-source UGREEN alternative](https://omega-destroyer.github.io/PairFree/open-source-ugreen-app/)
- [Open-source Edifier Connect alternative](https://omega-destroyer.github.io/PairFree/open-source-edifier-app/)
- [Open-source vivo TWS alternative](https://omega-destroyer.github.io/PairFree/open-source-vivo-app/)
- [Open-source Denon Headphones alternative](https://omega-destroyer.github.io/PairFree/open-source-denon-app/)
<!-- site-links:end -->

## Is this allowed?

PairFree exists so that devices you own work with the systems you use, and so that one app can replace many. To do that it speaks the same Bluetooth
protocol each maker's own app speaks, which the project learns by studying how those devices and apps behave. The project believes this is lawful, and
says why in the open, because the law recognises it:

- **Reverse engineering for interoperability is lawful in the places most of its users and authors live.** In the European Union the Software
  Directive (2009/24/EC, Articles 5(3), 6 and 8) lets a lawful user study a program and decompile it where that is needed to make an independent program
  work with it, and makes contract terms that say otherwise void. Canada's Copyright Act (section 30.61) has an interoperability exception, and in the United States
  courts have held that studying software to build compatible products is fair use (*Sega v. Accolade*, *Sony v. Connectix*), a view the Supreme
  Court's *Google v. Oracle* decision supports for reusing an interface so that others can work with a platform.
- **Facts about how a device works are not owned.** A command number, or which byte means which noise mode, is a fact. PairFree publishes facts about
  protocols and writes its own code from them; it does not copy anyone's expression.
- **Nothing that belongs to a maker is in this repository.** No app code, libraries, firmware images, keys or credentials. Apps are read on the authors' own
  computers, outside the repository. PairFree's programs call no maker's servers and need no account, and they never send firmware-update or
  factory-reset traffic without your explicit confirmation in that moment.
- **Names identify, they do not endorse.**

[docs/LEGAL.md](docs/LEGAL.md) says what the project does and does not do; it is not legal advice, and
laws differ by country. **If you represent a maker and think something here is yours to protect, please open an issue and say what and where**: it will
be read promptly and anything that is your protected material will be removed. And if you publish official documentation or an open control protocol,
PairFree will use it and credit you.

PairFree is an independent project. It is not affiliated with or endorsed by SOUNDPEATS, Anker, Samsung, Sony, Bose, Harman (JBL), Apple, Nothing (and its
CMF brand), Google, QCY, 1MORE, EarFun, Cambridge Audio, Sennheiser, Jabra, Skullcandy, Huawei, Honor, OnePlus, OPPO, Baseus, Dell, Fairphone, Moondrop, Yandex, Beyerdynamic, Teufel, Motorola, KZ, Xiaomi, TOZO, Walker's, EPOS, boAt, GOBOULT, Technics, HOCO, Lenovo, Shokz, Philips, UGREEN, Edifier, vivo/iQOO or Denon.

## Credits

- [LibreBuds](https://github.com/librebuds/librebuds), [HuaweiPods](https://github.com/Nshpiter/HuaweiPods) (both GPL-3.0-or-later) and
  [OpenFreebuds](https://github.com/melianmiko/OpenFreebuds) by MelianMiko (GPL-3.0; facts only): the settings of the newer Huawei earbuds.
- [OpenSCQ30](https://github.com/Oppzippy/OpenSCQ30) by Kyle Scheuing (GPL-3.0-or-later): the
  Soundcore protocol, model list and per-model features that PairFree's Soundcore support is
  ported from. Code ported from it says so where it is.
- [FFmpeg](https://ffmpeg.org) (LGPL-2.1-or-later), whose SBC encoder (from BlueZ's SBC codec) PairFree's
  mono SBC encoder for the Soundcore Sleep A30's sounds is ported from (`SbcEncoder.kt`).
- [GalaxyBudsClient](https://github.com/timschneeb/GalaxyBudsClient) by Tim Schneeberger (GPLv3):
  the Galaxy Buds protocol, model list, per-model features and state layouts that PairFree's
  Samsung support is ported from. Code ported from it says so where it is.
- [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge) (AGPL-3.0): its Sony support,
  used with real headphones, confirms the Sony messages PairFree reads from Sony's app, and its
  notes give the Sony model names and table sets. Facts only; none of its code is in PairFree.
- [bosectl](https://github.com/aaronsb/bosectl) by aaronsb (MIT): what works on Bose headphones
  without Bose's cloud, the payload layouts and real replies from seven Bose models, which PairFree's
  Bose support checks against Bose's own app.
- [JblTray](https://github.com/emperorbug46/JblTray) by emperorbug46 (MIT): the noise control,
  battery and feature frames it recorded from a JBL Tune Flex 2, and that its Bluetooth LE side
  answers on the classic address, which PairFree's JBL support checks against JBL's own app.
- [JBL-Headphones-App](https://github.com/FajkPes/JBL-Headphones-App) by FajkPes: the replies it
  recorded from a JBL Tune 720BT. Facts only; it has no licence, and none of its code is in PairFree.
- [LibrePods](https://github.com/kavishdevar/librepods) by LibrePods contributors (GPL-3.0-or-later):
  Apple's accessory protocol, the AirPods models and how to open their channel on Android, which
  PairFree's AirPods support is ported from. Code ported from it says so where it is.
- [MagicPodsCore](https://github.com/steam3d/MagicPodsCore) by Aleksandr Maslov and Andrei Litvintsev
  (GPL-3.0): the AirPods setting values it confirms, and the Beats and AirPods Max models. Facts only;
  none of its code is in PairFree.
- [nada](https://github.com/chukfinley/nada) by chukfinley and [nadamas](https://github.com/ezvk/nadamas)
  by ezvk, a fork of [something-x](https://github.com/SoaOaoS/something-x) by SoaOaoS (all MIT): the
  Nothing and CMF protocol as they read it from Nothing X and tried it on real earbuds, which PairFree's
  Nothing support checks against Nothing X itself.
- [pbpctrl](https://github.com/qzed/pbpctrl) by Maximilian Luz (MIT or Apache-2.0): the Pixel Buds Pro's
  Maestro service, its framing and channels, as used with a Pixel Buds Pro. PairFree's HDLC framing
  follows its code.
- [OpenControl for Pixel Buds Pro 2](https://github.com/tedsluis/opencontrolpixelbudspro2) by tedsluis
  (AGPL-3.0): what recordings of a Pixel Buds Pro 2 show, such as the EQ write and the RPC ids. Facts
  only; none of its code is in PairFree.
- [OpenQCY-Desktop](https://github.com/GiorgioRafael/OpenQCY-Desktop) by GiorgioRafael (MIT): the
  messages it recorded from a QCY MeloBuds N70, which PairFree's QCY support checks against QCY's own
  app.
- [Quicky](https://github.com/hui1601/Quicky) by hui1601: QCY's product list and the features of each
  model, and its protocol notes. Facts only; it has no licence, and none of its code is in PairFree.
- [OpenNura](https://github.com/jamesy0ung/opennura) by jamesy0ung (GPL-3.0): a cross-check on the
  authentication required for Denon PerL settings. No code or device credentials were used.
- [IBM Plex](https://github.com/IBM/plex) fonts, and for the Sketchbook look [Fredoka](https://github.com/hafontia/Fredoka-One) and [Nunito](https://github.com/googlefonts/nunito) (all SIL Open Font License 1.1).

## License

GNU General Public License, version 3 or (at your option) any later version
(GPL-3.0-or-later). See `LICENSE`.

The Galaxy Buds code in `android/protocol/src/main/kotlin/io/github/omegadestroyer/pairfree/protocol/samsung/`
is ported from GalaxyBudsClient, which is licensed under version 3 of the GPL only, so those
files are GPL-3.0-only. The app built with them is shared under version 3.

The Linux tarball links to GTK 4, GLib, Cairo, Pango and BlueZ's library, which your system provides; PairFree does not ship them. The AppImage
bundles those libraries, each under its own license.

The Android app uses one library besides AndroidX and Kotlin: [hiddenapibypass](https://github.com/LSPosed/AndroidHiddenApiBypass) by LSPosed (Apache-2.0),
which lets it open the AirPods' Bluetooth channel on phones where Android hides the needed socket (see the note under the
[AirPods and Beats table](docs/devices/apple.md)).
