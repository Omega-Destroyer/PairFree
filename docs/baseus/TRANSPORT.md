# Baseus audio transport families

These paths come from Baseus Android 2.18.0. The [model catalogue](MODELS.md) identifies the
route and panel for each model. The [MH1 protocol](PROTOCOL.md) includes the available
hardware captures. The [command reference](COMMANDS.md) maps settings to the inner commands.
The family examples below are computed from app code.

## Direct RFCOMM

`BluetoothDataWriteManager.c` sends the original bytes for `DeviceManager.H0` models where
`Q0` is false. `ClassicBluetoothManager` opens SPP UUID
`00001101-0000-1000-8000-00805f9b34fb`. The usual format is `BA opcode payload…` for requests
and `AA opcode payload…` for replies and events. Sleep SK1 uses the same RFCOMM route with
its own frame format. The class of connection gives no information about the size or meaning
of an individual reply.

## Wrapped RFCOMM

`HeadPhoneDataResolveManager.f` drops the initial `BA` before wrapping the command. It
interprets the two-byte frame length as big-endian and includes the whole frame in that count.

| Category from opcode | Outbound bytes |
|---|---|
| `00` | `78 9c total_len_be16 02 opcode payload… crc_be16` |
| `01` or `03` | `78 9c total_len_be16 02 category record_len_u8 opcode payload… crc_be16` |

The record length includes the opcode. For the `BA 01` status request the encoder substitutes
the whole record with `ff`. The request category remains `01`. The CRC starts at `ffff`,
uses reflected polynomial `a001`, and covers all bytes before the CRC. The encoder appends
the resulting integer high byte first. The bytes following `78 9c` are structured fields
and command data, so a decompression step is unnecessary.

The following opcode groups come from evaluating `HeadPhoneDataResolveManager.b` across all
256 values. Unlisted values select category `00`. A classification gives framing only.

- **01** `01 02 12 19 1c 21 23 25 27 2a 2c 2f 30 33 35 36 38 3a 3b 3e 3f 40 42 44 46 48 49 4b 4e 51 53 55 57 59 5a 5b 5d 6a 6c 70 71 74 78 7a 7c 7e 80 8a 8b 8c 8e 91 93 96 9a a1 a3`
- **03** `10 1a 22 24 26 2b 2d 2e 31 34 37 39 3c 3d 43 45 47 4a 4c 4f 50 52 54 56 58 5c 5e 5f 60 63 6b 6d 72 75 79 7b 7d 7f 8d 8f 92 94 97 9b a2 a4 fe`

| Inner request | Computed frame |
|---|---|
| `ba 01` (status burst) | `78 9c 00 0a 02 01 01 ff 29 93` |
| `ba 02` (battery) | `78 9c 00 0a 02 01 01 02 a8 52` |
| `ba 30` (EQ state) | `78 9c 00 0a 02 01 01 30 7d d3` |

`HeadPhoneDataResolveManager.d` iterates by declared frame length, verifies CRC, and feeds
the panel code records prefixed with `AA`. First-field values `1b` and `4d` select the
single-record path, which starts at offset 5. The ordinary path starts at offset 5 with a
record category field and reads length and data after it. Stream fragmentation and records
returned by each firmware need capture-based checks.

## GATT

The same writer delegates to `Ble.a().b` on GATT models. The service, write and notify
UUIDs in `BleToolManager` start empty. `HomeFragmentPresenter.G0` fetches
`app_device_ble_config`, caches it as `ble_cache_key` and installs the model map in
`J1`. The map names the service, write characteristic and notify characteristic.
For models on `useSelfUuidDevices`, `BleToolManager.b0` uses the first discovered
service and that service's first and second characteristics as notify and write,
respectively, when discovery provides both.

The public `GET /app/homepage/dictByName?dictName=app_device_ble_config` response contains
five configuration groups. The app reads the JSON in each `data.eq_sound_mode[].value`.
Across the US, EU and China responses, 78 of the 83 GATT model names have exact records.
Two UUID sets cover those names, as recorded per model in the
[structured catalogue](../../data/baseus/catalogue.json).

