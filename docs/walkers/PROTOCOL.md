# Walker's protocols

Read from the Walker's Link app 6.0.4 (`com.gsm.walkers2`); see `FINDINGS.md` for the files read. Nothing here has been tried on a device. "Read" means the app's code shows it; "inferred" is reasoned from the code. Every number PairFree uses is in `data/walkers/commands.json`.

## 1. Products and names

The app matches Bluetooth names exactly and case-sensitively. A muff appears twice to a phone: the audio device (its classic name) and a second Bluetooth LE name that carries the controls.

| Product | Classic name | LE name | Family |
|---|---|---|---|
| Razor | `Digital Razor BT 2.0` | `Digital Razor BT 2.0(BLE)` | muff |
| Razor (version 2) | `Digital BT Muff v2` | `Digital BT Muff v2(BLE)` | muff |
| Firemax BT | `Firemax Digital BT 2.0` | `Firemax Digital BT 2.0(BLE)` | muff |
| Recon BT | `Recon Digital BT 2.0` | `Recon Digital BT 2.0(BLE)` | muff |
| XCel | `Xcel Digital BT 2.0` | `Xcel Digital BT 2.0_BLE` | muff |
| Razor WT | `Razor WT BT 2.0` | `Razor WT BT 2.0(BLE)` | walkie-talkie muff |
| Recon WT | `Recon WT BT 2.0` | `Recon WT BT 2.0(BLE)` | walkie-talkie muff |
| Silencer BT (Isolator) | `Silencer BT` | same | GAIA |
| Silencer BT 2.0 (Restrictor) | `Silencer BT 2.0` | same | GAIA |
| Razor XV 3.0 | `Razor XV 3.0` | same | GAIA |
| ATACS | `Walker's ATACS` | same | GAIA |
| Raptor | `Raptor` | same | GAIA |
| Restrictor BT | `Restrictor BT` | `Restrictor BT_BLE` | GAIA |
| Disrupter | `Disrupter` | none | AudioWise |
| Suppressor | `Suppressor` (`Supressor` on early samples) | `LE-Suppressor` (`LE-Supressor`) | Bluetrum |

Spellings in the app's pairing tutorials that its code does not match are accepted by PairFree as guesses: `Isolator™` for the Silencer BT, `Restrictor™BT` for the Silencer BT 2.0, `Recon BT 2.0`, `Walkers ATACS`. "XCEL Digital BT 2.0" and "FIREMAX DIGITAL BT 2.0" differ only in case, which PairFree ignores. An app defect worth knowing: for the Restrictor its connect check compares the classic name against the LE name table, so as written it would not open GAIA; one of the two names is probably wrong on hardware.

A name that holds the word "Walker's" (or "Walkers") and is not in the table is taken as Walker's only when no other brand's word and no model name claims it, so "Walker's AirPods" stays Apple's. PairFree tries such a product as GAIA on the classic address and then as a muff.

## 2. Links and opening

| Family | Link | Services | Notes |
|---|---|---|---|
| muff, walkie | Bluetooth LE to the LE name | service `0000ffc0`, write `ffc1`, notify `ffc2` | no bonding, no handshake; write type as the characteristic asks |
| GAIA | Bluetooth LE to the classic address | service `00001100-d102-11e1-9b23-00025b00a5a5`, write `00001101-...` (with response), notify `00001102-...` | the app reads the data characteristic `00001103-...` to make Android bond; PairFree leaves bonding to the system |
| AudioWise | classic RFCOMM, `00001101-0000-1000-8000-00805f9b34fb` | | no authentication |
| Bluetrum | Bluetooth LE to `LE-Suppressor` | service `436f756e-7472-796d-6174-68001e7c0000`, write `...0001`, notify `...0002` | the app also checks for its firmware service `ff12`, which PairFree never uses |

## 3. Muff frames

`5A command battery 00 volume sleep listening checksum`: eight bytes, the checksum is the sum of the first seven, low byte.

Commands: read `AA`, write `BB`, update `C7`, volume scale `FA`, volume scale notice `AF`, notify `00`.

| Byte | Values |
|---|---|
| volume | the shown value plus 1 |
| sleep | 1 = 2Hrs, 2 = 4Hrs, 3 = 6Hrs, 4 = Off |
| listening | 1 = Universal, 2 = Clear Voice, 3 = HF Boost, 4 = Power Boost |

A write changes one field and puts `1A` ("no change") in the other two; the battery byte carries the last value read.

