# TOZO Research Findings

- **Vendor:** TOZO
- **App Name:** TOZO
- **Package:** `com.woertec.tozo`
- **Version:** `5.5.1` (`versionCode: 2026112004`, flavor `publishAABInternational`)
- **APK SHA-256:** `da8ba313d5cd9ff2eee52b34e29d4475e34299b94dd7accb8b1ed1e4175e5228` (`app/TOZO.apk`, 276,300,875 bytes)
- **Protocol Family:** New brand-specific BLE GATT protocol (`tozo-ble-v1`, `com.tozo.ble.manage.BleManagerImpl` + `com.tozo.ble.DataEncoderImpl`), with legacy chip-specific paths for Airoha (`AirohaBlemanager`, protocol `1`) and JuXin (`JuXinBlemanager`, protocol `2`).

## What Is Covered

- **Discovery & Identification:** BLE advertisement Manufacturer Specific Data (`0xFF`) parsing in `BleScanner.parseTozo` (`"WR"` / `"WOER"` markers + Classic MAC + product ID + batch byte), GATT characteristic matching (`b611` write, `b612` notify), and server-side model metadata (`getDeviceListV4`).
- **Models:** 186 device entries extracted from `HeadsetDeviceType` and `FunctionSupportHelp`, including earbuds (e.g., `TOZO AeroSound6 Pro` marks `0D0E` and `150E`, WuQi chip), headphones, 8 speakers (`PA1`, `PA2`, `HiFi`, `PE1`, `SoundGo`, `PM1`), and smart charging cases.
- **Commands & Controls:** 131 unique `BleBasicCmd` IDs (132 constants total, with `110C` shared by `CB_WALL_PAPER` and `SET_CB_MESSAGE_PUSH`): 62 core commands across battery, firmware version, connection state, ANC modes (7 modes + custom ANC level 1–10 + boot-up remember ANC), 10-band EQ (32 presets + custom 10-band gain/Q), touch gesture mapping (`v1`–`v14`, with `v7` covering `AeroSound6 Pro`), game mode, in-ear detection, dual-device connection, LDAC, L/R volume balance, and ear-canal fit test, plus 69 box/AI/head-tracking/factory commands documented with `unused_reason`.
- **Test Vectors:** 6 hexadecimal frames generated from `DataEncoderImpl.encode`.

## What Is Not Covered

- Full 128-bit GATT service/characteristic UUID prefixes (the app matches by substring `b611` / `b612` at runtime rather than hardcoding the full 128-bit UUIDs).
- Online model catalog (`DevicesBean` JSON from `https://app-api.tozostore.com/api/v1/service/ota/getDeviceListV4`, not contacted per static-analysis rules).
- AI voice/chat/translation, Bragi AI, and charging-case screen/wallpaper/alarm commands (noted in `OPEN.md`).

## Package Summary

| File | Description |
|---|---|
| `PROTOCOL.md` | BLE GATT transport, `DataEncoderImpl` frame layout, checksum rule, and worked examples. |
| `models.json` | 186 TOZO models (earbuds, headphones, speakers, charging cases) with chip families and feature flags. |
| `commands.json` | 131 commands (`00xx` read, `10xx` write, `20xx` notification, plus `01xx`/`11xx`/`21xx` charging-box & unused entries) including `never_send` safety flags. |
| `settings.md` | Screen-by-screen documentation of user-facing settings, value tables, and dependencies. |
| `controls.json` | Structured UI controls with exact English labels from `res/values/strings.xml`. |
| `routing.json` | BLE advert identification (`WR`/`WOER`), `mark` construction, and per-product routing. |
| `vectors.json` | 6 hex test vectors for `DataEncoderImpl`. |
| `OPEN.md` | Unresolved items, "Never send" list, and instructions for real-device recording. |
