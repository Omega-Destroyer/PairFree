# Beyerdynamic settings

The [model matrix](MODELS.md) identifies the relevant vendor app and transport. The [protocol notes](PROTOCOL.md) give framing and command IDs. The source for current settings is the corresponding 3.1 model controller and `p274w5.C`. The source for MIY is `LegacyProperty` or the BHP repository and protobuf schema, depending on the model.

## MIY legacy settings

Legacy EQ is Universal property 13 (`00 0D`). The third byte has the enable flag at bit 3 and the preset in bits 0–2. Preset IDs are Original `0`, Bass Boost `1`, Warm `2`, Smooth Treble `3`, V Shape `4` and Speech `5`. Writing Original clears bit 3. Enabling Bass Boost on a device that advertises the EQ property writes `00 0D 09` to the Universal write property. The read request's inner payload is `00 00 00 0D`.

Mimi's calibration, DSP ratio/state, profile transfer, checksum and preset ID have dedicated UUIDs in `GATTCharacteristic`. A legacy Mimi profile is a hearing-personalization payload. It does not establish the presence of a user-editable multiband EQ. The static touch and remote-control illustrations in MIY also need to be distinguished from protocol-backed assignments.

## MIY BHP settings

Selected fields within the settings payload (envelope field 6) are below. Read these with command 2 and send a field-presence-aware patch with command 3 when the model advertises it.

| Field | Setting | Field | Setting |
| --- | --- | --- | --- |
| 2 | Voice prompt language slot | 3 | LED dimming |
| 4 | Voice prompts disabled | 5 | Assistant type |
| 6 | Mimi intensity | 7 | Mimi enabled |
| 8 | Disabled voice prompt groups | 9 | Sidetone enabled |
| 10 | EQ bank | 11 | EarPatron disabled |
| 12 | Enhancement | 13 | ANC mode |
| 14 | Gaming/low-latency mode | 19 | Shutdown in ANC modes |
| 20 | Shutdown timer (minutes) | 21 | Multipoint |
| 22 | Out-of-ear auto-pause disabled | 23 | Out-of-case touch disabled |
| 24 | Music volume step count | 25 | Custom EQ enabled |

Noise control values are off `0`, transparency `1`, ANC `2`. BHP EQ bank IDs are off `0`, Bass Boost `1`, Warm `2`, Smooth Treble `3`, V Shape `4`, Speech `5`, Hi-Fi `6`. Read the offered enum mask in settings metadata before listing choices.

Custom EQ uses commands 26/27 and envelope field 18. The inner gain list is field 1, packed protobuf `int32`. Device gain units are 1/60 dB. Command 1 returns the custom EQ definition in settings metadata field 26. That definition has the gain range (field 1, minimum/maximum at 1/2), gain step (2) and frequency list (3). Follow the reported band count and step. The selected bank and custom-EQ enable flag are distinct fields.

### BHP button assignments

Command 22 returns metadata in envelope field 17. Its fields describe supported states by event (1), side-filter mask (2), input-pattern mask (3), total entry limit (4) and per-chunk limit (5). Commands 23/24 carry envelope field 16. Its field 1 wraps a configuration with repeated mappings (1), next entry offset (2), commit flag (3), app identifier (4) and custom-config flag (5). Each mapping has pattern (1), side filter (2), state mask (3) and action (4). Preserve entries outside the intended edit and retain the side and system-state masks.

| Field | Decimal values |
| --- | --- |
| Pattern | 0 single, 1 double, 2 triple, 3 long, 4 repeated long, 6 repeat double-press hold |
| Side filter | 0 any, 1 right stereo, 2 left stereo |
| Action | 0 none, 1 play/pause, 2 next, 3 previous, 4 volume up, 5 volume down, 6 accept, 7 reject, 8 end call, 9 cycle calls, 10 assistant activation, 11 assistant abort, 12 cycle ANC |

MIY splits writes at the reported per-chunk limit, sets the entry offset to the chunk's start index, and sets the commit flag for the final chunk. Its read loop follows the envelope's next chunk ID. PairFree offers actions whose reported state mask covers the slot's state mask. It waits for the complete mapping before building a write.

## Current app EQ

Read/write bank with `44/45`, read/write user gains with `46/47`. A bank write is one byte. These are the shared wire IDs. Each controller offers a subset.

