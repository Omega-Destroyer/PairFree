# Bose protocols

## QuietComfort Earbuds (2024) — Brussels

The 2024 model and the 2020 model share their Bluetooth name. The 2024 model uses
the separate Bose QC Earbuds app (`com.bose.app.android.brussels`, tested with 3.0.4).
Its catalog entry is `0023`. The Bluetooth device reports `QuietComfort Earbuds` over
Bragi BOS-RPC. The older model (`402F`) still uses BMAP.

The Brussels profile in the official app and the phone's connected services agree on
three RFCOMM records. Match the combination before the BMAP fallback, even when the
earbuds have been renamed. Open each socket by UUID. Channel numbers can change.

| Service | UUID | Use |
| --- | --- | --- |
| Bose RPC | `5550f4bf-c9c6-4375-ab7d-8e5bb1173048` | Model, battery, noise control, sound, shortcuts |
| Bose RACE | `2d064aa9-32b5-4970-865c-643742bd2862` | Equalizer presets, custom curve, multipoint |
| Bose audio | `e5d1f1ee-ca3b-4400-a273-e6be6de9aee6` | Identification only |

[Bragi framing](../skullcandy/PROTOCOL.md) is shared. The messages below follow the Bose
app's device and hearing schemas. Only protocol facts are used. Start with device info
(2.1), hearing capabilities (4.3), a subscribed mode read (4.1) and batteries (2.3).
Confirm the model and both capabilities before enabling changes. Ignore unknown modes.
Secure frames and access refusals do not authorize changes. Never retain raw identity
responses in reports.

For hearing mode 4.2 send mode in field 1 and activate in field 2. Leave gain and
preset unset. Off is 1, Quiet is 2 and Aware is 3. State can arrive before the status.
The app and widget use the actual 4.1 result. A later read verifies the change.
See the [Android test report](../../data/bose/reports/0023_1.3.3.txt) and the synthetic
frames in `data/bose/qce_test_vectors.json`.

Checked against Bose QC Earbuds 3.0.4 (77) on 2026-12-31: the three UUIDs and the model names are in its Bose config
(Airoha AB1585), its own `bos_*.proto` files give the service, method, field and enum numbers above, `ancat.toggle` is
among its actions, and its strings show the five factory presets as Flat, Bass Boost, Bass Reducer, Treble Boost and
Treble Reducer.

### The app's three models

The app's Bose config (`device/config/Bose.java`) holds three Airoha AB1585 models with the same three services. PairFree
takes them by the name each reports over RPC; a Bose QC Earbuds II or NC 700 on the Bose Music firmware lists none of
these services and stays on BMAP below.

| Config | Reports as | PairFree's model | Spatial audio | Second earbud |
| --- | --- | --- | --- | --- |
| Brussels | Brussels, QuietComfort Earbuds | Bose QuietComfort Earbuds (2024) | yes | yes |
| Stromae | Stromae, Bose QC 2 Earbuds | Bose QC Earbuds II | yes | yes |
| NC700 | NC700 | Bose NC 700 Headphones | no | no |

Only the Brussels model has been tried on real earbuds, and only for what the report below holds. Stromae and NC700
are built from the config alone.

### Spatial audio, multipoint and the custom curve

Read 2026-12-31; none of the three has been tried on real earbuds.

**Spatial audio** is BOS-RPC service 17. Method 1 (subscribe in field 1) answers with whether it is usable (field 1;
the app says both earbuds must be charged and in the ears) and the mode (field 2: 1 off, 2 fixed to the head, "Motion",
3 fixed to the room, "Still"). Method 2 takes the mode in field 1. PairFree reads it again with the battery and offers
the choice only while it is usable.

**Multipoint** is Airoha's common config 16 on the RACE channel (`AirohaMultipointDataProvider`, the app's choice for
a multipoint feature over Airoha): `2C83` with `10 00` answers `status 10 00 value`, `2C82` with `10 00 01` or
`10 00 00` sets it. A change may drop the connection, so PairFree asks first.

