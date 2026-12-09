# Beyerdynamic — protocol

## 1. Routes and transports

MIY chooses one of two routes per model. `BdHeadphone` builds the model object with a default `TransportProtocol`; `LegacyHeadphoneRepository` opens a legacy device for `SPP` and `BHP` goes through `BhpHeadphoneRepository` and `GaiaV3FeatureBHP`.

| Models | Route | Transport | Service |
|---|---|---|---|
| Amiron wireless, Aventho wireless, Lagoon ANC | legacy property protocol | RFCOMM SPP | `00001101-0000-1000-8000-00805F9B34FB` |
| Blue BYRD (2nd generation), Blue BYRD ANC (2nd generation), Xelento wireless (2nd generation), Free BYRD | GAIA v3 BHP (feature 64) | RFCOMM SPP | `00001107-D102-11E1-9B23-00025B00A5A5` |

The legacy models also expose a BLE compatibility path: custom characteristics `62645278-5478-5278-5265-616453657474` (read) and `62645278-5478-5772-6974-6553657474` (write), plus standard battery `00002A19-...` and software revision `00002A28-...`. `BleHeadphoneDevice` uses that path when the model connects over BLE.

The classes that settle the route are `BdHeadphone$Amiron`, `BdHeadphone$Aventho` and `BdHeadphone$LagoonAnc` (all default to `TransportProtocol.SPP`), `BdHeadphone$BlueByrd2`, `BdHeadphone$BlueByrd2Anc`, `BdHeadphone$Xelento2` and `BdHeadphone$FreeByrd` (all default to `TransportProtocol.GAIA_BHP`), `LegacyHeadphoneRepository` (SPP -> `SppHeadphoneDevice`), and `SppInterface` (`SPP_UUID` is `00001101-...`).

## 2. Legacy property protocol (Amiron, Aventho, Lagoon ANC)

`SppHeadphoneDevice` asks `SppInterface` for a property. `SppService` builds the frames:

```
55 | length u16 (big-endian) | service id u8 | payload | AA
```

- `length` counts the service id, the payload and the trailing `AA`.
- Service discovery is `55 00 06 00 00 AA`.
- A read is `55 00 06 <service id> 00 AA`.
- A write is `55 <length> <service id> <payload> AA`.
- The reply has the same frame. The first payload byte is the service id; for a write the second is the written length (the acknowledgement check in `SppInterface.checkAck`).

Aventho is the one model whose reader skips unknown bytes until it finds `55` (`SppInterface.seekStartByte` is true for `BdHeadphone.Aventho`).

### 2.1 Property ids

The service id is the `LegacyProperty.SubProperty` id. The properties used by the three legacy models:

| Id | Property | Value |
|---|---|---|
| 13 | Equalizer | one byte: bit 3 enabled, bits 0-2 preset |
| 15 | LED brightness | one byte, level |
| 16 | Voice prompts on/off | one byte |
| 17 | Voice prompts language | one byte |
| 18 | Voice prompts group | one byte of group bits |
| 19 | Sidetone gain | two bytes |
| 20 | Factory reset | one byte, never sent |
| 21 | Gyro sensor | one byte |
| 22 | Light guide colour | three bytes |

`LegacyProperty.Companion.invoke` maps `BdProperty.AncMode` to `UnsupportedOperationException` (cases 1-30 throw), and `assets/capabilities.json` has no `AncMode` entry for Amiron, Aventho or Lagoon ANC. The app therefore has no legacy ANC read or write for these three; their ANC is controlled on the headphones, not over this protocol.

### 2.2 Equalizer (property 13)

`LegacyProperty.SubProperty.Equalizer` has id 13 and a 3-byte payload. The third byte is the value:

| Bits | Meaning |
|---|---|
| bit 3 | enabled |
| bits 0-2 | preset: 0 Original, 1 Bass boost, 2 Warm, 3 Smooth treble, 4 V shape, 5 Speech |

Values 6 and 7 read back as Original. The same table is in `EqualizerPreset` and `EqualizerState`; `assets/capabilities.json` lists `Equalizer` for Amiron, Aventho and Lagoon ANC (versions 1315, 1315 and 1315).

