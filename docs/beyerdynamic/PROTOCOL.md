# Beyerdynamic Bluetooth protocols

Static analysis of both reference XAPKs. The [model matrix](MODELS.md) ties retail models to their app and transport. The [settings notes](SETTINGS.md) cover EQ and buttons. The packet examples are derived from serializers and await accessory validation.

| App | Android application ID | Version | XAPK SHA-256 |
| --- | --- | --- | --- |
| MIY beyerdynamic | `com.beyerdynamic.android` | 2.10.0.1928 (75c4aeb), build 1928 | `719f20acf2030194b7e8b553df0a8a7ae24e894f78f6191df4b035a0f896204c` |
| beyerdynamic | `com.beyerdynamic.app` | 3.1, build 43 | `7bb18c433737a77c7b787e51b16bae658c9066d0c293bec9f8b61329a7008ff0` |

Both archives contain a base APK and configuration splits. JADX 1.5.6 recovered application classes from both bases. Kotlin metadata names many MIY classes. The newer APK has obfuscated classes and some incomplete decompilation. Class references are specific to these builds.

## MIY legacy property protocol

The legacy models default to classic Bluetooth RFCOMM at `00001101-0000-1000-8000-00805f9b34fb`. MIY offers a BLE compatibility mode. Both routes address the same property UUIDs. BLE discovers GATT characteristics and uses those UUIDs directly. SPP discovers a live mapping from property UUIDs to service IDs.

| Operation | Request |
| --- | --- |
| Discover table | `55 00 06 00 00 AA` |
| Read | `55 00 06 <service ID> 00 AA` |
| Write | `55 <total length u16 BE> <service ID> <value> AA` |

Length includes the complete packet. Discovery response bodies start with two bytes of access flags and one service ID, followed by a UUID and terminator. Flag `0080` means readable and `0040` writable. ID `FF` ends discovery. A two-byte UUID and a 128-bit UUID with only its first two bytes set both map to the corresponding Bluetooth SIG UUID. The property reader removes the service ID and uses the declared length. PairFree accepts property replies with or without a trailing `AA` and uses the known field width to preserve a value that ends in `AA`. The write ACK checks the first two body bytes for service ID and write byte count. Aventho wireless seeks `55` past leading bytes. Accumulate and bound the declared frame before decoding.

| Property | Characteristic UUID |
| --- | --- |
| Battery | SIG `2A19` |
| Serial number | SIG `2A25` |
| Software revision | SIG `2A28` |
| Manufacturer | SIG `2A29` |
| Universal property read | `62645278-5478-5265-6164-536574740000` |
| Universal property write | `62645278-5478-5772-6974-655365747400` |

Read a universal property by writing `00 00 <property ID u16 BE>` to Universal property write, then reading Universal property read. Write a property by sending its ID u16 BE followed by its value to Universal property write. Serialize the write-then-read pair as one transaction.

| Universal ID (decimal) | Property |
| --- | --- |
| 2 | Voice prompts on/off |
| 3 | Voice prompt language |
| 7 | LED brightness |
| 8 | Light Guide color |
| 9 | Voice assistant on/off |
| 10 | Gyro tracking on/off |
| 11 | Voice prompt groups |
| 12 | Sidetone gain |
| 13 | EQ state and preset |

Boolean properties use `0` or `1` after the ID. The prompt group mask has power `01`, battery `02`, connection `04`, codec `08`, and ANC `10`. Dedicated properties also exist for touch sensitivity, EarPatron and Mimi. Discovery and firmware gates determine availability.

Evidence is in `SppInterface`, `SppService`, `SppServiceRecord`, `LegacyHeadphoneDevice`, `LegacyProperty`, `GATTCharacteristic`, `PairingActivityModel` and `assets/capabilities.json`.

## MIY BHP over Qualcomm GAIA

RFCOMM UUID `00001107-d102-11e1-9b23-00025b00a5a5`. MIY starts with `FF 01 00 00 00 0A 03 00`. After the reply's GAIA status byte, the next byte is the GAIA version. MIY uses it to route Beyer Headphone Protocol (BHP) messages.

- GAIA v1 BHP uses vendor `2E50` and a 16-bit command number. A GAIA response sets `8000` on that number and prepends a GAIA status byte to the response payload.
- GAIA v3/v4 BHP uses vendor `001D` and feature `40`. The command word is `(feature << 9) | (packet type << 7) | command`. Type `0` is command, `1` notification, `2` response, `3` error.
- MIY sends `FF <version> 00 <payload length u8> <vendor u16 BE> <word u16 BE> <payload>`.

BHP uses protobuf. An ordinary read starts with `chunk_id_read = 0` (bytes `18 00`). The optional header (outer field 1) has command (field 1), sequence (2) and TWS channel (3). Explicit TWS polls can target right `0` or left `1`. A response can include its own result (field 4). The response additional-data message (field 2) can name the next chunk in its field 1. Once the respective transport is selected, first version read examples are `FF 01 00 02 2E 50 00 00 18 00` and `FF 03 00 02 00 1D 80 00 18 00`.

