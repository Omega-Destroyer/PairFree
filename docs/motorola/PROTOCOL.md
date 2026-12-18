# Motorola — protocol (Motorola MIPP PDU)

This is a new protocol family, **Motorola MIPP PDU**, read from the app `Moto Buds 2.001.01.24-Release` (`com.motorola.budslib.kmp`). No PairFree family was found to match its framing. All facts below are `read` from code unless noted.

## 1. Transports and UUIDs

### 1.1 Classic SPP/RFCOMM (default for every bundled model)

- `AndroidBudsSppTransport` opens RFCOMM on service UUID `fc9d9fe0-4899-11ee-be56-0242ac120002`. For a bonded device it uses the secure RFCOMM socket; for an unbonded device it uses the insecure socket.
- Writes are raw bytes (no extra length prefix); reads use 4096-byte chunks and are reframed by `PduParser` / `BudsProxy` using the `HEAD` length field. On READY the transport calls `BudsProxy.a()` which starts init requests; there is no MIPP handshake on SPP.
- OTA firmware update uses a separate SPP service UUID `66666666-6666-6666-6666-666666666666` (`BudsSession.m`). This is NEVER_SEND and is not a PDU opcode.
- Bundled `assets/buds_features.json` rows have no `transport_type` or `hex_model_id`; `AndroidBudsBluetoothManager.a` lines 172-194 selects GATT only when the row it reads from the bundled asset has `transport_type == "kmp_ble"`, otherwise SPP. `FeaturesConfigManager.f` can prefer a newer/equal `<cacheDir>/buds_features.json` for feature/model data; see [OPEN.md](OPEN.md).

### 1.2 Bluetooth LE GATT (conditional, live code)

Accepted service UUIDs: `fc9d9fe0-4899-11ee-be56-0242ac120002`, `00009fe0-4899-11ee-be56-0242ac120002`, `fc9d9fef-4899-11ee-be56-0242ac120002`, `66666666-6666-6666-6666-666666666666`.

| Role | Characteristics |
|---|---|
| notify (short; also MIPP handshake receive) | `fc9d9ff1-4899-11ee-be56-0242ac120002`, `00009ff1-4899-11ee-be56-0242ac120002` |
| notify (long) | `fc9d9ff3-4899-11ee-be56-0242ac120002`, `00009ff3-4899-11ee-be56-0242ac120002` |
| notify/write fallback | `fc9d9fff-4899-11ee-be56-0242ac120002`, `77777777-7777-7777-7777-777777777777` |
| write (short; MIPP handshake writes) | `fc9d9ff0-4899-11ee-be56-0242ac120002`, `00009ff0-4899-11ee-be56-0242ac120002` |
| write (default framed PDU write) | `fc9d9ff2-4899-11ee-be56-0242ac120002`, `00009ff2-4899-11ee-be56-0242ac120002` |

CCCD is `00002902-0000-1000-8000-00805f9b34fb`. `AndroidBudsGattTransport.writeData` defaults to write characteristic `fc9d9ff2-4899-11ee-be56-0242ac120002` (line 205); `BudsProxy` framed PDU writes use that default. The handshake explicitly writes to `fc9d9ff0-4899-11ee-be56-0242ac120002`. READY waits for handshake completion and all notifications enabled; the handshake starts after the CCCD descriptor write succeeds for short notify `fc9d9ff1-4899-11ee-be56-0242ac120002`.

## 2. MIPP handshake (GATT only, seven steps, 5000 ms per step)

| Step | Direction | Bytes | Meaning |
|---|---|---|---|
| 1 | buds -> app (notify) | `01 01 01` | hello; starts key exchange |
| 2 | app -> buds (write fc9d9ff0) | `02 40` + 64-byte public key | secp256r1 (`ECGenParameterSpec("secp256r1")`) public key X||Y, 32+32 bytes; private scalar 32 bytes |
| 3 | buds -> app | `03 01 00` | key exchange ack; length >=3, byte2 error 0 |
| 4 | buds -> app | `04 10` + 16-byte ciphertext | AES-ECB-NoPadding of scanned 6-byte address + 10 zero bytes |
| 5 | app -> buds | `04 10` + 16-byte ciphertext | AES-ECB-NoPadding of reversed 6-byte address + 10 random bytes |
| 6 | buds -> app | `05 00` | handshake complete |
| 7 | app -> buds | `05 00` | echo complete |

Key derivation: ECDH shared secret from local private scalar and peer public key (`AndroidCryptoKit.a(peerPub, localPriv)`), then the first 16 bytes of SHA-256(sharedSecret) are used as the AES-128 key (`AndroidCryptoKit`, `BudsSecurity`). Step 4 decrypted plaintext byte0..5 is compared with the scanned address forward and reversed; `MippHandshakeHandler` aborts if the model id is not in `ModelRegistry`. `ModelRegistry` maps four ids to anti-spoofing public keys: `0x1A2901` (XT2641-1 bass), `0x1A2B01` (XT2643-1 uke), `0x1A2B02` (XT2643-2 uke_lite) and `0x1A2D01` (XT2645-1 violin); the key values are not reproduced here. Step timeouts are 5000 ms.

## 3. Frame, CRC and PDU types

```
HEAD | length u16 LE | opcode u16 BE | type u8 | result u8 | payloadLen u16 LE | seq u16 LE | payload | CRC32 u32 LE | TAIL
```

- `HEAD` is bytes `48 45 41 44` (ASCII HEAD); `TAIL` is bytes `54 41 49 4c` (ASCII TAIL).
- `length` is the body length: `opcode(2) + type(1) + result(1) + payloadLen(2) + seq(2) + payloadLen` = `8 + payload.length`. It counts the body only, not the 4-byte HEAD or the 2-byte length field.
- `opcode` is big-endian. `payloadLen`, `seq`, `length` and CRC are little-endian. `PduParser.b` reads little-endian integers; `PduParser.j` builds big-endian 4-byte integers; `PduParser.c` reverses bytes; `PduParser.e` reads big-endian floats and callers pass reversed 4-byte slices so float fields on the wire are little-endian.
- CRC-32 is the standard reflected CRC-32, polynomial `0xEDB88320`, initial value `0xFFFFFFFF`, final xor `0xFFFFFFFF` (`PduParser.h`), computed over `HEAD + length bytes + body` and stored little-endian. Python `zlib.crc32` gives the same value.
- The builder `BudsProxy.q` always emits type `128` (command ack), result `0` (except replies); parser reads opcode at body offset 0 BE, type at offset 2, result at offset 3, payload length at offset 4 LE, sequence at offset 6 LE, payload from offset 8. Parser first strips `HEAD`/`TAIL` and checks CRC.

