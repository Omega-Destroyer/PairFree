# realme Link headset protocol (TL family)

Research package for realme Link 5.5.514.6702 (`com.realme.link`, split `realmeHeadset`). The current models use a custom inner packet inside the OPPOv1 wrapper. The package also records the two older families (LD/Airoha and WM/SimpleSpp) only enough to route them.

## 1. Sources and reproducibility

| Item | Value |
|---|---|
| App | realme Link 5.5.514.6702, versionCode 525202 |
| Package | `com.realme.link` |
| Split read | `realmeHeadset` (the headset module), plus the base APK |
| Base APK SHA-256 | `113decda28a83e6500527c825cb0e2f5b4c4036e63e4dd8e6d3f4478471c7dca` |
| Headset split SHA-256 | `fa77e4d35dda0c1afd72dd32cf48a806ad87dd6d8b925c6b202e10944e7bdec1` |
| Decompiler | jadx 1.5.7 |
| Main classes | `com.realme.iot.headset.tl.protocol.packet.Packet`, `PacketFactory`, `Protocol`; `com.realme.iot.headset.tl.internal.message.wrapper.OPPOv1Wrapper`; `com.realme.iot.headset.tl.protocol.commands.SetCommandManager`, `PollCommandManager`, `RequestCommandManager`, `NotificationCommandManager`, `CommandUtil` |
| Model table | `com.realme.iot.common.utils.HeadsetUtil`; routing in `com.realme.iot.common.IotVendorManager`; bundled assets in `realmeHeadset/assets/headsetRusConfig` |

The model names in `HeadsetUtil` are encrypted with a two-pass XOR and Base64 routine in `com.realme.iot.common.security.ConstantEncrypt`. The names were decrypted locally for this package; the key and the decrypted file stay out of the submission.

## 2. Transport and opening

The primary transport is Classic Bluetooth RFCOMM. `BRClientDevice.f0` chooses the service UUID from the server-side RUS configuration:

| Condition | UUID |
|---|---|
| No RUS config, or `sppUUIDType` is not `TYPE_DEFAULT` | `0000079A-D102-11E1-9B23-00025B00A5A5` |
| `sppUUIDType` is `TYPE_DEFAULT` | `00001101-0000-1000-8000-00805F9B34FB` |

The same module declares a BLE path in `com.realme.iot.headset.tl.internal.connect.UUIDStorage`: service `0000180D-0000-1000-8000-00805F9B34FB` and characteristic `00002A37-0000-1000-8000-00805F9B34FB`. `GattConnection` and `BLEDeviceInteractionImpl` implement it, but `BLEDeviceInteractionImpl` has no instantiation in either APK and no reference outside the headset split. It is SDK residue, not a control path used by the TL models in this package. All routes in `routing.json` stay `classic`.

The model feature list comes from one of two places:

| Source | What it supplies |
|---|---|
| Bundled `assets/headsetRusConfig/<name>` | `viewItems`, `productAttr`, `androidConfig.modelId`, `androidConfig.sppUUIDType` |
| `HeadsetLocalRusConfigManager` | A local `HeadsetViewItem` list for older models |

`models.json` records which source was used for each model and gives its exact `itemType` list. A product id is read from `HeadsetUtil.c` for 18 older models and from `androidConfig.modelId` for the bundled assets; 52 models have one of those. The remaining 32 have no local constant and are marked as runtime-only, read from `0x8103`.

## 3. Frames

There are two layers. The outer layer is `OPPOv1Wrapper`; the inner layer is `Packet`.

### 3.1 Outer OPPOv1 frame

| Offset | Size | Field | Meaning |
|---|---|---|---|
| 0 | 1 | SOF | `AA` |
| 1 | 1 or 2 | length | Varint, seven bits per byte, low group first. Counts every byte after the length field: control, reserved, optional frame sequence number, and the inner packet. |
| next | 1 | control | Low two bits are the fragment state: 0 single, 1 first, 2 middle, 3 last. Bit 3 and bit 2 are wrapper flags; normal settings frames leave them 0. |
| next | 1 | reserved | `00` |
| next | 0 or 1 | frame sequence | Present only when the fragment state is not single. Starts at 0 on the first fragment. |
| next | n | inner packet | The `Packet` bytes below. |

`OPPOv1Wrapper` fragments at the negotiated frame size. A single frame has no frame sequence byte. A fragmented message uses first, middle and last frames; the reassembler in `OPPOv1Wrapper.i` also accepts several frames in one socket read. There is no checksum in this wrapper.

