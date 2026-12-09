# Redmi / Xiaomi RCSP protocol

This is the Xiaomi variant of JieLi RCSP used by the Xiaomi Earbuds app (`com.mi.earphone` 1.32.0i). It is close to the JieLi RCSP that PairFree already speaks for QCY, with a Xiaomi authentication step and Xiaomi config IDs.

## 1. Transport

The app opens a Classic Bluetooth RFCOMM channel. It probes these SDP UUIDs in order:

| Name | UUID | Use |
|---|---|---|
| MIUI (primary) | `0000FD2D-0000-1000-8000-00805F9B34FB` | RCSP control channel |
| Serial Port (SPP) | `00001101-0000-1000-8000-00805F9B34FB` | fallback |
| XiaoAI | `00001101-0000-1000-8000-008584d01810` | voice-assistant fallback |

The RFCOMM channel number is assigned by SDP, not fixed. On a Redmi Buds 6 Play the `FD2D` service was channel 6; on a Redmi Buds 6 Lite it was 29. The plain SPP channels were also open on the 6 Play but did not carry the RCSP session. A channel that accepts a connection and then stays silent is not the RCSP endpoint.

The same buds also expose BLE. The app's BLE fallback uses service `0000AF00-0000-1000-8000-00805F9B34FB`, write characteristic `0000AF05-...`, notify characteristic `0000AF06-...`, and on some models the alternate pair `0000AF07-...` / `0000AF08-...`. The settings path in this document is the Classic RFCOMM one.

Audio runs independently over A2DP/HFP. The control channel is not the audio link.

## 2. Frame

```
FE DC BA | flags | opcode | length u16 BE | payload[length] | EF
```

- No checksum and no byte stuffing. Scan for `FE DC BA`, read the 16-bit length, then expect `EF`.
- `flags` bit 7: 1 = command (phone to buds), 0 = response.
- `flags` bit 6: 1 = sender wants a response.
- `flags` bits 0-2: target app id.

Payload by direction:

```
command : sequence u8 | [vendor sub-opcode u8 if opcode == 0x01] | parameters
response: status u8 | sequence u8 | data
```

`status`: 0 success, 1 failure, 2 unknown command, 3 busy, 4 no resource, 5 checksum, 7 parameter error, 9 not supported.

Target app ids from `BasePacket.ID_PKG_MAP`:

| id | owner |
|---|---|
| 0 | XiaoAI, case, earphone |
| 1 | `com.xiaomi.bluetooth` (MIUI Bluetooth stack) |
| 2 | `com.xiaomi.wearable` |
| 3 | `com.milink.service` |
| 4 | `com.mi.earphone` (the earphone app) |
| 5 | `com.xiaomi.finddevice` |

Authentication runs under app id 1. Device-config traffic runs under app id 4. The buds' responses may echo a different app id; do not pattern-match responses on it.

A frame can span several RFCOMM reads. Read the length before waiting for `EF`.

## 3. Session start and authentication

The session starts with two framed opcodes:

```
phone -> buds : 0x50 command, app 1, payload 01 | challenge[16]
buds  -> phone: 0x50 response, status 00, payload 01 | transform(challenge)[16]
phone -> buds : 0x51 command, app 1, payload 01 00
buds  -> phone: 0x51 response, status 00
```

After the `0x51` success, `0xF2` / `0xF3` config commands are accepted. `01` is the protocol version. `00` in the last byte of `0x51` is `pairResult` success; `01` is failure.

The buds may also start their own `0x50` command with a 16-byte challenge. The phone answers with a `0x50` response whose data is `01 | transform(challenge)[16]` and then sends `0x51` with `01 00`. A client must answer both directions.

The app has a legacy unframed path in `BluetoothAuth` that writes `00 | random`, `01 | result`, and `02 | "pass"`. On the tested Redmi Buds that path is not used: every byte on the control channel is an RCSP frame. The framed `0x50` / `0x51` exchange is the one to implement.

### The transform

The transform is implemented in the native library `libxm_bluetooth.so`. The Java layer calls three native entry points:

