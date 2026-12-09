# Open items and answers to the review

This file answers the eleven points raised on the realme research pull request. Every answer is from the realme Link APK, not from another project and not from memory.

## 1. Is the 180D/2A37 BLE path part of the earbuds module or of the realme watches?

Answer: it is declared in the earbuds TL SDK, but it is not used by the TL earbuds. `com.realme.iot.headset.tl.internal.connect.UUIDStorage` hard-codes service `0000180D` and characteristic `00002A37`; `GattConnection` and `BLEDeviceInteractionImpl` implement a BLE channel over them. `BLEDeviceInteractionImpl` has no instantiation and no reference outside the headset split in either APK. The TL control traffic in this package goes over Classic RFCOMM. Treat the BLE path as unused SDK residue, not as a second earbuds transport and not as evidence for the watches.

Checked: `UUIDStorage` static fields and `a()`; `GattConnection` callbacks; `BLEDeviceInteractionImpl` constructor and its callers; a search for `BLEDeviceInteractionImpl` and `UUIDStorage` across the base and headset splits.

## 2. Noise values: the H6 result, not the app setting values

Answer: the wire values are the H6 result. The app setting values are only the UI indices that H6 maps to those wire values.

| Wire value | Meaning | App setting value that writes it |
|---|---|---|
| 0x01 | Normal/Off | 2 |
| 0x02 | Transparency | 4 |
| 0x04 | Mild | 8 |
| 0x08 | Noise cancellation/Deep | 1 |
| 0x10 | Moderate/Medium | 16 |
| 0x20 | Max/Smart | 32 |

The previous package printed the app setting values in the wire table and sent value 1 for “noise cancellation”. That is wrong: value 1 is Normal/Off. The corrected vector is `AA 0A 00 00 04 04 00 03 00 01 01 08`. The noise-cycle values are masks, not modes: 3 is Normal + Transparency, 9 is Normal + Noise cancellation, 10 is Transparency + Noise cancellation and 11 is all three.

Checked: `TLHeadsetConnectionImp.H6`; `I6`; `p6`; `SdkProtocol.NOISE_REDUCTION_VALUE`; `SdkProtocol.NOISE_REDUCTION_REDUCTION_CYCLE_VALUE`; strings `voca_main_voice_reduction_default`, `headset_voice_reduction_transparent`, `headset_noise_reduction_mode_light`, `headset_noise_reduction_mode_medium`, `headset_noise_reduction_mode_deep` and `headset_noise_reduction_mode_smart`.

## 3. Noise cycle values

Answer: 3, 9, 10 and 11 are bit masks of the modes in the cycle. `TLHeadsetConnectionImp.I6` maps app values 7, 6, 5 and 3 to 11, 3, 10 and 9; `p6` maps them back. The table is in `PROTOCOL.md` section 7 and in `controls.json` under `noise_cycle`.

Checked: `TLHeadsetConnectionImp.I6` and `p6`; `NoiseReductionInfo`; `SdkProtocol.NOISE_REDUCTION_REDUCTION_CYCLE_VALUE`.

## 4. EQ ids, preset names and bands per model

Answer: the preset ids are 0 Balanced, 1 Bass Boost+, 2 Bright and 3 Clear Bass. `TLHeadsetConnectionImp.M6` maps app setting values 2, 1, 4 and 8 to those ids. The old package had 0 Bass Boost+, 1 Balanced, 2 Bright, 3 Dynamic; that was wrong.

The default custom EQ is six bands at 62, 250, 1000, 4000, 8000 and 16000 Hz with -6 to +6 dB. Two bundled assets override the bands to 100, 170, 400, 4300, 9500 and 12000 Hz: realme Buds Air6 Pro and realme Buds Air 5 Pro. The per-model `eq_presets`, `custom_eq` and `eq_source` fields in `models.json` record the subset each model exposes. 43 models expose a local preset list; 30 also expose `ITEM_SOUND_EFFECT_CONFIG`, which opens the device EQ list through `0x8122`; 3 expose `ITEM_CUSTOM_EQ`.

Checked: `TLHeadsetConnectionImp.M6`; `ItemFactory.m0`; `CustomEqInfoKt`; `CustomEqActivity`; `CustomEqViewModel`; the 34 bundled `headsetRusConfig` assets; the local `HeadsetLocalRusConfigManager` sound-effect groups.

## 5. Is 0x041E a spatial type or the 3D-audio source?

Answer: 0x041E is the earbuds 3D-audio on/off switch. `SpatialAudioOpHeadset.i` sets the settings value to 1 for on and 2 for off, then `TLHeadsetConnectionImp.t4` sends it through `SetCommandManager.x`. It is not a fixed/head-tracked enum.

The fixed and head-tracked values are phone-side. `SpatialAudioOpPhone` drives Android's `Spatializer` and has `TYPE_FIX` and `TYPE_HEAD_TRACKING`; those strings are not written to the earbuds. The screen label is `headset_3d_sound` (3D sound effect).

Checked: `SpatialAudioOpHeadset.i`; `SpatialAudioOpPhone`; `SetCommandManager.x`; `TLHeadsetConnectionImp.t4`; string `headset_3d_sound`.

## 6. Switch ids: 5 vs 0x17, feature 12, features 38 and 54, and the missing 0x08, 0x0B and 0x1B

Answer: power saving is feature 5, not feature 23. `L6` calls the generic switch with feature 5. Feature 12 is personalized noise cancellation, not enhance voices: setting type 29 is labelled `headset_personalization_noise` in `ItemFactory.f0`, and `K6` only carries a copy-pasted “setEnhanceVoice” log string. Feature 9 is enhance voices (`ItemFactory.C`). Feature 38 is find phone (`HeadsetFindPhoneSettingsActivity`). Feature 54 is virtual bass (`ItemFactory.q0`, string `headset_virtual_bass`). Feature 8 is auto answer. Feature 11 is personalized hearing. Feature 27 is 3D sound effect.

