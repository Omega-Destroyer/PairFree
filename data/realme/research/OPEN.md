# Open items

- blocked: Complete per-model feature and product-id tables are absent from the local bundle. checked: `HeadsetUtil`, `IotVendorManager`, resource strings and `DeviceWhiteListApiHelper` showed local names and a server whitelist request, but no local catalog response was bundled.
- blocked: Exact raw mode, preset, gesture, codec and feature-id tables vary by model or firmware. checked: command managers and UI classes were read, but only nested layout structures or generic enum branches were available without a model record or recording.
- blocked: Speaker volume, input source and physical light controls are present in UI flows but live command payloads were not fully reconstructed. checked: `PartyMode` and speaker resource strings were read; no complete speaker control command table was identified.
- blocked: The legacy Airoha/RACE branch's exact framing and command numbers are incomplete. checked: `LDHeadsetManagerImpl`, `AirohaLinkHelper`, `LDHeadsetManager`, `LDConstant` and the 00001101 SPP UUID were inspected.
- blocked: GATT versus RFCOMM model selection and alternate 079C/1107 services need model-specific evidence. checked: `BRClientConnection`, `GattConnection`, `UUIDStorage` and `BaseBRDevice` were inspected.
- blocked: Custom EQ frequency/gain ranges and preset names need each offering model's record. checked: `EqInfo`, `SetCommandManager`, `CustomEqViewModel` and resource strings were read.
- blocked: Hearing-test and ear-scan layouts require a model recording or firmware-specific response. checked: hearing activities, `HearingEnhancementInfo`, `HearingFreqDataManager` and 040D/040E/0411/0415 builders were read.

## Never send

- Firmware, OTA and upgrade operations, including 0107 and upgrade/file-transfer flows.
- Reset or restore-factory operations.
- Diagnostic/private 0Fxx commands.
- Account, provisioning or other paired-phone control operations.
- Find-my-earbuds and hearing/sound-test playback during an ordinary probe; user action and hardware confirmation are required.
- Any power-off, reboot, reset, erase or unpair command.

## Differences from other projects

No external project was used. Existing PairFree HeyMelody documentation was used only as repository context and was not treated as a replacement for realme Link evidence.

## Recording questions

- A recording of each model should capture opening negotiation, capability and product-id replies, battery, noise control, EQ preset/custom EQ, gesture settings, in-ear status, multipoint and firmware version.
- Record the exact Bluetooth name and public product id shown by the app, but remove it before sharing.
- Record whether the device uses the 079A or 1101 SPP service, or the GATT 079A service.
- Record speaker Stereo mode, volume, power and input-control writes only if the device and app permit it; do not record or send resets or updates.
