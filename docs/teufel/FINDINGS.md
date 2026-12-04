# Teufel: findings

| | |
|---|---|
| Vendor | Lautsprecher Teufel (Teufel) |
| App | Teufel Go (label `app_name`) |
| Package | `de.teufel.android.app.bluetooth.playstore` |
| Version | **1.20** (versionCode 11834) |
| Requested model | AIRY TWS PRO; all other models and the speakers are covered too |
| Method | Static analysis only: jadx 1.5.1 (with fallback mode and baksmali where the decompiler misled), resources, assets, native symbol lists. Nothing was sent to any product, and no vendor server was contacted. |
| Date | 2026-12-03 |

Files read (SHA-256):

| File | SHA-256 |
|---|---|
| `base.apk` | `620e149c854841f59ddc8a6a076e5145e5db23e2cb30160cd02fd3f42d9a124f` |
| `split_config.arm64_v8a.apk` | `1e37945cfe0b8bcd894e6480499ddc304ccf014728e3cd289dba98457f27789d` |
| `split_config.xxhdpi.apk` (images only) | `3875e6bd56955e2cdd1442bfe2ee660dd2f60040a1507ca26ba460914a55bf79` |
| `base.apk` → `classes.dex` (the only dex) | `abbe6ec617f2c64413ac514e0ffc2c27d0951bf5dbfaa64ae7350363950f40b8` |
| `base.apk` → `resources.arsc` | `77831cd60759b29613ae725f1865a372d47eabebebf9f20b2b0bdce8c6bb241e` |
| `base.apk` → `assets/airy_tws_2_peq_coefficients.json` | `c1e206b8e852b129d35b7e88817f96da42e1457f55e751f6bb2b451f4ecba3c6` |
| `base.apk` → `assets/airy_sports_tws_2_peq_coefficients.json` | `a5386d8375c8e500cbcfc978c4cd83b4d47e0e52efd38d4b7c20858ee638cdad` |
| `base.apk` → `assets/rb_tws2_peq_coefficients.json` | `0049d3b0e3ca0e9a9c70c102a272010359151a90bf19c870ef717aa1157053bf` |
| `base.apk` → `assets/rb_tws3_peq_coefficients.json` | `b52336a01d876859f53c629d3d17843ff6b945446142745e8a3f7b3fb92bc37a` |
| `base.apk` → `assets/rb_nc3_peq_coefficients.json` | `c713d9e6c2a2960afc8c3c826da4eb4ba248fd70e537b584e0c8442878684823` |
| arm64 split → `libhte-native-lib.so` (Mimi hearing-test engine; no device protocol) | `59252b9cb807cd30530fa572a0c4d9649355c233564326c296cbe0e463952fa1` |
| arm64 split → `liboboe.so` (Google Oboe audio) | `979d14353e7e95de1047fbe7321da6c07bc47e30ee2b2cb8b57a1a58ef026587` |
| arm64 split → `libc++_shared.so` | `4397241b4bd20a8e579bfb41d21107857e12985f6a01ca0c2a5f83380d1270b4` |

The app is a single obfuscated Kotlin dex. Class names in the evidence fields are jadx's names. Some original names survive in
strings: `de.teufel.android.bluetooth.gaia.external.data.Gaia1Packet` and `Gaia3Packet`, `…race.external.data.RacePacketImpl`.

## Protocol families

Every model is controlled over classic Bluetooth RFCOMM. The Bluetooth LE managers in the app are not used for control.

| Platform | Protocol | Models | PairFree status |
|---|---|---|---|
| QCC_GAIA_3 | Qualcomm GAIA v3 with Teufel vendor `2CC2`, feature `20` | **AIRY TWS PRO** | known framing, new commands |
| QCC_GAIA_1 | GAIA v1 frames, Qualcomm `000A` and Teufel `2CC2` commands | AIRY SPORTS, REAL BLUE, REAL BLUE IN, REAL BLUE NC, REAL BLUE PRO, SUPREME IN, SUPREME ON, ROCKSTER AIR 2 (speaker, through an MCU tunnel) | known framing, new commands |
| AIROHA_RACE | Airoha RACE with Teufel `EExx` ids | AIRY TWS 2, AIRY SPORTS TWS 2, REAL BLUE TWS 2, REAL BLUE TWS 3, REAL BLUE NC 3, REAL BLUE PRO 2 | known family (JBL section 10), new ids |
| ACTIONS | the same GAIA v1 frames and `2CC2` commands | MOTIV GO 2, MYND, ROCKSTER 2, ROCKSTER CROSS 2 (+ F x T), ROCKSTER EDGE, ROCKSTER GO 2, ROCKSTER NEO (+ F x T) | as QCC_GAIA_1; PairFree has no speakers yet |

Teufel is not in PairFree today (no match in README, docs, data or code).

## The AIRY TWS PRO in short

