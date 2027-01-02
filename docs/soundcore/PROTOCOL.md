# Soundcore (Anker) protocol

**Status:** confirmed on the owner's Space A40 on 2026-10-13
(`data/soundcore/reports/A3936_06.43.txt`): the transport and service, the frame format and
checksum, and the commands for the state, noise control, the EQ, touch actions and touch tone. The
rest is unconfirmed. Everything below comes from reading the source of
[OpenSCQ30](https://github.com/Oppzippy/OpenSCQ30) (commit `bc77a29`, 2026-09-26), an
open-source Soundcore app that supports about 40 models, under GPL-3.0-or-later like
PairFree. [Gadgetbridge](https://gadgetbridge.org/gadgets/headphones/anker/) supports eight
Soundcore models as well. The official Soundcore app cannot be read from 3.9 on (6.4.0, 5.0.24,
4.0.82 and 3.9.13 were tried): its code is encrypted by a commercial protector (ijiami), and the
unencrypted Flutter part holds no protocol. Version 2.9.9 is not encrypted, and its parsers were read
on 2026-10-29 (section 10). Each model's state layout (section 5) was read from OpenSCQ30's parsers
on 2026-10-13 and checked against the replies in its tests and, where 2.9.9 has the model, against the
app's own parser.

Protocol follow-up (2026-11-13): [exposed-source findings and targeted validation](PROTOCOL_RESEARCH_2026_11_13.md)
record the A3943/A3961 manager bindings, A3947/A3953 noise-write checks, a Rock preset
table discrepancy, and the separate Sleep A10 audio-transfer service. These are
version-scoped research findings; they do not establish newer-model support.

## 1. Transport

Classic Bluetooth serial (RFCOMM), like SoundPEATS. OpenSCQ30 connects to a vendor service
when the earbuds offer one: its UUID is `0cf12d31-fac3-4553-bd80-d6832e7?????`, where the last
20 bits vary. Otherwise it uses the standard SPP UUID `00001101-0000-1000-8000-00805F9B34FB`.

Two models get a fixed service instead:
- the A3116 (Motion+) uses `0cf12d31-fac3-4553-bd80-d6832e7b3116`, which ends in its model
  number;
- the A3930 (Liberty 2 Pro+) uses SPP.

The Soundcore app also gives the A3949 family one service each (`A3949ProductModel`, `A3949P25ProductModel`, `A3949R50ProductModel`, `getSppUUID`): the P20i `...7b3949`, the P25i `...7b394a` and the R50i
`...7b394b`, which it finds in the phone's list of the earbuds' services by the ids `3949`, `4A39`/`394A` and `4B39`/`394B` and opens with an insecure RFCOMM socket. OpenSCQ30 takes no vendor service for these models
and the P20i and P25i work on the serial port; an R50i whose phone lists no vendor service ended every try on the serial port with "read ret: -1" (issue #189, 0.23.0). Since 2026-12-12 PairFree opens the R50i's own service when
the phone lists none (`data/soundcore/devices.json` `name_services`, matched by the Bluetooth name); the P20i and P25i go on as before. Not confirmed on an R50i yet.

The Space A40 (A3936) offers `0cf12d31-fac3-4553-bd80-d6832e7b3936` (RFCOMM channel 5), so
both known vendor UUIDs end in `b` and the model number: the earbuds name their model in their
service list (section 4). The Soundcore app (2.9.9) opens this form for most of its models, with
four hex digits after the `b` that are the model number or, for a variant, another id (`392B` for
a variant of the A3926, `393C` for the A3935W); for its older earbuds and headphones (A3909, A3910,
A3913, A3027 to A3030, A3930, A3931, A3935, A3951) it opens the standard serial port.

## 2. Frames

| Direction | Header | Then |
|---|---|---|
| To the earbuds | `08 EE 00 00 00` | command (2 bytes), total length (2 bytes, little-endian), body, checksum |
| From the earbuds | `09 FF 00 00 01` | the same |

- **Total length:** counts every byte of the frame, from the header to the checksum.
- **Checksum:** the sum of all the bytes before it, modulo 256.
- **Exception:** OpenSCQ30 sends and expects no checksum for the A3116.

Example, request state: `08 EE 00 00 00 01 01 0A 00 02`. That's the header, command `01 01`,
length 10, no body, and checksum `02`.

## 3. Commands OpenSCQ30 uses

Reads and updates have bit 7 of the second byte clear (`01 01`, `06 01`), and settings
have it set (`01 81`, `06 81`). This is only a pattern in the numbers below; the official app
has not confirmed it.

| Command | Use in OpenSCQ30 |
|---|---|
| `01 01` | Request state. The reply carries the whole state, laid out differently per model |
| `01 02` | TWS status: whether both earbuds are connected |
| `01 03` | Battery level |
| `01 04` | Battery charging |
| `01 05` | Serial number and firmware version |
| `01 0F` | Chinese voice prompt |
| `01 10` | Request voice prompt |
| `01 11` | Gaming mode update |
| `01 7F` | LDAC state |
| `01 81` | Set auto play/pause, or set wearing detection, depending on the model |
| `01 83` | Set touch tone |
| `01 85` | Set max volume (the Life NC); power off with no body (the Motion+) |
| `01 86` | Set auto power off |
| `01 87` | Set gaming mode |
| `01 8C` | Set wearing tone |
| `02 81` | Set equalizer |
| `02 83` | Set equalizer with DRC |
| `02 86` | Set surround sound |
| `03 86`, `03 87` | Set equalizer and custom HearID |
| `04 81` | Set one touch action (section 9) |
| `04 82` | Reset the touch actions to the model's defaults |
| `04 83` | Turn one touch action on or off |
| `04 84` | Set every touch action at once |
| `04 86` | Set touch lock |
| `04 87` | Set one touch action used during calls (the A3330) |
| `06 01` | Sound modes (noise control) update |
| `06 81` | Set sound modes |
| `06 82` | Set which modes the noise-control button cycles through |
| `0B 01` | Dual connections: the connected devices |
| `0B 81`, `0B 82`, `0B 83`, `0B 84` | Dual connections: disconnect a device, connect a device, forget a device, turn the feature on or off |
| `10 82` | Set low battery prompt |
| `10 86` | Set sound leak compensation |
| `10 94` | Turn every touch control off (1) or on (0) |
| `20 81`, `20 82` | Limit high volume |

Seen on the A40 but not in OpenSCQ30: the Soundcore app reads usage statistics with `05 01`
right after the state (little-endian counters), then clears them with `05 81`, which has no
body; the next `05 01` reads all zero. PairFree has no use for either and sends neither. On the
Sleep A20 the reply starts with the model number, the serial number and the Bluetooth address, so
`05 01` is marked private and a recording leaves its body out. The Sleep A20 adds its own commands
(section 11).

On the A40 every setting is acknowledged with the same command and no body, and after `06 81`
the earbuds also send the new sound modes as `06 01`. They send the battery (`01 03`) and the
charging state (`01 04`: left, right, 1 charging) unasked.

**How this differs from SoundPEATS:** SoundPEATS earbuds have one read per feature, and a
feature counts as present once its read answers. Soundcore earbuds answer `01 01` with one block
holding the whole state. That block's layout depends on the model, so the app must know the
model before it can read anything. The EQ is part of that block, so unlike on SoundPEATS
earbuds it can be read back.

## 4. Identifying the model

OpenSCQ30 does not detect the model: the user picks it when adding the earbuds. PairFree finds
SoundPEATS models by itself (from the firmware code), and does the same for Soundcore.

On the A40 two things name the model: the vendor service UUID ends in `3936`, and the serial
number in the state reply starts with `3936`. The rest of the serial number is the earbuds'
Bluetooth address, so reports mask it. Its Bluetooth name is "Soundcore Space A40".

PairFree (`SoundcoreModels.identify`) takes the model from the vendor service UUID when it
names a model in `data/soundcore/devices.json` (`b` and the model number, as on the A3116 and
A3936, or an id a model lists in `vendor_ids`), and otherwise from the Bluetooth name, matched without case against the names
OpenSCQ30 gives each model. Only the A40's name is confirmed to be the one the earbuds use. A
pair renamed by its owner, on a model whose service does not name it, is not found.

The service to open is chosen as OpenSCQ30 chooses it (`soundcore/common/device.rs`): the vendor
service when the earbuds have one, else the standard serial port, except on the two models where
OpenSCQ30 fixes it (the A3116 always uses its vendor service, the A3930 the serial port) and on the
A3910 and A3913, not in OpenSCQ30, which use the serial port as the Soundcore app does.

## 5. Every model

`data/soundcore/devices.json` holds each model's reply to the state request (`01 01`) as
`[field, bytes]` in order, read from the model's parser in OpenSCQ30. `skip` marks bytes
the layout steps over; `optional:` marks fields only some firmware sends. Each model also has
the scale of its battery levels: percent = (value + offset) * 100 / max, as OpenSCQ30 reads its
`level_offset` ("if 1, 0 will represent 1": an offset of 1 makes 0 the first of ten steps and 9 the
last; PairFree 0.2.0 subtracted it, and an AeroClip's report showed full earbuds as 8 of 10), so most report fifths
(max 5), some tenths or percent, and a level outside 0 to max (`FF`) means that earbud is away.
PairFree shows a scale of steps as bars, one per step, as the Soundcore app does (3 of 5 bars, not
60%), and a scale of 100 as a percentage; the A40's earbuds report fifths and its case percent.
`SoundcoreLayout` and `SoundcoreState` read any model's reply from that table.

Every noise control block starts with the noise mode (0 noise cancelling, 1 transparency,
2 normal; the Liberty 4 Pro adds 3 for airplane mode), and every model sets it with `06 81` and
the whole block, as the A40 does. LDAC (`01 FF`), two devices (`0B 84`) and game mode (`01 87`)
are one-byte switches on every model that has them, except game mode on the Liberty 4 NC (A3947)
and Liberty 5 (A3957), which use `10 85`.

Quirks from OpenSCQ30:
- The Motion+ (A3116) sends no checksum, and its length field leaves the checksum out.
- On the Motion+ (A3116) the `01 03` notice carries its volume (one byte, 0 to 16), not the battery level: in a log of
  2026-12-21 (`data/soundcore/reports/A3116_37.38.txt`) its byte followed the volume (0, 1, 3, 4, 5, 4, 3) while the battery byte of the `01 01` state stayed 5
  and the state's volume byte matched the last notice. PairFree updates the state's volume from it and leaves the
  battery as the state reported it; every other model still reads `01 03` as a battery update.
- The P30i (A3959) sends the game mode byte on all firmware but has game mode only from
  firmware 01.60 on, on both earbuds (`min_firmware`).
- In a dual firmware field an earbud that is away sends bytes that are not a version, so the
  version is taken from the other earbud.
- The battery update (`01 03`) holds one level per earbud, then two bytes OpenSCQ30 does not
  name. On the A40 the third is the case in percent (section 6); on other models PairFree
  ignores them.

How far each layout is checked:
- **Tested:** the A40 (section 6).
- **Checked:** 21 models whose replies OpenSCQ30's tests hold, 37 replies in all, many from its
  users' bug reports. They are in `data/soundcore/test_vectors.json` (`openscq30_states`) with
  the serial numbers replaced by zeros, and PairFree's tests read every one: the firmware is a
  version, the batteries are 0 to 100 or away, the noise mode is known.
- **Checked against the Soundcore app:** 15 of OpenSCQ30's models whose layout the app's own
  parser (2.9.9) reads the same way, and 8 models OpenSCQ30 lacks that the app reads with another
  model's code (section 10). They are marked `soundcore_app` in `data/soundcore/devices.json`.
- **Not tested:** the rest, read from OpenSCQ30's parsers alone. A device report from one of them
  (the state reply as hex) checks its layout.

The Soundcore device page ([docs/devices/soundcore.md](../devices/soundcore.md)) shows which is which.

### Adding models nobody on the project owns

OpenSCQ30 asks owners of an unsupported model to copy the raw state reply from its
development mode. PairFree's Copy device report gives the same reply, with the serial number
masked, and says how long it was against the length the layout expects. A bug report's
Bluetooth log, made while the official Soundcore app is in use, gives more: the state reply,
every setting the app sends and its EQ curves.

## 6. Space A40 (A3936)

The owner has a pair, so this is the first Soundcore model to support. Everything here is from
OpenSCQ30's `a3936` module.

**Connecting.** OpenSCQ30 sends `01 01` and parses the reply as below. If multipoint is on, it
then reads the connected devices with `0B 01`.

**State reply, in order:**
1. TWS status (whether both earbuds are connected)
2. Battery of each earbud, 0 to 5 (5 while Fast Pair showed 91% and 92%), then whether each is charging
3. Firmware version of each earbud
4. Serial number
5. EQ: a preset number (`0xFEFE` for a custom curve), then 10 bands for each earbud
6. Age range, for HearID
7. Custom HearID, with the favourite music genre at the end
8. One byte OpenSCQ30 does not know
9. Touch actions: single, double and long press on each side
10. Which modes the noise-control gesture cycles through
11. Sound modes, 6 bytes: ambient mode (normal, noise cancelling, transparency), manual or
    adaptive noise cancelling, transparency mode, noise-cancelling mode, wind-noise reduction,
    adaptive sensitivity
12. Touch tone
13. Case battery: a percentage on the A40 (it read 15 while Google Fast Pair showed the case at 15%)
14. Colour
15. LDAC
16. Multipoint on or off
17. Auto power-off
18. Gaming mode

**What OpenSCQ30 offers on it:** noise control with its modes, the EQ with HearID, touch actions
(and resetting them), the noise-control cycle, multipoint and its device list, auto power-off
in half-hour steps, LDAC, touch tone, gaming mode, both earbuds' and the case's battery, and the
serial number and firmware versions.

**Confirmed on the owner's pair:** the vendor service and checksum (sections 1 and 2), how it
names its model (section 4), the start of the state reply (TWS status, battery, both firmware
versions, the serial number), the sound modes block (6 bytes, byte 0: 0 noise cancelling,
1 transparency, 2 normal), and the touch-action and touch-tone commands.

**Settings tried from PairFree (2026-10-13).** Game mode (`01 87`), LDAC (`01 FF`) and two
devices (`0B 84`) each take one byte, 1 on and 0 off, as OpenSCQ30 sends them. Every LDAC or
two-devices change makes the earbuds restart their connection, so the control channel closes
and opens again a few seconds later. LDAC on turns two devices off and LDAC off turns it back
on; with LDAC off, two devices can be switched by itself (`ldac_excludes` in
`data/soundcore/devices.json`). With two devices on, the earbuds send their connected-device
list (`0B 01`, 42 bytes per device) unasked; it holds other devices' names and addresses.

**EQ.** The Soundcore app writes the whole curve with `03 87` (92 bytes):

| Bytes | What |
|---|---|
| 2 | Preset number, little-endian; `FE FE` for a custom curve |
| 2 | Favourite music genre (HearID) |
| 20 | 10 bands for each earbud, left first: one byte each, `0x78` = 0 dB, 0.1 dB per step |
| 3 | Gender, age range, one unknown byte |
| 20 | HearID curve |
| 4 | HearID time |
| 1 | HearID type |
| 20 | Custom HearID curve |
| 20 | The 10 bands again for each earbud, after OpenSCQ30's `apply_drc()` (`volume_adjustments.rs`) |

The app's sliders went from `3C` (-6 dB) to `B4` (+6 dB). A preset write sends 9 bands and a
`00` for each earbud. The state reply carries the EQ too, so PairFree can show the curve
the earbuds hold.

**3D sound:** `02 86`, 1 on and 0 off. OpenSCQ30 knows the command (surround sound) but does not
offer it on the A40. Which state byte holds it is not known yet.

**Touch controls.** The recording holds four touch-action writes and two touch-tone writes, and
PairFree rebuilds each frame from the recorded state (section 9). One thing differs from OpenSCQ30:
turning the right single press off sent `04 83` for the right side only, and the next state still
had the left single press on. OpenSCQ30 turns both sides' single, double and long presses off
together on the A40; PairFree turns off only the side the user picked, as the Soundcore app does.

**Still to check:** the byte sizes of the remaining state fields (OpenSCQ30's shared structures
hold them), and a state read with 3D sound on and with a custom EQ.

## 7. Open questions

1. Whether each model's Bluetooth name is the one OpenSCQ30 gives it (section 4).
2. Models newer than OpenSCQ30's list, and whether each model's features are in the app or come
   from a server.
3. Whether the 26 models whose EQ write no test pins take what OpenSCQ30 sends (section 8), and
   whether the Soundcore app sends gender `FF` and empty HearID curves ending in `00` on models
   other than the A40, as it does there.
4. The state layout of the models with no reply to check it against and not in the readable
   Soundcore app (section 5), and of the report-only models (section 10).
5. Anything the app sends on connecting, before it asks for the state.
6. What the two bytes after the earbud levels in the battery update (`01 03`) are on models
   other than the A40, where the first is the case (section 5).
7. Whether other models' case levels are in percent too. OpenSCQ30 reads the A40's as 0 to 10,
   yet the A40 reports percent (section 6), so its other case scales may be wrong as well.
8. Whether the models where OpenSCQ30 turns both sides off together (section 9) really need it,
   or treat each side alone as the A40 does.
9. What touch lock (`04 86`, the Liberty 4 NC) does on the earbuds.
10. The Sleep A20's touch tone, low battery prompt, prompts, alarms and sleep mode, and what its
    `01 A9` does (section 11).
11. Whether the Q20i takes OpenSCQ30's four-byte noise mode write, or needs the Soundcore app's six,
    and what the two bytes after the sound modes are (section 12).

## 8. Equalizer

Every model's EQ is in `data/soundcore/devices.json` (`eq`) and its presets in
`data/soundcore/eq_presets.json`, read from OpenSCQ30's equalizer module, its shared EQ packets
and each model's own (commit `bc77a29`). `SoundcoreEqualizer` reads and writes them.

**Values.** One byte per band: the value minus the scale's minimum. Most models use tenths of a
dB from -12.0 to +13.4 dB (`0x78` = 0 dB). The Liberty 2 Pro (A3909) uses whole dB from -12 to
+12, the Motion+ (A3116) whole dB from -6 to +6 over 9 bands. A curve whose first byte is `FF` is
not there (an earbud away, or no HearID).

**What a choice sends.** A preset sends its number and its own curve to every earbud. A custom
curve sends the custom number (`FE FE` on most models) and the 8 visible bands, then fixed values
for the bands past them (`00 00` for bands 9 and 10). Both earbuds always get the same curve. The
Space A40 recordings confirm both (section 6). In OpenSCQ30 the P20i/P25i/R50i (A3949) takes no
custom curve, and the C30i (A3330) has a custom curve and one preset.

**Packets.**

| Format (`eq.write`) | Command | Body | Models |
|---|---|---|---|
| plain (and a3909) | `02 81` | preset, each earbud's curve | 11 |
| drc | `02 83` | preset, each curve, each curve after correction | 9 |
| hear_id | `03 87` (`03 86` when the age range is `FF`) | preset, music genre, curves, gender, age, `00`, HearID curve, time, type, custom HearID curve, corrected curves | 6 |
| a3035, a3040, a3062, a3947, a3955, interleaved | `03 87` | variations of hear_id; see `SoundcoreEqualizer` | 9 |
| a3388, a3876 | `02 83` | the A3388: preset and both curves, no correction; the A3876 and the Sleep A20 (A6611): preset, one curve and its correction | 3 |
| a3116 | `02 81` preset, `02 83` curve | the Motion+ sends only what changed | 1 |

"Correction" is OpenSCQ30's `apply_drc()`, a fixed 8 by 8 mix of the bands (`SoundcoreEq.drc`).
HearID models pass the HearID block from the state back with HearID turned off, as OpenSCQ30 does;
each model's block is described part by part (`eq.hear_id.parts`), since five layouts exist.

**Where the Space A40 differs from OpenSCQ30.** The Soundcore app sends gender `FF` where
OpenSCQ30 sends `00`, and an empty HearID curve as `FF` bytes ending in `00` where OpenSCQ30 sends
all `FF` (`eq.gender`, `eq.hear_id.empty_curve_ends_in_zero`). PairFree follows the recordings.

**How far each model is checked.** The A40: its 7 recorded writes. 11 models: OpenSCQ30's own EQ
tests, 14 cases of a state reply, a choice and the exact packet (`openscq30_eq` in
`data/soundcore/test_vectors.json`; the R50i case was matched against the Soundcore app). Its
tests of the shared packets (`openscq30_eq_formats`) cover the formats the other models use. The
other 26 models' writes come from OpenSCQ30's code alone.

**Reading it back.** The state holds the preset number and the curves (the A3909 only the preset
number; its curve comes from the preset). So the screen can show what the earbuds hold, unlike
SoundPEATS earbuds.

## 9. Touch controls

Every model's touch controls are in `data/soundcore/devices.json` (`buttons`) and their action
sets in `data/soundcore/button_actions.json`, read from OpenSCQ30's button configuration module
and each model's settings (commit `bc77a29`), and for the Sleep A20 from a recording of the Soundcore
app (section 11). 38 models have them. `SoundcoreButtons` reads and
writes them, and `SoundcoreTouch` adds the switches below.

**In the state.** The `buttons` field holds one entry per button (a side and a press: single,
double, triple, long, or on the A3954 a slide up or down), in an order each model fixes. An
entry is an enabled byte, which some models do not have, then an action byte. Either byte can be
one value, or two values in one byte: the low four bits for when both earbuds are in and the high
four for when one earbud is used alone. Which applies comes from the TWS status, the second byte
of the state (1: both in), which the earbuds also send unasked as `01 02` (host, both in). An
action of `F` means off on models without an enabled byte; an enabled value counts as on only
when it is 1. The A3954's slides come in a second field much further on (`slide_buttons`).

**Actions.** The common set: 0 volume up, 1 volume down, 2 previous, 3 next, 4 noise control,
5 voice assistant, 6 play or pause; some models add 9 game mode (the A40's double and long
press), 14 lights (the V20i, A3876), 7 bass up (the three headphones with one button, A3035,
A3040, A3062), or have their own sets (the Liberty 2 Pro, the C50i, the Sleep A30 with 8 noise
cancelling and 13 change mode, and the C30i during calls: 0 decline, 1 answer).

**What a change sends.** For one button: `04 81` (side, button number, the whole action byte)
when the action changed, then `04 83` (side, button number, the whole enabled byte) when the
enabled byte changed. Button numbers: 0 double, 1 long, 2 single, 5 triple, 6 slide up, 7 slide
down. Only the four bits for how the earbuds are worn now change. A change that touches several
buttons goes as one `04 84` with every button's bytes, on the models that take it (the
A3926, A3933 and A3939, A3945, A3951, and the models the Soundcore app reads like the A3926 or A3933). The C30i's (A3330) actions during calls use `04 87`
instead of `04 81`. `04 82` (no body) restores the defaults; OpenSCQ30 then asks for the state.

**Turning a button off.** Each press says whether it can be: never, one side at a time, or both
sides together (OpenSCQ30 turns the other side off too, and back on when one side gets an action
again). On the A40 the recordings show one side at a time (section 6), so PairFree uses that there.
Models whose `ignore_enabled` is set turn a button off with action `F` and set its enabled byte
on, as OpenSCQ30 does; on the others the enabled byte turns it off and the action stays.

**Switches.** Touch tone `01 83` (21 models), touch lock `04 86` (the Liberty 4 NC, A3947), and
every touch control off with `10 94`, 1 off and 0 on (the C30i, AeroClip and C50i; the Sleep A30
the same command for its tap controls). Each is one byte in the state. The noise-control action's cycle is `06 82` with one
byte: 1 noise cancelling, 2 transparency, 4 normal; on the Sport X20 (A3968) the low four bits
for both earbuds in and the high four for one. PairFree offers each only where OpenSCQ30 does and the state
holds it. The A3933 and A3939 send their touch tone, wearing detection, game mode and case battery
in an optional block at the end of the state, which only some firmware sends.

**How far each model is checked.** The A40: its recorded writes, rebuilt frame for frame
(`a3936_buttons` in `data/soundcore/test_vectors.json`). The A3330, A3926, A3948 and A3959:
OpenSCQ30's tests of their touch writes (`openscq30_buttons`), with the C50i's and Liberty 4
NC's switches. The rest come from OpenSCQ30's code alone; PairFree offers them anyway (owner,
2026-10-14), since a wrong touch setting can be changed back in the app.

## 10. The Soundcore app 2.9.9

Soundcore 2.9.9 (`com.oceanwing.soundcore`) is the last version whose code is not encrypted. It was
decompiled outside the repo on 2026-10-29 and its state parsers compared with `devices.json`; nothing
of its code is in the repo. It reads the earbuds with three parsers, each for a family of models,
and the Liberty 3 Pro with a fourth:

- **A3933 family** (A3933, A3939, A3945, and the A3982, A3983, A3992 and A3993 with their EU
  versions): the same layouts as OpenSCQ30's. Battery levels run from 0 to 5.
- **A3951 family** (A3951, A3931, A3935, A3027, A3028, A3029, A3030, A3025, A3930, A3033, A3926,
  A3927): the same layouts as OpenSCQ30's, except that the A3926, A3927 and the A3926's variant read
  their levels from 0 to 4 (4 is full, and anything higher reads as 4), where OpenSCQ30 reads them
  out of 5. Those three have no noise control in the app, and their touch actions leave out the
  noise mode. The Life Q20 (A3025) has the noise modes but none of their sub-modes.

  **Noise control sub-modes** (issue #219; Soundcore 2.9.9 and 5.0.35, `A3951DeviceManager`, `A3951ANC`,
  `A3951AmbientSoundActivity`, `A3951AmbientModel.getAmbientSoundParam`, `A3951AmbientAncSettingFragment`). The
  state's four sound mode bytes are the mode (0 noise cancelling, 1 transparency, 2 normal; anything else reads as
  2), the noise cancelling scene (0 transport, 1 outdoor, 2 indoor, 3 custom; clamped to 0 to 3), the transparency
  kind (0 fully transparent, 1 vocal mode; clamped to 0 to 2) and the custom level (0 to 10, 255 kept). The app
  writes all four with `06 81` (`m1`, each byte clamped the same way), changing only the field the user touched, and
  its noise cancelling and transparency buttons send the scene or kind last chosen. Which models show what, from the
  `A3951ANC` each parser builds: the scenes (`mHasAncSubItem`) on the A3027, A3028, A3029 (and A3029XR), A3030,
  A3931, A3935 and A3951, not on the Life Q20 (A3025) nor the Life Q20+ (A3045, 5.0.35); the transparency kinds
  (`mHasTransSubItem`, the manager's `M0` / `j1`) on the A3931, A3935 (and their XR and W variants) and A3951;
  custom with its level (`mHasCustom`; the custom button is hidden on every other model by
  `setCustomVisibility`, and its dial, `CircleCustomView`, has 11 steps) on the A3951 alone. The A3930's parser
  sets no noise cancelling mode, and the A3033 has no noise control page. PairFree offers each as a Home tab row
  (`sc_anc_scene`, `sc_transparency_kind`, `sc_anc_custom_level`; `extra_features` `a3951_anc_scenes`,
  `a3951_transparency_kinds`, `a3951_anc_custom` in `devices.json`) and writes the four bytes as the app does. The
  Life Tune's reply in issue #219 reads `00 00 01 00`: noise cancelling, transport. Not tried on the headphones.
- **A3909 family** (A3909, A3913, A3910): the A3909's layout. The A3909 and A3913 offer volume,
  track, voice assistant and nothing else as touch actions, with no way to turn a touch off. The
  Liberty Air 2 (A3910) has its own parser after the HearID: for each touch a switch and an action
  (left double, left long, right double, right long), a switch the app calls transparency, then on
  newer firmware wear detection and single taps (switch and action, left then right). It adds play
  and pause to the actions, and each touch is turned off by its own switch: `04 83` with side, touch
  (0 double, 1 long, 2 single) and 0 or 1, and set with `04 81` with side, touch and action.
- **Liberty 3 Pro** (A3952): the app finds the noise-mode bytes after the touch controls by the
  length in byte 103 of the reply. When it is 18, as in OpenSCQ30's test reply, its offsets are the
  ones in `devices.json`.

From this, the A3927, A3982, A3983, A3992, A3993, A3913, A3025 and A3910 have layouts (`soundcore_app`
with `same_as` names the model whose layout they share), and are no longer report only. Not
covered: the Life NC (A3201), which the app asks for each setting with a message of its own, an older
protocol than the one state reply PairFree reads, and the Life Q20+ (A3045), for which 2.9.9 has no
code. Both stay report only, with the models newer than 2.9.9.

The Life A1 (A3927) lists only the audio services (issue #583). The app opens it on the model's own serial UUID
(`0cf12d31-fac3-4553-bd80-d6832e7b3927`, `A3927ProductModel.getSppUUID`), so PairFree does too.

## 11. Sleep A20 (A6611)

OpenSCQ30's library does not support the Sleep A20. Its device faker holds one state reply (131 bytes)
with what each byte is, as far as OpenSCQ30 knows, and a user's recording of the Soundcore app (GitHub
issue #8, firmware 03.22; `data/soundcore/reports/A6611_03.22.txt`) confirms these parts of it, every
write rebuilt byte for byte in `data/soundcore/test_vectors.json` (`a6611_recording`):

| Bytes | What | Write |
|---|---|---|
| 0-29 | host, both in, each earbud's battery (tenths, offset 1), firmware, serial | |
| 30-51 | EQ: preset (2 bytes), the left curve (10), `FF` for the right | `02 83`: preset, one curve and its correction, as the V20i (section 8) |
| 53-56 | taps: left double, right double, left triple, right triple | `04 81`: side, press (0 double, 5 triple), action (section 9) |
| 67-70 | sleep timer: 1 on or 2 off, the minutes (2 bytes, little-endian), a byte sent back as it is | `15 85`, the same 4 bytes; `15 03` reads them |
| 126 | the case's battery (tenths, offset 1) | |

- **EQ.** The presets are OpenSCQ30's second common set (`type_2`): its Rock ends +4 and +5 dB, which the
  recording shows, where the first set's ends +3 and +3. A preset sends bands 9 and 10 as `78 00`, the
  custom curve as `78 78`, as on the other models.
- **Taps.** No enabled byte; `F` turns a tap off. The app writes the action byte's high four bits as the
  state had them and the new action in the low four, as PairFree does with both earbuds in, and the earbuds
  then store the low four bits in both halves. Actions: 0 volume up, 1 volume down, 2 previous, 3 next,
  6 play or pause, 13 change mode (Bluetooth or sleep sounds), the Sleep A30's set without noise cancelling.
  The recording used 0, 2, 6, 13 and `F`; 1 is the left triple tap's default, and 3 is taken from the
  Sleep A30. The reset to the defaults (`04 82`, no body) is built (2026-12-12): the Sleep A20's Controls button opens the app's shared touch-control screen
  (`A6611MainActivity` routes to `TwsCustomUIActivity`), whose `LeftCustomFragment.initView` adds the reset footer and `CustomUIViewModel.k` sends `CmmBtCmdService.j0`.
  The same footer is on every model that screen serves (A3035, A3040, A3062, A3943, A3944, A3968, A3994, D1101, D1102, D1105, D1203, D1204, D1206, D1302, D1303 got
  `reset` in `devices.json` the same day, each model's own main activity read); the Liberty 2 Pro, Air2 and Liberty 2 (A3909, A3910, A3913) have no controls screen in the
  app, so none is offered. Not recorded on earbuds.
- **Sleep timer.** Off keeps the minutes. The recording set 120 and 30 minutes; PairFree offers 30
  minutes to 8 hours in half hours, from OpenSCQ30's note that the app goes up to 8 hours.

Also in the recording, and not used by PairFree: `01 A6`, ten bytes the app sends now and then, which
start with the phone's time (seconds since 1970, little-endian); `14 01`, the alarm list (empty here;
the faker gives five alarms of seven bytes); `05 03`, `05 83`, `15 01`, `15 88`, `15 06` and `15 07`,
the sleep logs and their transfer, which hold the user's sleep times; and `01 A9` with 1 and then 0,
which the earbuds answer with `01 14` and `13 03`, and which the user's list of changes would explain.

**Read from the app (Soundcore 5.0.35, `A6611AnalysisService.e1` and the screens' views, 2026-12-12), built, none recorded changing.** Byte numbers are this
document's (the app's minus 9); the recording's reply confirms where each sits (a user's 131-byte reply and OpenSCQ30's faker state agree with the parser):

| Byte | What | Write |
|---|---|---|
| 65 | listening mode (0 Bluetooth, 1 sleep sounds) | `01 A9` (`setCurMode`) |
| 66 | the mode it starts in | `10 95` |
| 67-70 | play mode (0, 1 until I fall asleep with the minutes as the limit, 2 all night; the recording's "off"), minutes, switch to sleep mode flag | `15 85` |
| 74 | connection tone (no screen of the A20 shows it) | |
| 75 | touch tone | `01 83` |
| 76 | low battery prompt | `10 82` |
| 78 | the sleep sounds' volume, 0 to 100 (`A6611AnalysisService.F3`) | `13 05` |
| 79-81 | the sound chosen, whether it plays, the count; then up to ten bytes a sound (slot, id, kind) to byte 121 | `13 02`: slot, 1 play or 0 stop |
| 122-123 | sleep data switch (no setting in the screens read); smart music change index, the sound it changes to once asleep | `15 87`: the sound's slot |
| 124 | auto power-off prompt (from firmware 1.38) | `10 77` |
| 125 | mode switch prompt (from firmware 1.38) | `10 75` |
| 126 | the case's battery (from firmware 1.42) | |

`10 77` and `10 75` are the A20's numbers for the prompts; the Sleep A30's own are `10 9E` and `10 9F` (`devices.json` `commands` names the A20's). Reply bytes 124 to 126 are
optional, so a reply of older firmware is still read.

**Alarms (built 2026-12-12, not tried).** `14 01` answers with one record per alarm, back to back: slot (0 to 4), 1 when on, the minutes since midnight (two bytes,
little-endian), the days (bit 7 Sunday down to bit 1 Saturday), the wake-up tune, the volume, and on the Sleep A30 the snooze minutes; the A20's records are seven bytes
(`Cmm2BtAnalysisRDService.r0`) and the A30's eight (`D1301AnalysisService.r0`). `14 81` writes one alarm as eight bytes (`CmmBtCmdService.m3`; the A20's screen sends a snooze of 0 and no
volume of its own) and `14 82` deletes the slot named by its byte. OpenSCQ30 captured an A30 write (09:20, weekends, tune 0, volume 50, snooze 10, slot 1) and a test rebuilds it. The A20's
tunes are Serenity, Spring Rain, Explore and Puppy (`a6611_alarm_sounds1` to 4); the A30's Nature, Glow, Rhythm and Bloom; the A30's snooze is off, 5 or 10 minutes (`D1301SnoozeTimeSettingDialog`). PairFree edits one alarm
on a sheet and sends it when the user saves (`SoundcoreAlarms`); it does not set the earbuds' clock (the Soundcore app does, `01 A6`).
**The Sleep Earbuds 4 and 4 Pro (D1302, D1303, built 2026-12-12).** Their sleep cycle screens (`d130203_wakeupalarm_*`: bedtime, wake-up, sleep duration, sleep reminder, alarm sound, snooze, volume; up to seven cycles,
`NewD1303AlarmActivity`) keep the cycle on the phone and write each cycle's alarm as the same eight-byte record: `D1303AnalysisService.r0` reads eight-byte records exactly as the A30's, and
`D1303AlarmSettingActivity` runs on `A6611AlarmPopupVM`, whose `u4` and `E0` are `14 81` and `14 82` (`CmmBtCmdService.m3`; the snooze byte is always sent, so the record is eight bytes). The tunes are the
same four names (`d1301_iotsettings_alarms_name1` to 4: the popup lists them in that order, `popup_d1303_alarm_audio.xml`), the snooze off, 5 or 10 minutes (`D1303SnoozeTimeSettingDialog`) and the volume a 0 to 100 slider.
PairFree shows the earbuds' alarm list on these two models as on the A30, with room for seven (one per cycle). The cycles' bedtime, duration and reminder are phone-side (the app posts them to its own
reminder code, `A6611AlamUtils`), so nothing of them goes to the earbuds. Not tried on earbuds.

**Sounds on the earbuds.** `13 01` (`CmmBtCmdService.g2`; reply `Cmm2BtAnalysisRDService.J2`): a count, then each sound's slot, its media ID (eight bytes, little-endian) and its kind (0 reads
as 2), then the slot playing and whether it plays. PairFree asks for it with the alarms, shows the sounds on the Device tab, and the Sleep sound screen forgets what it sent to a slot
whose sound the earbuds report otherwise (`SleepLibrary.reconcile`). **The Sleep A30's switch to the sleep sounds once asleep** (`15 8F`, one byte) and what to do then (`15 85` with `FF FF FF` and 0 pause or
1 play the sleep sounds) are rows too.

**Sound controls (A20 and A30, built 2026-12-12).** The sound bar of the app's My Library screens (`SoundPlayBarView`, `HeadphoneAudioActivity`) plays and stops a sound held on the earbuds with `13 02` (`CmmBtCmdService.W1`,
`Cmm2BtDeviceManager.K`: the sound's slot, then 1 or 0) and sets their volume with `13 05` (`G`, `h7`: 0 to 100, shown as a percentage; the state holds it, A20 byte 78, A30 byte 71). The end of the `13 01` reply says which
slot is chosen and whether it plays (`J2`). PairFree's Sleep sounds group on the Device tab has a choice (off or a slot), the volume and, on the A20, the sound it changes to once asleep (`15 87`, `ScheduleShutdownViewModel.v`
over `d7`; the state's smart music change index, byte 123, held it all along). Slots are shown from 1. Not tried on earbuds.

**The Sleep A30's auto stop timer (built 2026-12-12).** The A30's playing time dialog (`D1301PlayingTimeSettingDialog`, opened from `D1301MainActivity`) shows a switch (`PlaybackSettingModel.shutOffMode == 1`), the presets 10, 20, 30, 60 and 90
minutes and a wheel up to four hours (`MAX_HOUR = 04`), and starts from 30 minutes; the reply to `15 03` is parsed by `D1301AnalysisService.C2`: the switch, the minutes (two bytes, little-endian), a byte (the switch to the sleep sounds)
and the seconds left (four bytes), and the phone counts them down (`D1301TimerManager`). The A30's screens never call `P6`, the A20's writer: the dialog's own send (`sendCmdToDevice`) is a protected native body that could not be read, but
`15 85` is the only playback write the app has (`CmmBtCmdService.u2`, four bytes: the switch, the minutes, the byte as read; `y6`, a three-byte form with no visible caller) and OpenSCQ30 sends the same four bytes for its
`set_auto_stop_timer` with 1 to 240 minutes, off as 0. PairFree asks for `15 03` with its other lists, shows a switch and a 1 to 240 minute slider, and sends the four bytes with the last as read; the earbuds' own unasked `15 03` after a change
updates the rows. The A20's timer is a field of its state (bytes 67 to 70), a different row. Not tried on earbuds.

**Open: `10 72`.** `Cmm2BtDeviceManager.Y6` (`CmmBtCmdService.p5`) sends `10 72` with 1 or 0 and its answer is the "sleep scene switch" callback; it is called from `A6611AlarmPopupVM.X` and `SleepVM.f`, whose callers are protected native bodies
(`A6611BedtimeRemindPopup` and the sleep fragment), and no state byte holds it, so what it controls and where it shows are not known: `soundcore-a20-sleep-scene` in `data/completeness.json` asks for a recording of the app's bedtime reminder switch.

## 12. Q20i (A3004)

A user's recording of the Soundcore app (GitHub issue #11, firmware 05.08;
`data/soundcore/reports/A3004_05.08.txt`) has every EQ preset and the custom curve, and three noise mode
changes. The state matches OpenSCQ30's layout for its 39 bytes; 22 more follow, which neither OpenSCQ30
nor PairFree reads.

- **EQ.** `02 83` with the preset, the curve and its correction, every byte as PairFree builds it
  (`a3004_recording` in `data/soundcore/test_vectors.json`). The presets are the A3005's set, not
  OpenSCQ30's common set for this model: Bass Booster goes as preset `7E 7E`, as OpenSCQ30 has it for the
  A3005, A3035 and A3062, and Rock is the set's +4 and +5 dB ending, not the common set's +3 and +3.
- **Noise mode.** The app sends `06 81` with six bytes: the mode (0 noise cancelling, 2 normal,
  1 transparency, OpenSCQ30's numbers), three zero bytes, then `01 FC` each time. **Answered 2026-11-15 from
  the app's own code** (Soundcore 5.0.35, restored: `A3004AnalysisService.y3` reads the block and
  `A3004CmdService.M0` writes it): the six bytes are the mode, the manual strength (high nibble) and adaptive
  strength (low nibble), the transparency byte, the automation mode, the wind noise byte and the adaptive
  sensitivity. The wind byte holds the suppression switch in bit 0 and "wind detected" in bit 1 (read only);
  the app writes `isWindNoiseSuppression() ? 1 : 0`, so the `8D` the earbuds reported (suppression on, other
  bits not the app's) goes back as `01`. The sensitivity goes back as reported, `FC` here. PairFree now sends
  all six, the same way (`theQ20iWritesTheSixByteSoundModesTheAppWrites`); before 0.12.2 it sent four.
- The earbuds answered each mode change with `0B 02` (seven bytes, left out of the recording).

## 13. Sleep A30 (D1301): custom local audio research

The [custom-audio feasibility assessment](SLEEP_A30_AUDIO_FEASIBILITY.md) records the 2026-11-09
app/native investigation and a proposed saved-file library. The A30 holds one local audio file.
The app's generic SBC container writer was reproduced in isolation, but its A30 use, accepted
encoding, transfer commands and maximum clip size/duration remain unverified. No audio uploader
is implemented or hardware-tested by that assessment; existing D1301 settings are separate.

**Recording support:** PairFree's on-phone snoop filter now retains timing, sizes and at most
four preview bytes for unknown framed Soundcore messages, plus metadata for unframed data on a
previously identified Soundcore RFCOMM channel. Its CRC-checked `6611`-family container recognizer
exports payload length/type/check results without the filename, 64-bit identifier or audio.
The recognizer also covers a header split across packets of the same command and connection;
it does not infer the A30's format or upload command IDs. Bulk packet reports retain samples
and total counts instead of dumping audio. Known alarm, clock and sleep-history traffic remains
private. D1301 listening/default/sleep-switch controls from OpenSCQ30 have recording names and
bounded body sizes in `commands.json`; these entries add no probes or settings.

The [capture guide](SLEEP_A30_CAPTURE_GUIDE.md) uses PairFree's filtered public report rather
than requesting raw files. This needs a build containing these recorder changes. A separate
unidentified transfer channel or another container format still requires further app analysis.

## A3953 (Liberty 4): the state reply as Soundcore 3.3.0 reads it (2026-11-12)

Source: `com/oceanwing/devicecmd/manager/l/n/a.java` (`A3953AnalysisService`) of Soundcore 3.3.0 (the newest readable app, `docs/soundcore/NEW_APK_ASSESSMENT.md`) and its base class `k/b.java`; command constants in `k/g.java` (`Cmm2CmdData`, 87 `08 EE 00 00 00 <group> <command>` prefixes). The state reply must be at least 163 bytes (`parseCmmBtDeviceInfo2`); offsets below count from the start of the packet (the 9-byte header `08 EE 00 00 00 cmd1 cmd2 len len` ends at 8), so subtract 9 for PairFree's payload-relative layouts.

| Offset | Size | Field |
|---|---|---|
| 9 | 1 | host device (which earbud the phone is on) |
| 10 | 1 | TWS status (1 both earbuds) |
| 11, 12 | 1+1 | left and right battery (level 0 to 5) |
| 13, 14 | 1+1 | left and right charging |
| 15 | 5+5 | left and right firmware text |
| 25 | 16 | serial number text |
| 41, 42 | 1+1 | current EQ index (two bytes; `FE` second byte = custom, `EE` = another set, else a preset number) |
| 43 | 20 | the custom EQ curve (ten bands, two bytes each) |
| 63 | 1 | HearID age range (`FF`/`FE` mean no data) |
| 64 | 1 | HearID switch |
| 65 | 20 | HearID curve |
| 85 | 4 | HearID time (little-endian) |
| 89 | 1 | HearID type |
| 90 | 20 | custom HearID curve (first byte `FF` = none) |
| 110, 111 | 1+1 | HearID EQ index |
| 112 | 1 | length of the button block, counting from this byte |
| 113 | 24 | button block (`ControllerBtnModel`): per press (single, double, long, triple) and side, an enabled/action pair for the earbud alone and for TWS (high and low nibbles) |
| 112 + length - 1 | 1 | which of ANC, transparency and normal the cycle includes (bits 1, 2, 3) |
| then | 6 | ANC block (`A3951ANC`): mode byte, manual (low nibble) and auto (high nibble) level, a byte, the automation mode, wind flags (bit 1 suppression, bit 2 detected) and the auto sensitivity |
| +6 | 4 | personalised ANC test time |
| | 1+1 | its volume and result index |
| | 1 | wear detection switch |
| | 1+1 | left and right wearing |
| | 1 | case battery |
| | 1 | bass up |
| | 1 | LDAC |
| | 1 | two-device switch |
| | 1+1 | auto power-off switch and its index (0 to 3) |
| | 1 | HearID volume |
| | 1 | in-ear beep |
| | 1 | low battery alert |
| | 1 | ambient sound prompt |
| | 1 | spatial audio switch |
| | 1+1 | spatial effect and sound mode |
| | 4 | health: sedentary reminder, sitting posture, abnormal heart rate alarm, its threshold |
| (replies longer than 163 bytes) | 1+1 | device colour (one character) and press sensitivity |

Built (2026-11-13): the layout is in `data/soundcore/devices.json` (the HearID block, the button block with its length byte and the personalised ANC test fields are skipped; every other row of the table is read), so the Liberty 4 shows its battery with the case, firmware, noise mode (written with the existing `06 81` block write, as `A3953CmdService.q1` builds it), LDAC (`01 FF`), two devices at once (`0B 84`) and, as earbud settings, wear detection (`01 81`), bass boost (`02 84`), in-ear beep (`01 8C`), low battery prompt (`10 82`), ambient sound prompt (`10 83`), spatial audio (`10 81`: switch, effect, mode, the last two kept) and automatic power off (`01 86`: switch and duration index, the index kept), plus the press sensitivity (`04 85`, levels 0 to 4: softest, soft, normal, firm, firmest). Every command is named by its callback in `CMM2_COMMANDS.md`. Since built: the equalizer (`03 87`, the P40i's layout), HearID and the touch controls (the first 16 bytes of the button block, as the Liberty 4 NC's). Nothing has been tried on a Liberty 4.

## 14. The Soundcore app 5.0.35 (2026-11-15)

The owner restored the packed business code of the Soundcore app 5.0.35-435 (`com.oceanwing.soundcore`) outside the repo and wrote up what it holds
on the local branch `research/soundcore-full-protocol` (`docs/soundcore/*_5_0_35.*` there, not part of `main`; vendor code and raw artifacts stay outside
Git). What PairFree took from it, and what it did to the models and to pull request 42:

- **Model list.** The app registers 165 keys (161 app registrations and four SDK-only ones). Every earbud and headphone among them is in
  `devices.json`; the speakers and the cases are left out. The aliases the app lists under another key are names of that key's model (the Sleep A30
  Special, the AeroFit 2 AI Assistant). Each model's state parser is `AnalysisService.e1` in the restored
  `com.oceanwing.devicecmd.manager.product.<model>` package (the older models: their `DeviceManager`), and each was compared with the parsers of the
  models PairFree already reads: the same bytes in the same order, the same command service, and no branch on the product code is what makes two
  models twins (a twin's bytes are never assumed from a name). What each new model offers (none is tried on real earbuds; "head" is the level, the
  charging, the firmware, the serial and the case):

  | Model | Read as | Offered |
  |---|---|---|
  | A3331 C40i | the C30i (A3330), its surround byte skipped | everything the C30i has |
  | A3878 V40i | the V20i (A3876) plus a bass up byte | everything the V20i has, without the light |
  | A3004C Q20i Plus | the Q20i (A3004) | head only (its command service is its own) |
  | A300B Q21i NC | the Q20i plus dual connections and auto power off (user's reply, issue #22) | head, switches |
  | A3958 A30i | the P30i (A3959): one parser class, one command service | everything the P30i has |
  | A3943 Life Note C | the Life P2 Mini (A3944): A3948's classes | everything the P2 Mini has |
  | A3969 R50i VI | the P20i (A3949): A3948's classes | everything the P20i has |
  | A3937 P41i | the P40i (A3955): A3955's classes | everything the P40i has |
  | A3961 Sport X10 | the Life Note 3i (A3982): the legacy A3933 manager | all but the single presses (they move with the firmware) |
  | A3045 Life Q20+ | the Life Q30 (A3028): the legacy A3951 manager | everything the Q30 has |
  | A3994 K20i | the P30i's head, no noise modes | touch controls, game mode, touch tone, auto power off |
  | A3871, A3872, A3873 AeroFit Pro, AeroFit, V30i | the V20i's head, six touch bytes | touch controls, switches |
  | A3874, A3875, A3600, A3012, D1404 | their own head | head (the A3012 also its two switches) |
  | D1200 Liberty Buds | the Liberty 5 (A3957) up to the hearing protection, own tail | noise mode, switches, touch controls |
  | D1205 P42i | its own head, the P31i's tail | head, touch controls, noise mode, game mode, LDAC, two devices, auto power off, wear detection, tones, press sensitivity (below) |
  | D1402 Space 2 | the Space One Pro (A3062) head, own tail | noise mode, LDAC, dual connections, auto power off, volume limit |
  | D1105, D1102, D1206, D1203, D1204, D1406, D1407, D1302, D1303 | tag-length-value (below) | see below |

  The battery scale is the app's display scale, not a parser's clamp (the Liberty 5 and the Liberty 4 Pro share one clamp and differ in scale). Three places
  give it, read on 2026-12-08 for issue #287: the product class's `getMaxBatteryLevelForPercent` and `getMaxBoxBatteryLevelForPercent` (10 unless the class says
  100: the Liberty 5 Pro pair, the A3954 and the Sleep Earbuds 4 pair), the home screen's `HomeTwsDeviceInfoItemModel2.maxBatteryLevel` (the same) and, for the
  products whose class does not support the percentage view (`isSupportBatteryPercent` false), `BatteryView`, which draws 0 to 5 and ignores more
  (`onChangeBatty`; the Frames' widget says 5 too). A maximum of 10 is read as the levels 1 to 10 sent as 0 to 9 (`AudioNoteEarbudsDevice.d`: `(level + 1) * 10`
  unless the maximum is 100; the P42i's report reads 9 when full). So: A3874, A3875, D1102, D1105, D1200, D1206 are 10 from offset 1, earbuds and case; A3871, A3872,
  A3873 are 5, earbuds and case; A3600 and A3994 are 5 (the Frames have one battery, the first byte: the app's widget and home page show one, so PairFree does
  too, `battery.single`); D1203 and D1204 earbuds are 100; D1302 and D1303 are 100, earbuds and case, read raw (`Cmm2BtAnalysisRDService.l0`). The state of the
  Liberty 5 Pro pair has no case scale: blocked: the app takes the case's level from the case's own channel (`A3956AnalysisService.J0`, record 8), the Box product class has the default 10 where the pair's home page uses 100; checked: `A3956AnalysisService.e1` (records 3 and 4 only), `A3956BoxProductModel`. The A3331's product class also says 10 where `devices.json` has 5 (the C30i's scale from OpenSCQ30): not changed here, to settle with a
  report. No earbud or
  headphone the app registers is report-only any more. The **Life NC (A3201)** speaks an older protocol: one request, `01 09` (it names its own
  `stateCommand` in `devices.json`), returns its whole state in a frame with no checksum (the level 0 to 5, the vibration switch, the custom button
  function, the volume limit's switch and value 0 to 16, the firmware as four characters, the serial and the name); the writes are `01 82`, `01 84` and
  `01 85`. Its equalizer is read and set by index (`02 01`, `02 81`) and its three presets (3.3.0's `A3201EQPresenter`) are offered as the brand row `sc_life_nc_eq` (`eq_row` in `devices.json`), not on the Sound tab.
  **The P42i (D1205, issue #287, 2026-12-08).** `D1205CmdService` replaces only five writes: `E5` and `V0` (both `10 86`; neither is on the P42i's More page), `J3` (`01 87`: the game mode that `W5` sends on the Liberty 5, which sends `10 85`),
  `h5` function 0 (`10 94`, the touch lock, PairFree's `buttons_disabled`) and function 17 (`10 81` with `01 01 00` or `00 01 00`: spatial audio), and `M0` (`06 81`, eight bytes: the mode 0 noise cancelling, 1 transparency, 2 normal, 3 adaptive; the manual gear 1 to 5 in the high nibble and 15 below; the hear guard 1 or 0;
  the kind 0 manual, 1 adaptive, 2 commuter; the wind switch; 0; 0xFF; 0). `D1205AnalysisService.y3` reads the same block (offset 193 of the reply; byte 4 bit 0 wind, bit 1 wind detected). The tail from offset 202 is read field by field in `e1`:
  touch tone 202, low battery prompt 203, LDAC 204, two devices 205, auto power off 206 (switch) and 207 (index into 10, 20, 30, 60 minutes: `A3952PowerOffModel.A3953_POWER_OFF_OPTIONS`), hearing protection 208 to 210, spatial audio 211 (switch) and 212 (mode 0 to 3), audio focus 213,
  hearing loss overlay 214, wear detection 215, in-ear beep 216 (the wear tone), touch lock 217, music rush 218, audio wakeup 219, AI chat language 220, MFi 221, earphone in case 222, click sound 223, game mode 224, press sensitivity 225 (firmware 1.77 to 1.99 and 2.77 to 2.99 only, `isSupportPressSens`), hearing health 226.
  The user's reply (firmware 05.72) reads mode normal at manual gear 5 with the hear guard on, LDAC off, two devices on, auto power off 20 minutes, wear detection and the wear tone on, game mode off.
  Built from these: the noise mode, game mode (`01 87`), LDAC, two devices, auto power off durations, wear detection, the wear tone, the low battery prompt, the press sensitivity and, since 2026-12-11 (issue #287, second comment), the rest below. All of it is rebuilt from the app and not tried on earbuds.
  **The P42i, second pass (2026-12-11).** The app's four modes are Normal, Noise cancelling, Adaptive (mode byte 3, `AmbientSoundEnums.Mode`) and Transparency (`D1205AmbientSoundConfig.modes`). Noise cancelling has the sub modes Manual (gears 1 to 5) and the Transportation mode (`d1205_anc_multi_mode`: low-frequency noise such as engines and roads; kind 2, `AncSubMode.Commuter`); kind 1, "Ultra", is shown as manual gear 5 (`foldUltraIntoManualGear5`, `AmbientSoundItemBinder.z`). PairFree labelled kind 1 "adaptive" and kind 2 "multi-scene" (the P30i family's words) and had no Adaptive mode; it now shows Adaptive as its own switch (`d1205_adaptive`, mode 3) and a Manual / Transportation choice (`d1205_nc_mode`). Wind noise reduction stays on noise cancelling, adaptive and transparency, the hear guard on transparency.
  The cycle byte (which modes the touch action cycles) is the byte after the button block (`D1205AnalysisService.e1`, the byte after `customLength - 2` button bytes): bits 0 to 3 noise cancelling, transparency, normal, adaptive for both earbuds in, bits 4 to 7 the same for a single earbud; it is written with `06 82` (`CmmBtCmdService.K0`, eight booleans, `DeviceInfoUtil.O` for D1203 to D1206). The user's reply holds 0x65: noise cancelling and normal with both in, transparency and normal alone. The app lets a mode out of the cycle only while more than two are in (`CustomUiSetUpItemBinder.g`: `i10 > 2`), so a cycle has at least two modes; PairFree does the same.
  Press sensitivity: the app's P42i touch screen always lists "Touch sensitivity" (`D1205DataSource.g`, route `a3957PressSensActivity`, three levels low 0, medium 1, high 2, `D1205MoreDataProvider.getPressSensDataList`). The firmware range test (1.77 to 1.99, 2.77 to 2.99) in `D1205MoreDataProvider.isSupportPressSens` is defined and never called (it is called in `D1206MoreDataProvider` and `D1200MoreDataProvider`), so the P42i shows it on every firmware, including the 05.72 of issue #287; PairFree gated it like the Liberty Buds 2 until 2026-12-11.
  Touch tone (`01 83`, offset 202), touch lock (`10 94`, 1 locks; offset 217, the Controls tab's touch switch), the single tap prompt tone (`01 8E`, offset 223; `PromptToneVM.l`, `CmmBtCmdService.x3`), spatial audio (`10 81` with the switch, effect 1 and mode 0, offsets 211 and 212; `SpatialAudioItemModelHandler`: `j7(isChecked, effect, "D1205" ? 0 : mode)`, `MutexAdditionalUtils` lists D1205 among the products that send it this way; it and wind noise reduction exclude each other, so PairFree turns the one off when the other goes on), the hearing protection limit (`20 82`, switch and dB, offsets 208 to 210; `HearingHealthSettingsActivity.e6`, the shared volume limit rows) and hearing health monitoring (`20 87` with 1 or 0, offset 226; `CmmBtCmdService.i2`, the only builder of the reply the dispatcher names SET_HEARING_HEALTH_SWITCH, called with `true` by `HearingHealthActivity`). blocked: the body of `HearingHealthSettingsActivity.handleMonitoringSwitch` is a native method of the packed (AJM) classes and was not disassembled; checked: its Java callers (`HearingHealthActivity` calls `h4(true)`, the only builder of reply 0x87), `Cmm2BtDispatch` (names it SET_HEARING_HEALTH_SWITCH), `Cmm2BtAnalysisRDService` (the switch is read at offset 226); the switch is built from the Java builder. The live decibel meter (`20 03`, `20 81`, `20 86`) is not a setting.
  **The noise cycle on the other models (2026-12-11, issue #342).** Record 46 of the Liberty 5 Pro pair (D1203, D1204; `A3956AnalysisService.e1`, `K(b, 1)` to `K(b, 8)`: noise cancelling, transparency, normal, adaptive, then the same alone) is read and written with `06 82`; its screen (`A3956DataSource.I` and `l`) lists noise cancelling, normal, transparency and adaptive. The P31i and R60i NC (D1202, D1202C: the byte after the buttons, three modes), the Liberty 4 NC (A3947), the Liberty 4 (A3953, three bits) and the Life Dot 3i, Note 3i, A3i and P3i (A3982, A3983, A3992, A3993) have the byte in their state and now show the cycle. The single-earbud group of the six-bit models (A3947, A3954, A3955, A3957, A3958, A3968, D1200, D1202) is bits 3 to 5 (`BytesUtil.K(b, 4)` is `(b >> 3) & 1`), not the high nibble: OpenSCQ30 reads `value >> 4` for the Sport X20 (`docs/UPSTREAM.md`). PairFree kept the whole byte before; a change to the both-in group now leaves the single-earbud group as the earbuds reported it.
  **Switches of the tag-length-value models** (records 25 to 27; read from the restored method bodies on 2026-11-27). Each model shows what its settings
  screen (`<code>MoreDataProvider`) lists. On the models whose command service says `d6` (D1102, D1105, D1203, D1204, D1206, D1406, D1407; the Liberty 5 Pro
  pair is the app's A3956 and A3956X code) the app writes a switch as its bit in these records and 1 or 0: `41 87 <bit> <on>` for the tones of record 26
  (0 touch tone, 1 low battery, 2 power off, 3 in-ear, 4 connect, 6 ambient sound) and `41 88 <bit> <on>` for record 27 (1 game mode, 2 LDAC, 8 wear
  detection, 14 easy chat, 29 sound field rendering, 56 incoming call noise reduction, 57 voice input enhancement; 3 two devices on D1203 and D1204 only,
  the others keep `0B 84`). PairFree 0.18.0 and earlier sent these models the older commands (`01 81`, `01 83`, `01 87`, `01 8C`, `01 FF`, `10 82`).
  Also read and built: the Liberty Buds 2's press sensitivity (`04 85`, 0 low to 2 high, record 58, firmware 1.77 to 1.99 and 2.77 to 2.99) and the fit
  test of it and the Liberty 5 Pro pair (`09 01`); the AeroClip 2 pair's balance (`10 8C`, 100 plus -6 to 6, record 60); the Space 2 Pro pair's voice prompt
  screen (its two switches are the ambient sound prompt and the low battery tone); and the Sleep Earbuds 4 pair's tones, which are the Sleep A30's
  switches (`10 75`, `10 77`, `10 9E`, `10 9F`; call alert is record 27 bit 23). None of this has been tried on earbuds.
  Open in `data/completeness.json`: the Space 2 Pro pair's AI chat page and the Liberty 5 Pro pair's and Sleep Earbuds' case channels.
  - **Tag-length-value models (D1105, D1102, D1206, D1203, D1204, D1406, D1407, D1302, D1303).** These answer `01 01` with records `tag, length, value`
  from the first byte (`ParseCommonCmdUtils.a`) and pack switches into bits. `data/soundcore/devices.json` gives such a model a `tlv` list, which turns
  the records into the fixed body its `state` fields describe: `[tag, at, n]` takes n bytes, `[tag, at, "bit", b]` a bit as 0 or 1, `"lo"` and
  `"hi"` a nibble, `"pack"` the touch control's two bytes (with both earbuds in, with one) as OpenSCQ30's one nibble-packed byte, `"level"` and
  `"swap"` the nibble forms the app's noise mode write uses; `tlv_private` lists the records that hold serial numbers and addresses (hidden in a
  report). The records the Liberty Buds 2, the Liberty 5 Pro pair and the AeroClip 2 share: 1 host, 2 TWS, 3 and 4 (charging, level) per earbud, 5 and 6
  firmware, 7 serial, 8 case (charging, level), 13 to 24 the touch controls (single, double, triple, long, slide up, slide down; left then right),
  25 auto power off, 26 and 27 switch bits, 36 to 38 the noise mode, 39 the high volume limit, 44 spatial audio, 46 the modes the button cycles. The
  touch writes of these models are `04 8C` (side, gesture, the value with both earbuds in, the value with one: `wide` in the button spec; the Sleep
  Earbuds 4 keep `04 81`), and the noise mode write is the model's own: eight bytes on the Liberty Buds 2 (mode, manual level << 4 | 15, hear guard,
  automation, wind, 0, multi-scene, 0), seven on the Liberty 5 Pro pair (mode, automation, transparency option, two level bytes as reported, two
  multi-scene bytes), six on the Space 2 pair. Offered: the Liberty Buds 2's and the Liberty 5 Pro pair's noise mode and touch controls, the AeroClip 2's
  touch controls (triple tap: white noise) and dual connections, the AeroClip 2 Pro's touch controls (its own action list), the Space 2 pair's noise
  mode and high volume limit, the Sleep Earbuds 4 pair's double and triple taps and two switches. The Space 2
  Pro pair's buttons are records 72 (the noise button: one press, two presses; written with `04 8C`, 255 nothing or 7 powerful bass) and 73 (the
  multi-function button held: `04 61`, the phone's assistant, nap mode or nothing; the app's own assistant, translation and recording need the Soundcore app
  and are left out). The Sleep Earbuds' voice prompt language is `13 07` (record 64). Still open in `data/completeness.json`: the cases' own
  links (D1203-Box, D1204-Box, D1302-Box, D1303-Box), which carry the Sleep Earbuds' sound playback.
- **Liberty 4 Pro (A3954).** `A3954AnalysisService.e1` confirms the layout field by field, including pull request 42's change: after the spatial audio
  triple come `easyChatOn`, then the dual-device audio focus byte (skipped), then the EQ compensation byte (sound leak compensation). The app's sound modes
  write (`A3954CmdService.M0`) is five bytes: the mode (0 to 3), the slider (1 to 11), the automatic pressure update, wind noise suppression, and 0xFF. The
  limit-high-volume write is three bytes (switch, dB, third byte). The slider's direction is not in the restored code (the screen's view model is native
  code that the restoration leaves empty). A real pair settles it (Onlineraider's Liberty 4 Pro, firmware 04.29, pull request 42 and issue #50): 1 to 5
  is transparency, 6 normal and 7 to 11 noise cancelling, as on the Soundcore app's own slider. OpenSCQ30 reads it the other way round, and PairFree
  0.12.1 followed it: the earbuds then moved each slider value PairFree sent back to its mode's side, and the level row, shown only for a slider on
  the side PairFree expected, vanished about two seconds after each change (the issue's screen recording). The level row now shows whenever its mode is
  on. Not confirmed: which end of each side is the strongest; PairFree takes the slider's ends (1 and 11).
- **P30i (A3959) and R50i NC, recorded from the official app (issue #45).** The sound modes block is seven bytes: the mode (0 noise cancelling, 1 transparency,
  2 normal), the manual strength (high nibble, 1 to 5) and adaptive level (low nibble, read only), a byte the app leaves 0, the kind of noise cancelling
  (0 manual, 1 adaptive, 2 multi-scene), wind noise (bit 0 suppression, bit 1 detected), a byte and the multi-scene
  setting (0 transport, 1 outdoor, 2 indoor). **Corrected 2026-11-18 from the app's own code** (Soundcore 5.0.35, `A3958AnalysisService.y3` and
  `A3958CmdService.M0`, for the A3958 and A3959 family): the third byte is the transparency option (0 to 2, `j()` clamps it) and the sixth byte is
  `isEnvironmentDetection` (1 means on; the app reads `1 == byte` and writes 1 or 0), not an "adaptive sensitivity" from 0 to 10, which is OpenSCQ30's reading. No screen of the
  official app shows either as a slider: its ANC page for this family (`A3955AncActivity`, shared with the D1202 family) offers the kind (manual, adaptive,
  multi-scene), the manual level, the multi-scene list and the personalised ANC switch; the wind switch is on the home panel. "Wind detected" (bit 1) is parsed
  but no screen shows it. So PairFree 0.16.0 offers neither the slider (a user's R50i NC set it and it came back as 0: the earbuds keep the byte as a switch, and
  any other value reads as off, issue #43) nor the detection row, and writes the block as the app does: the wind byte as the suppression switch alone, the
  transparency byte as read (0 to 2), the sixth byte as 1 or 0. checked: the whole `a3958`, `d1202` and `a3955` packages and the `a3958` activities and view models (no
  sensitivity or detection control, only the model's own fields). The recording shows each as a `06 81` write of those seven bytes, which PairFree now offers
  (`a3959SoundRows`, pinned by `theP30iFamilyReadsAndWritesItsNoiseControl`). Also in the recording and now offered: surround sound (`02 86`, state byte after the dual connection switch), the
  auto power off durations (`01 86`: switch and index, 10, 20, 30, 60 minutes) and the fit test (`09 01`, answered with 14 bytes after about nine seconds, 0 or 1 for a good fit). The sensitivity slider's range is OpenSCQ30's (the recording never moves it).

- **P31i (D1202) and R60i NC (D1202C), from the app (2026-11-18).** The sound mode block is eight bytes (`D1202AnalysisService.y3`, `D1202CmdService.M0`):
  the mode, the manual (high nibble) and adaptive (low nibble) level, the side tone switch (1 or 0), the kind of noise cancelling, wind noise (bit 0 suppression,
  bit 1 detected), a byte the app carries as the adaptive sensitivity level and no screen shows, the multi-scene setting and a "real-time adaptive ANC" byte
  the app also only carries. The app drives the same ANC page as the P30i's (`A3955AncActivity`), so PairFree shows the same rows (kind, manual strength, adaptive
  level, scene, wind noise) and writes the block back as the app does: the side tone as 1 or 0, the wind byte as the suppression switch alone, the carried bytes as the
  earbuds reported them. Not tried on the earbuds.

- **Pull request 42** (Onlineraider, merged with its commits and corrected): its layout fix and its writes for spatial audio, easy chat, the case's
  features and language, and the auto power off durations match the vendor's code and OpenSCQ30. Its noise slider (low half transparency, high half noise
  cancelling) differs from OpenSCQ30's reading and was changed to OpenSCQ30's in 0.12.1, wrongly: it was tried on a real pair and is restored (issue #50,
  above). Corrected: it wrote the limit-high-volume setting without its third byte, sent an air pressure
  update command (`16 81`) that neither the app's constants nor OpenSCQ30 hold (removed: no source), kept wind noise's detection bit in the write, and
  showed the wearing detection, low battery prompt, sound leak compensation and spatial audio switches a second time beside the shared rows.
- **Legacy A3909 family.** The restored `A3909DeviceManager` parsers agree with the layouts taken from 2.9.9: the HearID block is 21 bytes (switch, eight
  positions per ear, a big-endian time), the buttons come as four bytes on the A3909 and A3913 and, on the A3910, as enable and function pairs with a
  wear detection byte from 51 bytes and the single taps from 55. The writes are `04 81` (side, gesture, one function byte on this family; the newer
  `CmmBtCmdService` packs two nibbles under the same command), `04 83` (side, gesture, enabled), `02 81` (an index and eight positions per ear) and `03 82`
  (HearID). The A3909 and A3913 carry a transparency switch byte after the buttons (offset 44 here; 48 on the A3910's longer layout), which PairFree reads
  (`transparency_switch`, optional) and the `06 01` notification repeats. No control is offered: the Soundcore app has none (no screen uses the value) and its write `06 81`
  has no sender in 2.9.9, 3.3.0 or 5.0.35 (not-applicable: the app has no such control; checked: `A3909DeviceManager`, `A3909Dispatch`, `A3909EventAdapter`, the A3909 activities).
- **The parametric equalizer (`03 8A`).** The models whose command service takes `c6()` (the Liberty 5 Pro pair, the AeroClip 2 and 2 Pro, the P42i, the
  Liberty Buds 2, the Q31i and the Space 2 Pro pair; `eq_normalized` in `devices.json`) write their equalizer as one packet,
  `CmmBtCmdService.m6`: the position (u16 little-endian), the HearID switch (always off), the HearID state and its time (u32 little-endian, as the earbuds
  last reported them: record 51 on the tag-length-value models, 0 where the reply holds none), the filter count and 13 bytes a filter (a type byte, then
  the gain in dB, the centre frequency in Hz and the Q as little-endian floats). A preset is its own position with its own filters, from the app's tables
  (`data/soundcore/eq_filters.json`: Soundcore Signature, Clear Vocals, Powerful Bass, Soothing Calm, and Balanced where the model has it); the Liberty 5 Pro
  pair's list depends on the firmware (3.48 to 3.98, 4.48 to 4.98, 5.48 to 5.98 and 6.48 to 6.98 list Balanced at position 0 and the Signature at 4). A
  custom curve is position 0xFEFE with up to eight peaking filters (type 1, Q 0.7) at 100, 200, 400, 800, 1600, 3200, 6400 and 12800 Hz whose gains
  are the curve's (the app writes exactly these bands, `CmmBtCmdService.j5`; PairFree lets the user move them on the earbuds, not on the Space 2 Pro: see "Frequency and Q" below); PairFree offers -6 to 6 dB in half steps (the app's own HearID curve limit is 7 dB less one; the custom screen's range is in the app's
  native screen code). The earbuds report the position they hold (record 11), so a preset shows by name; a custom curve's gains are not in the reply.
  Left out: the AeroClip 2's "volume booster" (position 30), whose table holds values (type 0xFD, and -3, 2 and 4 in the gain, frequency and Q columns)
  that look like another structure. Bytes are pinned by `theNormalisedEqualizerWritesTheAppsBytes`, which rebuilds the Liberty Buds 2's signature and
  balanced presets and a custom curve. Not tried on earbuds.
- **Sleep A30 upload (issue #23): built and offered on the Device tab, UNTESTED on an A30.** `SleepAudioFile` writes the container the app's native writer makes
  (a 256-byte header with the magic, codec, media ID, sound type, name, payload length, sample rate and the two CRC-16s, then the encoded audio unchanged)
  and `BesTransferMessages` the BES transfer's simple messages (version, side, user index `10 + index`, begin, announcement with the file's CRC-32, segment
  check, end, final activation); `SleepAudioFileTest` pins them to the bytes in `SLEEP_A30_UPLOAD_PROTOCOL_5_0_35.md` (on the research branch). What stops the
  upload itself, each with what was checked:
  1. The transfer configuration (`86`) and the resume message (`8C`) are now traced and built (`BesTransferMessages.configuration` and `resume`), from the
     restored DEX of `BesOtaCMD.m`, `e` and `v` and the helpers `ArrayUtil.h` (little-endian int), `e` (`java.util.zip.CRC32`) and `a` (concatenation): the
     92 bytes are the inner length 88 (u32), the file's `n-4`, `n-3` and `n-2` bytes and a zero, the option flags (bit 0 clear user data, 1 update the
     Bluetooth name, 2 the BLE name, 3 the Bluetooth address, 4 the BLE address, all read from the app's preferences `ota_config_*`, which nothing in the
     music path sets, so 0), the name and address fields (zero), the CRC-32 of the first 88 bytes (u32). The resume message is `BEST`, the 32-byte code the
     earbuds gave the app earlier (zeros when it has none), 1 2 3 4 and the CRC-32 of those 36 bytes. The reply parser `BesOtaCMD.y`, the scheduler `k`, `j` and `f` and the handler `BesOtaService.e` are traced too (restored DEX; the opcode constants
     are the class's static byte fields): requests are 0x99 (protocol query, answered 0x9A, which turns the length field on), 0x97 (slot `10 + index`, 0x98),
     0x90 (begin, 0x91), 0x8C (resume, 0x8D), 0x80 (announcement, 0x81), 0x86 (configuration, 0x87), 0x85 (data, no answer), 0x82 (segment check, 0x83),
     0x88 (end, 0x84), 0x92 (activate, 0x93); a status of 1 at byte 5 accepts. The 0x8D answer holds the offset the earbuds have (u32 at byte 5): above 0
     the app goes straight to the configuration, at 0 the answer carries the 32-byte code at byte 9 (kept in the app's preferences) and the announcement
     follows; the 0x81 answer holds `BEST`, two versions and the earbuds' packet size (u16 at byte 13). Data chunks are `min(packet size - 1, 512) - 4`
     bytes (507 for a 512 packet), written about 20 ms apart; a segment is 32,768 bytes and ends the chunk that reaches its boundary (or the file's end), and
     its check is the CRC-32 of the file from the segment's start to the offset; a refused check puts the offset back to the last verified one and the
     segment goes again, three times at most. `BesUpload` (with the virtual earbud of `BesUploadTest`) runs this from the first message to the activation,
     with a fresh start, a resume and refused segments. The first message is the only one sent before the length field exists (`99 00 00 00 01`, the app's
     protocol query with its skip-version flag), read from the code and not seen on the wire. For a music file the handler is the firmware updater's own with
     the music flags: `startOta` goes to the begin message when both are set and otherwise to the upgrade type.
  2. The encoder: built (`SbcEncoder`). The app calls FFmpeg (FFmpegKit) for mono SBC (16 kHz, 128 kb/s, or 72 on the second try; 32 kHz for sound type 3)
     and caps the clip at 60 seconds (10 for the AAC branch). Android's own SBC encoder is the Bluetooth stack's, not an API an app can call to make a file, so
     PairFree carries a port of FFmpeg's `sbc` encoder (from BlueZ's codec, LGPL-2.1-or-later, credited in the file): 8 subbands, 16 blocks, loudness
     allocation, bitpool 60 / 32 at 16 kHz and 28 / 14 at 32 kHz for 128 / 72 kb/s (frames of 128, 72, 64 and 36 bytes). `SbcEncoderTest` compares its output
     byte for byte with FFmpeg's (PyAV 17) at all four settings. Any further option in the app's FFmpeg command line (beyond rate, channels
     and bit rate) was not checked here. The AAC branch does not apply to the A30: the app takes it only for the D1105
     (`MusicDownloadManager.c` returns audio type 1 for D1105 alone; `AudioMixHelper.B` gives the D1105 its own 96 kb/s, 32 kHz settings), and the A30 gets SBC. The app has no
     decoding of the user's own files at all (it mixes the sounds its server lists with FFmpeg's `amix`); the user's MP3, M4A and other files are decoded by PairFree itself with
     Android's `MediaCodec` to 16-bit mono PCM (`SleepSound.prepare`), which is built.
  3. Media IDs: PairFree picks a random positive 64-bit ID (`SleepUploader`) and the screen says so. Not settled: whether the earbuds accept it. Blocked from the app: the app takes them from its server (`getIdFromServer`) and no source says whether the earbuds accept an ID PairFree picks; checked:
     `SLEEP_A30_UPLOAD_PROTOCOL_5_0_35.md` section 8 and the evidence JSON's `unresolved` list.
  4. The transport: built (`BesLink`, `BesUploadRunner`): a second RFCOMM socket on `66666666-6666-6666-6666-666666666666` opened beside the control channel,
     which stays open; the earbuds' behaviour with both open is not known. `BesUploadRunnerTest` runs the transfer over a line that cuts, joins and delays the
     answers, makes the earbuds miss a turn, refuse segments, fall silent or lose the link, and cancels mid-transfer. The sound is decoded with Android's
     `MediaCodec`, mixed to mono, resampled (`SleepSound.resample`), cut at 60 s and encoded (`SleepSound.prepare`: 128 kb/s, 72 kb/s when over 1,024,000
     bytes).
     The catalogue (`SleepLibrary`, kept in `files/sleep/` on the phone): a sound is identified by the SHA-256 of its encoded audio and sound type, so the
     same audio keeps the media ID it was first given and is stored once; PairFree remembers which sound it last sent to each slot of each earbud and does
     not send it again unless asked ("send anyway"). It reads the earbuds' inventory (`13 01`, section 11), and a slot whose sound the earbuds report differently (changed by the Soundcore app since) is forgotten
     (`SleepLibrary.reconcile`, called by the Sleep sound screen). The prepared container is kept, so a catalogued sound is sent again without the original file.
  5. Acceptance: the screen asks for an opt-in switch and a confirmation before anything is sent, and says it is untested. No independently prepared file has been played by an A30 (research section 10). The transfer is the app's firmware-update machinery with the
     music-file settings (`upgradeType 2`, user flag 1); PairFree's rule is that such traffic goes only behind an explicit confirmation and an opt-in, and
     the first real test is the issue's author's A30.
  Local playback itself needs none of this: the listening mode `01 A9` (0 Bluetooth, 1 local) is in the Device tab since 0.9.0, so a sound the Soundcore app
  already put on the earbuds plays in local mode from PairFree.
- **Not recoverable from the app.** The online product catalogue (HTTP 401 without an account) and the screens' view models (native code in the 5.0.35
  restoration). The Sleep A30's audio upload is in the research branch's `SLEEP_A30_UPLOAD_PROTOCOL_5_0_35.md`; PairFree builds the upload (this section) and the
  reading of the earbuds' sounds (section 11).

## Issues 76 and 79 (2026-11-27)

- **Liberty Buds 2 (D1206).** A user's report: LDAC is record 27 bit 2 (`D1206AnalysisService`), written with `01 FF`; the button actions include 4 (the app's `CUSTOM_BTN_TRANS_INDEX`, transparency) and 8 (`CUSTOM_BTN_ANC_SWITCH_INDEX`, the ambient sound switch); record 46 holds the modes it cycles (noise cancelling 1, transparency 2, normal 4, adaptive 8; high four bits with one earbud), written with `06 82`. PairFree shows an LDAC or game mode switch only where the state holds the field, never from the `01 7F` or `01 11` notice alone.
- **Find Earbuds.** `10 89`, three bytes: left, right, case (1 beeps, 0 stops; `CmmBtCmdService.r0`, `finddevice/CmmFindDeviceHandler`); the earbuds report the same three under `01 09`. Models by the app's per-model screens (`FindDeviceType`): `find_device` (the earbuds beep) and `find_device_phone` (A3871, A3936, A3944, A3947, A3948: the phone plays the sound, `finddevice/AppFindDeviceHandler`; PairFree plays its own tone, not the app's clip).
- **The restored method bodies.** The 2026-11-19 unpacker run restored method bodies that earlier notes in this document call empty stubs (`D1206MoreDataProvider` among them). Those notes are to be re-read; open in `data/completeness.json` (`soundcore-stub-blockers-stale`).

## The app's command table, worked through (2026-11-27)

Traced in Soundcore 5.0.35 from each command's constant to the screens that send it. None of it has been tried on earbuds with PairFree.

- **Voice prompts.** The Space One, Space One Pro, Space Q45 and Space 2 send the sound mode voice prompt as `01 AE`; the Space One, Q45 and Space 2 send the
  battery level announced at power on as `01 AF` (OpenSCQ30 sends both the same). The V20i and V40i send their voice prompt as the touch tone, `01 83`.
- **High volume limit.** `20 82`, the switch and the limit in dB (75 to 100, steps of 5), on every model whose app has the hearing protection screen and whose
  state holds the field; the Liberty 4 Pro's has a third byte.
- **Paired devices** (two devices switched on): the list is the answer to `0B 01` (packet count, packet number, then per device a length, connected, six address
  bytes and the name); `0B 81` disconnects, `0B 82` connects, `0B 83` forgets (PairFree asks first), each with the address; `0B 85` with no body lets another
  device pair. The layout is OpenSCQ30's. The list is private: it is not in a report. The app does not mark which entry is this phone, so PairFree cannot
  hide it.
- **The Frames:** OpenSurround `02 85` (on, level 0 to 4), voice commands `0A 81` (on, language), enhanced volume `0A 82`, manual shutdown `01 8F`. **VR P10:**
  the light `0E 81` (colour 0 to 4, then mode: breathing, on, battery saving). **Space Q45 and Liberty 3 Pro:** the voice prompt language `01 8D`.
- **The rest of the table** is in `data/soundcore/cmm2_unused.json`: commands no code of the app sends, its diagnostics and beta screens, its live decibel
  meter and speaker equalizers, each with its reason; and the open ones (HearID, personal noise cancelling, wear calibration, daily care, the Sleep A10's
  playback and alarms, the VR P10's dongle), listed in `data/completeness.json`.

## Tests the earbuds run (2026-11-27)

- **Wear detection calibration** (Space One, Space Q45, Space 2, Space 2 Pro pair): `20 84 00` with the headphones on a table, then `20 84 01` worn; the
  reply's second and third bytes read 1 when the step passed (the app waits 15 s).
- **Personal noise cancelling** (Liberty 3 Pro, Liberty 4 NC): `03 88` with 1 (start) or 0 (cancel), the time in seconds high byte first, and the room's noise
  in dB. The app measures the noise with the phone's microphone; PairFree has no microphone permission and sends 255, the app's value for none. The reply's
  first byte is the result's index, 255 none. `03 89` removes it. Neither has been tried on earbuds.

## The VR P10's dongle (2026-11-27)

`0F 01` lists the USB dongles (a count, then name 20, connected 1, type 1, firmware 5, address 6 each), `0F 02` the low power mode. `0F 82` sets what the
connected dongle is plugged into (0 Oculus to 5 other), `0F 83` disconnects it, `0F 84` forgets and `0F 85` connects one by address, `0F 86` sets low power.
Renaming (`0F 81`) is left out. Not tried.

## Health (Liberty 4, 2026-11-27)

`0D 82` starts and stops heart rate measurement; the earbuds then send `0D 01` (heart rate at byte 2, blood oxygen at 24, steps from 26). `0D 84` is the
sedentary and `0D 83` the sitting posture reminder (state, after the spatial audio bytes). 5.0.35 reads the device colour and press sensitivity one byte later
than 3.3.0, which PairFree's layout follows; a Liberty 4 report settles it. `0D 88` calibrates (1, 2 in-ear or 3 neck; reply: a byte,
the kind, 0 on success), `0D 87` switches the neck report, `0D 04` answers 72 two byte counts (five degree bands from 90 to -90, front to back then
sideways, the halves read from the field order of the app's upload), `0D 89` clears them and `0D 03` is the live angle. The app uploads the counts to
Anker's server; PairFree shows them and sends them nowhere. Not tried.

## The Sleep A10's player (2026-11-27)

State: play time (byte 69, 255 no limit), whether a sound is on the earbuds, its volume (0 to 65) and the countdown (two bytes, high first, 0 off, FFFF keep
playing). `01 AB` sets the play time, `01 B1` (0, volume), `01 B2` plays or pauses, `01 B3` the countdown. An alarm: `01 A6` with the time now (seconds since 1970, high
byte first), then `01 A7` with up to three ring times (PairFree sends one; four zero bytes clear). Sleep records: blocked: the earbuds give only time stamps
and type codes (`01 10`) and the report comes from Anker's server; checked: `A6610AnalysisService.G2`, `A6610SleepVM`, `netbean/a6610/StatisticsSleep`.
Putting a sound on the earbuds: blocked: it travels by the firmware updater, which PairFree does not send; checked:
`A6610OtaActivity` (`A6610WqOtaUpgrade`, then `01 A4`), `A6610WhiteNoiseApi`. Not tried.

## HearID: the hearing test (2026-11-27)

From the Soundcore app 5.0.35; built for the Space A40 (A3936), Liberty Air 2 Pro (A3951), Liberty 2 Pro+ (A3930), Liberty 3 Pro (A3952) and, as HearID 3,
the Space One (A3035), Space Q45 (A3040), Space One Pro (A3062), Liberty 4 NC (A3947), P40i (A3955) and Sport X20 (A3968). Not tried on earbuds. Code: `SoundcoreHearing.kt`,
`SoundcoreHearingScreen.kt`.

**Running it.** `03 83 01` starts and `03 83 00` ends; the app waits 1.5 s after starting. The phone plays the tones, with media volume at the top, into one ear
at a time, left first, in the order 3.2 kHz, 1.6 kHz, 6.4 kHz, 800, 400, 200, 100 Hz, 12.8 kHz (`A3936HearIdM`, `A3951HearIdM`, `A3952HearIdM`).

- A3936, A3951, A3930: a steady sine (the app's files are full-scale sines), at amplitude 10^(level/20). Starting levels in that order: -75, -64, -72, -71,
  -69, -59, -54, -72 dB, with first steps of +6, 0, +6, 0, +3, +6, +6, +6.
- A3952: three short beeps in a 1.57 s loop, from recordings made at -12 to +12 dB in 3 dB steps (peak about -49.8 dBFS at 0 dB; -44.7 at 100 Hz, -46.7 at
  12.8 kHz), played at a fixed gain of -27, -19, -25, -22, -22, -17, -14, -25 dB. PairFree makes the beeps itself at those levels; the app's recordings are not
  shipped.

**The staircase** (`HearingAlgorithm`, ported in `SoundcoreStaircase`): 3 dB up while unheard and down while heard, until a level is heard twice or the step
reaches 12 dB, then a short re-check. Its result is 0 to 24, 12 being the starting level.

**HearID 3** (`A3968HearidVM`, reached from `A3953HearIdDataActivity`) has no staircase: the beeps sound in both ears, eight tones in the same order, and the
user moves each between -12 and +12 dB of its starting level (-38, -39, -39, -34, -25, -25, -44, -39 dB for these four models; `getHearIdVolumeCurve`) until
it is just heard. A tone's result is `12 + offset`. The results are sorted by frequency and corrected by `dataUnification`: what is above 12, less the smallest
of the eight, halved, plus 12; both ears get the same. The calls between the screen and the correction are still protected in 5.0.35; their order is as in
Soundcore 3.3.0's `A3953HearId3TestActivity.testHearIdEnd`, which is not protected.

**The correction.** A3936 family (`BaseHearId2VM.changeDataByAlgorithm`): both ears are moved so the better 1.6 kHz result reads 12, then held to 12 to 15
(100, 200 Hz), 12 to 18 (400 Hz) and 6 to 18 (the rest). A3952: each ear against its own best, then `round(6 / (e^(15 - x) + 1) + 12)`.

The Space One Pro starts from -32, -32, -20, -36, -30, -28, -30, -24.5 dB, and its app sends the curve that plays without the
smoothing; the Space Q45 sends its one curve twice.

**The write** is the model's EQ write with the HearID part filled in, `03 87` (`A3936CmdService.p6`, `A3951DeviceManager.d2`): preset, HearID genre index, the
current EQ curves, gender, age, HearID on, the result, time, type 0, the result again, and the curves the earbuds are to play (the corrected result). In the
result 12 is 0 dB; with ten bands the last two are sent as their lowest value, and the ninth plays at -1.2 dB (`HearId2Utils.l`). The A40's write is 92 bytes,
as its recorded EQ write; 76 bytes on the 8-band models. The other models' services use the general builder (`CmmBtCmdService.p6`, or `o6` with one curve on
the Space One), which ends with one more byte, the room's noise in dB; PairFree measures none and sends 0.

**On, off, delete.** The same write with the switch byte changed (`W3`, `k2`): off plays the ordinary EQ's corrected curve, which is byte for byte PairFree's EQ
write; on plays the result (type 0), the custom result (type 1) or the result mixed with the genre preset (type 2, `HearId2Utils.c`). Delete sends empty
HearID parts (`CmmBtCmdService.Y`, `A3951DeviceManager.O1`). `03 81`, `03 82`, `03 84` are the same three actions on older models whose service does not
override them; none of the four models above uses them.

**The comparison over music** (`A3953HearIdPreferenceM`), offered after HearID 3: six rounds of A against B or no difference. Each variant is the result plus an
offset, held within 6 dB, and is played by writing it with gender 1, age `FE` and no time. Rounds one and two compare fixed pairs of twelve starting offsets;
later ones a random offset against the first unlike it (cosine similarity at most 0.354 to 0.6, rising by round). After a preference some offsets move towards
it and the mean (inertia and both pulls 0.3, kept within 6 dB). The final offset is 0.4 of the last choice plus 0.8 of the mean, raised to a peak of 2.5 dB
where smaller, plus 0.5 dB. The app plays its own clip (`liberty/hearid_preference.mp3`); PairFree asks the listener to play music of their own. Leaving without
keeping a result writes back what the earbuds held.

The Flutter test (Liberty 4 Pro family and Liberty 5): blocked: its gains come from a trained network the app bundles, which the owner decided (2026-11-27)
PairFree does not ship; checked: `NL2Util` (native, `assets/model_parameters`), the Dart code of `hearing_test_vm`.

**HearID 5** (2026-12-12): built for the AeroFit 2 Pro (A3875), Liberty 5 Pro and Pro Max (D1203, D1204), AeroClip 2 (D1105), P42i (D1205), Liberty Buds 2 (D1206), Q31i (D1404) and Space 2 Pro (D1406), the models whose screens call `HidAppWrapper` (`A3875HearId5PreferenceActivity`, `A3956HearIdPreferenceActivity`, `HearId5Utils`). It is a preference test, not a hearing test: seven rounds, each two sound profiles over the listener's own music (PairFree asks for music of the listener's own, as for HearID 3's comparison). Code: `SoundcoreHearId5.kt` (the agent, the tables, the wire), `SoundcoreHearId5Screen.kt`; tests `SoundcoreHearId5Test` over `data/soundcore/hearid5_vectors.json`. Not tried on earbuds.

The agent is the native library `libhid_app.so` (arm64; the app's `HidAppWrapper` is a JNI shell over it), read by disassembly and decompilation outside the repo (Ghidra), then checked by running the library itself on an arm64 emulator (its libc calls shimmed) through its C++ entry points (`init_hid_app`, `get_next_EQ_params`, `update_user_feedback`, `get_user_profile`): the same seed and answers give the same pairs, results and levels in the port. Not a network: ordinary dueling bandits with numbers of its own.

- **The curves.** Twenty-three tables of two to seven filters each (type 0, 1 or 2: low shelf, peaking, high shelf; gain, frequency, Q): Flat (three flat peaking filters), the bass family `LFP` and `LFP2` to `LFP7`, the middle `MFP` to `MFP7`, the treble `HFP` to `HFP7`, and Harman. A result is named by the first table it matches within 0.1 (Flat, Bass to Bass7, Mid to Mid7, Hi to Hi7, Harman; the app's own words for them are in its strings, PairFree's are shorter).
- **A test, first time.** Rounds 1 to 3 are chained duels: Flat against bass, the winner against the middle, that winner against the treble. They feed a winner-stays dueling bandit over the four families (Chen and Frazier's WS-W: counts, advantages, a round ends at an advantage of `(K-1)(r+1)`); its Borda winner, of the arms tied the ones that never lost, is the family. Rounds 4 to 6 are SAVAGE (a Borda dueling bandit with confidence bounds `sqrt(log2(K(K-1)T/delta) / 2N)`, T 1000, delta 0.01) over the family's three curves (`flat`: Flat, Harman, Harman; `lf`: LFP, LFP4, LFP5; `mf`: MFP, MFP4, MFP5; `hf`: HFP, HFP4, HFP5), asking for the least compared pair. Round 7 is the flat curve against the winner (Harman where the winner is Flat); its answer changes nothing the agent learns. The result is the winner.
- **The order.** Which curve is heard first is a coin the library draws afresh each time from an unseeded generator; the agent's own draws come from `std::mt19937` seeded with the profile's seed (-1: a random one), which `HearIdRng` reproduces with libc++'s `uniform_int_distribution`, `shuffle`, `generate_canonical`, `bernoulli` and `gamma` so that a seed gives the library's draws.
- **Later tests.** The profile (count of answers, tests, level, the curve kept and the one before it, the counts of both agents and the family's curves) is kept on the phone; the app keeps it in its own storage too. From the second test on the test starts at the families: three rounds of the winner-stays agent choosing the pair, then three inside the family by double Thompson sampling (Beta draws from the wins and losses, the two highest duel; the flat family keeps SAVAGE). The level rises by one at the end of a test (the first time) and then by one at each of the last two answers while the family's best Borda score is above 1.5; from level 2 the family's curves are the one the last test chose with two finer ones (`LFP2` to `LFP7` and the middle and treble equivalents), and from level 3 the last test's own curves. The counts of a family are loaded only into an agent that holds the same curves.
- **The write** is `03 8A` (`Cmm2CmdData.I1`, `CmmBtCmdService.m6`, `A3875CmdService.m6`, as the equalizer of these models): the position of the preset the earbuds hold, the HearID switch on, a state byte (2 while a curve is tried, 1 when it is kept, 3 on leaving), the time as the profile stamps it, the filter count and each filter's type, gain, frequency and Q as little-endian floats. Leaving sends state 3 with one empty filter. PairFree's `Keep` sends state 1 with the curve and stores the profile; leaving without keeping stores nothing, as the app does.
- **Checked against the earbuds' state:** nothing. The state bytes of A3875's `equalizer` block hold the position PairFree reads (the first two bytes); whether the earbuds report the kept curve back is unknown.

The Flutter hearing test (Liberty 4 Pro family and Liberty 5) stays blocked as above. The P41i's app opens no test; its stored result can be switched, which PairFree does. The app also measures the room noise with the microphone before the test; PairFree asks no microphone permission.

## Charging cases (2026-11-27)

From the Soundcore app 5.0.35. Three cases are Bluetooth devices of their own; the earbuds report each case's address (state record 41) and PairFree opens
it beside the earbuds' channel (`SoundcoreCase.kt`). Not tried on a case.

| Case | Link |
|---|---|
| Liberty 5 Pro (`D1203-Box`) | Bluetooth LE, service `0205F5DA-…`, notify `…8888`, write `…7777`, MTU 512 |
| Liberty 5 Pro Max (`D1204-Box`) | serial, `0CF12D31-FAC3-4553-BD80-D6832E7B395D` |
| Sleep Earbuds 4 Pro (`D1302-Box`) | Bluetooth LE, service `021CF5DA-…`, as above |

Frames are the earbuds'. On connecting PairFree sets the case's clock (`01 A6`) and asks for its state (`01 01`, tag-length-value records).

- **Clock.** Liberty 5 Pro cases: time (4 bytes, low first), zone ((hours from UTC + 12) × 2), time of the next change of the clocks and its zone (PairFree sends
  `FF FF FF FF` and the same zone, as the app does where there is none). Sleep case (`D1302CmdService.E6`): record 70 with those ten bytes and a 12-hour flag,
  record 71 with the app's type, region and version (PairFree sends zeros and no version).
- **Records.** 7 serial, 8 charging and battery (scale not known, not shown), 9 version, 27 switch bits, 28 and 41 addresses (private), 98 the sound: playing,
  id (8 bytes), kind.
- **Find my case (Liberty 5 Pro and Pro Max cases, issue #342).** The app's find screen (`FindDevice3956Activity`) lists the left earbud, the right earbud and the case. The case's button goes through `FindDevice3956ViewModel.x`, which calls `BoxBleDeviceManager.I2` (D1203) or `BoxSppDeviceManager.c1` (D1204) with the earbuds' two finding flags and the case's: `10 89` and three bytes, left, right, case, 1 to beep and 0 to stop (`CmmBtCmdService.r0`, `Cmm2CmdData.T2`); the case answers with a box-state callback (`getFindBoxStateCallback`). PairFree's case session sends `00 00 01` and `00 00 00` from a press row (`sc_case_find`); the earbuds' own beep is the other row. It sends no earbud flags, so ending the case's beep while the earbuds beep from the earbuds' row stops theirs too (not tried). Not tried on a case.
- **Sleep case switches** (`41 88 [id][on]`, bit `id` of record 27): 33 notifications, 34 case battery low, 35 charging reminder, 36 data synchronised, 37 sleep
  report, 38 noise alert, 39 BioSync, 40 sleep detection. 39 and 40 are shown only when bit 50 or 51 says Anker's agreement was accepted in its app; PairFree
  never sets 50 or 51.
- **Sound.** `13 08` [playing][id][kind] pauses and resumes the sound the case reports.

Putting a picture of your own on the Liberty 5 Pro's case screen: blocked: it goes through the case's firmware updater, which PairFree never sends; checked:
`BleWallpaperOtaUploader` (BES `OTATask`), `A3956UploadService`. Choosing another sleep sound: blocked: the list of sounds comes from Anker's server, which no
code here calls; checked: `D1302AmbienceManager`, `A6610WhiteNoiseApi`. The file commands `18 70` to `18 77` have no caller in the app (`BoxSppDeviceManager`
`R0` to `Y0`).

Removing pictures from the case screen: blocked: they are named by the ids of Anker's server list; checked: `A3956CustomPicPersonVM` (`WallPaperApi`).
The breathing exercise: blocked: its sounds are downloaded from Anker's server; checked: `BreatheAudioDownloadManager`. The app has no voice language control
for the Liberty 5 Pro: it sets it itself (`A3956MainActivity.setVoiceLanguage`).

**The oldest test** (A3909, A3910, A3913; `BaseHearIdVM`, `A3909HearIdM`): seven steady tones in each ear, 6.4 kHz down to 100 Hz, from -75, -75, -70, -75,
-70, -60, -55 dB (A3910 -73, -80, -70, -70, -63, -55, -52; A3913 -75, -75, -70, -72, -67, -55, -55), 6 dB up to start; the same staircase. Each ear is moved
against its own 1.6 kHz result. The result is `03 82` [gender][age][left 8][right 8][time, high byte first] in whole values (12 flat; the eighth is 12), the
switch `03 81 [on]`, delete `03 84` (`A3909DeviceManager`).

## The remaining equalizers (2026-11-27)

From the Soundcore app 5.0.35's command services; none tried. Presets are written with the curves of the app's tables.

| Models | Write | Presets |
|---|---|---|
| Q20i Plus, Q21i NC, H30i | `02 83`, one curve and its correction (as the Q20i's) | the Q11i's (the H30i's confirmed by a user's recording, below) |
| AeroFit, AeroFit Pro, V30i | `02 83`, one curve and its correction (`q6`) | `AeroNew2EQGainValues` |
| AeroFit 2, AeroFit 2 Pro | the same; the Pro twice, for two earbuds and for one (`A3875CmdService.r6`) | `AeroNew3EQGainValues` |
| K20i | `02 83`, one curve | `K20IEQGainValues` |
| Liberty Buds | `03 87` (`n6`, the P31i's) | standard |
| VR P10 | `02 81`, both curves, no correction (`s6`) | standard without Bass Booster, which is its bass switch |
| Sleep A10 | `02 83`, both curves and corrections (`A6`) | the same |
| Frames | `02 81`: preset, nine bytes of tone, nine of curve, `58` (`A3600CmdService.s6`) | `A3600EqConstants` |
| Life NC | `02 01` asks the preset, `02 81 [n]` sets it: 0 original, 1 bass boost, 2 office (3.3.0) | by number |

The Sleep A30 and the Sleep Earbuds 4 pair have no equalizer screen in the app.

## Liberty 4 NC (A3947): the state reply's length and the low battery prompt (2026-12-03, issue #164)

The first reply recorded from a Liberty 4 NC (`data/soundcore/reports/A3947_04.88.txt`, firmware 04.88) is 159 bytes; the layout names 158. The Soundcore app never reads the last byte (read: A3947AnalysisService in 3.3.0 ends at offset 156, in 5.0.35 at 157, both ignore the tail; the byte is FF here and in OpenSCQ30's own 159-byte test vector), so the table ends in `optional:skip 1` and nothing uses it; what it holds is not known (blocked: no source names it; checked: both parsers, both dispatchers, the A3947 command services and the telemetry path, which only hex-dumps the reply).

The low battery prompt (offset 157, `10 82`) is only in 5.0.35: its `A3947PromptVoiceVM.hasLowBatteryFun()` is true for firmware 03.81 to 03.99 and 04.81 and up (read from bytecode). PairFree gates it with `min_firmware` 04.81; firmware 03.81 to 03.99 gets the switch only if it exists: checked: the app's view model, its parsers and OpenSCQ30 were read and none says an A3947 with that firmware exists, so the gate starts at 04.81.

The five bytes at offset 32 are the charging case's firmware string, which the app reads only from a frame of at least 169 bytes with a firmware of 04.20 or newer (03.20 or newer when the hundreds digit is odd); on older firmware the reply is five bytes shorter and PairFree's fixed skip would misread it (inferred; no recording).

## The equalizer audit, the H30i and the fixed bands (2026-12-11)

**H30i (A3012, issue #337).** A user's recording of the Soundcore app (`data/soundcore/reports/A3012_01.24_recording.txt`) holds 43 equalizer writes: every one of the
21 presets and the custom curve at flat, raised, lowered and walked up and down. Each is `02 83` with a two-byte preset (`FE FE` for a custom curve), the ten-byte
curve and the ten-byte corrected curve, byte for byte what PairFree already built for the Q20i from `A3012CmdService.q6` (the Bass Booster goes out as `7E 7E`; the
preset curves are the Q11i's set: ten bands, the tenth at -12 dB; the correction is OpenSCQ30's, which bands 9 and 10 turn into 0 dB and -12 dB). `data/soundcore/test_vectors.json`
(`a3012_recording`) holds the writes, the state reply and the two switch writes (`0B 84` dual connections, `10 82` low battery prompt) and
`rebuildsTheH30isRecordedEqAndSwitchWrites` rebuilds them; the model's equalizer is now `checked: recording`. **The equalizer was not missing:** PairFree has offered it
since 0.18.1 (commit e3ef33e8, 2026-11-27, "equalizers for twelve more models"), but the H30i's `notes` still said "No equalizer is offered (its write is the model's own, not
compared)", written when the layout was added on 2026-11-15. The 2026-12-10 triage read that sentence, not the `eq` entry beside it, and opened the registry item
`soundcore-a3012-h30i-equalizer`. The page `docs/devices/soundcore.md` had the Equalizer column ticked ("Not tested") all along.

**The H30i's Home tab said "Reading the earbuds" for ever (issue #337, 0.24.2).** The state reply of the user's H30i is read whole (battery `07 00`, firmware `01.24`, a Signature curve, the colour and the two switches; `SoundcoreReportTest`
runs it through the Sound tab's report and gets the Signature preset), but its layout had no battery scale, so no battery was shown and the Home tab, which says "Reading the earbuds" while it has no battery to draw, never stopped. The app's
`A3012AnalysisService.e1` reads the level at byte 9 (clamped to 0 to 9 by `U`) and the charging flag after it; `A3012ProductModel` does not override `getMaxBatteryLevelForPercent` (default 10), so the scale is 10 from offset 1 and `07` is 80 %
(inferred: the app's `BatteryView` is stubbed in the restored code, checked: `A3012ProductModel`, `ProductModel`, `A3012MainActivity`, `A3012AnalysisService`). A test now fails for any layout that holds a battery level and no scale. The test found the same gap in the Space 2 (D1402) and the D1404, D1406 and D1407: each product class says `isSupportBatteryPercent` true and none overrides `getMaxBatteryLevelForPercent`, so they get the same scale of 10 from offset 1 (read: the four `D14xxProductModel` classes).

**The Sound tab's reading text with the 0.24.2 reply (issue #337, 2026-12-17).** The Sound tab shows `eq_reading` ("Reading the EQ from the earbuds…", `SoundScreen.kt:149-152`) only while `Equalizer`'s `known` is false; the exact words "Reading the earbuds" come from `R.string.reading`, used on the Home tab (`ConnectedScreen.kt:310`, the battery gap above) and the Controls tab (`ControlsScreen.kt:164`). With the reply in the user's 0.24.2 device report the whole chain reaches `known = true` (`H30iSoundTabTest`: connect, open the EQ before the reply, then the 55-byte reply gives `preset:Soundcore Signature` and eight 0.0 dB bands); it passes on main and on the v0.24.2 tag (`33bfd4af`), and the EQ-path files are unchanged since 0.24.2. So code and the report do not explain a Sound tab stuck on reading; what the user saw there (the reading text, or controls that did not change the sound) is settled only by a screenshot and a fresh device report: needs-report, checked: `H30iSoundTabTest`, `SoundcoreReportTest`, `EqOpener.kt`, `Equalizer.kt:290-305`, `SoundcoreEqualizer.kt:118-128`.

**Why the earlier sweeps missed it, and the check that now catches it.** The sweeps of 2026-11-27 (`soundcore-missing-eq`, the app's command table) compared PairFree's code with the
app's code, but nothing compared the model's *description* with the code: the sentence in `notes` and the registry text are free text no test read. Two checks replace that.
`tools/soundcore_app_eq.py` reads, for every model, the app's own state parser (the restored 5.0.35 `AnalysisService`, or the older `DeviceManager`) and records in
`data/soundcore/app_eq.json` whether it stores an equalizer (`setEqIndex`, `setCurEqValues`, `setCustomEqValues`, `setEqType`, `setEqCmdMode`): 80 of the 83 models do, and
the Sleep A30, Sleep Earbuds 4 and 4 Pro do not. `tools/test_soundcore_eq_audit.py` fails when a model the app gives an equalizer has none here (`eq`, `eq_normalized` or
`eq_row` in `devices.json`) without an `eq_blocked` line ("blocked: ...; checked: ..."), when a model PairFree gives one is not in that table (or says why), when the
app has none and PairFree offers one, and when a model's `notes` or this document say there is no equalizer for a model that has one. Run across all 83 models it found no
other miss: the 80 are the 70 with `eq`, the nine parametric ones and the Life NC's row, four of them (D1102, A3031, A300B, A3969) with no
parser of their own in the registry, read through the model they share one with (`NO_PARSER` in the tool; the D1302's registry entry has none either and the app screens are the D1303's). The Life NC's own sentence ("none is offered") was stale in the same way and is fixed.

**Frequency and Q (issue #276, Space 2 Pro D1406).** `CmmBtCmdService.j5`, the one writer every parametric (`c6()`) model's equalizer screen calls, builds a custom curve from the
user's eight gains and the constant frequencies 100, 200, 400, 800, 1600, 3200, 6400 and 12800 Hz at type 1 and Q 0.7 (`new FrequencyPoint(1, gain, fArr[i], 0.7f)`);
`m6`, which lays the points out, is reached only from there and from the HearID screens (`A3956HearIdPreferenceVM`, `A3875HearId5PreferenceVM`). The app has no control for a
frequency or a Q anywhere on these models' screens (`NormalizeSoundEffectsActivity`, `CustomEQActivity`, `D1406MainVM`). The user's tone test (a band moved from 100 to 30 Hz at Q 2:
a 100 Hz tone still moves by the gain, a 30 Hz tone does not) shows the Space 2 Pro's firmware applies the gains at its own fixed frequencies and ignores the ones in the write. So
PairFree 0.24.2 therefore stopped offering frequency and Q for all nine parametric models, which was too wide: only the Space 2 Pro was tested. **Corrected after issue #342:** a Liberty 5 Pro's owner
reported the frequency and Q working before 0.24.2 (not measured by a tone test), so `SoundcoreNormalizedBandEq.eqTuning` is back for the earbuds (Liberty 5 Pro and Pro Max, AeroClip 2 and 2 Pro, P42i,
Liberty Buds 2, Q31i) and for the Space 2 Pro Max, and stays off only for the Space 2 Pro (`FIXED_BANDS`, the one model the tone test covered; owner, 2026-12-17: the user's report that the control worked is taken for every other model). If a user reports that a model ignores the frequency, that model joins `FIXED_BANDS` one at a time, with the tone test as proof. The app never sends another frequency, so for the earbuds it is unknown, not shown, whether their firmware applies it. Every other Soundcore equalizer (`02 83`, `02 81`, `03 87` and the rest) writes
gains at the earbuds' own bands, with no frequency in the write at all, so none ever offered tuning. The presets of the parametric models keep their own frequencies and Qs: they are the
app's, sent as the app sends them.


## The 2026-12-12 audit: the A3951 family's cycle, the wearing tone and the fields no row read

- **A3951 family noise-control cycle (A3930, A3931, A3935, A3951).** The earlier pass looked for a cycle byte in the state; the app keeps it apart. `A3951DeviceManager.Q0` asks `06 02`, `b0` reads three bytes (1 when noise cancelling, transparency and normal are in the cycle), and `Q1` writes `06 82` with the same three bytes (`A3951ControllerSelectedVM.setAmbDetail`, the choice of the "custom_trans" button action). The state parsers `A1` (A3931, A3935), `C1` (A3951) and `z1` (A3930) stop before any cycle byte. PairFree asks for `06 02` with its other lists, keeps the answer beside the state (`SoundcoreState.withExtra`) and shows the cycle card as on the other models (two modes at least). Not tried on earbuds.
- **Wearing tone** (A3947, A3952, A3957, D1200): the state field OpenSCQ30 calls the wearing tone is written as the in-ear tone `01 8C` (`CmmBtCmdService.t0`; read in A3947PromptVoiceActivity and A3952VoicePromptActivity; the A3957 and D1200's own screens were not found, the field is OpenSCQ30's).
- **State fields no row read.** `tools/test_soundcore_feature_audit.py` lists every state field of `devices.json` that no Kotlin row names; the eight it found were worked through the same day (2026-12-12, from Soundcore 5.0.35's screens and writers; none was tried on earbuds):
  - **Wind noise detection** (the Sport X10, A3961): `01 A5` with 1 or 0 (`A3933DeviceManager.x1`, `A3961MoreVM`); the app greys it out in normal mode. The A3933, A3939, A3982, A3983, A3992 and A3993 parse the byte (`A3933DeviceManager`, byte 137) and have no screen for it (`A3933MoreActivity` has none), so PairFree skips it there.
  - **Auto play and pause** (the Space One A3035, the Liberty 4 NC A3947): the same `01 81` as the other models' wear detection (`CmmBtCmdService.B3`, `A3035WearDetectionVM`, `A3947MoreVM`), under its own title.
  - **Dolby Audio** (the Space One Pro, A3062): the app's 3D sound switch `02 86` (`A3062SoundDataProvider.create3DSoundItemModel`, `k4`/`O3`), titled Dolby Audio, not available with LDAC on (`a3062_dolby_ldac_exclusive`); PairFree greys it out then. The Liberty Buds (D1200) read the same effect byte after the hearing protection block (`D1200AnalysisService`) and show it as 3D sound.
  - **Colourful lights** (the V20i, A3876): the seven bytes are the switch, the brightness (1 to 10), the minutes before they turn off (1 to 120, `LightStayTimePickerView`), the mode (light on, breathing, flash, music follows) and the colour (red, green, blue); the writes are `0E 87`, `0E 82`, `0E 84`, `0E 86` and `0E 85` (`CmmBtCmdService.T4`, `o3`, `h1`, `r1`, `V3`). In music mode the app locks brightness and colour, so PairFree sends neither then. The colour is a text row (`#RRGGBB`); the app's colour wheel and its saved colours are phone-side.
  - **Immersive experience** (the P40i and P41i, A3955 and A3937): `12 81` with 0 off, 1 game mode, 2 movie mode (`HomeImmersiveItemBinder.r`, `CmmBtCmdService.Z`); the state byte after the auto power-off bytes holds the status in its high four bits and the last mode in its low four (`A3955AnalysisService`, `BytesUtil.H` and `L`). OpenSCQ30 calls the Liberty 5's (A3957) byte at the same place in its reply "immersive experience"; the app reads it as the spatial audio switch followed by the effect and the sound mode (`A3957AnalysisService`), so PairFree shows it as spatial audio (`10 81`, `D3DolbySoundHandler`, three bytes written back as held) and the A3957 has no game or movie immersive item (`A3957MainVM` never adds one).
  - **Press sensitivity**: the Liberty 5 offers softest, medium and firmest (`04 85` with 0, 1, 2; `A3957PressSensVM`) from firmware 3.88 where the hundreds are odd and 4.88 where they are even (`A3957VersionUtils.a`); the Liberty Buds (D1200) offer default and sensitive (0 and 1; `D1200MoreDataProvider`) on the same firmware ranges as the Liberty Buds 2.
  - **The Motion+'s auto power-off duration** (A3116): `01 83` with 1 for 5 minutes, 2 for 10, 3 for 30, 4 for 60 (`A3116BtDeviceManager.y0`, `A3116APActivity`).
  - **Personalised noise cancelling** (the P40i and P41i): the flag the earbuds keep after the ear canal test; `03 90` with 1 or 0 (`A3955AncViewModel.i`, `Cmm2BtDeviceManager.J6`). The test itself is not in these two models' app screens (no `V2`).


## The Motion+'s power off (A3116, 2026-12-21)

- `01 85` with no body turns the Motion+ off (OpenSCQ30 `a3116::packets::outbound::power_off()`, listed as the A3116's `a3116_power_off` module). PairFree shows it on the Device tab as the Power group's `sc_power_off` action, confirmed first, and only for a model whose layout has the `a3116_power_off` feature. The same command number is the Life NC's max volume (`01 85` with one byte, `A3201DeviceManager.A0`), on another model. Not tried on a Motion+ yet.


## LDAC on the Liberty 4 NC, the Space 2 Pro pair and the A3951 family (2026-12-15)

The Liberty 4 NC (A3947) showed no LDAC switch. Its entry skipped the three bytes after the touch tone, and its test said "the Liberty 4 NC has no LDAC". The app's code says otherwise, and an audit of every model whose app has an LDAC screen found three more gaps. Sources: Soundcore 3.3.0 and 5.0.35 (outside the repo), read on 2026-12-15.

- **Liberty 4 NC (A3947).** `A3947AnalysisService` reads, after the case battery, the colour, the leak compensation, the side tone, the media (game) mode, the touch tone, the wear detection, **LDAC** (`setLDAC(bArr[i] == 1)`), the two-devices flag (`setSupportTwoCnnSwitch`) and the 3D effect. In PairFree's layout (the body without the nine header bytes) LDAC is the second byte of the three PairFree skipped, body byte 146 of the 159-byte reply in `data/soundcore/reports/A3947_04.88.txt`: 0, LDAC off, as the user's earbuds had it (two devices on, byte 147). `A3947MoreActivity` has the "Sound quality" row (`llSoundMode`, always shown) that opens `A3952SoundQualityActivity`: default, 3D sound or LDAC. LDAC is written as `01 FF` with 1 or 0 (`Cmm2BtDeviceManager.h2`, `A3947CmdService`: `08 EE 00 00 00 01 FF`, the same command as the other models). With LDAC on the app switches game mode off and refuses to turn it on (`A3947MoreActivity`: `isLDAC()` unchecks the game mode switch), so the entry has `"ldac_excludes": ["game_mode"]`. The app uses the two-devices byte only for its LDAC dialog (it has no switch for it on this model), so the entry leaves that byte skipped, as the app's screens do. The 3D byte is the existing surround sound row. Changing LDAC makes the earbuds restart their connection, as on the Space A40. The earbuds advertise LDAC; the phone picks the codec, and no app can read which one plays.
- **Space 2 Pro and Pro Max (D1406, D1407).** `D1406AnalysisService` record 27, first byte: bit 0 touch lock, 1 game mode, **2 LDAC**, 3 two devices (`setLDAC(b11 & 4)`); `D1406MoreDataProvider` routes its `SoundModeModel` row to `A3956SoundQualityActivity`, the sound quality screen, which writes `CmmBtCmdService.q4`: on the models whose command service says `d6` that is `41 88 02 <on>` (section 14). The `tlv` list and the state gain `ldac` (`[27, 0, "bit", 2]`) between the wear detection and the two-devices bit.
- **Liberty 2 Pro+ and Liberty Air 2 Pro (A3930, A3951).** The A3951 manager does not keep LDAC in the state: after connecting the app asks `01 7F` (`A3951MainActivity`: `hasLDAC` is true for the A3930 on Android 8 and later and for the A3951 from firmware 4.00; `E0(10)` is the request) and `GET_LDAC_STATE` reads the first byte of the reply (`A3951DeviceManager`); `A3951MoreVM.initLdac` and `SoundQualityActivity` show the page, and `w1` writes `01 FF`. The entries have `ldac_read`: PairFree asks `01 7F` once, keeps the byte as the state's `ldac` field (as the noise cycle of the same family) and shows the switch only when the earbuds have answered, so earbuds without LDAC (firmware before 4.00 on the A3951) show nothing. Not tried on earbuds.
- **The audit.** Analysis services that call `setLDAC` without a screen for it (A3955, A3958, A3968, A3994, A6611, D1105, D1301 to D1303, D1404, the speakers) only use the byte to grey out game mode or to tell the dual-device screen: `isLDAC` appears in no activity of theirs apart from that. `tools/test_soundcore_feature_audit.py` lists the models whose app has an LDAC screen (`APP_OFFERS_LDAC`) and fails when one reads no LDAC.

- **Liberty 5 Pro and Pro Max: the tap and hold action and the touch sensitivity (issue #342, 2026-12-17).** The customizable list of `A3956DataSource.k` is, for every press but the single one: ask or answer (11), the voice assistant (5), translate (10), **ambient sound** (`btnAnc`, `custom_trans`, `DeviceInfoUtil.t` gives 4, label `a3951_ambient_sound_title`), and for the triple press the recording where the product supports it, then none (15), after volume down, up, next, previous and play or pause. A long press stored as 4 showed as "code x04" because PairFree's list for these models (copied from OpenSCQ30) held 8 ("noise cancelling") and no 4; it now holds both, 4 named like the Soundcore models'. The Liberty 5 Pro's owner confirmed that 4 cycles the ambient modes. The touch sensitivity is record 58 of the state (`A3956AnalysisService`: `setPressSensitivityValue`, 255 meaning the earbuds have none); `A3956DataSource.g` offers the screen only when it is not 255, with High (2), Medium (1) and Low (0) (`A3956MoreDataProvider.getPressSensDataList`), set with `04 85` and one byte (`CmmBtCmdService.H`).

## Checked against the app's parsers (2026-12-22)

The equalizer writes and the state layouts of the models OpenSCQ30's tests had checked were compared with the app's own code (5.0.35: `CmmBtCmdService.j5` and the models' `CmdService` and `AnalysisService`); `docs/UPSTREAM.md` lists the differences. What changed:

- **The HearID age byte.** The write of the Liberty 4 NC, Liberty 4 and P40i family (`t6`/`p6`), the Space 2 Pro pair, the AeroFit Pro and D1202 (`n6`/`l6`), the Space One and the A3040 puts gender 0, the age range (the HearID status byte the earbuds report) and the switch 0 after the curve; with no HearID data (the status byte FF or FE, FD on the newer models) it sends FF FF. OpenSCQ30 sends zeros, or 0 and 1 on the A3040.
- **The A3040** sends the plain `02 83` (preset, curve, corrected curve) unless the earbuds hold custom HearID values (`A3040CmdService.j5`).
- **The AeroFit 2 Pro (A3875)** shows its volume balance (`10 8C`, the byte minus 100, -6 to 6) and its spatial audio switch (`10 81`: switch, effect mode, sound mode). Its two spatial modes are a choice row too: music is sound mode 0 and movie 2 (`A3875SoundEffectsDataProvider.getSpatialV2ModelList`, the app's strings `a3953_spatial_audio_mode_music` and `a3953_spatial_audio_mode_movie`); the write keeps the stored effect mode (`CmmBtCmdService.i5`).
- **The fit test** (`09 01`, no body, the sound plays on the earbuds) is offered on the nine more models whose 5.0.35 screens have a fit test provider: A3937, A3954, A3955, A3957, A3958, A3968, D1202, D1202C and D1205.
- **The older stacks** (`soundcore/spp`: `A3951DeviceManager`, `A3933DeviceManager`, `A3909DeviceManager`, `A3201DeviceManager`, `A3116BtDeviceManager`) read the same offsets as the layouts, model by model. Found and built: the A3982, A3983, A3992 and A3993 byte 137 is the two-device switch (its screen is `A3933DualDeviceCommandHandler`: `0B 01`, `0B 81` to `0B 85`); the Liberty Air 2 (A3910) byte 49 is automatic ear detection (`01 81`, shown only where the byte is 0 or 1); the Sleep A10's byte 80 is its voice prompt (`01 83`); the Q20i's byte 50 is a two-device switch. Found and open in the registry (`soundcore-a3933-firmware-button-variants`, `soundcore-a3004-more-settings`): the Life P3's enable bytes at 137 to 140 above firmware 700, the Sport X10's single presses, and the Q20i's auto power off and touch block.
- Bytes the app reads and has no row here yet (open; `data/completeness.json`, `soundcore-openscq30-layouts-vs-app`): on the D1202 the dual-device audio focus, hearing-loss overlay, touch lock, music rush, audio wake-up, AI chat language, MFi and earphone-in-case; on the A3875 touch tone, forms, music auto, AI chat language, MFi, smart ANC and connected device count. checked: the D1202's and A3875's More screens (`D1202MoreDataProvider`, `A3875MoreDataProvider`) offer none of them.
