# vivo and iQOO: protocol notes

Source: com.vivo.vivotws 2.2.41.9-224109 (every split of the APK, read with jadx). There was no research pull request for this brand: the owner supplied the
app's own reference APK directly. The package is vivo's dedicated TWS earbuds app, which also drives iQOO- and JOVI-branded earbuds (the same company). No
open-source project covers vivo's or iQOO's earbuds (docs/UPSTREAM.md: nothing to record). Nothing here has been tried on any device.

## 1. How PairFree tells which earbuds take which

The app's own per-model table, `assets/tws_config.json` (44 entries: model id, name, per-model feature flags, vivo's internal project codes for the earliest
models), has no Bluetooth name field at all; the app pairs through Android's Fast Pair flow and keeps the model by its Fast Pair model id, not by matching the
advertised name. PairFree instead matches the catalogued model names in `data/vivo/commands.json` (`models`, built from `tws_config.json`'s product names) and,
as a fallback, the brand words "vivo", "iQOO" and "JOVI" in the Bluetooth name (`data/identify.json`), the same pattern Walker's and HOCO use for a product the
table does not list. No dedicated GATT service is used for identification: the one BLE service the app has (below) is for Fast Pair bonding, not for recognising
an already-paired device.

## 2. The channel

The control channel is classic Bluetooth RFCOMM at the GAIA custom service UUID `00001107-d102-11e1-9b23-00025b00a5a5`, the same UUID this codebase's other
GAIA-over-RFCOMM brands use (Jabra's `GAIA_SERVICE`, OnePlus' `SECOND_SERVICE`, Fairbuds XL's `SPP`): vivo's own Bluetooth LE characteristic
(`00000838-d102-11e1-9b23-00025b00a5a5`, service `00000837-0000-1000-8000-00805f9b34fb`, class `Fa.a`) shares the identical custom base, which is the strongest
evidence this is genuine Qualcomm/CSR GAIA heritage rather than a guess; `VivoAdapterService.java` also imports Qualcomm's own
`com.qualcomm.qti.libraries.assistant.AssistantManager`, a GAIA-based voice-assistant library. That BLE service and characteristic are used only for an initial
Fast-Pair-style bonding handshake (`Ba.i`, `Ba.g`, `A4.t`: `createBond`, `setPairingConfirmation`, `setPin`, opcodes `0x82`/`0x83`/`0x84`), never for settings;
PairFree never opens it.

## 3. Frame layout

The inner packet (class `V5.b`, whose own `toString()` prints `"V1V2Packet{...}"`) is read byte for byte: a vendor id (2 bytes, big-endian: `0x001B` for vivo's
own commands, `0x000A`, Qualcomm's standard GAIA vendor, for a small negotiation the app also sends), a command number (2 bytes, big-endian, with the ack bit
`0x8000` set in a reply), then the payload. That four-byte-plus-payload layout is confirmed independently by a second, unrelated sub-protocol on the same
vendor (theme/tone transfer, `G9.a`/`I9.a`/`F9.c`: request `612`, response `612 + 32768`).

The outer serial envelope wrapping that inner packet — a start byte, a version byte, a flags byte and a length byte — was **not** read in vivo's own code this
pass: `V5.b` only builds the inner four bytes and the payload, and the lower transport that frames it on the classic channel sits behind R8-obfuscated glue
(`p325y8.b`'s `k`/`m`/`l` send helpers call into classes this pass could not resolve in the time available). `VivoPacket.kt` uses the plain GAIA v1/v2 envelope
every other GAIA-over-RFCOMM brand here uses on the same service UUID (`FF`, a version byte, flags `0`, a one-byte payload length, as Sennheiser's
`Gaia3Packet` documents for "the products' own app sends nothing else on classic Bluetooth"), which is an inference from the shared transport, not a read byte.
**A device report is the only way to confirm this envelope**; data/completeness.json's `vivo-envelope` item tracks it.

Whether the vendor-27 reads below answer without first sending the vendor-10 (`0x000A`) negotiation `VivoDataHandlerHelper.b(int)` also sends (indices that
resolve to commands 768/769/770, which match Qualcomm's standard `GET_API_VERSION`-style negotiation word) is also unconfirmed. PairFree sends the vendor-27
reads alone rather than guess the negotiation's payload; checked: `VivoDataHandlerHelper.b(int)`'s indices 1 to 3 and the obfuscated call targets beyond them,
which R8's class merging made unresolvable this pass (`vivo-negotiation`).

## 4. Commands (`data/vivo/commands.json`)

Every command id comes from `EarbudSettingsFetcher.fetchEarbudsSettingsFromCommand(String, String)`, a `switch` on the hash of the named setting ("set_..." /
"get_...") that resolves to a flat GAIA command number, cross-checked against the batch of reads `VivoDataHandlerHelper.b(int)` sends on connect. The table
below was found independently, and confirmed, by one pattern repeated for every pair: **a command's GET is its SET plus 256** (for example
`set_hearing_protection_switch` = 338, `get_hearing_protection_switch` = 594).

| Row | GET | SET | What |
|---|---|---|---|
| Noise control mode | 560 | 304 | Off (0), Noise Cancelling (1), Transparency (2) or Adaptive (4): `S8.b` (`NoiseInsertHandler`) accepts exactly these four values; `strings.xml`'s `tws_noise_close_bt` / `_reduce_bt` / `_thorough_bt` / `_auto_bt` name them in this order. |
| Noise cancelling depth | 524 | 268 | Mild, Standard, Balanced or Deep, while the mode above is Noise Cancelling (`getReduceNoiseModelConfig`; `strings.xml`'s `tws_noise_reduce_low_new` / `_standard_new` / `_balance_new` / `_heigh_new`). |
| Hearing protection | 594 | 338 | Lowers the volume automatically after long listening. |
| Low latency gaming mode | 593 | 337 | Shortens audio delay for games. |
| Wear detection | 515 | 259 | Pauses playback when an earbud is taken out. |
| Drop alert | 633 | 377 | Warns the phone when an earbud is dropped (`tws_config.json` feature `drop_reminder`, seen on the Buds Clip). |
| Automatic left/right detection | 632 | 376 | Either earbud works on either side (feature `left_right_auto_adapt`, the Buds Clip). |
| Adaptive volume | 620 | 364 | Volume follows ambient noise (feature `volume_auto_adapt`, the Buds Clip). |
| Wind noise reduction | 606 | 350 | Weakens noise cancelling and transparency in windy conditions. |
| Single-earbud noise cancelling | 637 | 381 | Keeps noise cancelling on with only one earbud worn (feature `single_ear_anc`, the Buds Ultra). |
| Conversation awareness | 621 | 365 | Lowers music and opens transparency when the wearer speaks. |
| Speech detection | 622 | 366 | A second conversation-awareness switch the app keeps apart from the one above (`getSelfSpeechRecognitionOpen`); no screen of its own was found, so PairFree shows it alongside. |
| Quick voice assistant | 581 | 325 | Wakes vivo's Jovi assistant from the earbuds (feature `jovi_voice`). |
| Spatial audio | 569 | 313 | On or off (`S8.c`, `SpatialInsertHandler`; feature `spatial_audio_3d`). |
| Stem volume gesture | 518 | 262 | Swipe the earbud stem to change volume: none (0), swipe left (1), swipe right (2), or either (3) (`res/values/arrays.xml`'s `volume_adjustment_entries`/`_values`; `EarbudSettingsFetcher.receiveVolumeAdjustACK`). |
| Preferred hi-res codec | 599 | 343 | Index into `vivo_bluetooth_a2dp_codec_names`: Off (0), aptX Adaptive (1), aptX Lossless (2), LDAC (3), AAC (4), LHDC 5.0 (5) (`receiveHqCodecIndex`; `fetchHqCodecIndex` sends the GET on connect, index 37 of `VivoDataHandlerHelper.b`). |
| Audio effect preset | 536 | 280 | One of four shared presets: Standard (0), Clear voice (1), Mega bass (2), Crisp high pitch (3) (`res/values/arrays.xml`'s `tws_audio_effect_click_entries_values`/`_modified`, the prefix every per-model variant array shares; `EarbudSettingsFetcher.receiveAudioEffectAck`). Higher, model-specific values (gaming/"monster sound", cinema, signature audio, and the `16` "customized sound" value below) are left for a later pass; PairFree's picker only offers the four common ones. |

These five do not fit the single-byte table above; each has its own payload, built in `VivoSession.kt`'s composite-command path (section 6 below has the full byte layouts):

| Row | GET | SET | What |
|---|---|---|---|
| Custom sound effect ("DeepX") | 617 | 362 (save), 280 (activate, prefixed `[16]`) | Up to three named 10-band (0-100) profiles kept on the earbuds; `p126ie.a.p`/`A`, `SettingsServer` case 20. |
| Local Bluetooth MAC | 608 | — (read-only) | This phone's own Bluetooth MAC; vivo's own app has no direct way to it either, so it asks the earbuds too; `p149k9.a.d`, `getLocalMacAddress`. |
| Dual connection enable | 588 | 332 | Registers or drops this phone for multipoint: this phone's MAC (from 608) plus an enable flag; `p149k9.a`'s `set_dual_connection_enable` case. |
| Dual connection devices | 585 | — (read-only) | The other device(s) registered for multipoint, with name and connected state; `p149k9.a.handleEarbudResponse`'s `COMMAND_GET_DUAL_CONNECTION_ALL_DEVICES` case. |
| Dual connection remove | — | 333 | Forgets one registered device: its MAC plus this phone's MAC; `p149k9.a`'s `remove_dual_connection_device` case. |

Every write in the first table sends a single byte with no header (`p325y8.b.d`'s final, default case: `new byte[]{(byte) (value & 0xFF)}`); every read sends an empty
payload. **The reply is two bytes, not one**: `EarbudSettingsFetcher`'s `receiveXxxACK` methods all read the value at `bArr[1]`, never `bArr[0]`
(`receiveAncStateACK`, `receiveHearingProtectionSwitch`, `receiveVolumeAdjustACK`, `receiveHqCodecIndex`, `receiveAudioEffectAck`, and the composite commands'
own sub-type byte at `payload[1]`); `V5.b`'s incoming-frame constructor (`public b(byte[] bArr)`) shows `bArr` is exactly the payload PairFree parses, with no
extra byte removed first, so the leading byte genuinely is on the wire — standard GAIA ACK framing (`[status, ...params]`) that the SET side never carries.
PairFree reads `payload[1]`, not `payload[0]` (`VivoSession.feed`); this was wrong (read `payload[0]`) until this pass found the evidence above, which would
have shown every one of this table's rows as their lowest value regardless of what the earbuds actually held. A second, fuller path exists in the app (`SettingsHelper.k.a`/`k.c`, reached only from the
`ContentProvider` other vivo system apps use, `EarphoneSettingProcess`) that builds a longer, comma-joined parameter string for the noise mode (mode, its model
config, an enhancement level and per-side volumes) and for spatial audio (mode plus a scene sub-mode once `spatial_audio_3d >= 2`); PairFree uses the simpler
path instead, since it is both the better-evidenced route (the direct command dispatcher) and the one actually fired by `VivoDataHandlerHelper`'s own
connect-time reads. The scene and head-tracking sub-modes the fuller path can carry stay out of scope; checked: `SettingsHelper.k.a`/`k.c` and the capability
gate `S8.c` reads before offering them, with no byte-level value table for either sub-mode found this pass.

## 5. Never sent

Vivo's firmware-update commands over GAIA (`N9.a`, `BoxOtaManager`: case OTA at commands 1024 to 1030) and the theme/tone transfer protocol (section 3 above):
neither is a setting PairFree offers, so neither is built at all. No factory reset, reboot or power-off command was found in the settings path this pass
reached; none is sent.

## 6. Left out this pass

- **Battery.** vivo's own app reads it from a vivo/OriginOS-platform Android system broadcast (a custom `android.bluetooth.device.action.*` intent with
  extras `left_battery`, `right_battery`, `box_battery`, `charge_state`), populated by vivo's own modified Bluetooth HAL, instead of any GAIA command; checked:
  `ud/k.java` and `p288v9/d.java` (`saveBatteryStatus`), and `VivoDataHandlerHelper.b(int)`'s whole connect-time read list, which carries no battery entry.
  `needs-report` (`vivo-battery`): only a recording or a report from a vivo phone, or a GAIA command a future firmware answers, would settle whether PairFree
  can read it another way.
- **The custom 10-band sound effect ("DeepX").** Built. `libnative-vafx.so` (`arm64-v8a` and `armeabi-v7a`, exported symbols listed with pyelftools: every one is
  `Java_com_vivo_audiofx_earadaptor_utils_{EAParamsCalc,SineGenUtil,RMSUtil}_*`, plus FIR/FFT/RMS helpers) is vivo's **EarAdaptor hearing-test** library — the
  sine-tone generator and scorer behind `HumanEarTestActivity`'s personal-sound calibration — and has nothing to do with `set_audio_effect`'s payload; the
  completeness item's earlier guess was wrong, corrected this pass. The real builder is `p126ie.a.p(SoundEffect)` ("getBytesBySoundEffect"): id (the
  trimmed hex of a `long`, 4 bytes in practice since the id is a Unix second-count) + state (1 byte) + operationType (1 byte) + ten param bytes (0-100 each,
  one per band) + nameLength (1 byte) + the UTF-8 name. `SettingsServer`'s `case 20` (`SET_AUDIO_EFFECT_WITH_CUSTOMIZED_SOUND`) shows exactly how it is sent:
  command **362** gets the full serialized bytes whenever the slot is created, renamed or edited (`operationType != 0`); command **280** additionally gets
  `[16]` (the "customized" cmd byte) followed by the same bytes when a slot is selected as active (`state == 1`); the read-back (`getCustomizedSoundEffect`,
  GAIA **617**, `VivoDataHandlerHelper.b`'s index 45) returns up to three saved slots in the fixed layout `p126ie.a.A` decodes (id 4 bytes, state 1, operationType
  1, ten params, nameLength 1, name). `VivoSession.changePreset` reproduces `case 20`'s four actions exactly (create, save/rename, select, delete), and a new
  brand-neutral row type, `Setting.Presets`, gives it a named multi-slot 10-slider editor on both Android and desktop (`vivo-custom-sound-effect`, now built);
  checked: `SoundEffect.java`, `CustomizedSoundEffectActivity.java`, `p126ie/a.java`'s `p`/`A`/`l` methods, `SettingsServer.java` case 20, `d.java`'s and
  `o.java`'s `onClick` handlers (which actions call save, activate or both), and `Cb/n.java`'s delete-confirmation path.
- **Touch gestures.** Built. `set_long_press`/`set_triple_press`/`set_headwear_list_press` share GAIA 561 (read) / 305 (write) with a sub-type byte (5/6/7,
  `p325y8.b.b`'s indices 24/33/47); double-click is its own command (514/258); and a fifth, previously unknown command — the touch quick-action bitmask
  (592/336: reject calls, answer/hang up, play/pause, call recording, photo, `Mc/a.java`'s `ButtonPreferencesController`) — was found and built in this pass
  too. The action tables came from `res/xml/touch_operation_new_layout.xml` and `res/values/arrays.xml` (`long_press_entries_values_*`,
  `triple_click_press_values`, `double_click_entries_values_*`, `head_wear_*_click_press_values`), with labels from `strings.xml`.
- **Dual connection (multipoint).** Built, for registering, listing and forgetting a device. `set_dual_connection_enable` is GAIA **332**, a 7-byte write: 6
  bytes of the phone's own Bluetooth MAC address (vivo's app has no direct way to it either — as a non-system "third app" it falls back to asking the earbuds
  for it over GAIA **608**, `getLocalMacAddress`, empty payload, cached in `p149k9.a`) then 1 byte to enable (1) or disable (0). The other device(s) registered
  come from `get_dual_connection_devices`'s list, read with GAIA **585** (`p149k9.a.handleEarbudResponse`'s `COMMAND_GET_DUAL_CONNECTION_ALL_DEVICES` case:
  status, a count, then each device's MAC (6 bytes), class of device (3 bytes), connect state (1 byte) and a length-prefixed name), and one is forgotten with
  GAIA **333** (`remove_dual_connection_device`'s case: the target's MAC plus this phone's MAC, 12 bytes). A new brand-neutral row type, `Setting.DeviceList`,
  gives this a device-list screen on both Android and desktop (`vivo-dual-connection`, now built). Left out of this pass, as UI/UX chrome beyond what
  registering, listing and forgetting a device needs: GAIA **330** (`set_devices_state`, a full list resync the app also sends), the unsolicited **587**/**589**
  connect-result notifications, and the app's 12-second connect-timeout/retry state machine (`p149k9/a.java`'s `m(String,String)`/`handleMessage`) — none of
  which changes what PairFree can register, show or forget. Checked: `Ra/m.java`, `SettingsServer.java` (the `set_dual_connection_enable` handler building the
  7-byte frame and the `case` labels for the device-list IPC strings), `p149k9/a.java`'s local-MAC fallback and `handleEarbudResponse`'s reply layouts, and
  `com/vivo/tws/bean/DualConnectionData.java`'s `Device` constructor; `hq_codec_index` and `volume_adjust`, named alongside this in the earlier pass, are
  resolved and built (section 4's table) and no longer belong here.
- vivo's ear-temperature sensor (seen in other vivo wearables' code) is **not applicable**: no model in `tws_config.json`'s 44-row feature table lists it.

## 7. What rests on the code alone

The outer serial envelope (section 3); whether the vendor-10 negotiation is required before vendor-27 reads answer (section 3); every Bluetooth name per
model, since the app identifies by Fast Pair model id rather than by name (section 1). A device report settles all of these at once.
