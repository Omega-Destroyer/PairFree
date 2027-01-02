# UGREEN: protocol notes

Source: UGREEN Audio, `ugreen-audio-overseas-prod-v281969969-2026121512-d66e40030.apk` (app version code 2026121512), every split, read with jadx and hermes-dec
(the headphone screens are a React Native bundle, `assets/headphones.bundle`; speakers have their own bundle and are out of scope, held for later work). There was
no research pull request for this one. No open-source project was used (docs/UPSTREAM.md: nothing to record). Nothing here has been tried on any device.

The strongest source for this brand is the app's own bundled JSON protocol schema, `assets/protocol-schema/headphone-schema.json` (schema version 1.0.26): a generic
TLV engine (`com.ugreen.transport.head.HeadFrameCodec`, `com.ugreen.transport.protocol.HeadCommandBuilder`) is driven entirely by that file at runtime, so the byte
layout below is read, not reverse-engineered from behaviour. `data/ugreen/commands.json`'s `_about` says where each file came from.

## 1. How PairFree tells which earbuds take which

UGREEN's native code carries two generations of earbuds:

- **Current generation ("ugreenStandard" in the app's own `assets/link-policy/unsupported-devices.json`), 14 models**, built here: every one of them runs the schema
  above, over classic Bluetooth RFCOMM SPP only (`assets/device-registration/*.json`'s `transports.allowed` lists `SPP`/`CLASSIC` for every current headphone model;
  no BLE). The marketing names, cross-checked against the registration files' product-serial codes and the Hermes bundle's own string table: HiTune T8, HiTune X8,
  ClipBuds Pro2, HiTune S3 Air, EchoBuds Plus, HiTune Max5s, Studio Max5s, EchoBuds T9, EchoBuds Pro, HiTune S3 Plus, Studio Max8, Studio Ultra, EchoBuds P3 Air,
  EchoBuds P3 Plus.
- **About 37 older models on two legacy chip SDKs** (JieLi's `com.jieli.bluetooth_connect`/`libjl_*.so`, and Realtek's `com.realsil.sdk.bbpro`), which the app
  falls back to for any product `unsupported-devices.json` lists under `jieli` or `abMate` and do not speak the schema at all: HiTune T6/T6s/H5/P3/T3 Pro/S5/S3
  Pro, G3 Air, ClipBuds, HiTune A3, Dots, Max2/Max5/Max5c/Max6, Studio Pro, Studio Max2, Retro3, Studio Plus, H6 Pro/H6 Pro+, LightBuds Pro, H6 Magic, LightBuds
  Magic, S8, ClipBuds Pro (JieLi, 26 models); HiTune S7/S7 Air, FitBuds, T6 Magic, EchoBuds Magic, S6 Magic, S6 Pro, ClipBuds2, ClipBuds Magic, H5 Pro, LightBuds
  (Realtek, 11 models). **22 of the 26 JieLi models are built this pass** (data/completeness.json, `ugreen-legacy-jieli-classic`; `UgreenLegacyJieliSession`,
  `protocol/ugreen/UgreenLegacyJieli.kt`): battery and firmware, and on the probed Studio Max2 also the JieLi equalizer and key-settings rows, over JieLi's own RCSP (the same frames and opcodes `RcspFrame`/`RcspParser`,
  `protocol/qcy/RcspFrame.kt`, already carry for QCY, HOCO, Goboult, KZ and boAt's JieLi models) on the standard classic RFCOMM SPP channel every current-
  generation model already uses. What settled the transport question the previous pass in this file left open: `com.ugreen.common.BleUUIDs`'s own static
  per-model map (`E:/Builds/ugreen-2026-12-25/jadx-out/sources/com/ugreen/common/BleUUIDs.java`) is read by
  `com.ugreen.rnmodule.ear.cache.UGREENBluetoothStateCache.c()`, which `com.ugreen.rnmodule.ear.controller.LegacyEarLink.g()` and
  `UGREENEarConnectionController.m()` use to pick `connectBle` or `connectSpp` for every "legacy" (non-schema) device, by its exact Bluetooth name; the map's
  `ISBLE` flag is `false` (classic RFCOMM) for every JieLi model except two, with the standard SPP UUID `00001101-0000-1000-8000-00805F9B34FB` (the map's
  `"default"` fallback entry, and every explicitly-listed one that gives a real value rather than the `66666666…`/`77777777…` placeholder
  `LegacyEarLink`/`UGREENEarConnectionController` write before deciding, use this same UUID; JieLi's own SDK default, `BluetoothConstant.UUID_SPP`, read the
  previous pass, is the same value too). **The 11 Realtek `abMate` models are built this pass too** (`UgreenRealtekSession`,
  `protocol/ugreen/UgreenRealtek.kt`), on the same classic RFCOMM SPP channel, once a further trace (`com.realsil.sdk.bbpro.vendor.a`, the SDK's main dispatch
  class) settled what had stopped the previous pass: `case 2321` (`EVENT_REPORT_PACKAGE_ID`, the answer to `CMD_GET_PACKAGE_ID=783`) is `parameters[0]`=chip
  id, `parameters[1]`=package id, plainly, not through the obfuscated `com.realsil.sdk.bbpro.j`/`.k` packages the previous pass suspected; `case 25`
  dispatches to `processStatusReport`, whose `b == 2` (`StatusIndex.STATUS_INDEX_BATTERY_STATUS`) branch is `bArr[1]`/`bArr[2]`=the two buds' battery, raw
  0-255 (`setBatteryStatus(b3 & 255, b7 & 255)`) — the layout `DeviceStatusInfo0`'s index-0 field had ruled out, now found for index 2 directly. The SDK's own
  opening data-sync sequence (`BaseConnectionManager`'s `run()`: `d()` sends `CMD_GET_PACKAGE_ID`, `e()` sends `CMD_INFO_REQ` (12) declaring PairFree's own
  command-set/EQ-spec version as `com.realsil.sdk.bbpro.j.e` ("SyncCmdSetVersionReq") encodes it, `c()` sends the same `CMD_INFO_REQ` asking the earbuds to
  report their own info back) is sent first, as the app does, before the battery read; `b()`'s `GetCfgSettingsReq` is skipped, since `BaseConnectionManager`
  only sends it for its USB channel type. Which UUID these 11 actually open was also traced, not assumed from `com.realsil`'s own SDK default
  (`SppTransportConnParams.RTK_VENDOR_SPP_UUID`, a vendor UUID UGREEN's app never prefers for these): `LegacyEarLink.l()` (the UUID `connectSpp` opens) reads
  `UGREENBluetoothStateCache.n`, filled from the same `BleUUIDs.c(modelName)` lookup as the JieLi classic half, giving the standard SPP UUID for every one of
  these 11 names too. Package id is kept raw; no firmware string is published, since the SDK's own table turning a package id into a human firmware string
  was not traced. `HiTune Max6`/`HiTune S8`/`H6 Magic`/`LightBuds Magic` (the remaining 4, all BLE) are unchanged from the previous pass and stay open in
  `ugreen-legacy-chip-models`: `HiTune Max6`/`HiTune S8` turned out not to be a plain known-UUID GATT reuse — `LegacyEarLink.c()` (connectBle) goes through a
  third-party BLE abstraction (`com.jmesh.blebase.UgBleLink`/`BleManagerUtil`) whose real service/characteristic UUIDs are runtime parameters; a further
  trace this pass (`UgBleLink`'s own methods, a parallel per-model BLE table in `BleUUIDs`, and the newer `device.host.runtime`/`DeviceRegistrationParser`
  catalog that does supply real literal BLE UUIDs per model from bundled `assets/device-registration/*.json` files) ruled out every literal-UUID source this
  pass could find: `UgBleLink` has no constructor and no UUID in any of its five static methods, `BleUUIDs`'s other maps (`b`-`h`) are all OTA/feature-flag
  lookups with no UUID in them, and the registration catalog's 18 bundled documents do not include either model (its real UUIDs are confirmed to come from
  a per-model `BleChannelMetadata`, exactly what these two would need, but neither has one bundled; `ProductDeliveryService`'s own "load or refresh"
  mechanism shows the catalog can be refreshed from a server, so a live fetch is the only source left untried). `H6 Magic`/`LightBuds Magic` remain unchanged
  (their own BLE module, not re-opened this round). Also read this pass: `com.jieli.bluetooth_connect.impl.BluetoothManager`/
  `BluetoothSpp`/`BluetoothOption`/`BluetoothConstant` (JieLi's own generic transport dispatch, itself driven by Android's `BluetoothDevice.getType()`, not
  relevant once `BleUUIDs` gave the per-model answer directly), `com.ugreen.bluetooth.BluetoothConnection`/`BTConnectManager` and
  `com.ugreen.unisdk.bluetooth.BTSocket`/`SPPUtil` (UGREEN's own single, brand-wide classic-RFCOMM connection class and its RN bridge, confirming
  `createRfcommSocketToServiceRecord` is the only transport these use), and `com.ugreen.unisdk.bluetooth.ota.{OtaManagerFactory,JLOTAManager,H5OtaManager,
  OtaImp}` (the OTA path that chains back to the same `BluetoothConnection`). No touch-control, noise-mode or equalizer write was traced to any of the 22
  JieLi or 11 Realtek models from `com.ugreen`'s own code (only the generic JieLi SDK's own attributes, the Realtek reads above, and the generic OTA path
  reference them). Hardware probes on a Studio Max2 (HP205) then confirmed the JieLi SDK's own public EQ attribute 4 and key-settings attribute 2, so
  `UgreenLegacyJieliSession` reads and writes those as well (section 2); the model exposes no ANC, transparency, wear, spatial or LDAC controls, and its
  other JieLi attributes were not added. `UgreenRealtekSession` still sends only the reads its own SDK defines; building anything further for these
  specific models would need a device report or a capture of the app itself talking to one.
  Its `ADV_GET` battery answer (firmware 0.1.4) is `[100, 0, 0]`: an over-ear headphone has one battery, so the over-ear legacy models publish only
  `BATTERY_LEFT`, and 0 (like over 100) is treated as unknown for the other legacy JieLi models too.

