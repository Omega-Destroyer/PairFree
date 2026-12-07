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
| Main classes | `com.realme.iot.headset.tl.protocol.packet.Packet`, `PacketFactory`, `Protocol`; `com.realme.iot.headset.tl.internal.message.wrapper.OPPOv1Wrapper`; `com.realme.iot.headset.tl.protocol.commands.SetCommandManager`, `PollCommandManager`, `RequestCommandManager`, `CommandUtil` |
| Model table | `com.realme.iot.common.utils.HeadsetUtil`; routing in `com.realme.iot.common.IotVendorManager` |

The model names in `HeadsetUtil` are encrypted with a two-pass XOR and Base64 routine in `com.realme.iot.common.security.ConstantEncrypt`. The names were decrypted locally for this package; the key and the decrypted file stay out of the submission.

## 2. Transport and opening

The primary transport is Classic Bluetooth RFCOMM. `BRClientDevice.f0` chooses the service UUID from the server-side RUS configuration:

| Condition | UUID |
|---|---|
| No RUS config, or `sppUUIDType` is not `TYPE_DEFAULT` | `0000079A-D102-11E1-9B23-00025B00A5A5` |
| `sppUUIDType` is `TYPE_DEFAULT` | `00001101-0000-1000-8000-00805F9B34FB` |

The same module also contains a BLE path (`GattConnection`, `BLEDeviceInteractionImpl`) whose data channel uses the Heart Rate service `0000180D-0000-1000-8000-00805F9B34FB` and measurement characteristic `00002A37-0000-1000-8000-00805F9B34FB`. This package does not cover that path; the current models in `models.json` are routed as `classic`.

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
| Set noise cancellation | `AA 0A 00 00 04 04 00 03 00 01 01 01` |
| Set one key function: play/pause | `AA 0C 00 00 01 04 00 05 00 01 01 01 01 01` |
| Set EQ preset 1 | `AA 08 00 00 06 04 00 01 00 01` |
| Set standby timer 30 minutes | `AA 08 00 00 0A 04 00 01 00 1E` |
| Start find earbuds | `AA 08 00 00 00 04 00 01 00 01` |
| Enable game mode | `AA 09 00 00 03 04 00 02 00 06 01` |
| Query noise cycle value 11 | `AA 0A 00 00 04 04 01 03 00 02 01 0B` |
| Enable volume enhancer | `AA 08 00 00 07 04 00 01 00 01` |

For the battery example the inner packet is `06 81 01 06 00 00 02 01 64 02 5F`: command 0x8106, transfer id 1, length 6, payload status 0, count 2, left device 1 at 100%, right device 2 at 95%. The outer length is 13 because it counts control, reserved and the eleven inner bytes.

## 4. Commands

The TL command space has two ranges. Requests and writes use the low range; responses and notifications use the high range.

| Id | Name | Direction | Payload |
|---|---|---|---|
| 0x0400 | SET_FIND_MODE | write | `enabled:u8@0` |
| 0x0401 | SET_KEY_FUNCTION | write | `count:u8@0`, then count entries of `device_type:u8`, `button:u8`, `key:u8`, `function:u8` |
| 0x0403 | SET_SWITCH_FEATURE | write | `feature_id:u8@0`, `enabled:u8@1` |
| 0x0404 | NOISE_CONTROL | write | `action:u8@0` (1 set, 2 query), `type:u8@1`, `value:u8@2` |
| 0x0406 | EQ_STATUS_AND_PRESET | write | `enabled:u8@0` or `eq_id:u8@0` |
| 0x0407 | SET_HIGH_VOLUME | write | `enabled:u8@0` |
| 0x040A | SET_STANDBY_TIMER | write | `minutes:u8@0` |
| 0x040B | SET_MULTI_CONNECT_ACTION | write | `count:u8@0`, six address bytes at 1, `action:u8@7` |
| 0x040E | SET_HEARING_DETECTION | write | `action:u8@0`, then action-specific data |
| 0x0412 | SET_PERSONALIZED_NOISE | write | `enabled:u8@0` |
| 0x0415 | SET_EAR_SCAN | write | `action:u8@0`, action-specific data |
| 0x0418 | SET_EQ_INFO | write | `action:u8@0`, `min:u8@1`, `max:u8@2`, `eq_id:u8@3`, `name_len:u8@4`, UTF-8 name, `band_count:u8`, then bands of `frequency:u16le`, `gain:i8` |
| 0x041B | SET_BASS_ENGINE | write | `min:u8@0`, `max:u8@1`, `current:u8@2`, optional `type:u8@3` |
| 0x041E | SET_SPATIAL_AUDIO | write | `type:u8@0` |
| 0x0428 | SET_AI_STATUS | write | `status:u8@0`, `type:u8@1` |
| 0x042C | SET_MIC_STATE | write | `state:u8@0` |
| 0x8105 | FIRMWARE_VERSION_STATUS | notification | `status:u8@0`, `count:u8@1`, comma-separated `device_type,version_type,version` triples |
| 0x8106 | BATTERY_STATUS | notification | `status:u8@0`, `count:u8@1`, then `device_type:u8`, `level:u8&0x7F`, `charging:u8&0x80` |
| 0x8108 | KEY_FUNCTION_STATUS | notification | `status:u8@0`, `count:u8@1`, then four-byte key entries |
| 0x8109 | WEAR_STATUS | notification | `status:u8@0`, `count:u8@1`, then `device_type:u8`, `flags:u8` |
| 0x810C | NOISE_STATUS | notification | `status:u8@0`, `action:u8@1`, `type:u8@2`, `value:u8@3` |
| 0x810D | SWITCH_FEATURE_STATUS | notification | `status:u8@0`, `count:u8@1`, then `feature_id:u8`, `value:u8` |
| 0x810F | EQ_STATUS | notification | `status:u8@0`, `eq_id:u8@1` |
| 0x8110 | HIGH_VOLUME_STATUS | notification | `status:u8@0`, `enabled:u8@1` |
| 0x8111 | STANDBY_TIMER_STATUS | notification | `status:u8@0`, `minutes:u8@1` |
| 0x8124 | BASS_ENGINE_STATUS | notification | `status:u8@0`, `min:u8@1`, `max:u8@2`, `current:u8@3`, optional `type:u8@4` |

