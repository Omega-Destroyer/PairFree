# Contributing

PairFree controls earbuds and headphones of many brands, on Android, Windows and Linux. The same guide covers
all of them: a change usually touches one brand's folders, and the shared code only when the
change is about a screen or a protocol both brands use.

## The most useful thing: a device report

Every model needs one person to connect it with PairFree. Open the **Device** tab, tap
**Copy device report**, and paste the whole report into a new issue with the "Device report"
template. The report is already masked: it holds no serial number or Bluetooth address.

A report is most useful when it includes:

- The model name as printed on the box
- The Bluetooth name the earbuds show when pairing
- The firmware version the official app shows, if you know it
- The full report, unedited
- Your phone or computer and its operating system

A maintainer files it under `data/<brand>/reports/` as `<model>_<firmware>.txt` and adds the
model to `data/<brand>/devices.json` when it is missing. The standalone
`python tools/probe.py` is for SOUNDPEATS only; the Device tab works for every brand.

## Trying a setting

On SOUNDPEATS, the probe can send one SET command so you can check that a setting takes effect:

```
python tools/probe.py --mac AA:BB:CC:DD:EE:FF --set 0311 02
```

Command numbers and values are in `data/soundpeats/commands.json`. On the other brands, use the
app's own controls and the device report. Stick to things you can hear or see and undo, like
noise control or game mode. Never send a factory reset, a reboot or a firmware command unless
the person holding the earbuds has explicitly agreed.

## Adding a model

1. Add the model to `data/<brand>/devices.json`, with the name and the identifiers the earbuds
   advertise. Do not invent values: take them from a report or from the brand's own app.
2. Add its row to `docs/devices/<page>.md`, or run the brand's table generator
   (`tools/gen_<brand>_table.py`) where it has one. `tools/device_pages.py` writes the summary
   tables in the README.
3. If the model needs a drawing, add its outline under `tools/device_art/<brand>/` and run
   `tools/gen_device_art.py`; do not edit the generated SVGs by hand.
4. Add a test vector to `data/<brand>/test_vectors.json` when the model's frames differ from
   the ones already covered.
5. Run the tests below. A model whose settings are not known yet is still useful: add it as
   report-only rather than guessing.

## Adding a brand

A brand is a folder and a driver; the app finds it through the registry. Start from a small
brand with the same kind of channel (for example `Fairbuds` for Bluetooth LE or `Dell` for a
serial channel), then work through this list:

1. **The data.** Create `data/<brand>/` with `commands.json`, `devices.json` (a brand whose
   models are not a table may leave it out), `rows.json` (the words of its settings: names of
   strings in `values/strings.xml`), `test_vectors.json` where the frames differ, and `reports/`.
   Command numbers and wire constants must be generated from these files, never typed into
   Kotlin by hand. The brand's words for finding the earbuds go in `data/identify.json`.
   `docs/ADDING_A_VENDOR.md` is the full runbook (the research package, `tools/new_brand.py`,
   `tools/check_research.py`, the wiring test and the gap audit); read it first.
2. **The protocol.** Write `docs/<brand>/PROTOCOL.md`: transport, frames, commands, equalizer
   and what the official app does. `docs/UPSTREAM.md` says where the brand's app and the
   open-source projects it was checked against differ.
3. **The code.** Add `<Brand>.kt` in `android/core/src/main/kotlin/io/github/omegadestroyer/pairfree/brands/`.
   It holds a `BrandSpec` (how to recognize the earbuds, which model they are, how the channel
   opens) and a `BrandDriver` (what to send and how to read the answers). Add the `Maker`
   entry and its identification rules in `android/protocol/src/main/kotlin/.../Identify.kt`, then
   register the spec in `Brands.ALL` in `BrandDriver.kt`. Nothing else in the app names a brand:
   the screens, the widget and the desktop apps use the shared state.
4. **The drawing.** Add outlines under `tools/device_art/<brand>/` and generate
   `assets/devices/<brand>/` with `tools/gen_device_art.py`.
5. **The pages.** Add `docs/devices/<page>.md` with the model table between the generated
   markers, and a `tools/gen_<brand>_table.py` if the table is generated. Add the brand to
   `BRANDS` in `tools/gen_site.py` and to `tools/gen_social_preview.py`, then run
   `python tools/gen_site.py`; the site pages, the README brand links and the social preview
   are checked by tests.
6. **The tests.** Add protocol vectors and driver tests under `android/protocol/src/test/`
   (or the app's tests under `android/app/src/test/` when the change is Android-only). Add a
   device report test under `tools/` when the report has a new shape.

A brand that is not tried on real earbuds is welcome: say so in `docs/devices/<page>.md` and in
the brand's `notes` in `tools/gen_site.py`, and mark the models as not tested. A wrong claim is
worse than a missing feature.

## Code

- Read `docs/DEVELOPMENT.md` for the build, then the brand's `docs/<brand>/PROTOCOL.md`.
- Take command numbers from `data/<brand>/*.json`. Do not retype them.
- Any code that builds or parses frames needs a test that runs the brand's
  `data/<brand>/test_vectors.json`.
- Keep a brand's code in its own file. Shared code changes belong in `android/core` or
  `android/protocol` only when more than one brand needs them.
- Do not send reset, reboot or firmware commands without an explicit confirmation from the
  person holding the earbuds.
- Before pushing, run:

  ```
  python -m unittest discover -s tools -v
  cd android && ./gradlew :protocol:test :core:test :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
  ```

  The desktop tests run on their own platform: `./gradlew -p ../desktop :windows:mingwX64Test` on
  Windows, and `./gradlew -p ../desktop :linux:linuxX64Test` on Linux (it needs GTK 4 and BlueZ; see
  `docs/LINUX.md`). `python tools/verify_all.py` runs every step it can.

## What does not belong here

- Decompiled code from the official app
- Vendor SDKs or code copied from them
- Firmware images or APKs
- The key the official app uses to talk to its server
- A model or a setting invented without a report or the brand's own app behind it

Write from the protocol description. If the description is missing something, open an issue and
say what you found and how.
