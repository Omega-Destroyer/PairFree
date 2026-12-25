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
| LE discovery and dual identity | The app scans for Airoha and Dell advertisement UUIDs `00009EFC-0000-1000-8000-00805F9B34FB` and `454C4261-686F-7269-4103-AB2D4D495250`. It uses device names, cached Classic/LE pair information and product IDs, with Android Bluetooth profile checks. `H3.C0106c`, `H3.C0112i`, `H3.M` and `J3.a`. | Identifies the nine known names, their compact forms and paired `LEA-` aliases. `H3.M.e` recognizes WL127 as `A53B`; its secondary type check accepts unspecified type and omits WL127 from the known headset class. A paired WL127 trace is needed to establish the advertisement type it actually emits. A separate unpaired LE identity still needs evidence for cross-address matching. |
| Box and partner | Airoha direct role queries and notifications. EB525 also has Dell-specific case/gesture traffic. The generic SDK relay is `0D00` destination query and `0D01` relay. | The agent channel read maps the two bud roles to left or right. Shared case battery notification and Dell-specific case battery polling handled. |
| Firmware update | Airoha chip-specific FOTA, LE FOTA and relay. The SDK's extended LE FOTA can change the RACE start byte to `15`. The app has its own firmware download and staging. | Firmware version read only. Firmware updates and reset excluded by project rules. |

RACE on these control links is `05 type lenLE16 idLE16 payload`. Length includes the two command bytes and excludes the first four bytes. `5A` asks for a reply, `5B` is a response and `5D` is an indication. Standard responses begin with status `00` on success. MMI `0900/0901` puts its module before status. Config `2C82/2C83` puts status before the module on replies. NV `0A00` replies start with the returned length, then data, with no separate status byte. Commands below are 16-bit IDs written in hexadecimal. Payloads are byte order on the wire.

## Reads and controls in PairFree

The product name identifies the route. Settings appear after a valid corresponding read. The legacy ANC route also requires a recognized chip name before writes. A generic Airoha UUID alone does not identify Dell.

| Function | Read and result | Write |
| --- | --- | --- |
| Battery | `0CD6 [role]` returns status, role and percent. Agent 0, partner 1. `0CD4` returns the agent's physical side. MMI indications 101, 102 and 103 report agent, partner and case. On EB525, empty `0CC7` also reads the two bud values at payload offsets 1 and 2 and case percent at offset 3. The case byte has its high bit set. | Read only. |
| Firmware | `1C07 00` returns status, role 0, string length and firmware text. EB525 also reads case version with `0CC8 00 05`. | Read only. |
| ANC and transparency | `0901 05 00` reads filter. Filters 0 off, 1 to 4 ANC, 5 to 7 and 9 to 14 pass-through variants in the SDK. Module `07 00` reads the signed gain in 0.01 dB. | AB1568/AB158x-family runtime `0E06 00 0B` off, `00 0A 01 00` ANC, `00 0A 09 01` transparency. Gain `00 0F i16LE` with Dell UI step 0 to 20 mapped to -20 to 0 dB. Dell's SDK also persists ANC to NV key `E1E0`. PairFree uses the runtime path. |
| Dell custom ANC and transparency | Empty `0046` returns `[status, flags, transparencyByte]`. Used on EB525, WL527 and WL727. | `0045 [transparencyByte, flags]`. See below. |
| AI microphone noise cancellation | `0EFF`, status and a Boolean. SL525's Flutter read at `0x476194` logs the speakerphone branch and then calls the same Pigeon getter as the headset path. SDK implementation `p104w1.B` implements this route. `C0369q` exposes stubs for the getter and setter. | `0E0D [on]`. |
| Incoming call noise reduction | `0044`, status and a Boolean. | `0043 [on]`. |
| Busy light | `0023`, status and a Boolean. | `0022 [on]`. |
| Voice guidance | `0025`, status and a Boolean in the native SDK route. | `0024 [on]`. |
| Answer by lowering boom mic | `0029`, status and a Boolean. | `0028 [on]`. EB525 insertion answers use the wear word instead. |
| Wear detection and actions | `0021`, status then a 16-bit word. Bit 0 master, 1 pause media, 2 mute mic, 3 sensitivity flag, 6 earbud insertion answers (EB525). WL7024 uses `word & 0x30` for Quick Pause. `00` turns it off, `10` enables normal sensitivity, and `20` enables higher sensitivity. Both Quick Pause controls require wear detection. | `0020 [wordLE]`. PairFree preserves the other bits. |
| Sidetone | `2C83 07 00` reads enable. `2C83 06 00` reads 16-bit volume 0 to 5. | `2C82 07 00 [on]` then `2C82 06 00 [volumeLE]`. Dell suppresses sidetone while transparency is active. |
| Auto off | `002B` returns status and a little-endian word. Bit 0 enables it, minutes are in bits 2 and higher. App menu durations 15, 30, 60, 120, 240, 360 and 480 minutes. | `002A [wordLE]`. Off writes zero. Enabled writes minutes shifted left by two with bit 0 set. |
| EB525 press controls | `002D` reads the current records. Two prefix bytes followed by seven-byte records. | `002C [action 00 00 00 press type side]`. See below. |
| Connected devices | Empty `0CC5` (LE) and `0CC6` (Classic): status, then for each host seven bytes, the name length in four bytes (little-endian) and the name (SDK `p055l1.b`, `G3.c`). Shown as one row, each name once. | Read only. The app offers nothing to do with the list. |
| Playback EQ | `0A00` reads chip and PEQ audio path/subset. `0901 00 00` reads running group. Custom record gain read via `EF00` plus slot. | `0900 00 00 [groupIndex]` selects an offered preset. `0E03` applies the five-band coefficients for the current session. |

