# Dell Audio Bluetooth protocol

## Scope and evidence

Dell Audio Android 1.2.0, build 89, package `com.dell.dellaudio`. The supplied XAPK has SHA-256 `5b9e497c7eea40b0bda9b37e6d2cf4d29953fb479afbfa9e575a74bbc9b7e9b1`. The base APK has SHA-256 `053b5f4943c85a5b82391df7696b85bb4e4ecac337eca40ee57024c08716eef9`. The base contains the only DEX and the Flutter assets. The XAPK also carries the ARM64, English, Simplified Chinese and mdpi splits. The ARM64 split has the Flutter AOT snapshot and Airoha native ANC (three variants), hearing-assistance and PEQ libraries. JNI, Flutter engine and AndroidX libraries provide infrastructure.

Read the base DEX with JADX 1.5.6. Read the Dart 3.11.5 snapshot with Blutter and cross-checked stripped Dart functions against ARM64 instructions and the Dart object pool. The app's Android plugin uses Pigeon. The Flutter layer chooses the product, delegates standard settings to Airoha and builds typed custom RACE frames where necessary. App resources carry guides and product images. No detached product configuration was needed for the catalogue. DLLs or protocols of Dell's separate desktop application and USB dongles are outside this mobile APK's control routes.

The app's native product enum and LE product ID switch independently enumerate [nine models](MODELS.md). Dell's public mobile help page names five. Its current headset guide also documents the WL327, WL527 and WL727. [Dell Audio mobile help](https://www.dell.com/support/kbdoc/en-us/000222464/what-is-dell-audio), [Dell headset guide](https://www.dell.com/en-us/learn/products/lp/audio-headset-buying-guide).

## Link and discovery

| Route | App evidence and wire | PairFree |
| --- | --- | --- |
| Classic EDR | RFCOMM service `00000000-0000-0000-0099-AABBCCDDEEFF` from the SDK default in `U0.c` and `W0.d`. | Opens the Airoha service of the paired product. |
| BLE and LE Audio control | SDK maps both transport variants to GATT service `5052494D-2DAB-0341-6972-6F6861424C45`, phone-write `43484152-2DAB-3241-6972-6F6861424C45`, device-notify `43484152-2DAB-3141-6972-6F6861424C45`. DEX `W0.b`, `Y0.h`, `p013c1.c`. | Opens the Airoha service on the paired LE address or as a fallback on the Classic device's address. |
| LE discovery and dual identity | The app scans for Airoha and Dell advertisement UUIDs `00009EFC-0000-1000-8000-00805F9B34FB` and `454C4261-686F-7269-4103-AB2D4D495250`. It uses device names, cached Classic/LE pair information and product IDs, with Android Bluetooth profile checks. `H3.C0106c`, `H3.C0112i`, `H3.M` and `J3.a`. | Identifies the nine known names, their compact forms and paired `LEA-` aliases. A firmware using a separate unpaired LE identity still needs evidence for cross-address matching. |
| Box and partner | Airoha direct role queries and notifications. EB525 also has Dell-specific case/gesture traffic. The generic SDK relay is `0D00` destination query and `0D01` relay. | The agent channel read maps the two bud roles to left or right. Shared case battery notification and Dell-specific case battery polling handled. |
| Firmware update | Airoha chip-specific FOTA, LE FOTA and relay. The SDK's extended LE FOTA can change the RACE start byte to `15`. The app has its own firmware download and staging. | Firmware version read only. Firmware updates and reset excluded by project rules. |

RACE on these control links is `05 type lenLE16 idLE16 payload`. Length includes the two command bytes and excludes the first four bytes. `5A` asks for a reply, `5B` is a response and `5D` is an indication. Standard responses begin with status `00` on success. MMI `0900/0901` puts its module before status. Config `2C82/2C83` puts status before the module on replies. NV `0A00` replies start with the returned length, then data, with no separate status byte. Commands below are 16-bit IDs written in hexadecimal. Payloads are byte order on the wire.

## Reads and controls in PairFree

The product name identifies the route. Settings appear after a valid corresponding read. Chip-specific noise writes also require a recognized chip name. A generic Airoha UUID alone does not identify Dell.

| Function | Read and result | Write |
| --- | --- | --- |
| Battery | `0CD6 [role]` returns status, role and percent. Agent 0, partner 1. `0CD4` returns the agent's physical side. MMI indications 101, 102 and 103 report agent, partner and case. On EB525, empty `0CC7` also reads case percent at payload offset 6 with the high bit set. | Read only. |
| Firmware | `1C07 00` returns status, role 0, string length and firmware text. | Read only. |
| ANC and transparency | `0901 05 00` reads filter. Filters 0 off, 1?4 ANC, 5?7 and 9?14 pass-through variants in the SDK. Module `07 00` reads the signed gain in 0.01 dB. | AB1568/AB158x-family runtime `0E06 00 0B` off, `00 0A 01 00` ANC, `00 0A 09 01` transparency. Gain `00 0F i16LE` with Dell UI step 0?20 mapped to ?20 to 0 dB. Dell's SDK also persists ANC to NV key `E1E0`. PairFree uses the runtime path. |
| AI microphone noise cancellation | `0EFF`, status and a Boolean. | `0E0D [on]`. |
| Incoming call noise reduction | `0044`, status and a Boolean. | `0043 [on]`. |
| Busy light | `0023`, status and a Boolean. | `0022 [on]`. |
| Voice guidance | `0025`, status and a Boolean in the native SDK route. | `0024 [on]`. |
| Answer by lowering boom mic | `0029`, status and a Boolean. | `0028 [on]`. EB525 insertion answers use the wear word instead. |
| Wear detection and actions | `0021`, status then a 16-bit word. Bit 0 master, 1 pause media, 2 mute mic, 3 sensitivity flag, 6 earbud insertion answers (EB525). Flutter also interprets bits 4 and 5 as quick-pause state. | `0020 [wordLE]`. PairFree preserves fields it is not changing. |
| Sidetone | `2C83 07 00` reads enable. `2C83 06 00` reads 16-bit volume 0?5. | `2C82 07 00 [on]` then `2C82 06 00 [volumeLE]`. Dell suppresses sidetone while transparency is active. |
| Auto off | `002B` returns status and a little-endian word. Bit 0 enables it, minutes are in bits 2 and higher. App menu durations 15, 30, 60, 120, 240, 360 and 480 minutes. | `002A [wordLE]`. Off writes zero. Enabled writes minutes shifted left by two with bit 0 set. |
| EB525 press controls | `002D` reads the current records. Two prefix bytes followed by seven-byte records. | `002C [action 00 00 00 press type side]`. See below. |
| Playback EQ | `0A00` reads chip and PEQ audio path/subset. `0901 00 00` reads running group. Custom record gain read via `EF00` plus slot. | `0900 00 00 [groupIndex]` selects an offered preset. `0E03` applies the five-band coefficients for the current session. |

Native controls trace to `p114y3.C0384f` (Pigeon), `G3.c` (events), `p104w1.B` and `C0369q` (chip dispatch), `p013c1.c` and `p025f1` (role and MMI), `g1.d` and `p055l1` (Dell settings). Flutter's wear read at AOT `0x7a3030` extracts the documented bits before updating the named device fields. Auto-off read at `0x7a1d84` assembles the little-endian word and shifts by two.

### EB525 gesture details

The write builder is at Flutter AOT `0x4beee8`. The reader at `0x472670` emits the empty `002D` request. The custom event handler at `0x79c2e0` strips the RACE envelope, then the `002D` case starts at payload offset 2 and advances by seven. It extracts action, press, type and side at record offsets 0, 4, 5 and 6 respectively.

| Field | Codes |
| --- | --- |
| Side | `00` left, `01` right |
| Press | `00` one press, `04` double, `08` triple, `01` hold |
| Context/type | `06` call hook, `86` extended call hook, `04` mic mute, `07` multimedia, `0A` ANC |
| Action | `FF` none, `04` answer, `05` reject or end call, `00` mute/unmute, `10` play/pause, `13` next, `14` previous, `20` noise cycle |

A row is available when its side/press/context record was reported. PairFree preserves the type and side and offers the actions from that type. The vendor guide describes stem swipes as volume controls. No swipe reassignment command was established. The APK also processes `0045/0046` custom messages. The operation represented by every field and the circumstances of using that path remain uncertain.

### PEQ

The app's `G3.m` maps categories 1?4 to Default, Bass Boost, Speech Boost and Treble Boost. Categories 101?104 are custom slots. `p078q1.d`, `p092t1` and `p104w1.L` are the PEQ pipeline. The audio-path and group/coefficient bases are `F233/F234/F260` and `E401/E402/E410` on the newer chip families. The table stores group records, so the application selects the actual group index rather than assuming that the index is the preset category. PairFree reuses the Airoha subset reader with path validation.

The default custom grid is 125, 250, 1000, 4000 and 8000 Hz with Q=1 and peaking filter type 2. The bridge defaults to 44.1 and 48 kHz. The app can obtain another sample-rate list from the SDK, so the default grid and rates in PairFree are the provisional implementation. Live `0E03` takes path 0, block count `u16`, reserved `u16`, then each rate ID and coefficient count `u16`, then the signed `i16` coefficients. PairFree uses the shared native PEQ port and presents ?6 dB edits. It remembers the applied curve for this connection after acknowledgement. Durable presets and custom profiles are separate firmware paths. Dell's persistent custom path uses the `EF00` UI record, `EF10` extended record, coefficients in the slot's chip-dependent NV key, audio path/subset updates, potential partner relay, and group selection. It is documented here for follow-up. PairFree's custom curve does not persist on the headset.

## Other controls and remaining packet work

| Vendor surface | Source and status |
| --- | --- |
| Advanced noise modes | New headset strings and device fields document Adaptive ANC, Adaptive Equalizer and Voice Clarity. The Flutter custom dispatcher handles `0E40/0E41` and also `0E03`. The exact per-model control schemas and safe feature gates are open. |
| EB525 case data | The Flutter builder at `0x47414c` sends empty `0CC7`. The response decodes reported values at offsets 2, 4 and 6. PairFree uses the marked case byte at offset 6. The vendor additionally tracks charging. `0CC8` goes through case information and `0CC9` has a separate empty builder. Case ID, case firmware, charging flags and the role of `0CC9` still need confirmation. |
| Find and notify when left behind | App service uses a saved device location, a last-seen timestamp, phone notifications and system maps. Source includes `MyForegroundService`, `G3.x` and Flutter's find screens. A sound-from-earbuds write was not established for this APK. |
| Connected hosts | Pigeon requests Classic and LE host names and merges the replies. `G3.c` reads a count and records with a seven-byte prefix, length and text. The app presents connected devices. PairFree does not display or export those records. Further audit is needed to determine whether an endpoint-switching action exists. |
| Fast Pair, Device Information Service and product identity | Discovery/metadata paths feed the app's model classification and update workflow. PairFree uses the catalogue and the local paired name. Bluetooth addresses, host names and product serials do not belong in device reports. |
| Firmware/update and reset | The app exposes download, start, status, cancel and apply, plus restore defaults. The brand driver accepts only its settings and validated PEQ transactions. |
| Physical controls, manuals and app preferences | Vendor menus include mechanical control diagrams, Teams instructions, notifications, help, update prompts, local naming and picker flows. The APK inventories these even where they do not send a headset setting. |

## Validation

All nine models have catalogue and recognition fixtures. Protocol tests use synthetic frames to exercise split packets, left/right role changes, malformed response rejection, bit preservation, sidetone selectors, gesture context and PEQ group selection. These fixtures are from the builders and decoders, with synthetic values. No Dell hardware has been used. See the [per-model coverage and gaps](MODELS.md).
