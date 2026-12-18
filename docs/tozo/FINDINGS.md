# TOZO Research Findings

- **Vendor:** TOZO
- **App Name:** TOZO
- **Package:** `com.woertec.tozo`
- **Version:** `5.5.3` (`versionCode: 2026121501`, flavor `publishAABInternational`)
- **APK SHA-256:** `ad103b4113793526e9943dcff383ec336ef0eca58ab21355b95f588051f2360e` (`app/TOZO v5.5.3.apk`, single APK with 15 `.dex` files and 0 native `.so` libraries; live BLE recordings and `0D0E` probes were captured against `TOZO AeroSound6 Pro` fw `0.0.69` while running `5.5.1` SHA-256 `da8ba313d5cd9ff2eee52b34e29d4475e34299b94dd7accb8b1ed1e4175e5228`)
- **Protocol Family:** New brand-specific BLE GATT protocol (`tozo-ble-v1`, `com.tozo.ble.manage.BleManagerImpl` + `com.tozo.ble.DataEncoderImpl`), with legacy chip-specific paths for Airoha (`AirohaBlemanager`, protocol `1`) and JuXin (`JuXinBlemanager`, protocol `2`).

## What Is Covered

- **Discovery & Identification:** BLE advertisement Manufacturer Specific Data (`0xFF`) parsing in `BleScanner.parseTozo` (`"WR"` / `"WOER"` markers + Classic MAC + product ID + batch byte), GATT characteristic matching (`b611` write, `b612` notify), and server-side model metadata (`getDeviceListV4`).
- **Models:** 214 device entries extracted from `HeadsetDeviceType` (186 constants) and `FunctionSupportHelp` (28 additional plain-string marks), including earbuds (e.g., `TOZO AeroSound6 Pro` marks `0D0E` and `150E`, WuQi chip), headphones, 8 speakers (`PA1`, `PA2`, `HiFi`, `PE1`, `SoundGo`, `PM1`), and smart charging cases. Model names and chip families derived from internal `HeadsetDeviceType` constant names are marked `inferred`.
- **Commands & Controls:** 131 unique `BleBasicCmd` IDs (132 constants total, with `110C` shared by `CB_WALL_PAPER` and `SET_CB_MESSAGE_PUSH`): 62 core commands and 69 box/AI/head-tracking/factory commands all documented with `DeviceDataEncoder` / `BleBasicCmd` layouts, plus 45 controls covering all 16 touch versions (`v1`–`v14`, `v7new`, `v9new`), LDAC per model (`duelDeviceAndLDAC`), spatial/head tracking, wake word/voice control, and smart charging box screen settings.
- **Test Vectors:** 12 hexadecimal frames generated from `DataEncoderImpl.encode` and live `TOZO AeroSound6 Pro` (`0D0E`) captures/probes.

## What Is Not Covered

- Full 128-bit GATT service/characteristic UUID prefixes (the app matches by substring `b611` / `b612` at runtime rather than hardcoding the full 128-bit UUIDs; `0D0E`/`0D09` UUIDs were recorded on hardware).
- Online model catalog (`DevicesBean` JSON from `https://app-api.tozostore.com/api/v1/service/ota/getDeviceListV4`, not contacted per static-analysis rules).

## Package Summary

| File | Description |
|---|---|
| `PROTOCOL.md` | BLE GATT transport, `DataEncoderImpl` frame layout, checksum rule, and worked examples. |
| `models.json` | 214 TOZO models (earbuds, headphones, speakers, charging cases) with inferred chip families and `FunctionSupportHelp` feature flags. |
| `commands.json` | 131 commands (`00xx` read, `10xx` write, `20xx` notification, plus `01xx`/`11xx`/`21xx` charging-box entries) with `never_send` safety flags. |
| `settings.md` | Screen-by-screen documentation of user-facing settings, value tables, and dependencies. |
| `controls.json` | 45 structured UI controls (including all 16 touch versions `v1`–`v14`, `v7new`, `v9new`, LDAC, head tracking, voice control, and case settings) with exact English labels from `res/values/strings.xml`. |
| `routing.json` | BLE advert identification (`WR`/`WOER`), `mark` construction, and per-product routing (`tozo-ble-v1` vs `unknown` server-selected). |
| `vectors.json` | 12 hex test vectors for `DataEncoderImpl` and live `0D0E` captures. |
| `OPEN.md` | Unresolved items, "Never send" list, and instructions for real-device recording. |
