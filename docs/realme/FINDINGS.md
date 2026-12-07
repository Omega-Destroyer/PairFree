# realme Link headset research

This package covers the headset module of realme Link 5.5.514.6702. It is a research submission, not a PairFree implementation.

## What was read

| Item | Value |
|---|---|
| App | realme Link 5.5.514.6702, versionCode 525202 |
| Package | `com.realme.link` |
| Module | `realmeHeadset` split, with the base APK for shared classes and resources |
| Base APK SHA-256 | `113decda28a83e6500527c825cb0e2f5b4c4036e63e4dd8e6d3f4478471c7dca` |
| Headset split SHA-256 | `fa77e4d35dda0c1afd72dd32cf48a806ad87dd6d8b925c6b202e10944e7bdec1` |
| Tool | jadx 1.5.7 |
| Date | 2026-12-07 |

## Summary

| Item | Count |
|---|---|
| Product names in the routing table | 83 |
| TL models | 73 |
| WM models | 8 |
| LD models | 2 |
| TL commands and statuses recorded | 26 |
| Controls with labels and value tables | 22 |
| Hand-built frames | 9 |

The current models use a custom inner packet inside the OPPOv1 wrapper. The inner packet has a little-endian command, a transfer id, a little-endian payload length and a payload. Responses set bit 15 of the command. The wrapper starts with `AA`, carries a varint length, a control byte, a reserved byte and optional fragment numbers, and has no checksum.

The older LD models (realme Buds Air and realme Buds Air Neo) use Airoha RACE. The WM models (realme Buds Q family and DIZO GoPods D) use SimpleSpp. Both are routed in `models.json` and `routing.json`, but their commands are not part of this package.

## What is covered

- The model names and the vendor mapping in `HeadsetUtil` and `IotVendorManager`, including the encrypted names decrypted locally.
- The Classic Bluetooth RFCOMM service choice, including the OPPO UUID `0000079A-D102-11E1-9B23-00025B00A5A5` and the standard SPP UUID.
- The OPPOv1 frame and the TL inner packet, with nine worked frames in `vectors.json`.
- Battery, firmware version, wear status, noise control, noise cycle, EQ status and preset, bass engine, volume enhancer, game mode, dual-device connection, power saving, auto play/pause, stereo mode, enhance voices, sound quality, smart de-wind, personalized noise, auto power-off, find earbuds and button actions.
- The app's own English labels for those settings, from `realmeHeadset/res/values/strings.xml`.

## What is not covered

- The server-side RUS configuration that holds the per-model feature list, the product id and the EQ preset names. `OPEN.md` names the classes that read it.
- The WM and LD command sets. They are routed but not documented here.
- Speaker-specific controls beyond the shared TL switches. The speaker names are in `models.json` and `routing.json`.
- Firmware update, factory reset, reboot, unpair and erase traffic. They are listed as never-send in `OPEN.md`.
- Any hardware recording. The findings are from static analysis only.

## Files

| File | Contents |
|---|---|
| `PROTOCOL.md` | Transport, OPPOv1 frame, TL inner packet, command table and worked frames |
| `settings.md` | Every setting by app screen, with the app label, command ids and value meanings |
| `models.json` | 83 product names, kind, Bluetooth names, protocol family and evidence |
| `commands.json` | 22 TL commands and statuses, with payload layouts and replies |
| `controls.json` | 22 controls, with labels, value tables, gesture slots and command links |
| `routing.json` | One route per product, with transport, protocol and name-based identification |
| `vectors.json` | Nine hand-built frames with inputs and evidence |
| `OPEN.md` | Open items, never-send list and questions for a recording |

## Confidence

The frame layout, command ids, payload builders and reply parsers are read from the app. The model names and vendor mapping are read after local decryption. The value tables for noise control, EQ presets and spatial audio are inferred from the app's mapping code and its default labels; the app's server configuration can change the visible subset and order. Those rows are marked `inferred` in `controls.json`.