| Symbol | Role |
|---|---|
| `function_E1test` | takes a 6-byte address, a 16-byte challenge, a 16-byte key and an output buffer; its result is discarded |
| `function_E21` | takes the same address and challenge; this is the transform whose output is used |
| `function_xiaomi` | calls `function_E1test`, then `function_E21` |

`function_E21` overwrites its output with an address-derived pattern before mixing, so the `function_E1test` result never reaches the answer. The whole transform is `function_E21`.

The app always passes the same fixed 6-byte placeholder address and a fixed 16-byte factory key. Neither value is reproduced here: the key is vendor material and the package must not carry keys. The key is the 16 bytes at `.data 0xa6b0` in `libxm_bluetooth.so`; `setLinkKey` overwrites that buffer but has no caller in the decompiled tree. The placeholder address is at `.data 0xa6c0`. The real Bluetooth address is not used.

The transform structure, in prose:

1. Build a 16-byte initial state as `address || address || address[:4]`.
2. Copy the 16-byte challenge, XOR byte 15 with `0x06`, and expand it into a 272-byte round schedule.
3. Run eight mixing rounds over the 16-byte state and the schedule, then combine with the last 16 schedule bytes.

The schedule expansion is 16 rounds. It keeps the 16-byte key at schedule bytes 0-15, seeds an 8-bit checksum with the XOR of `key[i] ^ key[i+8]` for `i` 0-7, rotates the 16-byte state and the checksum left by 3 each round, forms a 17-byte window from the rotated state plus the checksum byte, and writes 16 bytes from a 256-byte expansion table at `.rodata 0x970` plus the window.

The mixing rounds use:

- the schedule block at `32 * round` for the first combine;
- a bit mask `0x9999` that selects XOR versus addition per byte, and selects one of two 256-byte substitution tables at `.rodata 0xa70` and `.rodata 0xb70`;
- the schedule block at `32 * round + 16` for the second combine, with the opposite XOR/addition sense;
- an unrolled 16-byte linear mixing block of `b[i] + 2 * b[j]` butterflies modulo 256;
- on round 2 only, a combine with the saved initial state;
- after the eight rounds, a combine with the schedule at `0x100`.

A validated implementation of this transform, recovered from the same native library and checked against recorded hardware answers, is in the MIT-licensed `creeperkafasi/redmi-buds-linux` project (`src/auth.rs` and `python/xiaomi_auth.py`, commit `e8a9b48`). The three known answers are repeated in `vectors.json`. The tables and the factory key stay in the app/reference; they are not copied into this package.

## 4. Target info and battery

`GET_TARGET_INFO` (0x02) request parameters are a 4-byte big-endian attribute mask; `FF FF FF FF` asks for all. The response data is a list of attributes:

```
length u8 (= 1 + value length) | type u8 | value
```

Types observed:

| Type | Meaning |
|---|---|
| 0 | product name, UTF-8 |
| 1 | version, four bytes, one decimal digit per nibble |
| 2 | single quantity |
| 3 | VID / PID, two 16-bit values; `GetTargetInfoResponse` keeps them as `vendorID` and `productID` |
| 5 | mandatory-upgrade flag |
| 6 | uboot version |
| 7 | multi-battery |
| 8 | codec type |
| 9 | power mode |
| 10 | function key |
| 11 | hot word |
| 12 | charset |
| 13 | colour |
| 14 | spatial-audio type |
| 15 | virtual-surround type |
| 16 | bulk-data support |

Battery type 7 is three bytes in the order left, right, case. Each byte is `bit 7 = charging`, `low 7 bits = percent`. `0xFF` means the value is not available. The case byte is only meaningful while the buds sit in the case; when they are worn the firmware may report `0xFF` and the app hides the case column. Type 2 is a separate single quantity and is not the three-cell row the app shows.

`GET_DEVICE_RUN_INFO` (0x09) uses the same request mask and attribute shape. Its type 0 is the EDR address, type 1 the BLE address, and type 11 a status byte for ANC, EDR, power, TWS role and auto-play. PairFree does not need the addresses.

