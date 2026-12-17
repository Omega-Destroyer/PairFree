# Motorola — findings

Vendor: Motorola (Moto Buds family). App: **Moto Buds 2.001.01.24-Release**, package `com.motorola.motobuds`, versionCode 20010124 (manifest report and app label; base APK title `Moto Buds 2.001.01.24-Release (Android 12L+)`).

## Files opened and checksums

| File | Size | SHA-256 |
|---|---:|---|
| base.apk | 70,490,597 bytes | `ced9097f7a3a9b4b728953c2bf8bb205b3761a565a6e69b65efefaf7af9bc811` |
| split_config.arm64_v8a.apk | split | `f8ff85bbe96ca7ac47076dcebc17e54ef565f33ce15c86b872a994d53cb49381` |
| split_config.armeabi_v7a.apk | split | `47e14a0b8a9c729890473e51178be3bb7a617b41d946a50392f37b68dfbb1196` |
| split_config.x86.apk | split | `b5ebcb4201a16e66a5f4e7f0fe7704a64c8c52f939c900e4d803f2b8799433a0` |
| split_config.x86_64.apk | split | `9259231295ed9963a2419c72b3514fc5097ee239efa6c73159cc78276f43a5ea` |

Every split was unpacked and inspected: the four architecture splits contain only `libsqliteJni.so` and `libdatastore_shared_counter.so` (standard SQLite and datastore symbols; exported-symbol listing and disassembly showed no Motorola protocol code). All protocol logic is Java/Kotlin in the dex files, read with jadx. Assets, `res/` strings and layouts, and the manifest were read; `assets/buds_features.json` is the bundled model/feature table (version 1.0, 8 device rows, 29 feature ids 101..129). No `secrets` file was opened, no server was contacted, no key or credential was used, and no earbud or Bluetooth tool was used.

## Coverage and protocol family

The vendor uses a new family, **Motorola MIPP PDU**, in the `com.motorola.budslib.kmp` layer: a `HEAD` frame with a 16-bit little-endian body length, 16-bit big-endian opcode, type/result, little-endian payload length and sequence, payload, CRC-32 and `TAIL`. The app has a live classic SPP/RFCOMM transport (`AndroidBudsSppTransport`, default service UUID `fc9d9fe0-4899-11ee-be56-0242ac120002`) and a live conditional Bluetooth LE GATT transport (`AndroidBudsGattTransport`) with a seven-step MIPP handshake (`MippHandshakeHandler`). The bundled `buds_features.json` has no `transport_type` field on any row, so all eight bundled models select classic SPP; GATT is selected only when a features row matched from the bundled asset has `transport_type == kmp_ble` (see [OPEN.md](OPEN.md) for the cache nuance).

The `commands.json` table holds **112 commands (105 PDU opcodes and 7 MIPP handshake frames)**. Every PDU opcode named in the `BudsPacket` 105-entry map is accounted for; unused opcodes carry `unused_reason`. The 43 `BudsConfigType` ids (0..42) and their `PduParser.g` opcode mapping are documented in [PROTOCOL.md](PROTOCOL.md), including the types that map to error 65535. The supported-configuration list parser has record types 0..27 and derives extra log/checkpoint configs (see [PROTOCOL.md](PROTOCOL.md)).

## Models

The eight bundled rows in `assets/buds_features.json` are the models the app shows; product ids are the asset `model_id` values (also encoded in manufacturer-specific data ID 8 and row UUID prefixes). `MotoBudsModel` also declares `UKE_FCNT("RA8001-1","Uke FCNT")`, but no bundled asset row, UUID, feature list or route exists for it; it is recorded in [OPEN.md](OPEN.md).

