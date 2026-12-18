# Xiaomi, Redmi and POCO earbuds: protocol notes

Source: the Xiaomi Earbuds app 1.39.0 (`com.mi.earphone`), decompiled outside the repository (jadx), read first; the research package of pull request #296 (YoannDev90) and the hardware captures it quotes from creeperkafasi/redmi-buds-linux (MIT) came after, as a check. Where the two differ, section 9 says so and `docs/UPSTREAM.md` records it.

## 1. What the app is

`com/xiaomi/aivsbluetoothsdk` is the Bluetooth engine (Jieli's RCSP with Xiaomi's opcodes; the class names are kept), `com/mi/earphone/bluetoothsdk` is Xiaomi's settings layer (one class per config item under `setting/function`), and `com/mi/earphone/settings` is the screens. The app keeps no list of models: which product has which function is a database filled from Xiaomi's server by vendor and product id (`DeviceConfigDao.getDeviceConfig`), and the equalizer modes and noise levels a model offers come from the same data (`SoundEffectData`, `NoiseExtra.getLevels`). PairFree calls no server, so it asks the earbuds (section 6) and offers every mode the app names.

## 2. Transport

Classic Bluetooth serial (RFCOMM). The app tries the service `0000FD2D-0000-1000-8000-00805F9B34FB`, then `00001101-0000-1000-8000-008584D01810`, then the standard serial port (`ua/i.java`); `XiaomiSpec.open` does the same. The channel number is assigned by SDP. The app also reaches the same frames over Bluetooth LE (service `AF00`, write `AF05`, notify `AF06`, MTU 512, `BluetoothConstant` and `RCSP.DEFAULT_PROTOCOL_MTU`). `XiaomiSpec.open` falls back to that GATT service on the classic address when the serial channels fail or the earbuds are LE only, as Dell's does, with no scan (the second pair of characteristics, AF07 and AF08, belongs to one product, the Anbei Jieli, which is not a Xiaomi earbud).

## 3. Frame

`FE DC BA` | flags | opcode | length (2 bytes, big endian) | payload | `EF`.