| IDs (decimal) | Bank IDs in sequence |
| --- | --- |
| 0–5 | Off, Rock, Jazz, Classical, Pop, User |
| 6–10 | Bass Boost, Smooth Treble, Loudness, Neutral, Speech |
| 11–17 | Shooting, Battle Royale, Adventure, Racing, Strategy, Podcast, Competitive |

The shared user EQ encoder sends a gain vector in band order. Its controller-selected formats are rounded signed whole-dB bytes and signed big-endian int16 gains at 60 units per dB. A `+1.5, -1.5` pair in the int16 format is `00 5A FF A6`. Readback and selection of User are distinct operations. A model's UI step does not set the wire scale.

| Controller | Shared serializer's user gain format |
| --- | --- |
| VERIO 200, AMIRON 100, AMIRON 200, AMIRON 300 | Signed int8 values in whole dB |
| AMIRON ZERO, AVENTHO Y/100/200, MMX 100/130/150/230 wireless | Signed int16 BE at 60 units/dB |

The AMIRON 100 response wrapper limits EQ response data to the configured band count. These assignments describe the shared serializer configuration. Verify the model's active path and readback before exposing writes.

The AVENTHO 300 controller has a separate per-band setter through the standard Qualcomm Music Processing plugin (vendor `001D`, feature `05`, command `06`). It writes the zero-based index twice as start/end, followed by the signed int16 BE gain in 1/60 dB. Band 2 at −1.5 dB is `02 02 FF A6`. The controller compares to cached values and writes changed bands individually, or iterates all bands without a prior vector. The bank selector still uses the model's Beyerdynamic command. Evidence is in `D6.a3` (recovered in JADX fallback mode), `p007a6.P/H`, `ta.e` and `p126ja.f/g`.

The table records the band centers, range and UI step from the APK's configuration objects. These are slider definitions. Actual DSP response requires a measured trace or device coefficient data.

| Model | Band centers (Hz) | Gain limit (dB) | Step (dB) |
| --- | --- | --- | --- |
| VERIO 200 | 64, 250, 1000, 4000, 8000 | ±6 | 1 |
| AMIRON 100, 200, 300 and ZERO | 150, 250, 1000, 4000, 8000 | ±6 | 1 for 100 and 200, 0.5 for 300, 0.05 for ZERO |
| AVENTHO 100 | 62, 125, 500, 2000, 4000 | ±6 | 0.5 |
| AVENTHO 200 | 63, 150, 500, 2000, 4000 | ±6 | 0.5 |
| AVENTHO 300 | 80, 250, 1000, 4000, 12000 | ±6 | 0.5 |
| AVENTHO Y and MMX 100/130/150/230 wireless | 32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000 | ±4 for MMX 100/130, ±6 for others | 0.5 |

The app's preset reference gains differ across models with the same bank ID. AVENTHO 300 also branches by feature version, with separate gain tables for V3 and the other versions in `A5.C0067f`, case 9. For example, Bass Boost is `[4.5, -2, 0, 0, 0]` dB for V3 and `[4.5, 2, 0, 1.5, 0]` dB for the other path. AMIRON ZERO has Podcast (ID 16) among its supplied curves. VERIO 200 uses the Rock/Jazz/Classical/Pop bank family. PairFree uses a whole-dB editor step on AMIRON 300 because its shared encoder rounds the app's half-dB values before writing them.

### Preset reference vectors

Gains below are in dB, in the slider order above. Off is all zeroes. IDs refer to the current app's bank selector. These are reference gains carried by the app for display and editing. Selecting a factory preset sends its bank ID.