PairFree matches the 14 current-generation names exactly (`UgreenModels.fromName`), the 22 classic-RFCOMM legacy JieLi names exactly
(`UgreenLegacyJieliModels.fromName`), and the 11 classic-RFCOMM Realtek names exactly (`UgreenRealtekModels.fromName`), and falls back to the word "UGREEN"
in the Bluetooth name for anything else (so a model the app's own tables add later, or an unhandled legacy product that happens to answer a frame, still
gets what it answers, though with no settings beyond the shared ones). It does not scan for or open a service of its own: the standard serial port profile
(`00001101-0000-1000-8000-00805f9b34fb`) is what every one of these 47 models uses.

## 2. The frame

`AA control fsn cmdType lenHi lenLo payload... crcHi crcLo` (`frameFormat` in the schema). `control`'s bits: 0 direction (0 app, 1 device), 1-2 dataType (0
request, 1 response, 3 notify), 3 isFragment, 4-5 fragmentSeq, 6 isEncrypted, 7 hasTLV. `length` counts the payload only, big-endian. The checksum is
CRC16/CCITT-FALSE (poly `0x1021`, init `0xFFFF`) over the payload only, big-endian, after it. PairFree never fragments, never encrypts and always answers with
`direction=0`; `fsn` only has to tell one write's answer from another's, which `UgreenFrame.Reader` manages by resynchronising on a bad CRC rather than trusting
it strictly. A response's first payload byte is a status (0 success); PairFree drops anything else.

