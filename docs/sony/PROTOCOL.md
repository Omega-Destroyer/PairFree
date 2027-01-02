# Sony protocol

How PairFree talks to Sony earbuds and headphones. Everything here comes from Sony's own app,
Sony | Sound Connect (`com.sony.songpal.mdr`) 13.3.0, read on 2026-10-14 outside the repo; none
of its code is in it. Its protocol package keeps Sony's names (`tandemfamily`, "MDR"), which
this document uses. Where [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge)
(AGPL-3.0, facts only, commit `53e478e`) agrees, it is said: its Sony support has been used with
real headphones, so it confirms what the app's code says. Nothing here has been tried with
PairFree on real earbuds yet; a device report from any model helps
([device page](../devices/sony.md)).

The data is in `data/sony/`: `commands.json` (the four command tables), `functions.json` (what
the earbuds list they have), `devices.json` (the models PairFree recognises by name),
`eq_presets.json` (the EQ presets) and `test_vectors.json`.

## 1. Two table sets

Sony's app speaks one of two table sets, chosen by the RFCOMM service it opens:

| Set | Service | Sony's package |
|---|---|---|
| 1 | `96CC203E-5068-46ad-B32D-E316F5E069BA` | `message.mdr.v1` |
| 2 | `956C7B26-D49A-4BA8-B03F-B17D393CB6E2` | `message.mdr.v2` |

It tries set 2's service first, then set 1's. PairFree opens set 2's where the phone lists it
for the device, else set 1's; where the phone lists neither, the model's table set from
`devices.json`, else set 2. Gadgetbridge picks the service the same way.

Each set has two tables. Table 1 holds nearly everything; table 2 holds the voice guidance,
peripherals and, in set 2, more. The two sets number some commands alike (connect, noise
control, EQ, audio and system) and others differently (the battery is `10` in set 1 and `22` in
set 2). `commands.json` has every command of all four tables.

The earbuds' first reply also says the set (section 3): Sony's app reads it as 4 bytes in set 1
and 8 in set 2, and Gadgetbridge picks its protocol by that length. PairFree follows the reply.

## 2. Frames and acknowledgements

A frame is:

```
3E  data type  sequence  length (4 bytes, big-endian)  payload  checksum  3C
```

