# Beyerdynamic Bluetooth protocols

PairFree reads the two Beyerdynamic apps: MIY 2.10.0.1928 (`com.beyerdynamic.android`, build 1928) and the current app 3.1 (`com.beyerdynamic.app`, build 43). The [model matrix][models] lists the 22 model routes and their wires; the [settings notes][settings] list the labels, value tables and settings. The [virtual test record][virtual] describes the synthetic Android Bluetooth sessions. The contributor's research package is in `data/beyerdynamic/research/` (JSON tables and `FINDINGS.md`, `OPEN.md`, `settings.md`, `PROTOCOL.md`).

| App | Android application ID | Version | XAPK SHA-256 |
| --- | --- | --- | --- |
| MIY beyerdynamic | `com.beyerdynamic.android` | 2.10.0.1928 (75c4aeb), build 1928 | `719f20acf2030194b7e8b553df0a8a7ae24e894f78f6191df4b035a0f896204c` |
| beyerdynamic | `com.beyerdynamic.app` | 3.1, build 43 | `7bb18c433737a77c7b787e51b16bae658c9066d0c293bec9f8b61329a7008ff0` |

The three protocol families are `legacy-property` (MIY legacy property models), `bhp-gaia` (MIY BHP over Qualcomm GAIA) and `modern-beyerdynamic` (the current app 3.1).

## MIY legacy property protocol (`legacy-property`)

The five legacy models (Amiron wireless, Aventho wireless, Blue Byrd, Lagoon ANC, Xelento wireless) default to classic Bluetooth RFCOMM at `00001101-0000-1000-8000-00805f9b34fb`. MIY offers a BLE compatibility mode. Both routes address the same property UUIDs. BLE discovers GATT characteristics and uses those UUIDs directly; SPP discovers a live mapping from property UUIDs to service IDs.

| Operation | Request |
| --- | --- |
| Discover table | `55 00 06 00 00 AA` |
| Read | `55 00 06 <service ID> 00 AA` |
| Write | `55 <total length u16 BE> <service ID> <value> AA` |

Length includes the complete packet (`value.length + 5`). Discovery response bodies start with two bytes of access flags and one service ID, followed by a UUID and terminator. Flag `0080` means readable and `0040` writable. ID `FF` ends discovery. A two-byte UUID and a 128-bit UUID with only its first two bytes set both map to the corresponding Bluetooth SIG UUID. The property reader removes the service ID and uses the declared length; `dropFirstByte` drops both the first (service ID) and last (`AA`) byte. PairFree accepts property replies with or without a trailing `AA` and uses the known field width to preserve a value that ends in `AA`. The write ACK checks the first two body bytes for service ID and write byte count. Aventho wireless seeks `55` past leading bytes. Accumulate and bound the declared frame before decoding. The service ID is discovered at runtime and is not the subproperty ID.

| Property | Characteristic UUID |
| --- | --- |
| Battery | SIG `2A19` |
| Serial number | SIG `2A25` |
| Software revision | SIG `2A28` |
| Manufacturer | SIG `2A29` |
| Universal property read | `62645278-5478-5265-6164-536574740000` |
| Universal property write | `62645278-5478-5772-6974-655365747400` |
| Touch sensitivity | `6264546f-7563-6853-656e-736500000000` |
| EarPatron percentage | `62644570-5265-6164-5065-726300000000` |
| EarPatron RTC | `62644570-5265-616c-436c-6f636b000000` |
| Mimi preset | `62644d69-6d69-5072-6573-657400000000` |
| Mimi profile | `62644d69-6d69-5061-7261-6d7300000000` |
| Mimi checksum | `62644d69-6d69-4368-6563-6b73756d0000` |
| Mimi DSP state | `62644d69-6d69-4473-704f-6e4f66660000` |
| Mimi DSP ratio | `62644d69-6d69-5261-7469-6f0000000000` |
| Mimi calibration | `62644d69-6d69-5374-6172-7443616c0000` |
| Mimi headphone type | `62644d69-6d69-4870-5479-706500000000` |

