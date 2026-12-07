# Beyerdynamic — open questions

## 1. Free BYRD BHP bytes

- blocked: no Free BYRD capture exists, so the exact protobuf bytes for each write are not recorded; checked: `GaiaV3FeatureBHP._bhp_exchange`, `BhpProtos.BeyerMessage` and `BhpProtos.BeyerSettings` give the command ids and field numbers.
- blocked: the sequence id and TWS channel values are chosen at runtime; checked: `BeyerMessage` fields 2 and 3 and `GaiaV3FeatureBHP` construction.

## 2. Legacy models

- blocked: the legacy property UUIDs and their byte encodings are not exercised; checked: `LegacyProperty`, `GATTCharacteristic` and `assets/capabilities.json`.
- blocked: the capability versions in `capabilities.json` are per model but the exact feature set behind each version is not decoded; checked: the table and the `BdProperty` enum.

## 3. Values

- blocked: the custom EQ band count and frequency grid are model-specific; checked: `BhpProtos.BeyerCustomEq` and `GaiaV3FeatureBHP` EQ commands.
- blocked: the Mimi intensity range is not confirmed on hardware; checked: `BhpProtos.BeyerSettings.MIMI_INTENSITY_FIELD_NUMBER` and the Mimi screen strings.
- blocked: the touch action table comes from the device; checked: `BhpInputPatterns` and `BhpProtos.BeyerInputPatternConfig`.

## 4. Next capture

- Open the GAIA serial port and send `FF 03 00 04 00 1D 80 00`; the reply confirms the BHP feature and firmware.
- Read BHP settings (command 2) and record the returned fields.
- Change one setting in the app and record the exact command 3 payload.
- For a legacy model, record the GAIA v1 handshake and the property UUIDs it uses.