- **Data type:** `0C` for table 1's messages, `0E` for table 2's, `01` for an acknowledgement
  (Sony's `DataType`: DATA_MDR, DATA_MDR_NO2, ACK).
- **Checksum:** the low byte of the sum of every byte from the data type to the payload's end.
- **Escaping:** between `3E` and `3C`, the bytes `3C`, `3D` and `3E` are sent as `3D` followed
  by the byte with bit 4 cleared: `3D 2C`, `3D 2D`, `3D 2E`. A receiver puts bit 4 back.
- **Payload:** the command first, then its parameters. Most commands take a type next, which
  says which of several things the command is about (Sony's "inquired type").

Every message of type `0C` or `0E` is acknowledged at once with an empty frame of type `01`
whose sequence number is the other one: 1 for a message sent with 0, 0 for one sent with 1.
Sony's app holds both acknowledgements as constants (`test_vectors.json`):
`3E 01 01 00 00 00 00 02 3C` and `3E 01 00 00 00 00 00 01 3C`.

A sender keeps one message in flight. It sends it with its current sequence number, waits for
the acknowledgement, and takes the number the acknowledgement carries for the next message.
Sony's app waits 750 ms and sends the same frame again, at most 10 times; PairFree does the
same. A message received with the same number as the one before is a resend: it is
acknowledged again but not handled twice.

## 3. Connecting

PairFree sends, in order, waiting for each acknowledgement:

1. `00 00`, the protocol request. Set 1 answers `01 00` and a 2-byte version; set 2 answers
   `01 00`, a 4-byte version and two enable/disable bytes. Gadgetbridge's notes give real
   replies (`test_vectors.json`), such as `01 00 40 10` from the WH-1000XM3 and
   `01 00 03 00 00 00 00 00` from the WH-1000XM5.
2. `04 01` and `04 02`, the model name and the firmware version. Each answer is `05`, the
   type, a length and that many bytes of UTF-8 text. PairFree shows them as `model_version`.
3. `06 00`, the support functions. The answer is `07 00`, a count, then the functions: one byte
   each in set 1, two in set 2 (the function and its version). `functions.json` names them.
   Set 2 sends `06 00` on table 2 as well, for the functions of its second table (voice guidance
   among them), and answers the same way there.

Then PairFree reads each function it offers (the sections below), and the earbuds send each
change as a notification (`..NTFY..`), whether PairFree, a button or Sony's app made it. The
battery is read again every 30 s.

Sony's app also asks each function's capability; PairFree asks the EQ's (section 6), and those
of automatic power-off and the keys (section 7), whose choices it offers.

## 4. Battery

| | Set 1 | Set 2 |
|---|---|---|
| Ask | `10 type` | `22 type` |
| Reply, notification | `11`, `13` | `23`, `25` |
| One battery | type `00` (function `11`) | `00` (`20`), or `08` with thresholds (`28`) |
| Left and right | `01` (`15`) | `01` (`21`), or `09` (`29`) |
| Case | `02` (`18`) | `02` (`22`), or `0A` (`2A`) |

The reply is the type, then the level (0 to 100) and the charging state for one battery, or
the left's level and charging state, then the right's. Set 2's threshold types add two bytes.
Gadgetbridge reads the left first and leaves out an earbud whose level is 0, which is how a
missing earbud shows; PairFree does the same.

## 5. Noise control (NCASM)

Read with `66 type`; the reply is `67`, a notification `69`, and a change is `68` with the same
layout. The type depends on the function the earbuds list:

| Set | Function | Type | Layout after the type |
|---|---|---|---|
| 1 | `62` NC and ambient sound | `02` | effect, NC setting type, NC value, ambient setting type, voice, level |
| 1 | `61` NC | `01` | NC setting type, NC on (1) or off (0) |
| 1 | `63` ambient sound | `03` | effect, ambient setting type, voice, level |
| 2 | `68` | `15` | changed, on, mode, NC value, voice, level |
| 2 | `6A` | `16` | as `15`; the NC value is dual (2) or single (1) |
| 2 | `6B` | `17` | changed, on, mode, voice, level |
| 2 | `6C` | `18` | as `17`; the mode can also be NcSS (2) |
| 2 | `6D` | `19` | as `17`, then noise adaptation on and its sensitivity |
| 2 | `64` | `13` | changed, on, NC on, voice, level |
| 2 | `67` ambient sound | `22` | changed, on, voice, level |

- **Set 1's effect:** 0 off, 1 on in a reply. A change writes `11` for on, Sony's "adjustment
  complete" (`10` is "adjusting"), as Gadgetbridge does.
- **Set 1's NC setting type:** 0 on/off, where the NC value 1 is noise cancelling and 0 ambient
  sound; or 2 dual/single/off, where 2 is noise cancelling, 1 the single setting (wind noise
  reduction in Sony's app, as Gadgetbridge names it) and 0 ambient sound. Gadgetbridge reads
  both alike.
- **Set 2:** "changed" is 0 while a slider moves and 1 once it settles; PairFree writes 1. The
  mode is 0 noise cancelling, 1 ambient sound. On and off are 1 and 0.
- **Voice** is 1 for focus on voice; **level** is the ambient sound level. Gadgetbridge reads
  levels 0 to 20, and PairFree offers that range.

PairFree writes a change in the layout of the earbuds' own last reply, with only the changed
bytes different. Set 2's `17` is 7 bytes in Sony's app, but Gadgetbridge reads it with 8 from
the WF-1000XM4, laid out like `15`, so PairFree goes by the length. When it turns noise
cancelling on in a layout with an NC value, it writes dual (2) where the value was 0, as
Gadgetbridge does.

Not read: set 2's types `01`, `11`, `12`, `14`, `21` and `30`, whose on/off bytes PairFree does
not know how to show. Earbuds with those get no noise control yet.

On the Home tab, earbuds with both modes get the three-way choice; those with one get a switch.

## 6. Equalizer (EQEBB)

The function `51` (set 1) or `50` (set 2) is an equalizer with presets and a curve of the
user's own; `53` (set 1) or `52` (set 2) one with presets only. PairFree reads it with type `01`
or `03` in set 1, `00` or `02` in set 2, with three requests:

- **`50 type`, the capability:** `51 type`, the number of values, the number of steps, the
  number of presets, then each preset as its id, a name length and the name (often empty).
  Sony's app reads the second byte as the band count and the third as the level steps.
- **`5A type`, the band information:** `5B type`, a count, then each value's kind and a
  2-byte number: `01` Hz, `02` kHz, `10` special, where the number 1 is Clear Bass.
- **`56 type`, the setting:** `57 type`, the preset, a count and the values; `59` is the
  notification.

Values run from 0 to steps - 1, flat in the middle (Sony's app: value - (steps - 1) / 2).
Gadgetbridge reads 21 steps, -10 to +10. Without band information, Sony's app draws six values
as Clear Bass and 400 Hz, 1, 2.5, 6.3 and 16 kHz, and ten as 31 Hz to 16 kHz; PairFree too.

A change is `58 type preset count values`:
- **A preset:** its id and no values (count 0), as Sony's app sends it.
- **The user's curve:** every value, Clear Bass included. Set 1 names no preset (`FF`) with it,
  as Sony's app does; set 2 names Custom (`A0`), as Gadgetbridge does.

The presets' ids are in `eq_presets.json`: `00` Off, `10` to `17` Bright to Speech, `A0`
Custom, `A1` to `A5` the user settings, and others. PairFree offers the presets the earbuds
list, except Custom and the user settings, which stand for the user's own curve. The earbuds
do not report a preset's curve, so none is drawn. Clear Bass is a setting of its own.

The earbuds send every change of the equalizer as a notification (`EQEBB_NTFY_PARAM`), whoever made it,
and Sony's app updates its equalizer on each one (13.3.0, its EQ state holder, read 2026-11-11). PairFree's
Sound tab does the same while it is open (`SonyDriver.followsEqReports`); a report within 2 s of PairFree's
own write is left out, as for every brand that reports its EQ.

**The six equalizer variants (read 2026-11-12 from Sony's app 13.3.0: `EqEbbInquiredType`, `DeviceCapabilityTableset2Builder`, the `jn0` message classes).** Which one the earbuds have follows from the function they list; the type is the one the app asks with:

| Function (set 2) | Type | What PairFree does |
|---|---|---|
| `50` PRESET_EQ | `00` | read and written (customizable: presets and the user's curve) |
| `52` PRESET_EQ_NON_CUSTOMIZABLE | `02` | presets only |
| `57` PRESET_EQ_AND_ERRORCODE | `04` | as `00`, no capability request (a WF-1000XM6 recording, issue #33); the status carries an error code (calling, demo mode, listening mode) |
| `53` PRESET_EQ_AND_ULT_MODE | `03` | as `00` with the ULT mode beside the preset: capability `51 03 bands steps ultSteps count presets`, param `57/59 03 preset ult count values`, set `58 03 preset ult count values`; the ULT mode (off, ULT 1, ULT 2) is a Sound row. **From the app's parsers only, no earbuds or recording** |
| `55` CUSTOM_EQ | `31` | read and written as an equalizer with no preset (the ULT FIELD speakers list it): capability `51 31 bands steps`, setting `57/59 31 count steps`, set `58 31 count steps`; from the app's parsers only |
| `54` SOUND_EFFECT | `30` | a Sound row: off, ULT, ULT 1, ULT 2, custom, flat or live, of those the capability lists (`51 30 count effects... exclusive-count ids...`); setting `57/59 30 effect`, set `58 30 effect`. From the app's parsers only |
| `58` ULT_SOUND_EFFECT_ASSIGN | `40` | Controls rows: which effects the ULT button cycles through, each enabled (0) or disabled (1), within the capability's least and most (`51 40 min max`); setting `57/59 40 count (effect status)...`, set `58 40` with the same list. From the app's parsers only |
| `51` EBB (set 2), `52` EBB (set 1) | `01` (set 2), `02` (set 1) | a Sound row, the extra bass level: capability `51 type min max` and setting `57/59 type level`, signed bytes; set `58 type level`. From the app's parsers only |
| `56` TURN_KEY_EQ | `32` | **not built, blocked on data: the app sends the earbuds a block of bytes it takes from a base64 string (`jn0.a1.i`, called from `x50.b`), and the earbuds answer with a result (success, not supported, judgement failed) in a notification. The string is a creator-tuned equalizer the app adds ("Add special equalizer tuned by creators"); its source is Sony's creator content, not the earbuds, so PairFree has nothing to send. Checked: `jn0.a1`/`p`, `x50.b`, `V2TurnKeyEqManagementRepository` (it keeps the deletable presets and the limit status), `MdrRemoteBaseActivity.T3`.** |
| `59` CUSTOMIZABLE_SOUND_EFFECT | `33` to `36` | **not built: the capability (`51 33 bands steps count effects...`) and the setting (`57/59 33 effect exclusive-count ids... custom-count (length steps...)...`) are read, but the set's layout and what the reset (`34`), custom (`35`) and external update (`36`) types send is not clear from the parsers; needs a recording.** |

The equalizer's gain unit (2026-11-12): Sony's app shows the steps, not decibels. Its slider panel (`EqSliderPanelView`) labels the top as `+n`, the middle `0` and the bottom `-n` with n = (steps - 1) / 2, with no unit, and its 10-band constants (`EqBandSteps10band`) add 6 to each band's step, so the 10-band flat value is 6 and its steps run 0 to 12. The earbuds give the step count in the capability (the XM6's was never recorded). PairFree labels one step as 1 dB, as Gadgetbridge does; **the app never says a step is a decibel**, so the label is an assumption. PairFree 0.11.2 asks type 4's capability so the earbuds' own step count and preset names replace the 13-step default.

A model that lists only the unread ones shows no equalizer; the Sound tab says why and its device report lists the functions.

## 7. Other settings

| Setting | Set 1 | Set 2 |
|---|---|---|
| DSEE upscaling | function `E2`; `E6 02`, reply `E7 02 00 value`, change `E8 02 00 value`; 1 auto, 0 off | function `E2`; `E6 01`, reply `E7 01 value`, change `E8 01 value`; 1 auto, 0 off |
| Pause when taken off | function `F3`; `F6 03`, reply `F7 03 00 value`, change `F8 03 00 value`; 1 on | function `F1`; `F6 01`, reply `F7 01 value`, change `F8 01 value`; **0 on**, 1 off |
| Speak-to-chat | function `F5`; `F6 05`, reply `F7 05 00 value` (setting type on or off; `01` also taken), change `F8 05 01 value`, notice `F9 05 01 value` (`02` is the preview); 1 on | function `FC` (type `0C`) or `F2` (type `02`); reply `F7 type mode preview`, change the same; **0 on**, 1 off |
| Voice guidance | function `39`; table 2: `46 01 01`, reply `47 01 01 value`, change `48 01 01 value`; 1 on | table 2 functions `40` to `45`; table 2: `46 type`, reply `47 type value` (types 1 and 2 add the language), change `48 type value`, and type 2 sends the language back; **0 on** |
| Connection mode | function `E1`; `E6 01`, reply `E7 01 00 value`, change `E8 01 00 value`; 0 sound quality, 1 stable connection | function `E1` (type `00`) or `E3` (type `02`, which Sony's app uses with the LDAC status); `E6 type`, reply `E7 type value`, change `E8 type value`; 0 sound quality, 1 stable, 2 low latency on some |
| Automatic power-off | function `F4`; capability `F0 04`, reply `F1 04 count ids`; `F6 04`, reply `F7 04 01 active time`, change `F8 04 01 active time` | function `24` (POWER type `04`) or `25` (type `05`, with when taken off); capability `20 type`, reply `21 type count ids`; `26 type`, reply `27 type active time`, change `28 type active time` |
| Keys | function `F6`; capability `F0 06`; `F6 06`, reply `F7 06 count presets`, change `F8 06 count presets` | function `F3` (type `03`) or `FE` (type `0E`); capability `F0 type`; `F6 type`, reply `F7 type count presets`, change the same with `F8` |

In set 2 on is 0 and off is 1 for these switches (Sony's `OnOffSettingValue` and
`ProtocolOnOff`), which Gadgetbridge marks as reversed. The speak-to-chat change keeps the
preview byte as the earbuds last reported it.

Set 2's voice guidance has a type per function of table 2: `40` type 0, `41` and `42` type 1,
`44` type 2, `45` type 3 (Sony's `VoiceGuidanceInquiredType`). Types 1 and 2 reply with the
language after the switch; only type 2 sends it back in a change (Sony's app). `42` and `43` add a
volume, which PairFree does not offer. Gadgetbridge writes type 1 the same way.

**Automatic power-off.** The ids are times (0 five minutes, 4 fifteen, 1 thirty, 2 sixty, 3 180),
`10` when taken off and `11` never; set 1 has no fifteen minutes. The capability lists the ids the
model offers. The setting holds the active id and a time: a time is sent as both, and when taken
off or never keeps the time the earbuds last gave, as Sony's app does (Gadgetbridge writes never as
`11 00`).

**Keys.** The capability lists each key (0 left, 1 right, 2 custom, 3 C, 4 and 5 the NC/AMB
button), whether it is a touch sensor or a button, its default and the presets it can take, each
with the actions it then has: set 1 a count and action and function pairs; set 2 a count of pairs,
a count of actions with functions to switch between, the pairs, then each of those as action,
function, count and functions. Type `0E` has one more byte before the keys. The setting holds one
preset per key, in the capability's order. Presets: `00` noise control, `10` volume, `20` playback,
`21` track, `22` playback without the assistant, `30` the phone's voice assistant, `31` Google
Assistant, `32` Alexa, `36` Quick Access, `45` noise control and mic, `47` noise control and
listening mode, `FF` nothing (and more in Sony's `Preset`). PairFree offers those that need nothing
set up elsewhere; Gadgetbridge writes `FF`, `00`, `20` and `10` the same way.

### 7.1 More of set 2's settings (2026-11-03 audit)

Read from Sony's app, each shown only where the earbuds list its function:

- **Switches** (a type byte, then 0 on or 1 off, in the feature's `GET_PARAM` / `SET_PARAM` / `RET_PARAM` /
  `NTFY_PARAM`): power saving (power, type 6, function `POWER_SAVING_MODE_ON_OFF`), sound leakage reduction
  (audio 7), voice content mode (audio 6), cinema upmix (audio 4), adaptive volume (system 10, `AUTO_VOLUME`),
  and on table 2's voice guidance messages battery level voice (48), power on and off sound (49) and the ULT
  beep (50).
- **Background music effect** (audio 3): on or off, then the room size (0 small, 1 middle, 2 large).
- **Voice guidance volume** (table 2's voice guidance, type 32, or 33 for the five-step models): a signed byte
  from -2 to 2; a write adds 0 so the earbuds play a sample, as Sony's app's feedback sound does.
- **General settings** (`D0` to `D9` in both sets, types `D1` to `D4`): the earbuds describe each (asked in
  English, `DisplayLanguage` 1): set 1 the title's format, length and text, the summary, then the setting
  type (1 a switch); set 2 the setting type (0 a switch) first. A title is one of Sony's names
  (`MULTIPOINT_SETTING`, `TOUCH_PANEL_SETTING`, `SIDETONE_SETTING`, `TWS_ONE_SIDE_USE_NCASM_SETTING`,
  `TAP_SENSITIVITY_SETTING` and others, `GsTitleTitle`) or text of the earbuds' own. A value is the type, the
  setting type, then on (set 1: 1, set 2: 0). Multipoint goes on the shared two devices switch.
- **Noise cancelling optimizer** (`OPT_*`, `80` to `89` in both sets): `OPT_SET_STATUS` with the type (set 1:
  1; set 2: 0, 1 or 2 by which optimizer function the earbuds list), 0 (enabled), then 1 start or 0 cancel; the
  status notification says idle (0) or measuring.
- **Power off**: set 1 `COMMON_SET_POWER_OFF` 00 01, set 2 `POWER_SET_STATUS` 03 01, where the earbuds list
  power off; offered behind a confirmation (owner, 2026-11-03).

### 7.2 Gap audit 2026-11-13 (read from Sony | Sound Connect 13.3.0)

Built as switches (type byte, then on 0 or off 1; `S2_SWITCHES`): standby when idle and caring charge's switch (table 2 power types 0 and 1), the
auto volume optimizer and the limited auto volume (table 2 system types 3 and 4), caring charge (table 1 power type 12), stamina (14), the touch panel
backlight's automatic turn-off (15) and auto play (SAR/auto play type 1). The maximum volume limit is a step 0 to 4 (table 2 safe listening type 5,
`SAFE_LISTENING_SET_PARAM`), shown as 1 to 5; the app's own status byte for it is read-only there (no set-status class in `to0`).

Not built, with what was checked:
- Adaptive Sound Control (`AUTO_NCASM`, `ADAPTIVE_CONTROL_WITH_PARAMETER_NOTIFICATION`): the phone works out places and activity and sends `SENSE_SET_PARAM`
  with a list of applicable functions per context; the app's own builder (`ao0.p`) refuses an empty list. It needs location and activity-recognition
  permissions the owner has not allowed. Checked: `ao0` (sense classes), the `adaptivesoundcontrol` package.
- Safe listening and the safe volume control's WHO level: a listening-volume log the phone stores and shows (`SlState`, `SlDevice`, `SafeListening*` types);
  no setting to offer without that store. Checked: `to0`, `so0`, `ro0`, `uo0`, `w40.a`, `wt.k`, `v40.b`.
- Battery safe mode (type 11): built as a switch. A read answers the switch and whether its effect is active; a write is the switch then an effect control, which PairFree
  sends as 0 (leave the effect as it is; 1 turns the effect off). What the mode limits is not stated in the app's code, so the explainer says only that it spares the battery.

Also built on 2026-11-13: set 2's simpler noise control layouts (types `01`, `11`, `12`, `14` and `21`, read from `un0.n`, `o`, `k`, `l`, `d`: the effect byte, then the NC
byte or NC value, ambient voice, and an ambient on/off or level; `SonyNoise`), vibration (set 1: system type 1, setting type 0, then 1 or 0; set 2: system type 0, on 0), set 1's power
saving (type 2), the surround upmix (audio type 10: none, cinema, game, music; Sony's "listening option") and the left and right balance correction (EQEBB type `0x50`).

LE Audio (owner, 2026-11-13: build it, the drop is expected): the switch is table 1's LEA type 12 (`LEA_SET_PARAM`: on 0 or off 1, then 0 when the connection method changes, which is
how the app turns it on, or 1 for the setting alone, which is how it turns it off; read with `LEA_GET_PARAM`), and the connection mode is table 2's LEA type 2 (high reliability 0, low
latency 1, low latency with the EQ restricted 2). The earbuds then ask to confirm the reconnection with `ALERT_NTFY_PARAM` (type 0, a fixed message, or type 6, a flexible one, each
with an action type: 0 confirmation only, 1 or 2 an answer wanted); the app's dialog answers with `ALERT_SET_PARAM` (the type, the message, 1 positive or 0 negative). PairFree answers
positive, once, only after a change of its own. The channel drops and PairFree's reconnect takes over.

**Sony is finished as far as the sources go:** every function id in `data/unused_ids.json` is used or carries a "blocked: reason; checked: what" line (speaker-only features, head
tracking and its calibration, assistant setup, device lists, LE Audio mode switching, server-held sound curves, read-only status).

### 7.3 Codec in use (2026-11-28)

Headphones that list `CODEC_INDICATOR` (set 1 function 19, set 2 function 18) report the codec they are decoding, which PairFree shows read only
on the Device tab. Read from Sony | Sound Connect 13.3.0's message classes:

- Set 1: `COMMON_GET_AUDIO_CODEC` `18 00`; the reply `19 00 codec` and the notification `1B 00 codec`.
- Set 2: the common status of type 2 (`AUDIO_CODEC`): `12 02`; the reply `13 02 codec` and the notification `15 02 codec`.
- `codec`: 0 not settled, `01` SBC, `02` AAC, `10` LDAC, `20` aptX, `21` aptX HD, `30` LC3 (set 2 only), `FF` other.

Not tried on real headphones.

## 8. Never sent

Firmware update (`UPDT_*`), the test command and the logs are marked `never_send` in
`commands.json`, and PairFree's Sony session refuses them. Nor does PairFree send a reset. Power off goes
only from the action the user confirms.

## 9. Open questions

- Everything here, on real earbuds: no Sony model has been tried with PairFree.
- The ambient level's real range per model; Sony's app reads it from each type's capability.
- Set 2's noise control types PairFree does not read (section 5).
- Multipoint, and the voice guidance volume.
- Whether every model takes a key, power-off or connection change as Sony's app writes it: no
  recording of the app confirms them yet.
- Speakers (future work, as for Bose: owner, 2026-10-30). `devices.json` names no Sony speaker, but
  PairFree finds one by its RFCOMM service and reads it as it would headphones. A user's ULT FIELD 5
  (firmware 5600) and ULT FIELD 3 (4100) (`data/sony/reports/`, GitHub issues #14 and #15, PairFree
  0.3.0) answered on table set 2 with one battery (`23 00 5A 03`: 90 %) and the connection mode
  (`E7 00 00`), and listed the speaker functions PairFree does not read: sound effect (`54`), custom EQ
  (`55`), sound field optimisation (`83`), stamina (`2E`), caring charge (`2C`), Bluetooth standby
  (`2D`) and the playback controller (`A1`, `A4`). Power off (`23`) and the MTK firmware update (`36`)
  are listed too and stay never sent. Adding speakers would mean a `speaker` kind in `devices.json`,
  the ULT FIELD and SRS names Sony's app lists, and those functions' layouts from Sony's app.

## WF-1000XM6 recording (issue #33, 2026-11-11)

A user's recording of Sony's app with a WF-1000XM6 (firmware 2.0.5, Android 17, PairFree 0.7.2's recorder) shows the earbuds on table set 2 (service 956C7B26) with 53 functions listed, including the 10-band EQ (functions 56 and 57, `eqebb` messages: command 58 set, 59 notify, 5A extended info, whose reply lists the ten bands from 31 Hz to 16 kHz as `0A 01 00 1F ...`), LE Audio (40, 42, 66 with a 16-byte value), head gestures (ff), smart talking mode (fc), SAR and head tracker (b0, b6, b7) and safe listening (table 2, 56 to 59). **Difference to check:** Sony's app wrote its custom EQ as preset `A1` (User setting 1: `58 04 A1 0A` and ten bytes, 6 being 0 dB, one step per dB), selecting `A1`/`A2` with a zero band count to switch user slots. PairFree (0.11.1) now writes into the user setting the earbuds hold and keeps `A0` (Custom, as Gadgetbridge does) otherwise. PairFree 0.11.1 showed the WF-1000XM6 no equalizer (issue #33): it lists function 57, PRESET_EQ_AND_ERRORCODE (EQEBB type 4), which PairFree did not know. From 0.11.2 type 4 is read like the plain preset EQ (status, extended info and param; no capability request, which Sony's app does not send for it), ten values flat at 6 (13 steps, assumed +-6 dB from the flat value in the recording), the presets taken as the earbuds' user settings only. Not tried on a real XM6. The recording's table 2 peripheral parameter reply (`2.37`) held other devices' Bluetooth addresses and names as text; the recorder now leaves those messages out (table 2, commands 34 to 3D).

## LE Audio: Sony's GATT service (read 2026-12-03, issue #128)

Read in Sound Connect 13.3.0 (`LeAudioConnectReceiver`, `connection.q0.e0`, `y0.i`, `pm0.b`, `mm0.a`, `ph.m`, `ph.w`): while the phone's LE Audio profile has the earbuds connected, the app does not open the serial channel. It opens a Bluetooth LE GATT connection to the same bonded address and Sony's own GATT service `5b833e20-6bc7-4802-8e9a-723ceca4bd8f` (`TANDEM_V2_HPC_SERVICE`), table set 2 only, with the same frames as over serial (3E ... 3C, escaping, checksum, sequence and ACK numbers; no wrapper). The earbuds' notifications on `5b833c61-...` are a byte stream fed to the one parser; the app writes to `5b833c60-...` without a response, in chunks of the length read once from `5b833c91-...` (two bytes, big-endian; 17 until read), one write in flight at a time. Order: connectGatt (LE, no auto connect), 1 s later `requestMtu(517)`, the MTU answer starts service discovery, the service must be there, read the length, enable the notification on `...3c61` (CCCD `0001`), then the usual protocol-info and capability handshake. Three tries 2 s apart. The serial channel is used when A2DP has the earbuds, and as the app's fallback when the earbuds' LE Audio is not connected. PairFree (`SonySpec.open`, `GattSpec` with `writeNoResponse`, `lengthCharacteristic`, `mtuDelayMs`) takes the GATT route on the same condition (`Transport.leAudioConnected`: the LE Audio proxy lists the earbuds) and falls back to the serial channel when the three tries fail (its own addition). No user has tried this route yet; what the earbuds answer on it needs a connection report from a build with it. The report in issue #128 lists no `5b83...` service, but Android merges that list from SDP and earlier discovery, so it does not show the GATT database (checked: Sound Connect itself fails the link with "target service not found" if the service is missing, which a connection report from this build would show as a "gatt: N services" line followed by the failure). The Xperia-only path (the system property `vendor.somc.qti_lea.support`, then GATT even with A2DP) is left out: blocked: it reads a hidden system property on one maker's phones; checked: `QualcommLEAudioConnectionChecker` and `l1.a`, which show no other condition, and PairFree has no such phone to test on.

What the earbuds say about the connection (table 1, set 2): `LEA_NTFY_PARAM` (`49 0E <type> <address as 17 ASCII characters>`, type 0 serial, 1 GATT) tells the app which route to reconnect over, and `COMMON_NTFY_PARAM` `19 0A` (`DISCONNECT_TANDEM_GATT_REQUEST`) asks it to drop the GATT link. Both are read from 0.23.1 (`SonySession.reconnectRoute` and `dropRequested`): a route of 0 keeps the next open on the serial channel, and the drop request closes the channel, which `SonySpec.open` opens again after 5 s (a wait PairFree chose). A WF-1000XM5 on firmware 6.1.0 (Galaxy S24 Ultra, Android 15, PairFree 0.23.1, issue #128, `data/sony/reports/WF-1000XM5_6.1.0_le-audio.txt`) ran the GATT route and answered every property PairFree reads: the first Sony earbuds confirmed on it. With LE Audio on, the earbuds list functions 47 to 4b (`..._CANT_BE_USED_WITH_LEA_CONNECTION`: device management, 360 Reality Audio, auto play, GATT connectable, sound optimisation) which the Classic Audio report of the same model does not, and no function 19. The phone then holds two bonds for the one earbud pair (a classic and an LE address, both named WF-1000XM5 on that Samsung); the connect list shows both, and only the classic one opens in Classic Audio mode (registry sony-le-audio-duplicate-entry). Never sent or stored: the identity resolving key (table 2, `63`), and the firmware services (`5b833e30-...` with `5b833c80` to `5b833c85`, Airoha's `8901dfa8-...`, `dc405470-...`).

**The two bonds on the connect list (issue #128, read 2026-12-17).** PairFree 0.30.0 hides a bond as the LE twin by its services as well as
Android's type: `BondTwins.isLeSide` calls a bond the LE side when Android types it LE, or when its UUIDs hold an LE Audio service (1844, 1846,
184e, 184f, 1850, 1853, 1854) and no classic audio profile (1108, 110a, 110b, 110c, 110d, 110e, 111e, 111f, 1203), the split Sound Connect's
`QualcommLEAudioConnectionChecker.a` makes (`184e` without `110b`); `withoutLeTwins` drops the LE side when a bond of the same brand and name
is not the LE side. With the two service lists in the reporter's saved connection reports (classic bond, 0.18.1 report: 24 services with 1108,
110b, 110e and 111e; LE bond, 0.23.1 report: 180f, 1844, 1846, 184e, 184f only; both typed "classic and LE" and named WF-1000XM5),
`Identify.maker` and `SonySpec.paired` take both as Sony set 2 WF-1000XM5, `isLeSide` is false for the classic list and true for the LE list,
and `withoutLeTwins` leaves the classic address alone (`BondTwinsTest.theReportersWf1000Xm5BondsLeaveOneEntryWhenAndroidCallsBothDual`).
The reporter's 2026-12-16 comment on the double entry came before 0.30.0 (release commit `a1c982d9`, 2026-12-17 12:12 UTC; the newest release
then was 0.24.2, which hid only `DEVICE_TYPE_LE`, false for both dual-typed bonds), so no 0.30.0 observation exists yet. Two entries remain on
0.30.0 only when neither bond looks classic (both typed LE, or the classic bond's list loses every classic profile), or neither looks like the
LE side (the LE bond typed dual with no UUIDs or with a classic profile): then `withoutLeTwins` has no classic bond to prefer and keeps both
(`BondTwinsTest.twoWf1000Xm5BondsStayWhenAndroidLeavesNeitherOrBothLookingLikeTheLeSide`). Sound Connect keeps its own device database
instead of listing `adapter.getBondedDevices()`: `connection.e.a` matches the classic and LE addresses the earbuds report against the OS
bonded addresses (with IRK resolve), `connection.q0.a0` treats a registered device as present while any of its addresses is bonded, and
`q0.y0` picks the bonded one to open. What Android 15 returns per bond on the reporter's phone on 0.30.0 settles the open case: registry
`sony-le-twin-still-listed` (needs-report; the connect screen's "Missing your earbuds?" list holds only bonds `listing()` rejects, so a
connection report from the entry that fails in Classic Audio mode gives its `Device:` and `Its services:` lines).
