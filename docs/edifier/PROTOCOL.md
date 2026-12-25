# Edifier protocol notes

Built from Edifier Connect (EC) 8.5.8, `com.edifier.edifierconnect`, decompiled with jadx outside the repo
(`E:\Builds\research\edifier-2026-12-25`; the APK is Qihoo 360 "Jiagu"-packed by its file name, but jadx reads
every `com.edifier.*` class without further unpacking). There is no research pull request for this brand; the
owner supplied the APK directly. Not tried on any device.

## 1. Transport

Every model PairFree lists connects over one fixed classic-Bluetooth RFCOMM service,
`edf00000-edfe-dfed-fedf-edfedfedfedf` (`SPPManager.kt`'s `sppUUID`), confirmed identical across every one of the
359 records in the app's own product catalogue. The app also has a per-model BLE GATT path (`BLEManager.kt`; each
catalogue record carries its own `ProductServiceUuid`/`ProductReadUuid`/`ProductWriteUuid`, built as
`"4809" + <model's 16-bit search code> + "01-1a48-11e9-ab14-d663bd873d93"` for the service and fixed
`48090001-.../48090002-...` for read/write) that PairFree does not use: not built
(`data/completeness.json` `edifier-ble-gatt`). Open, not needs-report: checked: `SPPManager.kt` and `BLEManager.kt`
were read in full, and the per-model service/read/write UUIDs are already present in the app's own decrypted
catalogue (research only, outside the repo); the classic path already reaches every model, so adding the BLE path
is more code to write, not a missing fact to find.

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

**Version 1** (21 of the 231 models, `EdifierDevices.V1` in `EdifierDevices.kt`): a 1-byte length, the command index,
the payload, then a 2-byte big-endian checksum made of a base constant (`AudiophileProtocolBridge.V1_CRC_BASE`,
whose numeric value this reading did not resolve) plus the sum of the frame. **Not built**: PairFree always frames
version 2 (`data/completeness.json` `edifier-v1-frame`); checked: `CommandBean.kt`'s two constructors (lines 51-80,
215-258) and `CommandManager.addCRC` (`CommandManager.java` lines 1542-1558), which show the exact byte difference,
but the V1 checksum's base constant itself was not opened in this reading. Sending version-2 frames at a version-1
model is read-only in effect: the earbuds will not answer a frame shaped for the wrong version, the same as any
unsupported command.

Encrypted models (`EdifierDevices.ENCRYPTED`, 75 of the 231): 'encrypted' means every payload byte is XOR 0xA5
before it is sent and after it is received, nothing more (`CommandManager.encryptPayload`/`decryptPayload`,
`CommandManager.java` lines 1560-1586). `EdifierSession` applies it on both directions when the model's
`EdifierDevices.isEncrypted` flag is set.

## 3. Command numbers

Every command index PairFree can send is in `data/edifier/commands.json`, each with its own `source: vendor_app`
(`docs/ADDING_A_VENDOR.md`, provenance). The full set the app itself defines (`CommandIndex.java` in both
`lib_edifier_device` and `product_connect`) has around 230 resolved entries across the EC and ED code families;
PairFree implements the 18 below and documents the rest as not built, in section 5. Checked: both copies of
`CommandIndex.java` were read and cross-referenced by a script outside the repo
(`E:\Builds\research\edifier-2026-12-25\decrypt\build_commands.py`), resolving 229 of 237 named constants to
concrete numbers with no collisions; the remaining eight are listed at the end of section 5.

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
- **The auto power-off timer**: `auto_power_off_query`/`_set` (211/209, a big-endian minute count,
  `CommandManager.getTimedShutdown`/`setTimedShutdown`) is read and can be turned off (`auto_power_off_cancel`,
  210, `CommandManager.closeTimedShutdown`); choosing a new value is not built (section 5). Checked:
  `CommandManager.getTimedShutdown`/`setTimedShutdown`/`closeTimedShutdown` were read in full for this byte
  layout; the app's own menu of offered minute values was not opened, which is why only read-and-cancel are built.
