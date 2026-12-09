# Beyerdynamic — findings

MIY 2.10.0.1928 (package `com.beyerdynamic.android`, versionCode 1928, 12.1 MB, SHA-256 `107611f7…b73786`) controls the wireless headphones and earbuds through Qualcomm GAIA.

Two generations are visible in the code:

- **GAIA v1** for Amiron wireless, Aventho wireless, Lagoon ANC, Blue BYRD and Blue BYRD ANC, Xelento wireless and Xelento 2 wireless. The app's `GaiaV1Message` uses vendor `0x000A` by default and the GAIA serial-port UUID `00001107-D102-11E1-9B23-00025B00A5A5`.
- **GAIA v3 with the BHP feature (64)** for Free BYRD and newer. The app's `GaiaV3FeatureBHP` sends protobuf `BeyerMessage` values inside feature 64; vendor default is `0x001D`.

The app also keeps a legacy BLE path for older products: custom characteristics `62645278-5478-5278-5265-616453657474` (read) and `62645278-5478-5772-6974-6553657474` (write), plus standard battery, manufacturer, serial and software-revision characteristics.

## What the app reads

- **GAIA v1 header:** `FF`, version `01`, flags `00`, payload length, vendor `u16`, command `u16`, payload. A response has bit 15 of the command set and starts its payload with a status byte.
- **GAIA v3 header:** `FF`, version `03`, flags `00`, payload length, vendor `u16`, then a 16-bit word built as `feature * 512 | pdu_type << 7 | command`, then payload.
- **BHP settings:** `BeyerSettings` protobuf, field 13 ANC mode, 10 EQ bank, 21 multipoint, 9 sidetone, 12 enhancement, 14 gaming, 22 auto-pause, 3 LED dimming, 2 voice-prompt language, 7 Mimi enable and 6 Mimi intensity.
- **BHP commands:** 0 version, 1 settings metadata, 2 read settings, 3 write settings, 21 status, 22–24 input patterns, 26–27 custom EQ.

## What the app shows

The English strings name ANC Off / On / Transparent, Equalizer, Bass boost, Warm, Smooth treble, V shape, Speech, Brilliance (HiFi), Enhancement mode, Multipoint, Sidetone, LED brightness, Voice prompts, Touch, Mimi sound personalization, EarPatron and Firmware update.

The capability table `assets/capabilities.json` gives the legacy per-model feature versions:

| Model | Legacy capability version |
|---|---|
| Amiron wireless | 1056 / 1315 |
| Aventho wireless | 1046 / 1315 |
| Blue BYRD | 1004 |
| Blue BYRD (2nd generation) | 205 |
| Blue BYRD ANC (2nd generation) | 205 |
| Lagoon ANC | 130 / 1018 |
| Xelento wireless | 1054 / 1069 |
| Xelento 2 wireless | 1054 / 1069 |

Free BYRD is not in that table; its screen is the BHP path.

## What is not established

- The exact `BeyerMessage` sequence ids and the per-model protobuf field subsets are built by the app at runtime. The field numbers and enum values are read; the full byte sequence of each write is not captured.
- The legacy BLE property UUIDs are for old models; the GAIA serial port is the path PairFree should try first.
- No Beyerdynamic device was available for a capture.

## Files

- [PROTOCOL.md](PROTOCOL.md) — GAIA v1 and v3 framing, BHP feature and worked headers.
- [settings.md](settings.md) — screens and value tables.
- [OPEN.md](OPEN.md) — what a capture must confirm.