### 3.2 Inner packet

| Offset | Size | Field | Meaning |
|---|---|---|---|
| 0 | 2 | command | Command or response id, little-endian |
| 2 | 1 | transfer id | Sequence number from `PacketFactory`, wraps at 255 |
| 3 | 2 | payload length | Little-endian |
| 5 | n | payload | Command-specific |

`Packet.a` writes the header, and `Packet(byte[])` reads it. The two-byte command field is little-endian: `0x8106` is on the wire as `06 81`, and `0x0404` as `04 04`.

A response sets bit 15 of the command (`Packet.j` and `Packet.c`). `SetCommandManager` matches a response to a pending write by the low 15 command bits plus the transfer id (`Packet.g`). Notifications alone do not complete a pending write.

### 3.3 Worked frames

| Message | Hex |
|---|---|
| Battery status, two entries | `AA 0D 00 00 06 81 01 06 00 00 02 01 64 02 5F` |
| Set noise cancellation, wire value 8 | `AA 0A 00 00 04 04 00 03 00 01 01 08` |
| Set noise mode Normal/Off, wire value 1 | `AA 0A 00 00 04 04 00 03 00 01 01 01` |
| Set one key function: play/pause | `AA 0C 00 00 01 04 00 05 00 01 01 01 01 01` |
| Set button long press 1s to play/pause | `AA 0C 00 00 01 04 00 05 00 01 01 01 04 01` |
| Set button double tap to volume up | `AA 0C 00 00 01 04 00 05 00 01 01 01 02 0B` |
| Set EQ preset 0 Balanced | `AA 08 00 00 06 04 00 01 00 00` |
| Set EQ preset 1 Bass Boost+ | `AA 08 00 00 06 04 00 01 00 01` |
| Set standby timer 30 minutes | `AA 08 00 00 0A 04 00 01 00 1E` |
| Start find earbuds | `AA 08 00 00 00 04 00 01 00 01` |
| Enable game mode | `AA 09 00 00 03 04 00 02 00 06 01` |
| Query noise cycle value 11 | `AA 0A 00 00 04 04 01 03 00 02 01 0B` |
| Enable volume enhancer | `AA 08 00 00 07 04 00 01 00 01` |
| Set spatial audio on | `AA 08 00 00 1E 04 00 01 00 01` |
| Get product id | `AA 07 00 00 03 01 00 00 00` |
| Get capabilities | `AA 07 00 00 00 01 00 00 00` |
| Get MTU, requested 512 | `AA 09 00 00 01 01 00 02 00 02 00` |
| Set protocol version 0.0.1 | `AA 0C 00 00 04 01 00 05 00 30 2E 30 2E 31` |
| Get high volume state | `AA 07 00 00 10 01 00 00 00` |
| Get ear language | `AA 07 00 00 20 01 00 00 00` |
| Get multi bass engine | `AA 07 00 00 2C 01 00 00 00` |
| Get notification capabilities | `AA 07 00 00 00 02 00 00 00` |
| Register two multi-notification events | `AA 0A 00 00 05 02 00 03 00 02 01 02` |
| Device pushes operation request action 5 | `AA 08 00 00 02 05 00 01 00 05` |

For the battery example the inner packet is `06 81 01 06 00 00 02 01 64 02 5F`: command 0x8106, transfer id 1, length 6, payload status 0, count 2, left device 1 at 100%, right device 2 at 95%. The outer length is 13 because it counts control, reserved and the eleven inner bytes.

## 4. Commands

The TL command space has two ranges. Requests and writes use the low range; responses and notifications use the high range.

### 4.1 Handshake and read commands

| Id | Name | Request payload | Reply |
|---|---|---|---|
| 0x0100 | GET_CAPABILITIES | empty | 0x8100: status, then capability bits |
| 0x0101 | GET_MTU | requested MTU, 16-bit big-endian | 0x8101: status, MTU 16-bit big-endian |
| 0x0102 | GET_VENDOR_ID | empty | 0x8102: status, vendor id 16-bit big-endian |
| 0x0103 | GET_PRODUCT_ID | empty | 0x8103: status, product id 3 bytes big-endian |
| 0x0104 | SET_PROTOCOL_VERSION | ASCII version; the app sends `0.0.1` | 0x8104: status |
| 0x0110 | GET_HIGH_VOLUME | empty | 0x8110: status, enabled |
| 0x0114 | none | none | no constant, send call or 0x8114 handler exists; `PollCommandManager.v0` has an empty default for 0x8114 |
| 0x0120 | GET_EAR_LANGUAGE | empty | 0x8120: status, language byte |
| 0x012C | GET_MULTI_BASS_ENGINE | empty | 0x812C: status, count, then type/min/max/value entries |

