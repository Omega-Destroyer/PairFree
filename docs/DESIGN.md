# PairFree app design

This records the design decisions made so far. It covers the Android app first.
iOS and Windows follow the same structure.

Screenshots of the built app are in `docs/screenshots/`, and the looks are
described below and in [LOOKS.md](LOOKS.md).

## Requirements

These came from the owner and are not up for trade.

- **Works with no network.** The app does not request the internet permission.
  That rules out server presets, cloud profiles and in-app firmware downloads.
- **Collects nothing.** No account, no analytics, no crash reporting. Settings and
  EQ profiles are stored on the phone and leave it only when the user exports a file.
- **Light on resources.** Low memory and CPU use matters more than download size.
  Under 10 MB is a target to aim for, not a limit.
- **Clean code and assets.** Our own code plus libraries under GPL-compatible
  licences (Apache 2.0, MIT, BSD). Nothing from any brand's official app: no code, no
  images, no fonts, no sounds.
- **One app for every brand.** (Owner, 2026-10-13.) The aim is a universal control app
  for any earbuds or headphones whose protocol can be worked out, so people with
  several pairs need one app. SoundPEATS comes first, then Soundcore (Anker), then Samsung
  Galaxy Buds. The screens
  stay the same for every brand; each model shows only the features it has. Each
  brand's protocol, model table, reports and drawings live in folders named after the
  brand (`docs/<brand>/`, `data/<brand>/`, `assets/devices/<brand>/`). Models nobody on
  the project owns come from owners' recordings, as for SoundPEATS. A feature only one brand
  has (3D sound on Soundcore, the fit test on SoundPEATS) shows on the earbuds that have it.
- **Clean vector art.** Device drawings are vectors. Their outlines may be traced
  from product photos so the proportions are right, but no photograph, logo, text or
  surface pattern goes into a drawing. The photos themselves never go into the
  repository or the app.

## Stack

- Kotlin with Jetpack Compose.
- The protocol code sits in its own module with no Android dependencies, so iOS can
  reuse it through Kotlin Multiplatform or reimplement it against
  `data/soundpeats/test_vectors.json`.