PDU types: `0` command no ack; `32` response no ack; `64` notification no ack; `128` command ack; `160` response ack; `192` notification ack. Notifications are direction `notification` in `commands.json`; replies to reads/writes are recorded with their request, not as separate unasked notifications.

### 3.1 Sequence rules (`BudsProxy.q` lines 1632-1677)

- Opcode `0` or `1`: sequence 0.
- Opcode `1282`: reset counter h to 0, sequence = f++, then opcode `1283`: sequence = h++.
- Opcode `1792`: reset counter g to 0, sequence 0, then opcode `1793`: sequence = g++.
- All other opcodes: sequence = f++ (separate counter f, starting 0; reset in `BudsProxy.p()`).

### 3.2 READY and init

- On transport READY, `BudsProxy.a()` (and `sendInitCommands$1`) sends `A = {0, 1}` (get profile version, get support features); retry interval 2000 ms, three tries (RetryHelper).
- On a feature reply, `BudsProxy.j`: if feature group 0 bit 11 (`SUPPORT_CONFIGURATIONS`) is set in the first FeatureUnit, the app sends opcode `11` payload `FC FF 05 00` (`PduParser.c(PduParser.j(393212))`, line 1301) and stops further init; otherwise it sends `B = {3, 4, 5, 6, 12, 10}` (device name, hardware info, battery, primary earbud, channel id, colour), then `C = {2, 256, 512, 514}` (configs list, toggle configs, ANC mode, adaptation status), then `D = {768, 769, 770, 772}` (EQ state, available sets, selected set, band count).
- Opcode `4` hardware info or opcode `6` primary earbud received triggers `q(787, null)` after 1000 ms and marks the session ready (`BudsProxy.k`; `BudsProxy.g()` sends 769 for EQ sets).

## 4. Configuration type table (`BudsConfigType` 0..42 and `PduParser.g`)

`PduParser.g(configType, isGet)` maps config type to opcode. Types not listed in the switch map to `65535` and log an error: 4, 6, 12, 14, 15, 16, 17, 18, 20, 22, 23, 26, 28, 29, 36 (some still have dedicated layers or list-only support).

| Id | Config type | Get opcode | Set opcode | Notes |
|---|---|---|---|---|
| 0 | DEMO_STATE | 259 | 260 | demo mode |
| 1 | NOISE_CONTROL_ANC | 512 | 513 | 2-byte mode/type |
| 2 | NOISE_CONTROL_ADAPTIVE_HEARING | 514 | 515 | status 2-byte; set 1-byte state |
| 3 | FIT_STATE | 1024 | 1024 | same opcode both; payload state |
| 4 | FIT_STATUS | — | — | status arrives as 1025 notification |
| 5 | IN_EAR_DETECTION | 1026 | 1027 | 1 byte state |
| 6 | IN_EAR_STATUS | — | — | status 1028 notification |
| 7 | FIND_DEVICE | 1029 | 1029 | left,right bytes |
| 8 | SPATIAL_AUDIO | 778 | 779 | 2-byte state mapping |
| 9 | LE_AUDIO | 1034 | 1035 | read 2 bytes support/state; write 1 byte |
| 10 | HI_RES | 780 | 781 | read 2-byte support/state or 1-byte; write 1 |
| 11 | GAME_MODE | 782 | 783 | low latency |
| 12 | TOGGLE | 256 | 258 | gesture toggle configs |
| 13 | DUAL_CONNECTION_STATE | 1030 | 1031 | write support,state; read special/2-byte |
| 14 | DUAL_CONNECTION_DEVICE | 1032 | — | peer detail; no set |
| 15 | EQUALISER_STATE | 768 | — | present flag |
| 16 | EQUALISER_AVAILABLE_EQ_SETS | 769 | — | available presets |
| 17 | EQUALISER_EQ_SET | 770 | 771 | selected preset byte |
| 18 | EQUALISER_EQ_NUM_OF_BANDS | 772 | — | band count |
| 19 | EAR_CANAL | 518 | 518 | status arrives 519; no caller for set |
| 20 | IN_CASE_STATUS | — | — | status 1036 notification |
| 21 | VOLUME_BOOST | 787 | 788 | 1 byte |
| 22 | CRYSTAL_TALK | 65535 | 65535 | phone preference only; no wire path found |
| 23 | ASR | 65535 | 65535 | no screen path |
| 24 | FMD_VALUES_CONFIG | 1536 | 1537 | FMD values; no UI caller |
| 25 | AUTO_VOLUME | 790 | 791 | 1 byte |
| 26 | QUICK_RECORDING | 65535 | 65535 | no screen path |
| 27 | CASE_RECORDING | 792 | 793 | 1 byte |
| 28 | MOTO_AI | 65535 | 65535 | phone broadcast/gesture only |
| 29 | MOTO_AI_CATCH_ME_UP | 65535 | 65535 | no screen path |
| 30 | BASS_ENHANCEMENT | 796 | 797 | 1 byte |
| 31 | LOGCOLLECT_DATA_STATUS | 1792 | — | diagnostic |
| 32 | LOGCOLLECT_DATA | 1793 | — | diagnostic |
| 33 | CHECKPOINT_DATA_CURRENT_TIME | — | 1280 | 4-byte BE epoch seconds |
| 34 | CHECKPOINT_DATA_STATUS | 1282 | — | LE u16 |
| 35 | CHECKPOINT_DATA | 1283 | — | 10-byte records |
| 36 | AUDIO_SHARING | 65535 | 65535 | dedicated opcodes 2560-2562 |
| 37 | DANGER_DETECTION | 520 | 521 | 1 byte |
| 38 | LOG_DATA_TYPE | 1794 | — | 1 byte |
| 39 | MAX_VOLUME_PROTECTION | 523 | 524 | 1 byte |
| 40 | BOOST_VOICE_STRONGLY | 526 | 527 | 1 byte |
| 41 | CONVERSATION_AWARENESS | 529 | 530 | state + own + other durations |
| 42 | LEAKAGE_COMPENSATION | 799 | 800 | 1 byte |

