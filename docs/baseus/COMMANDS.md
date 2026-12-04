# Baseus audio command reference

Baseus Android 2.18.0 uses the same inner audio commands across GATT, direct RFCOMM and
wrapped RFCOMM. Start from the [per-model catalogue](MODELS.md) and choose the wire
format from the [transport notes](TRANSPORT.md). Sleep SK1 uses its own alarm protocol.
Bowie MH1 has a separate [hardware-backed reference](PROTOCOL.md).

The tables give command IDs in hexadecimal. Prepend `ba` to the request IDs. The
corresponding `aa` events contain state, capability data or write results. The number of
bytes consumed by an app handler gives a minimum for that handler. Use the actual GATT
notification boundary or the wrapped record length. Direct RFCOMM needs known lengths
and buffering for the selected model. An `aa` byte can occur inside a payload.

## Connection and identity

| Query | Event | Fields used by the app |
|---|---|---|
| `01` | Several `aa` events | Startup status. `EarphoneFunctionShowFragmentNewUI` chooses this burst with `DeviceManager.S0`. Other legacy models use individual queries. Modern panels also issue the burst. |
| `02` | `02` | `BleUtils.d` recognizes `aa 02 level0 00 level1 01`. The panel and product determine which position represents an ear or the main battery. MH1 has the captured two-pair format. |
| `19` | `19` | `status version0_be16 version1_be16`. `EarHeadSetViewModel.u` uses the first version if status is 0 or 1 or the first version is nonzero. Otherwise it uses the second. Its display takes major and minor from the high and low nibbles of byte 0 and displays byte 1 as a decimal patch, padded to two digits. |
| `27` | `27` | Battery byte for the case or main unit where that panel consumes it. |
| `90` | `90` | The last payload byte is the EQ catalogue channel. The app passes it as two hex characters. Default channel is `00` until a model-specific channel is learned. |
| | `8b` | The first payload byte `01` selects the v2 gesture editor on modern panels. The v1 and v2 asset matches are recorded separately. |

On GATT, the app enables notifications on the model's configured characteristic and
queues writes to the configured write characteristic. `HomeFragmentPresenter.o2`
requests an MTU of 251 on its default audio path. Other model branches request
different MTUs. The legacy EQ writer waits for a successful MTU callback before
sending coefficients, and its alternate path requests expansion if the first callback
is missing. PairFree should size a write to the negotiated limit and verify any
segmentation from a capture for that model. The SDK's `onCharacteristicChanged`
hands each notification to the parser and uses a matching response prefix to advance
its request queue.

## Audio and switches

These inner commands come from `EarphoneFunctionShowFragmentNewUI.Query/Setting/ResultHandle`,
`EarHeadSetViewModel`, `PanoramicSoundViewModel`, `NoiseReduceDataModel`,
`EarSoundSettingViewModel`, and the modern panel handlers. Query or expose a row when
the model profile and replies support it. Ordinary flags are `00` off and `01` on.

