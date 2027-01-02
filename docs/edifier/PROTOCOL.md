# Edifier protocol notes

Built from Edifier Connect (EC) 8.5.8, `com.edifier.edifierconnect`, decompiled with jadx outside the repo
(`E:\Builds\research\edifier-2026-12-25`; the APK is Qihoo 360 "Jiagu"-packed by its file name, but jadx reads
every `com.edifier.*` class without further unpacking). There is no research pull request for this brand; the
owner supplied the APK directly. Not tried on any device.

## 1. Transport

Most models PairFree lists connect over one fixed classic-Bluetooth RFCOMM service,
`edf00000-edfe-dfed-fedf-edfedfedfedf` (`SPPManager.kt`'s `sppUUID`). **This is not every model**: a cross-check of
`devices_full.json` (the app's own decrypted `assets/products_release.json`, 231 published entries) against
`data/edifier/commands.json`'s `models` table found 38 with an empty `sppUuid` in the app's own catalogue. 35 of
them (`BLE GATT` in the table; for example W820NB, Lolli Pods Pro, TWS NB2 Pro, the W200BT/W280/W300/W380 neckband
family) have only a per-model BLE GATT service (`serviceUuid`/`readUuid`/`writeUuid`, built as
`"4809" + <model's 16-bit search code> + "01-1a48-11e9-ab14-d663bd873d93"` for the service and fixed
`48090001-.../48090002-...` for read/write on most, a per-model pair on a few). **Built**: each model's three UUIDs
are now stored under a `ble` key in its `data/edifier/commands.json` entry (so the generated `EdifierModel` carries
`bleService`/`bleNotify`/`bleWrite`), and `Edifier.kt`'s `open` override opens a `GattSpec`/`GattUuids` session over
them (the same pattern as `Philips.kt`'s BLE-only models) instead of falling through to classic RFCOMM; the frame
bytes `EdifierSession` already builds (the same v2 or v1 frame, chosen the same way) carry over unchanged, confirmed
by reading `BLEManager.java` (a plain `BluetoothGattCharacteristic` read/write/notify pair, no protocol-encoding
logic of its own) and by cross-checking each of the 35 models' `protocolVersion`/`encryptionMethod` against the
already-built `EdifierDevices.V1`/`ENCRYPTED` tables (every one agreeing). The command channel's MTU is not
documented by the app (only its OTA path names one, `BLEManager.java`'s `otaMTU = 500`); PairFree asks for 247, the
usual BLE 4.2 Data Length Extension ceiling and comfortably over every frame this brand's session sends. 3 more
models (`Unknown (no Bluetooth UUIDs in the app catalogue)`: H180 Plus (Type C), H230P Type-C, H1000 光年) have no
Bluetooth UUID of any kind in the catalogue, only their Type-C name, and stay out of scope.

## 2. Frame format

Two versions exist, chosen per model by the app before it ever talks to the earbuds (`CommandManager.bleVersion`,
`CommandBean.kt`, `CommandFrameUtil.kt`):

**Version 2** (the default; 210 of PairFree's 231 listed models):

| Bytes | Meaning |
| --- | --- |
| 0 | Header: `0xAA` sent by the app; the earbuds answer with `0xBB` or `0xCC` |
| 1 | App code: `0xEC` (236) for every command PairFree sends; `0xED` (237) exists for a further command set this build never sends |
| 2 | Command index (0-255) |
| 3-4 | Payload length, big-endian |
| 5 to 5+length-1 | Payload, XOR `0xA5` on every byte when the model's `EncryptionCode` is `Encryption10` (`CommandManager.encryptPayload`/`decryptPayload`: this is obfuscation, not a key, and both directions use the same XOR) |
| last | Checksum: the sum of every earlier byte in the frame, truncated to one byte (`CommandManager.addCRC`) |

Checked: the table above and the `0xED` app code were read directly out of `CommandBean.java`'s two frame
constructors and `CommandIndex.java`'s `ED`-prefixed constants; PairFree only ever builds `0xEC` frames, so the
`0xED` command set stays undescribed on purpose rather than guessed.

**Version 1** (21 of the 231 models, `EdifierDevices.V1` in `EdifierDevices.kt`): `[0xAA, length=payload.size+1,
commandIndex, ...payload, checksumHi, checksumLo]` — no app-code byte at all, and never encrypted even for a model
`EdifierDevices.ENCRYPTED` also lists (the two sets are disjoint in PairFree's data, and `CommandBean`'s sending
constructor never calls `decryptPayload` on the `bleVersion<=1` branch). The 2-byte big-endian checksum is
`(V1_CRC_BASE + sum of every earlier byte) and 0xFFFF`. **Built** (`EdifierSession`'s `isV1` constructor flag,
wired from `EdifierDevices.isV1` in `brands/Edifier.kt`; `data/completeness.json` `edifier-v1-frame`). Checked:
`CommandBean.java`'s two constructors (the receiving one, the sending one at lines 211-245) and
`CommandManager.addCRC`/`checkCRC`/`checkDataLength` (`CommandManager.java` lines 1009-1019, 1445-1472, 1542-1558)
were read for the exact byte layout both ways; the checksum base, left unresolved in an earlier pass, is resolved
by reading raw smali rather than jadx's reconstruction (jadx's `CommandManager.java` renders the field correctly as
`private final int BleV1CRCCode = AudiophileProtocolBridge.V1_CRC_BASE`, but `AudiophileProtocolBridge.java`'s own
decompiled source loses the field's value): `AudiophileProtocolBridge.smali` (from `apktool d` on the reference
APK, not jadx) has `.field public static final V1_CRC_BASE:I = 0x2019` directly, i.e. 8217.

Encrypted models (`EdifierDevices.ENCRYPTED`, 75 of the 231): 'encrypted' means every payload byte is XOR 0xA5
before it is sent and after it is received, nothing more (`CommandManager.encryptPayload`/`decryptPayload`,
`CommandManager.java` lines 1560-1586). `EdifierSession` applies it on both directions when the model's
`EdifierDevices.isEncrypted` flag is set.

## 3. Command numbers

Every command index PairFree can send is in `data/edifier/commands.json`, each with its own `source: vendor_app`
(`docs/ADDING_A_VENDOR.md`, provenance). The full set the app itself defines (`CommandIndex.java` in both
`lib_edifier_device` and `product_connect`) has around 230 resolved entries across the EC and ED code families;
PairFree implements the 40 below (`data/edifier/commands.json`) and documents the rest as not built, in section 5. Checked: both copies of
`CommandIndex.java` were read and cross-referenced by a script outside the repo
(`E:\Builds\research\edifier-2026-12-25\decrypt\build_commands.py`), resolving 229 of 237 named constants to
concrete numbers with no collisions. The remaining eight (`AppInfoActiveQuery`, `DeviceDataReport`,
`NearbyWifiQuery`, `WifiProvisioning`, `AirPlayNameQuery`, `AirPlayNameSet`, `TwsSeriesSet`, `HostDataInteraction`)
were flagged `"unresolved"` by that script because jadx rendered their numeric literal through an unrelated named
constant from another class in the dex constant pool (for example `EMachine.EM_SE_C17`, `Opcodes.LCMP`,
`WeiXinApiManager.THUMB_SIZE`, `HebrewProber.NORMAL_KAF`, which happen to share the same literal integer value):
**resolved**, by reading `CommandIndex.smali` directly (`apktool d`, not jadx) for the real `sput`/`add-int`
instructions against `CommandAppCode.EC_CODE.commandOffset` (0, confirmed in `CommandAppCode.smali`'s `<clinit>`):
`AppInfoActiveQuery` = 139, `DeviceDataReport` = 140, `NearbyWifiQuery` = 148, `WifiProvisioning` = 149,
`AirPlayNameQuery` = 150, `AirPlayNameSet` = 151, `TwsSeriesSet` = 182, `HostDataInteraction` = 235. None of the
eight are sent by PairFree; resolving them settles `data/completeness.json` `edifier-unresolved-command-ids` by
documenting the real numbers here, cross-checked against neighbouring already-built values in the same smali region
(`EqQuery`=213, `BassVolumeQuery`=190, `MicrophoneSwitchQuery`=179, all matching this doc's section 4).

## 4. What PairFree reads and writes

- **Battery** (`CommandParserHelper.java`): a true wireless pair is read over `device_state_query` (242,
  `CommandParserHelper.parseTWSBattery`, lines 9618-9678): payload byte 0 is a peer code (1 left only, 2 right
  only, 3 both, 4 a single non-TWS device, 5 a speaker, 8/9 one earbud doubled); bytes 1 and 2 are the left and
  right percentages, byte 3 the case. PairFree only publishes left/right for the clear single-or-both codes (1, 2,
  3); 4, 5, 8 and 9 are rarer shapes this reading did not confirm, so they are left alone rather than guessed
  (`EdifierSession.readTwsBattery`). A single speaker, headphone or neckband is read over `battery_query` (208,
  `CommandParserHelper.parseBattery`, lines 9610-9616): one percentage byte. Checked: `WidgetRepository.java`
  (lines 460-500) was read to confirm `parseTWSBattery` is the generic path the app itself falls back to for
  `device_state_query`, behind two more specific, narrower parsers that were not needed here.
- **Bluetooth name and address**: `bluetooth_name_query`/`_set` (201/202, `BleNameRectifyUtil.parseName`: UTF-8
  text, with the app's own filter for malformed bytes that PairFree's plain UTF-8 decode approximates) and
  `bluetooth_address_query` (200, six raw bytes, shown as a colon-separated hex address). Checked:
  `BleNameRectifyUtil.java` (the `lib_base` copy, all 94 lines) was read in full for the filter PairFree's decode
  approximates.
- **Voice prompts, LHDC, wind noise reduction, powering off with no audio, the status light**: simple one-byte
  toggles (`voice_control` 3/4, `lhdc_state` 55/56, `wind_noise_reduction` 92/93,
  `no_audio_source_auto_power_off` 215/214, `smart_light_state` 132/133 with a leading light-index byte PairFree
  always sends as 0). Their read answers in the same one-byte shape as their own write
  (`CommandManager.getWindNoise`/`setWindNoise` and the equivalents, `CommandManager.java`); PairFree's read
  bounds every value to 0 or 1 before showing it, the same defensive check Baseus's session uses for its own
  simple switches. Checked: each getter/setter pair named above was read directly in `CommandManager.java` for
  its exact byte layout.
- **LDAC, hearing protection, play/pause on wear, two-device connection**: the same one-byte toggle shape, shown
  through the shared `Command` enum (`Command.LDAC`, `Command.HEARING_PROTECTION`, `Command.IN_EAR_DETECTION`,
  `Command.MULTIPOINT`) rather than a brand row, since PairFree already has a shared screen for each. Checked:
  `CommandManager.getLDAC`/`setLDAC`, `queryHearingProtection`/`setHearingProtection`,
  `getWearDetection`/`setWearDetection` and `getDoubleDevice`/`setDoubleDevice` were each read for their byte
  layout before being mapped to the shared enum.
- **The auto power-off timer, and choosing a new value**: `auto_power_off_query`/`_set` (211/209, a big-endian
  minute count, `CommandManager.getTimedShutdown`/`setTimedShutdown`) is read, can be turned off
  (`auto_power_off_cancel`, 210, `CommandManager.closeTimedShutdown`), and can now be set to a new value from the
  model's own menu (`data/completeness.json` `edifier-auto-power-off-choices`, **built**). The app's menu is not
  one fixed list: `TimedShutdownAc`'s screen asks `CommandParserHelper.getTimedShutdownOptions(index, value)`
  (`lib_base/handler/CommandParserHelper.java` lines 1585-1650) for one of three fixed minute lists, keyed by
  `index` = `device_function_query`'s reply byte 9 (`D8Bean.b9TimeOff`, or the typed API's
  `DeviceFunctionQueryResponse.timerShutdownGroupIndex`; `CommandManager.getHeadsetStateSafe`/`PayloadHandler.java`
  line 590 confirm the app reads this report on connect, logged `"收到设备能力回包 command=0xD8"`): group 1 (the
  app's own default while this report has not answered) offers off/10/20/30/60/90 minutes, group 2 offers
  off/5/15/30/60/180, group 3 offers off/10/20/30/60/120/180. `EdifierSession` reads `device_function_query` (216)
  for byte 9 alone (the other ~30 capability bytes `D8Bean.java` describes stay unopened) and offers a
  `Setting.Choice` of the matching menu once it answers; `getTimedShutdown`/`setTimedShutdown`/`closeTimedShutdown`
  were read in full for the byte layout already built, and `CommandParserHelper.getTimedShutdownOptions` in full
  for all three menus (no further `else if (index == 4)` branch exists in that method).
- **The microphone switch and mic sensitivity** (`data/completeness.json` `edifier-microphone`, **built**):
  `microphone_switch_query`/`_set` (179/180, EC app code, a plain one-byte toggle,
  `lib_edifier_device`'s `MicrophoneSwitchQueryResponse`/`MicrophoneSwitchSetRequest`) is distinct from
  `product_connect`'s `queryMic`/`setMicData` (ED 237, a DJ/karaoke multi-field command with mic volume, bass,
  treble, echo and more, not a simple switch; the doc previously conflated the two). `mic_sensitivity_query`/`_set`
  (4/5) is ED app code, not EC's `voice_control` 3/4 that share the same raw numbers: `CommandIndex.smali` resolves
  `MicSensitivityQuery`/`Set` from `CommandAppCode.ED_CODE.commandOffset` (256) + 4/5, so the wire index under
  app code 0xED is 4/5, never colliding with EC's `voice_control`. Write payload `[0, state]`, read payload's byte
  1 is the state (`CommandParseManager.java` line 2538, `MicSensitivityStateType.Normal(0)`/`Enhanced(1)`); shown
  as a toggle (Enhanced on). Checked: `CommandIndex.smali`'s offsets, `CommandPayloadManager.java` lines 806-810
  and `CommandParseManager.java` lines 2536-2539 for the exact byte shapes of both.
- **Bass volume** (`data/completeness.json` `edifier-bass-volume`, **built**): `bass_volume_query`/`_set`
  (190/191). `BassVolumeSetRequest`'s builder range-checks `-6 <= gainDb < 7` and writes one byte `gainDb+6`;
  `BassVolumeQueryResponse` reads two bytes, byte 0 a group index (ignored, presumably 0 for an ungrouped pair),
  byte 1 `gainDb+6`. Shown as a -6..6 dB level. Checked: the bean classes and
  `CommandPayloadManager.java`/`CommandParseManager.java`'s builder/parser lines for both (around 1191-1347 and
  3769) were read for the exact range and byte shape.
- **Meeting recording** (`data/completeness.json` `edifier-meeting-recording`, **built**):
  `meeting_recording_control` (117) is write-only, one byte (`MeetingRecordingControlRequest.isEnabled`; no query
  exists anywhere in the app's typed API), so PairFree offers it as two unconditional actions, start and stop,
  the same shape as `disconnect`/`power_off`. Checked: `MeetingRecordingControlRequest.java` and
  `CommandPayloadManager.java`'s builder (around line 1444) confirm the one-byte write-only shape with no
  backing read.
- **Powering off and disconnecting**: `power_off` (206, `CommandManager.setShutDown`) and `disconnect` (205,
  `CommandManager.setBluetoothDisconnect`) are offered as confirm-gated actions
  (`data/edifier/rows.json`'s `confirm.actions`), as the hard rules allow for actions this benign.
- **Factory reset**: `factory_reset` (7, `CommandManager.resetDeviceCommand`) is read into
  `EdifierSession`'s never-send check (`EdifierCommands.FACTORY_RESET`) so it can never be sent, but PairFree does
  not offer it: no brand but SoundPEATS has a factory-reset screen (`CLAUDE.md`, Android notes), and this
  integration does not add one.
- **Noise control** (`data/completeness.json` `edifier-anc-modes`, **built**): `anc_query`/`anc_set` (204/193)
  write and read `[groupIndex, index, db?]`. `groupIndex` is `DeviceFunctionQueryResponse.ncGroupIndex`
  (`device_function_query`'s byte 0, bits 0-3, cached from `EdifierSession.readDeviceFunction`); `index` is this
  model's own per-`groupIndex` menu, read in full from `ProtocolConfigurations.getANC(groupIndex)` (54 cases,
  `EdifierModeTables.ANC_MODES`) and confirmed against `HomeAncModeDialog.java`, which sources `groupIndex` for a
  write the same way (`d8.getNcGroupIndex()`). The optional `db` byte, a per-mode continuous gain on some models
  (`AdjustableGain01`..`0B` beans), is not sent; PairFree only switches the discrete mode. Checked:
  `ProtocolConfigurations.getANC`, lines 298-408 (every case transcribed), `CommandPayloadManager.getANC`, lines
  2634-2659 (the write shape), and `CommandParseManager`'s `anc_query`/`anc_set` branch, around line 1293-1318 (the
  read shape, and that `groupIndex` is also echoed in the reply's own byte 0).
- **The equalizer's named presets** (`data/completeness.json` `edifier-eq`, **built**): `eq_query`/`eq_set`
  (213/196) write `[presetIndex]` and read the same byte. `groupIndex` comes from the cached
  `device_function_query` reply's byte 13 (`DeviceFunctionQueryResponse.eqGroupIndex`), not the `eq_query` payload
  itself (`CommandParseManager`'s own read matches: `EDFDeviceSDK.getInstance().getCommand().getD8()`); `presetIndex`
  is this model's own per-`groupIndex` menu, read in full from `ProtocolConfigurations.getEQ(groupIndex)` (98
  cases, case 47 returning null, `EdifierModeTables.EQ_MODES`). The separate per-band calibration bytes
  (`EqCalibrationNormal`/`MR5`/`Game`, payload byte 1 onward when present) and the `custom_eq` family (67-71) are
  not sent. Checked: `ProtocolConfigurations.getEQ`, lines 411-610 (every case transcribed), and
  `CommandPayloadManager.getEQ`/`CommandParseManager`'s `eq_query` branch, around lines 2283-2312 and 1343-1377.
- **Power-on volume memory** (`data/completeness.json` `edifier-power-on-volume`, **built**; corrects the earlier
  finding below in section 5 of an unreadable jadx decompile): `power_on_volume_memory_query`/`_set` (27/28) write
  and read `[groupIndex, isSame?1:0]`. Reading `CommandPayloadManager.getPowerOnVolumeMemory`'s raw smali (not
  jadx's Java, which loses the logic in an uninitialised local across incomplete branches) shows the app's real
  logic is this plain pair, and the earbuds themselves echo `groupIndex` in every reply, so PairFree need not
  source it from `device_function_query` or guess at a numeric range: `groupIndex` 0's flag 0 is a fixed
  `PowerOnVolumeRange(6,24)`, `groupIndex` 1's flag 0 a fixed `PowerOnVolumeRangeByPercent(20,80)`, flag 1 on
  either `PowerOnVolumeSame`. PairFree shows one toggle, power on at the last volume. Checked:
  `PowerOnVolumeMemoryMode.java` (the three variants), `CommandPayloadManager.smali` around lines 13045-13124 (the
  real bytecode), and `CommandParseManager`'s read branch, around lines 1624-1649 (all four `groupIndex`/flag
  combinations).
- **FM radio** (`data/completeness.json` `edifier-fm-radio`, **built**; corrects the earlier finding below in
  section 5 that the search direction list was model-dependent): `fm_state_query`/`fm_control` (160/161) write
  `[0, mhzWhole, mhzTenth]` to tune directly (`getFmFrequency`: range-checked 64.0-108.0 MHz) or
  `[directionIndex, 0, 0, 0]` to search, and read the same shapes back (`payload[0]==0` a tuned frequency,
  `payload[0]` 1-3 a search result). `ProtocolConfigurations.getFmSearchDirection()` takes no `groupIndex` or model
  parameter at all: it is a fixed 3-entry list (1 Up, 2 Down, 3 FullBand) on every model, not the runtime,
  per-model table the earlier pass's reading mistook it for. The favourites list (`fm_favorites_query`/`_set`,
  163/164) is a secondary nice-to-have left for a later pass. Checked: `CommandPayloadManager.getFmFrequency`/
  `getFmControl`, lines 1349-1390, `ProtocolConfigurations.getFmSearchDirection`, lines 3264-3270, and
  `CommandParseManager`'s `fm_state_query`/`fm_control` branch, around lines 5314-5390.
- **Heart rate, blood oxygen and step count** (`data/completeness.json` `edifier-health-sensors`, **built**):
  heart rate (`heart_rate_detection_set`/`heart_rate_query`, 245/246) is a one-byte toggle write, read back as
  `HeartRateEarData`'s state/heartRate/interval/pressure per ear (mono at bytes 2-6, a second ear at bytes 7-11
  when stereo); PairFree shows only the heartRate (bpm) byte. Its warning threshold
  (`heart_rate_warning_query`/`_set`, 60/61) writes `[0, enabled, thresholdBpm]`; the 60-250 bpm range shown is
  `HeartRateWarningThresholdOption`'s own default `thresholdMin`/`thresholdMax`, not invented. Blood oxygen
  (`blood_oxygen_detection_set`/`blood_oxygen_query`, 225/226) is the same toggle shape, read back as
  `BloodOxygenEarData`'s state/oxygenPercent/heartRate/respiratoryRate per ear; PairFree shows only the
  oxygenPercent byte. Step count (`step_count_query`, 244) is `SportStepOption.Aggregated` or `.Stereo`, read in
  full; PairFree shows the current-steps count (summed across both ears when stereo). Vital signs (ED 21-23,
  `VitalSignsDataReturnSwitch`) are a separate, lower-value bitmask-based raw-streaming mechanism not required for
  the three features above, and are left for a later pass. Checked: `HeartRateEarData.java`/
  `BloodOxygenEarData.java`/`SportStepOption.java` (field order), `HeartRateWarningThresholdOption.java` (the
  default range) and `CommandParseManager`'s `parseHeartRate`/`parseBloodOxygen`/`parseSportStepData`, around
  lines 5639-5719.
- **The older status LED and the equal-loudness switch** (`data/completeness.json` `edifier-lighting` and
  `edifier-other-features`, partly **built**): `led_state_query`/`_set` (247/248) is a plain one-byte toggle,
  distinct from `smart_light_state` (132/133, already built). `equal_loudness` (ED app code, 24/25) writes and
  reads both `[0, enabled]`, confirmed by `CommandParseManager`'s own `equal_loudness_query`/`_set` branch (line
  2520-2523) rather than assumed by symmetry with its write.
- **Ambient (RGB) light** (`data/completeness.json` `edifier-lighting`, partly **built**): `ambient_light`
  (106/107) carries one `AmbientLightConfigBean` entry per write, `[groupIndex, lightIndex, r_or_optionIndex, g,
  b_or_switchFlag, brightness, speed]`; `ProtocolConfigurations.getAmbientLight(groupIndex)`, lines 759-1226 read
  in full, has only 4 non-empty groups (19, 30, 32, 36; 34 named `AmbientLightEnum` effects in all), each ending
  in one `AtmosphereLightSwitch` entry. The device's own `ambient_light_query` reply carries `groupIndex` (byte 0)
  and the active effect's own `lightIndex` (byte 1, `AmbientLightQueryResponse.currentLightIndex`, confirmed by
  reading its Kotlin metadata) — not sourced from `device_function_query`, whose full 32-byte constructor was read
  and carries no field for this feature. PairFree builds the switch, an effect choice, and now a brightness and a
  speed slider for the active effect, using the values its own last query reply gave for that light (the app's
  own `AmbientLightViewModel.setLightIndex`/`setSpeed` resend a target light's own cached state unchanged the
  same way, lines 891-1021 read in full); the full 7-byte frame is now read and resent byte for byte (an earlier
  write sent only 6 of the 7 values, one short, now fixed). Colour (`r_or_optionIndex`/`g`/`b_or_switchFlag`: a
  free RGB triple on most entries, a fixed named preset index on a few — `AmbientLightOption` vs
  `AmbientLightColor`, `CommandParseManager`, lines 1688-1698 — confirmed by `AmbientLightViewModel.setCool`/
  `setEnergy` using fixed indices 1/2 rather than RGB) is read back and resent unchanged rather than exposed as
  its own control: no source says which kind a given light is, and a colour picker is a new, cross-platform
  `Setting` type, not the small wiring addition brightness and speed turned out to be. The light's own timer
  (`ambient_light_timer`, 105/112, `ProtocolConfigurations.getAmbientLightTimers()`'s fixed 9-entry, two-group
  list) offers its named presets only, not its "Custom" arbitrary-minutes entry (no source gives a model's own
  valid range to validate an arbitrary value against). Checked:
  `CommandPayloadManager.getAmbientLight`/`getAmbientLightTimerSet` (lines 3172-3206, 1652-1680) and
  `CommandParseManager`'s `ambient_light_query`/`ambient_light_timer_query`/`_set` branches (lines 1650-1748,
  3423-3449), all read in full.
- **A set of AI-intercom recording actions, and the AI agent's role mode** (`data/completeness.json`
  `edifier-ai-assistant`, partly **built**): `ai_intercom` (26) is write-only, one byte, `AiIntercomControlEnum`'s
  control code: the casual voice-recording mode (1/2), the cycling-companion recording mode (3/4), and call
  recording (8/9). `MeetingRecordStart`/`Stop` (6/7) in the same enum is a different wire path from the
  already-built `meeting_recording_control` (117) and is not offered, to avoid two rows with the same name.
  `ai_agent` (ED app code, 13/14) carries two sub-modes discriminated by its own leading byte, confirmed by
  `CommandParseManager`'s `ai_agent_query` branch (lines 2064-2172, read in full): mode 2 (role + microphone,
  `[2, micEnabled?1:0, roleIndex]`) is built, against `ProtocolConfigurations.getAiAgentRole(2)`'s fixed 11-entry
  list (lines 3010-3012); mode 1 (voice interaction) is now built too, below. Which mode a given model speaks
  is read from the device's own reply, not chosen by PairFree. Checked: `AiIntercomControlEnum.java` (the full
  enum), `CommandPayloadManager.getAiIntercomControl` (lines 4020-4022) and `getAiAgentSet`'s mode-2 branch
  (lines 2038-2057).
