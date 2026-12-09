# Beyerdynamic — open questions

## 1. Product ids

- Blue BYRD (2nd generation) is 1, Blue BYRD ANC (2nd generation) 2, Xelento wireless (2nd generation) 3 and Free BYRD 4: checked `BhpProtos.BeyerVersionInfo.ModelInfo.SoftwareVariant` and `BdHeadphone.valueOf`, which switches on `ModelInfo.getSwVariant()`.
- Amiron wireless, Aventho wireless and Lagoon ANC have no numeric product id: checked `BdHeadphone.byName`, which matches their Bluetooth names (`amiron`, `aventho`, `lagoon`) and `assets/capabilities.json`, which keys the capability set by the exact model name.

## 2. Routes

- Amiron wireless, Aventho wireless and Lagoon ANC use the legacy property protocol over plain RFCOMM `00001101-0000-1000-8000-00805F9B34FB`, not GAIA: checked `BdHeadphone$Amiron`, `BdHeadphone$Aventho` and `BdHeadphone$LagoonAnc` (all default to `TransportProtocol.SPP`), `LegacyHeadphoneRepository` (creates `SppHeadphoneDevice` for SPP), and `SppInterface` (`SPP_UUID = 00001101-...`).
- Blue BYRD (2nd generation), Blue BYRD ANC (2nd generation), Xelento wireless (2nd generation) and Free BYRD use GAIA v3 feature 64 (BHP): checked `BdHeadphone$BlueByrd2`, `BdHeadphone$BlueByrd2Anc`, `BdHeadphone$Xelento2` and `BdHeadphone$FreeByrd` (all default to `TransportProtocol.GAIA_BHP`), `BhpHeadphoneRepository`, `GaiaV3FeatureBHP`, and `GaiaIO` (`UUID_GAIA = 00001107-...`).
- GAIA v1 is the firmware-upgrade path only: checked `GaiaV1Message` and its `GAIA_COMMAND_VM_UPGRADE_*` users in `UpgradeV3Client`.

## 3. Lagoon ANC

- blocked: no legacy ANC property exists, so the app cannot read or write ANC on the Lagoon ANC; checked: `LegacyProperty.Companion.invoke` (cases 1-30, including `BdProperty.AncMode`, throw `UnsupportedOperationException`) and `assets/capabilities.json` (no `AncMode` entry for Lagoon ANC). The noise control is on the headphones, not in this protocol.

## 4. Equalizer

- Amiron wireless, Aventho wireless and Lagoon ANC reach the equalizer through legacy property 13: checked `LegacyProperty.SubProperty.Equalizer` (id 13, payload size 3), `EqualizerState`, `EqualizerPreset` and the `Equalizer` entries in `assets/capabilities.json`.
- Blue BYRD (2nd generation), Blue BYRD ANC (2nd generation), Xelento wireless (2nd generation) and Free BYRD reach the equalizer through BHP settings field 10 and the custom EQ on commands 26/27: checked `BhpProtos.BeyerSettings` and `BhpProtos.BeyerCustomEq`.

## 5. Free BYRD BHP bytes

- blocked: no Free BYRD capture exists, so the exact protobuf bytes for each write are not recorded; checked: `GaiaV3FeatureBHP._bhp_exchange`, `BhpProtos.BeyerMessage` and `BhpProtos.BeyerSettings` give the command ids and field numbers.
- blocked: the sequence id and TWS channel values are chosen at runtime; checked: `BeyerMessage` fields 2 and 3 and `GaiaV3FeatureBHP` construction.

## 6. Values

- blocked: the custom EQ band count and frequency grid are model-specific; checked: `BhpProtos.BeyerCustomEq` and `GaiaV3FeatureBHP` EQ commands.
- blocked: the Mimi intensity range is not confirmed on hardware; checked: `BhpProtos.BeyerSettings.MIMI_INTENSITY_FIELD_NUMBER` and the Mimi screen strings.
- blocked: the touch action table comes from the device; checked: `BhpInputPatterns` and `BhpProtos.BeyerInputPatternConfig`.

## 7. Next capture

- For a legacy model, record the `55 00 06 00 00 AA` service-discovery reply, then a property 13 read and write.
- For a BHP model, open GAIA `00001107-...` and send `FF 03 00 04 00 1D 80 00`; the reply confirms the BHP feature and firmware.
- Read BHP settings (command 2) and record the returned fields; change one setting in the app and record the exact command 3 payload.