| Model (row_market_name) | Product id | Internal | Type | Features (id name) | Gestures | Notes |
|---|---|---|---|---|---|---|
| moto buds loop | XT2545-1 | oboe | 1 | 101, 102, 116, 121, 111, 110, 114, 120, 115, 122, 123 | variant 1 types [0, 1, 2, 3, 4, 5] call [0, 3] | custom AT {'at_command_argument': 'RECORD=1', 'command_metadata': {'associated_feature': 102}, 'action_details': {'action_type': 'START_ACTIVITY', 'target_package': 'com.motorola.journal', 'target_action': 'com.motorola.journal.AUTO_RECORD_TRANSCRIBE_SUMMARIZE', 'target_class': 'com.motorola.journal.AliasJournalNotesActivity', 'extras_json': '{ "bg_start_stop": true, "source": "BUDS" }'}}, {'at_command_argument': 'BVRA=1', 'command_metadata': {'associated_feature': 101}, 'action_details': {'action_type': 'SEND_BROADCAST', 'target_package': 'com.motorola.motobuds', 'target_action': 'com.motorola.buds.ACTION_TRIGGER_MOTO_AI'}}; mutex=True |
| moto buds 2 plus | XT2641-1 | bass | 0 | 101, 104, 118, 119, 103, 116, 117, 121, 106, 109, 110, 112, 114, 120, 115, 122, 123 | variant 1 types [0, 1, 2, 3, 6] call [0, 1] | custom AT {'at_command_argument': 'BVRA=1', 'command_metadata': {'associated_feature': 101}, 'action_details': {'action_type': 'SEND_BROADCAST', 'target_package': 'com.motorola.motobuds', 'target_action': 'com.motorola.buds.ACTION_TRIGGER_MOTO_AI'}}, {'at_command_argument': 'TRNS=1', 'command_metadata': {'associated_feature': 103, 'system_feature_flag': 'com.motorola.aitranslation.billing'}, 'action_details': {'action_type': 'START_ACTIVITY', 'target_action': 'com.motorola.aitranslation.action.LAUNCH_TRANSLATE'}}; mutex=False |
| moto buds 2 | XT2643-1 | uke | 0 | 101, 104, 116, 117, 121, 109, 110, 112, 113, 114, 120, 115, 122, 123 | variant 0 types [1, 2, 3] call [1, 2] | custom AT {'at_command_argument': 'BVRA=1', 'command_metadata': {'associated_feature': 101}, 'action_details': {'action_type': 'SEND_BROADCAST', 'target_package': 'com.motorola.motobuds', 'target_action': 'com.motorola.buds.ACTION_TRIGGER_MOTO_AI'}}; mutex=False |
| Moto Buds | XT2443-1 | guitar | 0 | 104, 116, 117, 121, 109, 110, 112, 113, 114, 120, 105 | variant 0 types [1, 2, 3] call [1, 3] | mutex=True |
| moto buds bass | XT2443-1 | guitar25 | 0 | 104, 116, 117, 121, 109, 110, 112, 113, 114, 120, 105 | variant 0 types [1, 2, 3] call [1, 3] | mutex=True |
| Moto Buds + | XT2441-1 | flute | 0 | 104, 116, 117, 121, 106, 109, 110, 112, 113, 114, 120 | variant 0 types [1, 2, 3] call [1, 3] | mutex=True |
| moto buds 2 ultra | XT2645-1 | violin | 0 | 101, 103, 104, 106, 107, 108, 109, 110, 112, 113, 114, 115, 116, 117, 118, 119, 120, 121, 122, 123, 124, 125, 126, 128, 129 | variant 1 types [0, 1, 2, 3, 4, 5, 6] call [0, 1] | PRC/channel names {'conditions': {'channel_id': 4}, 'row_market_name': 'moto buds ultra 27'}, {'conditions': {'channel_id': 3}, 'row_market_name': 'moto buds 2 Ultra'}; custom AT {'at_command_argument': 'BVRA=1', 'command_metadata': {'associated_feature': 101}, 'action_details': {'action_type': 'SEND_BROADCAST', 'target_package': 'com.motorola.motobuds', 'target_action': 'com.motorola.buds.ACTION_TRIGGER_MOTO_AI'}}, {'at_command_argument': 'TRNS=1', 'command_metadata': {'associated_feature': 103, 'system_feature_flag': 'com.motorola.aitranslation.billing'}, 'action_details': {'action_type': 'START_ACTIVITY', 'target_action': 'com.motorola.aitranslation.action.LAUNCH_TRANSLATE'}}; mutex=False |
| moto buds 2 fusion | XT2643-2 | uke_lite | 0 | 101, 104, 116, 117, 121, 109, 110, 112, 113, 114, 120, 115, 122, 123 | variant 0 types [1, 2, 3] call [1, 2] | custom AT {'at_command_argument': 'BVRA=1', 'command_metadata': {'associated_feature': 101}, 'action_details': {'action_type': 'SEND_BROADCAST', 'target_package': 'com.motorola.motobuds', 'target_action': 'com.motorola.buds.ACTION_TRIGGER_MOTO_AI'}}; mutex=False |