- **The AI agent's voice-interaction mode (mode 1)** (`data/completeness.json` `edifier-ai-assistant`, partly
  **built**): `AiAgentVoiceInteractionOption`'s full 15-byte frame (byte 0 the mode/groupIndex 1, byte 1
  `avatarIndex`, bytes 2-9 an 8-byte big-endian `timbreCode`, byte 10 `volume` 1-10, byte 11 the broadcast switch,
  byte 12 an 8-bit wake-word bitmask, byte 13 the talk mode's index against
  `ProtocolConfigurations.getAiTalkMode(1)`'s fixed 2-entry list (lines 2996-3001), byte 14 the wakeup response's
  index against `getWakeupRespond(1)`'s fixed 3-entry list (lines 3003-3008)) is read in full, and `getAiAgentSet`
  (lines 1964-2036, read in full) confirms the SET frame mirrors the query reply byte for byte. PairFree builds
  volume (a slider), the broadcast switch, talk mode and wakeup response (two choices); `avatarIndex`,
  `timbreCode` and the wake-word bitmask are read back and resent unchanged on every write, since
  `AiWakeupWordEnum`'s two choices are a fixed Chinese spoken wake phrase pair with no English sense to offer a
  translated label for (`嗨花再`/`花再花再`), and no source gives `avatarIndex`/`timbreCode` their meaning.
