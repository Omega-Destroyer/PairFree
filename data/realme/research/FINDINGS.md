# Realme Link research

- Vendor: realme
- App name: realme Link
- Package: `com.realme.link`
- Version: `5.8.811.2814`
- Version code: `530214`
- Bundle format: APKM with base APK, two ABI splits, density/language splits and dynamic feature splits
- Minimum Android: 26 (from app metadata)
- Coverage: live OPOv1 TLV/SPP/LE stack, local Bluetooth-name catalog, settings screens, and legacy Airoha branch inventory
- Not covered: per-model server whitelist data, most per-firmware exact layouts, live Bluetooth captures, native/OTA internals
- Protocol family: OPOv1 TLV framing, also a live legacy Airoha branch and an app-declared GATT path
- Models: 85 local name entries (9 speaker names)
- Protocol constants: 156 unique command or response IDs
- Commands: 157 entries in `commands.json`
- Controls: 16 app settings/control entries

## File summary

- `PROTOCOL.md`: OPOv1 transport, wrapping, packet layout and worked examples.
- `models.json`: local bundled realme/DIZO and speaker Bluetooth-name catalog.
- `commands.json`: protocol constants and the reads/writes whose layouts were recovered.
- `settings.md`: app settings grouped by visible screen.
- `controls.json`: exact English app labels and wire-facing setting descriptions.
- `routing.json`: Bluetooth-name routing and service UUIDs.
- `vectors.json`: analytical frame examples and exact inner/outer layout bytes.
- `OPEN.md`: server data, firmware variants and unsafe operations that remain open.

## Evidence and limits

Primary evidence is the decomposed Java under `work/decompiled/base/sources/com/realme/iot/headset/p065tl`, resource strings under `work/decompiled/base/resources/res/values`, and the app manifest. The local name catalog was decoded from `HeadsetUtil.java` with the app's own reversible constant encoding. The server whitelist request is documented but was not contacted.