### The "RED" security mode

`com.ugreen.device.host.protocol.ProtocolHandshake` defines a `SecurityMode` enum (`PLAINTEXT`, `LEGACY`, `RED`) and a `RedAlgorithm` enum (`AES_256_GCM`,
`AES_256_CBC_HMAC_SHA256`), and `unsupported-devices.json`'s own note says the app reads a device's "RED capability" before deciding how to talk to it.
`headphone-schema.json` itself carries no key material and no `cryptoConfig` section, and PairFree only ever sends `isEncrypted=0`. **Open** (data/completeness.json,
`ugreen-red-security-mode`): whether a real current-generation earbud actually demands the encrypted mode, or always accepts plaintext, is not settled by the
schema alone; a device report (or a connection failure from a real pair) is the only way to know. PairFree's own code was read for this (`ProtocolHandshake.java`,
`SchemeProtocolChannel.java`) rather than left unchecked.

### Legacy JieLi RCSP: equalizer and physical keys

Hardware probes on a UGREEN Studio Max2 (HP205) (no address or serial recorded) confirmed the stock JieLi RCSP attributes below over the same classic
RFCOMM channel; they are not in UGREEN's current schema. `UgreenLegacyJieliSession` implements them on the same `RcspFrame`/`RcspParser` framing as the
other JieLi sessions.

