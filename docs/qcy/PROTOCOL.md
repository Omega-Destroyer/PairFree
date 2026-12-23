# QCY protocol

How QCY earbuds and headphones are controlled, as PairFree does it. No QCY model has been tried with
PairFree yet.

## 1. Sources and protocols

- **QCY's app**: QCY 4.0.7 (`com.qcymall.googleearphonesetup`), decompiled outside the repo on
  2026-10-18. None of its code is in the repo. These parts were read:
  - `com.qcymall.qcylibrary`: `QCYHeadsetClient`, `DataBean` and its item beans. This is the same
    library PeatsAudio carries for the SOUNDPEATS Capsule3 Pro (`docs/soundpeats/PROTOCOL.md`
    section 10), and 4.0.7's copy is larger.
  - `Devicebind`: the advert, and how a model's chip is read.
  - `JLDeviceImpl`: the JieLi path, and the copy of JieLi's RCSP SDK (`com.jieli.jl_bt_rcsp`) it runs on.
- **QCY's product list and control panels**, which QCY's app downloads from QCY's server, as
  [Quicky](https://github.com/hui1601/Quicky) by hui1601 dumped them. Quicky has no licence, so it gives
  facts only. Its protocol notes, read from a QCY HT07's traffic, agree with QCY's app.
  - `data/qcy/devices.json` keeps the 171 entries Quicky files as earphones, plus the 23 earphones and headsets QCY's own product list (fetched 2026-11-04) holds and Quicky's does not, among them the newer QCY T13 Pro, vendor id 32887, `jieli_custom` (`tools/import_qcy_panels.py`, GitHub issue #28); watches, speakers and the
    one accessory are left out (the owner's choice, 2026-10-18).
  - Quicky left out the numbers QCY's control panels attach to touch actions and switch writes, and
    the EQ presets' values. So the touch actions are matched by name to Quicky's function table, and
    the switches use QCY's usual 01 on, 02 off (section 4).
- **[OpenQCY-Desktop](https://github.com/GiorgioRafael/OpenQCY-Desktop)** by GiorgioRafael (MIT): a
  Windows app tried on a MeloBuds N70 (vendor id 23877, firmware 3.0.13). Its transcript is in
  `data/qcy/test_vectors.json`.

QCY's earbuds use chips from several makers, and QCY's app picks the protocol by the chip, which the
vendor id names (`Devicebind`):

| Vendor id bits 4-7 | Chip | Protocol |
|--------------------|------|----------|
| `0x10` | Qualcomm | QCY's own (this document) |
| `0x40` | WUQI | QCY's own |
| `0x70` (or id 512) | JieLi | JieLi's RCSP (`JLDeviceImpl`); vendor ids with bits `0x8070` (`isNewJLDevice`) send QCY's own items inside RCSP's custom command |
| `0x90` | ZR | QCY's own, with its own key table and EQ format |
| `0xA0` | RD | QCY's own |
| `0xC0` | Realtek | QCY's own |
| `0xD0` | BES | QCY's own |

Bits 8-11 of `0x100` mark a product that is not true wireless (`isNotTWS`): one battery.

- **JieLi:** section 6. QCY's app needs no authentication for their settings: JieLi's authentication
  (`RcspAuth`, native code) is only in JieLi's firmware-update and watch SDKs, not in `jl_bt_rcsp`.
- **ZR models:** these get QCY's settings, but not their touch controls or EQ.

## 2. Finding the earbuds

QCY's earbuds take their settings over Bluetooth LE GATT, service `0000A001-…`. QCY's app finds the
earbuds by scanning (`BleScanManager`):

- **The advert:** manufacturer data under company id `0x521C` (21020), at least 20 bytes
  (`Devicebind.refreshInfoFromAVData`):

  | Bytes | Meaning |
  |-------|---------|
  | 0-1 | vendor id, high byte first: the model |
  | 3 | colour: `(byte & 0x0E) >> 1` |
  | 5, 6, 7 | battery: left, right, case; bit 7 charging, low 7 bits percent (0 or over 100 unknown) |
  | 12, 11, 13, 16, 15, 14 | one earbud's classic address, in that order |
  | 19, 18, 20, 23, 22, 21 | the other's; all zero means the same |

- **Connecting:** QCY's app connects over LE to the device that sent the advert, which is not the
  classic address. PairFree does the same: it scans for at most 10 s for an advert carrying the paired
  address (either earbud's), then connects to that device. Scanning needs `BLUETOOTH_SCAN`, which the
  owner allowed for QCY on 2026-10-18, as for JBL. It is asked for only when a QCY device is opened,
  declared `neverForLocation`, and the scan ends when the earbuds are found.
- **A renamed pair (2026-12-15, issue #393):** QCY's app identifies earbuds only by the advert (vendor id, address), never by the name or the
  classic services, so a pair renamed by the user, or one that lists only the standard services and JieLi's serial service `fe010000`
  (a QCY T13 ANC 2 called "French Quack"), is not recognised from the paired list. PairFree places it the same way: on the connect screen, Missing your
  earbuds?, Find renamed earbuds by scanning (asks for `BLUETOOTH_SCAN` then, never earlier) scans under `0x521C` for about 10 s and takes the
  model from the vendor id of the advert that carries the paired address (`QcyAdvertRule`); the result is kept per address. The test adverts are
  synthetic (no recording of that unit's advert exists), built from the layout above and the vector in `data/qcy/test_vectors.json`.
- **Which advert (2026-11-20, issue #67):** QCY's app takes the LE side's address only from an advert that carries
  an earbud's battery (`EarphoneListManager.updateDeviceBleMac` skips `Devicebind.isNoBattery()`, both earbuds 0 or
  over 100), and keeps the latest one. PairFree takes an advert with a battery, one without only when no other came
  in the scan, and scans again after a connection that fails, since the LE address can change.
- **How it connects** (`QCYConnectManager.connectBLE(mac, z)` = `connectBLE(mac, 3, 10000, z)`, over BluetoothKit's
  `BleConnectRequest` and `BleConnectWorker`): `connectGatt` with no auto-connect over LE to the scanned device,
  then a high connection priority; 10 s for each connection and three retries 1 s apart; service discovery 20 s,
  retried three times; notifications subscribed; and only then an MTU of 512 asked for (`BleChangeMTURequest`).
  PairFree does the same (`EnvelopeGattLink`). Until 0.17.0 it connected once with 10 s and asked for the MTU before
  discovery: the MeloBuds Pro of issue #67 (Xiaomi phone, Android 16) never answered that one connection, while the
  same model answered every read on an Android 17 phone (issue #64).
- **PeatsAudio's company id:** PeatsAudio's copy of the library notes the company id as `0x522C`,
  but QCY's app uses `0x521C` (`BuildConfig.CompanyID`).

## 3. Characteristics and packets

| Characteristic | Use |
|----------------|-----|
| `00001001` | Commands: write packets |
| `00001002` | Settings: read, or notify; packets with the earbuds' reports |
| `00000007` | Version: read; ASCII on some models, else 3 bytes (6: left, then right) |
| `00000008` | Battery: read or notify; three bytes as in the advert |
| `0000000B` | EQ: the preset id, then a signed gain per band, written raw |
| `0000000D` | Key table: pairs of key and action, written raw |

QCY's app subscribes to every characteristic of the service that notifies.

**Packets** on `1001` and `1002`: `FF`, the length of everything after it, then items, each its id,
its value's length and its value. One packet can hold several items. Item `FE` with one byte asks for
that item, and the earbuds then report it on `1002`. They also report changes made on the earbuds.

`data/qcy/commands.json` lists the items from QCY's `DataBean`. The ones PairFree uses:

| Item | Name | Value |
|------|------|-------|
| `06` | In-ear detection | 01 on, 02 off |
| `09` | Game mode | 01 on, 02 off |
| `0C` | Noise mode, older models | one byte (section 5) |
| `10` | Sleep mode (touch controls off) | 01 on, 02 off |
| `12` | Status light | 01 on, 02 off |
| `14` | Timed power off | the minutes set and the minutes left, two bytes each, low first; 65535 set, or none left, is off. A write is the minutes and two zeros (`PowerManagerDataBean`). QCY's app lists 15, 30, 60 and 90 minutes or the user's own time; **0 turns the earbuds off at once** (its power-off button), so PairFree never sends it. The models whose control panel has `auto_off_timer` (`sleep_timer` in `devices.json`); the panel's `repeat` is how often QCY's app reads the time left, in ms |
| `16` | Balance | 0 left to 100 right, 50 centre |
| `17` | Noise setting | mode, scene, value (section 5) |
| `23` | LDAC | 01 on, 02 off |
| `24` | Two devices | 01 on, 02 off |
| `27` | Dynamic EQ | 01 on, 00 off on the panels that list it (02 elsewhere; see Switch values) |
| `2A` | Wind noise detection | 01 on, 02 off |
| `2C` | Wearing detection | on (01) or off (02), the music action, the noise action, and on some models the tone (OpenQCY: the N70's in-ear detection) |
| `2D` | Spatial audio | 01 on, 02 off |
| `40` | Adaptive volume | 01 on, 02 off |
| `FE` | Request | the item to report |

**List-picking rows (2026-11-13):** panel rows of type 1000 or 111 that give a list: the music mode (item `2E`, cmdid 46: music `01`, gaming `03`, movie `04`; four models) and the touch
sensitivity (cmdid 51, so item `33`: normal `2D`, medium `26`, high `34`; eight models; QCY's panel says it takes effect after a restart). The value is one byte, read with the request item and
written as the item with that byte; item `33` is newer than 4.0.7's `DataBean`, so its layout is the panel's (`hasValue`, keys as hex bytes), not code read. `tools/import_qcy_panels.py --choices` adds them.
The newer QCY app (QCY 4.2.1, `com.qcymall.googleearphonesetup`) is packed with 360 Jiagu, and its decompile holds only the loader (checked 2026-12-08). **QCY Audio**
(`com.qcy.audio.google`, another app for the newer models) is not packed. Version **1.2.2** (versionCode 122, base.apk SHA-256 `857018dabe11d18c25f2807c528c2c6037c81bdee75af047020495d59aee2d0c`)
was read on 2026-12-15 (issue #131; the reporter shared it, decompiled outside the repo), and the byte layouts of section 3.1 are checked against it. They were first **the contributor's reading of QCY Audio 1.2.3** (pull request #359);
what 1.2.2 does not have (item `66`) is still only his. The values (the head control events and actions, the AI matrix's activities, noise levels, modes and scenes, spatial audio's three modes,
the disconnect steps) also match the saved N65 panel (`server_dump/qcy/panels/32891.json`), which is QCY's own server data.

**Switch values:** QCY's app sends each switch's on and off bytes as the model's control panel gives
them (`SingleSwitchItemView.switchChange` sends the row's `sub_items` bytes as they are). Quicky did not keep those bytes;
QCY's own panels (fetched 2026-11-04) do: on is always 01, and off is 02 on most rows but 00 on every dynamic EQ (`27`), wind
noise (`2A`), spatial audio (`2D`) and adaptive volume (`40`) row and on the LDAC and two-device rows of the newer panels.
Since 2026-12-06 (issue #190) `zero_off` in `data/qcy/devices.json` lists, per model, the items whose panel writes off as 00
(`tools/import_qcy_panels.py --switches`, 50 models); the others keep QCY's 02, as OpenQCY writes. PeatsAudio's library wrote
LDAC and two devices as 01 and 00. A report of 01 is on, anything else off (`BoolDataBean`). PairFree asks for the item again 3 s
after each write, so the screen shows what the earbuds hold.

**Dynamic EQ (item 27, issue #190; checked 2026-12-17):** the N65's panel lists it as layout 13, item cmdid 39, with sub_items `27 01 01`
(on, boolVal true) and `27 01 00` (off, false), so its off byte is 00. PairFree asks item 27 on opening (QcySession's items -> `fe0127` in RCSP's
custom command on the N65), reads `01` as on, and writes `FF 03 27 01 01` or `FF 03 27 01 00`, carried inside the custom command as `27 01 01` and
`27 01 00`. QCY 4.0.7 `SingleSwitchItemView.switchChange` and QCY Audio 1.2.2 `ItemViewSwitch` send those same bytes (the panel's sub_items and
`DataBean.getCmdData(39, 1/0)`); neither app reads the switch back after writing, and PairFree leaves the EQ untouched when it connects. The N65
report holds `27: 01`. Why the user's N65 showed it off after a restart is not settled by the code; a device report taken while PairFree shows it off
settles it (`data/completeness.json`, `qcy-n65-adaptive-eq-not-kept`).

**LDAC and two devices (2026-12-06, issue #190):** 19 models' panels note that LDAC turns dual or multi-device connection off, or
that two devices turn LDAC off (`ldac_excludes_multipoint`). QCY's app sends only the switch turned and the earbuds restart; PairFree
does the same, shows the other switch off at once and reads both back. A MeloBuds N65 (2.0.11) does it both ways, as its user found.

### 3.1 The rows of the newer QCY Audio app (issue #190; checked against 1.2.2 on 2026-12-15)

Read from `com.qcy.audio.google` (1.2.3 by the contributor, 1.2.2 by us) and checked with a MeloBuds N65 (vendor id 807B, firmware 2.0.11) over RCSP's custom command; a read
is item `FE` with the item to report, as section 3. Every value below is one byte unless said otherwise. A model is asked for one of these rows only when its panel
has the row (the flags `head_control`, `ai_anc`, `spatial_audio`, `game_config`, `disconnect_power` and `find_tone` of `data/qcy/devices.json`, set by
`tools/import_qcy_panels.py --flags`: 2, 4, 2, 8, 61 and 180 models); `phone_list` (items `4D`, `4F` and `66`) is set by hand on the two N65s. Item numbers here are hex; QCY Audio writes them in decimal (its `77` is `4D`, its `101` is `65`). A model that is
unknown is asked for everything. The saved N65 capture (`data/qcy/reports/N65_807B_2.0.11.txt`) was taken with PairFree 0.24.0, before these rows were asked, so
the test vectors for them (`QcyTest`) are the contributor's, from his own earbuds; none is a capture we hold.

| Item | Name | Value |
|------|------|-------|
| `50` | Head control | `01` on, `00` off. Item `51` holds pairs of event and action: event `01` is a double nod and `02` a shake, action `00` none, `01` answer, `02` reject. QCY writes one pair and reads `51` back. |
| `54` | AI noise cancelling | five bytes: status, noise scene, mode, sub scene, value. Status `04` is off, `00` detection running, `01` to `03` standing, walking, running. QCY turns it on with `00 00 00 00 00 01` and off with `04 00 00 00 00 01`; the last byte is its touch index. |
| `55` | AI matrix, default | nine entries of five bytes, `status, noise scene, mode, sub scene, value` (45 bytes): the matrix QCY's reset returns. |
| `56` | AI matrix in use | the same 45 bytes; a write of five bytes changes one entry, as `QCYConnectManager.setAIANCConfig` does. Noise scenes are `00` low, `01` medium, `02` high; a mode is the same packed noise value as item `17` (section 5). The app's editor offers transparency 1 to 6 (default 4) on the N65; the N65 of pull request #359 (firmware 2.0.11) turns noise control off below 3, so PairFree offers 3 to 6 there (needs-report). |
| `5A` | AI preview | `01` enters, `03` leaves; `02, mode, scene, level` previews a cell while QCY's matrix screen is open. blocked: a listening preview needs a screen that stays open, and PairFree writes the matrix as rows instead; checked: AIAncConfigActivity and AiAncConfigVM (QCY Audio 1.2.2) enter preview when the matrix editor opens and leave when it closes, so nothing else sends `5A`. |
| `5B` | Spatial audio | `01` off, `02` fixed, `03` head tracking. |
| `4A` | Game mode | two bytes: game mode `01`/`00`, then game sound effects `01`/`00`. QCY's gameModePro screen writes both and reads them back. |
| `1F` | Disconnect power | minutes without a connection, two bytes low first; `FFFF` never. The old table called this STANDBY and never sent it; the panels' "Disconnect and power off" row (61 models, the N65s included) offers 5, 10, 30 and 60 minutes and never (`0500`, `0A00`, `1E00`, `3C00`, `FFFF`). Shown only on those models. |
| `10` | Sleep mode | the panels of the older app call it **Sleeping Mode** (96 of them, the N65's too): `FF03100101` on, `FF03100102` off, and "touch control will be banned after Sleeping Mode is activated". So the off byte is `02` and `zero_off` does not apply. QCY Audio 1.2.2 calls the same item `touchEnable` (gesture control, `TouchBTNVM.setTouchEnable`: it writes `01`/`00` and reads `01` as touch enabled), the opposite on `01`. The two vendor sources disagree; PairFree keeps the older panel's reading (sleep mode) until earbuds settle it, except on a QCY Audio model its table lacks (the C50i, issue #131), where the only app is QCY Audio and the row is left out, and every switch is written 01 on and 00 off as QCY Audio's `ItemViewSwitch` does (`data/completeness.json`, qcy-n65-item-10-sleep-or-touch). |
| `4D`/`4F` | Phone list and status | the paired phones (`4D`: a count, then each entry's length, status, address and name; status `02` or `03` connected, `04` connecting) and a phone's status (`4F`: address, status; `10`/`11` the list being sent, `07` ignored, `00`/`02` a failed connect, `01`/`03`/`05`/`08` done, `04` maximum, `06` busy, `09` fail). Written as `[action, address]`: `01` connect, `02` delete, `03` disconnect (`MultiConfigVM`, `QCYDeviceManager.setPhoneBTAction`). QCY's app blocks a connect while a phone is connecting and allows three connected phones, two with LDAC on; PairFree does the same, shows the names, offers the three rows, and reads `4D` again after a status. Neither item goes in a device report. |
| `66` | Pair a new phone | `01` starts, `00` ends; the outcome comes back as item `66`. PairFree offers this as a button on the Device tab once the earbuds have answered `66` or `4D`, and asks first (starting pairing mode can drop the phone PairFree is talking over). Not in QCY Audio 1.2.2 (checked: its whole decompile), so it is the contributor's reading of 1.2.3 alone. |
| `65` | Noise button cycle | the modes the noise button cycles: triples of mode, scene and level with no count, `FF FF FF` for the earbuds' own (`BtnAncCfgVM`, `BtnANCConfigDataBean`). The row (`btnAncCfg`) is in the app's panel for the A30 (32893) only: anti-wind `01 04 00`, adaptive `01 05 00`, outdoor `01 03 02`, commuting `01 02 02`, indoor `01 01 02`, off `02 00 00`, transparency `03 01 04`, voice `03 02 00`. PairFree shows one switch per mode there (at least one stays on). The N65 panels have no such row. |
| `53` | Eco Mode (`powerSavingMode`) | `01` on, `00` off; the A30. |
| `57` | Bass boost (`bassEnhancement`) | `01` on, `00` off; the C50i's panel. |

**The strength of noise control.** The app's slider writes item `17` as mode, scene, level over each panel's `minLevel` to `maxLevel`: cancelling scenes 0 to 2 (outdoor, commuting, indoor on the N65; anti-wind and adaptive have none), transparency 1 to 6. PairFree's rows cover those ranges, so the app has nothing finer. The transparency mode's voice switch (`voiceCmdId` 0x030100) writes level 0 of that mode. The A30's panel in QCY Audio names cancelling scene 1 indoor and 3 outdoor, while PairFree's A30 table (from the server panel) names 1 noisy and 3 indoor; the N65's panel names 1 outdoor and 3 indoor.

**Ids of QCY Audio that are not built:** `function_all.json` also lists 57 white noise, 45 space audio, 44 in-ear check, 51 touch sensitivity, 88 hearing safety, 92 voice detection, 93 disconnect warning, 95 privacy mode pro, 96 LE Audio, 99 THX EQ and 100 dialogue perception (decimal). blocked: each model's rows come from QCY's server panel, and no panel PairFree holds lists them; checked: the bundled `function_*.json` debug panels and the saved server panels.

The **fit test** (`11`) and **find my earbuds** (`75`) are as section 8: the fit test's start is `11 01 01 01`, its result status `02` with the
left and right fit; find my earbuds has no earbud command at all, and QCY's app plays a looping sound on the phone (`FindEarphonePlayer`, a loud
tone whose volume climbs to the phone's maximum). PairFree offers the same phone sound. **Firmware upgrade** is left out on purpose: PairFree
never sends firmware traffic.

**Never sent:** reset `01`, clear pairing `02`, factory reset `03`, test mode `0D`, rename `18`, photo
`1E`, restart `25`, key reset `26`, TWS `34`, clock `3E`, alarm `3F`, find my earbuds `4B` (it has no earbud
command), and anything for firmware updates.

## 4. Touch controls

The key table on `000D` is pairs of key and action (`KeyFuncDataBean`). Keys and actions follow
Quicky's tables:

- **Keys:** 1 left tap, 2 right tap, 3 and 4 double tap, 5 and 6 triple tap, 9 and 10 hold.
- **Actions:** 0 none, 1 play or pause, 2 previous, 3 next, 4 voice assistant, 5 volume up, 6 volume
  down, 7 game mode.

QCY's app takes each model's numbers from its control panel. PairFree offers the gestures the panel
lists, with the panel's actions whose names match that table; "ANC mode" has no number there and is
left out. A write is the one key and its action, two bytes, as QCY's app writes a button (`ControlerPanl`: a key's `cmdBytes` are its
event id and the action; `QCYConnectManager.setKeyFunction` sends them, then reads the table back). Until 2026-12-06 PairFree wrote the
whole table, as OpenQCY does, and a T18 (1.0.98, issue #125) kept its old triple tap and hold whatever was picked.

## 5. Noise control

QCY's control panels pack each noise state as one number: `mode << 16 | scene << 8 | value`.

- **Packed values above `0xFF`:** sent as item `17` with the three bytes.
  - Mode 1 is noise cancelling, with these scenes:

    | Scene | Name | Value |
    |-------|------|-------|
    | 1 | indoor | strength 0-2 |
    | 2 | commuting | strength 0-2 |
    | 3 | noisy | strength 0-2 |
    | 4 | anti-wind | — |
    | 5 | adaptive | — |

    The panels name scenes 1 and 3 the other way round on some models; PairFree goes by each model's
    panel.
  - Mode 2 is off.
  - Mode 3 (on two models 4) is transparency, with a level in the value (up to seven). The N65's (807B) 2.0.11 takes `030103` to `030106` (four levels) and turns noise control off for lower values, so its table starts at `030103` (the contributor's reading on his earbuds, 2026-12-12); the 807E has not been tried and keeps its panel's `030100`. The AI matrix's transparency cells hold the value byte, and a cell's level 1 is the low byte of the model's first level (at least 1: the panel's AI row runs 1 to 6).
  - QCY's app sends transparency at scene 1, value 0 as scene 2 (`QCYHeadsetClient.setNoiseMode`).
- **Older models:** one byte, sent as item `0C`: `0x02` off, `0x41`-`0x43`, `0x51`-`0x53`, `0x61`-`0x63`
  and `0x71` the scenes, `0xA0`-`0xA6` transparency.

OpenQCY's N70 writes (`data/qcy/test_vectors.json`) are adaptive `01 05 00`, indoor `01 01 02`,
commuting `01 02 02`, noisy `01 03 02` and anti-wind `01 04 00`.

PairFree shows off, cancelling and transparency on the shared control where the model has all three,
a switch where it has two, then the scene, its strength and the transparency level.

## 6. JieLi models

84 models are on JieLi chips. They advertise as the others do (section 2), and PairFree finds them the
same way, but their settings go through JieLi's RCSP over another GATT service. Most of what QCY's app
sends there is QCY's own items (section 3), so PairFree reads and writes them as for the other models
and only changes how they travel (`QcyJieliSession`). The newer models (vendor ids with bits `0x8070`,
`isNewJLDevice`, 5 models: `jieli_custom` in `data/qcy/devices.json`) take more of them as QCY's items.

**Service** `0000A002-…`: write `00000001`, notify `00000002`.

**Frame** (`jl_bt_rcsp`'s `BasePacket`): `FE DC BA`, a flags byte, the opcode, the parameters' length
(two bytes, high first), the parameters, `EF`. Bit 7 of the flags marks a command, bit 6 that an answer
is wanted. A command's parameters start with its sequence number; an answer's with a status (0 success)
and the sequence number of the command it answers. A frame can span several notifications.

| Opcode | Name | Use |
|--------|------|-----|
| `03` | Target info | 4-byte mask of attributes, then the platform (0). PairFree asks only for attribute 5, the firmware version: two bytes, one digit per nibble (`1.2.3.4`). JieLi's SDK reads it on every connection. |
| `C0` | Set attributes | length-type-value attributes (the length counts the type) |
| `C1` | Get attributes | 4-byte mask, bit *n* for attribute *n*; the answer is length-type-value attributes |
| `C4` | Earbuds ask | the earbuds' own command; QCY's app reads the settings again on the older models |
| `FF` | Custom | QCY's items as in section 3, without the `FF` and length in front |

The earbuds' own commands that want an answer get one: status 0 and their sequence number.

PairFree ignores the answer to a custom command that writes (2026-12-06, issue #190): QCY's app ignores it (`JLDeviceImpl.sendCustomCMD`
has an empty callback) and reads QCY's items only from the answers to its requests (`getCustomCMDInfo`, item `FE`) and from the earbuds'
own custom commands. A MeloBuds N65 showed the same fit result after every start while PairFree read the start's answer as a result.

**Attributes** (`C0`, `C1`) that QCY's app uses:

| Attribute | Name | Value |
|-----------|------|-------|
| 0 | Battery | three bytes as in the advert |
| 5 | Work mode | 2 game mode, 1 normal |
| 8 | In-ear detection | 01 on, 02 off |
| 10 | Sleep mode | 01 on, 02 off |
| 12 | Balance | 0 left to 100 right |

**Which goes where**, as `JLDeviceImpl` and `QCYConnectManager` send it:

| Setting | Older models | Newer models |
|---------|--------------|--------------|
| Battery | attribute 0 | item `2F`, three bytes as in the advert |
| Firmware | target info attribute 5 | item `30`, three bytes (six: left, then right) |
| Noise control | item `17` | item `17` |
| Game mode | attribute 5 | item `09` |
| Sleep mode | attribute 10 | item `10` |
| In-ear detection | attribute 8 | attribute 8 |
| Balance | attribute 12 | attribute 12 |
| Other switches | QCY's items | QCY's items |

Every JieLi model's noise values in QCY's control panels are packed ones (section 5), which QCY's app
sends only as item `17`.

**Never sent:** reboot `E7`, function `0E`, every system info `08` write except the EQ attribute (section 7), system operations `C5` (factory
reset among them), every advanced-info attribute but the settings PairFree offers (the name, `ADV_DEVICE_NAME`, is never written: renaming is left out on purpose, owner 2026-11-04), and QCY's never-sent
items (section 3) inside the custom command.

**Built 2026-11-13 (issue #35):** the touch controls and the noise control of the older panel screens. Quicky's list has none, but QCY's own panels do: 61 JieLi models' panels have the button screen as type 1 (left and right, single, double and triple touch, each action with its byte, `ANC mode` is `0A`), and four have the noise screen as type 11 (`ancindex` 1 on, 2 off, 3 transparency). QCY's app sets a key on a new JieLi device as the custom command `2B 02 <key> <action>` (`JLDeviceImpl.setBtnClickFunction`; odd keys left, even right: 1 and 2 touch, 3 and 4 double, 5 and 6 triple, 9 and 10 hold) and on an old one as the JieLi advanced-info attribute 2 with three bytes (action 0 sent as 127); the noise mode goes through JieLi's own noise mode command (`setCurrentNoiseMode`). `tools/import_qcy_panels.py --keys` reads them (touch and its `extra_actions`, since the panel gives its own byte for an action the standard table lacks: ANC mode is `0A` on some models and `0B` on others, take a picture `08`; and `jieli_noise` with each mode packed as `ancindex << 16`) and `QcyJieliSession` sends them: a key as the custom command `2B` with the key and the action on the newer models, as the key settings attribute (2: earbud, gesture 1 to 5, action) on the older ones, and the noise mode as attribute 11 (the mode, then the length and the minimum, maximum and current gain the earbuds last reported, two bytes each, high first: `NoiseMode.toData`); **the noise strength slider (2026-11-24)** is built for the two models whose panel gives a mode one (`progress` 100: the DT10 and the T13 ANC; `strength` on the mode in `data/qcy/devices.json`, `tools/import_qcy_panels.py --strength`): QCY's app writes the gain as the minimum plus the range times the percent over 100 in the noise mode attribute (`QCYConnectManager.setNoiseLevelPercent`), and `QcyJieliSession` offers it as a 0 to 100 level of the mode in use. 106 models gained their buttons, four their noise control. Not tried on real earbuds. The EQ is the older models' JieLi attribute 4 for their own-band presets and curves, and QCY's parametric items `20` and `22` inside the custom command for multi-EQ panels (section 7).

**Hold the panel does not list (2026-11-15, issue #35).** A model's panel lists the gestures QCY's app shows (`touch.gestures`), and the T13 ANC2's lists three. Its earbuds'
own key table, in the user's report of 0.12.0 (`2B: ... 09 07 0a 0a`), holds keys 9 and 10, the left and right hold (gesture 5 of the key settings attribute), with
actions `07` and `0a` (noise control). PairFree therefore offers a hold row for any model whose earbuds report a hold key, with the panel's own action list, and writes it as
it writes the other gestures; the read-back shows what the earbuds took. This goes past QCY's app (the panel is the app's own limit), on the firmware's evidence;
if a firmware ignores the write, the row reads back its old value. `QcyJieliTest.aHoldTheEarbudsReportIsOfferedEvenWhenThePanelDoesNotListIt` pins it.

## 7. EQ

QCY's app has two EQs, and each model's control panel says which (`SysEQSeted.isSupportMultiEQ`); the
panels are QCY's server data. PairFree asks for both on connecting and uses the one the earbuds answer:

- **Parametric (item `22`, older `20`):** `FE 22` asks for it; the answer is the EQ index, the master gain,
  then per band its frequency (Hz), gain and Q (hundredths of a dB and of Q, signed for the gains), two bytes
  each low first, and on item `22` a filter type. OpenQCY read and wrote it on the MeloBuds N70, which has no
  `000B`. QCY 4.0.7 reads both on a multi-EQ model (`readEQData` -> `JLDeviceImpl.getEQInfoFQG`: item 20, then 22); QCY Audio 1.2.2 reads item 22 only.
  PairFree writes the earbuds' own bands back with new gains, under QCY's custom index 255 and with a
  master gain of minus the highest gain. QCY's app computes its master gain from the bands' summed response
  (`getMaxGain`), which can be lower; minus the highest gain keeps a single band from clipping.
- **The EQ characteristic `0000000B`:** a type, then a signed gain per band in whole dB
  (`EQDataBean`), with two more bytes on some models (a game EQ type and the mode). QCY's app writes a curve of
  the user's own as type `FF` with the gains in dB (`CustomEQLayout`), plus the panel's `basedb`, which is 0
  in the panels QCY's app bundles for when it is offline (`controlpan_default`, `controlpan_jl`) and in most
  of its other bundled panels (−5 in two); Quicky did not keep it, so PairFree adds nothing. **The T18 (issue #125, checked 2026-12-17):** the T18
  (4A11, 1.0.98) has the characteristic only (panel 18961: no `q`, only Default in `sys_eq`); its report's `eq` reply is `01` followed by ten zero gains,
  and `09: 02` shows game mode off. PairFree's custom write (`FF` and the ten clamped gains on `0000000B`) is byte for byte QCY 4.0.7's
  (`CustomEQLayout.onTouchEnd` -> `setEQData(255, ...)`: the non-multi branch, `eqBaseGain` 0, `QCYHeadsetClient.setEQ`, no commit or read-back); the QCC
  guard stops UI edits only while game mode is on. What waits is a listening test and a comparison with QCY's own app from the reporter
  (`data/completeness.json`, `qcy-t18-eq-no-audible-effect`).
- **The flat curve** (2026-11-29): the panel's equalizer layout gives `freq` and, on 89 of 185 layouts, `q` per band; QCY's app writes them with a curve of
  the user's own (`setEQData` over `SysEQSeted` of the panel's custom EQ), and lets the user change frequencies (`CustomEQLayout`, `freqChangeFlags`). PairFree keeps
  them as `eq.q` and uses them as the defaults the user can change and go back to.
- **Presets** are curves in the panels (`sys_eq`: a name, a gain in dB per band, and for the parametric ones their own frequencies, Qs and filter types). QCY's app
  keeps a preset's gains in tenths of a dB (`SysEQSeted`: the panel's `eqs` times 10 into a byte array) and the earbuds' EQ characteristic carries whole dB, so what the
  earbuds take for a preset is not settled. **Since 2026-11-12** PairFree offers the 108 models' presets that sit on the model's own bands (`eq.preset_gains` in
  `data/qcy/devices.json`, from `tools/import_qcy_panels.py --presets`) as curves: selecting one writes its gains, rounded to whole dB, through the same write as the user's
  own curve. **The presets with bands of their own are built (2026-11-24)**: 87 models' panels list them (`eq.preset_params`: each preset's frequencies, gains, Qs and filter types
  from `iitType`, 255 where the panel gives none, its `id` where it has one and its `mastergain`; 540 presets). An entry in `sys_eq` without an `id` gets its place `i+1` over the full
  list, as `ControlpanelJSONManager.analyseEQJSON` does; since 2026-12-17 `tools/import_qcy_panels.py --presets` writes that into the 18 older JieLi panels that lacked them (the
  T13 ANC2's six presets now have ids 1 to 6). QCY's app writes one as the parametric EQ (`QCYConnectManager`, the task behind `setEQData`: a preset with an `id` goes under that EQ
  index with the panel's master gain; `QCYHeadsetClient.setEQWtihQFG2Type` lays out the bytes on QCY's own protocol: the EQ index, the master gain in hundredths, then seven bytes a
  band, hertz, gain and Q in hundredths, each low byte first, and the type; `setEQWtihQFG` does six bytes a band without a type), and on QCY's own protocol pads the bands up to the
  slots the earbuds reported with empty ones (frequency 0, gain 0, Q 0, type 255). On older JieLi models `JLDeviceImpl.setEQWtihQFG` and `setEQWtihQFG2` send only the bands given, with
  no padding. `QcySession.eqPreset` does the same: the earbuds' own EQ item, the preset's `id` as the index (else QCY's custom index 255), the panel's master gain (else minus the
  highest gain), padded only on QCY's own protocol; it needs the earbuds' parametric answer first and refuses a preset with more bands than slots. The
  Sound tab draws such a preset on its own bands (`BandEq.eqPresetBands`). Presets that sit on the model's own bands stay curves. Two presets that share a name on one model keep the first. Not tried on any earbuds. A characteristic that reports a preset's type is shown as an EQ whose curve is unknown.
- **Range and bands:** each model's band count, frequencies and range are in `data/qcy/devices.json` (`eq`);
  the parametric EQ uses the bands the earbuds report.
- **JieLi models:** the newer ones (`jieli_custom`) take items `20` and `22` in the custom command, so the parametric EQ goes there too. The older `jieli`
  models use both routes. A panel without top-level `q` and `freq` is not multi-EQ (`SysEQSeted.isSupportMultiEQ` false), and its EQ is JieLi's own setting, the same bytes
  as the EQ characteristic carried in RCSP's system information (**built 2026-11-15, issue #35**; read from QCY's app 4.0.7: `JLDeviceImpl.getEQInfo` and `setEQ`,
  `CommandBuilder.buildGetEqValueCmd` and `buildSetEqValueCmd`, `ParseHelper.convertToEqInfo`): the read is opcode `07` with the public function `FF` and the 4-byte mask
  `00 00 00 10` (attribute 4); the answer, and the earbuds' own notice (opcode `09`), hold the function and attribute 4: the EQ type and ten gains in signed whole dB (`FF` a
  curve of the user's own; QCY's app sends a preset as its type with the gains `7F`). The write is opcode `08`, function `FF`, attribute 4 with eleven bytes: the type, then ten
  gains padded with zeros. It is the only system information write PairFree sends (`QcyJieliSession.allowed`);
  `QcyJieliTest.theEqOfAnOlderJieLiModelIsJieLisSystemInformation` pins the bytes. A preset that is a curve on the model's own bands goes as QCY's app sends it on these
  models (`QCYConnectManager.setEQData`, `JLDeviceImpl.setEQ`: a type other than `FF` goes with every gain `7F`): the type is the preset's id, which is its place in the
  panel's list counted from 1 where the panel gives no `id` (`ControlpanelJSONManager.analyseEQJSON`), the gains ten bytes of `7F`, and the earbuds apply their own preset; the
  EQ is read back after (`QcyJieliSession.eqPreset`, `QcyJieliTest.aPresetOfAnOlderJieLiModelGoesAsItsTypeWithGainsOf7F`, `QcyPresetFramesTest`). The Sound tab still draws the
  curve the panel lists for the preset; whether the earbuds' own curve differs (a contributor reports that the T43 Buds' Heavy Bass reads back differently from the panel's curve,
  PR #404) is for a device report with the earbuds' answer (`sys 4` in the report) to settle. **The older JieLi multi-EQ panels (2026-12-17, issues #35 and #75):** a panel with
  top-level `q` and `freq` (the T13 ANC2's 18294 among them; earlier notes here wrongly called it non-multi) has `SysEQSeted.isSupportMultiEQ` true, so QCY's app reads its bands
  as QCY's parametric items `20` (32) then `22` (34) in the custom command (`readEQData` -> `JLDeviceImpl.getEQInfoFQG`) and writes them as the parametric EQ (`setEQData`: item
  `20`, six bytes a band and no types, when the panel has no top-level `iitType`, via `setEQWtihQFG`; item `22`, seven bytes a band with the panel's types, when it has one, via
  `setEQWtihQFG2`; QCY Audio 1.2.2 chooses by the first band's `irrType < 256` and reads item `22` only). PairFree now asks `fe0120` before `fe0122` on these models
  (`QcySession.start`), writes item `20` without types for panels whose presets all have type 255 (`QcySession.writeItem`), and gives presets with bands of their own their `id` (from
  1) and no padding (`QcySession.eqPreset`); a curve of the user's own goes as item `20` with the panel's frequencies and Qs, editable in the Sound tab, and needs no commit or
  read-back after it (neither QCY app sends one). `QcyJieliTest.theT13sMultiEqIsReadAndWrittenAsItem20` pins the T13 ANC2's reads, writes and preset ids; not tried on earbuds.
  The T13 ANC2's 0.8.0 and 0.17.2 reports held no answer to item `22`, the only parametric item PairFree asked then; whether the earbuds answer item `20` (as the app's read
  sequence expects) is for a device report from the new build to show.

None of this has been tried with PairFree; the N70's parametric EQ is OpenQCY's.

## 8. Built later, and what is open

- **EQ presets:** QCY's presets are built (the curves on the model's own bands 2026-11-12, the ones with bands of their own 2026-11-24, section 7); the older JieLi models' EQ was built 2026-11-15, and their multi-EQ panels' items `20` and `22` 2026-12-17.
- **Fit test (`11`), built 2026-11-24 (`QcySession.startFitTest`, `QcyFitSound`):** the 20 saved panels that carry "Fit detection" (type 110, cmdid 17, `CMDID_COMPACTNESS`) are `fit_test` in `data/qcy/devices.json` (`tools/import_qcy_panels.py --fit`). Read from QCY's app (`CompactnessActivityEarphone`, `QCYConnectManager.setCompactnessEnable`, `CompactnessDataBean`): it turns the test on with item `11` and the value `01 01 01` (off is `00 00 00`), as the custom command on JieLi models and as `FF 05 11 03 ...` on the settings characteristic otherwise, and plays its own sound through the phone while the earbuds measure; the earbuds answer item `11` with a status (2 is a result), then the left and right result: 3 good fit, 2 or 1 poor fit, anything else the test failed. PairFree sends the same, shows the result on the shared fit test screen and sends the off value once a result is in. The sound is QCY's `res/raw/compactness.m4a` (AAC, 16 kHz, 20 seconds repeating a 5-second pattern, read with an AAC decoder outside the repo on 2026-11-24): its power sits low (about 56 % below 100 Hz, 11 % from 100 to 500 Hz, 8 % from 500 to 1200 Hz, 18 % from 1.2 to 4 kHz, 2 % above) at 0.12 RMS; the clip is not shipped, and PairFree plays noise of its own with that spectrum and level (`QcyFitSound`, made from a fixed seed). Whether the earbuds' measurement accepts a sound that is not QCY's clip is not known: a user's report settles it. Not tried on earbuds.
- **The personalised listening test, built 2026-11-24 (`QcyPersonal`, `QcyPersonalTest`, `QcyPersonalScreen`; items `45`, `46` and `47`, `CUSTOM_EQ_TEST`, `MULTI_EQ_LEFT` and `MULTI_EQ_RIGHT`; `eq.personal` in `data/qcy/devices.json` from `tools/import_qcy_panels.py --presets`):** 8 models' panels (vendor ids 23872, 23874, 23877, 23879, 23880, 23881, 23883 and 23884) carry `individuation_eq` ("Personalized listening experience", id 11: eight bands from 63 Hz to 8 kHz, each with a reference level `soundDB`). QCY's app (`CustomEQEdit2Activity`) turns item `45` on, plays a tone per band to each ear in turn (`BeepTool2`), has the user raise it until it is just heard, works each ear's curve out and writes them as the left and right parametric EQs (`QCYConnectManager.setSideEQData` through `setEQWtihQFGLeft` and `Right`, the same layout as item `22`). Read in full from QCY's app 4.0.7 and ported: item `45` goes on (one byte) when the test starts and off when the screen closes; each band's tone is a steady sine of amplitude 10^(dB/20) of full scale in one earbud (`BeepTool2`), dB being the band's `soundDB` plus 5 for each step of gain (gain 0 is the reference; below 500 Hz a negative gain counts half as many, rounded toward zero); gains start at the panel's 2 and move one step at a time within -8 to 8 (two below 500 Hz when going quieter from 0 or less, or louder from below 0); a band is settled when the user hears it twice at -4 (up to 500 Hz) or -2 (above) or lower, hears it again at an unchanged gain, or fails to hear it twice at 6 or more; the screen asks band by band, left earbud first. The curves go out as items `46` (left) and `47` (right) in the layout of item `22` (EQ index 11, the master gain in hundredths, seven bytes a band: hertz, gain, Q, type) with the test's gains; the master gain is `QCYConnectManager.getMaxGain`: the test bands and the panel's preset 1 as peaking filters (RBJ) at 44.1 kHz added up in dB from 20 Hz to 20 kHz, the highest point plus half a dB set against the panel's `volumelevel` (4) and the last master gain, -10 when none is known (the earbuds' own last one is left out of the sum). QCY's app keeps the two curves on the phone and sends them again when the personalised preset is chosen in its list; the earbuds hold what was written and the phone keeps nothing. The media volume stays where the user has it, as in QCY's app; how far the tones' levels hold through another phone's output is for a user's report to show. Item `44` (`MAX_EQ_COUNT`) is read on the models that have parametric presets, and a preset with more bands than it says stays off the list of sends. Not tried on earbuds.
- **Voice language (`19`):** named in QCY's tables, but QCY's app never writes it.

**Prompt volume (`1D`, since the 2026-11-03 audit):** read on every model, since which have it is on QCY's
server; the reply is the volume and its maximum (100 when absent), and PairFree offers the whole range, where
QCY's app offers the steps its server lists. The write is `1D 01 v` on vendor id 16737 and `1D 02 v 00` on the
others (`ToneVolumeManagerActivity`).

**Power off:** QCY's app turns the earbuds off with a timed power off of 0 minutes; PairFree offers it behind a
confirmation on the models with the timer (owner, 2026-11-03).

## How QCY's app reaches a JieLi model such as the C50i (read 2026-12-03, issue #131)

Read in QCY 4.0.7 (`BleScanManager`, `QCYConnectManager`, `JLDeviceImpl`, `BluetoothSPPManager`, `JLOTAPresenter`; 4.2.1 is packed with 360 Jiagu, checked: its decompile holds only the loader stub): the app connects every JieLi model over Bluetooth LE GATT after scanning an advert under company id 0x521C (21020), service `0000A002`, never over SPP for control. It scans without a break and restarts the scan about every 20 s, and its LE address is always the scanned device's. SPP appears only in two places: JieLi OTA (it first sends the RCSP opcode `0B` over LE, then opens RFCOMM on `00001101`; firmware traffic, never sent here) and a short "nudge" (when the earbuds are classic-connected but not BLE-connected for 10 s the app opens RFCOMM on `1101` for 5 s, writing nothing for JieLi; purpose inferred). The C50i (0x807A) is a `jieli_custom` model in the app's own rule. A C50i that advertises nothing under that company id cannot be reached by QCY's app either, so PairFree's scan is already the app's route. Since 0.23.1 the scan lasts up to 20 s and the connection report says what it saw: how many adverts under QCY's company id, from how many senders, their sizes and vendor ids, and that none carried the paired address, so the next report tells apart "no adverts" from "adverts of another address". Not built, and why: connecting LE on the classic address and RCSP over SPP have no source in the app (the app never does either), and the nudge's purpose is a guess; each waits for a report that shows the earbuds' adverts.

### The C50i, settled with QCY Audio 1.2.2 (2026-12-15)

The reports of issue #131 show the scan finding an advert under vendor id **0x9073** (36979), a model no table of PairFree or of the app lists (the app takes its model list from QCY's server), and the connection then failing with no `0000A001` service. QCY Audio chooses the route from the id alone (`QCYDeviceBean`): `(id & 0xF0) == 0x70` or `id == 0x200` is a JieLi model (`isJLDevice`), and `(id & 0x8070) == 0x8070` (`isNewJL`) one that takes custom commands only, on service `0000A002`. The rule gives the protocol of every one of the 194 models in `data/qcy/devices.json`. PairFree now applies it to an id its table lacks (`QcyModels.protocolOf`), so these C50i connect as a JieLi custom-command model and are asked for everything; a model entry and panel wait for a device report. QCY Audio also scans company ids `0x071E` and `0x522C` besides `0x521C`; PairFree scans `0x521C` (and `0x522C` for the SOUNDPEATS Capsule), since no report shows a QCY advert under the others.