Native controls trace to `p114y3.C0384f` (Pigeon), `G3.c` (events), `p104w1.B` and `C0369q` (chip dispatch), `p013c1.c` and `p025f1` (role and MMI), `g1.d` and `p055l1` (Dell settings). Flutter's wear read at AOT `0x7a3030` extracts the documented bits before updating the named device fields. Auto-off read at `0x7a1d84` assembles the little-endian word and shifts by two. The Flutter fallback at `0x7a1a38` calls Pigeon's `fetchAutoPowerOffInterval`, which reaches `p104w1.B` case 48 and `p055l1.b` case 2. That path also sends empty `002B` and reads the same status and LE16 value. The write bridge reaches `B` case 89 and `p055l1.c` case 3 for `002A [wordLE]`. The generic SDK's `2C82/2C83` selector 1 is a separate API and uses an enable and duration pair.

### WL7024 Quick Pause

At `0x7a30f8`, the firmware word decoder maps bit 4 to mode 1 and bit 5 to mode 2, with bit 4 taking precedence. The settings widget at `0x5a670c` renders either nonzero mode as on. Its handler at `0x5a7554` sends mode 0 when switched off. Switching on sends mode 1 or 2 according to `qpSensitivity`. The sensitivity handler at `0x5a7488` also sends mode 1 or 2. Both write through the existing wear word via `0x4bfc80` and `0x7adaec`. PairFree rewrites only bits 4 and 5. [Dell Audio Mobile App User's Guide](https://dl.dell.com/content/manual5560296-dell-audio-mobile-app-user-s-guide.pdf?language=en-us).

### Keeping the noise mode

The app calls the SDK's `setAncSetting` with save on (`p114y3.C0384f`). For noise cancelling and for transparency, after the runtime command the SDK (`p104w1.B.m1`, `p013c1.c.A`) reads the 12-byte record at NV key `E1E0` and writes it back as: `01`, the filter (`01` cancelling, `09` transparency), two zeros, the cancelling gain and the passthrough gain (signed, 0.01 dB; the one not being set stays as read), and the ANC mode in four bytes (`0` cancelling, `1` transparency). Each write is preceded by `0A03` for 12 bytes. Switching off saves nothing. PairFree does the same on the standard path, also on a level change in transparency. Only headsets take that path.

### Dell custom ANC

The product test at `0x4722b8` selects WL527 and WL727 for the custom read in Flutter's connection flow at `0x79f4ec`. The EB525 arm requests it at `0x79f49c`. `saveCustomAnc` builds the write at `0x4b6dbc`, serializing transparency first and flags second. The reader at `0x79e5f8` consumes these in reverse order; it ignores the first payload byte (status), treats a payload shorter than three bytes as off with adaptive false and level 0, and maps a transparency nibble outside 1 through 5 to level 0 (`0x79e860`).

- Flag bits 0 and 1 select off (0), cancelling (1), or transparency (2). Bit 2 carries adaptive ANC on WL527 and WL727. PairFree exposes that bit as a switch in cancelling mode and carries it through other mode changes. Dell documents adaptive ANC on both headsets. [Dell headset guide](https://www.dell.com/en-us/learn/products/lp/audio-headset-buying-guide).
- Transparency uses a high nibble of 1 through 5. Example write `0045 30 02` selects level 3. The corresponding read has `0046 00 02 30`. Off and cancelling write a zero transparency byte.
- The decoder treats value 3 on WL727 as a separate state and assigns vendor UI mode 0. In `0090` type-3 notifications, byte 2 uses bit 4 for ANC, bit 5 for transparency and bit 6 for Adaptive ANC. The WL727 branch at `0x7a66b8` assigns the same UI mode when bits 4 and 5 are both set. Dell describes Conversation Focus as simultaneous cancellation and nearby speech passthrough. PairFree uses that label for the reported state and accepts normal mode changes. The `0045` builder emits only low bits 0, 1 and 2. [Dell WL727 announcement](https://www.dell.com/en-us/blog/dell-raises-the-bar-for-business-headsets-with-smarter-audio-and-lasting-comfort/).

On these three models Dell Audio sets noise control with `0045` alone: every place that creates a noise change (AOT `0x578960` to `0x6678e4`) takes the product test at `0x477514` (EB525, WL527, WL727) or the constant true, and the handler at `0x4b6860` then calls `saveCustomAnc` (`0x4b69bc` to `0x4b6c38`), never the SDK's `setAncSetting`, and does not wait for a `0046` answer before writing. PairFree does the same: `DellTalk.set` and `allowed` send `0045` from the model and chosen mode without requiring a parsed `0046`, and show the chosen mode at once. Until a custom reply arrives, a standard `0901` read can still supply the displayed noise mode and the report calls the custom read unanswered; `0046` is polled with each poll. The earlier build fell back to the standard command on 0.22.0, which a real EB525 showed doing nothing (issue #87). The device report holds the path and the earbuds' noise answers. The 0.22.0 EB525 report has no raw noise payload, so whether its `0046` reply had a nonzero first byte, was shorter than three bytes, or was missing is not recorded; the updated path still awaits confirmation on an EB525.

### EB525 case telemetry

Flutter `0x47414c` reads the case battery with `0CC7`. In `0x79ea64`, tagged Dart array indices `02 04 06` mean byte offsets 1, 2 and 3. PairFree masks the case byte's high bit and accepts 0 to 100. The separate role and MMI reads continue to supply the bud percentages.

`0CC8 00 05` reads firmware. The handler at `0x79ec2c` matches selector 5 in response byte 2, reads bytes 3 through 19, strips nulls and the `0x` prefix and displays the chars separated by dots. Selector 3 is the case identifier. On connecting the app sends `0CC9` (builder at `0x473e44`, disassembled) with the phone's local time as eight bytes: the year's hundreds and its last two digits as decimal bytes, month, day, hour, minute, second and a zero; PairFree sends the same to earbuds (`DellCase.clock`). The app has no handler for a reply, and nothing in its code says what the case does with the time. Case charging comes from `05 5D ... 90 00 [prefix 01 status flags]`. The SDK passes the payload intact from `p013c1.c.b` via the custom notification. Flutter's EB525 arm at `0x7a6110` stores bit 0 of payload byte 3 in `isCaseCharging` at `0x7a6198`. PairFree waits for the notification before displaying case charging status. In the EB525 type-1 arm, Flutter uses byte 2 bits 1 and 5 for its earbud low-battery handling. The case flag is the charge update assigned in that arm. The app keeps no charging state for each earbud (below).

### EB525 gesture details

The write builder is at Flutter AOT `0x4beee8`. The reader at `0x472670` emits the empty `002D` request. The custom event handler at `0x79c2e0` strips the RACE envelope, then the `002D` case starts at payload offset 2 and advances by seven. It extracts action, press, type and side at record offsets 0, 4, 5 and 6 respectively.

| Field | Codes |
| --- | --- |
| Side | `00` left, `01` right |
| Press | `00` one press, `04` double, `08` triple, `01` hold |
| Context/type | `06` call hook, `86` extended call hook, `04` mic mute, `07` multimedia, `0A` ANC |
| Action | `FF` none, `04` answer, `05` reject or end call, `00` mute/unmute, `10` play/pause, `13` next, `14` previous, `20` noise cycle |

A row is available when its side/press/context record was reported. PairFree preserves the type and side and offers the actions from that type. The vendor guide describes stem swipes as volume controls. No swipe reassignment command was established. The `0045/0046` frames control noise modes. The audible find command is independent of touch mapping.

### PEQ

The app's `G3.m` maps categories 1 to 4 to Default, Bass Boost, Speech Boost and Treble Boost. Categories 101 to 104 are custom slots. `p078q1.d`, `p092t1` and `p104w1.L` are the PEQ pipeline. The audio-path and group/coefficient bases are `F233/F234/F260` and `E401/E402/E410` on the newer chip families. The table stores group records, so the application selects the actual group index rather than assuming that the index is the preset category. PairFree reuses the Airoha subset reader with path validation. A custom group appears as Custom 1 through Custom 4 only when its coefficient key occurs in the reported subset. Selecting it loads the existing curve with `0A00 [EF00+slot LE16] E8 03` after group confirmation.

The default custom grid is 125, 250, 1000, 4000 and 8000 Hz with Q=1 and peaking filter type 2, the app's flat curve. The user may move each band's frequency and Q. The sample rates are the app's: for the WL727 its Flutter save (`0x4b9c20`) passes 44.1, 48, 88.2 and 96 kHz (rate ids 1, 2, 5, 6; stored mask `66`), and for every other model it passes none, so the bridge uses 44.1 and 48 kHz (mask `06`). The SDK never hands a slot's own rates back to the screen. PairFree uses the shared native PEQ port and presents ±6 dB edits. It remembers the applied curve for this connection after acknowledgement. Durable presets and custom profiles are separate firmware paths. New edits are live previews. On a recognized AB1568 or AB158x-family device, edit the live curve and use **Create custom slot** when Custom 1 is absent from the verified group table. To edit a stored slot, select it first, adjust the curve, and confirm **Save EQ to device** on the Sound tab.

#### Save sequence in the vendor SDK

`p114y3.C0384f` passes `save=true` to `p104w1.L` for a custom edit. `L` computes slot = category minus 101 and schedules the stages below in `p078q1.d`. `G3.m` offers a single new profile, category 101, when the list does not contain it. Its initial preset-creation path leaves `AirohaEQPayload.index` at -1. PairFree creates that first slot, then adds it to the preset list after readback. Other custom categories come from existing firmware slots.

| Stage | Vendor wire evidence |
| --- | --- |
| Apply | `0E03 00 [blocks]` where blocks begin with a little-endian 16-bit rate count and two reserved zero bytes. Each block carries rate ID, word count and signed LE16 coefficients. |
| Save the UI shape | `0A01 [EF00+slot LE16][record]`. The record is five header bytes `01 00 00 00 00` with auto-rescale disabled, then ten 18-byte bands. The bands hold enabled, subtype, frequency, gain, bandwidth and Q. The four numeric fields are signed LE32 in hundredths. The app enables its five peaking bands and pads the other five. |
| Save extended UI data | `0A01 [EF10+slot LE16][record]`. The record holds category, payload index, sample-rate bitmask, band count and gain. Field sizes are 4, 4, 4, 2 and 4 bytes in LE order. The bridge uses the profile-list position when editing a stored curve. Default newly created payloads use index -1. Rates 44.1 and 48 kHz set mask `06 00 00 00`; the WL727's four set `66 00 00 00`. |
| Save coefficients and group | Read path and linked subset with `0A00`. Write the coefficient record with `0A01` at `coefBase + 28 + slot`. The record is the same block sequence sent by `0E03` without its stream byte. The subset is written at its reported key. The vendor appends a one-entry group when the coefficient key is missing. Its existing-slot path writes back the current subset. |
| Reserve writes and relay | `p092t1.h` issues `0A03 [recordLengthLE16]` before local NV writes and treats a nonzero first payload byte as completion. `p092t1.a` takes that byte from frame offset 6. The queue also reserves the audio-path length. On a pair it resolves the peer with `0D00` and routes selected stages through `0D01`. Each reserve and write acknowledgment advances the save. EB525 uses the peer stages described below. |
| Finish | `09FD [00 coefKeyLE16]` marks the save. The app rereads the path and subset, selects the actual group with `0900 00 00 [index]`, then reads `0901 00 00`. |

PairFree re-reads the active group, path and exact subset before flash writes. To create Custom 1, it verifies that the coefficient key is absent across all group entries. The save writes both UI records, the coefficients and a table with the original groups intact and one new group appended. To overwrite an existing slot, it checks and preserves the extended record and writes back the existing subset unchanged. Both paths verify the save status and re-read the written records before selecting and confirming the group. A rejection or timeout ends the sequence. A loss of transport after some records have been written can leave a partial save. The status reports success only after readback.

For EB525, `p104w1.L.x0` selects DUAL. `F0.g` prefixes the nested RACE frame with the two destination bytes inside `0D01`. The PEQ stage accepts a relayed `5D` response, strips the prefix and validates the inner status. The extended-UI peer reservation uses the UI-data length in `p078q1.d.b`; the local reservation uses the extended-data length. PairFree uses destination role `05`. It checks the peer's path and subset before writing and verifies the metadata when overwriting a slot. It applies the acknowledged peer stages before each local write and reads back both buds' saved records. Peer responses must match the destination and nested command. A paired hardware trace still needs to confirm this sequence.

## Other controls and remaining packet work

| Vendor surface | Source and status |
| --- | --- |
| Advanced noise modes | Adaptive ANC and the reported WL727 combined mode are decoded. Adaptive Equalizer appears as a data-pull enum at object pool `0x4be8`. The corresponding application arm at `0x471da8` jumps straight to completion. `0x479060` initializes the Voice Clarity and Adaptive Equalizer flags to false. The custom dispatcher at `0x79ee50` discards the `0E40/0E41` replies. A working app build or traffic linking UI controls to packet builders is needed to establish writes. |
| Find and notify when left behind | App service uses a saved device location, a last-seen timestamp, phone notifications and system maps. Source includes `MyForegroundService`, `G3.x` and Flutter's find screens. Flutter `playPauseBeep` at `0x5974b0` sends `002E 00 01` to start and `002E 00 00` to stop. Its callers at `0x7e2120` and `0x597ca4` manage the volume warning and stop action. Dell's mobile guide lists EB525, WL327 and WL527 for Find My Device and describes Play Sound while connected. PairFree offers those three a confirmed start and an immediate stop. Last-seen location and left-behind notifications are phone-side. [Dell Audio Mobile App User's Guide](https://dl.dell.com/content/manual5560296-dell-audio-mobile-app-user-s-guide.pdf?language=en-us). |
| Fast Pair, Device Information Service and product identity | Discovery/metadata paths feed the app's model classification and update workflow. PairFree uses the catalogue and the local paired name. Bluetooth addresses, host names and product serials do not belong in device reports. |
| Firmware/update and reset | The app exposes download, start, status, cancel and apply, plus restore defaults. The brand driver accepts only its settings and validated PEQ transactions. |
| Physical controls, manuals and app preferences | Vendor menus include mechanical control diagrams, Teams instructions, notifications, help, update prompts, local naming and picker flows. |

### What the app does not offer, and what is open

- Adaptive Equalizer and Voice Clarity: product flags only, never turned on, with no screen text or control (checked: every string of the Flutter snapshot, the flags' initialiser `0x479060`, the pull state `0x471da8`, the `0E40/0E41` dispatcher arm and the three native libraries' exports).
- WL727 Conversation Focus: the app only shows a banner while the headset reports it; its `0045` builder writes the three ordinary modes (checked: the banner strings, the builder at `0x4b6dbc`, the user guide).
- EB525 charging of each earbud: the app has none. Its device record declares `isCharging`, `isRightCharging` and `isCaseCharging` (offsets `0x97`, `0xfb`, `0xff`); `isRightCharging` is never given a value, and the EB525 arm of the `0090` handler (`0x7a6128`) sets `isCharging` to false, stores the case's charging from bit 0 of the third byte, and uses bits 1 and 5 of the second only to raise a battery notification. The `0CC7` decoder (`0x472224`) drops the high bit of all three battery bytes, and the Java plugin passes no charging state (checked: every store and load of the three offsets in `libapp.so`, both handlers, the plugin's `G3` classes).

## Command ids and the gap audit

`data/dell/commands.json` lists the command ids of the tables above. `GapAuditTest` checks that Dell's code writes each one (as a hex literal, or by a constant of the shared Airoha RACE table with that value) or that `data/unused_ids.json` explains it: `0E40` and `0E41` (Adaptive Equalizer and Voice Clarity, no control in the app) and `0CC9` (the EB525 case's clock, an open item in `data/completeness.json`).

## Validation

All nine models have catalogue and recognition fixtures. Protocol tests use synthetic frames to exercise split packets, left/right role changes, malformed response rejection, bit preservation, sidetone selectors, gesture context, custom ANC, case firmware and charging, Find sound, and PEQ group selection and save readback. These fixtures are from the builders and decoders, with synthetic values. One user's EB525 report (0.22.0, firmware 0x1560) is in `data/dell/reports/EB525_0x1560.txt`; the noise-control correction has not been confirmed on hardware. See the [per-model coverage and gaps](MODELS.md).
