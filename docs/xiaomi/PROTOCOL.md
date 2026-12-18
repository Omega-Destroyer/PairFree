# Xiaomi, Redmi and POCO earbuds: protocol notes

Source: the Xiaomi Earbuds app 1.39.0 (`com.mi.earphone`), decompiled outside the repository (jadx), read first; the research package of pull request #296 (YoannDev90) and the hardware captures it quotes from creeperkafasi/redmi-buds-linux (MIT) came after, as a check. Where the two differ, section 9 says so and `docs/UPSTREAM.md` records it.

## 1. What the app is

`com/xiaomi/aivsbluetoothsdk` is the Bluetooth engine (Jieli's RCSP with Xiaomi's opcodes; the class names are kept), `com/mi/earphone/bluetoothsdk` is Xiaomi's settings layer (one class per config item under `setting/function`), and `com/mi/earphone/settings` is the screens. The app keeps no list of models: which product has which function is a database filled from Xiaomi's server by vendor and product id (`DeviceConfigDao.getDeviceConfig`), and the equalizer modes and noise levels a model offers come from the same data (`SoundEffectData`, `NoiseExtra.getLevels`). PairFree calls no server, so it asks the earbuds (section 6) and offers every mode the app names.

## 2. Transport

Classic Bluetooth serial (RFCOMM). The app tries the service `0000FD2D-0000-1000-8000-00805F9B34FB`, then `00001101-0000-1000-8000-008584D01810`, then the standard serial port (`ua/i.java`); `XiaomiSpec.open` does the same. The channel number is assigned by SDP. The app also reaches the same frames over Bluetooth LE (service `AF00`, write `AF05`, notify `AF06`); the route for it is an open item (registry: `xiaomi-le-transport`).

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
| 0x08 | SET_TARGET_INFO (vendor items `[length, type, value]`) | the noise mode only: `02 04 <0 off, 1 noise cancellation, 2 transparency>` |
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

A write goes out only for a known item with a value in range, and is read back. A model without an item answers with a single byte (the research package's capture), which shows nothing.

Each remaining item has an entry in the registry (`data/completeness.json`, ids `xiaomi-gestures`, `-custom-equalizer`, `-model-features`, `-find-device`, `-spatial-audio`, `-noise-cycle`, `-fit-and-wear`, `-le-transport`); none is a blocker.

## 7. Never sent

Reboot (0x03), every firmware update command (0xE1 to 0xE7, 0xC1 to 0xC4 log upload), and anything not in section 5. `XiaomiSession.allowed` is a closed list.

## 8. What was tried on real earbuds

Nothing by PairFree. The research package's captures (a Redmi Buds 6 Play and a Redmi Buds 6 Lite) confirm the frame, the handshake and the target-info answer; the config layouts come from the app's code only.

## 9. Where the app and the research package differ

- The package's per-model feature lists (`anc`, `eq_presets`, `gestures`) are marked recorded from public names; the app holds no such list (section 1), so PairFree takes a model's items from the earbuds' answers instead.
- The package says the raw handshake is dead on the tested earbuds; the app contains it. PairFree follows the captures.
- The package's gesture action values start with 0 for the voice assistant; the app's `GestureType` list starts at 1 (play/pause). To settle when the gestures are built (`xiaomi-gestures`).
- The noise mode as written by SET_TARGET_INFO, the noise levels, the equalizer mode and the handshake frames agree between the app and the package.