Read a universal property by writing `00 00 <property ID u16 BE>` to Universal property write, then reading Universal property read. Over BLE the read request is `00 00 <subpropertyId u16 BE>` and the reply is `<subpropertyId u16 BE><value...>`; a universal write over BLE is `<subpropertyId u16 BE><value...>`. Over SPP the value part of the frame is `00 <subpropertyId> <value...>`.

| Universal ID (decimal) | Property | Codec |
| --- | --- | --- |
| 0 | Read | request prefix `00 00 <id u16 BE>` |
| 2 | Voice prompts on/off | Boolean 1 On / 0 Off |
| 3 | Voice prompt language | Read byte 0 English, 1 German, 2 Custom1, 3 Custom2. MIY's writer sends 0 for English, 2 Custom1, 3 Custom2, and its German branch leaves the default 0, so German also writes `00 03 00`; PairFree matches the app writer. |
| 5 | Factory reset | never send |
| 7 | LED brightness | u16 BE. Read: >=4095 high, 1023..4094 medium, <1023 low. Write: high 4095 (`0F FF`), medium 1023 (`03 FF`), low 100 (`00 64`). Labels `high`/`medium`/`low`. |
| 8 | Light Guide color | 5-byte payload `00 08 <R><G><B>` (Lagoon ANC only); 24-bit RGB `(R<<16)|(G<<8)|B`. |
| 9 | Voice assistant on/off | Boolean. Wire 1 On / 0 Off. The app's internal UI constants are inverted but the written wire polarity is 1 On / 0 Off. Label `Personal assistant`. |
| 10 | Gyro tracking on/off | Boolean 0 Off / 1 On. Label `Pause audio automatically` (Lagoon ANC only). |
| 11 | Voice prompt groups | Bitmask: `01` Power on/off, `02` Battery level, `04` `Bluetooth® connection`, `08` Audio Codec, `10` ANC Mode. Four models (not Blue Byrd). |
| 12 | Sidetone gain | 1 byte. The legacy Sidetone control writes raw `6` On / `0` Off (`00 0C 06` / `00 0C 00`); read maps any nonzero byte to On. Four models (not Blue Byrd). |
| 13 | Equalizer state | 1 byte: bit 3 enabled and low 3 bits preset. Decode: enabled when `(byte>>3)==1`, else Original; preset low 3 bits. Encode `((enabled && preset != Original) ? 1 : 0) << 3 | index`; Original and HiFi index 0. Raw values `00` Original, `09` Bass boost, `0A` Warm, `0B` Smooth treble, `0C` V-shape, `0D` Speech. Four models (not Blue Byrd). |

Capabilities come from MIY's `assets/capabilities.json` through `MetaDataRepository.capabilitiesFor`. It maps only VoicePromptsGroup, VoicePromptsState, VoicePromptsLanguage, FactoryReset, LgsColorValue, LedBrightness, AssistantOnOff, GyroSensorState, SidetoneEnable, Equalizer and AncMode; it ignores the flags LedOnOff, ChooseCodec, LightGuideSystemDemonstrationMode and VPPartitionInformation. Firmware version thresholds are parsed as `major*1000 + minor*100 + patch`. `LegacyHeadphoneRepository` adds the assumed capabilities EarPatronPercentage and MimiIntensity and removes OtaSupported. The asset key `Xelento 2 wireless` does not match the model constant `Xelento wireless (2nd gen.)`; that is an app asset mismatch. Touch sensitivity is only offered on Amiron wireless, Aventho wireless and Lagoon ANC (`TouchSettingsFragmentModel.getHasTouchSensitivity`).

No ANC or transparency read/write exists for Lagoon ANC or any legacy model: `LegacyProperty.Companion.invoke` throws `UnsupportedOperationException` for AncMode and ordinals 1..30, `LegacyHeadphoneRepository.write` has no AncMode branch, the capability asset entry has no AncMode key, and no recording exists. PairFree never invents an ANC write for these models (see `OPEN.md` and the completeness registry).

### Legacy Mimi hearing profiles

