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

Every write here sends a single byte (the raw value above); every read sends an empty payload and takes the first payload byte of the reply. This matches the
simpler, single-scalar dispatch `EarbudSettingsFetcher` itself uses. A second, fuller path exists in the app (`SettingsHelper.k.a`/`k.c`, reached only from the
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
- **Equalizer and audio effects.** `set_audio_effect` / `set_audio_effect_with_customized_sound` (280/536) are confirmed command ids, but no readable
  Kotlin/Java builds their payload; it is suspected to live in the bundled native library `libnative-vafx.so` (present for both `arm64-v8a` and
  `armeabi-v7a`). Open, not blocked (`vivo-audio-effect`); checked: the library's presence and its exported symbol names were listed, but it was not
  disassembled this pass.
- **Touch gestures.** `EarbudSettingsFetcher` special-cases `set_long_press` (byte `5`, left, right), `set_triple_press` (byte `6`, left, right),
  `set_headwear_list_press` (byte `7`, four action bytes) and `set_touch_operation_button` (left, right) at command 305/336, so the gesture slots clearly
  exist, but the numeric action table (which integer means play/pause, next track, voice assistant, and so on) was not found in `strings.xml` or any
  resolvable adapter class this pass reached. `needs-report` (`vivo-touch-actions`).
- **Dual connection / multipoint**, `hq_codec_index`, `volume_adjust` style commands referenced in `EarbudSettingsManager`'s telemetry map but not resolved to
  a GAIA command id in the time available. `needs-report` (`vivo-dual-connection`).
- vivo's ear-temperature sensor (seen in other vivo wearables' code) is **not applicable**: no model in `tws_config.json`'s 44-row feature table lists it.

## 7. What rests on the code alone

The outer serial envelope (section 3); whether the vendor-10 negotiation is required before vendor-27 reads answer (section 3); every Bluetooth name per
model, since the app identifies by Fast Pair model id rather than by name (section 1); whether a GET's reply payload is always exactly one byte, as every SET's
is. A device report settles all of these at once.