- **Hot news playback, and bass output's Ratio variant** (`data/completeness.json` `edifier-other-features`,
  partly **built**): `hot_news_settings` (ED app code, 8/9) writes and reads both `[0, enabled, modeIndex,
  pushTimeMinutes big-endian]` against `ProtocolConfigurations.getHotNewsMode()`'s fixed 4-entry list, confirmed
  by `CommandParseManager`'s `hot_news_settings_query`/`_set` branch (lines 2556-2585, read in full). `bass_output`
  (ED app code, 19/20): the wire's own byte 0 is the real discriminator (0 Ratio, 1 HighPass, 2 LowCutoff) — a
  different numbering space from `getBassOutputFilter`'s own `groupIndex` parameter, confirmed authoritative by
  `CommandParseManager.parseBassOutput` (lines 5721-5817, read in full). PairFree sends and reads the Ratio variant
  only (`[0, ratioIndex]` against `getBassOutputRatio()`'s fixed 3-entry list); HighPass and LowCutoff (an
  80-120Hz range-checked frequency, a 4-value slope enum, and for LowCutoff a High/Medium/Low level) are read in
  full but not sent. `getBassOutputFilter(groupIndex)`'s own classification is traced (lines 3272-3280:
  `groupIndex` 1 is HighPass with no discrete level list, `groupIndex` 2 is LowCutoff with
  `BassOutputLevel.values()`), but `getBassOutputFilter` itself has no caller anywhere in the app (a repo-wide
  grep found none), and `BassOutputSettings.HighPass`/`LowCutoff` appear only inside the SDK's own bean/manager
  layer, never reached by a ViewModel or screen — unlike `tap_control`, no second, older code path reaches either
  variant from a live screen, so sending a mode the vendor's own app never exercises is not built this pass.
  Checked: `BassOutputOption.java`/`BassOutputFilterConfigBean.java` read in full; a grep for
  `getBassOutputFilter(` and for `BassOutputSettings.HighPass`/`LowCutoff` across every `.java` file found no
  caller and no screen.
