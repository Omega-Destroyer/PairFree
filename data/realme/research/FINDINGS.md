# realme Link headset research

This package covers the headset module of realme Link 5.5.514.6702. It is a research submission, not a PairFree implementation. The nine files now live in this one folder so `python tools/check_research.py data/realme/research` reads the complete package.

## What was read

| Item | Value |
|---|---|
| App | realme Link 5.5.514.6702, versionCode 525202 |
| Package | `com.realme.link` |
| Module | `realmeHeadset` split, with the base APK for shared classes and resources |
| Base APK SHA-256 | `113decda28a83e6500527c825cb0e2f5b4c4036e63e4dd8e6d3f4478471c7dca` |
| Headset split SHA-256 | `fa77e4d35dda0c1afd72dd32cf48a806ad87dd6d8b925c6b202e10944e7bdec1` |
| Tool | jadx 1.5.7 |
| Date | 2026-12-09 |

## Summary

| Item | Count |
|---|---|
| Product names in the routing table | 84 |
| TL models | 74 |
| WM models | 8 |
| LD models | 2 |
| Models with a product id in the APK or a bundled RUS asset | 52 |
| Models whose product id is read from 0x8103 at runtime | 32 |
| TL commands and statuses recorded | 49 |
| Controls with labels and value tables | 34 |
| Hand-built frames | 24 |

The current models use a custom inner packet inside the OPPOv1 wrapper. The inner packet has a little-endian command, a transfer id, a little-endian payload length and a payload. Responses set bit 15 of the command. The wrapper starts with `AA`, carries a varint length, a control byte, a reserved byte and optional fragment numbers, and has no checksum.

The TL family uses Classic Bluetooth RFCOMM. The BLE service `0000180D` and characteristic `00002A37` are declared in `UUIDStorage` and used by `GattConnection` and `BLEDeviceInteractionImpl`, but that implementation is never instantiated in either APK. It is SDK residue, not a second control path for the TL models in this package.

The older LD models (realme Buds Air and realme Buds Air Neo) use Airoha RACE. The WM models (realme Buds Q family and DIZO GoPods D) use SimpleSpp. Both are routed in `models.json` and `routing.json`; `OPEN.md` records the classes checked and the exact blocker for their command sets.

## What is covered

- 84 product names, the vendor mapping in `HeadsetUtil` and `IotVendorManager`, and the product-id sources: `HeadsetUtil.c`, the bundled RUS `androidConfig.modelId`, or the runtime `0x8103` reply.
- Per-model feature lists: 34 models from their bundled RUS assets, 42 from the local `HeadsetLocalRusConfigManager` view lists, and the remaining 8 speakers or non-TL models from their routed family.
- The Classic RFCOMM UUID choice, including the OPPO UUID `0000079A-D102-11E1-9B23-00025B00A5A5` and the standard SPP UUID.
- The OPPOv1 frame and the TL inner packet, with 24 worked frames in `vectors.json`.
- The handshake and read commands `0x0100` to `0x0104`, `0x0110`, `0x0114`, `0x0120` and `0x012C`, the notification registration commands `0x0200` to `0x0205`, the writes, the high-range statuses and the `0x05xx` device pushes.
- The capability bit table in `Protocol.b2`, with every bit and the command ids it enables.
- Battery, firmware version, wear status, noise control, noise cycle, EQ status and preset, custom EQ, bass engine, volume enhancer, game mode, dual-device connection, power saving, auto play/pause, stereo mode, enhance voices, sound quality, smart de-wind, 3D sound effect, personalized noise, personalized hearing, auto answer, find phone, virtual bass, auto power-off, find earbuds and button actions.
- The app's own English labels for those settings, from `realmeHeadset/res/values/strings.xml`.

## What is not covered

- The WM and LD command sets. Their framing and classes are named in `OPEN.md`, but no command is claimed here.
- Speaker-only controls beyond the shared TL switches.
- Firmware update, factory reset, reboot, unpair and erase traffic. They are listed as never-send in `OPEN.md`.
- Any hardware recording. The findings are from static analysis only.

## Files

| File | Contents |
|---|---|
| `PROTOCOL.md` | Transport, OPPOv1 frame, TL inner packet, command tables, capability bits and worked frames |
| `settings.md` | Every setting by app screen, with the app label, command ids and value meanings |
| `models.json` | 84 product names, kind, Bluetooth names, product ids, feature lists and evidence |
| `commands.json` | 49 TL commands and statuses, with payload layouts and replies |
| `controls.json` | 34 controls, with labels, value tables, gesture slots and command links |
| `routing.json` | One route per product, with transport, protocol, product ids and name-based identification |
| `vectors.json` | 24 hand-built frames with inputs and evidence |
| `OPEN.md` | Open items, never-send list, WM/LD blockers and questions for a recording |

## Confidence

The frame layout, command ids, payload builders and reply parsers are read from the app. The model names and vendor mapping are read after local decryption. The product ids are read from `HeadsetUtil.c` or the bundled RUS `androidConfig.modelId`; the rest are marked runtime-only. Noise, EQ, spatial audio and button values are read from the app's mapping code and its string tables. A server RUS asset can still restrict the visible subset and order for a given model; the per-model feature list in `models.json` is the list that model's asset or local view list actually exposes.