Feature id meanings from the asset `features` table: 101 moto_ai_trigger, 102 case_recording, 103 live_translation, 104 active_noise_cancellation, 105 adaptive_hearing, 106 spatial_audio, 107 head_tracking, 108 default_equaliser, 109 hi_res, 110 game_mode, 111 auto_volume, 112 bass_enhancement, 113 volume_boost, 114 crystal_talk, 115 fmd, 116 in_ear, 117 fit_test, 118 danger_detection, 119 audio_sharing, 120 dual_connection, 121 ring_buds, 122 fw_logging, 123 fw_analytics, 124 leakage_compensation, 125 max_volume_protection, 126 boost_voice_strongly, 127 conversation_awareness, 128 le_audio, 129 ambient_sound

Feature gating read from screens/models: Volume boost requires feature 113 and India channel id 1 (`BudsFeatureManager.f` ordinal 10, `BudsDetailedInfoViewModel` Z field/opcode 12); Case recording requires feature 102 plus IoT service `supports_moto_gestures` and journal or audiorecorder action support (`BudsFeatureManager.f` ordinal 16); Hi-Res and Low Latency conflict with confirmation dialogs; Adaptive hearing is feature 105; Spatial Audio is feature 106 with head tracking feature 107 on moto buds 2 ultra; LE Audio is feature 128; Audio Share is feature 119; Conversation awareness and own-voice timeout are feature 127; Ambient sounds is feature 129; Moto AI is feature 101; Find Hub is feature 115.

## Settings and controls

[settings.md](settings.md) lists every screen, label, read/write opcode, value table and rule; [controls.json](../../data/motorola/research/controls.json) holds 39 control entries with the app's English labels and full value/action tables. All three originally inferred tables are now read from screen code through to the wire: 

- `anc_mode`: screen radio group `rgAncModes` in `layout_anc.xml` order Off, Transparency, Adaptive, Noise Cancellation; `BudsDetailFragment.setupANCSetting` lines 813-822 sends pairs Off `00 00` (mode 0 type 0), Adaptive `01 01` (1,1), Noise Cancellation `01 03` (1,3), Transparency `02 00` (2,0); `BudsSession.q` maps internal states and `z2` case 21 lines 355-420 reads mode 0 Off, mode 1 type 1 Adaptive else Noise Cancellation, mode 2 Transparency (including read state `02 04`).
- `anc_type`: the second wire byte is read/written only as part of those fixed pairs; values documented by mode are 00 Off (mode 0), 01 Adaptive (mode 1), 03 Noise Cancellation (mode 1), 04 Transparency read state (mode 2).
- `equalizer`: `SoundsFragment.T` lines 2807-2822 maps set ids 1 Brilliant treble, 2 Bass boost, 3 Vocal boost, 4 Balanced, 63 Manual (0 Off only in the assistant/device-state mapping); `EqualizerFragment.s0` default 4; `EqualizerViewModel` constants lines 64-68; `DeviceClientImpl.F` line 239 sends opcode 771 one byte. User bands: `BudsProxy` parser lines 1005-1025 reads byte0 set 63, little-endian floats left/right gain, little-endian band count, then bands at offset 13 each 16 bytes type/gain/frequency/Q; `BudsSession.r` lines 1060-1110 and `PduParser.c/j/e` serialize little-endian `j` reversed; `BudsProxy.f` defaults left/right -8.0, Q 0.75, type 16777216, gain 0.0; `EqualiserBandUnit.e` 5-band frequencies 100..10000 Hz only when model id XT2645-1 or Violin name, otherwise `f` 10-band 47..13875 Hz.

