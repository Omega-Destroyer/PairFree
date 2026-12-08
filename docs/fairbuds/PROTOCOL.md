# Fairphone Fairbuds protocol

## Reference

Fairbuds Android 5.3.0 (50300), `com.fairphone.android.fairbudsapp`, from `Fairbuds_5.3.0_APKPure.xapk`.
The XAPK SHA-256 is `0f9620946d524b57669c56103d26029c16e64bb92bac9983551d7b425b1166a6`.
The base APK contains clear DEX. Reading it and the resources with JADX 1.5.6 resolves the command paths.
The ARMv7 split exports native ANC filters and measurements, hearing-aid processing and PEQ DSP. Transport, framing,
feature flags and serialization are defined in the Java/Kotlin service and SDK classes.

Start at `DeviceModel`, `DeviceType`, `FirmwareBuild`, `EQPreset` and `EqBandDefaults` under `com.fairphone.fairsound.core.model`.
Trace `feature.home.main_device.MainDeviceScreenKt`, `feature.home.equalizer`, and `feature.settings.setting.AppSetting`
through the adapters to `core.bluetooth_api.bluetooth.protocol`. See [feature audit](SETTINGS.md) for per-model scope.

## Fairbuds and Fairbuds revision 1.1

Both use QXW over BLE service `0000ff12-0000-1000-8000-00805f9b34fb`, notify `ff13`, write `ff14` (same base UUID),
and CCCD `2902`. The vendor requests MTU 512 and writes with a response. Requests are `51 58 57 command 01 length payload`.
Type `02` replies to `27` and pushes on `28` carry TLVs beginning at byte 5. Each tag and its length occupy one byte.
The notification boundary supplies the frame length. The table below describes the format in app 5.3.0.

| Command or tag | Meaning |
|---|---|
| `27 01 00` | General info request. PairFree polls this for battery. |
| `27 01 01 04`, `27 01 01 15` | Read active preset or custom bands respectively. |
| `27 01 01 02` | Read opaque tag 2. `TWSCommand` logs this field as distinct from firmware version. |
| Tag `01` | Left and right battery bytes, each masked with `7f`. |
| Tag `03` | Device name string. |
| Tag `04` | Preset byte. Main 0, custom 1, Bass Boost 2, Flat 3. |
| Tag `15` | Five 3-byte custom gain rows. |
| `10 01 01 preset` | Select preset. |
| `20 01 0f rows` | Five rows of index (0–4), `120 + 10 × dB`, `07` (Q 0.7). |
| Type `01` write echoes | `TWSCommand` reads the last byte as status. PairFree follows writes with reads. |

Band centers are 100, 500, 2400, 5400 and 12000 Hz and the UI range is ±12 dB. Custom EQ selects preset 1 and sends
all five gains. The 21-byte write needs a negotiated value length above 20 bytes.

Subscribe to `77777777-7777-7777-7777-777777777777` in service `66666666-6666-6666-6666-666666666666` for the
optional version query `8e 42 45 53 54`. A reply starts with `8f 42 45 53 54` and has at least ten bytes.
Bytes 8 and 9 are the left bud major and minor version. The original covers versions through 6.5. The revision 1.1
anchor is 6.6. This is the version query only.

### Eight-band QXW on firmware 6.5

The firmware image bundled in app 5.3.0 as `fw_fairbuds_6_5.bin` identifies the older layout. In the Thumb code
with image base `2c020000`, the QXW dispatcher at file offset `09a010` validates byte 5 against total length minus 6,
then dispatches on byte 3. The `20` branch at `09a18a` consumes **24 bytes** starting at byte 6 and passes them to
an eight-row loop at `099e20`. A five-row write would leave that firmware reading nine bytes past the payload.
The loop applies the rows, activates mode 5 and invokes the peer/persistence path. It consumes the row's first
byte as a DSP slot index. The DSP setter at `0f3134` computes gain as `byte / 10 − 12` and Q as `byte / 10`.