| Command (decimal) | Operation | Outer payload field |
| --- | --- | --- |
| 0 | Read version and capabilities | 5 |
| 1 | Read settings metadata | 7 |
| 2 / 3 | Read / write settings | 6 |
| 4 | Paired devices | 8 |
| 10 / 11 | Start / stop Mimi calibration | See `BhpMimiInteractions` |
| 12 / 13 | Upload / commit Mimi profile | 10 / 11 |
| 14 / 15 | Read / invalidate Mimi profile | 12 for profile info |
| 18 | Read EarPatron | 14 |
| 20 | Read listening statistics | 13 |
| 21 | Read status | 15 |
| 22 / 23 / 24 | Read gesture metadata / read mapping / write mapping | 17 / 16 / 16 |
| 26 / 27 | Read / write custom EQ | 18 |

Version fields 1, 2 and 3 carry protocol info, firmware info and model info. Within protocol info, field 1 is the supported-command mask (test bit equal to command ID), field 2 is the maximum downstream size and fields 3/4 are protocol major/minor. Status fields include battery percent (2), peer connected (20), TWS role (21), A2DP codec (30), active ANC mode (32), physical state (33), and temporarily disabled features (36). Gate controls on advertised commands, settings field presence and ranges or mode masks from metadata.

Evidence is in `GaiaIO`, `GaiaV1Message`, `GaiaV3Message`, `GaiaV3Client`, `BhpInteractor`, `BhpProtosExtensionsKt`, `BhpHeadphoneRepository` and `BhpProtos`.

### MIY hearing profiles

The hearing test uses `HTENativeWrapper` from `libhte-native-lib.so` for measurements. The Mimi SDK fetches a fitted preset through `UpdateUpDownPresetsUseCaseImpl` and `PersonalizationApiClient`. `ApiClientModule` attaches `AuthInterceptor` to the Retrofit client and the interceptor adds the user's bearer token. `SoundProfileController.updatePreset` decodes the returned Base64 payload, decodes the hex preset ID and pads it to 16 bytes. It installs the preset only when the accessory reports a different ID.

- Legacy `LegacySoundProfile.install` writes and verifies a zero-filled 16-byte preset ID, then writes and verifies the new ID. It writes the preset bytes in 20-byte pieces to `MIMI_PROFILE` and writes the sum of the unsigned payload bytes to `MIMI_CHECKSUM`. `GATTCharacteristic` lists the UUIDs and the SPP service table resolves the corresponding IDs.
- BHP `BhpMimiInteractions` splits the payload at the device's reported maximum profile chunk size. Command 12 sends outer field 10 with data (1), offset (2), and total length (3, set to 196 by MIY). After these replies, command 13 sends outer field 11 with the ID (1) and CRC-32 (2) computed over the complete payload followed by the ID.

Blocked by the server authentication rule. The SDK classes above show how MIY obtains the payload and passes it to the accessory. PairFree offers enable and intensity for existing profiles when the device reports the controls.

## beyerdynamic 3.1 control protocol

The current app uses its own command IDs and byte payloads across two implementations.

| Route | RFCOMM UUID | Framing |
| --- | --- | --- |
| Custom SPP | `54943f52-bdfd-48a0-855a-3b5471a6b4ab` | App writes version-4 frames |
| GAIA SDK | `54943f52-bd0d-48a0-855a-3b5471a6b4ab` | Qualcomm GAIA SDK vendor `2E50`, feature `11` |
| VERIO 200 fallback | `00001101-0000-1000-8000-00805f9b34fb` | Same GAIA plugin via standard SPP UUID |

Custom SPP uses `FF 04 <flags> <payload length> 2E 50 <word u16 BE> <payload> [xor]`. The word is `0x2200 | (packetType << 7) | commandID`. The packet types match those above. Flag `02` changes length from u8 to u16 BE. Flag `01` adds one byte equal to the XOR of preceding frame bytes. The transmit serializer uses the length flag above 255 bytes and leaves the checksum flag clear.

The discovery probe sends device-type read and waits up to two seconds for the response after setup. The first unsigned payload byte specifies the model ID. The empty custom SPP query is `FF 04 00 00 2E 50 22 00`. A synthetic response for AMIRON 300 is `FF 04 00 01 2E 50 23 00 02`. The setup has a notification-subscription command with payload `11`. The GAIA SDK negotiates the link and sends the same typed payloads under feature `11`.

Evidence is in `Z5.AbstractC1975m` (UUIDs), `p044d6.l/u` (socket and device probe), `androidx.lifecycle.Z` (stream codec), `p274w5.E/H/J/L/C` (command IDs and serialization), `p007a6.P/O/Z/f0` and `W9.b` (GAIA), and `c7.q3/C2158b3` (VERIO 200 fallback). SDK presence alone does not select a settings route. AMIRON 300 and 200 show Airoha OTA alongside Beyerdynamic SPP controls. AMIRON ZERO uses BES for OTA.