| Models | Service UUID | Write UUID | Notify UUID |
|---:|---|---|---|
| 58 | `53527aa4-29f7-ae11-4e74-997334782568` | `ee684b1a-1e9b-ed3e-ee55-f894667e92ac` | `654b749c-e37f-ae1f-ebab-40ca133e3690` |
| 20 | `edfec62e-9910-0bac-5241-d8bda6932a2f` | `2d86686a-53dc-25b3-0c4a-f0e10c8aec21` | `15005991-b131-3396-014c-664c9867b917` |

Baseus EX has the discovery override. Five models still lack an exact-name UUID record
in these snapshots. These are Baseus Eli Sport 1, Bowie 35 Max, Bowie P1, Bowie WX5 Pro
and Storm 5. `Eli Sport 1` has a record under that spelling, so the separate
`Baseus Eli Sport 1` entry needs identity or alias verification. The register also
includes some RFCOMM models' advertised names, such as Bowie MH1. Determine the
control route using the app's `H0` and `Q0` switches.

### How the app connects (read for issues #228 and #254)

`BleToolManager` takes its devices from an LE scan with one filter for each model name (`BletoothImpl.a`: `ScanFilter.setDeviceName`), so the address it connects to is the one
the LE side advertises, not the classic one. `connectGatt(context, false, callback, 2)` (no auto-connect, `TRANSPORT_LE`) runs one device at a time through `ConnectQueue`; on a
connected state it waits 200 ms and calls `discoverServices`; any status other than 0 closes the link (`c0`) without a retry, a cache refresh or a bond request. The MTU is asked later (`requestMtu`).
A Bowie EZ10 reported status 133 after five seconds on the classic address (issue #228): the LE side advertises under another address, so PairFree's try on the classic one fails and only a scan
finds the earbuds, which needs the scan permission that the Baseus brand did not ask for (pull request #311 asks for it, and matches the LE name with and without the brand word;
its author connected a Bowie EZ10 after the Nearby devices prompt). Nothing else in the app's sequence differs in a way that decides a status 133. The Bowie E18 (issue #254) is not in the
2.18.0 catalogue; the reporter's app is `com.baseus.intelligent` 2.19.0, which is not in the reference folder (checked: the folder holds 2.18.0 only; a download from the mirror the 2.18.0
file came from is refused with a browser challenge, so it was not fetched).

### The Bowie E18, guess and read (issue #254, 2026-12-15)

Guess: a 2024 budget in-ear TWS on a Chinese audio SoC (Bluetrum, Actions or JieLi class; Baseus' E5 teardown names a BT8922D, the AirGo AS01's a Bluetrum AB5636D), Bluetooth 5.3, in the family of
the E2, E3, E5, E8, E9, E10, E12, E13, E5x, EX and EZ10, which the app drives as `BA`/`AA` over GATT on the `53527aa4` triple with the EarPhoneActivity panel. The report's classic services
(serial 1101, A2DP 110b, AVRCP 110e, handsfree 111e) fit any of those chips and name no vendor service.

