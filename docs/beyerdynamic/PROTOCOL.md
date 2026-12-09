# Beyerdynamic — protocol

## 1. Transports

| Transport | Endpoint |
|---|---|
| GAIA serial port | `00001107-D102-11E1-9B23-00025B00A5A5` |
| Legacy BLE read | `62645278-5478-5278-5265-616453657474` |
| Legacy BLE write | `62645278-5478-5772-6974-6553657474` |
| Legacy battery | `00002A19-0000-1000-8000-00805F9B34FB` |
| Legacy software revision | `00002A28-0000-1000-8000-00805F9B34FB` |

`GaiaIO` opens the serial port with `createRfcommSocketToServiceRecord`. The BLE path is used by `BleHeadphoneDevice` only for products that expose the custom properties.

## 2. GAIA v1 frame

```
FF | 01 | flags | length | vendor u16 | command u16 | payload
```

- `flags` is `00` in this app; the parser rejects other values.
- `length` counts the payload.
- `vendor` is `000A` for the legacy products.
- A response has bit 15 set in the command (`command | 8000`) and its first payload byte is the status: `00` success, `01` not supported, `02` not authenticated, `03` insufficient resources, `04` authenticating, `05` invalid parameter, `06` incorrect state, `07` in progress.

### 2.1 GAIA v1 commands

| Command | Name | Use |
|---|---|---|
| `0300` | GET_API_VERSION | version handshake |
| `4001` | REGISTER_NOTIFICATION | subscribe to events |
| `4003` | EVENT_NOTIFICATION | device event |

The legacy property layer also has per-property GATT UUIDs (`LegacyProperty`): capabilities, ANC mode, auto-shutdown, custom EQ, touch, LED, multipoint, firmware, battery and voice prompts.

## 3. GAIA v3 frame

```
FF | 03 | flags | length | vendor u16 | word u16 | payload
word = feature * 512 | pdu_type << 7 | command
```

- `vendor` is `001D` for the BHP path.
- `pdu_type`: 0 command, 1 notification, 2 response, 3 error.
- `feature` 64 is BHP.
- The payload is a protobuf `BeyerMessage`; field 1 is `command`, field 2 is `seqId`, field 3 is `twsChannel`.

### 3.1 BHP commands

| Command | Name | Direction |
|---|---|---|
| 0 | READ_VERSION_INFO | read |
| 1 | READ_SETTINGS_META_INFO | read |
| 2 | READ_SETTINGS | read |
| 3 | WRITE_SETTINGS | write |
| 4 | READ_PDL_FULL | read |
| 6 | FACTORY_RESET | never sent |
| 7 | IMMEDIATE_POWEROFF | never sent |
| 10–15 | Mimi calibration and preset | outside this integration |
| 18–19 | EarPatron read/reset | outside this integration |
| 20 | PLOG counters | outside this integration |
| 21 | READ_STATUS | read |
| 22–24 | input-pattern metadata/read/write | outside this integration |
| 26–27 | custom EQ read/write | read/write |

### 3.2 BeyerSettings fields

| Field | Name | Type |
|---|---|---|
| 1 | custom headset name | string |
| 2 | voice-prompt language slot | enum SLOT_0 / SLOT_1 |
| 3 | LED dimming | enum LEVEL_0 … LEVEL_9 |
| 4 | voice-prompt global disable | bool |
| 5 | voice assistant type | enum |
| 6 | Mimi intensity | int |
| 7 | Mimi enable | bool |
| 8 | voice-prompt group disable | message |
| 9 | sidetone enable | bool |
| 10 | EQ bank | enum off, bass_boost, warm, smooth_treble, v_shape, speech, hi_fi |
| 11 | EarPatron disable | bool |
| 12 | enhancement mode | bool |
| 13 | ANC mode | enum OFF, TRANSPARENCY, ANC |
| 14 | gaming mode | bool |
| 15 | custom RGB colour | int |
| 16 | sound-activated lighting | bool |
| 17 | business mode | bool |
| 18 | stealth mode | bool |
| 19 | auto-shutdown for ANC | bool |
| 20 | auto-shutdown minutes | int |
| 21 | multipoint mode | enum SINGLEPOINT, MULTIPOINT, BARGE_IN |
| 22 | auto-pause out of ear disable | bool |
| 23 | touch out of case disable | bool |
| 24 | music volume step count | int |
| 25 | custom EQ enable | bool |

## 4. Worked headers

### 4.1 GAIA v1 GET_API_VERSION

```
FF 01 00 04 00 0A 03 00
```

No payload. The response is:

```
FF 01 00 05 00 0A 83 00 00
```

Command `8300` = response to `0300`; status `00`; version `00` in this example.

### 4.2 GAIA v3 BHP READ_VERSION_INFO

```
FF 03 00 04 00 1D 80 00
```

Feature 64, command 0, PDU command. The default `BeyerMessage` has command 0, so the payload is empty.

### 4.3 GAIA v3 BHP READ_SETTINGS

```
FF 03 00 06 00 1D 80 02 08 02
```

Word `8002` = feature 64, PDU command, command 2. Payload `08 02` = protobuf field 1 varint 2 (`command = READ_SETTINGS`).

### 4.4 GAIA v3 BHP READ_STATUS

```
FF 03 00 06 00 1D 80 15 08 15
```

Word `8015` = feature 64, command 21. Payload `08 15` = command 21.

### 4.5 GAIA v3 BHP response header

```
FF 03 00 04 00 1D 81 15
```

Word `8115` = feature 64, PDU response (bit 7 of the low byte), command 21. A real response carries the protobuf result after the header.

## 5. Checksums

GAIA v1 and v3 have no checksum. The length byte is the only delimiter; the app reads exactly `length` bytes after the eight-byte header.
