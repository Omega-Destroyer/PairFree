# PairFree for Windows, Linux and macOS: the plan

Windows is released from 0.16.0 as `PairFree.exe`; Linux from 0.23.0 as a tarball, with an AppImage added after 0.30.0. [WINDOWS.md](WINDOWS.md) and [LINUX.md](LINUX.md) are the
users' pages. Both are the same shared code with a shell of their own: `desktop/windows` (Win32, GDI+, WinRT) and `desktop/linux` (GTK 4, BlueZ,
contributed by YoannDev90 in [pull request #94](https://github.com/Omega-Destroyer/PairFree/pull/94)). macOS is the only desktop platform still
to come.

Approved by the owner on 2026-11-16. Phase 0 (the spike) is done: `desktop/spike/RESULTS.md`. This file is the plan the later phases follow;
change it when a decision changes.

## Context

PairFree began as an Android app. The owner wanted Windows and macOS versions, and Linux followed from a contributor's port: one portable EXE,
very light, settings in a readable file beside it, tray behaviour, the same looks, every Android function, self-update from GitHub, and a code
base where a new brand or feature is written once.

Owner's answers (2026-11-16): a **native EXE** is preferred, and the desktop UI **need not copy the Android screens**: looks and colours carry over,
the layout is redesigned for a mouse. **No Mac** is available, so Windows comes first and the Mac build follows from a GitHub Actions Mac runner,
tested by users. Update check: **ask once on first run**.

### What the code looks like today (read 2026-12-02, PairFree 0.23.1; the sizes are approximate)

| Part | State |
|---|---|
| `android/protocol` | about 47,000 lines, 22 brands, plain Kotlin, **no `java.*`/`android.*` imports**, built with the `kotlin.jvm` plugin. |
| `android/core` | 5,745 lines: brand specs and drivers, equalizer, capture, Bluetooth interfaces, look and string tables, shared by Android and desktop. |
| `android/app` | about 14,500 lines: the Compose screens, plus Android's Bluetooth, widget, notification and quick-settings tile. |
| `desktop` | about 10,700 lines: protocol and core built natively, the shell and UI toolkit, the Windows and Linux shells, and the app. macOS has no shell yet. |
| UI | The Compose screens use foundation only (no Material). Looks are data (`data/looks/*.json`, `generateLooks`); device art is generated vector drawables from `tools/gen_device_art.py`. |
| Text | about 2,570 strings in one `strings.xml`, with desktop overrides where a computer's wording differs. |

## Recommendation (requirement 11): Kotlin, compiled natively

**Kotlin Multiplatform, with the desktop apps built by Kotlin/Native** (`mingwX64` for Windows, `macosArm64`/`macosX64` for Mac).

- It is the only choice that keeps the 28,000 lines of protocol code, the brand files, the tables and their tests as **one copy**. Rust, C# or C++
  would give a fine EXE but mean a second copy of every brand, kept in step by hand for ever: the opposite of requirement 10.
- Kotlin/Native makes a real executable with no runtime to install. Compose on Windows needs a bundled Java runtime (40-60 MB, 150-300 MB RAM),
  which fails requirements 1 and 2; and since the desktop UI is being redesigned anyway, sharing the Android screens is worth little.
- Measured in phase 0 with every brand linked in: a 10.8 MB EXE, its window after 0.27 s, 18 MB of private memory. The finished app will be somewhat larger.

**Risk to settle first:** Kotlin's Windows native target has the lowest support tier and no ARM64 Windows build (ARM PCs run the x64 EXE emulated).
Phase 0 is a spike that must pass before anything else is built. Fallback if it fails: the same shared modules on a bundled Java runtime with Compose.

## Design

### 1. Modules (requirement 10)

Two Gradle builds over one set of sources (decided when phase 1 began, 2026-11-16). The Android build is what F-Droid reproduces, so it stays a
plain Android build: making its modules multiplatform would bring the Kotlin/Native toolchain into it. The desktop build is its own
(`desktop/`, run with Android's wrapper: `gradlew.bat -p ..\desktop <task>`) and compiles the same source folders; nothing is copied.

```
android/protocol  the protocol sources and tests (JVM); tables.gradle.kts holds the generate*Tables tasks for both builds
android/core      everything about the app that is not a screen or an OS call, plain Kotlin (JVM here)
android/app       Compose screens + Android's Bluetooth, widget, notification and tile
desktop/protocol  the same protocol sources built for Windows and Linux (Kotlin Multiplatform; macOS later)
desktop/core      the same core sources
desktop/shell     settings, strings, looks and device drawings, common to every desktop system
desktop/ui        the desktop screens and PairFree's own small drawing toolkit
desktop/windows   Win32 window, tray, GDI+ drawing, Winsock and WinRT Bluetooth, audio, updater
desktop/linux     GTK 4 window and StatusNotifier tray, BlueZ serial and GATT (contributed)
desktop/app       PairFree.exe (Windows) and PairFree (Linux)
desktop/macos     to come: AppKit window, menu bar item, CoreGraphics/CoreText, IOBluetooth/CoreBluetooth
desktop/spike     phase 0's EXE, kept until desktop/windows replaced it
```

- `core` takes, from `android/app`: `brands/` (specs and drivers; `BrandSpec.open` returns a description of the channel instead of opening an
  Android socket), `eq/`, `capture/`, `ControlLink`, `EarbudsConnection` and `Hub` minus their Android calls, profiles, settings keys, report
  privacy, look specs, the device art table, and the string table. It defines the few interfaces each OS fills in: `Transport` (serial channel by
  service UUID, GATT, scan, paired list), `SettingsStore`, `TonePlayer`, `Clipboard/Files`, `SystemColors`.
- The generators stay the single source: `tables.gradle.kts` is applied by both builds; `generateLooks` writes a common `LookSpec`;
  `tools/gen_device_art.py` gains a second output, a compact path table in `core` that the desktop toolkit draws with the look's seven role colours
  (Android keeps its drawables); a new `generateStrings` turns `strings.xml` into a Kotlin table for desktop.
- Tests stay on the JVM (JUnit, in the Android build); the desktop build's `:protocol:compileKotlinMingwX64` is the check that the shared sources
  hold no JVM-only call, and a handful of smoke tests run natively.
- A new brand after this: its `protocol` package, one `brands/` file, its data and strings. No per-OS code unless it needs a new kind of transport.

### 2. Desktop UI

Redesigned for a window and a mouse, **one implementation in Kotlin for every desktop system**: a small toolkit in `desktop/ui` (panel, button,
choice, switch, slider, list, text field, dialog, EQ graph) drawn through a `Canvas` interface that Windows and Linux back with their own
drawing calls; macOS will add a third. Drawing it ourselves is what the looks require anyway (hairlines, Sketchbook's shadows and uneven corners); the look's `shape` and
`type` tokens are honoured in the toolkit as they are in `ui/Components.kt`.

**The layout the owner approved from mock-ups on 2026-11-16** (eight boards: the four screens, nothing connected, the tray, and Home in Studio
Light and Sketchbook):

- **Window:** 840 by 720 to start with, resizable, with the system's title bar buttons and PairFree's icon (the Android launcher icon's dot and
  two arcs, also the tray icon).
- **Sidebar, 216 wide, on every screen:** the paired devices PairFree supports, each a button with its state on one line ("Connected") and its
  batteries on the next, never wrapping: `L 100%  R 100%  C 84%`, with a percent sign where the model reports percent and step bars where it
  reports fifths or tenths. Under them the connected device's four screens (Home, Sound, Controls, Device) in place of Android's bottom tabs.
  At the foot: Look, Language ("Same as Windows" first) and the version with the update state.
- **Home:** two columns. Left: the battery panel (left, case, right with their drawings, percent and bar) and noise control (Off, Cancelling,
  Transparency as one control; the scenes or levels under it in **one row** of equal buttons). Right: the sound profile with a small curve and
  "Open equalizer", and the quick switches. Keys 1, 2 and 3 switch the noise mode while the window is in front.
- **Sound:** the profile chips; the graph across the full width with the band buttons under it; under that, side by side, the selected band
  (gain, slider, minus and plus) and the preamp. Hearing test, Import file, Export file and Save profile are buttons at the top right. A point is
  dragged, or moved with the wheel over its band, or with the arrow keys; right-click resets it.
- **Controls:** left and right earbud **side by side** in two columns, a row per gesture with a drop-down in each column, so there is no
  left/right switch; groups (Taps, Slides, During calls) and rows come from the model as on Android, one column for one-sided headphones. Touch
  controls on/off under it, Reset gestures at the top right.
- **Device:** two columns of panels. Left: the earbuds' settings (connection, prompts and power, find and fit, and the brand's rows). Right: This
  app (what the close button does, minimise to the tray, start with Windows, low battery notice), Updates (the check at start, Check now, where
  the settings file is) and Maintenance (device report, factory reset behind its confirmation).
- **Nothing connected:** the open case drawing, the paired devices with Connect buttons, a model that cannot work on this system listed as "Not
  supported" with one line of why (AirPods on Windows), Bluetooth settings, and the privacy line.
- **Tray:** the icon's tooltip is the batteries; its menu has the device and batteries, Noise control, Sound profile, Disconnect, Open PairFree
  and Exit. A low-battery notice shows once per charge.
- **Looks:** Studio, Studio Light and Sketchbook as on Android; Material You's file becomes "System" (Windows' accent colour and dark or light
  mode, macOS' likewise), through `SystemColors`. System was listed in the mock-ups but not drawn.
- Persian and other right-to-left languages mirror as `ui/Direction.kt` does; the system shapes the text.
- Screen readers: UI Automation on Windows needs its own provider code. Planned after the first release; said openly until then.

### 3. Windows shell (requirements 1, 3, 4)

- One `PairFree.exe`: fonts, art and strings compiled in; no installer, no registry, single instance.
- `PairFree.ini`-style settings as **TOML** in `PairFree.toml` beside the EXE: readable, commented, and it holds lists (EQ profiles) where INI
  cannot. Sections: `[app]` (language, look, close behaviour, update check), `[window]`, `[device."AA:BB:CC:…"]` (last EQ sent, choices),
  `[[profile]]`. Written atomically; unknown keys kept. If the folder cannot be written, it says so and uses `%APPDATA%\PairFree`.
- Window: minimise goes to the taskbar; the close button does what `close = "tray" | "exit"` says (asked the first time); a "minimise to tray"
  setting; optional start with Windows (a Startup shortcut, removable) and start minimised.
- Tray icon: battery in the tooltip, and a menu with noise control, EQ profile, connect/disconnect, open, exit. This is the desktop's equivalent of
  the Android widget and status notification, with a low-battery toast.

### 4. Bluetooth on each system

| Channel | Windows | Linux | macOS |
|---|---|---|---|
| Classic serial (most brands) | Winsock Bluetooth sockets by service UUID | BlueZ RFCOMM, with the channel from SDP | IOBluetooth RFCOMM |
| Bluetooth LE (JBL, QCY, some Sennheiser) | WinRT GATT, called through COM from Kotlin | BlueZ GATT (`AcquireNotify` and `WriteValue`) | CoreBluetooth |
| L2CAP (AirPods, PSM 0x1001) | Not available to programs (phase 0); see 4.1. | Not implemented; see [LINUX.md](LINUX.md) | IOBluetooth has L2CAP, but macOS itself talks to AirPods; likely nothing to add |
| Paired devices, connect audio ("Use for sound") | Windows device enumeration and audio endpoint APIs | BlueZ's paired-device list | IOBluetooth |

Hearing test, fit test tone and the A30 upload need audio output and a second serial channel: WASAPI/waveOut, `pactl` with `paplay`, `pw-play`
or `aplay`, and CoreAudio behind `TonePlayer`.

Android-only items and their desktop form: widget and notification → tray; "Record from the official app" → left out (owner: almost no vendor
has a Windows app); Fast Pair and Find Hub → left out; the Samsung LDAC reminder → a note that Windows chooses the codec; the hidden-API and Android 17
notes → not shown.

#### 4.1 AirPods and Beats on Windows: not supported (owner, 2026-11-16)

Phase 0 confirmed that Windows gives programs no L2CAP channel (every connect fails with error 10050), so AirPods and Apple-chip Beats cannot be
controlled without a kernel driver. The one known driver, MagicPods' MagicAAP, needs Secure Boot off and test mode, or a root certificate with
Defender's protection off and Windows' driver policy removed, and states no interface for other programs. The owner decided not to link to it.
The Windows app shows "not available on Windows" for these models with one line of why, and the supported-devices pages say AirPods have no
Windows support. A possible future feature if a clean way appears.

#### 4.2 Codec panel: left out (owner, 2026-11-16)

Phase 0 read the codec from Windows' A2DP trace provider (AAC, 48 kHz, 16 bit for the H3), but the event is only written when a stream stops,
carries no bit rate, and needs administrator rights or membership of Performance Log Users. Too little for a feature; left out, as is any
changing of codecs (replacement audio drivers are not something PairFree links to). A possible future feature if Windows offers a proper call.
The earbuds' own codec switches (LDAC, aptX Lossless, sound quality, LE Audio) stay as brand settings, with a note that Windows chooses the codec.

### 5. Text (requirement 8)

`strings.xml` stays the one file translators work from. A small `strings_desktop.xml` (and `values-<code>/strings_desktop.xml`) holds **only** the
entries whose wording differs on a computer, under the same keys ("your phone" → "your computer"); desktop reads the override first. An
`android_only="true"` mark on entries the desktop never shows. `tools/test_translations.py` changes: the override file is allowed, every override
key exists in the main file, and a string that names the phone or Android must have an override or the mark. `docs/TRANSLATING.md` explains it.

### 6. Updates (requirement 9)

- First run asks once; "Check now" is always in About. Only `api.github.com/repos/<owner>/<name>/releases/latest` (the repository the build came from) and that release's
  assets are contacted, through the system's own HTTPS (WinHTTP, NSURLSession) or, on Linux, `curl`/`wget`: no network library in the program. Android stays without internet.
- The download is checked against a signature made with a release key of the owner's (public half in the program) before anything is replaced.
- The Linux installer (`tools/install_linux.sh`, `docs/LINUX.md`) has its own network use, apart from the update check: run without an unpacked release
  beside it, it downloads that version's `PairFree-<version>-linux-x86_64.tar.gz` and its `.sig` from GitHub's release files and nothing else, and installs only
  when the signature verifies against the same release key (public half embedded in the script; `openssl`, same 64-byte ECDSA P-256 / SHA-256 file as the EXE's).
  Every release signs the tarball with `tools/release_signing.py sign` as it signs the EXE, and uploads both `.sig` files.
- Windows swap: download `PairFree.exe.new`, rename the running EXE to `.old`, move the new one in, restart, delete `.old`. `PairFree.toml` is never touched.
- Linux swap: download the tarball and its `.sig`, check with `openssl`, extract only `PairFree-<version>/PairFree` (refusing any other layout), write
  `PairFree.new` without following a symlink and fsync it, rename the running program to `.old`, move the new one in, restart, delete `.old`. A
  root-owned copy in `/usr/bin` is not replaced; the screen says the folder is not writable and points at the installer. An AppImage is mounted
  read-only, so that copy downloads the AppImage and its `.sig`, checks it the same way and replaces the AppImage file (`$APPIMAGE`); Gear Lever and
  AppImageUpdate use the `.zsync` but do not check the signature.
- The hard rule in [DESIGN.md](DESIGN.md) is reworded: "the *Android* app never requests the internet permission; the desktop apps contact GitHub's release API only".
- No Authenticode certificate (owner): the EXE shows Windows' SmartScreen warning on first run, and `docs/WINDOWS.md` says how to get past it.
- 64-bit only (owner): Windows 10 1809 or later and Windows 11, x64; ARM PCs run it emulated.

### 7. Releases (requirement 7)

One version number for Android, Windows and Linux. The tag builds the APK as before (F-Droid unchanged), `PairFree.exe` on Windows (the same
file name in every release: the version is in the program's About and in the release's tag), and the Linux tarball and AppImage. The AppImage is built
by `tools/package_appimage.py` on Ubuntu 22.04, carries its own GTK 4 and BlueZ, and is published with its `.zsync` for Gear Lever and AppImageUpdate.
The Mac app (`PairFree.app`, zipped: macOS needs a bundle for the Bluetooth permission text; unsigned, so users right-click > Open) will come from a
GitHub Actions Mac runner when phase 6 starts. `tools/test_version.py` covers the desktop version constant. README, site and F-Droid text name the
platforms; device pages say per brand what a platform lacks (AirPods on Windows and Linux).

## Status (2026-12-02; Windows and Linux are released)

Windows is released from 0.16.0 and Linux from 0.23.0. Built and tried on a real SoundPEATS H3 under Windows 11:

- `desktop/` is a build of its own over the shared sources (`protocol`, `android/core`): modules `protocol`, `core`, `shell` (settings file,
  strings table, looks table, device drawings, the generated words of the setting rows and gestures), `ui` (the toolkit, the screens),
  `windows` (GDI+ canvas, window, tray, Winsock RFCOMM, paired-device search, file dialogs, clipboard), `app` (`PairFree.exe`).
- The toolkit builds a tree of widgets each frame and lays it out; it is immediate in spirit, not a retained tree as first planned. Screen-reader
  support (UI Automation) will need a tree of its own and waits, as the plan said.
- Screens: Home (battery, noise control, quick switches, the brand's Home rows), Sound (the shared equalizer: profiles, draggable graph, bands,
  preamp, save, delete, import and export files), Controls (SOUNDPEATS gestures, Soundcore touch controls, other brands' rows), Device
  (connection switches, prompts, find, the brand's rows, device report to the clipboard, factory reset), Settings (language, look, close and
  minimise choices). Every brand's rows come from the drivers, with the words from the same shared lookup the Android screens use (`Rows.words` in `android/core`, data in
  `data/<brand>/rows.json`, `docs/ROWS_CLEANUP.md`); the gesture and side names are generated by `tools/gen_label_words.py`.
- Shell: tray icon with battery tooltip and a menu (noise control, disconnect, open, exit), close button asks once (tray or exit), minimise to the
  tray, start minimised, single instance, the app icon drawn from the launcher icon's shapes, window position kept.
- Tests with tones (2026-11-17): the fit test (the earbuds run it; tried on the H3), the seal check and the hearing test (tones through waveOut; the
  system volume goes to the top for the test and back, read and set through the audio endpoint interfaces; a test does not start while sound
  plays). The tones themselves have not been listened to by anyone yet.
- Bluetooth LE (2026-11-17): the Windows Runtime's GATT and advertisement APIs called as plain COM from Kotlin (`WinRt.kt`, `WinRtGatt.kt`,
  `WinRtScan.kt`), behind the same `Transport` the Android app uses. Tried on the H3's LE side with `PairFree.exe --le-probe ADDRESS`: services and
  characteristics listed, a read (device name, battery), a subscription whose events arrived (the H3 answered a GAIA frame written to its command
  characteristic), and an advertisement scan (5 devices with names and manufacturer data). No LE brand has been tried: JBL's, QCY's and Sennheiser's
  link classes and finders are written from the Android ones and untested; Sennheiser's bonding relies on Windows pairing when an encrypted
  characteristic is read. Windows lists only classic devices when asked for paired ones, so an LE-only pairing (JBL's LE Audio models) does not show in the
  sidebar yet.
- Linux (0.23.0, contributed): GTK 4 window, StatusNotifier tray, BlueZ RFCOMM and GATT, `PairFree-<version>-linux-x86_64.tar.gz` with an
  `install.sh` that checks the libraries and the release signature. The JBL Endurance Peak 4 was tried on real earbuds (batteries, noise control and
  the rest, live). The LE scan is missing, so QCY, Skullcandy's Qualcomm models and the fallback for JBL, Sennheiser and Baseus cannot open; Bose
  over USB-C is Windows-only; there is no update check yet. [LINUX.md](LINUX.md) is the users' page.
- Not yet: AirPods (Windows gives programs no L2CAP, and Linux has no implementation of their settings channel), the A30 sleep upload, the brands'
  touch controls beyond SOUNDPEATS and Soundcore (they come as rows), right-to-left mirroring, the look's own fonts, screen readers on Windows,
  macOS. On Linux: the LE scan, and therefore QCY, Skullcandy's Qualcomm models and the fallback for JBL, Sennheiser and Baseus, plus Bose over USB-C Sennheiser's BTD 700 dongle and Jabra's Link 390 dongle.

## Phases (each on its own short branch, merged when it works)

0. **Spike, the go/no-go**: **done** 2026-11-16, go (`desktop/spike/RESULTS.md`). Drawing was done with GDI+, whose bindings Kotlin/Native ships;
   Direct2D or GDI+ was decided in phase 2 after trying Persian text and the equalizer graph.
1. **Shared modules**: **done** 2026-11-16. The desktop build compiles `protocol`; `core` was extracted from `android/app` with no change in the Android app's behaviour
   (all tests, lint, a 0.14.0 comparison on the emulator). The desktop layout was approved from mock-ups on 2026-11-16 (section 2).
2. **Windows shell**: **done**. Toolkit, looks, strings, TOML settings, tray, window behaviour, single instance.
3. **Windows, serial brands**: **done**. Every screen for the brands on classic serial channels, tried on the H3, Air5 Pro+ and Space A40; EQ, profiles,
   controls, device report, hearing and fit tests.
4. **Windows, Bluetooth LE brands** (JBL, QCY, Sennheiser LE): **implemented, no LE brand tried on Windows yet**.
5. **Updater**, release pipeline, docs (README, site, `docs/DESIGN.md`, a `docs/WINDOWS.md` for users), first Windows release: **done**, 0.16.0.
5b. **Linux** (contributed after phase 5): **done**, 0.23.0. GTK 4, BlueZ, the installer, the release tarball and [LINUX.md](LINUX.md).
6. **macOS**: **not started**. Backends in `desktop/macos`, built on a Mac runner (needs the owner's go-ahead to push the workflow), tested by users.

## Verification

- Every phase: `python -m unittest discover -s tools`; in the Android build `:protocol:test :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`;
  in the desktop build `:linux:linuxX64Test :windows:mingwX64Test`; plus the native build and its smoke tests. Phase 1 additionally proved Android
  was unchanged (test vectors, emulator screenshots against 0.14.0).
- Windows: run the EXE against the owner's three earbuds; each setting compared with the Android app on the same earbuds; settings file edited by
  hand and reloaded; tray, close and minimise paths; update swap rehearsed against a test release on a fork; a clean Windows 10 and 11 machine or VM.
- Linux: the JBL Endurance Peak 4 on real earbuds; the diagnostic executable's `channel`, `connect` and `gatt` commands; the installer with and
  without an unpacked release, and its signature check.
- Not checkable here: any Mac behaviour, ARM Windows, and every brand the owner has no earbuds for (as on Android: users' reports).

## Open points (owner)

- Pushing a GitHub Actions workflow for the Mac build when phase 6 comes.
- Screen readers on Windows need a UI Automation provider, which waits until after the first release.
- A Windows LE-only pairing (JBL's LE Audio models) does not appear in the sidebar yet, because Windows lists only classic devices as paired.