- **Equalizer**: public system information `GET_SYS_INFO` `0x07` with payload `FF 00 00 00 10` (public function byte `0xFF`, bit mask `0x10`) answers with
  `FF 0C 04 <mode> <10 signed gains>`, i.e. length-type-value attribute `0x04` of 11 bytes. `SET_SYS_INFO` `0x08` writes the same `FF 0C 04 ...` record; the
  earbuds also send unsolicited `SYS_INFO_AUTO_UPDATE` `0x09` commands (`wantsAnswer=false`) with that record after a write. PairFree reads up to ten fixed bands
  at 31, 63, 125, 250, 500, 1000, 2000, 4000, 8000 and 16000 Hz, with gains in whole dB on the wire's signed byte range (-128..127), clipped by the session
  from the UI's -12..+12 dB range. Modes 0..5 are the fixed presets Natural (`0,0,0,0,0,0,0,0,0,0`), Rock (`-2,0,2,4,-2,-2,0,0,4,4`), Pop
  (`3,1,0,-2,-4,-4,-2,0,1,2`), Classical (`0,8,8,4,0,0,0,0,2,2`), Jazz (`0,0,0,4,4,4,0,2,3,4`) and Country (`-2,0,0,2,2,0,0,0,4,4`); mode 6 is the user's
  custom curve and keeps the supplied ten gains. Modes 7..9 fell back to mode 6 and `0xFF` to mode 0 on the device; PairFree ignores anything except modes 0..6
  with exactly ten gains. The device does not set the dynamic-curve bit (`0x80`), and PairFree treats it as unsupported. The custom curve is not restored on
  connect, matching the other JieLi sessions.
- **Physical keys**: `ADV_GET` `0xC1` with mask bit 2 (`00 00 00 04`) answers with attribute `0x02`, a sequence of three-byte triples `side, gesture,
  function`. The Studio Max2 reported `01 01 05`, `02 01 05`, `01 02 06`, `02 02 06` (side 1/2, single/double, play_pause/answer); it reports only
  gestures 1 and 2, but PairFree labels the sides "Button 1" and "Button 2" because the side-to-left/right mapping on this headphone was not established.
  `ADV_SET` `0xC0` writes one triple as length-type-value `04 02 <side> <gesture> <function>` (side 1..2, gesture 1 single, 2 double, 3 triple, 4 long); after a
  write the earbuds send `0xC4` (`ADV_REQUEST_OPERATION`, flags `0xC0`), which PairFree answers with status 0 and an empty payload and follows with a key read.
  The stock JieLi function values are: 0 none, 3 previous, 4 next, 5 play/pause, 6 answer, 7 hang up, 8 call back, 9 volume up, 10 volume down, 11 take photo;
  PairFree offers only the values the earbuds reported and these. Nothing else is sent: no noise-mode/ANC attribute (11), no in-ear/wear attribute (12), no
  transparency, spatial audio or LDAC, no factory reset, OTA or reboot.

## 3. queryHeadphoneStatus (`0x01`) and queryFeatureConfiguration (`0xFE`)