## 3. GAIA v3 BHP (Blue BYRD 2nd gen., Blue BYRD ANC 2nd gen., Xelento 2nd gen., Free BYRD)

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
| 10-15 | Mimi calibration and preset | outside this integration |
| 18-19 | EarPatron read/reset | outside this integration |
| 20 | PLOG counters | outside this integration |
| 21 | READ_STATUS | read |
| 22-24 | input-pattern metadata/read/write | outside this integration |
| 26-27 | custom EQ read/write | read/write |

### 3.2 BeyerSettings fields

| Field | Name | Type |
|---|---|---|
| 1 | custom headset name | string |
| 2 | voice-prompt language slot | enum SLOT_0 / SLOT_1 |
| 3 | LED dimming | enum LEVEL_0 ... LEVEL_9 |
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

### 3.3 Product ids

`BdHeadphone.valueOf` reads `BeyerVersionInfo.ModelInfo.SoftwareVariant`:

| SoftwareVariant | Value | Model |
|---|---|---|
| `BlueByrd2` | 1 | Blue BYRD (2nd generation) |
| `BlueByrd2_ANC` | 2 | Blue BYRD ANC (2nd generation) |
| `Xelento2_Wireless` | 3 | Xelento wireless (2nd generation) |
| `FreeByrd` | 4 | Free BYRD |

The other variants (`Space` 5, `SpaceMax` 6, `TWS24` 7, `TWS24_PRO` 8, `Headset` 0) are built as `BhpGeneric`. Amiron, Aventho and Lagoon ANC have no numeric id: `BdHeadphone.byName` matches their Bluetooth name and `assets/capabilities.json` supplies the capability set.

## 4. GAIA v1 (firmware upgrade only)

`GaiaV1Message` is still present for the VM upgrade commands (`GAIA_COMMAND_VM_UPGRADE_CONNECT`, `..._CONTROL`, `..._DISCONNECT`). It is not the legacy settings route.

```
FF | 01 | flags | length | vendor u16 | command u16 | payload
```

- `flags` is `00`; the parser rejects other values.
- `length` counts the payload.
- `vendor` is `000A` in the upgrade messages.
- A response has bit 15 set in the command (`command | 8000`) and its first payload byte is the status: `00` success, `01` not supported, `02` not authenticated, `03` insufficient resources, `04` authenticating, `05` invalid parameter, `06` incorrect state, `07` in progress.

## 5. Worked headers

### 5.1 Legacy SPP equalizer read

```
55 00 06 0D 00 AA
```

Service id `0D` is property 13. The reply is `55 <length> 0D <3 value bytes> AA`.

### 5.2 Legacy SPP equalizer write

```
55 00 08 0D 0D 09 AA
```

`length` is 8 (service id + three value bytes + trailing `AA`); `0D 09` is the value: enabled (bit 3) with preset 1 (Bass boost).

### 5.3 GAIA v3 BHP READ_VERSION_INFO

```
FF 03 00 04 00 1D 80 00
```

Feature 64, command 0, PDU command. The default `BeyerMessage` has command 0, so the payload is empty.

### 5.4 GAIA v3 BHP READ_SETTINGS

```
FF 03 00 06 00 1D 80 02 08 02
```

Word `8002` = feature 64, PDU command, command 2. Payload `08 02` = protobuf field 1 varint 2 (`command = READ_SETTINGS`).

### 5.5 GAIA v3 BHP READ_STATUS

```
FF 03 00 06 00 1D 80 15 08 15
```

Word `8015` = feature 64, command 21. Payload `08 15` = command 21.

### 5.6 GAIA v3 BHP response header

```
FF 03 00 04 00 1D 81 15
```

Word `8115` = feature 64, PDU response (bit 7 of the low byte), command 21. A real response carries the protobuf result after the header.

### 5.7 GAIA v1 GET_API_VERSION

```
FF 01 00 04 00 0A 03 00
```

The response is `FF 01 00 05 00 0A 83 00 00`: command `8300`, status `00`, version `00`.

## 6. Checksums

The legacy SPP frame, GAIA v1 and GAIA v3 have no checksum. The length field is the only delimiter; the app reads exactly that many bytes after the header (or after the length field for SPP).