The same low range also carries the other reads the app polls: `0x0105` firmware, `0x0106` battery, `0x0108` key functions, `0x0109` wear, `0x010C` noise, `0x010D` switch features, `0x010F` EQ, `0x0111` standby timer, `0x0115` hearing enhancement, `0x0116` hearing detection, `0x0118` restore data, `0x011A` personalized noise result, `0x011E` ear scan, `0x011F` ear scan filter, `0x0122` all EQ, `0x0124` bass engine, `0x0128` use time and `0x0131` AI state. Their parsers are in `PollCommandManager.v0` and the matching `handle...` methods.

### 4.2 Notification registration

| Id | Name | Payload | Reply |
|---|---|---|---|
| 0x0200 | GET_NOTIFICATION_CAPABILITIES | empty | 0x8200: status, count, event ids |
| 0x0201 | REGISTER_NOTIFICATION_WITH_DATA | event id, optional data | 0x8201: status |
| 0x0202 | REGISTER_NOTIFICATION | event id | 0x8201: status |
| 0x0203 | CANCEL_NOTIFICATION | event id | 0x8203: status |
| 0x0204 | NOTIFICATION_EVENT | device push: event id, event payload | none |
| 0x0205 | REGISTER_MULTI_NOTIFICATION | count, event ids | 0x8205: status |

`NotificationCommandManager.k` dispatches event ids: 1 battery, 2 wear/status, 3 noise, 4 compactness, 5 volume, 6 multi-connect, 7 AI state, 8 hearing protection, 11 personalized noise, 14 ear scan and 15 public event.

### 4.3 Writes

| Id | Name | Payload |
|---|---|---|
| 0x0400 | SET_FIND_MODE | `enabled:u8@0` |
| 0x0401 | SET_KEY_FUNCTION | `count:u8@0`, then count entries of `device_type:u8`, `button:u8`, `key:u8`, `function:u8` |
| 0x0403 | SET_SWITCH_FEATURE | `feature_id:u8@0`, `enabled:u8@1` (0 off, 1 on) |
| 0x0404 | NOISE_CONTROL | `action:u8@0` (1 set, 2 query), `type:u8@1`, `value:u8@2` |
| 0x0406 | EQ_STATUS_AND_PRESET | enable form `enabled:u8@0`; preset form `eq_id:u8@0` |
| 0x0407 | SET_HIGH_VOLUME | `enabled:u8@0` |
| 0x040A | SET_STANDBY_TIMER | `minutes:u8@0` |
| 0x040B | SET_MULTI_CONNECT_ACTION | `count:u8@0`, six address bytes at 1, `action:u8@7` |
| 0x040E | SET_HEARING_DETECTION | `action:u8@0`, then action-specific data |
| 0x0412 | SET_PERSONALIZED_NOISE | `enabled:u8@0` (1 on, 2 off) |
| 0x0415 | SET_EAR_SCAN | `action:u8@0`, action-specific data |
| 0x0418 | SET_EQ_INFO | `action:u8@0`, `min:u8@1`, `max:u8@2`, `eq_id:u8@3`, `name_len:u8@4`, UTF-8 name, `band_count:u8`, then bands of `frequency:u16le`, `gain:i8` |
| 0x041B | SET_BASS_ENGINE | `min:u8@0`, `max:u8@1`, `current:u8@2`, optional `type:u8@3` |
| 0x041E | SET_SPATIAL_AUDIO | `enabled:u8@0` (1 on, 2 off) |
| 0x0428 | SET_AI_STATUS | `status:u8@0`, `type:u8@1` |
| 0x042C | SET_MIC_STATE | `state:u8@0` |

### 4.4 High-range statuses

