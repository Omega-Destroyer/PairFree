# MOONDROP settings

Each row is scoped to the transport that carries it. GAIA references are feature:operation in hex. 9ECA references are command IDs in hex. Models require a matching capability or catalogue route.

## Device and noise control

| Setting | Read and write | Application details |
| --- | --- | --- |
| Battery | GAIA `0D:00`, `0D:01` | Read the role list, then the batteries. The Android parser reads pairs of role and percentage. Roles are 0 single device, 1 left, 2 right, 3 case. `lz5`, `yz`. |
| Noise modes, Audio Curation | GAIA `08:03` / `08:04` | Separate read and write mappings. The external Space Travel 2 and Golden Ages 2 observations give writes 1 off, 2 ANC, 4 transparency and 3 anti-wind. The independently documented read route uses indices 0, 1, 2, 3 respectively. EDGE hardware covers only off, ANC and transparency in that order. `fz5` and attributed hardware evidence. |
| Noise modes, ANC V2 | GAIA `20:03` / `20:04` | Scalar mode. Pudding's documented codes are 0 off, 4 ANC, 2 transparency, 3 anti-wind and 1 adaptive. Other models can assign these codes differently. `cz5`, `od`. |
| ANC switching cycle | GAIA `20:29` / `20:2A` | Five fields in order: enable, ANC, off, transparency and order. An unknown value or omitted field can fall back in the vendor UI. Vendor mode and cycle notifications use operation 01 and 02. `od.b`, `cz5.y/z`. |
| ANC V3 mode | GAIA `21:03` / `21:04`, notification `01` | One byte 0–4. Trace the model's V3 selector for display labels. `ie` and `dz5`. |
| ANC V3 anti-wind and strength | `21:05` / `21:06`, notification `03` for anti-wind. `21:08` / `21:07` for strength. | Each is one byte, 0 or 1. The app rereads strength after the set acknowledgement. `ie` and `dz5`. |
| ANC V3 cycle | `21:29` / `21:2A`, notification `02` | Five bytes in the order `STATE, ANC_ON, ANC_OFF, TP, ORDER`. First four are enable flags. Order codes 0–5 are on/off/transparency, off/on/transparency, transparency/on/off, on/transparency/off, off/transparency/on and transparency/off/on. Reader treats `FF` as disabled for flags and defaults to order 0. `fe`, `w0` and `y0`. |
| Firmware | 9ECA `00`, GAIA `00:05` | 9ECA gives three unsigned version components. GAIA app version and updater version are separate sources. |
| Gain | GAIA `0F:01` / `0F:02` | Space Travel 2 recorded gain codes are 0 high, 1 medium, 2 low. This is a device setting separate from EQ gain. `xz5`, `zf1` and external hardware report. |
| Find earbuds | GAIA `22:01` and `22:02` | Start with one byte: 0 left, 1 right or 2 both. Stop has an empty payload. `zf1.c/Q` and `wz5`. |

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

| Gesture setting | Read defaults | Read current | Write |
| --- | --- | --- | --- |
| Touch V2 | `16:01` | `16:02` | `16:03`, five packed bytes |
| Touch V3 | `1A:01` | `1A:02` | `1A:03`, seven packed bytes |
| Touch V4 | `1F:03` | `1F:04` | `1F:05`, five packed bytes and action values 0–7 |
| Touch V4 knock enabled | | `1F:01` | `1F:02`, state 0 or 1 |
| Single-button action map | `27:01` | `27:02` | `27:03`, six full bytes, each 0–7 |

The packed layouts put left in the high nibble and right in the low nibble. Bytes 0–4 are `single`, `double`, `triple`, `ones` and `threes` in bridge order. V3 adds `doubleTap` and `tripleTap` at offsets 5 and 6. The V3 reader pads a short reply with zeros. The Flutter selector controls how these slot names are labelled and which actions the model offers. `zf1`, `bm5`, `cm5`, `km5`, `nx4` and `oj2`.
- Multipoint uses GAIA feature `14`, ops `01`–`07` for state, timeout, list pages and selected-device disconnect. Preserve the current device record when interpreting the disconnect selector. Avoid recording names or addresses.
- Prompts use GAIA `0E:01` / `0E:02` with enabled, volume, index. Volume follows 0–100, with model-specific prompt options. Methods in `zf1` also expose a language query and separate prompt selection.
- The app reads LC3, LDAC and LHDC with GAIA `10:01`, `10:02` and `10:05`. Their corresponding writes are `10:03`, `10:04` and `10:06` with 0 disabled or 1 enabled. The app displays a reconnect notice on codec changes. `oj2`, `jx4`, `nz5` and `oz5`.
- Wear sensor uses `11:01/02`. Spatial audio and head tracking use `12:01/02` and `12:03/04`. Power-off and standby timers use `19:01/02` and `19:03/04`, with enable and timeout bytes. Automatic sleep uses `26:01/02`. Dual-mic ENC uses `23:01/02`. See [commands.json](../../data/moondrop/research/commands.json) for payloads and device gating. GAIA Audio File Storage uses feature `1D` and has its own upload and playback commands.

## MM3A speaker

The app's speaker screen uses 9ECA capability, source and volume reads plus setters. It also offers EQ through the source-control route. Use the advertised input IDs and current source. The product manual documents Bluetooth, USB, AUX, optical and coaxial inputs. The APK also has a separate SPV input screen with same-named inputs. The latter's numerical IDs are specific to that screen. The MM3A's wired primary/secondary speaker connection and on-device EQ require no assumption about a party-link command. `z30.f`, Flutter source dialog at `0x110b084` and speaker labels at `0xa50928`. [MM3A manufacturer manual mirror](https://manuals.plus/m/37b56cf4777ca04a4260272fe25c095249d03d591c7fe64f549796c3114c75bd)

## Prioritized model evidence

- **Space Travel 2**. Treat GATT `1100` GAIA and GATT `9ECA` as two separate adapters even when both are offered by the same device. The third-party device capture establishes Audio Curation and gain. The APK supplies a Bluetrum GAIA PEQ builder with chunking and a separate 9ECA point protocol. Capture the official EQ page on this precise model before selecting an EQ path in PairFree.
- **Space Travel and Space Travel 2 Ultra**. Maintain distinct identities. First-generation behavior from community projects cannot be inherited from the second. The Ultra has a normalized model branch in the Bluetooth EQ code at `0x85dbd8`.
- **Pudding and Golden Ages 2**. Pudding's Classic GAIA transport and ANC V2 codes come from external device work. Golden Ages 2 uses the recorded Audio Curation mode table. Use the model-specific variants without sharing mode tables across devices.
- **Other entries**. Use [models.json](../../data/moondrop/research/models.json) to match the vendor's product UUID, model string and chip label. The `languageType` field distinguishes several case-sensitive catalogue records. Gesture assignments, ANC variants, codec availability and storage support still depend on the matching app route and hardware responses.

[Mooncontroller hardware and compatibility notes](https://github.com/guwen777/Mooncontroller/blob/681c2bb/ADAPTATION.md) [MiuixMoondrop protocol and traces](https://github.com/huime180/MiuixMoondrop/blob/7ef7b02/PROTOCOL.md)