| | |
|---|---|
| Identified by | Bluetooth name "Teufel AIRY TWS PRO" or "AIRY TWS PRO", ignoring case |
| Link | Secure RFCOMM: SPP `00001101-…` if offered, else `00002101-…`, else `00001107-D102-11E1-9B23-00025B00A5A5` |
| Frames | `FF 03 01 len  2C C2  40 id  payload  xor` |
| Timing | one command at a time, 10 s reply timeout, 50 ms gap |

It has 24 commands in its feature set, all with payload layouts and reply parsing (commands.json `gaia3:*`):

- noise control Off / Noise Cancelling / Transparency (21/22) and adaptive ANC (24/25);
- touch actions for 2 sides × 4 gestures with 6 actions (28–32), and a volume-slider switch (side 2);
- system sounds (35–37) and auto-off in seconds (38/39);
- the three-band EQ pad (41/42), with the full pad-to-band mapping;
- battery left/right (60, also a notification);
- multipoint (70–72) and smart pause (80/81);
- firmware version (82) and colour (96).

Worked frames are in PROTOCOL.md section 3.2. Not settled without a device: whether battery and charger notifications arrive
unasked, and whether frames without a checksum are accepted (OPEN.md items 1–8).

## What is covered

- **24 models** (models.json): 8 earbuds, 6 headphones, 10 speakers. For each: names, Teufel model number, platform, every
  feature with its parameters, colours, EQ presets and sources.
- **354 command and message entries** (commands.json). Per family:
  - GAIA v3: 45, including the Qualcomm upgrade and notification packets;
  - GAIA v1 headphones: 125, including 28 event entries (some cover several ids);
  - RACE: 90 (80 commands, 10 notifications);
  - speakers: 94.

  Every entry has evidence and status. All statuses are `read`; layouts reasoned rather than seen are flagged in
  `status_note` or in OPEN.md. Every id in every Teufel command table is either described or listed with the reason it is not
  (no builder in the app).
- **Settings** (settings.md): about 50 settings by screen. Covers dashboard (battery, noise control, adaptive ANC, ANC level,
  volume, mute, source, party link, Dynamore, eco), sound (EQ pad, band sliders, sound modes, the RACE EQ write sequence and
  tuning bands), device settings (auto-off, smart pause, multipoint, system sounds, voice assistant, auto play, dynamic bass,
  ANC button, touch controls and calls, LED, panel lock, battery health, firmware, colour), speaker screens (source mute,
  voice clarity, DMX lights), Mimi, firmware update.
- **Verification:** byte layouts were checked builder against parser, or against a second call site; where the decompiler
  misled, jadx fallback or smali output was used. Worked frames were built by hand. Nothing was emulated, because no layout
  depended on native code. Nothing was recorded.

## What is not covered

- The RACE EQ coefficients are vendor assets. The submission describes their structure and how they are chosen, but PairFree
  must generate its own. Comparing PairFree's `AirohaPeq` output with the assets locally is the suggested check (OPEN.md item 21).
- Mimi hearing-profile contents come from Mimi's servers (needs server data).
- Commands whose ids exist but have no builder in v1.20 have unknown payloads: RACE LDAC, Dolby, spatial audio, Auracast and
  ANC/transparency levels; speaker wired party link, XLR, auto-on, source volume, paired devices and auto-connect.
- Firmware update, of every kind, is described only so it can be listed under "Never send".

## Summary of the other files

- **PROTOCOL.md:** the overview, then each topic:
  - identification and discovery, including the Teufel manufacturer-data layout;
  - the RFCOMM service choice;
  - GAIA v1 framing, acks, events and the MCU tunnel, with worked frames;
  - GAIA v3 framing and the full AIRY TWS PRO command list, with worked frames including two EQ writes;
  - what Teufel's RACE adds to the frame PairFree already speaks (id byte order, relay, noise paths, EQ);
  - the shared EQ pad algorithm and per-model tuning.

  Each family closes with its differences from PairFree.
- **models.json:** one entry per model. Fields: `name`, `kind`, `bluetooth_names`, `product_ids` (Teufel model number), `chip`,
  `protocol_family`, `transport`, `features`, `colours`, presets and sources where present, `evidence`, `status`, `kind_status`.
  The colour id table is in `_about`.
- **commands.json:** one entry per command, event or notification. Fields: `id`, `family`, `name`, `direction`, ids (vendor /
  feature / command word, or RACE id and wire bytes), `payload`, `values`, `reply`, `models`, `models_note`, `screen`,
  `evidence`, `status` (with `status_note`), and `never_send` where it applies.
- **settings.md:** every setting by app screen, with label, read and write commands per family, value meanings and ranges,
  and models. Also the touch-control value tables and the RACE EQ write in full.
- **OPEN.md:** 37 open items in the `blocked:` / `checked:` form; the never-send list; differences from what PairFree already
  documents (no other open-source project was needed); and exactly what to record to settle each item.
