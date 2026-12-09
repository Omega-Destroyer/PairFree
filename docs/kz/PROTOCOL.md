# KZ — protocol

## 1. Transports

| Path | Service | Write | Notify |
|---|---|---|---|
| JieLi BLE | `0000AE00-0000-1000-8000-00805F9B34FB` | `0000AE01-0000-1000-8000-00805F9B34FB` | `0000AE02-0000-1000-8000-00805F9B34FB` |
| JieLi SPP | `00001101-0000-1000-8000-00805F9B34FB` | socket | socket |
| Qualcomm GAIA | the GAIA client's service | GAIA characteristic | GAIA characteristic |

The app connects to the BLE service first and falls back to SPP (`BluetoothConstant`).

## 2. JieLi RCSP frame

All multi-byte integers are big-endian.

```
FE DC BA | flags | opcode | length u16 | payload | EF
```

- `flags` bit 7 means request; bit 6 means a response is wanted.
- `length` counts the payload only.
- `payload` for a request is the sequence byte, then the command's own fields.
- `payload` for a response is the status byte, the sequence byte, then the command's own fields.

The same frame is used by the Redmi research package; KZ's JieLi SDK is the same SDK with a different product table.

### 2.1 Target info — `0x03`

Request payload: `sequence u8`, `mask u32`. Mask `FF FF FF FF` asks for all attributes. Reply attributes are `length u8 | type u8 | value`; the type table is `AttrAndFunCode.ATTR_TYPE_*`.

### 2.2 System info — `0x07` / `0x08`

Read request: `sequence u8`, `function u8`, `mask u32`.
Write request: `sequence u8`, `function u8`, then one or more attributes `length u8 | type u8 | value`.

`function` is `FF` for the public group. The mask is one bit per attribute. The attributes used by the app:

| Type | Name | Value |
|---|---|---|
| 0 | Battery | one byte per battery |
| 1 | Volume | one byte, 0–100 |
| 4 | Equalizer | mode byte + ten signed gain bytes |
| 7 | Light | vendor light-control record |
| 11 | High and bass | two bytes |
| 13 | Current noise mode | nine-byte `VoiceMode` |
| 14 | All noise modes | list of nine-byte `VoiceMode` records |
| 21 | Adaptive ANC | one byte, 0/1 |
| 27 | Dual connection | one byte, 0/1 |

`VoiceMode` is `mode u8`, `left max u16`, `right max u16`, `left current u16`, `right current u16`.

### 2.3 Other commands

| Opcode | Name | Use |
|---|---|---|
| `0x03` | target info | identity, firmware, supported functions |
| `0x07` | get system info | every readable setting |
| `0x08` | set system info | every writable setting |
| `0x0E` | function | media keys and EQ-next |
| `0x19` | search device | find the earbuds |
| `0x06` | disconnect classic | never sent |
| `0xE1`–`0xE7` | OTA | never sent |
| `0x22` / `0x23` | format / delete | never sent |

## 3. Qualcomm GAIA path

The app embeds the standard Qualcomm GAIA client. The Qualcomm bridge exposes game mode, aptX Adaptive, LDAC and the main settings. Its commands are not reproduced here because no Krio capture exists. PairFree already has a GAIA v2/v3 implementation; the KZ integration should reuse it once a capture confirms the vendor ID and the feature table.

## 4. Worked frames

All values are hexadecimal.

### 4.1 Get target info

```
FE DC BA C0 03 00 05 01 FF FF FF FF EF
```

`C0` = request with response, `03` = target info, length `0005`, sequence `01`, mask `FFFFFFFF`.

### 4.2 Get battery

```
FE DC BA C0 07 00 06 01 FF 00 00 00 01 EF
```

`07` = get system info, function `FF`, mask bit 0.

### 4.3 Set volume to 0x20

```
FE DC BA C0 08 00 05 01 FF 02 01 20 EF
```

Attribute `02 01 20` = length 2, type 1 (volume), value `20`.

### 4.4 Set noise mode to Noise reduction

```
FE DC BA C0 08 00 0D 01 FF 0A 0D 01 00 00 00 00 00 00 00 00 00 EF
```

Attribute `0A 0D` = length 10, type 13, then nine bytes: mode `01`, four zero 16-bit fields. A real write keeps the maxima and current levels read from the device.

### 4.5 Battery reply

```
FE DC BA 00 07 00 06 00 01 04 00 64 64 32 EF
```

Status `00`, sequence `01`, attribute `04 00 64 64 32` = length 4, type 0, three batteries 100/100/50.

## 5. Checksums

There is no checksum. The frame ends with `EF`; `FE`, `DC`, `BA` and `EF` are the only framing bytes. A payload containing `EF` is not escaped, so the parser must use the length field.
