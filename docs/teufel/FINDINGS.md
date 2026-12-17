# Teufel: findings

| | |
|---|---|
| Vendor | Lautsprecher Teufel (Teufel) |
| App | Teufel Go (label `app_name`) |
| Package | `de.teufel.android.app.bluetooth.playstore` |
| Version | **1.20** (versionCode 11834); older 1.11 (versionCode 94) also opened for comparison (below) |
| Requested model | AIRY TWS PRO; all other models and the speakers are covered too |
| Method | Static analysis only: jadx 1.5.1 (with fallback mode and baksmali where the decompiler misled), resources, assets, native symbol lists. Nothing was sent to any product, and no vendor server was contacted. |
| Date | 2026-12-03 (package revised from the same decompilation) |

Files read (SHA-256):

| File | SHA-256 |
|---|---|
| `Teufel+Go_1.20_APKPure.xapk` (the bundle archive) | `5fbfd968acd804c5fe31dd89ce976e9e04c963717ebe682ff42754c7a2467623` |
| `base.apk` (extracted from the xapk) | `5080ccf7d4d3f2164a3060f0f5808caf1d7cfc256a1c31190ffc0ea52b9d04e5` |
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

Every model is controlled over classic Bluetooth RFCOMM. The Bluetooth LE managers in the app are not used for control;
Bluetooth LE is used only to find speakers during discovery and by unused firmware-update code.

| Platform | Protocol | Models | PairFree status |
|---|---|---|---|
| QCC_GAIA_3 | Qualcomm GAIA v3 with Teufel vendor `2CC2`, feature `20` | **AIRY TWS PRO** | known framing, new commands |
| QCC_GAIA_1 | GAIA v1 frames, Qualcomm `000A` and Teufel `2CC2` commands | AIRY SPORTS, REAL BLUE, REAL BLUE IN, REAL BLUE NC, REAL BLUE PRO, SUPREME IN, SUPREME ON, ROCKSTER AIR 2 (speaker, through an MCU tunnel) | known framing, new commands |
| AIROHA_RACE | Airoha RACE with Teufel `EEnn` ids | AIRY TWS 2, AIRY SPORTS TWS 2, REAL BLUE TWS 2, REAL BLUE TWS 3, REAL BLUE NC 3, REAL BLUE PRO 2 | known family (JBL section 10), new ids |
| ACTIONS | the same GAIA v1 frames and `2CC2` commands | MOTIV GO 2, MYND, ROCKSTER 2, ROCKSTER CROSS 2 (+ F x T), ROCKSTER EDGE, ROCKSTER GO 2, ROCKSTER NEO (+ F x T) | as QCC_GAIA_1; PairFree has no speakers yet |

Teufel is not in PairFree today (no match in README, docs, data or code).

## The AIRY TWS PRO in short

| | |
|---|---|
| Identified by | Bluetooth name "Teufel AIRY TWS PRO" or "AIRY TWS PRO", ignoring case |
| Link | Secure RFCOMM: SPP `00001101-…` if offered, else `00002101-…`, else `00001107-D102-11E1-9B23-00025B00A5A5` |
| Frames | `FF 03 01 len  2C C2  40 id  payload  xor` |
| Timing | one command at a time, 10 s reply timeout, 50 ms gap |

It has a 24-command GAIA v3 feature set, all with payload layouts and reply parsing (commands.json `gaia3:*`):

- noise control Off / Noise Cancelling / Transparency (21/22) and adaptive ANC (24/25);
- touch actions for 2 sides x 4 gestures with 6 actions (28-32), and a volume-slider switch (side 2);
- system sounds (35-37) and auto-off in seconds (38/39);
- the three-band EQ pad (41/42), with the full pad-to-band mapping;
- battery left/right (60, also a notification);
- multipoint (70-72) and smart pause (80/81);
- firmware version (82) and colour (96).

Worked frames are in PROTOCOL.md section 3.2 and vectors.json. Not settled without a device: whether battery and charger
notifications arrive unasked, and whether frames without a checksum are accepted (OPEN.md items 1-8).

## What is covered

- **24 models** (models.json): 8 earbuds, 6 headphones, 10 speakers. For each: names, Teufel model number, platform, every
  feature with its parameters, colours, EQ presets and sources.