Conversation: the app subscribes, sends the read, and on the first reply that is not `AF` sends the scale read. A muff that answers with `AF` has 15 steps (the slider is 0 to 14) and the app reads again. A notification of a multiple of eight bytes is parsed from its last eight; frames with command `BB` are the muff's echo and ignored. No polling and no read-back after a write; PairFree reads back after a write.

The 10-step scale: the app's slider is 0 to 10 but it clamps the written byte to 0..10, so its last two places send the same value. PairFree offers 0 to 9, which are all distinct and never send more than the app sends.

Examples: read `5A AA 00 00 00 00 00 04`; set HF Boost with battery 0x55 `5A BB 55 00 1A 1A 03 A1`; set Auto Off 4Hrs `5A BB 55 00 1A 02 1A A0`.

## 4. Walkie-talkie muff frames

`5A command battery volume main sub priority vox checksum`: nine bytes, the checksum is the sum of the first eight. The battery is 0 to 4 (quarters). The volume (0 to 7) has no control in the app; it is written back as last read. Main channel 0 to 21 (shown 1 to 22), sub channel 0 to 99 (0 = Off), priority channel 0 to 22 (0 = Off), VOX 0 Disable, 1 Low, 2 High. A write sends every field with battery 0; the read is sent once after subscribing. An echo of a write is ignored by PairFree (it would show an empty battery; the app does not filter it). Channel presets are kept on the phone only and applying one is an ordinary write.

Example: channel 3, sub 12, no priority, VOX Low, volume 5: `5A BB 00 05 02 0C 00 01 29`.

## 5. GAIA earbuds

`00 0A command(2, big endian) payload`, no checksum. A reply sets bit 15 of the command and starts with a status byte (0 is success). An event is command `4003`, acknowledged with `C003` and status 0.

| Set | Get | The SDK's name | Walker's meaning |
|---|---|---|---|
| `0207` | `0287` | LED control | left ambient volume (0 to 14; Silencer BT 2.0 0 to 7) |
| `0216` | `0296` | 3D enhancement | right ambient volume |
| `0215` | `0295` | bass boost | Auto Off: 0 = 2Hrs, 1 = 4Hrs, 2 = 6Hrs, 3 = Off |
| `0220` | `02A0` | user EQ control | Listening Mode: 0 = Universal to 3 = Power Boost |
| | `0302` | battery level | the battery, two bytes: percent on the Silencer BT, millivolts on the others |

Millivolts are shown as `round((mV - 3250) / 950 * 100)`, at least 0 (the app does not cap the top; PairFree does). The app writes both volumes together.

On connect the app sends feature-discovery reads that include the firmware upgrade commands `0640`, `0642` and `0641`. PairFree sends only `0302`, `0287`, `0296`, `0295` and `02A0`, and the four writes above. It polls the battery every 30 seconds (the app every 5).

The app offers no equalizer on any GAIA model, and none of its screens calls the SDK's equalizer, two-device or find-my classes.

Examples: get battery `00 0A 03 02`, reply for 4000 mV `00 0A 83 02 00 0F A0` (79 %); set left volume 7 `00 0A 02 07 07`; get Listening Mode `00 0A 02 A0`, reply `00 0A 82 A0 00 01`.

## 6. AudioWise (Disrupter)

Request: `50 41 0B seq len op id n data`; `seq` counts 1 to 127 and then 0, `len` is 3 plus `n`, `op` is the group (0 device, 1 DSP, 2 hearing) with bit 7 set for writes.

Reply: `50 49 type`, five bytes nobody reads, the body length (two bytes, low first), the body. Each request gets an acknowledgement (type `01`, body `0B`, sequence with bit 7, status) and then the answer (type `0B`, body `op id n data`). In the hearing group the body's fourth byte is a status (0 OK, 1 not supported, 2 disallowed, 3 no resource, 4 format, 5 parameter, FF fail) before the data. A notification sets bit 6 of `op` and has no status byte.

| Group and id | Data | Meaning |
|---|---|---|
| device 04 | bit 6 both earbuds, bit 0 right | connection status |
| device 05 | left, right, case (percent); notified | battery |
| device 0D | version and custom version | firmware |
| hearing 05 | mode 0 to 7 | Listening Focus (Front 0 to 3, 360 4 to 7) and Listening Mode (Universal, Clear Voice, HF Boost, Power Boost) |
| hearing 1D | left, right (0 to 15) | ambient volume |
| hearing 15 | 1 on, 0 muted; notified | written before each volume write, 1 when either side is above 0 |
| hearing 0B | `v 03 v 03`, `v` = 13 Max Protection, 12 Life Style | mode |
| hearing 09 | write `mode DC or 1C, focus 00`; read with the mode number | Noise Cancelling, kept per mode number (on when bits 5 to 7 of the answer are not 0) |
| DSP 09 | 0 or 1 | equalizer on |
| DSP 07 | ten signed gains, then the same ten | bands 32 Hz to 16 kHz |
| DSP 08 | preamp twice (signed) | preamp |

