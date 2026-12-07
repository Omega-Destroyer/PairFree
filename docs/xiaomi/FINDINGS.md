# Redmi / Xiaomi earbuds research

## Vendor and app

- Vendor: Xiaomi (Redmi, Xiaomi and POCO earbuds).
- App: Xiaomi Earbuds, package `com.mi.earphone`.
- Version read: **1.32.0i** (versionCode 132000), decompiled outside this repository with jadx.
- APK SHA-256 for 1.32.0i: `a5d2cffbcfae203161a4ed1a09a42afec57bdb9aa5700cb5b4aff6cb91dc8db4`.
- A second APK, **1.39.0i**, SHA-256 `e388fc42d798d38924c9b5fdb512591d118eb31c63f6388d4f2d010a968de166`, was downloaded to read the native authentication library. Its `lib/arm64-v8a/libxm_bluetooth.so` exports `function_E1test`, `function_E21`, `function_xiaomi`, `setLinkKey` and `nativeInit`. The Java layer loads it as `libxm_bluetooth.so`.
- Decompiled classes read: `com.xiaomi.aivsbluetoothsdk` (RCSP transport, authentication, target info, device config), `com.mi.earphone.bluetoothsdk` (config IDs, per-setting encoders), `com.mi.earphone.settings` (screens, labels, gestures, noise, sound effect), and `com.mi.earphone.device.manager` (product model, server feature list).

## Protocol family

Xiaomi's earbuds speak a **Xiaomi variant of JieLi RCSP**. PairFree already implements JieLi RCSP for QCY, so the framing, sequence byte, status byte and config TLV shape are familiar. The differences that matter are:

- Classic Bluetooth RFCOMM, advertised under the MIUI SDP UUID `0000FD2D-0000-1000-8000-00805F9B34FB`. The app also probes plain SPP `00001101-0000-1000-8000-00805F9B34FB` and the XiaoAI UUID `00001101-0000-1000-8000-008584d01810`. On a Redmi Buds 6 Play the RCSP channel was RFCOMM 6; on a Redmi Buds 6 Lite it was 29.
- A framed **authentication handshake** (`AUTH_CHECK` 0x50, `AUTH_SEND_CALC_RESULT` 0x51) before device-config traffic. The transform is a Xiaomi native routine, not JieLi's usual no-auth RCSP.
- **Device config** uses opcodes 0xF2 (set), 0xF3 (get) and 0xF4 (notify), with 16-bit config IDs and the TLV `len | type u16 | value` shape. Settings are values of those config IDs, not QCY's item IDs.
- The earphone app targets app id 4 (`com.mi.earphone`); authentication runs under app id 1 (`com.xiaomi.bluetooth`). The app's `BasePacket.ID_PKG_MAP` holds the mapping.

## What is covered

- Transport: RFCOMM UUIDs, BLE fallback service, frame layout, flags, sequence and status.
- Session start: framed authentication, challenge/response vectors, and the native transform's structure.
- Device configuration: config ID table, TLV layout, target-info attributes, battery encoding.
- Settings screens: noise control, noise levels, equalizer, gestures, dual connection, in-ear detection, game mode, auto-answer, find, adaptive sound, adaptive volume, spatial audio.
- Models: 31 Redmi, Xiaomi and POCO earbuds, with the model names and the features each is expected to expose. The per-model feature list is server-side, so most rows are `inferred`; the two tested models are `recorded`.
- Worked frames and authentication vectors in `vectors.json`.

## What is not covered

- The complete server-side product catalogue and its per-model `FUNC_*` feature list. The app fetches it from Xiaomi's servers; this research did not contact those servers. The model names and feature sets here come from the app's model code, the public product line and the hardware-tested reference project.
- Config IDs used only by models outside the tested pair, where no screen was read in this build. They are listed in `OPEN.md`.
- Firmware update, log upload, speech/recording and big-data transfer. These are destructive or out of scope and are in the "Never send" list.
- A device recording from a Redmi Buds 6 Play or 6 Lite made for this submission. The authentication vectors and the noise-mode behaviour come from a published hardware capture and a live client, named in `OPEN.md`.

## Files

- `PROTOCOL.md`: transport, frame, authentication, config TLV, worked examples.
- `models.json`: 31 models with kind, Bluetooth names, chip, features, evidence and status.
- `commands.json`: 48 RCSP opcodes, including the settings path and every destructive opcode with `never_send`.
- `settings.md`: every setting by app screen, with labels, config IDs, values and models.
- `controls.json`: 24 controls with labels, value tables, gesture slots and actions.
- `routing.json`: how the app identifies each product and which transport it uses.
- `vectors.json`: 12 frames and authentication answers.
- `OPEN.md`: blockers, differences from the reference project, and the "Never send" list.
