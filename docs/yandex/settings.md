# Yandex Drops: settings

Every setting is a **property** in `satelite.Props.DeviceState`. Reading is `GetProp` (or the startup
`GetPropsInfo`), writing is `SetProp` with only the changed properties, and the device pushes changes as
`PropUpdateNotification`. Field numbers below are protobuf field numbers of the named message; "enum"
means a varint whose values are listed.

The app's own screens are the source of the labels. The Alice app's default resource folder is Russian,
so the labels are Russian; `label_en` in `controls.json` is a translation for the reader only.

## Screens the app has for these earbuds

| Screen | What it shows | Evidence |
|---|---|---|
| Drops device card | title "Дропс", device image, left/right/case battery | `cherry_device_title`, `cherry_device_image_description`, `cherry_left_battery_status_icon_description`, `cherry_right_battery_status_icon_description`, `cherry_case_battery_status_icon_description` |
| "Шумоподавление" section | four noise-control modes with icons | `cherry_anc_title`, `cherry_anc_mode_active`, `cherry_anc_mode_disabled`, `cherry_anc_mode_transparent`, `cherry_anc_mode_adaptive`, list built in `defpackage.v45` |
| "Алиса в наушниках" | one switch, title `cherry_lite_alice_title` ("Алиса в наушниках"), description `cherry_lite_alice_description` ("Отвечает на голосовые команды и обращается к вам"); it sets `AiVoice.auto_start_mode` (On 1 / Off 0) and sends the keyword list the device holds with it | screen `defpackage.r4t`, `lz6.setSpotterEnabled` (class `defpackage.gbp`, case 23; decompiled with jadx's fallback mode, which gave the assembly of the method) |
| Pairing/onboarding | instructions, permissions, "Подключить" | `cherry_lite_*` strings |
| Firmware update | progress "Обновление %1$d%%", "Загружаем прошивку" | `cherry_lite_update_progress`, `cherry_lite_updating`, `cherry_lite_restart` |

There is **no** equalizer, gesture, multipoint, in-ear or volume screen for these earbuds in this build:
the protocol carries those properties (the app reads nine of them on connect, `defpackage.d1d.c`,
`GetStateWithoutBluetoothList`) but the UI that would label them is not in this APK.

## 1. Battery (property type 1)

`DeviceState.battery` field 1 → `BatteryValue`.

| Field | Number | Type | Meaning |
|---|---|---|---|
| left_level | 1 | int32 | left earbud charge, shown as percent (`cherry_battery_percentage` is `%1$d%%`) |
| right_level | 2 | int32 | right earbud charge, percent |
| case_level | 3 | int32 | case charge, percent |
| case_charging | 4 | bool | case is charging |
| main_device_level | 5 | int32 | charge of the main device (headset with one battery) |
| main_device_charging | 6 | bool | main device is charging |
| case_max_level | 7 | int32 | case maximum the device reports; `Action.ResetCaseMaxLevel` resets it |

Read with `GetProp`; pushed by `PropUpdateNotification`. The app shows `--%`
(`cherry_battery_percentage_unknown`) when a level is absent.

## 2. Anc (property type 2)

`DeviceState.anc` field 2 → `AncValue`.

| Field | Number | Type | Meaning |
|---|---|---|---|
| mode | 1 | enum | current noise-control mode |
| enabled_modes | 2 | repeated enum | the modes this device supports |
| level | 3 | int32 | noise-control level (the app has no slider for it on Drops; `AncMeta.max_anc_level` is the maximum) |

`AncValue.mode` values (`defpackage.tp0`):

| Raw | Name | App label | App label (English) |
|---|---|---|---|
| 0 | Unknown | — | — |
| 1 | Off | Выключено | Off |
| 2 | On | Активно | Active |
| 3 | Transparent | Прозрачно | Transparent |
| 4 | Adaptive | Адаптивно | Adaptive |

`AncMeta` (returned by `GetPropsInfo`) holds `supported_modes` field 1 (repeated enum) and
`max_anc_level` field 2 (int32). The meta messages are part of the schema, but this build of the app
never requests them (`GetPropsInfo` has no call site; see `OPEN.md`), so their values are what a device
reports, not something the app was seen reading.

The UI lists the four modes in the order Active, Off, Transparent, Adaptive (`defpackage.v45`).

## 3. Equalizer (property type 3)

`DeviceState.equalizer` field 3 → `EqualizerValue`.

| Field | Number | Type | Meaning |
|---|---|---|---|
| points | 2 | repeated float (packed) | gain of each band, in the order of `EqualizerMeta.point_frequencies` |

`EqualizerMeta` (from `GetPropsInfo`):

| Field | Number | Type | Meaning |
|---|---|---|---|
| point_frequencies | 1 | repeated int32 | centre frequency of each band, in hertz |
| min_level | 2 | int32 | lowest gain the device accepts |
| max_level | 3 | int32 | highest gain the device accepts |

The app writes a curve by sending the whole `points` list in `SetProp`. No equalizer screen exists for
Drops in this build, so the band count and the frequency of each band come from the device's own meta,
not from a table in the app.

## 4. AiVoice (property type 4)

`DeviceState.ai_voice` field 4 → `AiVoiceValue`.

| Field | Number | Type | Meaning |
|---|---|---|---|
| auto_start_mode | 1 | enum | when the voice assistant starts listening (`defpackage.p20`: Off 0, On 1, WithBuffering 2, WithSpotterPhrase 3) |
| keywords_handle_enabled | 3 | repeated enum | which keywords the earbuds act on (`defpackage.l20`; the values are not sequential, see the table below) |
| keywords_notify_enabled | 5 | enum | whether the earbuds announce keyword handling |
| keywords_handling_temporaly_disabled | 6 | bool | keyword handling temporarily off |
| keyword_addtional_filtering_mode | 8 | enum | additional keyword filtering (`defpackage.j20`: NoAdditionalFiltering 0, WhenAncOn 1, WhenAncOnAndTransparent 2, AllAncModes 3) |

`keywords_notify_enabled` (`n20`): KeywordsNotifyOff 0, KeywordsNotifyOn 1, KeywordsNotifyWithStartRecording 2. The app never writes fields 5, 6 or 8; PairFree offers 5 and 8 as rows because the schema names them (their effect is read from the enum names only).

`AiVoiceMeta` holds `supported_modes` field 1 (repeated enum). The app writes this property from two places:

1. **The "Алиса в наушниках" switch** (screen `defpackage.r4t`, `lz6.setSpotterEnabled(Boolean)`): `SetAiVoice(auto_start, keywords)` with `auto_start_mode` On 1 or Off 0 (`s20.c` / `s20.b`) and the keyword list the device state holds (`dv8.m`). The switch shows on when the device reports any mode but Unknown or Off (WithBuffering and WithSpotterPhrase count as on).
2. **The fast commands** (`defpackage.w7c`, `FastCommandWorker`): `defpackage.yv8` turns the five switches and the phrase of `defpackage.v7c` into the keyword list, in the order calls (Accept 111, Hangup 112, Reject 113), music navigation (Next 106, Back 108, Forward 107), noise control (NoiceReductionOn 114, Off 115), play and pause (Continue 103, Play 102, Pause 105, Enough 116, Stop 104), volume (Louder 110, Quieter 109), then the phrase (Alice 100 or Yandex 101); an empty list becomes the one word Unknown 0; it sends `SetAiVoice(null, list)`, no auto start. **No screen of the app holds these switches**: the configuration comes from the Yandex account's server-synced device config (`peripheral_devices`: `commandSpotters` call/answer, music navigation, play and pause, volume, noise-cancelling control, and `spotter` Alisa or Yandex; read in `jil`, `hld`, `fvh`), and the APK holds no label for any of them (searched the Russian strings and the assets). PairFree therefore words them itself, from the keyword names (data/yandex/rows.json).

The keyword values (`defpackage.l20`) are not sequential:

| Raw | Name |
|---|---|
| 0 | Unknown |
| 1 | ByAppRequest |
| 100 | Alice |
| 101 | Yandex |
| 102 | Play |
| 103 | Continue |
| 104 | Stop |
| 105 | Pause |
| 106 | Next |
| 107 | Forward |
| 108 | Back |
| 109 | Quieter |
| 110 | Louder |
| 111 | Accept |
| 112 | Hangup |
| 113 | Reject |
| 114 | NoiceReductionOn |
| 115 | NoiceReductionOff |
| 116 | Enough |


## 5. DeviceInfo (property type 5)

`DeviceState.device_info` field 5 → `DeviceInfoValue`.

| Field | Number | Type | Meaning |
|---|---|---|---|
| mute | 1 | bool | device muted |
| timestamp | 2 | int64 | device clock |
| ready_for_ota | 3 | bool | the device accepts a firmware update now |
| device_parts | 4 | repeated `DevicePartInfo` | one entry per part |
| master_part | 5 | enum `DevicePart` (`vs8`) | UnknownPart 0, EarphoneLeft 1, EarphoneRight 2, ChargeCase 3, MainDevice 4 |
| bluetooth_name | 6 | string | the name the device reports |
| logs_mode | 7 | enum | logging mode |
| platform | 8 | enum | device platform |
| color | 9 | enum | the device's colour code |
| time_synced | 10 | bool | clock has been set |
| protocol_version | 11 | uint32 | protocol version the device speaks |

`DevicePartInfo`: `part` 1 (enum `DevicePart`, `vs8`: UnknownPart 0, EarphoneLeft 1, EarphoneRight 2, ChargeCase 3, MainDevice 4), `device_id` 2 (string),
`fw_versions` 3 (repeated `PartFwVersion`), `box_state` 4 (enum: BoxUnknown 0, InBoxClosed 1, InBoxOpen 2, OutBox 3). `PartFwVersion`: `type` 1 (enum), `version` 2 (string).

This property is how a build reads the firmware version and the model's own name; the app shows neither
in the Drops screen of this build.

Value tables read from the app's enums (2026-12-15):

| Field | Enum | Values |
|---|---|---|
| `platform` 8 | `it8` / `jt8` | UnknownPlatform 0, Cherry 23, Nota 36, Monocle 37, MonocleLite 40, Blueberry 41 |
| `color` 9 | `ps8` | UnknownColor 0, Black 1, White 2, Violet 3, Gray 4, Silver 5, Gold 6, Pink 7, Blue 8, Green 9, Orange 10 (the app's own product pictures are black, copper, cyan, violet and white) |
| `logs_mode` 7 | `dt8` | LogsModeUnknown 0, Uart 1, Bluetooth 2, UartBluetooth 3 |
| `PartFwVersion.type` 1 | `bt8` | UnknownFirmware 0, Main 1, Npu 2, AncCoef 3, AncGain 4, NetCore 5, ActionsFirmwareManifest 6, Boot 7, Param 8, Recovery 9, System 10, Sdfs 11, ResA 12, ResB 13, Fonts 14, SdfsK 15, Watch 16, Udisk 17, Temp 18, RecoveryNet 19 |
| `box_state` 4 | `ns8` | BoxUnknown 0, InBoxClosed 1, InBoxOpen 2, OutBox 3 |
| `SetPropStatus.status` 2 | `w3o` | Unknown 0, Sucessful 1, ReadOnly 2, InvalidValue 3 |
| `SessionStartResponse.status` | `o3o` | Ok 0, NotBound 1 |
| `AncValue.level` 3 | `rp0` | LevelUnknown 0, LevelLow 2, LevelHigh 3 (the app has no control for it) |

## 6. Gestures (property type 6)

`DeviceState.gestures` field 6 → `GesturesValue`.

| Field | Number | Type | Meaning |
|---|---|---|---|
| left | 1 | `EarphoneSetting` | the left earbud's mapping |
| right | 2 | `EarphoneSetting` | the right earbud's mapping |
| enabled | 3 | bool | touch controls on or off |
| event | 4 | `GesturesEvent` | the last gesture the device reported |

`EarphoneSetting`: `single_click` 1, `double_click` 2, `tripple_click` 3, `long_press` 4 — each an enum
`defpackage.u6d`:

| Raw | Name | Meaning |
|---|---|---|
| 0 | GestureMode_Unknown | — |
| 1 | GestureMode_Disabled | no action |
| 2 | GestureMode_PlayPause | play/pause |
| 3 | GestureMode_PreviousTrack | previous track |
| 4 | GestureMode_NextTrack | next track |
| 5 | GestureMode_Assistant | voice assistant |
| 6 | GestureMode_AncSwitch | switch noise control |

`GesturesEvent`: `device_part` 1 (enum), `event_type` 2 (enum `defpackage.t6d`: Click 1, DoubleClick 2,
TripleClick 3, LongPress 4, SwipeUp 5, SwipeDown 6).

The app has no gesture screen for Drops in this build, so no per-slot label can be quoted from it. The
action names above are the protocol's own enum names; the four slots are single click, double click,
triple click and long press, in that field order.

## 7. BluetoothDevices (property type 7)

`DeviceState.bluetooth_devices` field 7 → `BluetoothDevicesValue`: `devices` 1 (repeated
`BluetoothDevice`), `current_device_index` 2 (int32). `BluetoothDevice`: `address` 1 (bytes), `name` 2
(bytes), `state` 3 (enum: Disconnected 0, Connected 1, ActiveAudio 2, ActiveCall 3), `millis_end_connecting` 4
(uint32), `millis_smart_app_subscribed` 5 (uint32), `smart_app_priority` 6 (enum: Default 0, High 1).
The addresses and names are bytes, not strings, in the app's schema. This is the multipoint peer list.

## 8. EarDetect (property type 8)

`DeviceState.ear_detect` field 8 → `EarDetectValue`: `enabled` 1 (bool), `left_state` 2 (enum
`defpackage.f7b`), `right_state` 3 (enum). `f7b`: Unknown 0, EarphoneIn 1, EarphoneOut 2.

## 9. Multipoint (property type 9)

`DeviceState.multipoint` field 9 → `MultipointValue`: `mode` 1 (enum `defpackage.qhi`): On 0, Off 1.

## 10. Volume (property type 10)

`DeviceState.music_volume` field 10 → `VolumeValue`: `music_volume` 1 (uint32), the phone-side music
volume the earbuds report. `Action.SetVolumeLevel` (volume_percent 0..100) is the write path for the
earbuds' own level.

## 11. AudioStorageInfo (property type 11)

`DeviceState.audio_storage_info` field 11 → `AudioStorageInfoValue`: `total_bytes` 1 (uint64),
`used_bytes` 2 (uint64), `free_bytes` 3 (uint64), `oldest_chunk_timestamp` 4 (int64), `newest_chunk_timestamp` 5
(int64), `segments_count` 6 (int32), `audio_bytes` 7 (uint64). Voice-recording storage; no screen for it here.

## 12. Speaker (property type 12)

`DeviceState.speaker` field 12 → `SpeakerValue`: `buffer_fill_bytes` 1, `low_watermark_bytes` 2,
`high_watermark_bytes` 3 (all int32). Audio buffering state for the transmit-audio path.

## 13. Security (property type 13)

`DeviceState.security` field 13 → `SecurityValue`: `app_key_id` 1 (bytes), `device_public_key` 2
(bytes), `wrapped_key` 3 (bytes). This is the key material for the NOTA session described in
`PROTOCOL.md` section 7; it is read, not written.

## Writing a setting: what `SetProp` returns

`SetPropResponse` carries a `SetPropStatus` per property (type 1, status 2). The app reads the resulting
`DeviceState` from field 2 of the response (`defpackage.q1q`, the `hasSetPropResponse` branch) and
updates its state from it — it does not optimistically assume the write took effect.