The hearing test uses `HTENativeWrapper` from `libhte-native-lib.so` for measurements. The Mimi SDK fetches a fitted preset through `UpdateUpDownPresetsUseCaseImpl` and `PersonalizationApiClient`; `ApiClientModule` attaches `AuthInterceptor` to the Retrofit client and the interceptor adds the user's bearer token. `SoundProfileController.updatePreset` decodes the returned Base64 payload, decodes the hex preset ID and pads it to 16 bytes. It installs the preset only when the accessory reports a different ID.

`LegacySoundProfile.install` writes and verifies a zero-filled 16-byte preset ID, then writes and verifies the new ID. It writes the preset bytes in 20-byte pieces to `MIMI_PROFILE` and writes the sum of the unsigned payload bytes to `MIMI_CHECKSUM`. `GATTCharacteristic` lists the UUIDs and the SPP service table resolves the corresponding IDs. New Mimi profiles are blocked by the server-authentication rule; PairFree offers enable and intensity for existing profiles when the device reports the controls.

## MIY BHP over Qualcomm GAIA (`bhp-gaia`)

RFCOMM UUID `00001107-d102-11e1-9b23-00025b00a5a5`. MIY opens GAIA with the GET_API_VERSION handshake `FF 01 00 00 00 0A 03 00`. A GAIA v1 response sets `8000` on the command word and carries a GAIA status byte at index 8 before the payload; the following byte after status is the GAIA API version. MIY uses it to route Beyer Headphone Protocol (BHP) messages.

- GAIA v1 BHP uses vendor `2E50` and a 16-bit command number. Example READ_VERSION_INFO command 0: `FF 01 00 02 2E 50 00 00 18 00` (`18 00` is BHP `chunk_id_read = 0`). The response uses the same vendor/word with bit `8000` set and the status byte at index 8.
- GAIA v3/v4 BHP uses vendor `001D` and feature 64 (`0x40`). The command word is `(feature << 9) | (packet type << 7) | command`. Type `0` is command, `1` notification, `2` response, `3` error. Feature 64 command (type 0) word = `0x8000 | cmd`; response = `0x8100 | cmd`; notification = `0x8080 | cmd`; error = `0x8180 | cmd`.
- The GAIA frame is `FF <version> <flags> <payload length> <vendor u16 BE> <word u16 BE> [payload] [xor]`. Flags `00` is the short form with one length byte; flag `02` extends the length to u16 BE; flag `01` adds an XOR checksum byte. BHP and current-app frames use `FF <version> 00 <length u8> <vendor u16 BE> <word u16 BE> <payload>` for lengths up to 255.
- In a GAIA v3 type 2 RESPONSE, the payload begins at index 8 and the length covers only payload bytes; a type 3 ERROR adds an error byte at index 8 included in the length.

BHP uses protobuf. An ordinary read starts with `chunk_id_read = 0` (bytes `18 00`). The optional header (outer field 1) has command (field 1), sequence (2) and TWS channel (3). Explicit TWS polls can target right `0` or left `1`. A response can include its own result (field 4). The response additional-data message (field 2) can name the next chunk in its field 1. First version read examples are `FF 01 00 02 2E 50 00 00 18 00` and `FF 03 00 02 00 1D 80 00 18 00`.

| Command (decimal) | Operation | Outer payload field |
| --- | --- | --- |
| 0 | Read version and capabilities | 5 |
| 1 | Read settings metadata | 7 |
| 2 / 3 | Read / write settings | 6 |
| 4 | Read paired devices | 8 |
| 5, 8, 9, 16, 17 | Reserved | — |
| 6 | Factory reset; never send | — |
| 7 | Immediate power off; never send | — |
| 10 / 11 | Start / stop Mimi calibration; never send | — |
| 12 / 13 | Upload / commit Mimi profile; never send | 10 / 11 |
| 14 / 15 | Read / invalidate Mimi profile; never send | 12 for profile info |
| 18 | Read EarPatron exposure | 14 |
| 19 | Reset EarPatron counters; never send | — |
| 20 | Read listening statistics | 13 |
| 21 | Read status | 15 |
| 22 / 23 / 24 | Read gesture metadata / read mapping / write mapping | 17 / 16 / 16 |
| 25 | Reset input pattern config; never send | — |
| 26 / 27 | Read / write custom EQ | 18 |