**The custom curve** (`AirohaEqDataProvider.changePreset`): category 101, the custom slot. The bands, their frequencies
and Q are the ones the slot holds (NV key `EF00`, with the master gain in `EF10`); the app changes gains only, within
-6 to +6 dB, and so does PairFree. The write is Airoha's PEQ save (JBL's doc, section 11.2) with the values this app's
SDK gives: payload id 106 (101 plus the five factory presets), coefficients for 44.1 and 48 kHz, 44100 in the extra
data's rate field, no rescale. Its `libnative-peq.so` is byte for byte Skullcandy's, so the coefficients are the ones
PairFree already computes. Only the equalizer's NV keys are written. A slot holding any band type but the peak is left
alone.

### System sounds, calibration and Auracast

Read 2027-01-01 from the same app; none of it has been tried on real earbuds.

**Low latency** (service 8): besides the temporary switch (4), the two models whose config has
`LowLatencySupportsPermanentModeAttribute` (Brussels, Stromae) take 3, which stays on. PairFree's second switch sets 3,
and 4 when turned off.

**Event sounds and the battery level at power on** (service 22, Stromae alone): get 1 answers the reduced-prompts flag
(field 1) and the battery prompt flag (field 2), each left out when false. Set 2 takes both, so PairFree always sends
both.

**Voice prompt language** (service 6): info 1 answers the current locale (field 1) and the others held (field 2), each a
code in field 1 such as `en-US` followed by the voice pack's own `-x-` suffix. Configure 2 takes a locale in field 1.
PairFree offers only what the earbuds hold; installing another language is a firmware download, which it never does.

**Motion sensor calibration** (service 18, Brussels and Stromae): info 3 answers one record per sensor with the mode in
field 3 (1 for two steps). Start 1 takes the phase (field 2), mode (field 3), delay (field 4) and duration (field 5,
both 2000 ms in the app) and answers with a stream: a status in field 1, left out on success, and 1 to 11 for abort,
busy, movement, timeouts, a lost second earbud, a wrong phase, the same orientation, unknown gender, failed activation
and error. Two-step models are calibrated looking straight ahead, then looking down (phase 1, mode 1). Stop is 2,
reset 4.

**Auracast** (Stromae alone): Airoha's broadcast commands `2200` to `2209` on the RACE channel, the same ones Technics
and Denon use (the Technics protocol doc, Auracast).

Left out, with what was read, in `data/completeness.json`: voice commands (the app recognises speech on the phone), the
volume steps (only what a button gesture does) and noise filter levels (the app's Bose configs have no level or filter
list).

### Sound and controls

The optional settings are discovered after a verified mode read, so a failed
secondary service leaves noise control usable. Hearing 4.12 gives the maximum
sidetone level. Read enabled and volume with 4.10 and configure one field at a
time with 4.11. For low latency use 8.1 and 8.2. Normal is 1 and temporary is
4. If the user already had persistent low latency (3), preserve that choice
when re-enabling it. Read each setting back before publishing a change.

On the RACE service, reuse the Airoha AB158x music-path and preset-group
reader. Firmware 1.3.3 returned groups 1–5 for Flat, Bass Boost, Bass Reducer,
Treble Boost and Treble Reducer, respectively. ID 101 maps to custom group 6.
Require this layout before offering the preset selector. Use MMI_SET followed
by MMI_GET on the music path to pick a preset or the custom curve; picking one
leaves the custom coefficients intact.

Button info (3.7) lists left and right configurations and the power key's
click, click2, click3 and hold_up gestures. Read each binding using 3.2 on
mapper 1 (user). An empty result calls for a second read on mapper 0
(factory). Write only an advertised, recognized action with 3.3, preserving
the other action in its original position. On this pair, companions were
`telephony.take`, `telephony.reject_end` and `device.app_launch`. Verify the
result with a user-mapper read. Setting a factory action creates an explicit
assignment. Unknown or ambiguous bindings are excluded from editing.

## BMAP