Other labels and layouts were read from strings/resources and screens: In-ear Detection, Dual connection, Low Latency Mode, Hi-Res Mode, Spatial Audio, Volume boost, Auto Volume, Bass Enhancement, Leakage Compensation, Sound recognition, Maximum volume protection, Voice enhancement, Fit test, Ring my earbuds, Device Name, Adaptive hearing, Conversation awareness / Own voice detection timeout (SeekBar max 3, displayed 6..9 seconds; read maps wire seconds 6..20 to progress d-6), LE Audio, Audio Share / Join an audio stream, Head gestures, gestures variants 0 and 1, View Tutorial, Crystal Talk (phone-side preference), Moto AI (phone-side broadcast), Ambient sounds (phone-side playback), Find Hub (phone-side preference).

## Vectors

[vectors.json](../../data/motorola/research/vectors.json) has 60 entries: seven MIPP handshake byte prefixes/steps (public key bytes omitted, never invented), frame vectors built with `BudsProxy.q` layout and standard CRC-32 (`zlib.crc32` equals `PduParser.h`), ANC pairs and readback payloads, EQ preset and 5-band/10-band user config examples, spatial/hi-res/low-latency/other toggles, fit test, find-my-earbuds, dual connection, LE Audio, device rename, gesture/toggle writes, demo mode, audio sharing payloads, hardware info, device name, time and FMD config. Frame CRC values were generated by the same reflected CRC-32 polynomial/init/xor used by `PduParser.h`; the battery and ANC read requests match the frame layout in `BudsProxy.q`.

## Never send

**NEVER_SEND**: firmware update traffic. Firmware update uses a dedicated SPP service `66666666-6666-6666-6666-666666666666` and a separate session path (`BudsSession.m`, `FirmwareUpdateFragment`); no firmware-update opcode exists in the 105-opcode PDU map and none is in `commands.json`. No factory reset, reboot or power-off opcode exists in the app's PDU opcode map either; factory reset, reboot, power-off and firmware traffic are never sent by this package.

## UPSTREAM differences

No open-source project was consulted for this package; the vendor app was used as the source of truth. No UPSTREAM differences are recorded.

## Open questions and what remains unread

[OPEN.md](OPEN.md) holds every genuine blocker with `blocked: ...; checked: ...`: the unbundled RA8001-1 enum model, the GATT/kmp_ble cache path, the four-entry ModelRegistry on the GATT path, the absent LE Audio fragment class, the uncalled FMD config opcodes 1536/1537, the uncalled opcode 518, the unreferenced constants 13/14, and the list of device/recording questions (advertised bytes, real firmware readbacks, MIPP handshake, EQ/ANC/fit payload confirmation).

Nothing in the vendor app's protocol tables remains unread: all 105 named PDU opcodes are in `commands.json`, the seven MIPP handshake steps are in `commands.json`, all 43 `BudsConfigType` ids and the 28 supported-config list record types (0..27, with derived sub-configs) are described in [PROTOCOL.md](PROTOCOL.md), all eight bundled asset rows are in `models.json`, and native libraries contain no protocol code. No open-source project was consulted, so no UPSTREAM differences are recorded.

## Files in this package

- [PROTOCOL.md](PROTOCOL.md) — transport, MIPP handshake, frame layout, all opcodes and config types, worked frames.
- [settings.md](settings.md) — screens, labels, value tables and rules.
- [OPEN.md](OPEN.md) — blockers, never-send list, device questions and differences from other projects.