Version fields 1, 2 and 3 carry protocol info, firmware info and model info. Within protocol info, field 1 is the supported-command mask (test bit equal to command ID), field 2 is the maximum downstream size and fields 3/4 are protocol major/minor. Status fields include battery percent (2), peer connected (20), TWS role (21), A2DP codec (30), active ANC mode (32), physical state (33), and temporarily disabled features (36). Gate controls on advertised commands, settings field presence and ranges or mode masks from metadata.

### BHP settings fields and labels

`BeyerSettings` is BHP envelope field 6 on READ/WRITE_SETTINGS. Fields: 1 `custom_headset_name`, 2 `vp_language_slot` (0 English / 1 German; label Language), 3 `led_dimming` 0..9 (read: 0/1 high, 2..4 medium, 5..9 low; write high 5, medium 2, low 0; labels `high`/`medium`/`low`), 4 `vp_global_disable` inverted boolean (wire 0 On / 1 Off; label Voice prompts), 5 `va_type` (0 Default, 1 None, 2 Amazon Alexa), 6 `mimi_intensity`, 7 `mimi_enable`, 8 `vp_group_disable` protobuf submessage with bool fields 2 Battery level, 3 `Bluetooth® connection`, 4 Audio Codec (default true), 5 ANC Mode (true = disabled; write all four explicitly), 9 `sidetone_enable` (1 On / 0 Off), 10 `eq_bank` 0 Original, 1 Bass boost, 2 Warm, 3 Smooth treble, 4 V-shape, 5 Speech, 6 Brilliance (metadata field 10 enum bits gate the offered values), 11 `earpatron_disable`, 12 `enhancement_mode_enable` (default true; label Enhancement Mode), 13 `anc_mode` (0 Off, 1 Transparent, 2 On; metadata gates mode bits), 14 `gaming_mode_enable` (label Gaming Mode), 15 `custom_rgb_color`, 16..18 sound-activated lighting, business mode and stealth mode (Space only), 19 `auto_shutdown_for_anc_modes_enable` (label Auto Power-Off ANC), 20 `auto_shutdown_timeout_minutes` (read 0 Off, 1..5 Fast, 6..15 Medium, >15 Slow; write 0/5/15/30; label Automatic Shutdown), 21 `multipoint_mode` (0 Single, 1 Multi, 2 Barge-in; label Multi point mode), 22 `auto_pause_out_of_ear_disable` inverted boolean (wire 0 On / 1 Off; label Out-Of-Ear Auto-Pause), 23 `touch_out_of_case_disable` (wire true = touch controls disabled; label Disable all touch controls), 24 `music_volume_step_count`, 25 `custom_eq_enable` (default false), 26 `custom_eq_config` metadata (gain range/step and band centers). There is no BHP LED on/off field in the protobuf.

Custom EQ uses commands 26/27 and envelope field 18. The inner gain list is field 1, packed protobuf `int32`. Device gain units are 1/60 dB. The custom EQ definition in settings metadata field 26 has the gain range (field 1, min/max at fields 1/2), gain step (2) and frequency list (3). Follow the reported band count and step. The selected bank and custom-EQ enable flag are distinct fields. The app titles the custom screen `Configuration` and its settings entry `Custom`.

### BHP button assignments

Command 22 returns metadata in envelope field 17. Its fields describe supported states by event (1), side-filter mask (2), input-pattern mask (3), total entry limit (4) and per-chunk limit (5). Commands 23/24 carry envelope field 16. Its field 1 wraps a configuration with repeated mappings (1), next entry offset (2), commit flag (3), app identifier (4) and custom-config flag (5). Each mapping has pattern (1), side filter (2), state mask (3) and action (4). Preserve entries outside the intended edit and retain the side and system-state masks.

