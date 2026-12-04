# MOONDROP settings

Each row is scoped to the transport that carries it. GAIA references are feature:operation in hex. 9ECA references are command IDs in hex. Models require a matching capability or catalogue route.

## Device and noise control

| Setting | Read and write | Application details |
| --- | --- | --- |
| Battery | GAIA `0D:00`, `0D:01` | Read the role list, then the batteries. The Android parser reads pairs of role and percentage. Roles are 0 single device, 1 left, 2 right, 3 case. `lz5`, `yz`. |
| Noise modes, Audio Curation | GAIA `08:03` / `08:04` | Separate read and write mappings. The external Space Travel 2 and Golden Ages 2 observations give writes 1 off, 2 ANC, 4 transparency and 3 anti-wind. The independently documented read route uses indices 0, 1, 2, 3 respectively. EDGE hardware covers only off, ANC and transparency in that order. `fz5` and attributed hardware evidence. |
| Noise modes, ANC V2 | GAIA `20:03` / `20:04` | Scalar mode. Pudding's documented codes are 0 off, 4 ANC, 2 transparency, 3 anti-wind and 1 adaptive. Other models can assign these codes differently. `cz5`, `od`. |
| ANC switching cycle | GAIA `20:29` / `20:2A` | Five fields in order: enable, ANC, off, transparency and order. An unknown value or omitted field can fall back in the vendor UI. Vendor mode and cycle notifications use operation 01 and 02. `od.b`, `cz5.y/z`. |
| ANC V3 | GAIA feature `21` | The independent plugin `dz5` handles mode reads/writes, cycle configuration and anti-wind. Keep its enum separate from V2. Exact per-model screens are open. |
| Firmware | 9ECA `00`, GAIA `00:05` | 9ECA gives three unsigned version components. GAIA app version and updater version are separate sources. |
| Gain | GAIA `0F:01` / `0F:02` | Space Travel 2 recorded gain codes are 0 high, 1 medium, 2 low. This is a device setting separate from EQ gain. `xz5`, `zf1` and external hardware report. |
| Find earbuds | GAIA feature `22` | `findEarbuds` and `stopFindEarbuds` are distinct bridge entry points. Tone start/stop data, side selection, and feature assignment are open. |

## Equalizer

| Setting | Read and write | Application details |
| --- | --- | --- |
| GAIA presets | `05:00`, `05:01`, `05:02` / `05:03` | Query presence, available ID list and active ID. The APK's control path uses an ID from the list. Preset names vary by product. |
| Bluetrum custom EQ | `05:04`, `05:05` / `05:06` | Read the count then get or write inclusive ranges. Each Bluetrum band is filter frequency, Q, filter ID and gain. Use this path's filter IDs and scaling when interpreting its replies. See PROTOCOL.md for exact scales, endianness, seven-record chunks and the generic writer difference. |
| 9ECA presets | `07` / `08`, notification `86` | Read active, count and editable preset index. Index range accepted by the bridge is 0–7. Use reported values for each product. |
| 9ECA edit and commit | `09`, `0B` / `0A`, `0C`, `0D` and notification `87` | Read preset, count and revision. Offsets are in commands.json. PEQ filter numbers `00`–`07` mean peaking, low shelf, high shelf, low pass, high pass, band pass, notch and all pass. Commit passes an action and the reported revision. Confirm the action meaning and pre-gain applicability for the model. |
| 9ECA microphone gain | `0E` / `0F`, notification `88` | Current, min, max and step are signed little-endian tenths of a dB. Use limits from the reply. Read or write availability depends on the model. |

### What the catalogue adds

| Catalogue entry | `eqBands` | Additional EQ metadata |
| --- | ---: | --- |
| Space Travel 2 and Ultra editions | 5 | Band count only |
| Pudding | 10 | Q 0.3–10 |
| XIANGXIANG | 10 | Gain −12 to 5 dB, Q 0.3–10 |
| Pill Yamada Ryo | 5 | Gain −12 to 3 dB, Q 0.2–10, total gain and pre-gain, five filter types |
| MM3A | 8 | Band count only |
| BLUE ROSE | 8 | Gain −15 to 12 dB, Q 0.1–10 |
| DHA15 | 8 | Total gain and pre-gain, five filter types |
| Echo-BP | 32 | Total gain |

