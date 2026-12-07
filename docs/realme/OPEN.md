# Open items

## Server data

- blocked: the per-model feature list, product id and EQ preset names are delivered by realme's RUS configuration, not stored in the APK; checked: `HeadsetConfigManager.getHeadsetRusConfig`, `HeadsetRusConfig`, `HeadsetViewItem`, `ItemFactory` and `HeadsetDeviceActivity` read them from that configuration; the APK holds only the name-to-vendor map.
- blocked: the exact visible noise-control subset and the order of its slots come from the RUS configuration; checked: `NoiseCycleSettingActivity`, `RadioGroupItemViewOneSpace` and `ItemFactory` use `optionalValueId` and `radioTitleRes` from that configuration; the local strings provide the default labels used in this package.
- blocked: the EQ preset names and the number of custom bands come from the device and the RUS configuration; checked: `CustomEqActivity` and `CustomEqViewModel` read the custom EQ list from the device with `0x8122` and use server metadata for the names.

## Protocol work left

- blocked: the WM family (SimpleSpp) command set is not documented; checked: `com.realme.iot.headset.wm.spplibrary.SimpleSpp` and `SettingsConverter` contain a separate command space; no WM command is claimed here.
- blocked: the LD family (Airoha RACE) command set is not documented; checked: `com.realme.iot.headset.ld.helper.SettingsManager` and `SettingsConverter` use Airoha RACE; this package only routes the two LD models to that family.
- blocked: the BLE data path is not documented; checked: `GattConnection`, `BLEDeviceInteractionImpl` and `UUIDStorage` use the Heart Rate service and measurement characteristic as a data channel; the TL models in this package are routed as classic.
- blocked: the exact request id for each polled status is not confirmed; checked: `PollCommandManager.i` sends a fixed sequence of reads and `v0` dispatches the responses by their high-range ids; `commands.json` records the response ids and marks them as notifications rather than guessing a request id.
- blocked: speaker-specific controls beyond the shared TL switches are not documented; checked: `IotVendorManager` routes the speaker names to the TL vendor and `ItemFactory` has speaker branches, but no speaker-only command was read in this pass.
- blocked: in-ear detection, voice prompts, language selection and AI features have labels but no verified write layout in this package; checked: `ItemFactory` and `HeadsetManagerDelegate` contain their screens; `TLHeadsetConnectionImp.t4` has setting types for several of them, but the mapping was not confirmed to a single command and payload.

## Hardware questions

- blocked: no recording of the official app with real earbuds was available; checked: this package is static analysis only; the maintainers can settle the open value tables with a Device > Record capture while using realme Link.
- blocked: the exact noise-control raw values per model are not confirmed from a device; checked: `TLHeadsetConnectionImp.H6` and `p6` give the mapping used by the app, and `controls.json` marks the table as inferred.
- blocked: the exact EQ preset order per model is not confirmed from a device; checked: `TLHeadsetConnectionImp.M6` gives the app mapping and the local strings give the labels; the server configuration can change the visible set.

## Never send

- Factory reset, restore factory settings, erase or wipe.
- Reboot, restart, shutdown or power-off commands.
- Firmware update, OTA, upgrade-mode entry or upgrade data.
- Unpair, unbind, delete pairing or clear-pair commands.
- Any command that writes a serial number, certificate, key or account value.

The auto power-off setting in `settings.md` is a timer value, not a power-off command; it is safe to send only when the user changes that setting.

## Differences from other projects

No outside project was used for this package. The findings come from the realme Link APK. If a later project disagrees, the app is the authority and the difference should be recorded here.

## What a recording would settle

Record Device > Record from the official app while changing noise control, EQ preset, game mode, dual-device connection, auto power-off and one button action. The recording would confirm the request id for each polled status, the raw noise values per model, the EQ preset order and the exact button slot values.
