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
The notification boundary supplies the frame length.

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

The independent Fairbuds EQ tool at `985dac10af87cddda509fe4bbf9bbcb2cf0d1429` matches the transport and gain arithmetic.
It documents eight bands and different Main/Studio IDs. Blocked for that alternate write path until a device report identifies
the firmware using it. Checked: upstream `protocol.py`, and 5.3.0 `TWSCommand.setCustomEqRequest` and `parseGetInfoResponse`.
[Fairbuds EQ tool](https://github.com/jurf/fairbuds)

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
| `0e17` | Wind query `02`, reply `status 00 on`, write `00` or `01`. Environment query `03 02`, reply `status 03 on`, write `03 on`. |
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
Four-rate coefficient writes exceed a single GATT value and are offered over RFCOMM.
Blocked for custom GATT EQ until large-value behavior is confirmed. Checked: `p7.j` characteristic
writes, `m8.t1` PEQ stages and the shared encoder’s coefficient sizes.