- **Powering off and disconnecting**: `power_off` (206, `CommandManager.setShutDown`) and `disconnect` (205,
  `CommandManager.setBluetoothDisconnect`) are offered as confirm-gated actions
  (`data/edifier/rows.json`'s `confirm.actions`), as the hard rules allow for actions this benign.
- **Factory reset**: `factory_reset` (7, `CommandManager.resetDeviceCommand`) is read into
  `EdifierSession`'s never-send check (`EdifierCommands.FACTORY_RESET`) so it can never be sent, but PairFree does
  not offer it: no brand but SoundPEATS has a factory-reset screen (`CLAUDE.md`, Android notes), and this
  integration does not add one.

## 5. Items left for a later pass

Every item below was read in `CommandManager.java` (the command builder), `CommandIndex.java` (both copies, for
the full numbered list) and, where named, `CommandParserHelper.java` or `DeviceStateStore.java` (the reply
parsers); none were guessed. Checked: each bullet below names the exact method or constant this reading opened and
what it showed, so each is `open` in `data/completeness.json` (reading can settle it) unless marked otherwise.

- **Noise control** (`anc_query`/`anc_set`, 204/193; also `balanced_noise_cancellation` 127/131 and
  `earmuff_switch`/`ear_cushion` 90/91, which look like a second, model-specific noise scheme): not built.
  Checked: `CommandManager.getANCCommand`/`setANCCommand` (lines 869-904) show the write's byte layout, but the
  live reply for `anc_query` was not found; `CommandParserHelper.getANCBean` (line 6921 onward) only builds a
  capability description from `D8Bean`'s `B0Bean` byte, for the app's own per-model ANC screens (for example
  `FragmentAncGx07`), and does not show the wire reply either (`data/completeness.json` `edifier-anc-modes`).
- **The equalizer**: `eq_query`/`eq_set` (213/196) write a per-model `EqCalibrationBean` this reading did not
  open, and a separate `custom_eq` family (67-71) plus named presets (`ECCommand.java`'s `EQIndex`, 79 entries) it
  also did not map to bytes: not built. Checked: the getter/setter signatures were read in `CommandManager.java`,
  confirming they take an opaque bean type rather than a plain byte array, which is why its internal layout was
  not resolved in this pass (`edifier-eq`).
- **Touch control**: two different schemes across models, a parent/child menu (`tap_query`/`tap_set`, 240/241,
  `CommandManager.getControlSettingCommand`/`setControlSettingCommand`) and an older index/value scheme
  (`tap_sensitivity_query`/`_set`, 253/254, `CommandManager.getTapSetting`/`setTapSetting`): their index and value
  numbers are model-specific menus this reading did not open: not built. Checked: both method pairs were read in
  `CommandManager.java` for their outer byte shape; the menus that give each index and value its meaning live in
  per-model fragment classes not opened in this pass (`edifier-touch-control`).
- **The auto power-off timer's value**: reading it and turning it off are built (section 4); choosing a new
  number of minutes is not, since the app's own menu of offered values was not read: not built. Checked: see the
  section 4 bullet above for what was opened (`edifier-auto-power-off-choices`).
- **Mic sensitivity and the mic switch**: `mic_sensitivity_query`/`_set` (ED family, 4/5) and
  `microphone_switch_query`/`_set` (179/180): not read. Checked: only the command-index numbers were resolved by
  the cross-reference script in section 3; the builder methods for these two were not opened in this pass
  (`edifier-microphone`).
- **Input source, volume and the HD audio codec**: `input_source_query`/`_set` (97/98), `volume_query`/`_set`
  (102/103), `high_definition_audio_codec_query`/`_set` (`query_hd_audio_codec`/`set_hd_audio_codec`, 145/146):
  not read. Checked: `CommandManager.setInputSource`/`setSpeakerVolume`/`queryHDAudioCodecMode` were seen in a
  grep pass but their payload layout stayed unopened in this pass (`edifier-input-and-codec`).
- **Bass volume**: `bass_volume_query`/`_set` (190/191): the write takes one int with no range given in
  `CommandManager.setBassSoundLevel`, so the valid range is not known: not read. Checked:
  `CommandManager.queryBassSoundLevel`/`setBassSoundLevel` were read for their signature only; the app's own
  slider bounds for this setting were not opened in this pass (`edifier-bass-volume`).
- **Power-on volume memory**: `power_on_volume_memory_query`/`_set` (27/28): not read. Checked:
  `CommandManager.getPowerOnVolMemory`/`setPowerOnVolMemory` were seen in a grep pass only, their layout left
  unopened (`edifier-power-on-volume`).
- **Ambient and status lighting beyond the plain on/off switch**: `ambient_light_query`/`_set` (106/107, an
  RGB array plus brightness and, on some models, a speed byte), the light's timer (105/112), custom light
  effects (120-123) and the legacy LED pair (`led_state_query`/`_set`, 247/248, a different, older light switch
  than `smart_light_state`): not read. Checked: `CommandManager.setAmbientLight`/`setAmbientLightOfNewX`/
  `setAmbientLightOfPickUp` and `getLed`/`setLed` were read for their signatures only, confirming they are
  distinct from the plain `smart_light_state` switch PairFree builds, but their full per-model value ranges were
  not opened in this pass (`edifier-lighting`).
- **Sport and health sensors**: heart rate (`heart_rate_query`/`_detection_set`, 246/245, plus a warning
  threshold 60/61), blood oxygen (226/225), step count (244) and vital signs (ED 21-23): not read. Checked: only
  resolved to command-index numbers by the section 3 script; no builder method for these was opened in this pass
  (`edifier-health-sensors`).
- **FM radio**: `fm_state_query`, `fm_control`, the search cache and favourites (160-164): not read. Checked:
  `CommandManager.queryFmStatus`/`setFmStatus` were seen in a grep pass only, their layout left unopened
  (`edifier-fm-radio`).
- **The AI assistant, intercom and chat features**: `ai_intercom`/`phone_record_ai_intercom` (24/26) and the ED
  `ai_agent_query`/`_set`/`ai_chat` (13-15): not read. Checked: resolved to command-index numbers only by the
  section 3 script; no builder or parser method for these was opened in this pass (`edifier-ai-assistant`).
- **Meeting recording**: `meeting_recording_control`/`_wakeup` (117/118): not read. Checked: resolved to
  command-index numbers only by the section 3 script; no builder method was opened in this pass
  (`edifier-meeting-recording`).
- **Firmware update**: not built on purpose. Checked: this is a hard rule (firmware update is never sent), named
  rather than read, so no amount of further reading changes it (`edifier-firmware-update`, `blocked`).
- **The older bleVersion-1 frame** (section 2): `blocked` only in the sense that it needs its own frame-level
  read before anything on those 21 models can work; everything else above is `open`, since reading settles it.
- **Multi-device pairing records, the charging case's own settings, TF-card playback, Dolby, bass output, equal
  loudness, the dot-matrix pixel screen, wallpaper, hot news, Wi-Fi provisioning and AirPlay naming, and the
  healthy-usage reminder**: each has its own command pair in `CommandIndex.java` and `CommandManager.java` but was
  not read for this pass: not read. Checked: each name above was seen only in the full `CommandIndex.java` listing
  built in section 3; none of their builder or parser methods were opened in this pass (`edifier-other-features`).
- **Eight `CommandIndex` names** (`AppInfoActiveQuery`, `DeviceDataReport`, `NearbyWifiQuery`, `WifiProvisioning`,
  `AirPlayNameQuery`, `AirPlayNameSet`, `TwsSeriesSet`, `HostDataInteraction`): jadx rendered their numeric values
  through unrelated named constants from other classes (an ASM/ELF-constant rendering quirk), so their real wire
  numbers were not resolved; none are sent. Checked: the section 3 cross-reference script's own output listed
  these eight as `"unresolved"` out of 237 total named constants (`edifier-unresolved-command-ids`).

## 6. Never sent

Factory reset (7), any firmware-update command, and anything else not in `data/edifier/commands.json`'s
`commands` list: `EdifierSession.allowed` only accepts its own `start()` messages and the few reads/writes built
above.
