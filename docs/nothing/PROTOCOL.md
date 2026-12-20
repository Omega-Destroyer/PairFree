# Nothing and CMF protocol

How Nothing and CMF earbuds and headphones are controlled, as PairFree does it. Users' device
reports from a Nothing Ear (B171, issue #41) and Ear (open) (B174, issue #91) are the only trials with PairFree so far.

## 1. Sources

- **Nothing X 3.4.15** (`com.nothing.smartcenter`), decompiled outside the repo on 2026-10-18.
  The app's screens are Flutter, but the protocol is plain Kotlin:
  - `com.nothing.protocol.model.Message`: the frame.
  - `HeadsetSppConnector`: sending, timing, sequence numbers and response codes.
  - `com.nothing.base.protocol.constant.ProtocolConstant`: the command table.
  - `com.nothing.core.ext.TWSDeviceExtKt` and `com.nothing.earbase.os.DeviceProtocol`: the payloads.
  - `IOTProductDevice*`: the models.
  - `ear_white_list.json` in its Flutter assets: the feature table for each model.
  None of its code or files are in the repo. `data/nothing/commands.json` and
  `data/nothing/devices.json` hold the facts read from it.
- **[nada](https://github.com/chukfinley/nada)** by chukfinley (MIT): an Android app read from
  Nothing X 3.6.1 and tried on a CMF Buds 2 Plus (B184). Its noise reports are in
  `data/nothing/test_vectors.json`.
- **[nadamas](https://github.com/ezvk/nadamas)** by ezvk (MIT): a Linux app, a fork of
  SoaOaoS's [something-x](https://github.com/SoaOaoS/something-x) (MIT). It was tried on an Ear (2),
  an Ear (3a) and a CMF Buds Pro 2. The Ear (3a)'s product id, the codec values and the touch
  control finding (section 5) come from it.
- **[ear (web)](https://github.com/radiance-project/ear-web)** and
  [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge) cover the older models. Their
  licence is AGPL (ear (web)'s LICENSE file says so, although its README says GPL-3.0), so they
  are used for facts only. nada lists the commands where ear (web) is wrong.

Where nada and Nothing X differ, Nothing X wins, unless a hardware test settles it. Section 5
names each such case.

## 2. Frame

Classic Bluetooth serial (RFCOMM). The service UUID is `AEAC4A03-DFF5-498F-843A-34487CF133EB`.

```
55 | control (2) | command (2) | length (2) | fsn | payload | crc16 (2)
```

Every number of two bytes is low byte first.

- **control:**
  - bits 0 to 4: the response code (0 success, 1 failure, 2 not activated, 3 not supported,
    4 invalid parameter, 5 verification failure, 6 validation failure, 7 time-out without ack,
    8 time-out).
  - 0x20: a CRC follows.
  - 0x40: multi-frame.
  - bits 8 to 11: the device type, 1 for earbuds and headphones (2 is a watch).
  - Nothing X sends 0x0160 (`55 60 01`); the Ear (1) takes no CRC, so 0x0140.
  - Replies seen carry 0x0120 or 0x0160 and the response code.
- **command:** reads are C0xx, writes F0xx, events the earbuds send unasked E0xx, and debug FCxx.
  A reply carries the command it answers with bit 15 cleared: `C007` → `4007`, `F00F` → `700F`.
  Events keep bit 15.
- **fsn:** counts 0 to 253, then starts over (`HeadsetSppConnector.createFsn`).
- **crc16:** CRC-16/MODBUS (reflected polynomial 0xA001, initial 0xFFFF) over every byte before
  it. Its check value for "123456789" is 0x4B37.
- **Reading what the earbuds send (2026-12-11, issues #255, #335 and #341):** Nothing X does not check the CRC of anything it receives
  (`Message.checkPacket` has no caller), and its splitter (`XDefaultParser.getReceiveCommand`) takes a frame that sets the CRC bit but
  arrived as exactly header and payload (`length + 8` bytes in one read) as one without CRC bytes, and `length + 10` otherwise. nada
  (written against a CMF Buds 2 Plus) accepts a frame whose CRC does not match, with the comment "some devices have buggy CRC", and
  nadamas logs the mismatch and goes on. PairFree used to drop every frame whose CRC it could not verify, so CMF Buds that answer with
  a CRC it did not match looked like earbuds that answer nothing. `NothingParser` now takes a frame when its CRC matches, when it does
  not but the frame ends where the bytes read end or the next `55` begins, and when the CRC bytes are missing (the next `55` follows the
  payload, or the read ended exactly after it, as Nothing X takes it). It counts each kind and the device report's `Frames read:` line
  gives the counts, the bytes skipped and the first four bytes, which tells a CRC that differs from a stream that is not Nothing's
  at all (a Hands-Free channel answers with AT text, nadamas found). Whether these earbuds send a bad CRC or none is not known: the
  reports carry byte counts only.
  **The CRC rule itself (2026-12-15):** Nothing X's `Message.obtainCrc16` calls `Utils.obtainCrc16`: initial 0xFFFF, polynomial 0xA001 reflected, no final xor,
  over start byte, control, command, length, fsn and payload (every number low byte first), written low byte first. `NothingFrame.crc16` is that, and it
  verifies the frames Nothing X sent (`data/nothing/emulator_vectors.json`) and a Nothing earbuds reply (`test_vectors.json`). The CMF Buds' replies
  (four reports, every frame) do not verify, so they follow another rule or carry none. A frame that fails is tested against twelve other rules
  (`NothingParser.matchingVariant`: without the start byte, the command's bit 15 set or clear, the request's control field, without the fsn, the payload
  alone, ARC, XMODEM, CCITT-FALSE, KERMIT, X-25, a byte sum, each low or high byte first) and the device report's `CRC rule:` line names the one a report's
  frames follow. Registry: `nothing-cmf-checksum-never-matches` (needs a report with that line).
  **B195 (2026-12-15):** a CMF Buds Pro 2 reporting product `B195` (issue #341) is in no Nothing X 3.10.5 table. Its key table answer (`C018`, 15 keys) has
  exactly the keys of B172 and B187, so `devices.json` lists B195 with B187's features and gestures, marked inferred in its `source`.

## 3. Session

- **Activation:** Nothing X reads the protocol version (`C001`) first on every model whose
  protocol class sets `isNeedActivate`, which is all but the Ear (2) and the Ear (a).
  - nada sends no activation at all and works on a B184.
  - nadamas follows `C001` with `F001` (protocol activated, no payload).
  - PairFree sends `C001` like Nothing X. It sends `F001` only if a reply comes back with
    response code 2 (not activated), and then reads everything again, once.
- **Opening the channel:** Nothing X (`BaseSppConnector`) opens the serial service by its record, twice, and when that fails opens RFCOMM channel 15 directly (`createRfcommSocket(15)`); PairFree's third attempt does the same (`SppLink`, issue #77: a CMF Buds Pro 2 on a Nothing phone failed both record lookups after about 5 s each). Whether the phone's own earbud integration holds the channel is not known. On Windows (`WinsockLink`) PairFree likewise opens channel 15 directly when Windows' service lookup fails. Issue #255 (CMF Buds 2a, Windows, 0.24.0): the channel opened and no answer came back that PairFree understood. The 0.24.1 reports of #255 (phone 191 bytes sent and 279 received, Windows 131 and 243), #335 (CMF Buds Neo, 81 and 162) and #341 (CMF Buds Pro 2, Windows, 201 and 311) showed bytes arriving at about one frame per read: the earbuds answered and PairFree's frame reader dropped the frames (section 2, reading what the earbuds send).
- **Timing:** Nothing X sends one command at a time and waits for its reply: 5 s for most,
  1 s for the version read. It leaves 40 ms between writes.
  - PairFree waits up to 1 s per command. A read the earbuds lack gets no reply at all on some
    models: nadamas found the Ear (3a) silent.
- **Reads on connect:** model `C01C`, firmware `C042`, battery `C007`, noise `C01E` (with
  payload `03`), EQ preset `C01F`, extra features `C00E`, low lag `C041`, bass boost `C04E`,
  spatial audio `C04F`, codec `C029`, touch controls `C018`. The battery is read again every
  30 s.
- **Unsupported reads:** a read the model lacks is answered with response code 3, with an empty
  payload (nadamas: the CMF Buds Pro 2 does this), or not at all. Any of these hides the
  setting.
- **Events:** the earbuds send battery (`E001`) and noise (`E003`) changes, in the same layouts
  as the reads.
- **After a write:** PairFree reads the setting again 3 s later.
- **Never read:** `C005`, `C006`, `C016` and `C028`. They hold the serial number, the
  manufacture data and the paired devices' addresses (`private` in `commands.json`).
- **Never sent:** factory reset `F03D`, the firmware update commands, calibration and the debug
  commands (`never_send`).

## 4. Commands

`data/nothing/commands.json` lists all 137 by Nothing X's names. The ones PairFree uses:

| Read | Write | What |
|------|-------|------|
| `C001` | `F001` | Protocol version / activated |
| `C01C` | | Device model (product id) |
| `C042` | | Firmware version, ASCII |
| `C007` | | Battery |
| `C01E` | `F00F` | Noise mode |
| `C01F` | `F010` | EQ preset |
| `C00E` | `F004` | Extra features (in-ear detection) |
| `C041` | `F040` | Low lag mode |
| `C04E` | `F051` | Bass boost and its level |
| `C04F` | `F052` | Spatial audio, head tracking |
| `C029` | `F01C` | Codec |
| `C018` | `F003` | Touch controls |
| | `F002` | Find the earbuds |

## 5. Payloads

- **Device model (`C01C` reply):** two bytes, printed in reverse as hex: `84 B1` is `B184`
  (`DeviceModelEntity`).
- **Battery (`C007`, `E001`):** a count, then a part and its level for each. The parts are
  1 a watch, 2 left, 3 right, 4 case and 6 both, which is how headphones report one battery.
  Bit 7 of the level marks charging.
- **Noise (`C01E`, `E003`):** groups of three bytes: type, value, 0.
  - Type 1 is the mode in effect. Type 2 is the cancelling strength to go back to, and it keeps
    its value while noise cancelling is off.
  - The modes (`DeviceNoiseReduction`, `DeviceConstant`): 1 high, 2 mid, 3 low, 4 adaptive,
    5 off, 6 comfortable, 7 transparency, 8 a second adaptive. PairFree shows 1 to 5 and 7.
  - To set: `F00F 01 <mode> 00`.
  - nada measured a B184: transparency gives `01 07 00 02 04 00`, high gives `01 01 00 02 01 00`.
- **EQ preset (`C01F`, `F010`):** the preset as a two-byte number: 0 balanced, 1 voice, 2 more
  treble, 3 more bass, 4 Dirac, 5 custom.
  - Nothing X agrees with itself in three places: `EQModeEntity`, `BaseNothingEarImpl.parseEqModel`
    and `BaseEqualizerViewModel`. Its screen lists them as balanced, more bass, more treble,
    voice.
  - nada and nadamas number them in that screen order (1 more bass, 3 voice). Nothing X wins
    until a report settles it.
  - Models whose feature table sets `eq` to 0 use Dirac Opteo presets, which PairFree does not
    know (section 6).
  - PairFree shows the presets on the Sound tab's equalizer for the models it knows; for a product
    id it does not know, as a row.
- **Custom EQ (`C044`, `F041`):** what Nothing X calls the simple custom EQ
  (`SimpleEqualizerViewModel.setCustomEQ`, `CustomEQ`). Picking it sets the EQ mode to 5 (`F010 05 00`);
  each change then sends the curve:
  - A count (3), the total gain as a little-endian float, then per filter its type (0 low shelf, 1 peak,
    2 high shelf), and its gain, frequency and Q as little-endian floats. Nothing X sends the peak, then
    the high shelf, then the low shelf (its radar's mid, treble and bass).
  - The gains are whole dB from -6 to 6 (`EQLabelItem.convertToGain`); the total gain is minus the
    highest gain, or 0 when none is above 0.
  - Each model's frequencies and Qs are in the feature table (`customEQ`: `freqLow`, `qLow`,
    `freqPeak`, `qPeak`, `freqHigh`, `qHigh`), `simple_eq` in `data/nothing/devices.json`.
  - `CustomEQ` sizes its buffer at 16 bytes a filter and fills 13, so 9 zero bytes follow the three
    filters; PairFree sends them too.
  - **Two routes, two sets of numbers.** On an Android phone the app opens each product's own `EqualizerActivity`
    (`IOT<codename>Action.startEqualizerActivity`; Nothing OS phones get an `OsEqualizerActivity`), whose view model
    (`BaseEqualizerViewModel.getFreq`/`getQ`) writes constants of its own; `SimpleEqualizerViewModel` takes the numbers
    from the feature table. A virtual Ear (2) run (`VIRTUAL_TESTING.md`) invoked the Ear (2)'s own view model by hand and
    got the wire frame `F041 03 …` with the **high shelf at Q 0.7** (the feature table says 1.0). PairFree uses 0.7 for the
    Ear (2) (B155). The own view models of the other products say (decompiled 3.4.15, not observed running):
    Ear (2), Ear (a), Ear and Ear (open) (`ear.two`, `ear.color`, `ear.twos`, `ear.flaffy`): 140 Hz Q 0.8, 980 Hz Q 0.7,
    3400 Hz Q 0.7; Ear (stick), CMF Buds Pro, Neckband Pro, CMF Buds, Headphone (1), CMF Buds Pro 2 (B172), CMF Buds 2 and
    2 Plus, CMF Headphone Pro (`ear.stick`, `corsola`, `crobat`, `donphan`, `elekid`, `espeon`, `girafarig`, `gligar`,
    `forretress`): 140 Hz Q 0.8, 980 Hz Q 0.66, **3500 Hz** Q 1.0. The feature table gives the CMF models 6900 Hz and Q 0.7
    for the peak. Those models keep the table's numbers until a run shows which route the app takes (it is open whether a
    phone that is not a Nothing phone takes the product's own screen for all of them); hoothoot, heracross, hitmontop and
    earthree have no own view model and use the table.
  - `C044` answers in the same layout without the zeros, so PairFree reads the curve back.
- **Extra features (`C00E`, `F004`):** a count, then a feature and its value for each. Feature 1
  is in-ear detection (`DeviceExtraFeatureStatus`). Set with `F004 01 01 <on>`.
- **Low lag (`C041`, `F040`):** 1 on, 2 off. Nothing X's Flutter screen writes **one byte** (`F040 01` and `F040 02`;
  virtual Ear (2) run), as nada lists it; the Kotlin builder the first reading took it from pads a second byte, which
  PairFree sent up to 0.8.x. The answer (`C041`) is read from its first byte.
- **Bass boost (`C04E`, `F051`):** on, then the level 1 to 5. Nothing X's plain switch writes
  level 5. nada found that with spatial audio on, a bass write is acknowledged and ignored.
- **Spatial audio (`C04F`, `F052`):** the first byte is the mode (0 off, 1 on, 2 concert, 3 movie; 4 is game, which no table of 3.10.5 offers a Nothing model), the second head tracking on the models that have it.
  Read 2026-12-20 from Nothing X 3.10.5's Dart (`NtEarSpatialAudio.obtain` at 0x1c1e784 and `parser` at 0x3774c24, `EarSpatialAudioCard.initSpatialList` at 0x2d6169c): the table's `spatialAudio` is a bit mask that decides which options the card lists,
  bit 1 head tracking, bit 2 on, bit 8 concert, bit 16 movie, bit 32 game (a bit that is set offers it; bit 4 adds no option there). 7 (Headphone (1), Headphone (1) Pro) is on and head tracking; 6 is on; 28 (CMF Headphone Pro B175, Headphone (a) B186 and B198) is concert and movie.
  PairFree shows those three as a choice (off, on, concert, movie; `spatialModes` in `data/nothing/devices.json`) and keeps "on", which the card also reaches there through its Audiodo path. Nothing X's Kotlin layer says `hasHeadTrack` is true for the B175 (`IOTProductDeviceForretress`) although its mask has no head tracking bit; PairFree keeps the head tracking switch there until a report says otherwise.

- **Codec (`C029`, `F01C`):** two bytes: 0 standard (SBC and AAC), 1 LHDC, 2 LDAC.
  - Nothing X's builder writes only 0 or 1.
  - nadamas found that the Ear (3a) acknowledges and keeps 1 yet offers no LHDC, and that 2
    turns LDAC on. PairFree writes 2 for LDAC.
  - The phone picks the codec when the earbuds connect, so a change takes a reconnect.
- **Find (`F002`):** the part (2 left, 3 right) and on or off. Headphones take the on or off
  byte alone (`TWSDeviceExtKt.whereAmI`, side 5).
- **Touch controls (`C018`, `F003`):** the reply is a count, then device, button, gesture and
  action for each. A write is `F003 01 <device> <button> <gesture> <action>`, as Nothing X
  writes it (`DeviceProtocol.setGestureData`).
  - **Devices:** 2 left, 3 right, 4 the case (the CMF Buds Pro 2's dial, Nothing X's Smart Dial,
    or the Ear (3)'s case button), 6 the whole product.
  - **Buttons:** 1 the gesture itself (the roller on the headphones, Nothing X's scroll wheel), 5 the
    CMF Headphone Pro's slider (bass or treble), 10 the headphones' control button, 9 what the same
    gesture does during a call. PairFree names the button in each row's key (`_roller`, `_slider`,
    `_button`, `_call`), so the roller's hold and the button's hold are separate rows. Nothing X lists
    the call actions as a gesture's second operation group (`default_call_controls`, with
    `callControlsButton` 9); the CMF Buds Pro 2's dial has them for double press (answer, or answer
    and mute during a call) and triple press (hang up or decline). Its default key table holds
    both entries (`04 09 02 01`, `04 09 03 01`).
  - **Gestures:** 1 single, 2 double, 3 triple, 7 hold, 9 double and hold, 10 turn (the dial; its
    action is 23, volume, or 1, none).
  - **Actions:** Nothing X's operation numbers, `ACTIONS` in `NothingSession`: 3 answer, 23 volume,
    25 answer or mute, 26 hang up or decline, 17 game mode, among others. The default hold action
    0x16 is a noise cycle the operation lists do not name. 31 is Nothing's news summary, offered on
    Nothing phones; PairFree leaves it out.
  - The dial locks and unlocks with a double press and hold, which Nothing X shows but does not let
    the user change.
  - nadamas wrote new double-press actions to an Ear (3a): it acknowledged them and read them
    back, but kept the old behaviour. Whether that model needs something more is open.

## 6. Models and the feature table

`data/nothing/devices.json` has a row for each model's product id. The name comes from Nothing X, or
from nada and nadamas where Nothing X 3.4.15 gives only a project number. The rest comes from
Nothing X's `ear_white_list.json`, with one entry per firmware range. The ranges name the last two
fields of the firmware (`*.*.1.74`).

Nothing X reads that table in its Dart code, which PairFree cannot read. Two fields are decoded
from what the models are known to have:

- **`ancLevel`:** a bit for each noise mode: 0 high, 1 mid, 2 low, 3 adaptive, 4 transparency,
  5 off.
  - The Ear (stick) settles bits 4 and 5. It has 33 (bits 0 and 5) on firmware x.x.2 and later,
    and Nothing X's own code (`IOTEarStickWhite`) says it has noise cancelling only from x.x.2
    and never transparency.
  - The other values fit what the models offer: the Ear (1)'s 53 is high, low, transparency
    and off ("maximum" and "light"), the CMF Buds' 49 is one strength.
- **`highQualityAudio`:** 2 LHDC, 4 LDAC. 7 is the Ear (2024), which has both.

`eq` set to 0 marks the CMF models with Dirac Opteo presets, which are sent as `F01D`/`C050`. Their
names are not in the Kotlin code, so PairFree leaves them out.

The Ear (3a) (B190) is newer than 3.4.15. Its row comes from nadamas, which read its product id
and tried its features. A product id PairFree does not know gets every setting its earbuds answer
for.

## 6.1 Advanced equalizer (2026-11-29)

Eight parametric bands, from Nothing X's `EQEntity`, `AdvanceEQViewModel` and `EQAlgorithm`, and a user's recording of Nothing X with an
Ear (open) (`data/nothing/reports/B174_1.0.1.28.txt`, issue #91), which PairFree's bytes match.

- **Switch:** `F04F` the mode and a 0 (`01 00` on), as the recording shows (3.4.15's Kotlin sends the mode alone; off is taken to have the same
  second byte); `C04C` reads it. Nothing X turns it on with its advanced tab and off with its simple one.
- **Curve:** `C04D` with `FF 00` (the curve in use) or `00 00` (profile 0) answers, and `F050` writes: the profile index, the band count (8), the
  total gain (a little-endian float), then per band the filter type (1 peak) and floats for gain, frequency and Q. A count of 0 is a curve never set.
- **Profile index:** Nothing X writes every curve it makes with profile 0 and keeps its named profiles on the phone, so PairFree writes the
  index it read, 0 on a curve never set.
- **Limits:** gain -6 to 6 dB in half steps (`EQGainDragBar`), Q 0.1 to 10, and each band's frequency within its own range (20-99, 100-199,
  200-399, 400-999, 1000-2999, 3000-5999, 6000-11999, 12000-20000 Hz; they start at 55, 110, 220, 440, 1320, 3300, 6600 and 13200 Hz).
- **Total gain:** 0 for a flat curve (the recording's), else minus one more than the whole dB of the curve's highest point, worked out as
  `EQAlgorithm` does: peaking filters at 441000 Hz with the gain and frequency cut to whole numbers, each point held as a float. A cut alone
  therefore goes with -1 dB.
- **PairFree:** the Sound tab's switch, then while it is on a gain row for each band, the frequency and Q of a chosen band, and a reset to
  flat. It does not switch the mode off when a preset or the three-band curve is chosen (the screen says to turn it off first), since PairFree
  sends that equalizer again on every connection.
- **Not seen:** filter types other than peak (the editor makes none), a curve with gains in a recording, and a real earbud taking PairFree's write.
  Nothing X's import, sharing and named profiles stay on the phone and are not part of the protocol.

## 6.2 What a real Ear (open) confirmed (issue #91, 2026-11-28)

Nothing X's own messages in that recording match PairFree's: the key table and `F003` writes (a count of 1, device, button, gesture,
action; pinch and hold's 18 is volume up and 19 volume down, 11 the voice assistant, 1 no action), low lag as `F040` 01 on and 02 off,
and the reads PairFree sends. `C00E` answers nine switches (wear detection, game mode, fast pair, new mobile, multi split, auto answer,
noise reduction for cancelling and for calls, volume adjust); Nothing X 3.4.15 writes only wear detection (`extraFeatureStatus`), so
PairFree offers no others. The app there also sent `C063`, `F00A` (the clock), `F070` (not in 3.4.15) and `FC21` (a log), none of which
PairFree needs.

## 6.3 Nothing X 3.10.5 (read 2026-12-01)

The owner supplied Nothing X 3.10.5; its Kotlin layer, command table and bundled lists were read as for 3.4.15 (decompiled outside the repo).

- **Products added:** Headphone (a) (B198 and B186; a user's report is B198), Headphone (1) Pro (B192), CMF Clip Pro (B189), CMF Buds Neo
  (B193) and B201, which the app names nowhere (it shares the Ear (3)'s table row). Names are from `devices_info_list.json`. None has a Kotlin
  class: the app drives them with its generic protocol (CRC, activation). E494 and E495 are speakers and are left out.
- **Feature table:** the Ear (open) has the presets and the advanced equalizer from 1.0.1.28; the Ear (3a) is now Nothing X's own row (bass
  boost off, unlike nadamas'; the advanced equalizer and the fit test on); some gesture tables and Dirac values changed.
- **Sound leakage protection** (CMF Clip Pro, `supportLeakageProtection`): the scenario mode, `F075` writes and `C071` reads one byte, 2
  protection and 0 off (`EqualizerLeakageGuard.isLeakageOn`, `SCENARIO_MODE_OFF`). Inferred for the write: the app was seen in code to write 0,
  and 2 is the value it treats as on.
- **Middle equalizer** (Headphone (1) Pro, `supportMiddleEq`): `C06C`/`F06C` its mode, `C06D`/`F06D` its curve, four bands. blocked: the app turns
  it off for everyone; checked: `AdvanceEQViewModel.resolveSupportMiddleEq` and `UnknownFunction.isSupportMiddleEq` both return `false` in
  3.10.5 (`data/completeness.json`). Nothing's own page for the headphones says the advanced equalizer can "control individual drivers", which the
  eight-band curve is taken to be.
- **Head tracking:** the Headphone (1) Pro's page lists "Spatial audio with head tracking", so PairFree offers it there (the write then carries
  the second byte). The Headphone (a) has no head tracking option in the app's card (bit 1 of its `spatialAudio` is clear, see Spatial audio above), which offers concert and movie instead.
- **Also new:** studio mode (`C068`, `E01C`; read only in the app), detail enhancement (`C069`/`F069`; no product has it), and an unnamed mode
  (`C072`/`F076`). `data/unused_ids.json` says why each is unused.
- **The Flutter layer of 3.10.5:** readable since 2026-12-20: blutter's dump without its analysis step (`--no-analysis`, in the Docker image the Moondrop research built) works on this Dart 3.13.2 snapshot and gives the object pool and every function's address, which `dartdis.py` then disassembles. What was read that way: `ultraBassType`, the spatial audio card's options and the bass card (below).

- **`ultraBassType`** (3 on the CMF Buds Neo and the Headphone (a), `privateCode` 247, 248, 251 and 252; 0 on 256 and 257; read 2026-12-20 from Nothing X 3.10.5's `libapp.so`, Dart 3.13.2, dumped with blutter in its no-analysis mode and disassembled): the field is read in two places only. `bassBoostName` (0x2ed2154) titles the card "Bass Tuning" when the product's `privateCode` is not 246, otherwise "Bass Enhancement" for a CMF product and "Ultra Bass" when `ultraBassType` is 3; `useBassBoostV2` (0x29209b8) is true when `privateCode` is 247 and `ultraBassType` is 3. That one decides the bass card's type, the request builder (`NtEarBassEnhance.obtain` or `obtainV2`) and the reply parser. Both builders write `F051` (the Kotlin layer's `SET_BASS_BOOST`, two bytes: a flag, a level), so no new command exists; they differ in the level byte (the level as it is, or the level times five) and the parser divides the reply by 2 or by 5. The bass slider is a three-position control (`EarBassEnhancementSlider`, `_buildSlotIndexes`). Which path writes which byte for which product is not settled by the code alone: the builders' names and the branch that picks them disagree (`useBassBoostV2` true calls `obtain`), and PairFree's 1 to 5 range comes from nada's recording of a B184. blocked: the level byte of the 247 products is not built; checked: the two readers above, the builders and the parser in `nt_ear_bass_enhance.dart`, the slider's `_handleSelected`, `actionBassBoost` and `originActionBassBoost`, and `TWSDeviceExtKt`'s three `F051` builders, which write the level byte the caller gives. Registry item `nothing-ultra-bass-type` (needs-report): a recording of Nothing X moving the Ultra Bass slider on a CMF Buds Neo or Headphone (a) settles the bytes.

None of this has been tried on earbuds, apart from what the user's Headphone (a) report shows (PairFree 0.12.0's reads answered).

## 7. Not yet

- **Dual connection** (`F01A` write, `C027` read): built 2026-11-13 from Nothing X's Kotlin (`TWSDeviceExtKt.dual`, `DualConnectViewModel`): one byte, 1 on and 0 off, any
  other value on a read counts as on; shown on the models whose table row has `dual_connection`. The paired devices' list (`C02E`/`E00E` and the connect and disconnect
  writes) holds other devices' addresses and stays unsent. Some models restart after a change (`dualConnectionReboot`, in Dart).
- **Personalised noise cancelling** (`F011` write, `C020` read, `DeviceANCSwitch`): the switch byte, then a calibration byte; PairFree writes only the switch, and
  never starts the calibration (`SET_CALIBRATION`, in the never-sent list). It reads the switch on every model and shows it where the earbuds answer.
- **Read from the Flutter layer (2026-11-13).** Nothing X 3.4.15's Dart code (Dart 3.9.2, `libapp.so` decompiled with blutter in Docker, outside the repo) was read for what the Kotlin
  layer leaves out: **Dirac Opteo presets** (`F01D` write, `C050` read, one byte, `DiracEQMode`: 0 Opteo, 1 rock, 2 electronic, 3 pop, 4 enhance vocals, 5 classical, 6 the custom
  curve; the models whose table row has `diracOpteoSupport`), the **timed power off** (`F00B`/`C011`: the mode, 0 shut down or 1 standby, then the minutes in two bytes, low byte first;
  half an hour to four hours; only the CMF Headphone Pro's row has `powerOffTime`), **call transparency** (`F060`/`C05F`, one byte; the Ear (3)) and the **advanced equalizer's switch**
  (`F04F`/`C04C`, one byte; the models with `advancedEq`). The Dart `EarHelper` has no method for the 3D sound, smart ANC and smart free, adaptive EQ, bass enhancer mode, FIR ANC,
  high volume gain, system audio, box LED or LE switch commands, nor does the Kotlin layer call them, so their payloads are in no source (`data/unused_ids.json` says so for each).
  blocked: the super mic and walkie-talkie modes of the Ear (3) (`F05F`/`F061`) are phone-side audio features, and PairFree does not use the phone's microphone; checked: `supermic/NtSupperMicApi` (watches Android's audio devices, sends no command) and `walktalk/WalkieTalkieService` (a foreground service with a turn-off button, sends no command); what the Dart layer sends for the two commands was not read.
- **Ear tip fit test:** started with `F014` (`SET_LEAK_DETECT`) and the byte 1; the result arrives as `E00D`, one byte per earbud (left, right). The start and the layout are from the open-source web client ear-web and desktop client attune (AGPL-3.0: facts only), which send them on the Ear (2), Ear (a), Ear, Ear (3) and the CMF Buds models; Nothing X's own start sits in its Dart code (`libapp.so`, not yet read, `isSupportEarTipFitTest` gates the screen). Which value means what (0 good, 1 poor, 2 not in the ear) is attune's reading, not Nothing X's: inferred, to be settled by a recording or the Dart code. PairFree offers the test on the models whose feature table says `fit_test` (`NothingTest.fitTestOnTheModelsThatHaveItAndNoOther`).
- **Other features:** personalised noise cancelling and sound (Mimi).