| Request | Firmware 6.5 behavior |
|---|---|
| `51 58 57 10 01 01 preset` | Select preset. Publicly tested names are Main 1, Bass Boost 2, Flat 3 and Studio 4. PairFree exposes these four. |
| `51 58 57 20 03 18 rows` | Write eight ordered rows `index, 120 + 10 × dB, 07` and activate custom mode. Indices 0–7 correspond to 60, 100, 230, 500, 1100, 2400, 5400 and 12000 Hz. |
| `51 58 57 27 01 00` | General status. Reply uses the same type-2 TLV header, with battery tag `01` length 3, tag `02` length 4, and tag `03` for name. |

The `27` handler at `09a0ce` requires a zero-length request and emits no preset or custom-curve tag.
PairFree enables the eight-band path on an exact 6.5 reply, remembers the user's last setting on this phone
and leaves the initial curve unknown. It sends the 30-byte custom packet as one value, requiring MTU 33 or
higher. The firmware's `ff14` characteristic declaration at `140090` advertises both write modes (`0c`).
Other firmware uses the 5.3.0 layout when it supplies the associated EQ readback. Earlier 6.x builds
need their own verification before expanding the 6.5 gate. Fairphone dated the 6.5 update to July 2024 and bundled it
in app 2.1. The public archives for Android 1.0, 1.1, 1.2, 2.0 and 2.1 listed those releases, but the download endpoint
returned placeholder images during the archive check. The available 5.3.0 reference includes 6.5 and no earlier
original Fairbuds image. [Fairphone 6.5 announcement](https://forum.fairphone.com/t/software-update-fairbuds-app-v2-1-android-v2-0-4-ios/110213) [Legacy command and preset evidence](https://github.com/jurf/fairbuds/tree/985dac10af87cddda509fe4bbf9bbcb2cf0d1429) [Fairphone Studio EQ band centers](https://www.fairphone.com/stories/tweak-your-fairbuds-eq-settings-like-a-pro)

## Fairbuds XL, both generations

`FairbudsXLProviderAndroid` binds `GAIABREDRService`. The serial picker accepts `00001107-d102-11e1-9b23-00025b00a5a5`
or standard `00001101-0000-1000-8000-00805f9b34fb`. PairFree tries standard SPP if the GAIA service fails.
The scanner’s `1100-d102` UUID is a discovery hint. GAIA v2 framing is
`ff 01 flags length 00 0a commandBE payload`. A response sets bit 15 of the command and starts with status zero on success.
The relevant SDK classes are `p9.e`, `k9.a`, `k9.d`, `k9.f`, `k9.i` and `q9.b`.

| Command | Meaning |
|---|---|
| `0304` | Firmware build. Success payload is 17 bytes including status, with the unsigned build in the final byte. Builds ≤200 use v1 presets and builds >200 use v2 presets. APK anchors are 90 and 208. |
| `0302` | Headphone battery. Status followed by unsigned BE millivolts. Thresholds for 10–100% are 3300, 3470, 3550, 3600, 3640, 3700, 3800, 3910, 4030, 4160 mV. Below 3300 mV is 5%. |
| `0294` / `0214` | Read/write selected preset. |
| `0220` | Enable user EQ with payload `01`. |
| `029a` | Read `01 id`, reply `status 01 id valueBE16`. |
| `021a` | Write `01 id valueBE16 01` on preset 1. The final byte applies the change. |

| ID | XL v1 | XL v2 |
|---|---|---|
| 0 | Amsterdam | Default |
| 1 | Custom | Custom |
| 2 | Tokyo | Bass Boost |
| 3 | Boston | Podcast |
| 4 | Copenhagen | Detail Clarity |

Parameter `id = (band << 4) | type`. Band indices 1–5 target 60, 250, 1000, 4000 and 12000 Hz. Types are
0 filter, 1 frequency, 2 gain and 3 Q. Filter codes 10, 13, 13, 13 and 11 correspond to the two shelves and three peaks.
The frequency is unsigned Hz × 3, gain signed dB × 60 and Q unsigned `round(0.7 × 4096) = 2867`.
Master gain ID `01` takes zero. PairFree follows the app’s read-shape, correct-shape and set-gain paths
and reads back the selected preset and gains. The gain range is ±12 dB.

## Fairbuds 2

`AirohaServiceManager` chooses RFCOMM `00000000-0000-0000-0099-aabbccddeeff` on classic/dual devices or BLE for
LE-only devices. BLE service `5052494d-2dab-0341-6972-6f6861424c45`, write `43484152-2dab-3241-6972-6f6861424c45`,
notify `43484152-2dab-3141-6972-6f6861424c45`, MTU request 512. See `l7.c`, `n7.b` and `p7.j`.
RACE uses `05 type lengthLE16 idLE16 payload`, and length includes the ID. Command `5a`, response `5b`, indication `5d`.
MMI module replies have the LE module number before status.

| Command | Request and reply |
|---|---|
| `0cd4` | Read agent side. Status + side (0 left, 1 right). This maps agent/partner battery reports to physical sides. |
| `0cd6` | Read agent (`00`) or partner (`01`) battery. Indication payload is status, role and percent. The initial status response has no battery. |
| `0015` | Read case battery. `ChargingCaseBatteryStage` takes payload byte 0 directly as percent. |
| `1c07` | Read agent firmware. Status, role, text length and version text. |
| `0e30` | Read capabilities with `00 01 00 00 00 00`. Flags begin at absolute byte 8. Flag 7 equal to `02` enables ANC’s optional sync byte `02`. |
| `0901` module `0005` | Read ANC state. Module/status, filter, optional signed gain in hundredths of a dB, optional engine mode. |
| `0901` module `0007` | Read transparency gain as signed LE16 hundredths of a dB. |
| `0e06` | Set mode `00 0a filter mode [sync]`, disable `00 0b [sync]`, or set gain `00 0f gainLE16 [sync]`. |
| `0e17` | Payload selector then state: wind `00`, environment `03`; state `00`/`01` writes, `02` queries. Wind query `00 02` (`AncStageGetWindDetectionStatus`, `w5.j` case 2, called from `m8.l0` case 36); a lone `02` is not a query and gets status `03` (issue #138 report). Write `00 on` (`AncStageSetWindDetectionStatus`). Environment query `03 02`, write `03 on` (`w5.i`). Response and unasked indication (`5d`, `u5.b.a`, notify module 302/303) payload: status, selector, state. As the SDK does, a query or indication counts only with status `00`; the response to a write means the state written when its status is `00`, else the state in its third byte. Up to 0.24.1 PairFree's own send filter dropped the wind write `00 01`, so the toggle could be switched off by the earbuds' indication but never on (issue #138). |
| `2c01` | Ring `01 00 side` with 0 left, 1 right or 2 both. Stop `00 00 02`. `getFindMyBuds` is an SDK cache read. |

The MMI paths are in `m8.l0`, stages `com.airoha.libmmi.stage.b` through `f` and `k`, `f8.c`, `u5.b`, `w5.i`/`j`
and `AirohaExtensionsKt`. Filters 1–3 use hybrid mode 0. Filters 5–7, 9–11 and 12–14 use passthrough mode 4, hybrid
passthrough mode 6 and vivid passthrough mode 9. The UI gain span is −20 to 0 dB. The first switch into a mode uses
the last read filter where available or standard ANC filter 1 or passthrough filter 5. Wind and environment require successful reads.

### Airoha PEQ

The five factory categories are 1 Default, 2 Balanced, 3 Bass Boost, 4 Treble Boost and 5 Voice. Their coefficients live
in firmware. `AirohaServiceManager.customEqPayload` supplies category 101, −12 dB master gain, unit Q and filter type 2.
The 10 DSP bands are 200, 280, 400, 550, 770, 1000, 2000, 4000, 8000 and 16000 Hz. UI gains go at 200, 550,
2000, 4000 and 16000 Hz and the hidden bands get zero. The SDK builds 44.1/48/88.2/96 kHz blocks for this request.
The UI extra data has both category and payload ID set to 101, sample-rate mask `0x66` and master gain −1200 in hundredths.
The UI rescale flag is zero.

PairFree reuses its [shared Airoha PEQ implementation](../jbl/PROTOCOL.md). NV `1002` identifies chip and `1001` identifies
1568’s NVDM variant. The active `0901` module zero group is resolved through the device’s audio path and subset records.
`0900 00 00 group` selects a preset. Custom uses `0e2b` sync, `0e03` realtime coefficients, then the reply-driven
PEQ save stages for both earbuds, including `0d01` relay, followed by readback. A refused or unanswered command ends the transfer.
The four-rate coefficient frames exceed one GATT value. The vendor's `m7.e.n` slices the serialized frame into
consecutive values of at most 512 bytes and posts each to `r7.c` and the GATT writer. There is one RACE header.
PairFree follows this framing, limiting each write to the smaller of 512 and the negotiated MTU minus 3, and
waits for the RACE reply after all chunks have been sent. It closes the GATT stream if a write fails during
this sequence so that a later command cannot follow an incomplete RACE frame. This path also handles long
peer relay packets. Incoming RACE bytes are reassembled from the encoded length across notifications.

## Command ids and the gap audit

`data/fairbuds/commands.json` lists the command ids of the three tables above by family (`qxw`, `gaia`, `race`). `GapAuditTest` checks that each family's session file writes each id or that `data/unused_ids.json` explains it: `24` (factory reset) and `2D` (rename) of the original Fairbuds' firmware are never sent.

## What the firmware handles beyond the app

Read from the firmware images the app bundles (owner, 2026-11-30), outside the repository. The app has no control for any of these.

### Original Fairbuds, firmware 6.5

The QXW dispatcher's table (`tbb` at file offset `09a052`) has eight commands: `10` preset, `20` curve, `27` status, and:

| Command | Handler | PairFree |
| --- | --- | --- |
| `2C`, type `02`, length `01`, mode | Logs "app set anc mode %d" and calls `app_anc_loop_switch_user`. The in-ear routine `app_in_ear_ctrl_anc_func` (`100068`) gives the numbers by its messages: 0 off, 1 transparency, 2 noise cancelling. | Noise control on the Home tab. |
| `26`, type `01`, length `01`, on | `set_JSA1228_disable` (the JSA1228 is the proximity sensor): `00` disables it, anything else enables it. Stored with the EQ mode ("eqmode, Wear_det_disable"). | Wear detection on the Controls tab. |
| `2A`, type `01`, length `01`, on | Starts a repeating timer, `app_search_bt_warning_timer_handler`, playing the warning tone; `00` stops it. | Find my earbuds, confirmed first. |
| `24` | `app_bt_factory_reset_from_ble_cmd`. | Never sent. |
| `2D` | Renames the earbuds. | Never sent (PairFree renames no earbuds). |

None of them is reported back: the `27` reply holds battery, four fixed bytes and the name. A row shows only what was set in the connection. Revision 1.1 (firmware 6.6) has no image in the app, so these are offered on 6.5 alone.

The `20` handler copies `0x18` bytes (`09a196`), eight rows, which confirms that the app's own five-row write does not fit this firmware.

### Fairbuds XL, both generations

The images are Qualcomm QCC512x upgrade files with their debug text. The GAIA handler names `SET_LED_CONTROL` and `SET_VOICE_PROMPT_CONTROL` besides the EQ commands. With the numbers of Qualcomm's library, which the app bundles (`qa.r2`): LED get `0287`, set `0207`; voice prompts get `028A`, set `020A`; one byte, 0 or 1. PairFree shows each once the headphones answer its read.

The images also store a standby timer, a transparency level, an ANC type and the ANC button's choices. The code that handles them is XAP, which the tools here cannot disassemble, and no message number for them is known (checked: the images' strings, the app's command list).

### Fairbuds 2

The image is encrypted or compressed throughout (entropy 8.0 bits per byte, no LZMA stream found), so nothing is taken from it.