`0x01` is a TLV query of everything: payload `00 01 00` (type `queryAllType` `00`, length 1, value `queryValueHex` `00`) with the control byte's TLV flag, as the
app's `HeadCommandBuilder` builds a `tlv_query` with no named fields. PairFree sent a bare `00` until 2027-01-01, which the EchoBuds Plus answers with an empty success (issue #197). It and answers with every TLV field below; PairFree re-asks it every 30 seconds and after any notify. `0xFE` is sent once on connect, fixed
`00`, and answers with a raw (non-TLV) struct: the product type, then 22 one-byte feature-support flags in this order (`featureSupportEnum`, 0 unsupported, 1
supported; a short reply, which the schema marks every flag `optional`, means every flag past it is unsupported): ANC, wind noise reduction, spatial audio,
preset EQ, custom EQ, dual connection, high-quality audio, audio sharing, game mode, touch sensitivity, touch key configuration, physical key configuration,
wear detection, find-my-earbud, prompts, maximum volume reminder, healthy use reminder, AI, charging-case screen, firmware upgrade, factory reset, sound
personalisation. PairFree reads this to gate which rows a model shows, rather than a per-model table of its own.

`0x01`'s TLV fields (outer tag, name, PairFree's row):

| Tag | Name | PairFree |
|---|---|---|
| `0x01` | batteryLevels (nested TLV `0x01`/`0x02`/`0x03`) | the shared battery rows. `batteryLevel` transform: the low 7 bits are the percentage, `0xFF` unknown, bit 7 set means charging (not shown separately; PairFree reads the percentage only, as every other brand's battery row does) |
| `0x02` | earbudFirmwareVersions (6 bytes: left major/minor/patch, right major/minor/patch) | the shared firmware row, `left.major.minor.patch` and `right...` together when they differ |
| `0x03` | headphoneBluetoothName | not read; checked: Android already names the paired device, so a second name field adds nothing a screen uses |
| `0x04` | headphoneEqMode (`headphoneEqModeEnum`, 13 presets 0x00-0x0C plus `0xA0` custom) | the Sound tab's current preset, or "custom" |
| `0x05` | headphoneKeys (nested TLV, 16 `keySlot01`..`keySlot16`) | the 16 physical-key rows (section 5): the slot order matches `setPhysicalKeyConfiguration`'s 16 fields exactly, so PairFree reads this straight onto those rows |
| `0x06` | gameModeEnabled | the game mode switch |
| `0x07` | promptSettings (nested TLV: `0x01` language, `0x02` volume) | the two prompt rows |
| `0x08` | ancMode (`ancModeEnum`: 0 off, 1 anc, 2 transparency) | the shared `Command.ANC_MODE` |
| `0x09` | audioSharingEnabled | the audio sharing switch |
| `0x0A`/`0x0B` | twsSupported, twsConnectionState | not read; checked: PairFree already knows it is talking to a pair over one classic link, and no screen needs this |
| `0x0C` | headphoneFirmwareCrc | not read; checked: no screen in the app's own UI, or PairFree's, shows a firmware checksum |
| `0x0D` | appConnectedEar | not read; checked: single-link control, not a binding choice any screen offers |
| `0x0E` | spatialAudioEnabled | the spatial audio switch |
| `0x0F` | dualConnectionEnabled | the dual-device switch |
| `0x10` | connectedAudioDevices (nested, two MACs/codec/name) | not read; checked: the earbuds' own address list is other people's devices, same rule as every brand's paired-device list (`docs/DESIGN.md`, report masking) |
| `0x11` | highQualityAudioEnabled | the high-resolution audio switch |
| `0x12` | chargingCaseBluetoothMac | not read; checked: a MAC with no screen of its own anywhere in the app |
| `0x13` | ancDepth (`ancDepthEnum`: 0 adaptive, 1 light, 2 medium, 3 deep) | the noise-cancelling depth choice, shown while ANC is on |
| `0x14`/`0x15` | leftEarbudRinging, rightEarbudRinging | the shared `Command.FIND_LEFT`/`FIND_RIGHT` |
| `0x16` | earbudCaseState | not read; checked: no screen, in UGREEN's app or PairFree's, shows which earbud is in the case |
| `0x17` | windNoiseReductionEnabled | the wind noise reduction switch |
| `0x18` | headphoneCapabilities (bitmap) | not read; checked: `0xFE`'s own struct already gates every row this bitmap would |
| `0x19` | wearDetectionMode | the wear detection choice |
| `0x1A` | aiFunctions (nested TLV, 3 switches) | the three AI switches |
| `0x1B` | customEqBands | the custom curve's gains, mapped onto the 8 fixed bands of section 6 by frequency (a band the earbuds answer with that is not one of the 8 is dropped) |
| `0x1C` | touchSensitivity | not read yet; checked: see section 7's needs-report item `ugreen-touch-sensitivity-levels` |
| `0x1D` | maximumVolumeReminderEnabled | the maximum volume reminder switch |
| `0x1E` | healthyUseReminder | the healthy-use-reminder choice |
| `0x1F` | adaptiveAncLevel | the noise-cancelling custom level, sent and shown alongside the depth choice |
| `0x20` | productColor | not read; checked: a factory colour, not a control any screen offers |
| `0xFF` | maximumTransferPacketLength | not read; checked: PairFree's frames are small enough that this never matters |

## 4. Writes

Each write is a single tlv_write command whose fields are exactly `0x01`, `0x02`... in the order the schema gives (every field name and tag above is quoted
straight from the schema, not inferred): `0x02` setHeadphoneEqMode, `0x03` setDualConnectionEnabled, `0x04` setEarbudRinging, `0x05` setGameModeEnabled, `0x06`
setAncConfiguration (mode, depth, custom level together), `0x07` setTouchKeyConfiguration (8 fields: left/right short/double/triple/long), `0x08`
setHighQualityAudioEnabled, `0x09` setPromptLanguage, `0x0B` setPromptVolume, `0x0C` setSpatialAudioEnabled, `0x0D` setWearDetectionMode, `0x0E`
setPhysicalKeyConfiguration (16 fields, the same order as `0x05`'s read), `0x0F` setAudioSharingEnabled (switch, connection count, and a MAC to drop which
PairFree never sends), `0x10` setWindNoiseReductionEnabled, `0x14` setAiFunctions (3 fields together), `0x18` setAiRecordingEnabled, `0x19`
setMaximumVolumeReminderEnabled, `0x1A` setHealthyUseReminder. `0x0A` resetHeadphones is factory reset, `headphoneResetRequestEnum`'s only value; sent only from
the Restart/reset action's own on-screen confirmation (Hard rules).

The key actions (`headphoneKeyActionEnum`, shared by the 8 touch and 16 physical slots) are: none, call back the last number, voice assistant, previous track,
next track, volume up, volume down, play/pause, toggle game mode, toggle ANC, switch EQ preset, answer/hang up, spatial audio, AI conversation (hold to talk, release
to end), AI continuous chat, AI recording, and music mode (the app's own note: "classic / bass boost / spatial").

Touch keys have no matching read anywhere in the schema (`0x05`'s 16 slots line up with the 16 *physical* key fields exactly, one for one; there is no sixteenth
or eighth field left over for touch). PairFree's 8 touch-key rows are shown with no current value (`Setting.Choice(value = null, ...)`, which the row model
supports for exactly this case) until the user sets one, rather than guess a mapping the sources do not give.

## 5. Capability-marked commands the schema itself calls unverified

Sixteen of the 29 commands' own `note` fields read, verbatim (translated): "partial-coverage review candidate, depends on a local unpublished engine extension...
not registered, not verified on real hardware" — UGREEN's own documentation, not PairFree's: `0x02`, `0x05`, `0x08`, `0x09`, `0x0A`, `0x0B`, `0x0C`, `0x0D`,
`0x10`, `0x12`, `0x14`, `0x17`, `0x18`, `0x19`, `0x1A`, `0x1C`. All sixteen are the single- or few-field switches and choices; none of the richer multi-field
commands (ANC, the two key tables, dual connection, ringing, audio sharing, EQ mode select, save/delete custom EQ) carries this note, which reads like a marker
the schema's own authoring pipeline stamps on entries filled in mechanically from the underlying Tuya "Thing" property model rather than hand-checked against a
live device log, not a claim that the feature does not exist. PairFree still builds every one of them from the schema's declared TLV layout (the strongest
available source for this brand), but this is exactly the kind of command a device report is most useful for.