| Field | Decimal values |
| --- | --- |
| Pattern | 0 tap 1 x, 1 tap 2 x, 2 tap 3 x, 3 long press, 4 repeat while held, 6 tap 2 x & hold (3 and 4 display as `tap & hold`) |
| Side filter | 0 any (`Both`), 1 right, 2 left |
| Action | 0 `-`, 1 Play/Pause, 2 Next track, 3 Previous track, 4 Volume up, 5 Volume down, 6 Accept Call, 7 Reject Call, 8 End/reject call, 9 Cycle Call, 10 Voice assistant, 11 Abort Assistant, 12 ANC mode |
| State mask bits | 0 incoming, 1 active call, 2 second ringing, 3 two active calls, 4 reserved VA, 5 music, 6 idle connected, 7 not connected |

MIY splits writes at the reported per-chunk limit, sets the entry offset to the chunk's start index, and sets the commit flag for the final chunk. Its read loop follows the envelope's next chunk ID. PairFree offers actions whose reported state mask covers the slot's state mask. It waits for the complete mapping before building a write. Touch presets are Complete, Focus and Custom; the screen title is `Touch controls`.

### BHP never send

BHP commands 6, 7, 10..15, 19 and 25 are never sent by PairFree; commands 5, 8, 9, 16 and 17 are reserved. GAIA VM upgrade and firmware commands are never sent.

## beyerdynamic 3.1 control protocol (`modern-beyerdynamic`)

The current app uses its own command IDs and byte payloads across two implementations.

| Route | RFCOMM UUID | Framing |
| --- | --- | --- |
| Custom SPP | `54943f52-bdfd-48a0-855a-3b5471a6b4ab` | App writes version-4 frames |
| GAIA SDK | `54943f52-bd0d-48a0-855a-3b5471a6b4ab` | Qualcomm GAIA SDK vendor `2E50`, feature `11` |
| VERIO 200 fallback | `00001101-0000-1000-8000-00805f9b34fb` | Same GAIA plugin via standard SPP UUID |

Custom SPP uses `FF 04 <flags> <payload length> 2E 50 <word u16 BE> <payload> [xor]`. The word is `0x2200 | (packetType << 7) | commandID`. The packet types match those above. Flag `02` changes length from u8 to u16 BE. Flag `01` adds one byte equal to the XOR of preceding frame bytes. The transmit serializer uses the length flag above 255 bytes and leaves the checksum flag clear. The GAIA SDK route sends the GAIA framework command `FF 03 00 00 00 1D 00 01` first and then the same typed payloads under feature `11`.

The discovery probe sends device-type read and waits up to two seconds for the response after setup. The first unsigned payload byte specifies the model ID. The empty custom SPP query is `FF 04 00 00 2E 50 22 00`. A synthetic response for AMIRON 300 is `FF 04 00 01 2E 50 23 00 02`. The setup has a notification-subscription command with payload `11`.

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
| Usage statistics | 20 | 21 reset (never send) |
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
| Factory reset | | 5D (never send) |

Current model command coverage is 66 modern command entries. Per-model lists are derived from the controls that reference each command (Dolby config only AVENTHO 300; LE configs only AVENTHO 200; audio codec LDAC only AMIRON 300; voice prompt V1 table 12 models excluding VERIO 200 which uses V2; custom-key V1 AMIRON 100/VERIO 200; V2 earbud targets AMIRON 300/AMIRON 200/AMIRON ZERO/AVENTHO 300; V2 headset targets AVENTHO 100/MMX 150/MMX 230/AVENTHO Y/MMX 100/MMX 130; ANC on mode Adaptive only AMIRON 300; ANC mode 7 models).

### Modern settings codecs and labels