How PairFree talks to Bose headphones and earbuds. The messages come from Bose's own app, Bose
(`com.bose.bosemusic`) 13.3.4, read on 2026-10-14 outside the repo; none of its code is in it.
Its BMAP library keeps Bose's names, which this document uses. What works without Bose's cloud
comes from [bosectl](https://github.com/aaronsb/bosectl) by aaronsb (MIT, commit `70570b2`),
which was tried on the QC Ultra Headphones (2nd Gen), QC Ultra Earbuds (2nd Gen), QuietComfort
Headphones, QC35, QC Earbuds, QC45 and Ultra Open Earbuds. Where the two differ, Bose's app
wins. The standby timer's choices and its "never" come from
[based-connect](https://github.com/Denton-L/based-connect) (Denton Liu, GPL-3.0: facts only),
which controls the QC35. PairFree's USB connection has been tested on the QC Ultra Headphones (2nd Gen) on Windows.
Device reports help confirm support for other models and transports ([device page](../devices/bose.md)).

The data is in `data/bose/`: `commands.json` (every function block and function, the operators
and the error codes), `devices.json` (the models by product id) and `test_vectors.json`
(replies bosectl read from real devices, and requests from its notes).

## 1. Transport and finding Bose devices

Classic Bluetooth serial on the standard SPP UUID `00001101-0000-1000-8000-00805F9B34FB`, which
is what Bose's app opens (`SppConnectionManager`); the phone's service lookup leads it to the
right channel (bosectl saw channel 2 on newer models and 8 on older ones).
The 2020 QuietComfort Earbuds (product `402F`, tested with bosectl) have the
same name as Brussels. For Bose devices without a standard serial port, PairFree
tries the BMAP service `00000000-deca-fade-deca-deafdecacaff` when advertised.
The exception is the three-service Brussels signature above. Issue #69 reported
all three services alongside the BMAP UUID. Opening the latter left PairFree on
"Reading the earbuds..." even though RFCOMM connected. For BMAP, `SppLink` still
tries a firmware read and after 2.5 s without a reply falls back to channels 8,
2 and 9 (bosectl's `qc_earbuds.py`, unverified here).

Bose's app knows a device as Bose's by its services (`BluetoothService.isBoseDevice`): a 16-bit
UUID `FEBE` or `FDD2`, or a UUID starting `F4C93A79-D04F-4565` ("Bragi"). PairFree uses the
same test on the services the phone lists for a paired device, else "Bose" in its name.
A QuietComfort 45 its owner had renamed (issue #324, firmware 4.0.4) listed none of those: its services were `00000000-deca-fade-deca-deafdecacaff` (BMAP's record, a Qualcomm
default that Sony's, Jabra's and Skullcandy's earbuds list too), the standard serial, handsfree and audio profiles and `9b26d8c0-a8ed-440b-95b0-c4714a518bcc`, and the report's name
was not kept, so PairFree said "no brand recognised". Bose's app does not use classic services to tell its products (it scans for the advertised services above and connects), and the
service `9b26d8c0-...` is not in any of the app's split files (checked: base.apk, the arm64 split, every dex and every shared library, as text and as raw bytes). PairFree therefore takes the
pair, BMAP's record together with that service, as Bose's (`BoseModels.hasService`; the corpus in `data/identify.json` holds the case and the BMAP-only case, which stays unrecognised). One device is all the
evidence there is: if another brand lists both, the name decides between the two as it does for any two brands' services.

On Windows the QC Ultra Headphones (2nd Gen) also expose BMAP over USB HID (USB
`05a7:4082`, interface 0, usage page `ff00`, usage `01`). The data is the same BMAP
packet as below. Use output report `0c`, followed by the packet length as two big-endian
bytes and the packet. Input report `0d` starts with the BMAP packet immediately after the
report ID. Pad writes to the collection's maximum report size (1023 bytes on the tested
device) and use the BMAP packet's own length to discard padding on reads (676 bytes max).
For example, the battery GET `02 02 01 00` goes out as `0c 00 04 02 02 01 00` plus padding.
This is the same framing [documented for the NC 700](https://github.com/iclemens/bose#bose-protocol),
verified on QC Ultra Headphones (2nd Gen) firmware `10.12.14+gde0210e`. The wired connection
uses Windows' built-in HID driver and does not require Bluetooth pairing.

## 2. Packets

```
block  function  flags  length  payload
```

- **flags:** device (bits 6 and 7), port (bits 4 and 5) and operator (bits 0 to 3). A phone
  sends device and port 0.
- **operator:** 0 SET, 1 GET, 2 SETGET, 3 STATUS, 4 ERROR, 5 START, 6 RESULT, 7 PROCESSING.
- **length:** one byte, the payload's length.

There is no start byte and no checksum: packets follow each other, and a reader splits them by
length. An ERROR's payload is an error code (`commands.json`): 3 the block is not there, 4 the
function is not there, 5 the operator is not allowed (on newer models, it needs Bose's
sign-in), 6 the data is wrong, 8 a passing failure.

PairFree sends one request at a time and waits for the answer to it (any packet for the same
function) before the next, as bosectl does, at most 2 s. Devices also send STATUS packets
unasked when something changes.

## 3. What needs Bose's sign-in

Bose's app signs in to the device through Bose's cloud (block 18, Authentication). PairFree
never contacts Bose's servers. bosectl found what works without it: every GET, SETGET on the
Settings block and on AudioModes, and START on AudioModes. Plain SET needs the sign-in. Bose's
own app writes the settings below with SETGET too (each packet class defaults to it), so
PairFree uses SETGET and START only. A device may still refuse a write (bosectl saw the QC Ultra
Headphones refuse Settings' CNC); PairFree then reads the setting again and shows what the
device holds.

## 4. Connecting

PairFree reads, in order:

| Read | Function | Answer |
|---|---|---|
| BMAP version | GET 0.1 | text; bosectl sends it first, as the QC35 and QC45 need |
| Product | GET 0.3 | product id (2 bytes, big-endian), variant: `40 82 01` is the QC Ultra Headphones (2nd Gen) |
| Firmware | GET 0.5 | text, such as `8.2.20+g34cf029` |
| Battery | GET 2.2 | section 5 |
| Settings | GET 1.3, 1.4, 1.5, 1.6, 1.7, 1.9, 1.10, 1.11, 1.24, 1.27 | section 6 |
| Spatial audio | GET 5.15 | section 6 |
| Mode | GET 31.3, GET 31.10, START 31.1 | section 7 |

A function the device does not have answers with an ERROR, and PairFree offers nothing for it.
The battery is read again every 30 s.

## 5. Battery (Status 2.2)

Records of four bytes: the level (0 to 100), the minutes left (2 bytes, `FFFF` when unknown) and
the component: 0 the only battery, 1 the right earbud, 2 the left, 3 the case (Bose's
`ComponentId`). One battery may come in fewer than four bytes, with no component. bosectl saw
earbuds also send a component 4 for both earbuds together; PairFree leaves it aside.

## 6. Settings (block 1)

Each is read with GET and written with SETGET; the device answers a write with a STATUS of the
new value.

| Function | Answer | Write | Notes |
|---|---|---|---|
| 1.3 voice prompts | a byte: language (bits 0 to 4), on (bit 5), default (bit 6), can be switched (bit 7); then the languages it has (4 bytes) and two bytes for battery announcements | the byte with on and the language | PairFree offers the switch only where bit 7 is set |
| 1.4 standby timer | minutes, 0 never; Bose's app reads a reply of three bytes or more as the first byte (low) and the third (high) | minutes in one byte up to 255, else two, the low one first | PairFree offers based-connect's choices for the QC35 (5, 20, 40, 60 and 180 minutes, never) and the device's own value; Bose's app also names 10 minutes and 24 hours |
| 1.5 CNC | number of steps, the step, flags (bit 0 on) | step, on | the noise cancelling level |
| 1.6 ANR | the mode: 0 off, 1 high, 2 wind, 3 low | the mode | the QC35's noise cancelling |
| 1.7 range control | four bytes per band: minimum, maximum, value (signed), band (0 bass, 1 mid, 2 treble, 3 low mid, 4 high mid) | value, band | the tone control |
| 1.9 buttons | the button (Bose's `ConfigurableButtonId`), its gesture, its action (`ActionButtonMode`), a 4-byte mask of the actions it can take, then one of those it cannot take now and the reasons | button, gesture, action | the masks as Bose's app reads them: bit 0 is in the last byte. bosectl reads them the other way round; Bose's reading puts the device's own action among them on bosectl's QC Ultra 2 capture (`80 09 0E 00 09 40 02`: voice assistant, disabled, Spotify Tap, immersive audio). PairFree offers the actions that need no app or account set up |
| 1.10 multipoint | bit 0 on, bit 1 supported, bit 2 can be turned off | 1 or 0 | bosectl reads bit 1 as on; Bose's app does not |
| 1.11 sidetone | kept (bit 0), level (0 off, 1 high, 2 medium, 3 low), the levels it has (a bit each) | kept, level | how much of your own voice you hear in calls |
| 1.24 auto play/pause | 1 on, 0 off | the same | pause when taken off |
| 1.27 auto answer | 1 on, 0 off | the same | |
| 1.34 touch controls | 1 enabled, 0 disabled on QC Ultra Headphones (2nd Gen) | the same | Verified against the Bose Android app on firmware 10.12.14. The touch-and-hold shortcut is a separate setting (1.9). |

Spatial audio is AudioManagement 5.15 (Bose's `SpatialAudioModeTypes`): GET answers one byte,
0 off, 1 fixed to the room ("still" in Bose's app), 2 fixed to the head ("motion"); SETGET writes it.

The noise cancelling level: on models with AudioModes' settings (31.10, section 7) PairFree
writes it there, as bosectl does, and the CNC step and that value count the same way in
bosectl. Elsewhere it writes 1.5.
On the QC Ultra Headphones (2nd Gen), the wire step runs from 0 (strongest cancellation)
to 10 (most ambient sound). PairFree shows cancellation strength, with 10 as the strongest.

## 7. Listening modes (AudioModes, block 31)

- **31.3 current mode:** GET answers the mode's index. START with the index and a voice prompt
  byte (0 none) switches to it and answers RESULT with the index taken (some models answer
  PROCESSING first).
- **31.1 get all:** START makes the device send every mode's configuration (31.6) as STATUS.
- **31.6 mode configuration (STATUS)** is parsed by length, not by model (Bose 13.3.4, `AudioModesModeConfigResponse`): byte 0 index; 1-2 prompt
  (None `00 00`, Quiet `00 01`, Aware `00 02`, Commute `00 07`, Music `00 0C`, Immersion `00 22`, Stereo `00 23`, Cinema `00 24`); 3 user slot; 4 user
  configured; 5 favourite; 6-37 name (32 bytes, zero padded); 38-40 and 45 unused (the app's parser and every consumer of the response read nothing there); 41 flags (bit 0 level may change, 1 auto CNC, 2 spatial, 3 wind block,
  4 ANC toggle); 42 noise cancelling level (wire 0 strongest, 10 most ambient); 43 auto CNC; 44 spatial (0 off, 1 room, 2 head), only from length 45;
  46 wind block, from length 47; 47 ANC toggle, from length 48. A 4075 (firmware 1.0.6) sends 47 bytes (recorded by bosectl); bosectl recorded 48 on the
  QC Ultra Headphones (2nd Gen). The app accepts any length from 44 on.
- **31.6 SETGET** (the mode editor, and the level on models with modes) is not the status layout: `[index, prompt x2, name x32 (zero padded, 31 bytes at most),
  level, auto CNC, (spatial, wind), (ANC)]`, the optional fields as that mode's last status carried them: 37 bytes after a 44-byte status, 39 after 45 or 47
  (a `00` in the wind place after 45), 40 after 48. The reply is the mode's new 31.6 STATUS. bosectl recorded the 39-byte write working on a 4075 and a
  40-byte one refused. PairFree writes it only to change the level of the current mode.
- **Which path edits the level** (Bose app: `C3348Jp1:365`, `C3810Lk0:306-342`): a device that answers 31.2 never gets the 1.5 CNC slider; its level is the
  mode's own (31.6 SETGET, enabled by flag bit 0). 31.10 is the "level out of modes" and exists only where it answers (the 4075 refuses it: error 4). So the
  4075's level went back to 10 on 1.5 SETGET, which it refuses (bosectl). PairFree follows the app: the mode's level where 31.2 answers and 31.10 does
  not (shown as strength 10 minus the wire step), else 31.10, else 1.5. The level slider is hidden in a mode with wind block on (byte 46 is 1): the QuietComfort Headphones' report
  after the button (issue #106, `data/bose/reports/4075_1.0.6_after_mode_button.txt`) holds four modes, Quiet and Aware with flags `00`, a mode with flags `09` and wind `01` (no slider in Bose's app,
  the owner's screenshots) and one with flags `09` and wind `00` (slider). Bit 3 of the flags (`anrWindToggleMutable` in the app's `AudioModesModeConfigResponse`) lets the wind block change:
  PairFree shows it as a switch of the mode and writes the same 31.6 SETGET with the wind byte changed (not tried on headphones; the app's packet, `C12046gd7`, carries `windBlockToggleEnabled`).
- **Pushed changes (built 2026-12-15, issue #106):** Bose's app asks the headphones to push what changes: on connecting, once its block list (0.2) is in, it sends Notification's
  NotificationByFblock (9.2) SETGET with the mask Enable (`01`) and the bit set of the function blocks it wants among those the device lists (`BluetoothCapableConnectionService`,
  `WhitelistedBmapFunctionBlocks.NOTIFICATION_FBLOCKS`: ProductInfo 0, Settings 1, Status 2, DeviceManagement 4, AudioManagement 5, Authentication 18, Vpa 16, AudioModes 31, Notification 9; the payload is
  `FBlockNotificationKt.createNotificationByFBlockPacketPayload`: the bits most significant byte first, as many bytes as the highest block needs, 4 with AudioModes). PairFree sends the same
  (`BoseSession.enableNotifications`, only to a device whose list holds block 9, once per channel), so a mode changed with the button should arrive as an unasked 31.3 STATUS at once;
  the 30 s read stays as the fallback. Not tried on headphones (the 4075's reply to 9.2 is not recorded). The open Mode picker also follows the push now: it read its row once, when tapped.
- **Following a change made on the headphones (earlier, kept):** the second report of issue #106, taken after changing the mode with the headphones' button, reads 31.3 `00` where the first read `03`, so the
  new mode reaches PairFree either by a push (the app handles any `AudioModesCurrentModeResponse` the same way, asked or not) or by a read. Whether the headphones push it is not known, so the polled
  reads (every 30 s with the battery) include 31.3 once the mode is known (`BoseSession.batteryRequests`): the switch follows within one round. Not tried on headphones.
- **Mode at start (31.4):** Bose's app has no screen for it and never writes it, so PairFree shows none. The persistence toggle (31.5) is a Settings row
  wherever 31.5 answers.
- **Switching:** START 31.3 `[index, 1]` from the app's list (the flag asks for the voice prompt; only its onboarding tour sends 0), with no get-all or other
  step first. The reply is RESULT or STATUS with the index; bosectl recorded a PROCESSING first on a 4075 and the switch applied afterwards. The app lists
  every mode whose prompt is not None (`00 00`), except Cinema (`00 24`); PairFree lists by name and set-up, which gave the same list for the reporter.
- **Capabilities (31.2):** byte 0 the count of Bose's own modes, byte 1 the count of user modes, byte 5 bits (Bose's `AudioModesCapabilitiesResponse`): 0 level, 1 automatic level, 2 spatial audio, 3 wind block, 4 favourites, 5 ANC toggle; byte 6 (when there) the fewest favourites the headphones keep. The QuietComfort Headphones read `02 02 00 00 00 09`: two user slots, level and wind block, no favourites, no spatial audio, no automatic level, no ANC toggle.
- **The mode editor (built 2026-12-11 from Bose's mode details, naming and selection screens, `QP4`, `MQ4`, `C19041rS4`).** The headphones hold a fixed number of slots (31.2 bytes 0 and 1); a user slot with prompt `00 00` is empty. Bose's app:
  - **Adds a mode** by writing the first empty slot (31.6 SETGET, the layout above) with a prompt and name from its naming screen's ten names (`ModeNameCollection`: Commute 7, Focus 13, Home 10, Music 12, Outdoor 8, Relax 14, Run 20, Walk 21, Work 11, Workout 9; the prompt is the second byte, the name is the same word as text), level 5 and every other field as the empty slot reported it; then, where favourites exist (31.2 bit 4), adds the index to the favourites and sets it as the current mode.
  - **Renames** a user mode (the mode screen's name, user slots only) by writing the mode again with another of the ten names and prompts, the rest as it was.
  - **Clears** a user mode with 31.9 START `[index]` (`AudioModesResetStartPacket`, answered by a RESULT), then removes it from the favourites (31.8 SETGET) and sets the first favourite (or mode 0 where there are no favourites) as the current mode. A mode that is a favourite cannot be cleared when the favourites would fall below byte 6 of 31.2. When the reset is refused the app writes the slot back by hand: no prompt, no name, level 5 (`QP4.d2` and `n2`).
  - **Edits a mode's fields** in the same 31.6 SETGET: level (flag bit 0), automatic level (flag bit 1, byte 43; shown where 31.2 bit 1), spatial audio (flag bit 2, byte 44; shown where 31.2 bit 2), wind block (flag bit 3, byte 46) and the ANC toggle (flag bit 4, byte 47; shown where 31.2 bit 5).
  - **Favourites (31.8):** a byte with the number of modes (31.2 byte 0 plus byte 1), then ceil(n / 8) bytes of bits, the last byte holding modes 0 to 7 (`AudioModesFavoritesResponse` reads it, `AudioModesFavoritesSetGetPacket` writes it the same way). **Supported names (31.11):** five bytes of bits, prompt 8 * byte + bit (the last byte to bit 4); the app reads them and its naming screen does not use them.
  PairFree builds all of it as the app does (`BoseSession`: rows `bose_mode_new`, `bose_mode_rename`, `bose_mode_delete`, `bose_mode_auto`, spatial audio and `bose_mode_anc`, on the models that answer 31.2 and have user slots; clearing asks for a confirmation). It differs in two small ways: it offers only the names 31.11 lists when the headphones list any, and the names it writes are English words (the app writes its language's word for the name). Not tried on headphones; the QuietComfort Headphones' report shows no free slot and no favourites, so only renaming and clearing apply to them until a user clears a mode.
- **Other reads:** 31.7 user indices (a list of the user modes' indices; the app reads it and has no screen or caller for the write `setModesUserIndices`). PairFree reads none of them: the user slot flag of each 31.6 reply says the same.

## 8. Never sent

Firmware update, factory default, ship mode, reset, debug and the Authentication block are marked
`never_send` in `commands.json`, and PairFree's Bose session refuses them. Power off (Control's Power, START
`00`, as Bose's library and bosectl send it) is offered behind a confirmation (owner, 2026-11-03).

## 9. Open questions

- Everything here, on real devices with PairFree.
- Which models refuse which SETGET without Bose's sign-in (bosectl: Settings' CNC on the QC
  Ultra Headphones; multipoint not yet tried).
- Whether every model takes the button, standby timer and spatial audio writes as Bose's app sends
  them, and which standby times each model accepts.
- Editing modes: built (section 7); the first report of a mode added or cleared on real headphones settles it.
- Speakers (future work, held by the owner on 2026-10-30). `devices.json` leaves Bose's speakers out,
  but PairFree finds one by "Bose" in its name and reads it as it would headphones. A SoundLink Flex
  (product BC59, not in Bose's app 13.3.4's list; `data/bose/reports/BC59_1.0.20.txt`) answered the
  battery (one level), the standby timer and voice prompts, refused everything else PairFree reads,
  and did not answer range control (1.7). Adding speakers would mean a `speaker` kind in `devices.json`,
  the SoundLink products Bose's app lists, which standby times a speaker takes, and the speaker's own
  controls in Bose's app: its EQ (probably AudioManagement's channel parameter, 5.8), its shortcut
  button and stereo or party pairing.
- A recording of Bose's app: with no start byte or checksum, Bose's packets cannot be picked out
  of a Bluetooth log with any certainty yet.

## Built 2026-11-13: the other switches and the fit test

Bose 13.3.4's Settings packets that are one byte whose bit 0 is on are rows now: conversation mode (1.13), auto aware (1.29), head gestures (1.39), flip to off (1.22), motion inactivity auto-off (1.20), disabling touch (1.34, `SettingsDisableCaptouchSetGetPacket`), auto volume (1.32) and keeping the noise cancellation level (1.14, `SettingsCncPersistence`); alerts (1.8) is one byte with bit 0 the ringtone and bit 1 the haptics. A model that lacks one answers its read with an error, and the row does not show. Control 15 is the ear tip fit test (`ControlFitQualityStartPacket`, START with no payload; the earbuds answer with a status for each earbud: which one (1 left, 2 right), the personalisation result (0 complete, 1 not worn, 2 in a call, 3 streaming, 4 disconnected, 5 timeout, 6 busy, 7 not supported), a debug byte and the level (0 free air, 1 not customisable, 2 customisable)); the app's result screen (`C14984lD2.a`) takes a complete personalisation at the customisable level as a good fit, any other complete one as a poor fit and the rest as errors. PairFree offers it on the QC Earbuds II and the QC Ultra Earbuds; whether the older models have control 15 is not known from the app's code (it lists no model for it), so they do not get it. Built on 2026-11-13: on-head detection (1.16: two bytes, the first with bit 0 on and bits 1 to 3 saying the automatic play, answer and transparency exist, the second with their state in bits 0 to 2; a write is the on byte then the actions' bits), LE Audio (1.37: one byte, bit 0 on; the headphones reconnect), the volume control way (1.28: off, buttons, touch, motion, with the supported bits as the app reads them), the Teams button mode (1.26: combination 0, dedicated 1), the headphones' own volume (5.5: the highest level then the current one), the audio delay (5.7: current, lowest and highest in two bytes each, high byte first), the start mode and the remembered mode (31.4 and 31.5) and the find chirp (7.2: START 1 begins it, 0 ends it; the status's bit 0 says it sounds). The paired devices (issue #71, 2026-11-24; multipoint on the NC 700 and every model with block 4): the list (4.4, GET: a byte with a bit for each connected entry, then six bytes per address), each device's information (4.5, GET with the address: the address, a flags byte with bit 0 connected, bit 1 this phone, bit 2 a Bose product and bit 3 a component, two bytes, then for a Bose product one more byte, then the name as text) as `BmapDeviceManagementResponseParser` and `DeviceManagementInfoProcessingStatusResultResponse` read them, and Gadgetbridge's BoseSupport (AGPL-3.0, facts only) agrees; connect (4.1, START: a zero byte and the address), disconnect (4.2, START: the address), forget (4.3, START: the address, asked to confirm) and pairing mode (4.8, START 1 or 0). The phone's own entry is never offered, since cutting it would cut PairFree's channel, and a finished connect, disconnect or forget reads the list again. A user reports it working on an NC 700 (issue #71, 2026-11-28). The addresses never reach the device report. Left out on purpose: clearing the whole list (4.7, which resets every pairing), the app address, peer-to-peer and routing, which are Bose's own app's and cloud's. The rest is in `data/unused_ids.json`, each id used or blocked: Bose's app has no packet for the LED brightness or the barge-in, hearing assistance is a fitted hearing-aid block, grouping, cloud, Wi-Fi and analytics are private or never sent.