| Id | Name | Payload |
|---|---|---|
| 0x8100 | CAPABILITY_STATUS | `status:u8@0`, capability bits from `1` |
| 0x8101 | MTU_STATUS | `status:u8@0`, `mtu:u16be@1` |
| 0x8102 | VENDOR_ID_STATUS | `status:u8@0`, `vendor_id:u16be@1` |
| 0x8103 | PRODUCT_ID_STATUS | `status:u8@0`, `product_id:3 bytes@1` big-endian |
| 0x8104 | PROTOCOL_VERSION_STATUS | `status:u8@0`, version text |
| 0x8105 | FIRMWARE_VERSION_STATUS | `status:u8@0`, `count:u8@1`, comma-separated `device_type,version_type,version` triples |
| 0x8106 | BATTERY_STATUS | `status:u8@0`, `count:u8@1`, then `device_type:u8`, `level:u8&0x7F`, `charging:u8&0x80` |
| 0x8108 | KEY_FUNCTION_STATUS | `status:u8@0`, `count:u8@1`, then four-byte key entries |
| 0x8109 | WEAR_STATUS | `status:u8@0`, `count:u8@1`, then `device_type:u8`, `flags:u8` |
| 0x810C | NOISE_STATUS | `status:u8@0`, `action:u8@1`, `type:u8@2`, `value:u8@3` |
| 0x810D | SWITCH_FEATURE_STATUS | `status:u8@0`, `count:u8@1`, then `feature_id:u8`, `value:u8` |
| 0x810F | EQ_STATUS | `status:u8@0`, `eq_id:u8@1` |
| 0x8110 | HIGH_VOLUME_STATUS | `status:u8@0`, `enabled:u8@1` |
| 0x8111 | STANDBY_TIMER_STATUS | `status:u8@0`, `minutes:u8@1` |
| 0x8120 | LANGUAGE_STATUS | `status:u8@0`, `language:u8@1` |
| 0x8124 | BASS_ENGINE_STATUS | `status:u8@0`, `min:u8@1`, `max:u8@2`, `current:u8@3`, optional `type:u8@4` |
| 0x812C | MULTI_BASS_STATUS | `status:u8@0`, `count:u8@1`, then type/min/max/value entries |
| 0x8200 | NOTIFICATION_CAPABILITY | `status:u8@0`, `count:u8@1`, event ids |
| 0x8205 | MULTI_NOTIFICATION_STATUS | `status:u8@0` |

Every response starts with a status byte. `CommandUtil.n(0, payload)` reads it; zero means success. `SetCommandManager.e` treats the first payload byte of a write response the same way, except the EQ response, where the first byte is the status and the second is the EQ id.

### 4.5 Device pushes in 0x05xx

| Id | Name | Payload |
|---|---|---|
| 0x0500 | ONESHOT_AUDIO_REQUEST | empty; the app replies with a timestamp |
| 0x0502 | OPERATION_REQUEST | `action:u8@0` (5 or 6); the app emits an operation event |
| 0x0503 | FEATURE_SWITCH_STATUS | count and `FeatureSwitchInfo` entries |
| 0x0504 | EQ_MODE_STATUS | `eq_id:u8@0` |
| 0x0506 | CUSTOM_EQ_STATUS | `EqInfo` entries |
| 0x0508 | BASS_ENGINE_STATUS | `BassEngineInfo` |
| 0x050E | USE_TIME_STATUS | `UseTimeInfo` entries |
| 0x0516 | ONESHOT_AUDIO_DATA | audio bytes |

`RequestCommandManager.f` dispatches 1280, 1282, 1283, 1284, 1286, 1288, 1294 and 1302 to the handlers above. `0x0502` is an operation request, not a settings write: action 5 and 6 are emitted as messages 54 and 55 in `TLHeadsetConnectionImp`.

## 5. Capability bits

`GET_CAPABILITIES` returns a bitset. `PollCommandManager.l0` walks the bits and adds every command id in `Protocol.b2[bit]` to the supported set. The table below is the full `Protocol.b2` table.

| Bit | Command ids enabled |
|---|---|
| 0 | 0x0105 |
| 1 | 0x0106 |
| 2 | 0x0107 |
| 3 | 0x0108, 0x0401 |
| 4 | 0x0109 |
| 5 | 0x0400 |
| 6 | 0x0402 |
| 7 | 0x010D, 0x0403 |
| 8 | 0x010C, 0x0404 |
| 9 | 0x0405 |
| 10 | 0x0406, 0x010F |
| 11 | 0x0110, 0x0407 |
| 12 | 0x0408 |
| 13 | 0x0409 |
| 14 | 0x040A, 0x0111 |
| 15 | 0x040E, 0x040D, 0x0115, 0x0116 |
| 16 | 0x0205 |
| 17 | 0x0F00 |
| 18 | 0x0118, 0x0411 |
| 19 | 0x011A, 0x0412 |
| 20 | 0x0112, 0x040B |
| 21 | 0x011E, 0x011F, 0x0415 |
| 22 | 0x0120 |
| 23 | 0x0122, 0x0418 |
| 24 | 0x0124, 0x041B |
| 25 | 0x041E |
| 26 | 0x0128, 0x050E |
| 27 | 0x012C |
| 28 | 0x0131, 0x0428 |
| 29 | 0x042C |