### 4.1 Supported-configuration list (`PduParser.k` / `payloadToConfigs`)

Opcode 2 or 11 list payload: byte0 count, then `count` records of 3 bytes `{recordType, support, state}` starting at offset 1. The record parser maps record types 0..27 to config objects: 0 AdaptationStatusConfig, 1 SpatialAudioConfig, 2 HiResConfig, 3 GameModeConfig, 4 InEarDetectionConfig (state from record state byte), 5 DualConnectionConfig, 6 LeAudioConfig, 7 DemoConfig, 8 VolumeBoostConfig, 9 CrystalTalkConfig, 10 AsrConfig, 11 FmdValuesConfig, 12 AutoVolumeConfig, 13 QuickRecordingConfig, 14 CaseRecordingConfig, 15 MotoAiConfig, 16 MotoAiCmuConfig, 17 BassEnhancementConfig, 18 LogCollectDataConfig (adds two: types 31/14 and 0/15), 19 CheckPointDataConfig (adds three: 33/34/35), 20 AudioSharingConfig, 22 DangerDetectionConfig, 23 LogDataTypeConfig, 24 MaxVolumeProtectionConfig, 25 BoostVoiceStronglyConfig, 26 ConversationAwarenessConfig, 27 LeakageCompensationConfig. Record type 21 has no parser branch.

## 5. Command and opcode table (105 PDU opcodes, plus 7 MIPP handshake frames)

The complete machine-readable table is in `commands.json` (112 entries). Every entry below is `read`; payload layouts and values are also in `commands.json` and [settings.md](settings.md).