### Modern command inventory

Hexadecimal command IDs. Per-model controllers determine which operations the app offers and their firmware gates.

| Feature | Read | Write or action |
| --- | --- | --- |
| Device type, serial number, feature version | 00, 02, 03 | |
| Notification subscription | | 01 |
| Battery level and remaining time | 06, 41 | |
| Bluetooth LED mode | 07 | 08 |
| LE configuration | 09 | 0A |
| Firmware, earbud color, peripheral state, dongle firmware, MAC | 14, 15, 17, 18, 19 | 16 for color |
| Usage statistics | 20 | |
| Non-adaptive ANC level, transparency gain, wind-noise mode | 30, 32, 34 | 31, 33, 35 |
| Adaptive ANC level, adaptive/non-adaptive setting | 36, 37 | 38 for setting |
| EQ bank, custom EQ | 44, 46 | 45, 47 |
| Media button, play status | 49 for status | 48 for media button |
| Device name, power-off timer, assistant | 4A, 4C, 4E | 4B, 4D, 4F |
| Voice prompt volume, custom keys, prompt language | 57, 59, 5B | 58, 5A, 5C |
| Prompt sound state, ANC mode, low latency, wearing detection | 5E, 60, 62, 64 | 5F, 61, 63, 65 |
| Enabled voice prompt types, LED brightness | 66, 68 | 67, 69 |
| Sidetone mode and gain | 70, 72 | 71, 73 |
| Dolby Atmos and audio codec configurations | 7C, 7E | 7D, 7F |

## Contributor's packet examples (pull request #294)

The contributor's reading of MIY 2.10.0.1928 adds the route table, legacy service ids and worked frames below. The package routes these models over `legacy-spp` and `gaia3-bhp`. Where it differs from the owner's reading above, the app wins and the sections above are authoritative.

| Models | Route | Transport | Service |
| --- | --- | --- | --- |
| Amiron wireless, Aventho wireless, Lagoon ANC | legacy property protocol | RFCOMM SPP | `00001101-0000-1000-8000-00805F9B34FB` |
| Blue BYRD (2nd generation), Blue BYRD ANC (2nd generation), Xelento wireless (2nd generation), Free BYRD | GAIA v3 BHP (feature 64) | RFCOMM SPP | `00001107-D102-11E1-9B23-00025B00A5A5` |

### Legacy property service ids

The SPP service id is the `LegacyProperty.SubProperty` id:

| Id | Property | Value |
| --- | --- | --- |
| 13 | Equalizer | one byte: bit 3 enabled, bits 0-2 preset |
| 15 | LED brightness | one byte, level |
| 16 | Voice prompts on/off | one byte |
| 17 | Voice prompts language | one byte |
| 18 | Voice prompts group | one byte of group bits |
| 19 | Sidetone gain | two bytes |
| 20 | Factory reset | one byte, never sent |
| 21 | Gyro sensor | one byte |
| 22 | Light guide colour | three bytes |

`LegacyProperty.Companion.invoke` maps `BdProperty.AncMode` to `UnsupportedOperationException`, and `assets/capabilities.json` has no `AncMode` entry for Amiron, Aventho or Lagoon ANC: the app has no legacy ANC read or write for these three.

### Legacy equalizer value

Property 13 carries three bytes; the third is `enabled << 3 | preset`. Presets are 0 Original, 1 Bass boost, 2 Warm, 3 Smooth treble, 4 V shape and 5 Speech. Values 6 and 7 read back as Original.

### Worked headers

```
55 00 06 0D 00 AA                 # legacy equalizer read
55 00 08 0D 0D 09 AA              # legacy equalizer write: enabled, Bass boost
FF 03 00 04 00 1D 80 00           # GAIA v3 BHP READ_VERSION_INFO
FF 03 00 06 00 1D 80 02 08 02     # GAIA v3 BHP READ_SETTINGS
FF 03 00 06 00 1D 80 15 08 15     # GAIA v3 BHP READ_STATUS
FF 03 00 04 00 1D 81 15           # GAIA v3 BHP response header, command 21
FF 01 00 04 00 0A 03 00           # GAIA v1 GET_API_VERSION
```

The GAIA v1 response is `FF 01 00 05 00 0A 83 00 00`: command `8300`, status `00`, version `00`. In MIY 2.10.0.1928, GAIA v1 also carries the VM upgrade commands (`GAIA_COMMAND_VM_UPGRADE_CONNECT`, `..._CONTROL`, `..._DISCONNECT`); it is not the legacy settings route.

The legacy SPP frame, GAIA v1 and GAIA v3 have no checksum. The length field is the only delimiter; the app reads exactly that many bytes after the header (or after the length field for SPP).