- **Touch (gesture) control, for 82 of 92 groupIndexes** (`data/completeness.json` `edifier-touch-control`, partly
  **built**): `tap_control` (EC `commandOffset`+240/241, `CommandIndex.getTapQuery`/`getTapSet`) queries and sets
  one gesture at a time, `[gestureValue]` / `[gestureValue, functionIndex, functionChildIndex?]`
  (`CommandPayloadManager.getControlQuery`/`getControlSet`, lines 3238-3255; `CommandParseManager`'s shared
  `tap_query`/`tap_set` branch, lines 2056-2062; both read in full). The per-model groupIndex is
  `device_function_query`'s own byte 16 (`DeviceFunctionQueryResponse.tap`, `this.tap = payload[16] & 255`,
  confirmed by tracing `FlowerControlSettingsViewModel.getControlConfig`'s call to
  `protocolConfigurations.getControl(d8?.getTap(), ...)`); the per-groupIndex menu itself
  (`ProtocolConfigurations.getControl`, lines 1241-2969, a 1728-line method, 92 `groupIndex` cases) was resolved
  mechanically by a bracket-aware script parsing its decompiled Java source (the same approach used for the V1
  frame's checksum base) for 75 groupIndexes, plus 7 more (18, 21, 22, 33, 34, 36, 37) read directly from
  `getControl`'s own body this pass — each branches only on the exact groupIndex value for one fixed item
  (`SceneMode` vs `GameMode`, or a 4-item base list), every other item a fixed `ControlItemEnum` constant, the
  same as the other 75 — into `EdifierModeTables.TOUCH_CONTROL`: 82 groupIndexes each give one or more gestures
  (`ControlOptionEnum`, e.g. `LeftDouble`/`RightTriple`/`Long`; 17 of its 27 named values are actually used) a
  fixed list of actions (`ControlItemEnum`, e.g. `PlayPause`/`VolumeUp`/`NoiseCancellationCycle`) PairFree lets
  the user assign by its own literal index. `functionChildIndex` (a sub-item within an action, used by the
  dynamic `NoiseReductionMode`/`SceneMode`/`GameMode` items among the 82 built groupIndexes) is read back but
  never sent, so only actions with none are offered — confirmed deliberate, not a parsing gap, by groupIndex 19's
  own table already dropping its `NoiseReductionMode` item the same way.
  The remaining 10 groupIndexes (17, 26, 31, 39, 42, 48, 49, 64, 71, 72) have no static item surviving once the
  ones with live-cross-referenced sub-choices are excluded: each is a gesture whose *entire* assignable item
  list (not only a sub-choice) is the model's own live ANC, Scene, EQ or ambient-light list, confirmed directly
  in source — 17/26/31 iterate `getANC`'s results into one item per mode, 39/72 do the same for
  `getAmbientLight`'s live effect list, 48 for `getEQ`'s live preset list, 49 for `getScene`'s live list, and
  42's two gestures (`Single`/`Double`) each list only `NoFunction`, `NoiseReductionMode` and `SceneMode`, so
  nothing meaningful remains once the latter two are dropped as dynamic. A plausible write mechanism was found
  elsewhere (`OptionProvider.onClick` builds a bitmask from checked sub-items via `toIntFromBits`, then
  `setControlSettingsWithMulti(funcIndex, index, bitmask)` → `ControlSetRequest(gestureValue,
  NormalFunction(index, bitmask))`), but the literal `functionIndex` these 10 groupIndexes would use was not
  found. Checked: `ControlSettingsConfiguration.java` (374 lines, read in full) covers only groupIndexes 54, 56,
  58, 65, 75, 90, 92, and a grep (not a full read, `CommandParserHelper.java` is ~18,137 lines) for
  `== 17`/`== 26`/`== 31`/`== 39`/`== 48`/`== 49`/`== 64`/`== 71`/`== 72` found no match for this semantics.

## 5. Items left for a later pass

Every item below was read in `CommandManager.java` (the command builder), `CommandIndex.java` (both copies, for
the full numbered list) and, where named, `CommandParserHelper.java` or `DeviceStateStore.java` (the reply
parsers); none were guessed. Checked: each bullet below names the exact method or constant this reading opened and
what it showed, so each is `open` in `data/completeness.json` (reading can settle it) unless marked otherwise.

- **Noise control, the equalizer's named presets, power-on volume memory, FM radio, and heart rate/blood
  oxygen/step count**: resolved and built, section 4 (`edifier-anc-modes`, `edifier-eq`, `edifier-power-on-volume`,
  `edifier-fm-radio`, `edifier-health-sensors`). The `balanced_noise_cancellation` (127/131) and
  `earmuff_switch`/`ear_cushion` (90/91) commands that look like a second, model-specific noise scheme, the
  equalizer's per-band calibration bytes and `custom_eq` family (67-71), the FM favourites list (163/164), and
  vital signs (ED 21-23) are still not read; see each bullet in section 4 for exactly what each gap is. Checked:
  `CommandManager.getANCCommand`/`setANCCommand` (lines 869-904, the second noise scheme's outer shape only),
  `EqSetRequest`'s `EqCalibration` field (an opaque bean, not opened), `parseFmFrequencyList` (the favourites
  reply shape only) and `getVitalSignsDataReturnSwitch` (`CommandPayloadManager.java`, lines 3802-3811, a
  bitmask-based switch left out on purpose since heart rate, blood oxygen and step count already work
  independently of it).
- **Touch control's remaining 10 groupIndexes, and the tap-sensitivity scheme**: the parent/child menu
  (`tap_query`/`tap_set`, 240/241) is now built for 82 of 92 groupIndexes, section 4 (`edifier-touch-control`).
  Still open: groupIndexes 17, 26, 31, 39, 42, 48, 49, 64, 71 and 72, each a gesture whose entire menu is a live
  ANC, Scene, EQ or ambient-light list rather than a static action table, with the write mechanism's own
  `functionIndex` placeholder not found (section 4 has the full account); and a wholly separate, older scheme on
  some models, `tap_sensitivity_query`/`_set` (253/254, `CommandManager.getTapSensitivity`/`setTapSensitivity`,
  `TapSensitivityDataTypeRange`/`Option`), which adjusts how firmly a tap must land rather than what it does, not
  touched this pass.
- **Input source, volume and the HD audio codec**: `input_source_query`/`_set` (97/98), `volume_query`/`_set`
  (102/103), `high_definition_audio_codec_query`/`_set` (`query_hd_audio_codec`/`set_hd_audio_codec`, 145/146):
  settled `not-applicable`. `ProtocolConfigurations.getInputSource(groupIndex)`, lines 688-757 (all 32 cases read
  in full), lists only speaker/soundbar/DAC/receiver inputs (Line In, XLR, USB, OPT, COAX, HDMI, an AirPlay
  receiver mode, a TF card, a 2.4G dongle), never a control that makes sense on a true-wireless or over-ear
  product. `DeviceFunctionQueryResponse`'s full 32-byte constructor (read in full) carries only a boolean
  `isSupportInputSourceSettings` flag, no `groupIndex`; the wire's own `groupIndex` instead comes from the
  `input_source_query` reply's own byte 0 (`CommandParseManager`'s branch, around lines 1579-1602), the same
  pattern as `power_on_volume_memory` — so the wire itself is fully worked out even though the feature is out of
  scope. Every one of PairFree's 231 Edifier models is itself earbuds, headphones or a neckband (zero `speaker`
  in `data/edifier/commands.json`'s `kind` field); this brand's speakers are held as future work, `CLAUDE.md`
  (`edifier-input-and-codec`).
