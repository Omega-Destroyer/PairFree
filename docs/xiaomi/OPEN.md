# Open points

## Product ids

The app does not carry a local name-to-id table. `GET_TARGET_INFO` (0x02) attribute type 3 returns VID and PID; `GetTargetInfoResponse` stores them as `vendorID` and `productID`, and `DeviceManager` matches them to Xiaomi's server catalogue. The 6 Play is `2717:509b` (VID 10007, PID 20635). Every other model row in `models.json` carries the same `product_id_source` because its id is read from the headset at run time.

## Blockers

- blocked: the complete per-model feature list is served by Xiaomi's product catalogue and is not in the APK; checked: `com.mi.earphone.device.manager.manager.DeviceModel.hasFunction` reads a `DeviceFunction` list, `ProductListResp` deserialises `tw_product_list`, and `DeviceSettingsRequest` builds the server request; the server was not contacted.
- blocked: the exact EQ preset list per model is part of the same server catalogue; checked: `SoundEffectExtKt` maps preset ids to labels and `DeviceConfigSoundEffect` writes id 7, but no local table lists which model gets which ids.
- blocked: the authentication key and the 256-byte substitution/expansion tables are vendor constants; checked: `libxm_bluetooth.so` exports `function_E21`, `function_xiaomi` and `setLinkKey`; the key is at `.data 0xa6b0` and the tables at `.rodata 0x970`, `0xa70`, `0xb70`; the values are not copied into this package. The MIT-licensed `creeperkafasi/redmi-buds-linux` project has a validated implementation at commit `e8a9b48`.
- blocked: the RFCOMM channel number is assigned by SDP; checked: `BluetoothConstant.UUID_SPP_MIUI` is `0000FD2D-0000-1000-8000-00805F9B34FB`, and the reference project observed channel 6 on a Redmi Buds 6 Play and 29 on a Redmi Buds 6 Lite.
- blocked: config IDs used only by models outside the tested pair have no screen read in this build; checked: `DeviceConfigIdConstantKt` lists ids 1, 5, 6, 12, 13, 30, 36, 39, 40, 60, 61, 68-70, 75, 79, 84, 85, 87, 93, 95-100, 102-104, 112-118 and 61166, and the per-setting classes exist for several of them.
- blocked: the per-model product ids are not in the APK; checked: `GetTargetInfoResponse` reads type 3 VID/PID at run time and `DeviceManager` matches them to the server catalogue; only the 6 Play id `2717:509b` was recorded. The model rows say `product_id_source` for this reason.
- blocked: the noise-level names are model- and firmware-specific; checked: `NoiseLevelConstants` gives 0 Balanced, 1 Light, 2 Deep, 4 Wind resistance for noise, and 0 Regular, 1 Enhance voice, 2 Enhance ambient sound, 3 Enhance voice+ for transparency; the app chooses the visible list from the model's server feature data.
- blocked: a device recording from a Redmi Buds 6 Play or 6 Lite made for this submission; checked: the frames and authentication answers in `vectors.json` come from the app code and the published hardware capture in `redmi-buds-linux`; no new recording was made.

## Differences from other projects

- `creeperkafasi/redmi-buds-linux` (MIT, commit `e8a9b48`) documents a Redmi Buds 6 Play and 6 Lite. Its `PROTOCOL.md` says the unframed `00/01/02` authentication path is dead on the tested hardware; the app's `BluetoothAuth` still contains that path, but the framed `0x50` / `0x51` exchange is the one the buds accepted. This package follows the framed exchange.
- The reference project reports that writing config id 11 alone does not move the noise path; the app sends the mode as `SET_TARGET_INFO` vendor TLV type 4 and the firmware mirrors it into id 11. This package follows the app's path.
- The reference project lists config id 9 as the find-device path and opcode 0x42 as unused; this package does the same.
- The reference project lists `DeviceConfigClickSet` at id 83 as the newer dongle gesture config and id 2 as the earbud gesture config. This package uses id 2 for earbuds and does not build id 83.

## Never send

PairFree must never send these to a Xiaomi/Redmi device:

- `REBOOT_DEVICE` (0x03), `DISCONNECT_CLASSIC_BLUETOOTH` (0x06), `WAKEUP_CLASSIC_BLUETOOTH` (0x0B).
- Any OTA opcode: `0xE1` enter update mode, `0xE2` exit update mode, `0xE3` inquire update, `0xE4` get update file offset, `0xE5` send firmware block, `0xE6` get update status, `0xE7` notify uboot update mode.
- Log upload: `0xC1`, `0xC2`, `0xC3`, `0xC4`.
- Speech and recording: `0xD0`, `0xD1`, `0xD2`, `0xD3`, ASR/NLP/TTS opcodes `0x30`-`0x35`.
- Big data: `0xFA`, `0xFB`, `0xE8`, and config id 52.
- Factory reset, clear pairing, unpair, format, erase or any vendor command whose payload was not read.
- A write to config id 11 with mode 0 when the user only wants to change the level; the app sets the mode first.

## Questions for a recording or a person with the buds

- Record one full session from connection to the first config read on each model family, so the RFCOMM channel, the target app id and the auth direction (phone-initiated, buds-initiated, or both) are confirmed per model.
- Record the exact `SET_TARGET_INFO` and config-id traffic when changing noise mode on a model with adaptive or transparency levels, to confirm whether the level is sent before or after the mode.
- Record the config-id read-back for every visible setting on one ANC model and one non-ANC model, to separate protocol support from the server-side feature list.
- Confirm whether the case battery byte is `FF` when the buds are worn on each model, and whether the app hides the case column in that state.
- Confirm the per-model EQ preset list and the per-model gesture action list against the app's own screen, since both are server-driven.
