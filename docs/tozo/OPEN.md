# Open Questions & Safety Notes

## Never Send

- `SET_DEVICE_POWER_ONOFF` (`10 10`): Powers off the earbuds/headphones (`SettingFragment`).
- OTA characteristics (`b511` write / `b512` notify) and all vendor OTA managers (`OtaAiroha`, `OtaBes`, `OtaJL`, `OtaJX`, `OtaRL`, `OtaWQ`, `OtaZKLX`): Firmware update channels.
- `SET_LDAC_ONOFF` (`10 29`) triggers an automatic device restart when toggled (`res/values/strings.xml:device_touch_ldac_switch`).

## Unfinished Items

- `needs server data`: Full online model table (`DevicesBean.DataDTO` containing `is_uniform_accord`, `chip_type`, and Bluetooth display names for newer models) is fetched from `POST https://app-api.tozostore.com/api/v1/service/ota/getDeviceListV4` with `{"app_name": "TOZO", "app_code": "3002"}` (`TozoHttp.getDeviceListV3`); blocked: server request not executed per static-analysis rules; checked: `com.woertec.minecomponent.http.TozoHttp` and `com.woertec.tozo.activity.HomeActivity`.
- GATT characteristic UUIDs for `b611`/`b612` on `TOZO AeroSound6 Pro` (`0D0E`) were confirmed via live app recording (`0000b611-0000-1000-8000-00805f9b34fb` write, `0000b612-0000-1000-8000-00805f9b34fb` notify); custom 128-bit base UUIDs on any legacy chip models remain unrecorded (checked: `com.tozo.ble.manage.BleManagerImpl` and live `BleManagerImpl` trace).
- Speaker-specific command differences: blocked: `FunctionSupportHelp.isSpeakers` identifies 8 speaker marks (`6F`, `81`, `96`, `B6`, `B60D`, `C60D`, `D20D`, `DA0D`) that share `TOZOBleControlImpl` / `BleBasicCmd`, but no speaker-specific light or party-link commands were found in `BleBasicCmd`; checked: `com.woertec.base.util.FunctionSupportHelp` and `com.tozo.blelib.containers.BleBasicCmd`.
- Charging-case screen/wallpaper/AI commands (`01xx`/`11xx`/`21xx` and `AI_FUN_*` / `AUDIO_TRANSMISSION_*` in `BleBasicCmd`): blocked: out of scope for earbuds/headphones audio control v1; checked: `com.tozo.blelib.containers.BleBasicCmd` and `com.tozo.ble.DeviceDataEncoder`.
- Legacy Airoha (`protocol == 1`, SPP `00000000-0000-0000-0099-AABBCCDDEEFF`) and JuXin (`protocol == 2`, GATT `0000faa0`/`faa1`/`faa2`) byte-level command tables: blocked: packet framing is encapsulated inside third-party SDKs (`com.airoha.sdk` and `com.chuangyi.lib.bo.BleInterface`) and no `protocol == 1` or `2` model was recorded on hardware; checked: `TOZOBleControlImpl.java`, `AirohaBlemanager.java`, `JuXinBlemanager.java`, `HeadsetConnection.java`, `BleController.java`, and `UuidTable.java`.

## Differences from Other Projects

- None consulted; all findings come directly from `TOZO.apk` (`5.5.1`).

## Device Recording Status (`TOZO AeroSound6 Pro`)

Live `BleManagerImpl` traffic was already recorded from **TOZO AeroSound6 Pro** (`0D0E`) and its charging case (`0D09`) using the official TOZO app (`5.5.1`), confirming:
- Service & Characteristic UUIDs:
  - Earbuds (`0D0E`) Control Service `00004d45-0000-1000-8000-00805f9b34fb` -> `0000b611-0000-1000-8000-00805f9b34fb` (write) and `0000b612-0000-1000-8000-00805f9b34fb` (notify); OTA Service `00007033-0000-1000-8000-00805f9b34fb` (`b511`/`b512`, never send).
  - Charging Case (`0D09`) Service `000001ff-3c17-d293-8e48-14fe2e4da212` -> `0000b611-...` / `0000b612-...` (and `b511`/`b512`).
- Live replies/writes for Battery (`00 02`), Firmware (`00 01`), Connection Status (`00 31`), ANC Mode (`00 30` + `10 04`/`10 05`/`10 07`/`10 08`/`10 11`), Senior EQ (`00 18`/`10 18`), EQ Presets (`00 13`/`10 13`), Button Config (`00 03`/`10 03`), Game Mode (`00 06`/`10 06`), Wear Detection (`00 16`/`10 16`), Dual-Device (`00 25`), and LDAC (`00 29`).
- `Custom pattern` (`10 0F`) and `Volume Balance` (`10 26`) are absent from the official TOZO app (`5.5.1`) UI for `TOZO AeroSound6 Pro` (uses `anc_v2`); however, direct BLE write-read-restore probes on firmware `0.0.69` confirmed that the earbuds accept, ACK (`0x00`), and persist both `00 0F`/`10 0F` (`0x04`) and `00 26`/`10 26` (`0x02`).