## 5. Device config

`GET_DEVICE_CONFIG` (0xF3) parameters are a sequence byte followed by one or more 16-bit big-endian config ids. The response is a sequence of config TLVs:

```
length u8 (= 2 + value length) | type u16 BE | value
```

`SET_DEVICE_CONFIG` (0xF2) uses the same TLVs after the sequence byte. `NOTIFY_DEVICE_CONFIG` (0xF4) sends TLVs from the buds.

Special case: type 52 uses `FF | type u16 | length u16 | value` instead of the normal three-byte prefix. This is the big-data transfer config and is not used by PairFree.

An unknown config id answers with a one-byte `00`. A write to an unknown id also answers success and is silently ignored. A feature is supported only when a written value reads back changed; a read alone proves nothing.

Config ids used by the settings in this package:

| Id | Name | Value |
|---|---|---|
| 2 | gesture click set | repeated `[setType, leftAction, rightAction]` triples; setType 1 double, 2 triple, 3 long-press, 4 single, 5 slide |
| 3 | auto-answer | one byte, 00 off, 01 on |
| 4 | dual connection / multipoint | one byte, 00 off, 01 on |
| 7 | sound effect / EQ preset | one byte, preset id |
| 9 | find device | `[state, deviceType]`; state 01 ring, 00 stop; deviceType 1 left, 2 right, 3 both |
| 10 | long-press noise cycle | two bytes, one bitmask per side; bit 0 off, bit 1 noise cancelling, bit 2 transparency |
| 11 | noise state and level | `[mode, level]`; mode 0 off, 1 noise cancelling, 2 transparency |
| 29 | spatial audio | one byte bitfield: bit 7 on, bits 6-5 preference, bit 4 head tracking, bit 3 virtual surround |
| 37 | automatic noise | one byte, 00 off, 01 on |
| 41 | adaptive sound | one byte, 00 off, 01 on |
| 47 | low latency / game mode | one byte, 00 off, 01 on |
| 55 | custom EQ | sub-command format, see `controls.json` |
| 60 | ear-canal fit test | one byte open flag; read returns left and right fit values |
| 62 | ear-canal detection exists (capability) | one byte, 00 or 01 |
| 72 | adaptive volume | one byte, 00 off, 01 on; `DeviceConfigAdaptiveVolume` writes 1 for on and 0 for off |
| 83 | dongle gesture | two bytes `[setType, action]`; not the earbud gesture id |
| 102 | smart noise status | read-only status |
| 112 | recording config | recording feature, not implemented |
| 113 | recording gesture | recording feature, not implemented |
| 114 | case sound list | case feature |
| 115 | case sound config | case feature |
| 116 | case sound set | case feature |

Other ids from `DeviceConfigIdConstantKt` are listed in `OPEN.md`. They are used by models or screens outside the tested pair.

### In-ear detection is not config 62

Config 62 is `EAR_CANAL_DETECTION_EXIST`: a capability byte, not the switch. The switch is a **vendor TLV on `SET_TARGET_INFO` (0x08)**:

```
length u8 = 02 | type u8 = 06 | value u8
00 on, 01 off
```

The app writes the inverse of the UI switch (`!isOpen ? 1 : 0`). It reads the state from `GET_DEVICE_RUN_INFO` (0x09): `GetDeviceRunInfoResponse.autoPlay` is 0 when wear detection is on and 1 when it is off.

### Noise control is not a config write

The mode is sent as a **vendor TLV on `SET_TARGET_INFO` (0x08)**:

```
length u8 = 02 | type u8 = 04 | value u8
00 off, 01 noise cancelling, 02 transparency
```

The firmware answers success and mirrors the new mode into config id 11 by itself. Writing config id 11 alone stores the value and changes what a read returns, but does not move the audio path. The level byte is the second byte of config id 11; the app writes it through config id 11 after the mode is already set. Treat the level as an opaque model- and firmware-specific value.

### Gestures