The app reads the connected product for preset IDs, active preset and band count on GAIA or 9ECA. The catalogue supplies no preset coefficients or filter ID numbers. Its five-type lists name peaking, high shelf, low shelf, high pass and low pass. Pill Yamada Ryo explicitly publishes gain controls while the other listed Pill editions leave those fields false. Validate optional controls on the particular edition.

## Gestures and other settings

- The touch UI has several layouts. `zf1` exposes current/default actions on V2, V3 and V4, a distinct single-button feature and V4 knock state. The V2 and V3 builders pack 4-bit actions. The V3 write uses seven packed bytes (`oj2` op 03). The V2 bridge constructs five packed bytes. The local Flutter touch screen contains per-name branches for the Pill editions, Pill 2, EVO 2, Flash and several names listed in models.json. Physical tap order, action dictionary, side, and per-model constraints still require tracing through the selector and the matching parser.
- Multipoint uses GAIA feature `14`, ops `01`–`07` for state, timeout, list pages and selected-device disconnect. Preserve the current device record when interpreting the disconnect selector. Avoid recording names or addresses.
- Prompts use GAIA `0E:01` / `0E:02` with enabled, volume, index. Volume follows 0–100, with model-specific prompt options. Methods in `zf1` also expose a language query and separate prompt selection.
- The app gates LHDC, LDAC and LC3 separately in `oz5` and the codec handlers. It displays a reconnect notice on codec changes. Firmware- and product-specific availability comes from the feature tables and command replies.
- Other GAIA categories in the Android directory include wear detection, spatial audio, head tracking, indicator light, standby, power-off timer, dynamic bass, left/right reversal, dual-mic noise reduction, EQ post-gain, and auto sleep. `zf1` and the classes named in OPEN.md expose the bridge methods. Their payload coverage is recorded in commands.json where verified. Audio File Storage is an independent feature from the Android app's streaming player. Its 23 operation IDs include on-device white-noise playback and timers.

## MM3A speaker

The app's speaker screen uses 9ECA capability, source and volume reads plus setters. It also offers EQ through the source-control route. Use the advertised input IDs and current source. The product manual documents Bluetooth, USB, AUX, optical and coaxial inputs. The APK also has a separate SPV input screen with same-named inputs. The latter's numerical IDs are specific to that screen. The MM3A's wired primary/secondary speaker connection and on-device EQ require no assumption about a party-link command. `z30.f`, Flutter source dialog at `0x110b084` and speaker labels at `0xa50928`. [MM3A manufacturer manual mirror](https://manuals.plus/m/37b56cf4777ca04a4260272fe25c095249d03d591c7fe64f549796c3114c75bd)

## Prioritized model evidence

- **Space Travel 2**. Treat GATT `1100` GAIA and GATT `9ECA` as two separate adapters even when both are offered by the same device. The third-party device capture establishes Audio Curation and gain. The APK supplies a Bluetrum GAIA PEQ builder with chunking and a separate 9ECA point protocol. Capture the official EQ page on this precise model before selecting an EQ path in PairFree.
- **Space Travel and Space Travel 2 Ultra**. Maintain distinct identities. First-generation behavior from community projects cannot be inherited from the second. The Ultra has a normalized model branch in the Bluetooth EQ code at `0x85dbd8`.
- **Pudding and Golden Ages 2**. Pudding's Classic GAIA transport and ANC V2 codes come from external device work. Golden Ages 2 uses the recorded Audio Curation mode table. Use the model-specific variants without sharing mode tables across devices.
- **Other entries**. Use [models.json](../../data/moondrop/research/models.json) to match the vendor's product UUID, model string and chip label. The `languageType` field distinguishes several case-sensitive catalogue records. Gesture assignments, ANC variants, codec availability and storage support still depend on the matching app route and hardware responses.

[Mooncontroller hardware and compatibility notes](https://github.com/guwen777/Mooncontroller/blob/681c2bb/ADAPTATION.md) [MiuixMoondrop protocol and traces](https://github.com/huime180/MiuixMoondrop/blob/7ef7b02/PROTOCOL.md)