- `SET_AUTO_SHUTDOWN_TIME` (4D) payload is 1 byte when the value is <=255, else 2 bytes big-endian; range 0..65535 minutes, 0 = Never; label `Auto Shutdown`.
- Device name (4A/4B) is UTF-8, 1..31 bytes, non-empty and with no NUL; label `Device name`. The device restarts after changing it; PairFree confirms before sending.
- LE configs (09/0A) are one packed byte: bit 0 = Google Fast Pair OFF, bit 1 = LE Audio OFF (ON=0/OFF=1; AVENTHO 200 only); label `Google Fast Pair` and `LE Audio`; changing restarts the earbuds; PairFree confirms before sending.
- Assistant (4E/4F) is 0 Default or 1 None; label `Voice Assistant`. Prompt language (5B/5C) is 1 Chinese, 2 English, 3 German; label `Prompt language`; changing restarts the earbuds; PairFree confirms before sending.
- Prompt sound state (5E/5F) is 0 On, 1 Off; label `Voice Prompts`. Prompt types (66/67) request payload `00`; response and write payload starts with `00` then entry bytes `(type<<2)|status`, status ON=0/OFF=1. V1 types 0..16 (Power Off, Power On, Battery Low, ANC On, Transparency, ANC Off, Pairing, Connected, Volume Up Max, Volume Down Min, Ringtone, Single Tap, Double Tap, Triple Tap, Ear Connected, Double Tap and Hold, Disconnected) are used for all except VERIO 200; V2 types 1..9 (Power ON/OFF, Battery State, Bluetooth Connection, ANC Mode, Audio Codec, Connection, Transparency, Sidetone, Microphone) are used only for VERIO 200. Prompt volume (57/58) is a 0..255 level (MMX 150 only); label `Voice Prompts volume`.
- Wearing detection (64/65) is packed `(state & 3) | (function << 2)` with state On=0/Off=1 and function enum 0 Auto Pause, 1 Auto Hang Up Call, 2 Turn Off Touchpad automatically, 3 Auto Pause Music, 4 Auto Play Music, 5 Auto Functions On/Off, 6 Auto ANC On/Off. Each config byte is one state/function pair.
- Sidetone mode (70/71) is 0 On, 1 Off; sidetone gain (72/73) is 0..255; labels `Sidetone` and `Sidetone level`.
- LED brightness (68/69) is 0 Dark, 1 Moderate, 2 Bright (AVENTHO 300 only); label `LED Brightness`. Bluetooth LED mode (07/08) is 0 On, 1 Off; label `Bluetooth LED`.
- ANC mode (60/61) writes 0 ANC Off, 1 Transparency, 2 ANC On; label `ANC Mode`. Adaptive selection (37/38) is 0 Non Adaptive, 1 Adaptive (AMIRON 300 only); label `Adaptive`. Low latency (62/63) is 0 Music Mode, 1 Gaming Mode; label `Low Latency`.
- Dolby (7C/7D) uses packed bytes `(status & 3) | (feature << 2)`: status OFF=0/ON=1/ON_DAX2=2; features 0 Stereo Virtualizer, 1 Head Tracker, 2 LWH_ENABLE, 3 REVERB_AMOUNT, 4 RIR_ENABLE, 5 HOP_ENABLE, 6 IHT_WD_ENABLE. PairFree exposes `Dolby` and `Dolby Head Tracking`. Audio codec LDAC (7E/7F) uses the same packed formula with status ON=0/OFF=1 and LDAC feature 0 (AMIRON 300 only); label `Audio Codec`.
- Non-adaptive ANC level, transparency gain, wind-noise detection mode, adaptive ANC level read and earbuds color selection: blocked: their serializers in `p274w5.C` have no controller or screen in app 3.1 and the APK has no labels, bounds or color palette for them, so PairFree leaves their bounds and options unset and a screen recording, UI trace or device report is needed; checked: `p274w5.C` serializer/parser, `p274w5.H`, all 13 controllers, `ed.d` label helpers and `strings.xml` searches (completeness item `beyerdynamic-modern-anc-level-and-color`).

### Modern EQ