## 6. Feature switches

`SET_SWITCH_FEATURE` is the generic boolean command. The feature ids used by the settings dispatcher in `TLHeadsetConnectionImp.t4` are:

| Feature id | App setting | App label |
|---|---|---|
| 4 | auto play/pause | Auto play/pause |
| 5 | power saving | Power saving mode |
| 6 | game mode | Game mode |
| 7 | stereo mode | Stereo mode |
| 8 | auto answer | Auto answer |
| 9 | enhance voices | Enhance voices |
| 11 | personalized hearing | Personalized hearing |
| 12 | personalized noise cancellation | Personalized noise cancellation |
| 17 | dual-device connection | Dual-device connection |
| 24 | sound quality | Sound quality |
| 26 | smart de-wind | Smart de-wind technology |
| 27 | 3D sound effect | 3D sound effect |
| 29 | dynamic low sound | Bass Boost+ |
| 38 | find phone | Find my phone |
| 54 | virtual bass | Bass Boost+ |

Feature 5, not 23, is power saving. Feature 12 is personalized noise cancellation, not enhance voices; `K6` carries a copy-pasted log string, but the setting type is 29 and `ItemFactory.f0` labels it `headset_personalization_noise`. Feature 9 is enhance voices (`ItemFactory.C`). Feature 38 is the find-phone switch (`HeadsetFindPhoneSettingsActivity`). Feature 54 is virtual bass (`ItemFactory.q0`).

## 7. Noise control values

`NOISE_CONTROL` writes three bytes. `TLHeadsetConnectionImp.H6` maps the app setting values to the wire value, and `SdkProtocol.NOISE_REDUCTION_VALUE` names the wire bits.

| Wire value | Meaning | App setting value that writes it |
|---|---|---|
| 0x01 | Normal/Off | 2 |
| 0x02 | Transparency | 4 |
| 0x04 | Mild | 8 |
| 0x08 | Noise cancellation/Deep | 1 |
| 0x10 | Moderate/Medium | 16 |
| 0x20 | Max/Smart | 32 |

`NoiseReductionInfo` parses a notification as action, type, value. `TLHeadsetConnectionImp` maps the wire value back to the app setting values 2, 4, 8, 1, 16 and 32. The app's own labels are `voca_main_voice_reduction_default` (Normal), `headset_voice_reduction_transparent` (Transparency), `headset_noise_reduction_mode_light` (Mild), `headset_noise_reduction_mode_medium` (Moderate), `headset_noise_reduction_mode_deep` (Max) and `headset_noise_reduction_mode_smart` (Smart). The visible subset and order still come from the RUS asset.

The same command carries the noise-cycle query and set form: action 2, type 1 or 2, and a cycle value. `TLHeadsetConnectionImp.I6` maps app values 7, 6, 5 and 3 to cycle values 11, 3, 10 and 9. `p6` maps them back. The cycle values are masks, not modes:

| Cycle value | Modes in the cycle |
|---|---|
| 3 | Normal + Transparency |
| 9 | Normal + Noise cancellation |
| 10 | Transparency + Noise cancellation |
| 11 | Normal + Transparency + Noise cancellation |

## 8. Button functions

`SET_KEY_FUNCTION` sends one or more four-byte entries. `KeyFunctionInfo` stores `device_type`, `button`, `key` and `function`. `ParamsConverter.r` builds the entries from the app's setting types:

| App setting type | Device type | Button | Keys |
|---|---|---|---|
| 4 (ANC button) | 1 | 4 | 1 single, 2 double, 3 triple, 4 hold |
| 5 (left earbud) | 1 | 1 | 1 single, 2 double, 3 triple, 4 hold, 6 long 3s |
| 6 (left earbud, long-press set) | 1 | 1 | 2 double, 3 triple, 4 hold, 5 long 2s |
| 7 (right earbud) | 2 | 1 | 2 double, 3 triple, 4 hold |
| 8 (both earbuds) | 4 | 1 | 4 hold |

The function value comes from `ItemFactory.f` and `ParamsConverter.A`:

| Function | App label |
|---|---|
| 1 | Play/Pause |
| 2 | Next track |
| 3 | Previous track |
| 4 | Voice assistant |
| 5 | Noise control |
| 6 | Switch device |
| 7 | Game mode |
| 8 | Volume up |
| 9 | Volume down |
| 11 | Volume up (alternate value) |
| 12 | Volume down (alternate value) |
| 13 | Switch device (alternate value) |
| 17 | Game mode (alternate value) |
| 26 | AI translate conversation |
| 27 | AI translate live |
| 31 | AI assistant |