- **421 command and message entries** (commands.json), each with a unique id: read 167, write 188, notification 66.
  Per family: GAIA v3 45; GAIA v1 180; RACE 90 (80 non-notification and 10 notification rows); ACTIONS speakers 106 (85
  non-notification and 21 notification rows). Event/notification rows: GAIA v1 33, ACTIONS 21, RACE 10, GAIA v3 2.
  96 rows carry `never_send: true`; 155 rows carry `unused_reason` (every non-notification row not used by a control is explained).
  Every entry has evidence and status. All statuses are `read`; layouts reasoned rather than seen are flagged in
  `status_note` or in OPEN.md. Every id in the app's Teufel command tables is either used by a control or explained
  (`unused_reason`, a notification, or `never_send`); no combined "A / B" rows remain and every direction is read, write or
  notification.
- **Controls** (controls.json): 107 controls with the app's own English labels, the read/write command ids, payload layout,
  raw->label value tables, gesture slots and action tables per feature version, units and ranges for levels, and models.
  Three app families have gesture maps (GAIA v3 ATP, GAIA v1 RBP, RACE T3/P2) and the speakers have every tile, slider,
  source, party link, LED and DMX control.
- **Routing** (routing.json): the identification paragraph (Bluetooth name matching, picker exclusions, LE discovery
  service and manufacturer data layout, RFCOMM UUID choice, nothing sent on connect) and all 24 products with transport,
  protocol, features, EQ route and identification.
- **Test vectors** (vectors.json): 25 hand-built frames with inputs and evidence: 9 GAIA v1, 9 GAIA v3, 7 RACE. GAIA
  checksums were recomputed by the review script and match PROTOCOL.md; RACE frames carry no checksum.
- **Settings** (settings.md): about 50 settings by screen. Covers dashboard (battery, noise control, adaptive ANC, ANC
  level, volume, mute, source, party link, Dynamore, eco), sound (EQ pad, band sliders, sound modes, the RACE EQ write
  sequence and tuning bands), device settings (auto-off, smart pause, multipoint, system sounds, voice assistant, auto play,
  dynamic bass, ANC button, touch controls and calls, LED, panel lock, battery health, firmware, colour), speaker screens
  (source mute, voice clarity, DMX lights), Mimi, firmware update.
- **Verification:** byte layouts were checked builder against parser, or against a second call site; where the decompiler
  misled, jadx fallback or smali output was used. Worked frames were built by hand and their XOR checksums recomputed.
  Nothing was emulated, because no layout depended on native code (the Mimi hearing test runs on the phone and its device
  traffic is only start/stop). Nothing was recorded.

## What is not covered

- The REAL BLUE PRO 2 touch-control settings screen is absent in 1.20: the handler and enums exist (`p261v7.C1938c` maps
  its feature to `A7.L(g(),0)`), but `R7.K0` has no P2 branch, so its displayed labels are recorded from the shared
  `touch_controls_*` resources and the enum tables, not from a P2 screen (OPEN.md item 38).
- The RACE EQ coefficients are vendor assets. The submission describes their structure and how they are chosen, but PairFree
  must generate its own. Comparing PairFree's `AirohaPeq` output with the assets locally is the suggested check (OPEN.md item 21).
- Mimi hearing-profile contents come from Mimi's servers (needs server data).
- Commands whose ids exist but have no builder in v1.20 have unknown payloads: RACE LDAC, Dolby, spatial audio, Auracast and
  ANC/transparency levels; speaker wired party link, XLR, auto-on, source volume, paired devices and auto-connect.
- Firmware update, of every kind, is described only so it can be listed under "Never send".

## Version 1.11 (older app) compared with 1.20

`Teufel+Go_1.11_APKPure.apk` (SHA-256 `c86956e0f2b4f5f9f0aa7900cd93b16584df660fffca72e65e866d6afd416d9a`, versionCode 94, single
universal APK, minSdk 24 / targetSdk 34; SHA-256 of its `classes.dex` `1ebc3f362df17d887955fe3dcf247a1e65cb08d08c2de0abda9f919834bfc69e`
and `resources.arsc` `3142938e271ae122661e7974225fa7eb56a3a40d8ce03b3836d939e45b7e8f7d`) was opened to see whether it adds
anything. 1.20 is newer and covers more: 1.11 has only the `airy_tws_2_peq_coefficients.json` (different hash
`21b66818d7c086fa55e1119ff1c158159ff97df6fe54deee8028d6ed3f458e3f`), `rb_tws2_peq_coefficients.json` and
`rb_tws3_peq_coefficients.json` PEQ assets, not AIRY SPORTS TWS 2 or REAL BLUE NC 3; it has the Share Me assets
`share-me-failed.json`/`share-me-success.json`, `example_audio.mp3` and Karbon fonts that 1.20 removed. Its model names
cover the first Teufel Go generation (AIRY TWS PRO, AIRY TWS 2, AIRY SPORTS, REAL BLUE (+ IN/NC/PRO), SUPREME IN/ON,
REAL BLUE TWS 2/3, REAL BLUE NC 3, ROCKSTER GO 2, ROCKSTER CROSS 2, ROCKSTER AIR 2 and "ECO Speaker" for MYND); 1.20 adds
REAL BLUE PRO 2, AIRY SPORTS TWS 2, MOTIV GO 2, ROCKSTER 2, ROCKSTER EDGE, ROCKSTER NEO and the F x T variants.