## 6. Equalizer

Thirteen named presets (`headphonePresetEqModeEnum`): Classic, Jazz, Electronic, Pop, Classical, Rock, Bass Boost, Treble Boost, Music, Outdoor, UltraBass, Movie,
Game (`setHeadphoneEqMode`, `0x02`). PairFree builds these in full, gated by `0xFE`'s `presetEqSupported` flag.

The custom curve (`saveCustomEq`, `0x15`; `deleteCustomEq`, `0x16`; preview, `0x1B`/`0x1C`) lets the user pick each band's own centre frequency (2 bytes,
big-endian Hz) and a gain level (1 byte, `0x00`-`0x0C` for -6..+6 dB), up to 10 bands. The schema's own fields carry no default array (`saveCustomEq`'s field
has only `itemSchema`, `minItems` and `maxItems`), so **built this pass** (data/completeness.json, `ugreen-custom-eq-default-bands`, now `built`) from the
React Native bundle's control flow instead of the schema: `assets/headphones.bundle`, decompiled whole with hermes-dec's `hbc_decompiler.py` (the bytecode
magic `0x1f1903c103bc1fc6`, version 96, is in hermes-dec's supported list), holds `EqualizerHandler.generateCustomEqualizer`, which builds a new custom
equalizer from two constants: `DEFAULT_FREQUENCY_LIST` (`['62', '250', '500', '1K', '2K', '4K', '8K', '16K']`, i.e. 62/250/500/1000/2000/4000/8000/16000 Hz)
and `DEFAULT_DB_VALUES` (eight zeros) in the same module that also gives `MAX_DB`/`MIN_DB` as 6/-6, matching the schema's own range exactly. No code path
anywhere in the decompiled bundle lets the user move a band's own frequency (every `fcList` read found is read-only, migrating a saved curve back onto
`DEFAULT_FREQUENCY_LIST` when it does not match 8 entries): PairFree's custom EQ is a graphic equalizer on these 8 fixed bands (`UgreenSession.eqBandsHz`,
`eqCustomFrames`), not a parametric one, since the app itself never offers moving a band. The earbuds' own report of the curve (`0x01`'s field `0x1B`,
section 3) is now read back the same way. `0x16` (clear the saved custom curve) is wired as its own action once the mode reads `0xA0`.