| Opcode | Name | Direction | Payload / reply | Values / notes |
|---:|---|---|---|---|
| 0 | get_profile_version | read | empty payload; reply: payload bytes 0..2 major/minor/patch profile version as parsed by BudsProxy; profile >= 1.8 sets the configurations flag |  |
| 1 | get_support_features | read | empty payload; reply: byte0 record count; each record is feature id (byte), 2 feature/version bytes, action-count byte, then that many action bytes; records are contiguous; parser maps feature id to bit mask | No control in controls.json references this message; it is connection setup, diagnostic, or a capability reply. Checked: all screens and DeviceClientImpl/BudsSession callers. |
| 2 | get_support_configurations | read | empty payload; reply: list of 3-byte records: configId, support byte, state byte; PduParser.k payloadToConfigs maps each configId to a config object and adds derived sub-configs for log/checkpoint | No control in controls.json references this message; it is connection setup, diagnostic, or a capability reply. Checked: all screens and DeviceClientImpl/BudsSession callers. |
| 3 | get_device_name | read | empty payload; reply: NUL-terminated UTF-8 device name (PduParser.d) |  |
| 4 | get_hardware_info | read | empty payload; reply: bytes 0..29 model id string NUL-terminated; 30..48 left serial; 49..67 right serial; 68..86 case serial; 87..90 firmware version string; 91..93 hardware version bytes |  |
| 5 | get_battery_level | read | empty payload; reply: payload >=3 bytes: left, right, case. 0xFF means absent (-1); else bit7 charge flag and low 7 bits percentage capped at 100 (BatteryInfo/ChargeStatus) |  |
| 6 | get_primary_earbud | read | empty payload; reply: primary side selector plus 6-byte left/right address fields (addresses not reproduced; parser PduParser.i) | No control in controls.json references this message; it is connection setup, diagnostic, or a capability reply. Checked: all screens and DeviceClientImpl/BudsSession callers. |
| 7 | set_device_name | write | UTF-8 device name bytes without NUL terminator (StringsKt.s returns getBytes UTF-8; viewmodel sends q(7, bytes)); read parser expects NUL-terminated UTF-8; reply: device name readback/notification opcode 3 |  |
| 8 | primary_earbud_changed | notification | primary side plus 6-byte address fields; reply: none |  |
| 9 | battery_level_changed | notification | same 3-byte battery layout as opcode 5; reply: none |  |
| 10 | get_earbuds_color | read | empty payload; reply: colour id byte used for model colour/theme selection | Connection/theme metadata; no user-facing setting control; checked: BudsProxy/BudsFeatureManager callers |
| 11 | list_support_info_and_configs | write | app sends FC FF 05 00 (PduParser.c(PduParser.j(393212))) when profile >= 1.8 and feature group 0 bit 11 (SUPPORT_CONFIGURATIONS) is set; reply: config list used to populate supported/state fields | Connection capability negotiation during init; not a user setting; checked: BudsProxy.j init path |
| 12 | get_channel_id | read | empty payload; reply: channel/region id; app sets India SKU flag when value == 1 (affects Volume boost visibility) | Connection region detection used by Volume boost gating; no direct user-facing control; checked: BudsDetailedInfoViewModel line 949 |
| 15 | read_random_nonce | read | empty payload; reply: random nonce bytes | Security/connection helper; no caller in UI screens; checked: searched BudsProxy and DeviceClientImpl |
| 16 | read_account_key | read | empty payload; reply: account key bytes | Security/account helper; no caller in UI screens; checked: searched BudsProxy and DeviceClientImpl |
| 256 | get_toggle_configs | read | empty payload; reply: payload length L; half = L/2; left[i] = payload[1+2i], right[i] = payload[half+1+2i] for i in 0..min(6, half/2 - 1) (BudsProxy parser) |  |
| 257 | get_toggle_config | read | unit byte; optional index? parser accepts >=3 bytes as unit/index/action; reply: unit/index/action bytes (ToggleUnit) | Per-slot gesture read used by GestureControlsViewModel refresh; no dedicated control row; checked: GestureControlsViewModel |
| 258 | set_toggle_config | write | 3 bytes: unit (0 left, 1 right, 255 demo/phone, 253 reset sentinel), slot index 0..6, action byte; reply: opcode 261 notification with unit/index/action; values: unit: 0 left, 1 right, 253 reset sentinel, 255 demo; index 0..6; action byte from gesture action table |  |
| 259 | get_demo_state | read | empty payload; reply: demo mode state byte | Demo/tutorial state read; tutorial start is pdu:260 and pdu:258; checked: GestureTutorialsViewModel |
| 260 | set_demo_state | write | 1 byte state: 0 stop, 1 start demo/tutorial mode; reply: opcode 262 demo state notification |  |
| 261 | toggle_config_status_changed | notification | unit, index, action bytes (demo unit 255 reports tutorial gesture); reply: none |  |
| 262 | demo_state_changed | notification | demo state byte; reply: none |  |
| 512 | get_current_anc_mode | read | empty payload; reply: 2 bytes: byte0 noise mode, byte1 type. Read mapping in z2 case 21: mode0 Off; mode1 type1 Adaptive else Noise Cancellation; mode2 Transparency (type0 and type4 are both shown Transparency) |  |
| 513 | set_current_anc_mode | write | 2 bytes: byte0 mode, byte1 type. UI writes: Off 00 00; Adaptive 01 01; Noise Cancellation 01 03; Transparency 02 00; reply: opcode 516 notification / readback opcode 512; values: mode 0/1/2; type pairs 00 Off, 01 01 Adaptive, 01 03 Noise Cancellation, 02 00 Transparency; read state 02 04 displays Transparency |  |
| 514 | get_adaptation_status | read | empty payload; reply: 2 bytes: byte0 state, byte1 schemePresent (parser builds int[]{byte1, byte0}); support/state also merged from supported-config list configId 2 |  |
| 515 | set_adaptation_status | write | 1 byte state (0 off/cancel, 1 use profile/start test); PduParser.g type 2 maps both get/set to 514/515; reply: opcode 517 notification / readback opcode 514 |  |
| 516 | anc_mode_changed | notification | same 2 bytes as opcode 512; reply: none |  |
| 517 | adaptation_status_changed | notification | same 2 bytes as opcode 514; reply: none |  |
| 518 | set_ear_canal_state | write | 1 byte state; PduParser.g type 19 maps get and set to 518; reply: opcode 519 ear canal status indication | No caller in this build: EarCanalConfig arrives through opcode 519 notification and test state is written via pdu:515; checked: searched DeviceClientImpl/BudsSession/BudsDetailedInfoViewModel for type 19 writes |
| 519 | ear_canal_status_indication | notification | 1 byte result: byte0=1 means ear canal profile/test succeeded (BudsDetailedInfoViewModel listener reads EarCanalConfig.c == 1); reply: none |  |
| 520 | get_danger_detection_state | read | empty payload; reply: 1 byte state; support from supported-config list configId 22; values: 0 Off, 1 On |  |
| 521 | set_danger_detection_state | write | 1 byte state (0/1); reply: opcode 522 notification / readback opcode 520; values: 0 Off, 1 On |  |
| 522 | danger_detection_state_changed | notification | 1 byte state; reply: none |  |
| 523 | get_max_volume_protection_state | read | empty payload; reply: 1 byte state; support from supported-config list configId 24 |  |
| 524 | set_max_volume_protection_state | write | 1 byte state (0/1); reply: opcode 525 notification / readback opcode 523; values: 0 Off, 1 On |  |
| 525 | max_volume_protection_state_changed | notification | 1 byte state; reply: none |  |
| 526 | get_boost_voice_strongly_state | read | empty payload; reply: 1 byte state; support from supported-config list configId 25 |  |
| 527 | set_boost_voice_strongly_state | write | 1 byte state (0/1); reply: opcode 528 notification / readback opcode 526; values: 0 Off, 1 On |  |
| 528 | boost_voice_strongly_state_changed | notification | 1 byte state; reply: none |  |
| 529 | get_conversation_awareness_state | read | empty payload; reply: payload bytes: byte0 state (c), byte1 own-voice duration seconds (d), byte2 other-voice duration seconds (e); support byte (b) comes from supported-config list configId 26; values: state 0 Off, 1 On; own duration seconds in UI range 6..9 |  |
| 530 | set_conversation_awareness_state | write | byte0 state; optional byte1 own-voice duration seconds when d>0; optional byte2 other-voice duration seconds when d>0 and e>0 (BudsProxy.r ConversationAwarenessConfig); reply: opcode 531 notification / readback opcode 529; values: state 0 Off, 1 On; own-voice duration wire seconds 6..9 (UI SeekBar max=3, displayed progress+6) |  |
| 531 | conversation_awareness_state_changed | notification | same 3-byte layout as opcode 529; reply: none |  |
| 768 | get_eq_state | read | empty payload; reply: 1 byte present flag (1 = equaliser config present); parser builds EqualiserConfig.b |  |
| 769 | get_available_eq_sets | read | empty payload; reply: byte0 count, byte1 ignored, ids from byte2 onward (each one byte); if set 63 appears the app requests user set config via opcode 773 |  |
| 770 | get_eq_set | read | empty payload; reply: 1 byte selected set id (1..4, 63 manual); parser stores in EqualiserConfig.e |  |
| 771 | set_eq_set | write | 1 byte preset id: 1 Brilliant treble, 2 Bass boost, 3 Vocal boost, 4 Balanced, 63 Manual; reply: opcode 776 notification / readback opcode 770; values: 1 Brilliant treble, 2 Bass boost, 3 Vocal boost, 4 Balanced, 63 Manual |  |
| 772 | get_user_eq_num_of_bands | read | empty payload; reply: number of bands byte/int from parser (5 or 10) |  |
| 773 | get_user_set_config | read | 1 byte set number 63 for the user set; reply: payload layout: byte0 setNum 63; bytes1..4 left gain float LE; 5..8 right gain float LE; 9..12 number of bands int LE; then per band 16 bytes: type int LE, gain float LE, frequency float LE, Q float LE |  |
| 774 | set_user_set_config | write | byte0 set number 63; byte1..4 left gain float LE; byte5..8 right gain float LE; byte9..12 number of bands int LE; each band 16 bytes: type int LE (default 16777216), gain float LE, frequency float LE, Q float LE (default 0.75). 5-band type uses frequencies 100,300,1000,3000,10000 Hz for XT2645-1/Violin; 10-band uses 47,234,469,844,1313,2250,3750,5813,9000,13875 Hz; reply: opcode 777 notification / readback opcode 773 |  |
| 775 | eq_state_changed | notification | 1 byte present/state flag; reply: none |  |
| 776 | eq_set_changed | notification | 1 byte selected set id; reply: none |  |
| 777 | eq_user_bands_changed | notification | user set config payload (same layout as opcode 773); reply: none |  |
| 778 | get_spatial_audio_state | read | empty payload; reply: 2 bytes: byte0 enabled flag, byte1 head-tracking flag; (1,0)->state1 On, (1,1)->state2 On/Head tracking, otherwise state0 Off; support also from supported-config list record type 1 |  |
| 779 | set_spatial_audio_state | write | 2 bytes: Off 00 00, On 01 00, Head tracking 01 01 (BudsProxy.r SpatialAudioConfig); reply: opcode 784 notification / readback opcode 778; values: 0 Off -> 00 00; 1 On -> 01 00; 2 Head tracking -> 01 01 |  |
| 780 | get_hi_res_mode | read | empty payload; reply: if length>=2 bytes: byte0 support (b), byte1 state (c); if length==1: state=byte0; support also from supported-config list record type 2 |  |
| 781 | set_hi_res_mode | write | 1 byte state (0/1); reply: opcode 785 notification / readback opcode 780; values: 0 Off, 1 On |  |
| 782 | get_game_mode | read | empty payload; reply: 1 byte state; support from supported-config list record type 3 (GameModeConfig) |  |
| 783 | set_game_mode | write | 1 byte state (0/1); reply: opcode 786 notification / readback opcode 782; values: 0 Off, 1 On |  |
| 784 | spatial_audio_state_changed | notification | same 2 bytes as opcode 778; reply: none |  |
| 785 | hi_res_mode_state_changed | notification | 1 or 2 bytes as opcode 780; reply: none |  |
| 786 | game_mode_state_changed | notification | 1 byte state; reply: none |  |
| 787 | get_volume_boost_state | read | empty payload; reply: 1 byte state; support from supported-config list record type 8 (VolumeBoostConfig) |  |
| 788 | set_volume_boost_state | write | 1 byte state (0/1); reply: opcode 789 notification / readback opcode 787; values: 0 Off, 1 On |  |
| 789 | volume_boost_state_changed | notification | 1 byte state; reply: none |  |
| 790 | get_auto_volume_state | read | empty payload; reply: 1 byte state; support from supported-config list record type 12 (AutoVolumeConfig) |  |
| 791 | set_auto_volume_state | write | 1 byte state (0/1); reply: opcode 794 notification / readback opcode 790; values: 0 Off, 1 On |  |
| 792 | get_case_recording_state | read | empty payload; reply: 1 byte state; support from supported-config list record type 14 (CaseRecordingConfig) |  |
| 793 | set_case_recording_state | write | 1 byte state (0/1); reply: opcode 795 notification / readback opcode 792; values: 0 Off, 1 On |  |
| 794 | auto_volume_state_changed | notification | 1 byte state; reply: none |  |
| 795 | case_recording_state_changed | notification | 1 byte state; reply: none |  |
| 796 | get_bass_enhancement_state | read | empty payload; reply: 1 byte state; support from supported-config list record type 17 (BassEnhancementConfig) |  |
| 797 | set_bass_enhancement_state | write | 1 byte state (0/1); reply: opcode 798 notification / readback opcode 796; values: 0 Off, 1 On |  |
| 798 | bass_enhancement_state_changed | notification | 1 byte state; reply: none |  |
| 799 | get_leakage_compensation_state | read | empty payload; reply: 1 byte state; support from supported-config list record type 27 (LeakageCompensationConfig) |  |
| 800 | set_leakage_compensation_state | write | 1 byte state (0/1); reply: opcode 801 notification / readback opcode 799; values: 0 Off, 1 On |  |
| 801 | leakage_compensation_state_changed | notification | 1 byte state; reply: none |  |
| 1024 | set_fit_state | write | 1 byte state: 1 start fit test, 0 cancel (BudsSession.q/DeviceClientImpl.D type 3); reply: opcode 1025 fit status notifications; values: 0 cancel, 1 start |  |
| 1025 | fit_status_changed | notification | 2 bytes: byte0 left result, byte1 right result; 1 = pass, others fail values mapped by FitTestFragment (2 pass UI, 3 fail, P0 failure kind 1 left, 2 right, 3 both); reply: none |  |
| 1026 | get_in_ear_detection_state | read | empty payload; reply: 1 byte state (0/1); same parser branch as 1037; supported-config list record type 4 (in_ear uses iB4 state byte) |  |
| 1027 | set_in_ear_detection_state | write | 1 byte state (0/1); reply: opcode 1037 notification / readback opcode 1026; values: 0 Off, 1 On |  |
| 1028 | in_ear_status_changed | notification | 2 bytes: byte0 left status, byte1 right status; reply: none |  |
| 1029 | find_my_device | write | 2 bytes: left ring (1) / stop (0), right ring (1) / stop (0); BudsSession.s(left,right); reply: opcode 1038 notification; values: 0 stop, 1 ring per earbud |  |
| 1030 | get_dual_connection_state | read | empty payload; early parser branch builds DualConnectionConfig(0,7) with {1, byte0}; general config branch and supported-config list record type 5 read byte0 support and byte1 state; reply: opcode 1039 notification |  |
| 1031 | set_dual_connection_state | write | 2 bytes: support byte (cached support or default 1), state byte (0/1); BudsProxy.s special-cases config type 13; reply: opcode 1039 notification / readback opcode 1030; values: state 0 Off, 1 On; support byte 1 default |  |
| 1032 | get_dual_connection_device | read | empty payload; reply: dual-connection peer device information bytes | Peer-device detail read; no user setting maps a write to it; checked: searched DeviceClientImpl/BudsDetailedInfoViewModel |
| 1033 | dual_connection_device_changed | notification | peer device information bytes; reply: none |  |
| 1034 | get_le_audio_state | read | empty payload; reply: 2 bytes: byte0 support (LeAudioConfig.b), byte1 state (c); supported-config list record type 6 |  |
| 1035 | set_le_audio_state | write | 1 byte state (0/1) via generic BudsProxy.s(9,state); reply: opcode 1040 notification / readback opcode 1034; values: 0 Off, 1 On |  |
| 1036 | in_case_status_indication | notification | 2 bytes: byte0 left in case, byte1 right in case (1 = in case); UI shows case screen when both == 1; reply: none |  |
| 1037 | in_ear_detection_state_notification | notification | 1 byte state (same layout as opcode 1026); reply: none |  |
| 1038 | find_my_device_state_notification | notification | 2 bytes: left/right ringing state; reply: none |  |
| 1039 | dual_connection_state_changed_notification | notification | 2 bytes support/state or state per parser branch; reply: none |  |
| 1040 | le_audio_state_changed_notification | notification | 2 bytes support/state; reply: none |  |
| 1280 | set_current_time | write | 4-byte big-endian epoch seconds (BudsProxy.t); reply: none or time ack | Checkpoint-data timestamp written by diagnostics flow; no user-facing control; checked: searched BudsProxy/DeviceClientImpl screens |
| 1281 | check_point_data_changed | notification | checkpoint status/data notification bytes; reply: none |  |
| 1282 | get_check_point_data_status | read | empty payload; reply: little-endian u16 status/count (CheckPointDataConfig) | Diagnostics checkpoint status; no caller in UI screens; checked: searched DeviceClientImpl/BudsSession |
| 1283 | get_check_point_data | read | empty payload; reply: sequence of 10-byte records parsed into checkpoint action data | Diagnostics checkpoint data; no caller in UI screens; checked: searched DeviceClientImpl/BudsSession |
| 1536 | get_fmd_config_values | read | empty payload; reply: FmdValuesConfig fields c,d,e parsed from bytes (c int byte0, d/e little-endian 16-bit values) | Find Hub/FMD configuration values have no UI caller in this build; FindMyDeviceFragment uses local preference and Google Find Hub only; checked: FindMyDeviceFragment, DeviceClientImpl, BudsSession |
| 1537 | set_fmd_config_values | write | 12 bytes: three 4-byte big-endian integers (BudsProxy.r FmdValuesConfig c,d,e); reply: none/readback opcode 1536 | No UI caller in this build; checked: FindMyDeviceFragment uses local switch and Google Find Hub, no DeviceClientImpl write found |
| 1792 | get_log_collect_data_status | read | empty payload; reply: little-endian u16 count/status | Firmware diagnostic log collection status; no user setting; checked: searched UI screens |
| 1793 | get_log_collect_data | read | empty payload; reply: raw log data chunks | Firmware diagnostic log collection; no user setting; checked: searched UI screens |
| 1794 | get_log_data_type | read | empty payload; reply: 1 byte log data type | Firmware log data type query; no user setting; checked: searched UI screens |
| 2560 | audio_sharing_control | write | action byte (0 disconnect/stop, 1 share/connect, 2 join), 3-byte big-endian broadcastId, nameLen byte, UTF-8 name bytes, codeLen byte, code bytes (PduParser.a); reply: opcode 2562 notification / readback opcode 2561; values: action 0 disconnect, 1 share, 2 join |  |
| 2561 | get_audio_sharing_state | read | empty payload; reply: status byte0 (0/1/2 else -1), broadcastId bytes1..3 BE, nameLen byte4, name UTF-8, codeLen, code bytes |  |
| 2562 | audio_sharing_notification | notification | same layout as opcode 2561; reply: none |  |