Read (2.18.0, outside the repo): "E18" is in no dex string, resource, asset, native library, in the name gate `DeviceManager.t`, in the alias map or in the saved unauthenticated catalogues of the three
regions. The app has no fallback for an unlisted name. Its chip SDKs are not for earbuds: Bluetrum's `com.bluetrum.*` serves only the EnerGeek screensaver, and JieLi's `com.jieli.jl_bt_ota` is used for
CRC and error constants. Result: the guess can be neither confirmed nor refuted, since the app holds nothing for the E18, which fits the reporter's statement that the Baseus app does not support it
(the E18's retail listings name no app either). Blocked: no source gives the E18's service, opcodes or settings; checked: the whole 2.18.0 app and its catalogues as above, and public listings. Only a
recording of an app that controls the E18 would settle it (registry item `baseus-bowie-e18-not-in-app`). Sending the E-series' GATT commands to it blind is not done: they would be guesses.

## Gesture commands

The bundled v1 and v2 choices are indexed by model in the [structured catalogue](../../data/baseus/catalogue.json).
The settings screens check the firmware flag in the first payload byte of `AA 8B`, with
`01` selecting v2 on the modern panels.

| Family | Query | Write |
|---|---|---|
| v1 | `BA 21 slot` | `BA 22 slot left right` |
| v2 assignment | `BA 8C button layout` | `BA 8D button layout action` |
| v2 child choices | `BA 8E button layout action` | `BA 8F button layout action count choices…` |

The v1 side bytes depend on the model. `GestureBleManager` can send `ff` for the untouched
side, while [MH1](PROTOCOL.md#button-assignments) repeats the action byte for a shared control.
`GestureSettingViewModel` uses `ff` for the v2 layout query when no specific layout is
requested. It dispatches responses for both generations. Asset defaults, current state
queries, and firmware acknowledgement each serve a different role when populating the editor.

## Sleep SK1 alarm protocol

`SleepAlarmActivity` and its view models use `SleepAlarmProtocolManager` over direct RFCOMM.
The frame is `55 aa total_len_be16 opcode behavior payload… crc_be16`. Length includes all
bytes. CRC uses the same initial value and polynomial as above and is stored high byte first.
The view models send behavior `01` to query and `02` to change a value. A computed alarm list
query is `55 aa 00 08 01 01 94 55`.

| Opcode | Behavior | Payload or purpose |
|---|---|---|
| `01` | Query | Alarm list. Reply `01 01` begins with total count, then u16 BE record length and record bytes for each alarm. The app accumulates records by ID until it reaches the count. |
| `02` | Write | Add or edit an alarm. A record contains u32 BE ID, state byte, u16 BE minutes after midnight, weekday bitmask, ringtone ID, volume and snooze minutes. Monday is bit 0 and Sunday bit 6. |
| `03` | Write | Enable or disable an alarm with u32 BE ID and a flag. |
| `04` | Write | Delete an alarm by u32 BE ID. |
| `05` | Write | Ringtone preview with ringtone ID, play flag and volume. |
| `06` | Query | Battery percentage, first payload byte on behavior `01`. |
| `07` | Query / write | Auto power-off by one-byte minutes value. The editor accepts 0 to 120 minutes. |
| `10` | Write | Sync u32 BE local timestamp. App computes Unix seconds plus timezone offset. |
| `11` | Write | App sends `01` on its wake-up path. |
| `12` | Query / write | EQ profile ID, one byte. |
| `13` | Query / write | Sleep audio volume mode, one byte. The app displays the selector after a nonempty behavior `01` reply. |

Save, delete and enable operations read the list back after their result. The
firmware returns `01` in the first result byte for a successful save or delete.
The vendor's snooze picker uses off or 1, 3, 5, 10, 15 and 20 minutes. The
ringtone catalogue is populated from the vendor's `app_alarm_default_resource`
data. The unauthenticated US response returned Ringtone 1, 2 and 3 with IDs 1,
2 and 3. PairFree also retains ringtone IDs already reported in the alarm list.
Preview writes the ringtone ID, the start flag and alarm volume. PairFree sends
the matching stop write on request and after 12 seconds on an open session.

The generic audio response with channel 00 has an empty SK1 EQ list.
`SleepAlarmEqSettingActivity.j1` uses channel 100 and reads the preset ID from
`dictSort`. That response lists Baseus Classic (0), Human Voice Enhancement (12)
and Voice of Nature (31). `SleepAlarmSettingViewModel.Z0` writes only the ID in
opcode `12`, behavior `02`. The accompanying server curve data is used by the
vendor's display and is not part of the device write.

The SK1 music screen streams a URL with Android Media3 via `SleepMusicPlaybackManager`.
The alarm preview writes a ringtone ID into the device protocol. The sleep music and alarm
paths examined here provide no evidence of an offline audio file upload.
