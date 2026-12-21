# Open Questions & Safety Notes

## Never Send

- `SET_DEVICE_POWER_ONOFF` (`10 10`): Powers off the earbuds/headphones (`SettingFragment`).
- `GET_VB_BUTTON_CONFIG` / `SET_VB_BUTTON_CONFIG` (`00 23` / `10 23`): Cloud-linked AI button configuration (`TouchControlAiSettingActivity`); out of scope for offline PairFree.
- OTA characteristics (`b511` write / `b512` notify), JuXin OTA opcodes (`0x67`, `0x68`, `0x69`), and all vendor OTA managers (`OtaAiroha`, `OtaBes`, `OtaJL`, `OtaJX`, `OtaRL`, `OtaWQ`, `OtaZKLX`): Firmware update channels.

## Unfinished Items

- `needs server data`: Full online model table (`DevicesBean.DataDTO` containing `is_uniform_accord`, `chip_type`, and Bluetooth display names for newer models) is fetched from `POST https://app-api.tozostore.com/api/v1/service/ota/getDeviceListV4` with `{"app_name": "TOZO", "app_code": "3002"}` (`TozoHttp.getDeviceListV3`) or `{"app_code": "3002"|"2002"}` (`TozoHttp.getDeviceListV4`, `"3002"` for `apk`, `"2002"` for `aab`); blocked: server request not executed per static-analysis rules; checked: `com.woertec.minecomponent.http.TozoHttp` and `com.woertec.tozo.activity.HomeActivity`.
- GATT characteristic UUIDs for `b611`/`b612` on `TOZO AeroSound6 Pro` (`0D0E`) were confirmed via live app recording (`0000b611-0000-1000-8000-00805f9b34fb` write, `0000b612-0000-1000-8000-00805f9b34fb` notify); custom 128-bit base UUIDs on any legacy chip models remain unrecorded (checked: `com.tozo.ble.manage.BleManagerImpl` and live `BleManagerImpl` trace).
- Speaker-specific command differences: blocked: `FunctionSupportHelp.isSpeakers` identifies 8 speaker marks (`6F`, `81`, `96`, `B6`, `B60D`, `C60D`, `D20D`, `DA0D`) that share `TOZOBleControlImpl` / `BleBasicCmd`, but no speaker-specific light or party-link commands were found in `BleBasicCmd`; checked: `com.woertec.base.util.FunctionSupportHelp` and `com.tozo.blelib.containers.BleBasicCmd`.
- Senior EQ Q byte (`00 18` / `10 18`): `DeviceDataEncoder.parseSeniorEqGain` reads `payload[i+3]` raw as an integer (not 0.1 steps; `DeviceValueContainer.base_q_senior` is all `0.0f`) and computes gain via integer division `payload[i+2] / 10` (truncating decimals); the recorded `0D0E` reply carried Q bytes `0, 0, 0, 0, 1, 1, 1, 1, 1, 2`. `SeniorEqViewModel` sends `isSave = 0` while dragging and `isSave = 1` when saving, followed by a `00 18` read-back. Live traces also show toggling Spatial Audio (`10 13`) resets firmware EQ to flat.
- Cloud-only feature `isSupportEartune`: Uses `TozoHttp.soundDetect` cloud hearing profile endpoints; excluded from offline PairFree.
- JuXin (`0000faa0-...`) and Airoha SPP (`00000000-0000-0000-0099-aabbccddeeff`) framing is extracted from decompiled SDK code (`BleInterface`, `HeadsetAirohaControl`) and remains unrecorded on physical hardware.
- `TOZO AeroSound6 Pro` (`0D0E`) hidden controls: `Custom pattern` (`00 0F`/`10 0F`) and `Volume Balance` (`00 26`/`10 26`) are absent from the official TOZO app UI for `0D0E` (`anc_v2`), but direct BLE probe confirmed firmware `0.0.69` accepts, ACKs (`0x00`), and persists both (`status: "recorded"`).

## Differences from Other Projects

- None consulted; all findings come directly from `TOZO v5.5.3.apk` (`5.5.3`, `versionCode 2026121501`; live `0D0E` captures were recorded while running `5.5.1`).

## Device Recording Status (`TOZO AeroSound6 Pro`)

Live `BleManagerImpl` traffic was already recorded from **TOZO AeroSound6 Pro** (`0D0E`) and its charging case (`0D09`) using the official TOZO app (`5.5.1`), confirming:
- Service & Characteristic UUIDs:
  - Earbuds (`0D0E`) Control Service `00004d45-0000-1000-8000-00805f9b34fb` -> `0000b611-0000-1000-8000-00805f9b34fb` (write) and `0000b612-0000-1000-8000-00805f9b34fb` (notify); OTA Service `00007033-0000-1000-8000-00805f9b34fb` (`b511`/`b512`, never send).
  - Charging Case (`0D09`) Service `000001ff-3c17-d293-8e48-14fe2e4da212` -> `0000b611-...` / `0000b612-...` (and `b511`/`b512`).
- Live replies/writes for Battery (`00 02`), Firmware (`00 01`), Connection Status (`00 31`), ANC Mode (`00 30` + `10 04`/`10 05`/`10 07`/`10 08`/`10 11`), Senior EQ (`00 18`/`10 18`), Spatial Audio / 3D Sound Effect (`00 13`/`10 13`), Button Config (`00 03`/`10 03`), Game Mode (`00 06`/`10 06`), Wear Detection (`00 16`/`10 16`), Dual-Device (`00 25`), and LDAC (`00 29`).
- `Custom pattern` (`00 0F`/`10 0F`) and `Volume Balance` (`00 26`/`10 26`) are absent from the official TOZO app (`5.5.3`) UI for `TOZO AeroSound6 Pro` (`anc_v2`), but direct BLE probe on firmware `0.0.69` confirmed both are accepted and persisted (`status: "recorded"`).