MIPP handshake frames are `mipp:1`..`mipp:7` in `commands.json` and are described in section 2.

## 6. Payload details by feature

### 6.1 Battery and hardware info

Opcodes 5 and 9: payload >=3 bytes, byte0 left, byte1 right, byte2 case. `0xFF` means absent (-1). Otherwise bit7 is the charging flag and bits 0..6 are percentage capped at 100 (`BudsProxy.k` lines 1320-1345; `BatteryInfo`, `ChargeStatus`). Opcode 4 HardwareInfo: bytes 0..29 model id string NUL-terminated, 30..48 left serial string, 49..67 right serial string, 68..86 case serial string, 87..90 firmware version string, 91..93 hardware version bytes (`HardwareInfo`; serials are not reproduced). Opcode 3 device name uses `PduParser.d` (NUL-terminated UTF-8); opcode 7 writes UTF-8 bytes without NUL from `StringsKt.s` (`BudsDetailedInfoViewModel.Z` lines 2230-2234).

### 6.2 ANC and adaptation

Opcode 512/516 payload two bytes `{mode, type}` (`NoiseConfig.b/c`). Screen reads with `z2` case 21: mode 0 Off; mode 1 type 1 Adaptive, otherwise Noise Cancellation; mode 2 Transparency (type 0 and type 4 both display Transparency). Writes from `BudsDetailFragment.setupANCSetting` lines 813-822: Off `00 00`, Adaptive `01 01`, Noise Cancellation `01 03`, Transparency `02 00`; `BudsSession.q` maps internal state 0..4 to these pairs and logs unexpected pairs. Opcode 514/517 payload: byte0 state, byte1 schemePresent (`BudsProxy` parser builds `new int[]{byte1, byte0}`; `AdaptationStatusConfig` toString "schemePresent, state"); write 515 payload one byte state (`BudsProxy.s(2,state)`). Opcode 518 set ear canal state is mapped but has no caller in this build; 519 notification byte0 result 1 means success (`BudsDetailedInfoViewModel` lines 1407-1415).