Only 1.11 adds **Share Me** in the GAIA v1 command table: `TEUFEL_GAIA_SHARE_ME_PAIRING(2048 = 0x0800)`,
`TEUFEL_GAIA_SHARE_ME_STOP(2049 = 0x0801)` and `TEUFEL_GAIA_GET_SHARE_ME_STATUS(2056 = 0x0808)` in `he/h.java`, built in
`he/v4.java` lines 5482, 5848 and 2800, with event `SHARE_ME_STATUS_NOTIFICATION(-128)` in `he/f.java`. 1.20's GAIA v1
enum (`p069f8/h.java`) has no Share Me commands; it was removed, and its quick-guide ShareMe strings remain only as guide
text. 1.11's GAIA v1 enum also lists enum-only commands with no builder found in its code:
`TEUFEL_GAIA_GET/SET_DYNAMORE_INTENSITY` and `..._STEPS` (2063-2065), `TEUFEL_GET_BANDS` (2152), `TEUFEL_SET_BANDS` (2153)
and `TEUFEL_GET_USB_CONNECTION_STATUS` (2315). Its RACE enum (`te/c.java`) lacks the 1.20 Teufel keys `EE15`/`EE16` and the
Mimi/level/colour keys added later, and adds enum-only `ENABLE_MULTIBAND_LIMITER(3310 = 0x0CEE)`,
`DISABLE_MULTIBAND_LIMITER(3566 = 0x0DEE)` and `GET_MULTIBAND_LIMITER(3822 = 0x0EEE)` (canonical `EE0C`, `EE0D`, `EE0E`, no
builder found). None of these changes a 1.20 protocol row; the 1.11-only Share Me commands are listed for completeness and
are not part of the 1.20 package.

## Summary of the other files

- **PROTOCOL.md:** the overview, then each topic:
  - identification and discovery, including the Teufel manufacturer-data layout;
  - the RFCOMM service choice;
  - GAIA v1 framing, acks, events and the MCU tunnel, with worked frames;
  - GAIA v3 framing and the full AIRY TWS PRO command list, with worked frames including two EQ writes;
  - what Teufel's RACE adds to the frame PairFree already speaks (canonical ids and wire byte order, relay, noise paths, EQ);
  - the shared EQ pad algorithm and per-model tuning.

  Each family closes with its differences from PairFree.
- **models.json:** one entry per model. Fields: `name`, `kind`, `bluetooth_names`, `product_ids` (Teufel model number), `chip`,
  `protocol_family`, `transport`, `features`, `colours`, presets and sources where present, `evidence`, `status`, `kind_status`.
  The colour id table is in `_about`.
- **commands.json:** one entry per command, event or notification. Fields: `id`, `family`, `name`, `direction`, ids (vendor /
  feature / command word, or RACE id and `wire_bytes`), `payload`, `values`, `reply`, `models`, `models_note`, `screen`,
  `evidence`, `status` (with `status_note`), `never_send` and `unused_reason` where they apply.
- **controls.json:** one entry per control with the app's English label, kind, read/write command ids, layout, values or
  slots/actions, range and unit, models, evidence and status.
- **routing.json:** identification paragraph and per-product transport, protocol, features, EQ route and identification.
- **vectors.json:** worked frames as hexadecimal with inputs, evidence and status.
- **settings.md:** every setting by app screen, with label, read and write commands per family, value meanings and ranges,
  and models. Also the touch-control value tables and the RACE EQ write in full.
- **OPEN.md:** 38 open items in the `blocked:` / `checked:` form; the never-send list; differences from what PairFree already
  documents (no other open-source project was needed); and exactly what to record to settle each item.