Every response starts with a status byte. `CommandUtil.n(0, payload)` reads it; zero means success. `SetCommandManager.e` treats the first payload byte of a write response the same way, except the EQ response, where the first byte is the status and the second is the EQ id.

## 5. Feature switches

`SET_SWITCH_FEATURE` is the generic boolean command. The feature ids used by the settings dispatcher in `TLHeadsetConnectionImp.t4` are:

| Feature id | App setting | App label |
|---|---|---|
| 4 | auto play/pause | Auto play/pause |
| 5 | power saving | Power saving mode |
| 6 | game mode | Game mode |
| 7 | stereo mode | Stereo mode |
| 9 | enhance voices | Enhance voices |
| 12 | personalized hearing / enhance voices | Enhance voices |
| 17 | dual-device connection | Dual-device connection |
| 24 | sound quality | Sound quality |
| 26 | smart de-wind | Smart de-wind technology |
| 29 | dynamic low sound | Bass Boost+ |
| 38 | additional switch | no label in the local strings |
| 54 | additional switch | no label in the local strings |

Feature 38 and feature 54 are implemented by the app but their labels come from the server RUS configuration, so this package does not name them.

## 6. Noise control values

`SET_NOISE_CONTROL` writes three bytes. `TLHeadsetConnectionImp.H6` maps the app setting values to the wire value:

| App setting value | Wire value |
|---|---|
| 1 | 8 |
| 2 | 1 |
| 4 | 2 |
| 8 | 4 |
| 16 | 16 |
| 32 | 32 |

`NoiseReductionInfo` parses a notification as action, type, value. `TLHeadsetConnectionImp` maps the wire value back to the app setting values 2, 4, 8, 1, 16 and 32. The app's default labels for these slots are Noise cancellation, Normal and Transparency, with Mild, Moderate and Max for models that expose levels. The exact subset and the order of the slots come from the server RUS configuration (`optionalValueId` and `radioTitleRes`), not from a local table.

The same command carries the noise-cycle query and set form: action 2, type 1 or 2, and a cycle value. `TLHeadsetConnectionImp.I6` maps app values 7, 6, 5 and 3 to cycle values 11, 3, 10 and 9. `p6` maps them back.

## 7. Button functions

`SET_KEY_FUNCTION` sends one or more four-byte entries. `KeyFunctionInfo` stores `device_type`, `button`, `key` and `function`. `ParamsConverter.r` builds the entries from the app's setting types:

| App setting type | Device type | Button | Keys |
|---|---|---|---|
| 4 (ANC button) | 1 | 4 | 1 single, 2 double, 3 triple, 4 hold |
| 5 (multi-function) | 1 | 1 | 1 single, 2 double, 3 triple, 4 hold, 6 additional |
| 6 (left earbud) | 1 | 1 | 2 double, 3 triple, 4 hold, 5 additional |
| 7 (right earbud) | 2 | 1 | 2 double, 3 triple, 4 hold |
| 8 (both earbuds) | 4 | 1 | 4 hold |

The function value comes from `ItemFactory.f` and `ParamsConverter.A`:

| Function | App label |
|---|---|
| 1 | Play/Pause |
| 2 | Next track |
| 3 | Previous track |
| 4 | Voice Assistant |
| 5 | Switch noise control modes |
| 6 | Switch devices |
| 7 | Game mode |
| 8 | Volume up |
| 9 | Volume down |
| 26 | AI translate conversation |
| 27 | AI translate live |
| 31 | AI assist |

## 8. Equalizer

The preset command is `0x0406`. `TLHeadsetConnectionImp.M6` maps app setting values to EQ ids: 1 to 1, 2 to 0, 4 to 2 and 8 to 3. The local sound-effect labels are Balanced, Bass Boost+, Bright and Dynamic. The app also supports custom EQ through `0x0418`: the payload carries the action, min and max gain, EQ id, UTF-8 name and a list of frequency/gain bands. `EqInfo.getSetCommandByteLength` fixes the variable-length layout; `CommandUtil.b` parses the reply.

The preset names and the number of bands are server data. `CustomEqActivity` reads the available custom EQ list from the device with `0x8122` and the app's server configuration; this package records the command layout but not a fixed preset table.

## 9. Exclusions

This package does not describe firmware update, factory reset, reboot, unpair or erase traffic. The app has upgrade and restore paths, but they are outside this research and are listed as never-send in `OPEN.md`.

The WM family (SimpleSpp) and the LD family (Airoha RACE) are routed in `models.json` and `routing.json` but are not documented here. Their commands are different from the TL family and need their own research.