### 6.3 Equalizer and audio features

Opcode 768 payload byte0 present flag (1 = present). Opcode 769 payload byte0 count, byte1 ignored, ids from byte2; if id 63 is in the list `BudsProxy` sends opcode 773 payload `{63}`. Opcode 770/776 byte0 selected set id: 1 Brilliant treble, 2 Bass boost, 3 Vocal boost, 4 Balanced, 63 Manual; 0 Off in assistant/device-state mapping. Opcode 771 write byte0 preset id (`DeviceClientImpl.F` line 239). Opcode 772 byte0 band count. Opcodes 773/774/777 user set config: byte0 set number 63; bytes 1..4 left gain float LE; bytes 5..8 right gain float LE; bytes 9..12 number of bands int LE; then each band 16 bytes starting offset 13: type int LE (default 16777216), gain float LE, frequency float LE, Q float LE (default 0.75). Parser clamps gains +/-10 dB for 5 bands, +/-3 dB for 10; `BudsProxy.f` defaults left/right -8.0, Q 0.75, gain 0.0, set 63; `BudsSession.r` rebuilds when list missing/mismatched/unchanged handling. 5-band frequencies (`EqualiserBandUnit.e`, used only when model id `XT2645-1` or name contains Violin): 100,300,1000,3000,10000 Hz. 10-band (`EqualiserBandUnit.f`): 47,234,469,844,1313,2250,3750,5813,9000,13875 Hz.