| Model or feature version | Bank ID → gains (dB) |
| --- | --- |
| AMIRON 100 | 6 → `[5, 2, 0, 2, 0]`<br>7 → `[2, 3, 2, -2, -4]`<br>8 → `[4, 2, -2, 3, 3]`<br>9 → `[-5, -1, 1, 0, -2]`<br>10 → `[-4, 1, 3, 0, -6]` |
| AMIRON 200 | 6 → `[2.5, 2, 0, -0.5, 0.5]`<br>7 → `[0, 0, 0.5, -3, -3]`<br>8 → `[2.5, 2.5, 2.25, -0.7, 0.7]`<br>9 → `[-1, -1, -0.5, -2, 0]`<br>10 → `[0.75, 0.5, -1, -2, -3]` |
| AMIRON ZERO | 6 → `[2.7, 3.25, 0.5, 0, 0]`<br>7 → `[0, 0, -0.5, -3, -4]`<br>8 → `[2.25, 2.5, 1.5, 0, 0]`<br>9 → `[-1, -0.75, 0.5, -1.5, -2.75]`<br>16 → `[-1, -0.75, 1.25, 0.25, 0]` |
| AMIRON 300 | 6 → `[4.5, 2, 0, 1.5, 0]`<br>7 → `[2, 2.5, 2, -2, -4]`<br>8 → `[3.5, 1.5, -1.5, 3, 3]`<br>9 → `[-5, -1, 1, 0, -2]`<br>10 → `[-3.5, 1, 3, 0, -6]` |
| VERIO 200 | 1 → `[0, 1, -2, 2, 3]`<br>2 → `[0, 2, 3, 0, 0]`<br>3 → `[0, 2, -2, 2, 2]`<br>4 → `[0, 1, -1, 2, 2]` |
| AVENTHO 100 / AVENTHO 200 | 6 → `[4, 1.5, 0, 0, 0]`<br>7 → `[-2, -0.5, 1.5, -1, -3]`<br>8 → `[3, 1, -3, -1.5, 1.5]`<br>9 → `[-4, -1.5, 0, 0, -1]`<br>10 → `[-6, 1, 2, 2, 0]` |
| AVENTHO 300 feature versions other than V3 | Same gain vectors as AMIRON 300. Use the AVENTHO 300 band centers. |
| AVENTHO 300 feature version V3 | 6 → `[4.5, -2, 0, 0, 0]`<br>7 → `[-2, 2, 2, -2, -4]`<br>8 → `[3, 1.5, -2, 1.5, 2]`<br>9 → `[-4.5, -0.5, 0, 0, -3]`<br>10 → `[-6, 1, 2, -1, -6]` |
| AVENTHO Y | 6 → `[1, 3, 3, -4, 0, 0, 0, 0, 0, 0]`<br>7 → `[0, 0, 0, 0, 0, 0, -1.5, -2.5, -4, -6]`<br>8 → `[0, 2.5, 2, -3, 0, 0, 0, 2, 2, 2]`<br>9 → `[-4, -3, -2, 0, 0, 0, -3, -3, -2, 0]`<br>10 → `[-6, -5, -5, 2, 0, -0.5, 1, -1, -4, -6]` |
| MMX 100 wireless / MMX 130 wireless | 6 → `[1, 3, 3, -3, 0, 0, 0, 0, 0, 0]`<br>7 → `[0, 0, 0, 0, 0, 1, -2, -3, -4, -4]`<br>8 → `[1, 2, 2, -2, 0, -1, 0, 2, 2, 1]`<br>9 → `[-1, -3, -2, 1, 0, 1, 0, -1, -3, -2]`<br>10 → `[-4, -4, -4, 1, 3, 0, 2, -2, -4, -4]`<br>11 → `[-3, -1, 0, 1, 2, 3, 3, 4, 4, 3]`<br>12 → `[-2, -1, 0, 1, 2, 3, 3, 3.5, 4, 2.5]`<br>13 → `[1.5, 1, 0, 0.5, 0, 0.5, 1, 1.5, 1, 0.5]`<br>14 → `[1, 3, 1, 0.5, 0, -0.5, -1, -1, -0.5, 0]`<br>15 → `[-1, -0.5, 0, 0.5, 1.5, 2.5, 2, 1.5, 1, 1]` |
| MMX 150 wireless | 6 → `[4, 4, 4, -1, 0, 0, 0, 0, 0, 0]`<br>7 → `[0, 0, 0, 0, 0, 0, -1, -3, -3, -3]`<br>8 → `[3, 3, 3, 0, 0, 0, 0.5, 2.5, 2, 2]`<br>9 → `[-5, -4, -3, 0, 0, 0, 0, 0, -2, -2]`<br>10 → `[-3, -3, -3, 1, 3, 3, 1, -2, -3, -4]`<br>11 → `[-3, -1, 0, 1, 2, 3, 3, 4, 4, 3]`<br>12 → `[-2, -1, 0, 1, 2, 3, 3, 3.5, 4, 2.5]`<br>13 → `[1.5, 1, 0, 0.5, 0, 0.5, 1, 1.5, 1, 0.5]`<br>14 → `[3, 2, 1, 0.5, 0, -0.5, -1, -1, -0.5, 0]`<br>15 → `[-1, -0.5, 0, 0.5, 1.5, 2.5, 2, 1.5, 1, 1]` |
| MMX 230 wireless | 6 → `[4, 4, 4, -1, 0, 0, 0, 0, 0, 0]`<br>7 → `[0, 0, 0, 0, 0, 0, -1, -3, -3, -3]`<br>8 → `[3, 3, 3, 0, 0, 0, 0.5, 2.5, 2, 2]`<br>9 → `[-5, -4, -3, 0, 0, 0, 0, 0, -2, -2]`<br>10 → `[-3, -3, -3, 1, 3, 3, 1, -2, -3, -4]`<br>11 → `[-3, -1, 0, 1, 2, 3, 3, 4, 4, 3]`<br>12 → `[-2, -1, 0, 1, 2, 3, 3, 3.5, 4, 2.5]`<br>13 → `[1.5, 1, 0, 0.5, 0, 0.5, 1, 1.5, 1, 0.5]`<br>14 → `[3, 2, 1, 0.5, 0, -0.5, -1, -1, -0.5, 0]`<br>15 → `[-1, -0.5, 0, 0.5, 1.5, 2.5, 2, 1.5, 1, 1]`<br>17 → `[-2, -1, 0, -1, 2, 2, 0, 1, 2, 4]` |