| Feature | Query | Write payload after opcode | Event fields or conditions |
|---|---|---|---|
| Active EQ and preset | `30` | `31 preset [channel] [coefficients]` | `aa 30` supplies active ID. `aa 31 01` confirms the write. See [EQ formats](#eq-formats). |
| Low latency | `23` | `24 flag` | `aa 23` state. Check `aa 24` then query again. |
| Wear sensing | `25` | `26 flag` | `GestureBleManager.a/b`. |
| ANC and transparency | `33`, `35` on the legacy ANC screen | `34 mode scene` | `aa 33 mode scene`. `aa 34 01` confirms and triggers `33` readback. `aa 35 01/00` reports worn/not worn to the legacy ANC popup. |
| Desktop mode | `38` | `39 flag` | `aa 38` state, `aa 39` result. |
| Ambient lighting | `40` | `41 config...` | `aa 40` state, `aa 41` result. Use the model's lamp controls. |
| Spatial sound | `42` | `43 mode` | `aa 42` mode. `aa 43 01` acknowledges. App checks the model before offering game or scene-specific variants. |
| Quick call enhancement | | `4c flag` | `aa 4b` reports state. Separate from the hardware microphone and ANC settings. |
| Rapid mode | | `50 flag` | The panels handle `aa 50` for the switch. The `4f` write in the hearing-test path has a separate purpose. |
| Wind noise reduction | `51` | `52 flag` | `aa 51` state, `aa 52` result. |
| Bass boost | `53` | `54 flag` or model-specific payload | Older mode is a flag. The newer Bass 1+ panel has a separate enhancement variant. |
| Low-frequency enhancement | `55` | `56 value` | Legacy switch uses `00/01`. Keep separate from `53/54`. |
| Legacy dual connection | `57` | `58 flag` | `aa 57` state, `aa 58` result. |
| Enhanced battery life | `6c` | `6d flag` | Inspire XP1's EQ path waits for the `aa 6d` response as part of switching modes. |
| LDAC | `74` | `75 flag` | Switching can reconnect Bluetooth. |
| LHDC | | `77 flag` | Separate from LDAC. The app can gate EQ by the active codec. |
| Sleep helper | `78` | `79 flag 00` | `aa 78` state. The timer itself is scheduled by the phone. |
| Left/right balance | `7a` | `7b value` | `aa 7a` uses value minus 100. The APK slider spans -10 to +10. `aa 7b` gives the result. |
| Dynamic sound panel | `91` | `92 mode [strength]` | `aa 91 mode [strength]` and `aa 92 result`. |
| Hearing protection | `93` | `94 flag limit` | `limit` is a dB value. `ff` selects 85 dB when enabled and is also used for the disabled write. |
| Smart multipoint switch | `96` | `97 flag` | Separate from `57/58`. See [peer controls](#smart-connection-peers). |
| Find sound | | `10 target flag` | Target bytes `00`, `01`, `02` are sent by the corresponding left, right and both paths. `01` flag starts sound and `00` stops. The map can come from phone-side location. |

For ANC, `NoiseReduceDataModel.n` encodes normal `00`, cancellation `01`, and
transparency `02`. A mode of 11 in its newer UI is converted to cancellation before
encoding. Cancellation gets a scene or strength byte and uses `ff` if unspecified.
Transparency uses a positive transparency scene where the panel supplies one, otherwise
`ff`. Normal normally uses `ff`. Legacy `NoiseReducePopWindow` passes the selected
mode and scene directly to `BleCommandUtil.k`. Preserve the model's panel choice here.
Scene assignments differ even when the opcode pair is identical.

| Model | ANC scene codes exposed by PairFree |
|---|---|
| Bowie MC2 NC | `68` adaptive, `6c` traveling, `01` to `03` custom strength |
| Inspire XP1 | `68` adaptive, `65` commute, `66` indoor, `67` outdoor, `01` to `05` custom strength |
| Bowie H2 | `69` mild, `6a` deep |
| Storm 1 | `68` adaptive, `69` mild, `6a` deep |
| Storm 3 | `68` adaptive, `6b` normal |
| Bowie 30 Max, Bowie 35 Max, Bowie H1s Pro | `65` commute, `66` indoor, `67` outdoor |
| Bowie MH1 | See the [dedicated protocol](PROTOCOL.md). |

The full model-to-scene table lives in `BaseusAnc.kt`, based on
`NoiseReduceDataModel.f` and `DeviceManager.l`. The APK allows strengths 1 to 3
on Bowie MC2 NC, Bass BS2 NC, BH1 NC Lite and EH10 NC Lite. Other mapped editors
use 1 to 5 or 1 to 10. Extended `AA 33` replies carry format
`mode ancScene [transparencyType [customStrength]]`. The app passes a positive
`transparencyType` into the `BA 34 02` write. PairFree can preserve that reported
value when reselecting Transparency.

## Lighting and dynamic sound

`LampEffectsManager` and `LampEffectsDataMode` use `ba 40` to request the state
and accept `aa 41 01` after a write. The active lighting mode comes first in `aa 40`
and `ba 41`. The other fields in these two packets follow the same layout.

| Model | Mode IDs | Fields after mode |
|---|---|---|
| AeQur G10 | `00` off, `01` on | Preset `00` to `03` |
| AeQur GH02 | `00` off, `01` custom | Color index `00` to `04`, pattern `00` solid or `01` breathing |
| AeQur N10 | `00` default, `01` custom | Color index `00` to `07`, pattern `00` solid or `01` breathing |
| AeQur DS10 | `00` default, `01` custom | Color index `00` to `07`, brightness `00` to `14` |
| AeQur 30 Air and VO20 | `00` default, `01` custom, `02` off, `03` smart | Color index `00` to `07`, pattern, brightness `00` to `14` |

For a non-custom or off write, the fields after mode take `ff`. G10's four presets
are ice blue breathing, ice blue solid, orange breathing and orange solid. N10
forces pattern `01` for color 7. The 30 Air and VO20 use `00` for color 7.

`DynamicSoundLayout` maps `00` to Off, `01` to Bass and `02` to Dynamic.
`SoundEffectsManger` exposes bass strengths 1 through 3 when `aa 91` also
reports a strength byte. This applies to Bass BP1 Pro, Bass EP10 Pro and Bowie
M3s. PairFree uses the matching `ba 91` query and waits for the state reply
before offering `ba 92` writes. The query and optional reply byte need a
hardware capture. The `7a/7b` flow sets left/right balance independently.

## Gestures

The [model data](../../data/baseus/catalogue.json) preserves editor layout choices,
action IDs, defaults and mutual-exclusion rules. Match the current assignments from
firmware before rendering or editing them.

| v1 slot | Gesture | Typical write |
|---|---|---|
| `00` | Double press | `ba 22 00 left right` |
| `01` | Triple press | `ba 22 01 left right` or a duplicated shared action |
| `02` | Long press | `ba 22 02 left right` |
| `03` | Single press | `ba 22 03 left right` |
| `04` | Additional long-press action | `ba 22 04 left right` where used by `GestureBleManager.f` |

`ba 21 slot` requests a v1 assignment. `GestureShowViewModel.E` requires at least
`aa 21 slot action0 action1`. It uses action0 for shared layouts and reads both for
split layouts. A one-side write places `ff` in the untouched action field. The shared
writer puts the same value in both. The legacy editor uses `DeviceManager.i1` to
allow split triple press on selected models, including Baseus Eli Sport 1.

The usual v1 IDs are `00` none, `01` play/pause, `02` previous, `03` next, `04`
assistant, `05` low latency, `06` noise mode, `07` spatial sound, `09` rapid mode,
`0a` lighting, `0b` volume up, `0c` volume down, `0d` bass boost and `0e`
sleep helper. The model's action list is the authority for whether an ID is assignable.
The v2 wire commands are `8c/8d` for button, layout and action and `8e/8f` for child
choices. `ba 8e button slot action` reads the active child list. `aa 8e` adds a
count byte and that number of values. `ba 8f` writes the same count and values.
ANC cycle action `06` uses `00` Off, `01` ANC and `02` Transparency, with a minimum
of two modes. Shutter action `12` uses `00` for immediate and `01` for delayed.
The v2 assignment query can use `ff` for the layout. See [transport gesture details](TRANSPORT.md#gesture-commands).

## EQ formats

The default app query is `ba 30`. The editor treats the remainder of `aa 30` as a hex
preset identifier. The generic curve writer in `EarEqDefaultRegulationPresenter.o/w`
uses `ba 31 id` followed by eight bytes per row:

| Field | Encoding |
|---|---|
| Centre | u16 LE, Hz |
| Gain | u16 LE, truncate `120 + 10 × gainDb` |
| Q | u16 LE, truncate `10 × Q` |
| Filter | One byte type, then `00` |

The draft command for `+1 dB` at 100 Hz, Q 1 and type 1 begins
`ba 31 65 64 00 82 00 0a 00 01 00` followed by the other rows on MH1. The custom ID is
101 decimal in the shared editor. Model-specific grids and firmware support still apply.

`DeviceManager.n0` makes the editor send preset ID alone on **Bowie 30 Max and Bowie
H1s Pro**. **Baseus Storm 1** sends separate curves with `00` and `01` immediately after
the preset ID from the legacy editor. Its second bank comes from a separate data
segment. These writer branches take precedence over generic curve encoding.

`EarEqDefaultRegulationPresenter.c` loads a per-device EQ cache or a built-in fallback
catalogue. When the app requests `/app/category/getModelParams`, the returned
`dictSort` is the preset ID. It splits `description` into UI metadata and curve banks
using `#`. Each bank uses `|` between filters and `Hz/Q/gain/type` inside a filter.
The Android editor uses firmware version and channel where its entry point supplies
them. Keep fallback curves distinct from returned model-specific curves.

The [derived preset table](../../data/baseus/eq-presets.json) covers 123 APK models with
a static EQ row at the public US default selector, channel `00` and an empty version.
Eighty-nine returned presets. The response was empty for the other 34. The table stores
eight-byte coefficient rows and separately identifies the 12 APK fallback presets. Each
model entry points to a profile by zero-based index. A null profile means the default
request returned no presets.

Eighty-three models yielded at least one first bank that fits the generic encoder.
Some curves use gains below -12 dB or negative values in the Q field. The app's encoder (`EarEqDefaultRegulationPresenter.o`) leaves such a
field out of the row, which then has 6 bytes; PairFree sends the same (a known bug of the app, see IMPLEMENTATION.md). Two banks have a nonnumeric row.

The same public request with MH1 firmware 1.0.18 returned the same seven presets as the
default request. Encoded filter rows reproduce all seven packet examples from the
collaborator archive. The no-version legacy request also returned no EQ presets for
Baseus Eli Sport 1, Bowie 35 Max, Bowie WX5 Pro and Storm 5 on the US and China hosts.
A hardware channel reply or a vendor-app EQ write is needed to confirm per-model curves
there.

## Smart connection peers

`SmartConnectionViewModel` uses these commands on the capable models.

| Query or write | Event payload used by the app |
|---|---|
| `ba 3b` | `aa 3b capability revision`. First byte `01` enables the peer-management path. |
| `ba 3c flag` | `aa 3c result`. Controls the pairing mode. |
| `ba 3d operation peer[6]` | `aa 3d operation peer[6] status result`. `01` connects a saved peer, `02` disconnects, `03` forgets. A result of `01` with status `01` is still in progress. |
| `ba 3e` | Each nonempty `aa 3e` record has two header bytes, slot, state, one reserved byte, peer address, name byte length and UTF-8 name. The second header byte gives the total record count and slots are numbered from one. Zero count means an empty list. A state of `01` marks a connected peer. |
| `ba 96`, `ba 97 flag` | Read and write the smart connection toggle. |

`SmartConnectActivity.M1` starts pairing when there is room for another device.
On an `AA 3C 01` result the vendor app directs the user to the other device's
Bluetooth settings. PairFree offers a Stop pairing action after a successful
start and refreshes the peer list after either acknowledged write.
The app routes the older dual-connection switch independently.

## SoundFit

The hearing-test workflow uses `MimiLogicViewModel` and has its own state machine.
`ba 5b` checks support. `ba 4f 00/01` toggles SoundFit and `aa 4f` reports the result.
The `AA 4E` handler takes the last byte as the current switch state and updates
the app's saved per-device setting. The triggering query has not been identified
in the app's literal writers. `AA 6A` is handled by the cap-cleaning reminder and
provides no SoundFit capability evidence.
The profile transfer path builds `ba 4d index total_length_be16 chunk`. It counts chunks
from one and sends the total payload byte length in each message. `aa 4d` carries the
chunk index and result. The app obtains the profile through its hearing-test and account
flows. `MimiAuthManager` authenticates SDK users, including the anonymous flow,
and `HTENativeWrapper` reaches the test engine in the ARM64 split. The control
profile and its Baseus binding are separate from EQ coefficients. PairFree
offers the local switch only on sessions that reported both support and an
enabled profile through `AA 4E 01`. It records an acknowledged change locally
for that connection.

## Capabilities still tied to firmware

The modern panels enable some rows only after replies, including SoundFit, hearing
protection, extended gestures, and some spatial modes. The common table gives the
commands that the app actually calls on those paths. A row in an app layout can
disappear or gain settings after capability replies. Build with the model-specific
gates and a narrow allowlist. Keep pairing, sleep, find sounds, and resets distinct
from read-only discovery. The [priority model notes](PRIORITY_MODELS.md) document the
five GATT names still requiring service discovery.

## Added 2026-11-29 (Baseus 2.18.0)

| Setting | Read | Write | Notes |
|---|---|---|---|
| Find earphones | | `10 side on` | Side 00 left, 01 right (`FindEarPhoneActivity`); offered on the models whose layout lists Find device. The app also sends side 02 for five models it rings as one, none of which lists Find device, so PairFree never sends it. |
| Rapid mode | `49` | `50 flag` | The mode that uses an adapter for lower delay; reply and write read as other switches. |
| Left and right adaptation | `3F` | `4A flag` | `EarPhoneSettingV2Activity`; the models in `DeviceManager.M0`. `01` is on. |
| Ear tip use | `6A` | `6B 01` resets | Four bytes of seconds (`EarCapCleaningActivity`); the reset asks first. Models: Bowie M2s Pro (layout id 5) and Bowie MP1. |

| Transparency kind | `33` third byte | `34 02 01` full, `34 02 02` voice | Shown while the headphones report 1 or 2 (`cl_clean_selector`). |
| Quick call | `44`, `46` | `45 flag`, `47 digits` | One byte per digit, 0 to 9. The number stays out of the device report. Models with the settings page. |
| Hearing break reminder | `A1` | `A2 flag` | `HearingHealthActivity`; models with hearing protection. |
| Quiet hours for it | `A3` | `A4 flag h m h m` | Start then end; `FF FF FF FF` when switching off. |
| Personalised noise cancelling | `7C` (`02` never measured) | `7D flag`; `7F 01` measures | `7F 01` acknowledges, `7E 01` arrives on success and the app then sends `7D 01`. The newer earbud screen's noise models. |
| High-resolution codec | `48` | | `0A` while it plays; the equalizer screens then refuse to write, and so does PairFree. The models in `DeviceManager.U`. |
| Clock | | `63` + Unix seconds, four bytes, low first | The headphones with a screen (`DeviceManager.g1`), sent on connecting. |

Not sent, each in the registry (`data/completeness.json`) with what was read:

- `37`: restores the default controls, a reset.
- `4B`/`4C` ("Call Enhancement") and `77` (the older screen's LHDC switch): the app defines the rows and never shows them.
- `59`, `60`: the screen's wallpaper; Baseus' public list for the three headphones with a screen is empty (fetched 2026-11-29).
- `70` to `72`: a broadcast switch the app drives around its firmware update.
- `1A` to `1C`: firmware update.
- `4D`, `4F`, `5A`, `5C`, `5F`: the Mimi sound profile, which needs sign-in.
- `2A` to `2E`, `2F`, `5D`, `6E`, `6F`: AI chat, translation and recording, which use the phone's microphone. `BA FE 01` and `BA FE 00` select the AI platform (the app's `PLATFORM_BASE` and `PLATFORM_XIMA`), `2F` is the AI call's code (`AI_CODE_2F`).
- `9A`, `9B`: the app ignores the reply.
- `8A`: the device identification code (an IMEI-and-code text) the app reads to identify the product to its own server; PairFree contacts no server.
- `5E`: `BA 5E 01/00` tells the headphones whether the app has the panoramic sound demo video; no setting (the panoramic sound itself is `42` and `43`, built).

`data/baseus/opcodes.json` holds the app's two opcode lists, and `GapAuditTest` checks that every opcode in it is sent by a session or explained in `data/unused_ids.json`.
- `35`: the older noise pop-up's strength read; PairFree takes the strength from `33`.
- `03` to `17` apart from `10`: other Baseus products (mice, styluses, a pet fountain, trackers), or pairing.

None of these has been tried on real headphones.