## 7. Never sent, and what else is left for a report

`0x0A` resetHeadphones (factory reset): confirmed-only, as every brand's reset is. `0x12` notifyHighQualityAudioPhone (tells the earbuds which of two
simultaneously connected phones gets the high-resolution path) is not sent: PairFree controls one phone at a time, and `0x08` already sets the switch for the
connecting phone, so the field this command adds (a second phone's MAC) never applies. `0x13` queryChargingCaseMac is not sent: `0x01`'s own field `0x12` already
carries the same byte. `0xFD` (Mimi Hearing Technologies' personalised-sound hearing test and preset) is **blocked** (data/completeness.json, `ugreen-mimi-personalisation`):
its preset is a hash Mimi's own closed algorithm computes from the test's raw results (`prepareMimiPreset`/`mimiPresetHash`/`commitMimiPresetHash`), which nothing
in this app bundles in readable form; checked: `com.ugreen.mimi`'s class list and the `mimi` command's own fields in the schema.

**Needs a report** (data/completeness.json): `ugreen-touch-sensitivity-levels` — `setTouchSensitivity` (`0x17`) writes one raw byte with no enum and no documented
range; the real app's slider almost certainly offers a few named steps (low/medium/high) rather than the full 0-255, and which bytes those are is not in the
schema. `ugreen-red-security-mode` — section 2 above.