Bank write/read uses 0x44/0x45; user gain read/write uses 0x46/0x47. Bank IDs: 0 Off, 1 Rock, 2 Jazz, 3 Classical, 4 Pop, 5 My EQ (dynamic `My EQ %d` under `My EQs`), 6 Bass, 7 Smooth, 8 Loudness, 9 Neutral, 10 Speech, 11 Shooting Games, 12 Battle Royale Games, 13 Adventure Games, 14 Racing Games, 15 Strategy Games, 16 Podcast, 17 Competitive Games. The shared user EQ serializer sends a gain vector in band order: signed whole-dB bytes for VERIO 200, AMIRON 100, AMIRON 200 and AMIRON 300; signed big-endian int16 at 60 units/dB for AMIRON ZERO, AVENTHO 100/200/Y and MMX 100/130/150/230 wireless. A `+1.5, -1.5` pair in the int16 format is `00 5A FF A6`. Readback and selection of My EQ are distinct operations.

The AVENTHO 300 controller has a separate per-band setter through the standard Qualcomm Music Processing plugin (vendor `001D`, feature `05`, command `06`). It writes the zero-based index twice as start/end, followed by the signed int16 BE gain in 1/60 dB. Band 2 at -1.5 dB is `02 02 FF A6`, and the full GAIA v3 frame is `FF 03 00 04 00 1D 0A 06 02 02 FF A6` (word `0x0A06`: feature 5, command 6). The controller compares to cached values and writes changed bands individually, or iterates all bands without a prior vector. The bank selector still uses the model's Beyerdynamic command. The outer GAIA wrapper for the Music Processing frames was only partly visible in decompilation; PairFree uses the standard GAIA vendor-plugin frame shared with the music read path.

The app's preset reference gains differ across models with the same bank ID. AVENTHO 300 also branches by feature version, with separate gain tables for V3 and other versions. AMIRON ZERO has Podcast (ID 16) among its supplied curves. VERIO 200 uses the Rock/Jazz/Classical/Pop bank family. PairFree uses whole-dB steps where the shared encoder rounds half-dB values. The model band centers, limits, steps and reference gains are in the [settings notes][settings].

### Modern button assignments

Custom keys use 0x59/0x5A. V1 (AMIRON 100 and VERIO 200) packs four bytes in left single/long, left double/triple, right single/long, right double/triple order; the first item in each pair is the high nibble; values are per-gesture enums: single 0 Play/Pause, 1 None; long 0 Voice Assistant, 1 None, 2 Volume Up, 3 Volume Down; double 0 Next Track, 1 Play/Pause, 2 Previous Track, 3 None, 4 Voice Assistant, 5 Switch ANC Mode; triple 0 Previous Track, 1 Play/Pause, 2 Next Track, 3 None, 4 Voice Assistant, 5 Switch ANC Mode. V2 uses two bytes per assignment, `(target << 5) | pattern` followed by an action. Earbud targets are Left 0, Right 1; headset targets MFB 0, Volume+ 1, Volume- 2. Patterns: 0 Single Tap, 1 Double Tap, 2 Triple Tap, 3 Hold 2s, 4 Single Press + LongPress, 5 Double Press + Long Press, 6 Four Tap. Actions: 0 None, 1 Play/Pause, 2 Next Track, 3 Previous Track, 4 Voice Assistant, 5 Volume Up, 6 Volume Down, 7 Switch ANC Mode, 8 Transparency on/off, 9 Switch Audio Source. Example: V2 right double tap to next track is `21 02`. The controller's model action table (`gestureActions` in PairFree's data) restricts the options each slot offers; AVENTHO 200's app build has no key editor, so its mapping remains a report question.

### Modern never send

`modern.factory_reset` (0x5D), `modern.ota.firmware_update` and `modern.reset_usage_statistics` (0x21) are never sent. PairFree's `allowed` list is closed and rejects them.

## Never send

The 28 commands marked `never_send: true` in the research package are listed in `data/beyerdynamic/research/OPEN.md`: legacy factory reset; BHP factory reset, immediate power off, Mimi commands 10..15, EarPatron reset 19 and reset input pattern 25; GAIA VM upgrade commands; modern reset usage statistics, factory reset and firmware update. PairFree never sends factory reset, firmware-update, reboot or power-off traffic without explicit confirmation in the moment, and never sends factory reset or firmware traffic at all.

[models]: MODELS.md
[settings]: SETTINGS.md
[virtual]: VIRTUAL_TESTING.md
