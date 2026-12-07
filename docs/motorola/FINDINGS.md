# Motorola — findings

Moto Buds 2.001.01.24 (package `com.motorola.motobuds`, 67 MB, SHA-256 `ced9097f…bc811`) controls the Moto Buds family over Bluetooth LE.

The app has a Kotlin Multiplatform protocol layer (`com.motorola.budslib.kmp`) and a thin Android UI. The useful classes are:

- `server.constant.BudsPacket` — the opcode table, PDU types and payload types.
- `protocol.Pdu` — the data class for one PDU.
- `server.utils.PduParser` — frame parsing, CRC32, config-type-to-opcode mapping.
- `proxy.BudsProxy` — sends commands and turns payloads into config objects.
- `handshake.MippHandshakeHandler` — the seven-step MIPP handshake.
- `handshake.ModelRegistry` — four model ids and their anti-spoofing keys.
- `sdk.constant.BudsConfigType` — 43 configuration types.
- `BudsSecurity` and `AndroidCryptoKit` — the ECDH and AES layer.

## What the app reads

- **Model id:** the advertisement carries a model id; `ModelRegistry` has `0x1A2901`, `0x1A2B01`, `0x1A2B02` and `0x1A2D01`. An unknown id aborts the handshake.
- **Handshake:** the buds start with `01 01 01`; the app sends `02 40` plus a 64-byte public key; the buds answer `03 01 00`; both sides exchange an encrypted MAC under `04 10`; the buds send `05 00` and the app echoes it.
- **Frames:** `HEAD`, a 16-bit little-endian body length, the PDU, a CRC32 and `TAIL`.
- **Configs:** `PduParser.g` maps each `BudsConfigType` to a get and set opcode. `BudsProxy` turns the payload into `NoiseConfig`, `EqualiserConfig`, `InEarDetectionConfig`, `DualConnectionConfig`, `GameModeConfig`, `HiResConfig`, `SpatialAudioConfig`, `VolumeBoostConfig`, `AutoVolumeConfig`, `BassEnhancementConfig`, `ConversationAwarenessConfig` and the rest.

## What the app shows

The English strings name Noise Control, Active Noise Cancellation, Adaptive, Equalizer, Bass boost, Vocal boost, Brilliant treble, Flat, Off, In-Ear Detection, Dual Connection, Game Mode, Hi-Res Audio, Spatial Audio, Volume Boost, Auto Volume, Bass Enhancement, Conversation awareness, CrystalTalk, Find my earbuds, Fit Test, Moto AI and Firmware update.

## What is not established

- The app does not name the four model ids in its strings; the UI only says "Moto Buds". The model ids are read, the marketing names are not in the APK.
- The exact ANC mode and type values are inferred from the `NoiseConfig` companion names; the constants are inlined by R8.
- The EQ preset numbers are inferred from the `EqualiserConfig` companion names.
- No Motorola earbuds were available for a capture.

## Files

- [PROTOCOL.md](PROTOCOL.md) — MIPP handshake, frame layout and opcode table.
- [settings.md](settings.md) — screens and value tables.
- [OPEN.md](OPEN.md) — what a capture must confirm.