The per-model menu is not universal. `models.json` stores each model's `button_menus` when a bundled asset exposes `GROUP_KEY_*` groups, and its `button_actions` union when the local view list is the source. The gesture slots are single tap, double tap, triple tap, hold 1s, hold 2s and hold 3s, mapped to key values 1 to 6.

## 9. Equalizer

The preset command is `0x0406`. `TLHeadsetConnectionImp.M6` maps app setting values to EQ ids: 1 to 1, 2 to 0, 4 to 2 and 8 to 3. `ItemFactory.m0` gives the labels:

| EQ id | App label |
|---|---|
| 0 | Balanced |
| 1 | Bass Boost+ |
| 2 | Bright |
| 3 | Clear Bass |

Custom EQ uses `0x0418`: the payload carries the action, min and max gain, EQ id, UTF-8 name and a list of frequency/gain bands. `CustomEqInfoKt` fixes the default to six bands at 62, 250, 1000, 4000, 8000 and 16000 Hz with -6 to +6 dB. Two bundled assets override the bands to 100, 170, 400, 4300, 9500 and 12000 Hz. `CustomEqActivity` reads the available custom EQ list from the device with `0x8122`.

The preset list is model-dependent. Only the assets that expose `GROUP_SOUND_EFFECT_MODE` or `GROUP_SOUND_EFFECT_MODE_GRID` name a local preset subset; the others open the device's EQ list. `models.json` records the `itemType` list that each model's asset actually contains, so an integrator can see whether the model offers `ITEM_SOUND_EFFECT_CONFIG`, `ITEM_CUSTOM_EQ`, `GROUP_SOUND_EFFECT_MODE` or the four-preset grid.

## 10. Spatial audio

`SET_SPATIAL_AUDIO` (`0x041E`) is an on/off switch, not a fixed/head-tracked enum. `SpatialAudioOpHeadset.i` sets the settings value to 1 for on and 2 for off, then `TLHeadsetConnectionImp.t4` sends it through `SetCommandManager.x`. The screen label is `headset_3d_sound` (3D sound effect).

`TYPE_FIX` and `TYPE_HEAD_TRACKING` belong to `SpatialAudioOpPhone`, which drives the phone's `Spatializer`; those strings are not written to the earbuds. The headset command has only 1 and 2.

## 11. Product ids and per-model features

`models.json` now carries four fields that matter to an integrator:

| Field | Meaning |
|---|---|
| `product_ids` | The product id values found for the model |
| `product_id_source` | `HeadsetUtil.c`, `RUS androidConfig.modelId`, both, or runtime-only |
| `features` | The exact `itemType` values the model's view list exposes |
| `config_source` | `bundled RUS asset` or `local HeadsetLocalRusConfigManager` |

The product ids found in `HeadsetUtil.c` include `3D59CF` (Buds Air), `F85450` (Buds Air Neo), `E3009F` (Buds Wireless Pro), `060412` (Buds Q), `8CD10F` (Buds Air Pro), `BA5D56` (Buds Air 2), `1B5374` (Buds Air 2 Neo), `C1E2B1` (Buds Wireless 2), `C70A6D` (Buds Wireless 2 Neo), `693878` (Buds Q2), `49074B` (Cobble Speaker), `C70A75` (Pocket Speaker), `A5FD66` (Brick Speaker), `060812` (Buds Air 3), `060C12` (Buds Q2s), `061412` (Buds T100), `061812` (Buds Air 3 Neo), `050412` (Buds Wireless 2S) and `061012` (Buds Q3 and KFC). The bundled assets supply the newer ids, for example `061C12` for Buds Air 5 Pro and `065052` for Buds T02.

The 32 models without a local id are the ones whose name is not in `HeadsetUtil.c` and whose asset has no `androidConfig.modelId`; they are marked runtime-only and should be identified with `0x8103` after connection.

## 12. Exclusions

This package does not describe firmware update, factory reset, reboot, unpair or erase traffic. The app has upgrade and restore paths, but they are outside this research and are listed as never-send in `OPEN.md`.

The WM family (SimpleSpp) and the LD family (Airoha RACE) are routed in `models.json` and `routing.json` but are not documented here. `OPEN.md` records the exact classes checked for each and the blocker. Their commands are different from the TL family and need their own research.
