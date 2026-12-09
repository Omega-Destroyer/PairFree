# Beyerdynamic — findings

MIY 2.10.0.1928 (package `com.beyerdynamic.android`, versionCode 1928, 12.1 MB, SHA-256 `107611f7…b73786`).

## Two routes

The app does not send every model over the same transport.

- **Legacy property protocol over RFCOMM SPP** for Amiron wireless, Aventho wireless and Lagoon ANC. `BdHeadphone$Amiron`, `BdHeadphone$Aventho` and `BdHeadphone$LagoonAnc` default to `TransportProtocol.SPP`; `LegacyHeadphoneRepository` creates a `SppHeadphoneDevice`; `SppInterface` opens `00001101-0000-1000-8000-00805F9B34FB` and frames each property as `55 | length u16 | service id | payload | AA`. The same models also expose a BLE compatibility path with the custom characteristics `62645278-5478-5278-5265-616453657474` (read) and `62645278-5478-5772-6974-6553657474` (write).
- **GAIA v3 with the BHP feature (64)** for Blue BYRD (2nd generation), Blue BYRD ANC (2nd generation), Xelento wireless (2nd generation) and Free BYRD. `BdHeadphone$BlueByrd2`, `BdHeadphone$BlueByrd2Anc`, `BdHeadphone$Xelento2` and `BdHeadphone$FreeByrd` default to `TransportProtocol.GAIA_BHP`; `BhpHeadphoneRepository` and `GaiaV3FeatureBHP` use RFCOMM `00001107-D102-11E1-9B23-00025B00A5A5`, vendor `001D`, feature 64, and protobuf `BeyerMessage`.

GAIA v1 (`GaiaV1Message`) remains in the app for the VM firmware-upgrade commands only; it is not the legacy settings route.

## What the app reads

- **Legacy SPP:** service discovery `55 00 06 00 00 AA`, read `55 00 06 <id> 00 AA`, write `55 <length> <id> <payload> AA`. The property id is the `LegacyProperty.SubProperty` id; property 13 is the equalizer.
- **GAIA v3 header:** `FF`, version `03`, flags `00`, payload length, vendor `u16`, then a 16-bit word built as `feature * 512 | pdu_type << 7 | command`, then payload.
- **BHP settings:** `BeyerSettings` protobuf, field 13 ANC mode, 10 EQ bank, 21 multipoint, 9 sidetone, 12 enhancement, 14 gaming, 22 auto-pause, 3 LED dimming, 2 voice-prompt language, 7 Mimi enable and 6 Mimi intensity.
- **BHP commands:** 0 version, 1 settings metadata, 2 read settings, 3 write settings, 21 status, 22-24 input patterns, 26-27 custom EQ.
- **BHP product ids:** `BeyerVersionInfo.ModelInfo.SoftwareVariant`: BlueByrd2 1, BlueByrd2_ANC 2, Xelento2_Wireless 3, FreeByrd 4.

## What the app shows

The English strings name ANC Off / On / Transparent, Equalizer, Bass boost, Warm, Smooth treble, V shape, Speech, Brilliance (HiFi), Enhancement mode, Multipoint, Sidetone, LED brightness, Voice prompts, Touch, Mimi sound personalization, EarPatron and Firmware update.

The capability table `assets/capabilities.json` gives the legacy per-model feature versions:

| Model | Legacy capability version | Route |
|---|---|---|
| Amiron wireless | 1056 / 1315 | legacy SPP |
| Aventho wireless | 1046 / 1315 | legacy SPP |
| Lagoon ANC | 130 / 1018 | legacy SPP |
| Blue BYRD (2nd generation) | 205 | BHP |
| Blue BYRD ANC (2nd generation) | 205 | BHP |
| Xelento wireless (2nd generation) | 1054 / 1069 | BHP |
| Free BYRD | not in the table | BHP |

`assets/capabilities.json` has no `AncMode` entry for Amiron, Aventho or Lagoon ANC. `LegacyProperty.Companion.invoke` throws `UnsupportedOperationException` for `BdProperty.AncMode`, so the legacy route has no ANC read or write. Only Blue BYRD ANC (2nd generation) lists `AncMode` in the capability table, and it uses the BHP route.

## What is not established

- The exact `BeyerMessage` sequence ids and the per-model protobuf field subsets are built by the app at runtime. The field numbers and enum values are read; the full byte sequence of each write is not captured.
- No Beyerdynamic device was available for a capture.

## Files

- [PROTOCOL.md](PROTOCOL.md) — the legacy SPP route, the BHP route, GAIA v1 upgrade framing and worked headers.
- [settings.md](settings.md) — screens and value tables.
- [OPEN.md](OPEN.md) — what a capture must confirm.