The corrected table is in `PROTOCOL.md` section 6 and in `commands.json` under `tl:0x0403`.

Checked: `TLHeadsetConnectionImp.t4`; `L6`; `K6`; `C6`; `z6`; `s6`; `A6`; `N6`; `PollCommandManager.x0`; `ItemFactory.C`, `e0`, `f0`, `k`, `o`, `q0`; `HeadsetFindPhoneSettingsActivity`.

## 7. Button function bytes and the per-model menu

Answer: the function byte is the value from `ItemFactory.f` and `ParamsConverter.A`: 1 Play/Pause, 2 Next track, 3 Previous track, 4 Voice assistant, 5 Noise control, 6 Switch device, 7 Game mode, 8 Volume up, 9 Volume down, 26 AI translate conversation, 27 AI translate live and 31 AI assistant. `ParamsConverter.A` also returns 11, 12, 13 and 17 for some paths; the package records them as alternate values.

The gesture slots are key 1 single, 2 double, 3 triple, 4 hold 1s, 5 hold 2s and 6 hold 3s. Device type 1 with button 1 is the left earbud, device type 2 is the right earbud, device type 4 is both earbuds, and device type 1 with button 4 is the ANC button.

The menu is per model. `models.json` stores `button_menus` for every bundled asset that exposes `GROUP_KEY_*` groups, and `button_actions` for models whose list comes from `HeadsetLocalRusConfigManager`. The union of all actions is in `controls.json` under `button_actions`.

Checked: `SetCommandManager.s`; `ParamsConverter.r`; `ParamsConverter.A`; `ItemFactory.f`; `KeyFunctionInfo`; all bundled `GROUP_KEY_*` assets; the local key-setting groups.

## 8. WM (SimpleSpp) and LD (Airoha RACE): framing, UUID and commands

Answer: the package still does not claim a WM or LD command set. The blocker is exact, not a guess.

blocked: WM command framing and command ids are not documented; checked: `com.realme.iot.headset.wm.spplibrary.SimpleSpp`, `com.realme.iot.headset.wm.spplibrary.SettingsConverter`, the WM route in `IotVendorManager`, and the WM model names in `HeadsetUtil`; the WM path is a separate SPP command space and none of its commands are used by the TL package.

blocked: LD command framing and command ids are not documented; checked: `com.realme.iot.headset.ld.helper.SettingsManager`, `com.realme.iot.headset.ld.helper.SettingsConverter`, the Airoha RACE classes in `com.airoha.android.lib.mmi`, and the two LD routes (`realme Buds Air`, `realme Buds Air Neo`); the LD path is Airoha RACE, not OPPOv1.

blocked: the exact RFCOMM UUID used by each WM and LD model is not confirmed from a device; checked: `BRClientDevice.f0` and `HeadsetAndroidConfig.sppUUIDType` give the TL choice, and the WM/LD classes use their own transports; this package only routes those models and does not claim a UUID for them.

## 9. Every model: product id and feature list

Answer: `models.json` has 84 products. 74 are TL, 8 are WM and 2 are LD. 52 have a product id from `HeadsetUtil.c` or a bundled `androidConfig.modelId`; the other 32 are marked runtime-only and are read with `0x8103`. The `features` field is the exact `itemType` list from the model's bundled RUS asset or from `HeadsetLocalRusConfigManager`; 34 models use a bundled asset and 42 use the local view list. The 8 speakers and non-TL models are routed with their family feature list.

The one model that was missing from the old table, realme Buds T02, is now present with product id `065052`. The product-id examples are in `PROTOCOL.md` section 11.

Checked: `HeadsetUtil.c` and the decrypted model-name constants; all 34 `headsetRusConfig` assets and their `androidConfig.modelId`; `HeadsetLocalRusConfigManager.getViewItems` and its local function lists; `IotVendorManager`.

## 10. Is the product id model-specific or generic?

Answer: it is model-specific where the app stores it. `HeadsetUtil.c` returns a distinct id per older model, and each bundled asset has its own `androidConfig.modelId`. The 32 runtime-only models are not assigned a generic id; they are explicitly marked as needing the `0x8103` reply. The old package said the product id was not in the APK, which was too broad: 52 models have it locally.

Checked: `HeadsetUtil.c`; all bundled `androidConfig.modelId` values; `PollCommandManager.n0`; `DeviceInfoManager`.

## 11. Outside projects and memory

Answer: no outside project, wiki, forum or model memory was used for this package. The findings come from the realme Link APK, its bundled assets and its string tables. The previous package's “realme Buds T02 is not in the model list” and “product id is not in the APK” statements were corrected from the APK.

Checked: the package files, the decompiled base and headset splits, the bundled assets and `realmeHeadset/res/values/strings.xml`.

## Never send

- Factory reset, restore factory settings, erase or wipe.
- Reboot, restart, shutdown or power-off commands.
- Firmware update, OTA, upgrade-mode entry or upgrade data.
- Unpair, unbind, delete pairing or clear-pair commands.
- Any command that writes a serial number, certificate, key or account value.

The auto power-off setting in `settings.md` is a timer value, not a power-off command; it is safe to send only when the user changes that setting.

## What a recording would settle

Record Device > Record from the official app while changing noise control, EQ preset, game mode, dual-device connection, auto power-off and one button action. The recording would confirm the request id for each polled status, the raw noise values per model, the EQ preset order and the exact button slot values. It would not change the command ids or the frame layout, which are read from the app.