Flags: bit 7 a command, bit 6 the sender wants an answer, the low bits the app the frame is for (1 the handshake, 4 the earphone app's settings). A command's payload starts with a sequence number; an answer's with a status (0 success; the research package lists 1 failure, 2 unknown command, 3 busy, 4 no resource, 5 checksum, 7 parameter error, 9 not supported) and then the sequence number it answers (`va/f.E` builds, `va/f.z` parses).

## 4. Handshake

The app authenticates every connection (`BluetoothAuth`, started for every serial and LE device). Two forms exist in the app: raw bytes (`00 | random`, `01 | result`, `02 "pass"`) and the framed commands `AUTH_CHECK` (0x50) and `AUTH_SEND_CALC_RESULT` (0x51) under app 1. The captures in the research package show the framed form on real Redmi Buds 6 Play and 6 Lite; the raw form does not appear, so PairFree speaks the framed one.

```
phone -> buds : 0x50 command, app 1, payload seq | 01 | challenge (16)
buds  -> phone: 0x50 answer, status 0, seq | 01 | transform(challenge) (16)
phone -> buds : 0x51 command, app 1, payload seq | 01 00
buds  -> phone: 0x51 answer, status 0
```

The earbuds may start their own 0x50 with a challenge; it is answered with the same transform and followed by a 0x51 `01 00`.

**The transform needs no secret.** It is Bluetooth's legacy E21 key function (SAFER+ Ar', Core specification Vol 2 Part H 6.2) with the challenge as the key (its last byte xored with 6) and the six placeholder bytes `11 22 33 33 22 11` (never the device's address; `libxm_bluetooth.so` `function_E21` is always given them) repeated to 16 as the plaintext. The library also holds a 16-byte vendor key in its data section, which only feeds `function_E1test`; its result is overwritten before it is returned, so it never reaches the answer. `XiaomiAuth` is written from the specification and the library's disassembly (outside the repository) and `XiaomiTest` checks it against three answers recorded from real earbuds. Nothing from the library is in the repository.

## 5. Opcodes

| Opcode | Name | PairFree |
|---|---|---|
| 0x02 | GET_TARGET_INFO (a 4-byte mask, all ones for everything) | read |
| 0x03 | REBOOT | never sent |
| 0x08 | SET_TARGET_INFO (vendor items `[length, type, value]`) | `02 04 <0 off, 1 noise cancellation, 2 transparency>` the noise mode; `02 02 <0 or 1>` voice detection; `02 06 <1 off, 0 on>` wear detection (the app inverts it: the earbuds' wear monitor value 0 means on) |
| 0x09 | GET_DEVICE_RUN_INFO (a 4-byte mask, all ones) | read; the answer lists `[length, type, value]`: 3 EDR status, 4 power mode, 5 vendor data (the same kind of list, type 2 is voice detection, 1 on), 6 TWS role, 9 noise state, 10 wear monitor |
| 0x50, 0x51 | AUTH_CHECK, AUTH_SEND_CALC_RESULT | the handshake |
| 0xF2 | SET_DEVICE_CONFIG (sequence, then items) | the items in section 6 |
| 0xF3 | GET_DEVICE_CONFIG (sequence, then ids of 2 bytes) | read |
| 0xF4 | NOTIFY_DEVICE_CONFIG (the earbuds announce changed items) | taken and acknowledged |
| 0xE1 to 0xE7 | firmware update | never sent |

An item is `[length = value size + 2, id (2 bytes, big endian), value]`; one with no value is ignored. The answer to GET_TARGET_INFO is a list of `[length = value size + 1, type, value]`: 0 name, 1 version (decimal digits, one per nibble), 3 vendor and product id (Xiaomi's is `2717`), 7 the batteries (left, right, case; bit 7 charging, the rest the percentage, 255 unknown).

## 6. Config items

Built (`XiaomiSession`):

| Id | Item | Layout |
|---|---|---|
| 11 | Noise state and level | state (0 off, 1 noise cancellation, 2 transparency), level (noise: 0 balanced, 1 light, 2 deep, 4 wind resistance; transparency: 0 regular, 1 enhance voice, 2 enhance ambient sound, 3 enhance voice+). The mode is written with SET_TARGET_INFO, the level with this item while its mode is in force (`FunctionConfigImpl.updateNoise` and `noiseLevel`) |
| 7 | Equalizer mode (the app's "sound effect") | one byte: 0 balanced, 1 voice, 5 bass, 6 treble, 7 volume, 11 classic, 12 audiophile, 13 less bass, 14 Harman AudioEFX, 15 Harman Master, 16 standard, 17 outdoor, 18 underwater (10 is the custom curve) |
| 54 | Scene rendering | 0, or 1 and a mode (1 standard, 2 music, 3 video, 4 game, 5 audio book) |
| 3, 36, 37, 47, 58, 59, 72 | Auto answer, virtual surround, automatic noise cancellation, low latency, prompt sounds, personalised noise reduction, adaptive volume | one byte, 0 or 1 |
| 2 | Touch controls | triples `[slot, left action, right action]`, slot 1 double, 2 triple, 3 long, 4 single, 5 slide; a write names one slot and puts 255 on the side it leaves. Actions (`GestureType`): 0 voice assistant, 1 play/pause, 2 previous song, 3 next song, 4 volume up, 5 volume down, 6 noise cancellation on/off (the long press then cycles the modes of item 10), 7 game mode, 8 none, 9 take photo, 10 record audio, 11 adjust volume, 12 AI subtitles, 13 previous/next song. Which actions a slot offers on a model is the app's server data (`data/xiaomi/products.json`); a product the list lacks is offered every named action |
| 10 | Which modes the long press cycles | two bytes (left, right), bits 1 off, 2 noise cancellation, 4 transparency; a write puts 255 on the side it leaves and keeps one bit at least |
| 4, 41 | Dual connection, adaptive sound | one byte, 0 or 1 |
| 9 | Find my earbuds | `[state, side]`, state 1 play and 0 stop, side 1 left, 2 right, 3 both; the app warns the user to take the earbuds out first (`device_settings_find_play_warn`), so the action asks first |
| 12 | In the ear, in the case | one byte, read only: bit 0 right in the case, bit 1 left in the case, bit 2 right worn, bit 3 left worn |
| 13 | Answer calls automatically after | `[on, seconds]`; the app offers off, 5, 10, 15 seconds and keep on (255) |
| 29 | Spatial audio | one byte: bit 0 spatial audio, bits 1 and 2 preference (0 high quality, 1 low latency), bit 3 head tracking, bit 4 virtual surround (item 36's own switch is the one PairFree shows); a write rebuilds the byte and keeps the bits it does not own |
| 55 | Custom equalizer | the report is `[1, mode, max dB (0 means 10), min, id, name length, name, band count]` then per band a frequency (2 bytes) and a gain (one byte; 128 and over is a negative gain of 128 minus the byte). The write `[1, 10, 1, 1, 1, 0, count]` and the bands (the gain below zero written as its size plus 128) sets the curve, `[4, 1, 1, 1]` resets it; neither is followed by a mode select. The bands, their frequencies and the range come from the report, and `BandEq` shows them on the Sound tab. The earbuds keep the curve, so it is not written again on connect. Item 55 with `[1, mode]` selects a mode (PairFree selects through item 7) and `[5, 1, 1, count, bands]` previews a curve (PairFree writes the curve only) |
| 60, 61, 62 | Ear tip fit test | 62 is 1 when the earbuds have it; writing `[1]` to 60 starts the test, the earbuds announce `[left, right]` in 61 (1 fits, 2 does not) and the app ends the test with `[0]`, which PairFree does after the first result. The phone plays a low-frequency sound while the earbuds measure (the app's `fitness_detect`, a 10 second track whose energy sits at 60 to 100 Hz); PairFree plays the sound it made for QCY, whose spectrum is also low-frequency, and the fit test is shown as unconfirmed until a user reports it |
| 84 | Swim pool length | `[1]` 25 m, `[2]` 50 m, or `[255, length (2 bytes), minimum (2), maximum (2)]` for a length of the user's own; PairFree writes 25 m and 50 m and shows an own length as it is |
| 161 | Prompt sound volume | one byte (current), or four bytes (current, recommended, maximum, minimum) on earbuds that report a range; PairFree shows the slider only with the four |

A write goes out only for a known item with a value in range, and is read back. A model without an item answers with a single byte (the research package's capture), which shows nothing.

The app's other items are the registry's `xiaomi-further-config-items` (`data/completeness.json`), with the layouts read so far. The app's product and function list (which model has which function) is `DeviceService.getDeviceConfigList`, `@Secret(loginPolicy 3)`: it needs no Xiaomi account. On 2026-12-18, with the owner's explicit exception to the rule on app credentials, it was fetched once by a script outside the repo (three requests in all to `us.tws.wear.xiaomiwear.com`, the first two answered `data type not valid` on the encrypting route, the third accepted on the plain route), using the app's fixed `auth_key` cookie and its HMAC signature. Raw reply stays in `server_dump/` (git-ignored). `data/xiaomi/products.json` keeps only functional facts of its 26 products: name, model code, vendor and product ids, and per function id the `click_action` list of each touch slot, `noise_ctrl` (1 off, 2 noise cancellation, 3 transparency), `tws_gear` levels, mode, sound effects (the firmware-specific lists joined) and scenes; no pictures, URLs, colours or sale codes, and no key or cookie. `XiaomiProducts` is generated from it; once the earbuds report their vendor and product ids, the session shows only the rows, touch actions, noise levels, effects and scenes the product lists (function ids from `Function.java`: 2001 virtual surround, 2002 to 2005 spatial audio, 2006 and 2016 sound effects, 2008 adaptive sense, 2009 scene rendering, 2017 adaptive volume, 2021 notification volume, 3002 wear detection, 3004 dual connection, 3005 voice control, 3008 auto pick call, 3011 low latency, 3012 personalised noise, 4001 to 4006 and 4011 touch slots, 5001 find, 8001 swim length). A product the list does not hold keeps every row the earbuds answer. Not known: the meaning of `click_action` 14, 15 and 16, which are outside the app's `GestureType` names, so they are never offered; checked: GestureType.java lists 0 to 13 only (registry `xiaomi-model-features`).

## 7. Never sent

Reboot (0x03), every firmware update command (0xE1 to 0xE7, 0xC1 to 0xC4 log upload), and anything not in section 5. `XiaomiSession.allowed` is a closed list.

## 8. What was tried on real earbuds

Nothing by PairFree. The research package's captures (a Redmi Buds 6 Play and a Redmi Buds 6 Lite) confirm the frame, the handshake and the target-info answer; the config layouts come from the app's code only.

## 9. Where the app and the research package differ

- The package's per-model feature lists (`anc`, `eq_presets`, `gestures`) are marked recorded from public names; the app holds no such list (section 1), so PairFree takes a model's items from the earbuds' answers instead.
- The package says the raw handshake is dead on the tested earbuds; the app contains it. PairFree follows the captures.
- The package's gesture action values start with 0 for the voice assistant. The app agrees: its `GestureType` has 0 (the voice assistant, `WAKEUP_XIAOAI`) and also 11 (adjust volume), which the first reading of the app missed; PairFree offers 0 to 13.
- The noise mode as written by SET_TARGET_INFO, the noise levels, the equalizer mode and the handshake frames agree between the app and the package.