The MMX 100 and MMX 130 gaming-menu grouping also includes Competitive (17). Their controller reference tables omit that curve. MMX 230 supplies its own Competitive vector.

### Current app button assignments

Read/write custom keys with `59/5A`. Two formats appear in the serializers.

**V1 (VERIO 200 and AMIRON 100)** packs four bytes in left single/long, left double/triple, right single/long, right double/triple order. The first item in each pair is the high nibble. The nibble values are ordinal within the corresponding tap type.

| Tap | Actions in order from 0 |
| --- | --- |
| Single | Play/pause, none |
| Long | Assistant, none, volume up, volume down |
| Double | Next, play/pause, previous, none, assistant, cycle ANC |
| Triple | Previous, play/pause, next, none, assistant, cycle ANC |

**V2** uses two bytes per assignment, `(target << 5) | pattern` followed by an action. Target IDs overlap by model type. Earbud targets are left `0` and right `1`. Headset targets are MFB `0`, volume plus `1`, volume minus `2`. The model serializer is configured with the expected target list.

| Byte field | Decimal values |
| --- | --- |
| Pattern | 0 single, 1 double, 2 triple, 3 long, 4 single then long, 5 double then long, 6 quadruple |
| Action | 0 none, 1 play/pause, 2 next, 3 previous, 4 assistant, 5 volume up, 6 volume down, 7 switch ANC, 8 switch transparency, 9 switch audio source |

Example: V2 right double tap to next track encodes as `21 02`. Model controllers and screens restrict the assignment list. Verify whether a particular model accepts a partial write or requires the entire mapping.

### Other current app settings

- ANC mode write `61` takes off `00`, transparency `01` or ANC `02`. Adaptive-selection write `38` takes non-adaptive `00` or adaptive `01`. ANC level and transparency gain have separate reads and writes.
- Low-latency mode `63` takes normal `00` or game mode `01`.
- Power-off timer `4D` uses one byte up to 255 and two big-endian bytes above 255. Use only durations exposed by the model UI.
- Prompt handling can use global state, selected prompt types, language and volume on different models. The prompt-types serializer has two versions. Read model/feature data before selecting a variant.
- Wearing detection, sidetone, Dolby configuration and codec controls each have separate read/write IDs. Their supported ranges, combinations and feature-version gates need verification by model.

## Remaining evidence

PairFree derives current-model button choices from the matching `H5.d` UI branch and the model controller, and shows only slots the accessory reports. AVENTHO 200 needs evidence for the gesture feature the vendor advertises. Its 3.1 settings adapter, `p314z6.B6`, supplies wearing detection and latency controls and lacks the editor's action and mapping interfaces.

Capture MIY firmware-returned BHP metadata and older-device property tables to verify the controls against the hardware. The implementation controls existing Mimi profiles and reads EarPatron exposure. New Mimi profiles require authenticated access to Mimi's fitting service. The [hearing profile protocol](PROTOCOL.md#miy-hearing-profiles) documents the SDK handoff and both Bluetooth transfers.