Config id 2 is a list of triples. The app's slot types are 1 double, 2 triple, 3 long-press, 4 single and 5 slide. A write sends one triple; `FF` leaves a side untouched. The app's action values are 0 voice assistant, 1 play/pause, 2 previous, 3 next, 4 volume up, 5 volume down, 6 noise cancellation, 8 none, 9 take photo, 10 record audio, 11 adjust volume, 12 AI Subtitles and 13 previous/next song. Not every model supports every action; the firmware answers `not_supported` or ignores unsupported values.

### Equalizer

Config id 7 is one byte. The app's labels are:

| Value | Label |
|---|---|
| 0 | Balanced sound |
| 1 | Enhance voice |
| 5 | Enhance bass |
| 6 | Enhance treble |
| 7 | Boost volume |
| 10 | Custom |
| 11 | Classic |
| 12 | Audiophile |
| 13 | Decrease bass |
| 14 | Harman AudioEFX |
| 15 | Harman Master |
| 16 | Standard mode |
| 17 | Outdoor mode |
| 18 | Underwater mode |

The per-model list comes from Xiaomi's server catalogue, not from a table in the app. Values 2-4 and 8-9 are accepted by some firmware but have no app label and no model that uses them.

## 6. Worked frames

All frames below are phone-to-buds unless marked response.

### 6.1 GET_TARGET_INFO

Request all attributes, sequence 1, app 4, response wanted:

```
FE DC BA C4 02 00 05 01 FF FF FF FF EF
```

`C4` = command (0x80) + response wanted (0x40) + app 4. Length 5 = sequence 1 + mask 4.

### 6.2 GET_DEVICE_CONFIG for EQ, noise cycle and noise state

Ask config ids 7, 10 and 11, sequence 1:

```
FE DC BA C4 F3 00 07 01 00 07 00 0A 00 0B EF
```

Length 7 = sequence 1 + three 16-bit ids.

### 6.3 SET_DEVICE_CONFIG for Enhance bass

Config id 7 value 5; TLV length 3 = type 2 bytes + value 1 byte; sequence 1:

```
FE DC BA C4 F2 00 05 01 03 00 07 05 EF
```

Length 5 = sequence 1 + TLV 4 bytes.

### 6.4 SET_TARGET_INFO for noise cancelling

Vendor TLV type 4 value 1; sequence 1:

```
FE DC BA C4 08 00 04 01 02 04 01 EF
```

Length 4 = sequence 1 + TLV 3 bytes.

### 6.5 AUTH_CHECK

Version 1, challenge `385c2aecb03bfb32af3c54ec18db5c02`, sequence 1, app 1, response wanted:

```
FE DC BA C1 50 00 12 01 01 38 5C 2A EC B0 3B FB 32 AF 3C 54 EC 18 DB 5C 02 EF
```

Length 18 = sequence 1 + version 1 + challenge 16.

The recorded response for this challenge is:

```
FE DC BA 01 50 00 13 00 01 01 99 A1 67 82 B8 E0 5D F0 00 09 9B C2 CB 34 17 BF EF
```

Length 19 = status 1 + sequence 1 + version 1 + response 16.

### 6.6 AUTH_SEND_CALC_RESULT

Version 1, pairResult 0, sequence 1, app 1, response wanted:

```
FE DC BA C1 51 00 03 01 01 00 EF
```

Length 3.

### 6.7 Target-info response with battery

An abridged response with name `Redmi Buds 6 Play`, version `20 22 20 22`, battery `e4 e4 32` (left 100 % charging, right 100 % charging, case 50 %):

```
FE DC BA 04 02 00 20 00 01 12 00 52 65 64 6D 69 20 42 75 64 73 20 36 20 50 6C 61 79 05 01 20 22 20 22 04 07 E4 E4 32 EF
```

The three attributes are `12 00 <17-byte name>`, `05 01 20 22 20 22` and `04 07 E4 E4 32`. The payload length is 32.

### 6.8 Device-config response for Enhance bass

Status 0, sequence 1, config id 7 value 5:

```
FE DC BA 04 F3 00 06 00 01 03 00 07 05 EF
```

Length 6 = status 1 + sequence 1 + TLV 4.