Spatial Audio 778/784: byte0 enabled, byte1 head-tracking; (1,0)->state1 On, (1,1)->state2 On|Head tracking, else state0 Off; write 779 maps state0->`00 00`, state1->`01 00`, state2->`01 01` (`BudsProxy.r`, `DolbyUtil.d`). Hi-Res 780/785: read byte0 support + byte1 state if length>=2, else byte0 state; write 781 byte state via `BudsProxy.s(10,state)`. Low Latency 782/786 and 783 write byte state via `BudsProxy.s(11,state)`. Volume boost 787/789, 788 write via `BudsProxy.s(21,state)`. Auto Volume 790/794, 791 write via `BudsProxy.s(25,state)`. Case recording 792/795, 793 write via `BudsProxy.s(27,state)`. Bass Enhancement 796/798, 797 write via `BudsProxy.s(30,state)`. Leakage Compensation 799/801, 800 write via `BudsProxy.s(42,state)`. Sound recognition 520/522, 521 write via `BudsProxy.s(37,state)`. Max volume protection 523/525, 524 write via `BudsProxy.s(39,state)`. Voice enhancement 526/528, 527 write via `BudsProxy.s(40,state)`. All these toggle writes are 1 byte state except Spatial Audio (2 bytes); support/state may also arrive in the supported-config list record types (section 4.1).

Conversation awareness 529/531 parser: byte0 state, byte1 own-voice duration seconds, byte2 other-voice duration seconds; support byte from supported-config list record type 26. Write 530 (`BudsProxy.r` lines 1707-1718): `{state}` if own duration absent/<=0, `{state, own}` if own>0 and other<=0, `{state, own, other}` if both >0. UI SeekBar `sb_own_voice` in `layout_connected_device_section.xml` has `android:max=3`; displayed text is `clamp(progress,0,14)+6` seconds and read maps wire d in 6..20 to progress d-6, so UI choices display 6,7,8,9 seconds; other duration maps 15->0,30->1,45->2,60->3 and is not edited by the SeekBar.

### 6.4 Fit test, find my earbuds, in-ear, dual connection, LE Audio

Fit 1024 write payload `{state}`: 1 start, 0 cancel (`BudsProxy.s(3,state)`; `BudsDetailedInfoViewModel.Y` line 2194; cancel via `DeviceClientImpl.D(...,3,0)`). Fit status 1025 payload two bytes left,right (`FitConfig`); `BudsDetailedInfoViewModel` listener lines 1225-1265 maps both pass (1,1) to UI pass, left fail/right pass to failure kind 1, left pass/right fail to kind 2, both fail to kind 3; `FitTestFragment` strings failure_left_text/failure_right_text/failure_both_text and fit_test_pass_text. Find my earbuds 1029 write `{left,right}` bytes 1 ring/0 stop (`BudsSession.s` lines 1111-1118; `BudsProxy.r` FindDeviceConfig); 1038 notification repeats left/right. In-ear 1026/1037 byte0 state; 1028 notification left,right in-ear status. Dual connection 1030 read special early branch gives support 1, state byte0 and general parser/supported-config record type 5 supports two bytes support/state; write 1031 payload `{support, state}` where support is cached support or default 1 (`BudsProxy.s` lines 1747-1773); 1039 notification. LE Audio 1034/1040 read two bytes support/state; write 1035 one byte state (`BudsProxy.s(9,state)`); `BudsDetailedInfoViewModel` lines 670-687/762-779/818-835 also check Android SDK >=33 LE Audio support and feature 128.

### 6.5 Gestures and demo/tutorial

Opcode 256 read all toggle configs: payload length L, half=L/2, left[i]=payload[1+2i], right[i]=payload[half+1+2i] for i in 0..min(6, half/2 - 1) (`BudsProxy` lines 318-345; `ToggleConfigs`). Opcode 257/261 payload at least 3 bytes: unit, slot index, action (`ToggleUnit`). Opcode 258 write payload `{unit, index, action}` (`BudsSession.t` lines 1115-1128; `BudsProxy.m(258, ...)`). Units: 0 left, 1 right, 253 reset sentinel, 255 demo/phone. Slots 0..6: 0 Single Tap/Press, 1 Double Tap/Press, 2 Triple Tap/Press, 3 Press and hold, 4 Up and down (head nod), 5 Side to side (shake), 6 Long-press on both earbuds. Variant 0 (Tap) models use indices 1,2,3 (some also 6); variant 1 (Press) use 0..6 as enabled by `gestures.types`. Action bytes in standard context: 0 Off, 1 Play / Pause, 2 Previous, 3 Next, 4 Voice Assistant, 5 None, 6 None, 7/8/9/10 Noise Control, 11 Volume up, 12 Volume down, 13/14/16 Off, 15 Moto AI, 17 Audio Share, 18 Launch Live translation (`GestureAction.Companion.a`). Head gesture screen uses 0 Off, 5 Accept Call, 6 Decline call (`GestureNodControlsViewModel`). Default press-and-hold logic: `GestureRepositoryImpl.a` (lines 62-118) uses action 4 Voice Assistant unless feature 101 AI plus IoT `supports_moto_gestures` plus installed Quantum or Moto AI preference choose title match action 15 Moto AI; allowed list for OWS is a single AI action, for TWS `[10,7,8,9]`; left slot 3 is set if missing/not 0/not allowed, right slot 3 set to first allowed; OWS default enforcement may send type 13 state 0 to turn off Dual connection. Both-long slot 6 default is 18 Launch Live translation if Audio Share is not supported or dynamic AT is supported, otherwise 17 Audio Share (`BudsFeatureManager.i` and related code).

Demo/tutorial: 260 write payload `{state}` (1 start, 0 stop), 262 notification state, 259 read demo state. Tutorial writes use opcode 258 with unit 255, index, action and are accepted only for action/index pairs: 1 at index 0/1, 5 at index 4, 6 at index 5, 7 at index 3, 18 at index 6; index 2 rejected and other action values logged (`GestureTutorialsViewModel` lines 165-172/202). Reset for head gestures sends payload `{253,4,253}` twice (`GestureNodControlsViewModel$resetGestureSettings$1$1` lines 75/87); notification unit 253/254 triggers reset state.

### 6.6 Audio sharing, FMD/Find Hub, checkpoint and log collection

