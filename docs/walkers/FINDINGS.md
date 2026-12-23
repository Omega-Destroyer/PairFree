# FINDINGS — Walkers (Walkers Link)

**Vendor:** Walkers (the app brands its devices "Walker's", e.g. "Walker's ATACS")
**App name:** Walkers Link
**Package:** com.gsm.walkers2
**Version:** 6.0.4 (versionCode 282)
**Researched:** December 2026, from the contributor's own phone

## Source files read

APK split files pulled from the contributor's Pixel with adb (Play Store install), then decompiled with
jadx and their resource/string tables extracted. Static analysis only: nothing was sent to any device, no
vendor server was contacted, and this package contains no code, keys or resources from the app — only
names, ids and byte layouts described in our own words.

A Bluetooth HCI snoop capture from the same phone (system bug report of 2026-12-09, kept under work/ on this
machine) additionally provides recorded wire evidence for the AB protocol; entries confirmed by it are marked
`recorded`. The capture contains personal data and must never be shared or submitted.

| File | SHA-256 |
|---|---|
| base.apk | 3e28c0cc8e709f7f58563211dc4b0f34724c30bafadf1a6d7d81a56ba4c8c783 |
| split_config.arm64_v8a.apk | 60dc7be88f320cad2325a351ec6893fda7542f2d2db5396253506b0d9a82b39b |
| split_config.en.apk | 8d6e98fed641d671ba32ddb45d4d6469b3d29b6d6e188722b4a04095f64fd198 |
| split_config.xxhdpi.apk | ccef1466f030edb0a40d8209f164e064cdbcf76c212fcfd5a2919365d819c75e |

## What is covered

The app's device table holds 20 product entries. All audio products are analysed at protocol level:

- **8 earbud models** across three protocols: Suppressor (AB), Disrupter (AWHA), and six Qualcomm GAIA
  models — Silencer, Silencer 2, Razor XV, Atacs, Raptor, Restrictor.
- **5 hearing-protection muff models** on the Muff serial protocol: Recon BT, Firemax BT, Razor, Razor v2, XCel.
- **2 walkie-talkie headset models** on the WT serial protocol: Razor WT, Recon WT.

Listed but **not analysed** (out of scope for audio; see OPEN.md): the Shotsync wristband and four Bullseye
WiFi device names. They appear in models.json and routing.json as kind `other` so the table is complete.
The app supports no speakers.

## Protocol families

| Family | Models | Transport | Known to PairFree? |
|---|---|---|---|
| AB | Suppressor | BLE GATT (config service `…68001e7c0000`: write `…0001`, notify `…0002`; see PROTOCOL.md) | New — brand-specific serial |
| GAIA | Silencer, Silencer 2, Razor XV, Atacs, Raptor, Restrictor | Classic RFCOMM and/or BLE GATT | Yes — Qualcomm GAIA; differences listed in PROTOCOL.md |
| AWHA | Disrupter | Classic SPP (com.awota SDK) | New to PairFree |
| Muff | Recon BT, Firemax BT, Razor, Razor v2, XCel | BLE serial (0x5A frames) | New |
| WT | Razor WT, Recon WT | BLE serial (0x5A frames) | New |

## Summary of the other files

- **PROTOCOL.md** — transport and framing per family, byte-layout tables, worked example messages with the
  checksum arithmetic shown. The GAIA section states what differs from PairFree's existing Qualcomm support.
- **models.json** — 20 entries: name, kind, Bluetooth names (including the app's spelling variants), the app's
  Device.id as product_ids with product_id_source (the app maps Bluetooth names to these ids; no product id is
  read from the device), chip where the app names one, features, evidence, status.
- **commands.json** — 72 entries covering every command the app sends or parses on the five audio protocols,
  each with direction, payload layout, reply parsing, models, screen, evidence and status. Commands that are
  defined but never sent from a screen carry `unused_reason`; reset/update traffic carries `never_send`.
  Two identifiers exist only in protocol tables with no send or parse path anywhere in the app; they use
  `direction: "unresolved"` (a value PairFree's checker accepts) rather than being mislabelled read or write.
- **settings.md** — every setting by app screen family: label (the app's own wording), read/write commands,
  value meanings, ranges, which models have it.
- **controls.json** — 37 controls with the app's English labels, value tables, levels with min/max and units,
  per-model applicability, evidence and status.
- **routing.json** — how the app identifies each product (Bluetooth/BLE name matching from its device table;
  no server lookup) plus one route entry per model with transport, protocol and identification details.
- **vectors.json** — 22 frames: 12 recorded from the two HCI captures (status `recorded`) plus 10 hand-built
  (8 status `read`, 2 `inferred`), covering every worked example in PROTOCOL.md, with inputs and checksum
  arithmetic in the evidence field so tests can load them.
- **OPEN.md** — every unfinished item as `blocked: …; checked: …`, the "Never send" list (factory reset,
  firmware-update flows), differences from other projects (none consulted — the app was fully readable), and
  exactly what a device recording would settle.

## Notable findings

- **App bug (AB sleep), confirmed in source and on the wire:** the 6-hour auto-off value is truncated to
  byte 104 when set ((byte)360 = 0x68, observed in the capture), and the reply parser reads only the first
  response byte masked to unsigned — so enum values 360 (6Hrs) and 65535 (Off) can never match, and a 6Hrs
  setting always reads back as Off after a re-read.
- **AB channel corrected by capture:** the protocol runs on service `436f756e-...0000` (write characteristic
  `...0001`, notify `...0002`). The ff14/ff15 characteristics are used to validate a Suppressor connection
  and belong to the firmware-update path — never send.
- **Device-initiated AB frames exist (2026-12-10 gesture capture):** touch-panel holds push listening-mode
  changes as `FF 20 08 01 <mode>` (no result byte, cycling forward with wrap-around); one battery/charging
  state push `FF 20 03 03 ...` was seen. Taps are AVRCP media control on the classic link, not AB frames.
  The app never polls or acks a push. See PROTOCOL.md and OPEN.md items 13–15 for what remains open.
- **Odd AWHA values:** NoiseCancelling on-wire values are ON = 0xDC (signed −36) and OFF = 0x1C (28).
  Reported exactly as the app holds them; a recording would confirm.
- **Two AWHA frame variants** exist in the SDK (a short form and a 'P'-framed form, chosen by which SPP UUID
  the connection uses). Which one the Disrupter firmware answers is not determinable statically — OPEN.md.
- Firmware-update and factory-reset flows exist for every family; all such commands are marked `never_send`
  and listed under "Never send" in OPEN.md.

## Counts

20 models · 72 commands · 37 controls · 22 vectors · open items: see OPEN.md.