- Permissions: `BLUETOOTH_CONNECT`, and the old `BLUETOOTH` (a normal permission, no prompt; an MIUI phone on Android 12 refused the serial channel without it, issue #469). Add `POST_NOTIFICATIONS`, and what the companion
  device setup and the background connection need, when the notification ships. And for JBL
  alone, `BLUETOOTH_SCAN` with `neverForLocation` (owner, 2026-10-15): most JBL models take
  their settings over Bluetooth LE, and when their LE side does not answer on the paired
  address, the only way to find it is its advert (`docs/jbl/PROTOCOL.md` section 3). It is
  asked for only when the user opens a JBL model (and, since the owner's 2026-11-15 answer that Bluetooth LE may be used for any vendor whenever its app needs it, a Sennheiser model that Smart Control opens only over LE), the scan lasts at most 10 s, and connecting goes ahead without it where the direct way works. The LE address a scan finds is kept in the app's settings, for 10 minutes when it is random and 30 days when it is public, so a reconnect can skip the scan; only that address is kept, and it never goes in a connection report. JBL, Sennheiser, Baseus, Moondrop and Skullcandy's Qualcomm models use that memory. The owner allowed the
  same for QCY on 2026-10-18 ("still related to a Bluetooth permission"): QCY's earbuds are
  controlled over Bluetooth LE, and their advert names both the model and the LE side to connect to
  (`docs/qcy/PROTOCOL.md` section 2); SOUNDPEATS' QCY-built Capsule3 Pro and Pro+ are found the same way
  (`docs/soundpeats/PROTOCOL.md` section 10). Asked for only when the user opens QCY earbuds or one of those, under the same
  terms. Nothing else.

## Looks

The app ships with four looks (owner, 2026-11-16): Studio, the default; Studio Light; Material
You; and Sketchbook. A look is a skin: a palette, a pair of fonts, a shape language and a way of
drawing the devices. Every look uses the same screens, the same layout and the same
features. A feature never exists in one look only.

A look is one file, `data/looks/<id>.json`, and the build lists what the folder holds, so a
look is added by pull request as a translation is (`docs/LOOKS.md`). No screen holds a colour,
a font or a corner of its own: they come from the look (`ui/theme/Look.kt`), the device
drawings are re-inked in it (`ui/DeviceDrawing.kt`), and the home screen widget and the
notification's accent follow it (`widget/WidgetLook.kt`). The look is chosen on the connect
screen and on the Device tab, beside the language. A look with a dark and a light palette
follows the phone's dark mode.

### Studio

Dark, precise, made to feel like audio equipment.

| Role                | Value     |
|---------------------|-----------|
| Background          | `#101214` |
| Panel               | `#181B1F` |
| Raised panel        | `#1F2328` |
| Hairline            | `#2B3037` |
| Text                | `#E8E6E1` |
| Secondary text      | `#A0A5AD` |
| Label text          | `#8A9099` |
| Accent (amber)      | `#E6A23C` |
| Text on accent      | `#101214` |
| Destructive         | `#E88868` |

- Fonts: IBM Plex Sans for text, IBM Plex Mono for every number and for small
  capitalised labels. Both are under the SIL Open Font License and are bundled.
- Shape: 1 px hairlines, 4 to 6 px corner radius, no shadows.
- Selected state: amber fill with dark text for primary choices, amber outline and
  amber text for secondary ones.
- Device drawings: thin technical line art, 1.5 px stroke, with dashed centre lines.

### Studio Light

Studio on paper: the same fonts, hairlines and line drawings, light. Values in
`data/looks/studio-light.json`; the amber is darkened to `#8A5A00` so text in it passes 4.5:1.

### Material You

The phone's own colours (Android 12's wallpaper palette, read as system colours; the Material
library is not used), the phone's font, 20 px and 12 px corners, panels without outlines, labels
in sentence case. Dark and light, following the phone. Values in `data/looks/material-you.json`.

### Sketchbook

Owner, 2026-11-16: the fourth look, and the first that changes shapes and drawings and not only
colours (`docs/LOOKS.md`, A look that changes more than colours). Values in
`data/looks/sketchbook.json`, from the table below; panels are the card colour, dialogs white,
tracks and dividers the soft shadow colour.

Light, friendly, hand-drawn.

| Role                | Value     |
|---------------------|-----------|
| Background          | `#EEF3EF` |
| Card                | `#FBFCFA` |
| Text and ink        | `#33423F` |
| Outline             | `#4F625E` |
| Soft shadow         | `#C5D5CF` |
| Secondary text      | `#5B6B67` |
| Accent (teal)       | `#2B7670` |
| Highlight (peach)   | `#F2B8A0` |
| Teal tint           | `#D6E9E5` |
| Peach tint          | `#FBE6DA` |
| Destructive         | `#A4472E` |

- Fonts: Fredoka for headings, Nunito for text. Both SIL Open Font License, bundled.
- Shape: 2 px outlines, slightly uneven corner radii, hard offset shadows in the
  soft shadow colour.
- Selected state: teal fill with white text for primary choices, peach fill with a
  raised shadow for secondary ones.
- Device drawings: cartoon outlines with flat colour fills offset from the line. They are the
  same traced shapes as Studio's, drawn in the cartoon style by the app (`ui/DeviceDrawing.kt`):
  no centre lines, lines half again as heavy, the teal tint set 2.5 units off each shape, accents in peach.
- As built: corners differ by 30 % of their radius (14 px panels, 10 px controls); the hard shadow
  is 3 px, under panels, buttons and chosen chips; small labels are in sentence case.

### Rules for every look

- Touch targets are at least 44 px.
- Text contrast is at least 4.5:1.
- A selected state never relies on colour alone. It also changes fill, outline or weight.
- No gradients, blur or looping animation.

## Screens

These are the phone's screens. The Windows and macOS apps show the same things in a layout made for a window and a mouse:
`docs/DESKTOP.md`, section 2.

Four tabs along the bottom: Home, Sound, Controls, Device. One more screen shows
when nothing is connected.

### Not connected

- A drawing of an open case.
- Every paired device PairFree supports, of any brand (SoundPEATS, Soundcore, ...), each
  with a Connect button. The user picks a device, never a brand: PairFree works out the
  brand and model by itself (owner, 2026-10-13).
- A Language button, when the app has more than one language built in: the language's own name on it, and a list of
  the built-in languages to pick from, each by its own name, with "Same as the phone" first. The same button is on the
  screen that asks for Bluetooth access, before this one, and on the Device tab (owner, 2026-11-12;
  `docs/TRANSLATING.md`). The screens are drawn again in the chosen language at once.
- A button that opens the system Bluetooth settings.
- One line: "No account. No internet. Nothing leaves this phone."

### Home

Everything here fits without scrolling on a 390 by 844 screen.

1. Model name and connection state. A button to switch earbuds.
   Under it, only while PairFree's channel is open and the phone is not playing through the earbuds
   (connected but not Android's active output, or not connected for sound at all; issue #48): a panel
   saying so, with "Use for sound on this phone", which asks Android to connect and play through them
   (`AudioLinks.useForSound`; nothing goes to the earbuds). After a tap it also offers Bluetooth
   settings, for a phone that refuses or where nothing comes of it. It stays hidden whenever PairFree
   cannot tell (LE Audio, an output whose address Android hides).
2. Battery for left, case and right, each with a drawing, a percentage and a bar. Headphones
   and speakers report one battery: it shows once, named and drawn as the product, with a
   generic headphones or speaker drawing until the model has its own (owner, 2026-10-14).
   Earbuds that report their battery in steps rather than percent (fifths on the Space A40,
   tenths on some Soundcore models) show one bar per step, filled up to the level, and no
   number, as their own app does (owner, 2026-10-14). The model's data gives the number of
   steps, so any count works; a row that mixes bars and a percentage lines up.
3. **Active Noise Cancelling.** One control with three choices in this order:
   Off, Cancelling, Transparency.
   - Under Cancelling: the scene choices the earbuds report (Adaptive, Indoor,
     Outdoor, Traffic on the H3).
   - Under Transparency: the transparency levels the earbuds report.
4. Current sound profile with a small curve. Opens the equalizer.
5. Quick switches: game mode, two devices, in-ear detection, LDAC, 3D sound. Each shows only
   on earbuds that have it.

### Sound (equalizer)

**Graphic equalizer for any brand (2026-11-10, owner's request).** The Sound tab's graph, draggable bands, preset list and saved profiles are not
SoundPEATS-only: they are drawn from an `EqTarget`. A session or adapter that implements `BandEq` (`protocol/BandEq.kt`) gets all of it through one
generic target (`eq/BandEqTarget.kt`) and one opener (`eq/EqOpener.kt`: every brand is an `EqSource`, built in one `when`, with a key that says when the
screen must be opened again and a function that reads what the earbuds hold). `BandEq` takes any number of bands, which is what the earbuds or the model
report (three for Nothing's filters, five named bands for the Pixel Buds, nine for Galaxy Buds, ten for 1MORE and JBL, whatever a QCY or Sony model
lists, six on OnePlus and OPPO), and states only where a brand differs, each with a default: names for bands instead of frequencies
(`eqBandLabels`), the presets' curves where they are known and so drawn (`eqPresetGains`), the bands a preset-only model's profile lists use, a Stock
profile, whether the EQ is put back on connecting, whether the writes are confirmed, whether the earbuds report their custom curve.
OnePlus and OPPO implement it in their session; QCY, 1MORE, Nothing, Galaxy Buds and the Pixel Buds through adapters in `eq/BrandBandEqs.kt`, and Sony, JBL, Soundcore and EarFun in `eq/VendorBandEqs.kt` (2026-11-10, branch `feature/band-eq-brands`; checked by building and by the protocol tests only, not on a screen). What those four needed was one more flag, `eqReportsState` (EarFun's earbuds cannot report their EQ); the rest was already a default: Sony's queued messages are the frames (`SonyBandEq.encode`), JBL's calibration and three write families stay in its session, Soundcore's HearID block is passed on from the latest state. Still on their own targets: SoundPEATS and its Capsule (master gain, preamp, the model's base curve, bands that differ from preset to preset), which are the table-driven origin the generic screen was modelled on. **Update, same day:** SoundPEATS and the Capsule moved too, through `CurveBandEq` (`protocol/CurveBandEqs.kt`): the generic now carries a base curve (`eqBaseBands`: frequency, Q and base gain per band), fixed bands, a master gain, complete presets of their own (`eqPresetBands`) and a preamp, and the screen's "which profile is on the earbuds" test compares curves instead of one brand's payloads. A brand with a whole-curve parametric write drops in by giving a layout and a `writeCurve`. `CurveBandEqTest` checks every SoundPEATS model's layout and frames against the model table's own.

**Fit test (2026-11-10).** `protocol/FitTest.kt`: a session whose earbuds run the test themselves implements `FitTest`; the brand's driver names it (`BrandDriver.fitTest`, `brands/`). Which brands have one, and which hearing tests exist, is in `docs/FIT_AND_HEARING_TESTS.md`.


- Profile chips: built-in presets, the user's saved profiles, and New.
- A response graph:
  - dB scale on the left.
  - Band frequencies along the bottom, abbreviated (31, 62, 125, 250, 500, 1k,
    2k, 4k, 8k, 16k). The selected band's label is highlighted.
  - The selected point is larger and can be dragged up and down.
- A row of band buttons to pick a band, each showing its current gain.
- For the selected band: its name and gain, a slider, and minus and plus buttons.
  Dragging the point, moving the slider and tapping the buttons all do the same thing.
- Preamp with minus and plus buttons. The protocol carries a master gain with every
  band write.
- Save profile on its own full-width line.
- Hearing test, where the brand's app has one: tones at each frequency from loud to quiet, I hear it, then the result
  saved as a profile and applied. The screen says it turns media volume up for the test and back after.
- Import file and Export file side by side under it.

The band count and frequencies are data, not layout. The screen must work with
whatever the connected model needs. The labels above are the official app's
generic custom layout. The H3's is 50, 160, 350, 800, 1.6k, 2.8k, 4.6k, 8k, 12k and
17k, from -6 to +6 dB in whole dB.

Gain range (owner, 2026-12-23, after a report that SOUNDPEATS Engine 4 can use 12 dB): each brand offers the range its vendor's app offers, per model, not one number for all. The range may be asymmetric (`BandEq.eqLowestDb` and `eqHighestDb`, `EqLayout.userMinDb` and `userMaxDb`): Dell -6 to +4, Cambridge Audio -9 to +3, Moondrop earbuds -12 to +3. The audit is `eq-range-vendor-apps` in `data/completeness.json`; SOUNDPEATS' own apps allow only -6 to +6 on every model. Per product: Moondrop's catalogue entries with a gain range (`eq_min_db`, `eq_max_db` in `data/moondrop/commands.json`) override the route's default; Jabra's bands each have their own maximum (`EqLayout.bandLimitsDb`, the screen's range is the largest and each band is held to its own). Beyond the apps by the owner's choice (2026-12-24): SOUNDPEATS models whose own presets reach 12 dB offer 12, and Soundcore's A3909 family keeps 12 where its app offers 6.

Gain steps (owner, 2026-11-13): the gains are in dB and move in the step the earbuds' wire takes, which the brand's `BandEq` states
(`eqGainStepDb`): half a dB for SOUNDPEATS (the layout's frames carry hundredths of a dB), Soundcore models whose values are tenths of a dB,
Nothing and CMF (the filters' gains are floats), the Pixel Buds (Google's own sliders move in halves) and Melomania Connect (tenths of a dB on
the wire); a whole dB for every other brand, whose wire holds whole units or whose half steps are not known. The slider, the buttons and
a drag on the graph move by that step; a saved profile or an imported file with halves on a whole-dB brand is rounded to the step. A hearing
test or the A/B finder works in whole dB.

**Frequency and Q (owner, 2026-11-29, from a user's request).** Where a brand's equalizer write carries each band's frequency and Q, the user may
change both (`BandEq.eqTuning`, `eqTunedFrames`; `protocol/EqTuning.kt`):

| Brand | Models | Q | Notes |
|---|---|---|---|
| SOUNDPEATS | every model with an equalizer, the Capsule3 Pro among them | 0.1 to 12 (its own tables reach 12) | a band carries its base gain with it |
| EarFun | every model with an equalizer | 0.1 to 10 | |
| 1MORE | models with a custom curve | 0.1 to 10 | the earbuds report where their bands are |
| JBL | the A2, protocol 4, Realtek and Airoha writes | 0.1 to 10; whole numbers from 1 on the plain A2 write | the earbuds report their bands; JBL's calibration is worked out from the moved curve |
| Baseus | the filter-row models and the Bowie MH1 | 0.1 to 10 | |
| TOZO | the products with the senior equalizer (unified protocol, not Airoha chips) | none: the frequency only, over the app's 91-value grid from 20 Hz to 12.8 kHz | the app has no Q control for this curve, so the Q byte the earbuds report goes back as it came (`EqTuning.qFixed`) |
| Skullcandy | the Airoha models | 0.1 to 10 | the curve is read back with its bands |
| Skullcandy | the BES models | 0.1 to 5.4 (Q is one byte) | defaults are the app's five bands at Q 0.91 |
| Skullcandy | Bragi's parametric equalizer, where it has five bands | 0.1 to 10 | the same defaults |
| QCY | the models whose control panel gives a Q and that answer for their parametric equalizer | 0.1 to 10 | defaults are the panel's frequencies and Q |
| Dell | every product with an equalizer | 0.1 to 10 | Airoha stored settings, as the vendor app writes them; defaults are its five bands at Q 1 |
| Jabra | the models on the Gnp channel (`13/7D`; the older Qualcomm GAIA models write gains only) | 0.25 to 8 (its device definitions) | defaults are the bands the earbuds first reported (see below) |
| Moondrop | the earbuds with the GAIA equalizer (feature 5), Airoha ones included | 0.1 to 10 | defaults are the bands the earbuds first reported; the filter byte stays as reported |
| Sennheiser | the IE 80S BT's five filters (Gaia v2) | 0.25 to 8 | defaults are the app's own: filters at 32, 125, 500, 2000 and 8000 Hz, Q 0.707; only moved bands are written again |
| Fairphone | Fairbuds 2 and XL | 0.1 to 10 | defaults are the Fairbuds app's five bands (Q 1 on the Fairbuds 2, 0.7 on the XL); the original Fairbuds fix the frequencies |

On Airoha's chips (JBL and Skullcandy) the curve is kept in the earbuds' stored settings. PairFree writes the same keys, in the same layout, as the
vendor app, with the user's frequencies and Qs in them (owner, 2026-11-29); `AirohaPeqTuningTest` checks that the coefficient library takes every value
the screen allows.

**Defaults are the vendor app's flat curve, never what the earbuds report** (owner, 2026-11-29): what they report may be the user's own earlier
change. Where the earbuds keep whatever bands they were last given (QCY, Skullcandy's BES and Bragi models; `BandEq.eqWritesBands`), every curve is
written with all of them, preset curves included. Jabra's app has no flat curve of its own (it writes back whatever the earbuds report, and its device
definitions give only ranges: 20 Hz to 20 kHz, Q 0.25 to 8), and neither has Moondrop's: owner, 2026-12-20, "anywhere the buds supported a Q value, ensure that the
parametric EQ can be used", so for those two the defaults are the bands the earbuds first reported on the connection (a later report does not replace them), and the
earbuds are written with all bands.

Soundcore's parametric `03 8A` write carries a frequency and a Q per filter, and every model with it except the Space 2 Pro may be tuned: the Soundcore app's own custom curve is always its eight bands (100 Hz to 12.8 kHz, Q 0.7; `CmmBtCmdService.j5`), but a Liberty 5 Pro's owner used the tuning before 0.24.2 (issue #342). A tone test on the Space 2 Pro (issue #276) showed those headphones keep the app's frequencies and take only the gains, so the Space 2 Pro (`SoundcoreNormalizedBandEq.FIXED_BANDS`) stays fixed; the Pro Max, the same line but untested, is tuned until a report says otherwise (owner, 2026-12-17: a model that a user reports as ignoring it is added to `FIXED_BANDS` one at a time). Every other Soundcore equalizer sends gains at the earbuds' own fixed bands.


- A frequency stays between 20 Hz and 20 kHz and between the neighbouring bands, so the bands keep their order. It is typed into a box under the gain.
- Q has a slider spaced by ratio, minus and plus buttons, an information button saying what Q does, and a line saying from where to where the band
  mostly acts (its bandwidth, frequency / Q).
- The band's default frequency and Q are shown under each, with a button that puts that one back.
- Where bands can be moved, the graph's axis is pitch (octaves evenly spaced) and the picked band's bandwidth is shaded.
- Saved profiles, the last setting and profile files (`tuned_hz`, `q`) keep the bands; `bands_hz` stays the model's own. Presets, the hearing test
  and the A/B finder use the model's bands.

Not offered, and why:

- JBL's older `41` writes: the app sends the user's curve as a graphic equalizer.
- Jabra's older GAIA models, Cambridge, KZ, Beyerdynamic, Yandex, Huawei, Xiaomi (frequency and gain only), OnePlus (no Q), Sony, Samsung, Pixel, Bose, the other
  Sennheiser products (their shelves are calculated), Teufel (a pad of three bands), QCY's models without a parametric equalizer and Soundcore's other models:
  their writes carry gains only, or a calculated shape (checked 2026-12-20 in each session's EQ write). Moondrop's USB products (the SPV and Jiu protocols carry
  frequency and Q) have no Android route, so the Sound tab never reaches them.

The gains on screen are the user's, on top of the model's base curve, the way the
official app does it, so 0 dB on every band is the earbuds' own tuning (the Stock
profile). A model's presets come from `data/soundpeats/devices.json` (`eq.presets`). They are
complete curves, sent as they are and drawn read-only as their difference from stock;
editing band by band starts from Stock, New or a saved profile. The preamp only lowers
the master gain. The earbuds cannot report their EQ, so the screen shows what this phone
last sent, and the app sends that again each time the channel opens, as the official app
does, in case another app changed it. Earbuds this phone has never set show "Not known
yet" until the user picks a profile; nothing is sent to them on connect. A profile that
puts the same bytes on the earbuds as the current setting shows as selected, so New with
every band at 0 is Stock.

Soundcore earbuds report their EQ, so the same screen works differently for them (owner,
2026-10-14). The profiles are the model's presets, the user's saved profiles and New; there is
no Stock and no preamp. The screen shows what the earbuds report, whichever app set it, and
nothing is sent on connect. After a change the app reads the state back, so the earbuds confirm
it. The custom curve is the model's visible bands (8 on most) in whole dB within the model's
range (±6 dB on most). The screen offers the EQ only on models whose EQ write a recording or
OpenSCQ30's tests confirm (docs/soundcore/PROTOCOL.md section 8); the others say a device report
helps.

Galaxy Buds report which preset they use (docs/samsung/PROTOCOL.md section 6). The profiles are
Normal and Samsung's five presets; there is no Stock and no preamp. The earbuds apply the presets
themselves and nobody knows their curves, so a preset shows its name and a line saying so, and no
graph. On the Buds3 and later a nine-band custom curve (−10 to 10 steps) joins them, with New and
the user's saved profiles; on older models, which have no custom curve, New, import and export do
not show. The earbuds forget a custom curve when they turn off and report only that it is custom,
so the app keeps the last one it set and sends it again once per connection, as GalaxyBudsClient
does.

### Controls

- Left and Right switch, with a drawing of the pair and the chosen side highlighted.
- Gestures in two groups:
  - **Taps:** tap, double tap, triple tap, press and hold.
  - **Slides:** slide up, slide down. Shown only on earbuds that have them.
- Tapping a row opens a picker for the action.
- A switch to turn touch controls off.
- Reset gestures to defaults.

The official app's gesture table has no slide gestures. Their command codes are
unknown until someone finds them on hardware.

Soundcore earbuds (docs/soundcore/PROTOCOL.md section 9) use the same tab. The side switch shows
only when the model has buttons on both sides. Rows list what the model has, slides included (the
Liberty 4 Pro); a press that can be turned off has Off in its picker. A third group, During calls,
shows on the C30i, and presses the model fixes (single press on the three one-button headphones)
show without a picker. Soundcore earbuds keep separate actions for when one earbud is used alone:
a line under the groups says which set is on screen, following whether both earbuds are in. Then
touch controls on or off, touch lock and touch tone, which noise modes the noise-control action
cycles through (at least one stays on), and Reset gestures, each only where the model has it.

### Device

- Header: model and firmware version, read from the earbuds.
- Connection: two devices at once, LDAC. Turning LDAC on opens a short dialog: the phone picks the
  codec, and Samsung phones can need LDAC on for the earbuds in their own Bluetooth settings too, with a
  button to those settings; while LDAC is on, a note under the switch says the same. Android does not
  let PairFree read the codec in use; where the earbuds report it themselves, a Codec in use line shows it.
- Prompts and power: voice prompt volume, prompt language, turn off when idle.
- Find my earbuds: beep left, beep right.
- Connection: LE Audio too, on models PeatsAudio offers it on (`confirmed` in
  `data/soundpeats/devices.json`). The earbuds restart to switch; the app reconnects by itself.
- Ear tips: a fit test page, on models whose GAIA features include the fit test. It says
  how to wear the earbuds, runs the test (about 9 s, with a progress bar), then shows a
  result per earbud with a drawing ("Good fit" or "Poor fit"), and what to do about a
  poor seal. No result after 20 s says so. Noise control goes off for the test, as in the
  official app, and back on after it, which the official app does not do.
- Water drain, where the earbuds answer its read: one button, with the advice to take
  the earbuds out first. It shows "Draining" until the earbuds report it finished.
- Status notification: PairFree, Fast Pair (on earbuds with it) or None, with what each
  means and buttons for what Android still needs (Notification above). The note under
  PairFree says that while it shows, the official app cannot connect.
- Maintenance: copy device report, record the EQ from PeatsAudio, factory reset.

Copy device report puts the same information as `tools/probe.py` on the clipboard,
so anyone can contribute a new model from their phone. It offers three versions: the report
alone, the report with the connection steps, or that with when each message was sent or received.
The log behind the last two keeps a message as its direction and time and never its contents
(`ConnectionLog`): a log line cannot tell a private message, a firmware message or an unasked
reply naming other devices from an ordinary one, so the rules of the report itself (a whole
message only when it answers something PairFree reads or writes) hold at every level; addresses
in it are masked and long hex runs withheld. Factory reset asks for confirmation every time. A device report's
Bluetooth name keeps the model's part and masks the owner's (`ReportPrivacy`): "Tyler's Pixel
Buds Pro" becomes "XXX's Pixel Buds Pro".

When the controls cannot be reached, for any brand, the message on the connect screen has a Copy
connection report button (GitHub issue #3): which channel PairFree tried and how each try ended
(the exception and how long it took), the device's type, pairing state and cached services, and the
phone's make, Android version and build. Release builds log nothing, so this is the only way to see why
a connection failed. Addresses keep only their first three bytes, and no serial number is read.

A paired device that is not in the list at all has no connection to report, so the connect screen has a Missing your earbuds? button (issues
#95 and #103): the user picks one of the paired devices that are not listed, and what Android says about it is copied (`UnlistedReport`): its
own Bluetooth name with the owner's part masked, the first three bytes of its address, class, type, cached services, why PairFree left it out,
and the phone, and what the scan for renamed earbuds saw (below, Finding the earbuds). Nothing is sent to the device. Screens call a device by the name the user gave it in Android (`Paired.shownName`); every
report and the identification use the device's own.

### Settings only one brand has

A brand's settings that fit none of the screens above show as generic rows (Galaxy Buds first,
2026-10-14). The brand's session lists them in groups. Each group has a heading and names its
tab, and its panel goes on that tab after the tab's own controls:

- **Home:** after noise control.
- **Sound:** under the equalizer.
- **Controls:** the whole tab, for a brand without the gesture table.
- **Device:** before Maintenance.

A row is one of four kinds:

- **Switch:** a title, an optional note, and the switch.
- **Choice:** the title and the current option; tapping the row opens a picker.
- **Level:** up to five steps as a segmented row. More steps get a slider with minus and plus
  buttons, sent 300 ms after it settles. A level that runs from one side to the other, such as
  balance, centres its slider and names the middle.
- **Button:** for something that runs, such as Find my earbuds. While it runs it says Stop, and
  the rows that only make sense then (mute left, mute right) appear under it.

A row the earbuds cannot take right now shows disabled, such as a gesture switch while touch is
off. The labels are PairFree's own words, not the brand's.

On Galaxy Buds these hold:

- **Home:** the ambient sound level and its extras, voice detect and the noise cancelling level.
- **Sound:** balance.
- **Controls:** the gesture switches and what touch and hold does.
- **Device:** each earbud's ambient level and tone, the call settings, seamless connection and
  voice wake-up, and Find my earbuds.

The fit test uses the shared page, but noise control stays as it is.

### Record from the official app

The earbuds cannot report their EQ, and SoundPEATS' server is closed, so a model's base
curve and presets can only be learnt from what PeatsAudio sends. Which features the
official app offers on a model is also on that server; PeatsAudio's reads show it. For the
other brands (the Soundcore app, Galaxy Wearable), what their app sends for each setting is
what confirms a write on a model nobody on the project owns (owner, 2026-10-14: record from
any vendor's app, not only PeatsAudio). This screen lets anyone record that from the phone
alone, once per model, with no computer, and adds PairFree's own device report when it is
connected to the same earbuds. It opens from the Device tab for every brand, from the Sound
tab when a model has no EQ yet ("If you want to change EQ settings, you can contribute to
the project" and a button) and the recorder knows the brand's frames (`offersRecording`),
and when a bug report is shared to the app.

- First, a panel says what PairFree reads: only the Bluetooth messages exchanged with
  earbuds of the brands it supports, on the phone, and what the report shows of them;
  nothing is sent until the user submits the GitHub issue in the browser; the app has no
  internet access. It links to the source code. People hesitate to hand a bug report to an
  app from an unknown developer.
- If the user misses the bug report notification, Choose a bug report opens the system
  picker, where Android lists bug reports under Bug reports in the menu.

- The steps: turn on Developer options, set Bluetooth HCI snoop log to Enabled and
  restart Bluetooth, open each screen of the official app once, then change each setting to
  learn, one at a time, and note the order; on SOUNDPEATS earbuds also run PeatsAudio's fit
  test and tap SOUNDPEATS Classic and then every preset; take a bug report, share it to
  PairFree, then turn the log off and delete the bug report.
- PairFree reads the bug report on the phone (`capture/BugReport.kt`), only the files
  named like the Bluetooth snoop log, and keeps only the control messages of the brands it
  supports (`SnoopScanner`, `EqCapture`, `LoggedReads`, `VendorRecording` in `:protocol`):
  SOUNDPEATS frames, and Soundcore and Samsung packets read from each RFCOMM channel. The
  log's connection events give each connection's address, which only matches the earbuds
  to a paired device and is masked. The file itself is never stored.
- PairFree notes when its own channel is open and leaves those messages out: its
  connect reads and its EQ put back are not PeatsAudio's. Sessions from before an update
  that added this are not known, so a log that old can still hold some.
- It lists each pair of earbuds in the log. SOUNDPEATS earbuds show how many settings
  PeatsAudio read, and whether PairFree's own device report goes in (it does when PairFree
  is connected to earbuds with the same firmware code). Other brands' earbuds show their
  model, from the paired device at their address, how many messages the app and the
  earbuds sent, and which messages the app sent, by name, so the user sees their changes
  were caught.
- For other brands the report holds a timeline per pair of earbuds: seconds from the first
  message, who sent it, its number and name, and its bytes, with a repeated message shown
  once with a count, then a place for the user to write what they changed, in order.
  It goes into a public issue, so the earbuds' address and anything that looks like a
  serial number are masked, bodies marked private (Soundcore's list of known devices and
  its serial number) and firmware-update messages are left out, and a message PairFree
  does not know shows at most four bytes, too few for an address, a name or a key.
- Soundcore transfer recordings also retain at most four preview bytes of unknown framed
  messages, with packet counts, payload sizes and first/last times. Different payloads are not
  merged merely because their previews match. Bulk data shows first/last samples and totals.
  Bare RFCOMM data is counted only after a valid Soundcore frame identified that channel, and
  exports no raw prefix. A CRC-checked sleep-audio container header can add technical fields,
  omitting its filename, identifier and audio. Alarm schedules, clock synchronization and known
  sleep-history messages are private. These diagnostics do not identify an unknown command as
  an upload, and do not claim to reconstruct the transferred file.
- A phone keeps one Bluetooth log for hours, through Bluetooth being turned off and on,
  so the recording starts when the user opened this screen (remembered for up to three
  hours), or else just before an official app last connected (PeatsAudio's last firmware
  read, or when other earbuds last connected). Show all widens it to the whole
  log; Recording only narrows it again.
- It lists every complete EQ write in the recording, with its time and a small curve, and
  marks repeats. A curve that is byte for byte the base curve or a preset of a known model
  is named already ("known H3 preset"); the user's own slider curve is recognised and left
  out. Only a curve PairFree does not know shows "Needs a name". A recording with no EQ
  curves can still be sent for its settings. The user names each one from the preset names PairFree knows, types another,
  or leaves it out. The firmware reply in the log identifies the model.
- Send on GitHub copies the report and opens a new issue with it filled in (in a code
  block), through the browser: the app still has no internet permission. The link carries
  a compact form (no padding or decoded values, which the raw bytes carry, and a curve's
  payloads on one line) so a full recording fits GitHub's limit of about 8000 characters;
  only a longer one asks the user to paste. Share sends the full text anywhere else.
- The report holds the model, app and Android version, phone maker and model; what
  PeatsAudio read from each pair of earbuds, in device report lines; PairFree's own
  device report; and every named write's decoded bands and exact bytes. No names or
  addresses.
- A maintainer saves it under `data/soundpeats/reports/`, where `tools/gen_models_table.py` reads
  its settings, and turns its equalizer into the model's `eq` entry and test vectors with
  `tools/import_eq_capture.py`, which checks every value against the bytes.

## Languages

All text is in one file, `res/values/strings.xml`; a translation is that file under `res/values-<code>/`, and an entry it
lacks shows in English. The app lists the languages that are built in (the build makes the list from those folders) and
follows the phone unless the user picks one. Android 13 and later keep the choice (it also shows under the phone's
per-app language setting); on Android 12 PairFree keeps it and applies it to every context it draws text from, the
notification and the widget included. EQ preset names are shown through the file too: the words PairFree gives and the
vendors' own wording, in two generated sections, so a translator finds them in one place and may leave the vendors'
wording as it is. Reports (device, connection, recording) stay in English in every language: they are read by the
maintainers and by the project's tools. Details: `docs/TRANSLATING.md`.

Right-to-left languages (Persian so far, then Arabic, Hebrew, Urdu) mirror the whole screen by themselves. What does not
mirror, on purpose (`ui/Direction.kt`, `Physical`; first review by a Persian-speaking tester, issue #44): the left earbud stays
on the left and the right one on the right (battery card, fit test, the Controls picker, the find buttons), and whatever runs
from low to high going right: sliders with their minus and plus buttons, the equalizer's curve and its band buttons. Row
arrows point the way forward (`Chevron` flips). A number with a sign (`+2`) carries an invisible left-to-right mark so the sign
stays in front; a language's own file decides the percent sign's place and whether the units show.

## Behaviour

Proposed, not yet reviewed by the owner.

- **Show only what the earbuds support.** On connect the app sends the read
  commands and builds the screens from what answers. Unsupported features are
  hidden, not greyed out.
- **Say why a setting is blocked.** A supported setting that another setting turns
  off is shown disabled with the reason, not hidden. On the H3, game mode and two
  devices need LDAC off.
- **Optimistic, then confirmed.** A change shows at once and is read back from the
  earbuds afterwards.
- **One connection, shared.** The app holds one control connection to the earbuds, in the
  app process (`Hub`), and the screens and the notification both use it. While PairFree's
  notification is chosen for the earbuds, the connection stays open whenever they are
  connected, so the battery and the noise mode are live: the earbuds report changes
  themselves, and the battery is also read as before. Other apps, the official ones
  included, cannot connect meanwhile; choosing Fast Pair or None in the Device tab frees the
  earbuds, and then the app holds the connection only while it is on screen.

### Finding the earbuds

Owner, 2026-10-30, after several detection bugs (Pixel Buds taken for Galaxy Buds, CMF Buds Pro 2, JBL names).
PairFree decides the **brand** of each paired audio device first, then lets that brand's code pick the model
(`Identify` in the protocol module, from `data/identify.json`):

1. A name in `not_ours` is left out.
2. A service only one brand's devices list decides (Soundcore's vendor service, the Galaxy Buds' own services,
   Sony's, Bose's, Apple's, Nothing's, the Pixel Buds' two). The standard serial service and Airoha's decide nothing: many brands
   offer them.
3. Else a whole word of the name that names one brand (`brand_words`: "JBL", "Galaxy", "soundcore", ...).
4. Else the name is exactly one brand's model name (Sony's, whose names hold no brand word, as Sony matches them).
5. Else a brand word that is also a person's name (`weak_brands`: "Walker's"), so that "Walker's AirPods" stays Apple's.

One exception to step 2: EPOS' headsets open the same serial service as Sennheiser's Nautilus headphones (EPOS was Sennheiser's headset line), so a name of EPOS' (a model of its app, or the word EPOS) decides over that service, and "C20" or "C50" alone, which name no maker, are EPOS' only with it.

Two brands claiming a device leave it out rather than guess. The **model** comes from the earbuds once
connected wherever their protocol reports one (product ids, model ids, firmware codes); the name only gives the
first guess. `names` in `data/identify.json` is the test corpus, and every detection bug gets an entry there;
`IdentifyTest` also checks that every model name in each brand's table comes out as that brand.

Android's device class is a last, coarse filter (`BrandSpec.listedForClass`), the same for every brand (owner, 2026-12-08, after seven earbuds
were dropped one issue at a time): audio/video, and a missing, uncategorised (0x1F00) or miscellaneous (0x0000) class, which Android gives many
earbuds, are listed; phones, computers, wearables (a Galaxy Fit3 is 0x0704) and peripherals are not. A non-earbud product that Android files as
uncategorised goes in `not_ours`.

**Renamed earbuds (owner, 2026-12-15, issue #393: a QCY T13 ANC 2 called "French Quack", whose services were only the standard ones and
Airoha's serial alternative).** The name and the services can say nothing, because the user renamed the earbuds, or the vendor's app did. Where the
vendor's own app does not find its earbuds by name or service but by their Bluetooth LE adverts, PairFree may do the same, for any device that
supports renaming. It is one mechanism, driven by data in the brand's own file: `BrandSpec.placeByAdvert` gives an `AdvertRule` (the company
id the adverts carry, "does this advert carry the paired address", "which model does it name"), and `AdvertPlacer` in the protocol module does
the matching, with no Bluetooth in it. It never runs by itself: on the connect screen, under Missing your earbuds?, the button **Find renamed earbuds by
scanning** asks for `BLUETOOTH_SCAN` at that moment (declared `neverForLocation`; never at start-up), scans for about 10 s (`AdvertScanner`, stops
early once every unlisted device is placed), and matches each advert to the paired devices that no brand claimed. A device placed is stored per address
(`placed_by_advert` in the settings), listed from then on without a scan, and shown under the name the user gave it; its own name is replaced by the
model's name, which is what the brand's code reads, and a device that Identify recognises later is no longer looked up. Two models for one address
place nothing. The device report of an unlisted device has a `Scan:` line with counts, sizes and company ids only (never an address, and the
bytes of an advert whose model is unknown only as their first four), so "no adverts" and "adverts of another address" can be told apart.
Which brands' apps place by advert (read 2026-12-15, evidence in each brand's PROTOCOL):

| Brand | By advert | How |
|-------|-----------|-----|
| QCY | built | company id `0x521C`; the paired classic address inside the advert (bytes 11-16, or the other earbud's 18-23); the model from the vendor id (docs/qcy/PROTOCOL.md section 2, QCY 4.0.7) |
| JBL | built | Harman's company id `0x0ECB`; a product id of a known JBL model and the CRC of the paired classic address (the app's own comparison, docs/jbl/PROTOCOL.md section 3); a phone's name CRC is never taken, and the 16-bit CRC needs the known product id beside it |
| EarFun | built | the app scans every advert and searches its bytes for the paired classic address; the product id after it picks the model (docs/earfun/PROTOCOL.md section 2, EarFun Audio 20.1.61). The rule reads the whole record, so the scan is not narrowed to a company id (`AdvertRule.raw`). Only the product ids the app's code gives as plain numbers are in the data |
| SOUNDPEATS (Capsule3 Pro, QCY-built) | not built | the same QCY advert under SOUNDPEATS' company id; the brand is SOUNDPEATS' with QCY's protocol, and its name carries "SOUNDPEATS", so it needs no placing; add a rule if a renamed one is reported |
| Yandex | no | the app scans company id `0x0905` for the device type, but the advert does not carry the classic address (docs/yandex/PROTOCOL.md section 2); its state service on the classic radio already identifies it |
| Sennheiser | no | Smart Control Plus identifies a product from Sonova's advertisement data, which holds no classic address that was read; Sennheiser's serial services identify the classic ones |
| Skullcandy, Moondrop, Baseus, Sony, others | no | the apps match by name or by service; their LE scans look for the model name (`findNamedLe`), not for a paired address |

Windows and Linux: not built. Their LE layers (`windows` module's Windows Runtime LE, `desktop/linux` BlueZ) connect to GATT devices and subscribe;
neither has an advert scan in the shared `Transport`, and the desktop apps list paired devices by the system's own names. A rule is plain
protocol code, so a desktop scan only needs to feed `AdvertPlacer` adverts; it waits for a report from a desktop user with a renamed pair.

## Outside the app

### Notification (owner, 2026-10-13; the choice with Fast Pair, 2026-10-14)

- Shown while supported earbuds are connected (`status/StatusService.kt`, a connected-device
  foreground service holding the channel), with their name, battery for left, case and right
  (percent, or steps such as 3/5), and the noise mode.
- It ends when the earbuds disconnect: on Android's disconnect broadcast, when Bluetooth turns
  off, and, should the broadcast not arrive, once the earbuds are no longer connected for sound
  (A2DP, hands-free or LE Audio, through Android's profile proxies; `bluetooth/AudioLinks.kt`),
  checked every 2 s while the channel is not open, after 10 s for earbuds still connecting. It
  does not keep trying to open the channel to earbuds that are not connected (owner's report,
  2026-10-23: it stayed on Connecting after the earbuds went into their case).
- Buttons, each only on earbuds that have it: the noise mode, which steps to the next (off,
  cancelling, transparency, round again; only the modes the model has, issue #66), and game mode. **Configurable** (issue #72, owner 2026-11-24):
  on the Device tab, under Status notification, each of the two buttons is set per pair of earbuds to the noise mode, nothing, or any
  switch the earbuds offered while connected (`WidgetToggles`: the shared switches by command, and each brand's own rows); the
  second is game mode by default. They are real buttons in the
  notification's own layout, so the noise mode works even while the notification is
  collapsed, where Android hides ordinary action buttons (owner's test on One UI 8,
  2026-10-14); expanded, game mode joins it. On models that offer game mode only with LDAC off
  (`ldac_excludes`), the game mode button is dimmed and says so while LDAC is on, as the Home
  tab's switch is, but turning game mode off always works. Tapping elsewhere opens PairFree. 3D sound joins
  them once the app sets it.
- Android 14 and later let the user swipe away any app's notification while the phone is
  unlocked, a foreground service's included. While the earbuds stay connected PairFree puts
  it straight back (owner, 2026-10-14); None on the Device tab is the way to be rid of it.
- A choice per pair of earbuds on the Device tab, Status notification: PairFree, Fast Pair
  or None. Fast Pair shows only on earbuds that have it; elsewhere there are two choices.
  PairFree replaces Google's Fast Pair notification as far as Android allows: no app can
  hide Google's, which Google Play services shows for every Fast Pair device. So PairFree's
  choice, and None, show a note and a button to Google Play services' notification
  settings, where the user turns Google's off.
- Default: PairFree's, except on earbuds with Fast Pair, which keep Google's until the user
  chooses, so nobody sees two at once (owner, 2026-10-14).
- Which earbuds have Fast Pair: `fast_pair` in the brand's devices.json where an owner saw
  it (the Space A40 has it; the H3 and Air5 Pro+ do not), else PairFree looks for Google's
  Fast Pair service (`FE2C`) on the earbuds with a short Bluetooth LE connection, once, and
  remembers the answer. Earbuds that use another address for LE give no answer and get two
  choices.
- What Android needs: the notification permission on Android 13 and later, and, to start
  the notification when the earbuds connect while PairFree is closed, PairFree linked to them
  as their companion app (a one-time system prompt per pair). The first time earbuds with
  PairFree's notification connect, the app asks for both, one after the other. Before the
  link it says in its own dialog what the link is for: Android's prompt says a linked app can
  sync information such as a caller's name, which PairFree does not do (owner's test,
  2026-10-14). Afterwards the Device tab has a button for whichever is missing. Without the link the notification
  starts only when PairFree is opened.
- While it shows, the official app cannot connect; the recording steps say to choose None
  first.

### Quick settings tile (2026-12-05)

A tile in Android's Quick Settings cycles the connected earbuds' noise mode, as the status
notification's noise button does. It shows **Noise: off**, **Noise: cancelling** or **Noise:
transparency** and lights up for cancelling and transparency. With no earbuds connected it
says **Open PairFree**; on earbuds that do not report noise control it says **No noise
control**. A tap in either case opens PairFree.

The tile is `tile/NoiseTileService`, exported behind Android's `BIND_QUICK_SETTINGS_TILE`
permission. It does not hold a channel: a tap on earbuds connected for sound starts
`widget/WidgetService`, which opens the channel if needed, cycles the bare modes the model
offers, waits for the read-back and lets go. The tile follows `Hub.connection` while it is
listening, so a change made on the earbuds or from another screen appears there too. With
PairFree closed it uses the sound link and the last mode `WidgetNoise` cached, and the last
pair used when several are paired (`WidgetTargets`); the notification's noise button, the
widget and the tile all take their mode order from `WidgetOptions`.

### Widget (owner, 2026-11-07)

A home screen widget from 1x1 to 4x2 cells. Each size shows its first buttons; the widget has eight in all, slots 1 to 4 the
first row and 5 to 8 the second (1x1: slot 1; 2x1: 1-2; 3x1: 1-3; 4x1: 1-4; 2x2: 1, 2, 5, 6; 4x2: all).

- **A button** is empty, a noise choice, a noise toggle, an EQ profile or an EQ toggle. A noise choice is a mode (off,
  cancelling, transparency) with an optional fixed sub-mode, such as Cancelling in its Adaptive scene: a tap sets the mode and
  then that sub-mode and nothing else. A toggle steps only through the choices the user ticked, in the order ticked (Off then
  Cancelling in Adaptive, for example); with none of its choices on, it starts at the first. An EQ profile is a preset, Stock or
  one of the user's saved curves. **A setting** (issue #72, owner 2026-11-24) is any switch the earbuds offered while connected (the shared switches
  by command and each brand's own switch rows: `WidgetSlot.Toggle`, `ToggleKeys`): a tap turns it the other way, and the button is filled while it is on. The setup
  lists them once the earbuds have connected. **Use for sound** (issue #48, owner 2026-11-18) asks Android to play through these earbuds, the same request as the Sound card's button on Home; it needs no channel to the
  earbuds and no sound link, so it works while they are only paired, and its button is never dimmed.
  **Battery** (issue #527) shows the levels the earbuds last reported (`WidgetBattery`): left, right and the case, one a line. They follow the earbuds while the
  channel is open, and a tap opens it. A part the earbuds have no level of, such as a closed case, keeps its last one. While the earbuds are not connected, the caption
  says so and the levels stay, dimmed.
- **Several earbuds:** one widget keeps a layout of buttons for each pair of paired earbuds and shows the layout of whichever is
  connected: the pair the channel is open to, else one the phone has connected for sound, else the last one shown, dimmed.
- **Setup** lists the paired earbuds PairFree can control, like the connect screen; a tap opens one pair's eight buttons. Nothing
  connects. The choices come from the tables compiled into the app (`WidgetOptions`) and the user's saved EQ curves: noise
  control for 11 of the 12 brands (Bose has none on the shared control), SOUNDPEATS' modes and scenes from the server's feature
  lists (`data/soundpeats/devices.json`), and the EQ presets of every brand that has them offline except Sony and QCY. Sub-modes
  a choice can fix: SOUNDPEATS' scenes and transparency levels, Samsung's cancelling level (low, high), Nothing's cancelling
  strengths, QCY's scenes (or, with one scene, its strength steps) and transparency strength steps, 1MORE's cancelling strengths
  and transparency kinds, EarFun's cancelling modes and sub-modes and its transparency modes. What the tables cannot say (the
  seven SOUNDPEATS models with no server list, Sony's and Apple's noise control, Sony's and QCY's EQ) comes from what the
  earbuds showed while connected (`WidgetCache`), and the setup says "some choices appear after these earbuds have connected
  once" until then. Pixel's "Last saved" EQ preset appears the same way.
- **Which button is current** is drawn from what the earbuds last showed while connected (`WidgetNoise`: their mode, scene
  and level, and the brand rows a button can fix), not from the channel, which is closed most of the time; so a button
  stays lit between taps, and a toggle's label names the choice the earbuds are on. A change made on the earbuds themselves while PairFree is
  closed shows once they next connect to it. Earbuds that are not connected dim their buttons, and a tap on them only redraws the widget. The buttons keep their tap, since
  Android's sound connection (what counts as connected) follows the Bluetooth link by some seconds with no broadcast PairFree hears,
  so after each connect or disconnect the widget redraws several times over 25 s (`PairFreeWidget.refreshSoon`).
- **On connect** the widget acts as the app does: when earbuds that have buttons on a widget connect (the same Bluetooth
  broadcast as the status notification, so from the background it needs the companion link), `WidgetService` opens the channel,
  waits for what the earbuds report, opens the EQ so the one this phone last set goes back on them (SOUNDPEATS earbuds cannot
  say what they hold), and lets go after a few seconds. The buttons then show what was read.
- **A tap** starts `WidgetService`, a foreground service (a short notification), because the channel is closed when PairFree is
  not open: it opens the channel, sets the noise choice or selects the EQ profile (`EqOpener`, shared with the Sound tab), keeps the channel open 6.5 s, past the connection's read-back at 3 s,
  for the write and its read-back, and lets the channel go unless the screens or the status notification hold it
  (`Hub.widget`). Tapping earbuds other than the ones connected switches the channel to them.
- Sub-mode words are the Controls tab's (`optionLabel`); an option it has no words for shows its key, spaced.

## Device drawings

- Source files are SVG under `assets/devices/soundpeats/<model>/<look>/`; only `studio` exists
  for now. They are generated by `tools/gen_device_art.py`, which also writes the same
  drawings as Android vector drawables
  (`android/app/src/main/res/drawable/device_<model>_<part>.xml`) and the app's lookup
  table. Change the shapes in the script or its data, never in the generated files.
- Each model has `bud.svg` (the left earbud, mirrored in code for the right; the
  whole product for headphones) and, when it has a case, `case.svg`.
- Drawings use only paths, circles, ellipses and rectangles with solid fills and
  strokes in the Studio palette, so they convert cleanly to Android vector drawables.
- Outlines are traced from SoundPEATS' product photos: straight on where a photo
  shows the part that way (the H3 and Air5 Pro+ earbuds), otherwise from the angle the
  photo shows. Each model's data and the photo it came from are in
  `tools/device_art/soundpeats/<model>.json`; the H3 and Air5 Pro+ are in the script itself.
- Other brands' drawings are traced the same way from each brand's own renders and kept in
  `tools/device_art/<brand>/<drawing>.json`, with the Bluetooth names and model codes each one
  covers; models that look alike share one. 1MORE's earbuds are traced from the line drawings
  1MORE's app shows for each model, filled in, with the touch area as the accent. A model code
  that is also a SoundPEATS firmware code (1MORE's S32) is left to the Bluetooth name.
- Headphones are drawn whole; ear hooks and clips as one earbud. Neckbands too (they trace as a loop of cable).
- Accents (amber) mark one or two features a viewer would pick out: a logo plate, an LED, a speaker grille, a stem's sensor
  strip; a touch surface is outlined as a panel. They are placed by hand, as fractions of the traced body, from the render.
- Models without art of their own, or a part no photo shows clearly, use a generic
  earbud or case. The app picks drawings by Bluetooth name, then firmware code.
- Drawings show the product's general shape. They do not reproduce logos.
- Reference photos are for looking at only. They are never committed.

## Left out on purpose

- Location-based sound zones.
- White-noise or relaxation sound libraries.
- Anything that needs an account or a server.

## Still open

- Which side the Air5 Pro+ drawing shows. It has not been checked against the L/R
  marking on a real pair.
- Tile design (the widget is in Widget above; it takes the chosen look's colours, `widget/WidgetLook.kt`).
- The EQ of every model other than the H3 and Air5 Pro+, until someone records it
  (Record from the official app above).
- Hearing tests: SOUNDPEATS' is built (owner, 2026-11-04; docs/soundpeats/PROTOCOL.md section 13). The other brands'
  (QCY's per-ear test, JBL's PersoniFi, Samsung's Adapt sound, Apple's audiogram, Soundcore's HearID) are still to come.