- **Ambient light's colour, its timer's "Custom" entry, and the dot-matrix pixel screen's own lighting**:
  brightness and speed are now built (section 4). Colour (a free RGB triple on most entries, a fixed named
  preset index on a few) is read back and resent unchanged, since no source says which kind a given light is,
  and a colour picker is a new, cross-platform `Setting` type; the ambient light timer's "Custom"
  arbitrary-minutes entry is shown read-only (`AMBIENT_LIGHT_TIMER_RAW`) since no source gives a model's own
  valid range to validate an arbitrary value against. Checked: `CommandParseManager`'s `ambient_light_query`
  block layout (lines 1664-1719) and `AmbientLightViewModel.setCool`/`setEnergy` (lines 1205-1235), both read in
  full, confirm the colour-kind distinction but not which kind each light is. Separately, and a much larger
  subsystem: the dot-matrix pixel screen family's own light effects (`PixelBarViewACModel`,
  `NsAmbientLightActivity`, roughly 15 further `ProtocolConfigurations` sub-getters for pixel content, carousel,
  countdown and timer behaviour) and the custom light effect file-transfer upload
  (`CommandPayloadManager.getCustomLightEffectTransferPrepare`/`Data`/`Complete`, a binary transfer protocol, seen
  only by name this pass) (`edifier-lighting`).