PairFree reads, in the app's order, the status, battery, mode (then Noise Cancelling for it), volume, ambient mode, switch, firmware and the equalizer. Switching to either mode asks first with the app's words. Noise Cancelling shows only in Life Style. Picking a preset writes the preamp 0 and the bands; a curve written while the equalizer is off turns it on first, as touching a band does in the app. Ear Balance is not a device command: the app keeps two offsets on the phone and sends the sums; PairFree reads the two volumes from the earbuds.

Examples (sequence 01): get battery `50 41 0B 01 03 00 05 00`; set 360 Sound and Clear Voice `50 41 0B 01 04 82 05 01 05`; bands Rock `50 41 0B 01 17 81 07 14 05 04 03 02 FF FE 01 03 04 05 05 04 03 02 FF FE 01 03 04 05`.

## 7. Bluetrum (Suppressor)

`FF type command length data`: type `40` get, `80` set, `20` notify. In replies to a get or set the first data byte is a result (0 success). A reply with no data is ignored.

| Command | Meaning | Data |
|---|---|---|
| 02 | Auto Off | set: one byte of minutes (78 = 2Hrs, F0 = 4Hrs, 68 = 6Hrs, FF = Off as the app writes them) |
| 03 | battery | left, right, case percent |
| 04 | firmware | major, minor, patch |
| 06 | ambient volume | left, right (0 to 14) |
| 07 | volume sync | 0 or 1 |
| 08 | Listening Mode | two bytes, low first: 0 = Universal to 3 = Power Boost |
| 09 | ambient enabled | 0 or 1 |

Command `01` answers the earbuds' Bluetooth address and `05` restores defaults: PairFree sends neither. The app turns 07 and 09 on when they read off at connect; PairFree does that only just before a volume change.

Auto Off is wrong in the app: it writes only the low byte, so its 6 hours (360) becomes 0x68 (104 minutes) and Off (65535) 0xFF, and both read back as Off. The read answers two bytes, low first. PairFree offers 2 and 4 hours and shows the other values it reads; see `OPEN.md`.

### Recorded with real earbuds

@Speedy-Cuber published frames from two Bluetooth logs of the Walker's Link app with a Suppressor (pull request #345, 2026-12-09 and 12-10). They are the vendor app's traffic, not PairFree's, and agree with the code. What they add:
- The app writes this service without a response (PairFree does the same).
- The Auto Off reply is two bytes: 4 hours answers `FF 40 02 03 00 F0 00`. After the app's one-byte 6 hours the earbuds answered `FF 40 02 03 00 68 0C` (0x0C68): the high byte is left as it was or is garbage.
- The earbuds push a change of the Listening Mode made by holding the touch panel as `FF 20 08 01 mode`, with no result byte.
- A battery push `FF 20 03 03 00 64 64` has no case byte and an unexplained first byte, so it is not laid out like the reply. PairFree reads the battery again when one arrives.
- Taps on the earbuds are ordinary media controls, not frames of this protocol.

The retail unit's names are `Suppressor` and `LE-Suppressor`; the app also holds the spellings `Supressor` and `LE-Supressor` for early samples (a switch that is off in this build), which PairFree accepts too.

Examples: get battery `FF 40 03 00`, reply `FF 40 03 04 00 5A 5A 64`; set volume 7 and 7 `FF 80 06 02 07 07`; set HF Boost `FF 80 08 02 02 00`; set Auto Off 2Hrs `FF 80 02 01 78`.

## 8. Server data

No per-model feature list comes from any server: products and features are compiled into the app. Only four feature flags (the Suppressor's among them) and the equalizer preset list are remote.

- Feature flags (Flagsmith): blocked: the request carries the app's environment key; checked: `FeatureFlags`, `FlagConfigurationManagerKt`, `Environment`, whose bundled defaults are all off.
- Equalizer preset list (Firebase Remote Config): blocked: the request carries the app's Firebase key; checked: `RemoteConfigurationManager`, `SoundEqualizerConfigurationManager` and `res/xml/remote_config_defaults.xml`, whose Rock and Dance presets PairFree uses.
- The account and firmware server: blocked: every request carries the app's key or a user sign-in, and firmware is out; checked: the endpoint list of `APIService`.