Audio sharing 2560 write (`PduParser.a`): action byte 0 disconnect/stop, 1 share/connect, 2 join; 3-byte big-endian broadcastId; nameLen byte; UTF-8 name bytes (no NUL); codeLen byte; code bytes. Read/notification 2561/2562 payload minimum 6 bytes: status byte0 (0,1,2 else -1), broadcastId bytes1..3 big-endian, nameLen byte4, name bytes, codeLen, code bytes (`BudsProxy` lines 370-405; `DeviceClientImpl.a/b`, `BudsDetailedInfoViewModel.K` lines 1969-1995).

FMD config 1536 read parser: byte0 c, bytes1..2 LE d, bytes3..4 LE e (`BudsProxy` lines 664-669); write 1537 serializer sends 12 bytes, three 4-byte big-endian integers `PduParser.j(c)+j(d)+j(e)` (`BudsProxy` lines 1727-1735). No UI caller exists in this build: `FindMyDeviceFragment` lines 75-90 stores local preference `FMD_TOGGLED` and launches package `com.google.android.apps.adm`; see [OPEN.md](OPEN.md).

Checkpoint: 1280 write 4-byte big-endian epoch seconds (`BudsProxy.t`); 1282 read little-endian u16; 1283 read sequence of 10-byte records parsed into checkpoint action data (offset 0..3 value, offset 4 action index 1-based into `CheckpointActionData.Action`, remaining offsets fields by action); 1281 notification. Log collection: 1792 read little-endian u16 count/status; 1793 read raw log data chunks; 1794 read one byte log data type. These are diagnostic/connection flows with no user-facing control in this build.

## 7. Worked example frames

All bytes are hexadecimal; CRC is standard CRC-32 (`0xEDB88320`) over `HEAD + length + body`, stored little-endian. The same frames are in `vectors.json`.

1. `get_battery_request`: opcode 5, type 128 (command ack), result 0, empty payload, seq 0. Body `00 05 80 00 00 00 00 00`, length `08 00`, CRC bytes `c1 58 f1 91`. Frame:

```
4845414408000005800000000000c158f1915441494c
```

2. `set_anc_noise_cancellation`: opcode 513, type 128, result 0, payload `01 03` (mode 1, type 3), seq 0. Body `02 01 80 00 02 00 00 00 01 03`, length `0a 00`. Frame:

```
484541440a00020180000200000001039962708e5441494c
```

3. `set_eq_preset_balanced`: opcode 771, type 128, result 0, payload `04`, seq 0. Frame:

```
484541440900030380000100000004d8eb913a5441494c
```

4. `set_anc_off` payload `00 00`, `set_anc_adaptive` payload `01 01`, `set_anc_transparency` payload `02 00` follow the same builder; `set_eq_user_config_5_band_flat` (opcode 774) shows the 13-byte header plus five 16-byte band records; `set_toggle_left_single_press_play_pause` (opcode 258) payload `00 00 01`; `set_device_name_example` (opcode 7) writes UTF-8 `Moto Buds` without NUL. See `vectors.json` for all 60 entries.


## 8. PairFree implementation

PairFree builds the Motorola MIPP PDU family over classic SPP (`fc9d9fe0-4899-11ee-be56-0242ac120002`) as `MotorolaSession` (`android/protocol/.../protocol/motorola/MotorolaSession.kt`) with the shared `Talk`/`SessionTalk` loop, `BandEq` and `FitTest`. All eight bundled models (`XT2545-1`, `XT2641-1`, `XT2643-1`, `XT2443-1` guitar/android25, `XT2441-1`, `XT2645-1`, `XT2643-2`) are recognized from their Bluetooth names or the `moto` word and their feature rows in `data/motorola/commands.json`; unknown `moto` devices still show the connection report and model report without offering controls.

Built rows and writes (gated by the model's feature list where the app gates them): battery, device name, ANC mode (Off, Transparency, Adaptive, Noise Cancellation), Adaptive hearing action (write 515), Spatial Audio and head tracking, Hi-Res and Low Latency with their mutual conflict confirmation, Equalizer with four presets and custom 5/10-band curves including user frequency/Q tuning (`BandEq.eqTuning`, `eqWritesBands`), Volume boost (channel id 1 and feature 113), Auto Volume, Bass Enhancement, Leakage Compensation, In-ear detection, Sound recognition, Dual connection, Case recording (dual connection conflict confirmation), Maximum volume protection, Voice enhancement (boost voice strongly), Conversation awareness with own-voice timeout, LE Audio (confirmation and dual connection conflict), Fit test, Ring left/right, gesture rows for every enabled slot left/right and head gestures with the app's variants, gesture reset, and the gesture tutorial demo start/stop action. Every outgoing frame passes the closed `allowed` list; reads and writes are restricted to the payload layouts in this document, and the tests in `MotorolaTest.kt` check all wire vectors from `data/motorola/research/vectors.json`.

Not built or not sent, each checked in the app: Audio Share (opcodes 2560-2562) needs the phone's Android broadcast-audio configuration, which the app receives from the phone and does not store (checked: `DeviceClientImpl.a/b`, `BudsDetailedInfoViewModel$connectAudioSharing$1`, `PduParser.a`; see [OPEN.md](OPEN.md)). GATT/kmp_ble transport, the MIPP handshake and `ModelRegistry` keys are not built (checked: no bundled features row uses `kmp_ble`, the app cache is not bundled and the four registry public keys are not reproduced; see [OPEN.md](OPEN.md)). Moto AI, Live translation, Ambient sounds, Crystal Talk, Find Hub and the Journal/recorder custom AT actions are phone-side launches or broadcasts with no earbud PDU control (checked: `assets/buds_features.json` custom AT entries, `Gestures`, `AmbientSoundService`, `FindMyDeviceFragment`; no PDU opcode for them). FMD config 1536/1537, ear canal set 518, opcodes 13/14, account/nonce 15/16 and diagnostics 1280-1283/1792-1794 are never sent (checked: no UI caller or payload in the app; they remain in `data/unused_ids.json` with reasons). Firmware update on OTA UUID `66666666-6666-6666-6666-666666666666` is NEVER_SEND; no factory reset, reboot or power-off opcode exists (checked: `BudsPacket` opcode map and `PduParser.g`). No Motorola device has been tried: the pages and report say not tried on any device.