- **The AI agent's chat feature**: both of `ai_agent`'s modes (role + microphone, and voice interaction) are now
  built, section 4. `ai_chat` (ED 15) covers a push/send/schedule exchange with its own `AiChatScheduleData`
  structure; not mapped to a concrete byte layout this pass, a materially larger subsystem than either `ai_agent`
  mode (`edifier-ai-assistant`).
- **Firmware update**: not built on purpose. Checked: this is a hard rule (firmware update is never sent), named
  rather than read, so no amount of further reading changes it (`edifier-firmware-update`, `blocked`).
- **The older bleVersion-1 frame**: resolved and built, section 2.
- **Bass output's HighPass and LowCutoff variants**: `getBassOutputFilter`'s own classification between the two
  is traced (section 4), but `getBassOutputFilter` has no caller anywhere in the app and neither variant is
  reached by any screen, unlike `tap_control`'s own dead-but-corroborated path; sending a mode the vendor's own
  app never exercises is not built this pass. Checked: section 4 above (`edifier-other-features`).
- **Multi-device pairing records, the charging case's own settings, TF-card playback, Dolby audio, the
  dot-matrix pixel screen, wallpaper, Wi-Fi provisioning and AirPlay naming, and the healthy-usage reminder**:
  each has its own command pair in `CommandIndex.java` and `CommandManager.java` but was not read for this pass
  (the equal-loudness switch, hot news and bass output's Ratio variant are now built, section 4). Checked: seen
  only in the full `CommandIndex.java` listing built in section 3, not opened further (`edifier-other-features`).
- **Eight `CommandIndex` names** (`AppInfoActiveQuery`, `DeviceDataReport`, `NearbyWifiQuery`, `WifiProvisioning`,
  `AirPlayNameQuery`, `AirPlayNameSet`, `TwsSeriesSet`, `HostDataInteraction`): resolved, section 3; none are sent.

## 6. Never sent

Factory reset (7), any firmware-update command, and anything else not in `data/edifier/commands.json`'s
`commands` list: `EdifierSession.allowed` only accepts its own `start()` messages and the few reads/writes built
above.

## Paired devices

Read from `CommandPayloadManager`, `CommandParseManager` and `DeviceFunctionQueryResponse` (2027-01-01); untried on earbuds. Offered when byte 22 bit 6 of the
`device_function_query` reply is set (`isSupportBluetoothPairRecord`). `pairing_record_query` (173) answers the number of devices, how many of the first ones are
connected, then for each a length byte, the name (length less 6 bytes) and the address. Connect (174), disconnect (175) and delete (176) take the 6-byte address;
PairFree reads the list again after the answer, asks before a disconnect (the list does not say which entry is this phone) and before forgetting. `pairing_record_clear`
(199) is never sent.

