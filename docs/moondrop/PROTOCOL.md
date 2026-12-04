# MOONDROP control protocol

Hexadecimal numbers are used for command IDs. In the tables below `u8` means an unsigned byte, `be` means most significant byte first, and `le` means least significant byte first. Android class names are from the supplied APK. Flutter addresses are offsets in its ARM64 `libapp.so`.

## GAIA control

The Android GAIA route selects BLE or Classic in `p50` from the product's transport setting. BLE service `00001100-d102-11e1-9b23-00025b00a5a5` has command `00001101`, response `00001102` and data `00001103` with the same suffix. Evidence is `qv4`, `cr0`, `er0` and `dr0`. The application uses the standard CCCD for notifications. Classic socket candidates in `zo4` and `fp4` include standard SPP `00001101-0000-1000-8000-00805f9b34fb` and `00001107-d102-11e1-9b23-00025b00a5a5`. On recorded Pudding hardware the GAIA business messages travel over standard SPP. Exact outer framing belongs to the selected transport, including raw business frames over BLE. The existing PairFree GAIA Classic formatter's assumptions need checking against the vendor's specific RFCOMM path.

| Offset in a raw BLE GAIA business message | Bytes | Meaning |
| --- | ---: | --- |
| 0 | 2 | Vendor in big-endian order. Qualcomm business commands use `001D`. |
| 2 | 2 | Big-endian word: feature in bits 15–9, type in bits 8–7, operation in bits 6–0. |
| 4 | To end | The command's payload. BLE supplies the record boundary. |

Types are 0 request, 1 notification, 2 response and 3 error. The builder and parser agree in `pz5`, and `h06` provides the type enumeration. The BASIC plugin reads the feature directory and can subscribe by feature. `commands.json` records the BASIC feature page reads and the capability-gated controls. Read the returned feature IDs before using a plugin. A chip family or BLE service UUID alone cannot distinguish Moondrop products.

### Bluetrum EQ carried inside GAIA

`nq1` obtains presence, presets, selected preset and band count via feature `05`, ops `00`, `01`, `02` and `04`. `bk2` builds op `05` with inclusive first/last band bytes. `lr3` requests up to seven bands in its initial group, and `bk2` further limits slices by the known TX capacity. The response's prefix is first and last band. The Bluetrum branch consumes a two-byte pre-gain field before its seven-byte records. The generic read parser also accepts an exact shorter layout with no pre-gain field. Interpret the two layouts against the device path and expected response size.

The Bluetrum writer `c06.G` sends op `06` with chunks of up to seven bands. Each chunk carries the same pre-gain. There is a separate writer `c06.H` for other devices. Its loop uses different offsets, so the Bluetrum layout should stay confined to its own path.

| Offset | Width | Bluetrum op `06` |
| --- | --- | --- |
| 0 | 1 | First band, zero-based |
| 1 | 1 | Last band, inclusive |
| 2 | 2 | Signed preamp, dB × 60 |
| 4 + 7n | 2 | Frequency in Hz |
| 6 + 7n | 2 | Q × 4096 |
| 8 + 7n | 1 | Filter code |
| 9 + 7n | 2 | Signed gain, dB × 60 |

Two-byte fields here are big-endian. The Android builder uses integer truncation and the reader `qy` divides Q by 4096 and signed gain by 60. `libutils-lib.so` confirms high-byte-first in its `BytesUtils` reader at `0x6b620` and writer at `0x6b7f8`. The awaitable Flutter bridge passes arrays of frequency, Q, gain, and type. It validates type 0–4 on this path. The shared reader's `vx1` enum recognizes a wider set. Confirm each screen's filter choices and mappings before exposing edits on a new model.

## 9ECA BLE source control

| GATT attribute | UUID |
| --- | --- |
| Service | `9ECA0000-7F3A-4F32-9A38-A91B2C6E0100` |
| Phone write | `9ECA0001-7F3A-4F32-9A38-A91B2C6E0100` |
| Device notifications and command replies | `9ECA0003-7F3A-4F32-9A38-A91B2C6E0100` |
| Notification CCCD | `00002902-0000-1000-8000-00805f9b34fb` |

`k40` filters the scan on the service. `x30` looks up the two characteristics after discovery and enables notifications on the CCCD. The connection budget in `k40` is 12 seconds. The command queue in `z30.m` uses write without response and allows one pending command. Match the reply by its ID, with a 3-second timeout. The parser can deliver unsolicited notifications in parallel. The speaker dialog reads capability, current source and volume in that order after connecting (Flutter `0x110b084–0x110b114`).

| Offset | Width | Value |
| --- | ---: | --- |
| 0 | 1 | `A5` magic |
| 1 | 1 | `01` protocol version |
| 2 | 1 | Request, echoed response or unsolicited notification ID |
| 3 | 1 | Payload length |
| 4 | Counted | Request arguments or response data. Replies and notifications begin with a status byte. |

`wz6.a/b/c/d` agree on the header and payload boundary. The envelope has no internal checksum. `p30` defines status `00` success, `01` false, `02` denied in current mode, `03` same source, `04` revision conflict, `0E` read-only preset, `10` invalid offset, `11` storage error, and `12` info unavailable. Unsolicited IDs `86`, `87` and `88` carry preset, PEQ commit and microphone gain changes.

On 9ECA the point frequency is u16le Hz, the gain is i16le in hundredths of a dB, and Q is u16le in thousandths. The per-point writer and reply carry the same point fields. The preamp writer takes byte `07` and a signed little-endian hundredth-dB value. For the MM3A on firmware 1.2.4 the native client sends zero in the preamp's two gain bytes. Read back state before deciding which settings stuck.

### Analytical examples

- 9ECA firmware read `A5 01 00 00`. A constructed response `A5 01 00 04 00 01 02 03` means success and firmware 1.2.3.
- 9ECA get source `A5 01 01 00`. A constructed response `A5 01 01 02 00 02` means success and source ID 2. The label comes from this product's table.
- GAIA battery read over the BLE command characteristic `00 1D 1A 01 01 02` requests left and right. The constructed reply `00 1D 1B 01 01 50 02 4B` reports left 80 and right 75.

## Product routing

The public list supplies independent product type and chip fields. For example, MM3A and Nicole Reeyn are `BT` with chip label `bluetrumusb`. MOONDROP Nicebuds DSP is `USB` with chip label `jieli`. Flutter contains distinct panel routes, including `/bluetrumusb`, `/jieliusb`, `/airoha`, `/jieli`, `/synopsys`, `/spv`, `/bluetrum` and `/qualcomm` at `0x74ff20–0x750244`, plus `/jiu` and `/comture` in the object pool. `/bluetrum10` is also present, while the retrieved rows use `bluetrum` for both five- and ten-band EQ metadata. These are app routes and product labels. Select protocol operations from the model's control path and runtime feature discovery. The full list is in [models.json](../../data/moondrop/research/models.json).

## Other routes in the APK

- **Airoha**. `ua` uses the Airoha SDK for SPP (standard UUID), PEQ and firmware administration. `NativePeq` exposes point setup and coefficient retrieval in `libnative-peq.so`. The exports at `0x1bcc8` and `0x1c2a4` are distinct from AutoEQ's `normalizeSPLValues` export in `libautoeq-lib.so`. The Garden is the catalogue's single `airoha` entry. Tying its controls to the Airoha RACE command payloads remains open.
- **JieLi**. `fy3`, `w50`, `h45` and `r50` expose the updater transport, including AE00/AE01/AE02 over LE and standard SPP. The Pudding settings evidence instead points to GAIA business packets on Classic SPP. Keep the two paths distinct.
- **SPV, Synaptics/Conexant and other USB**. The app ships a separate USB control layer (`y95`, `uu5`, `nu5`, `q51`), including DAC gain, digital filters, EQ configuration and flash persistence. Its FFI/JNI paths include Conexant HID and DSP routines. This is a distinct set from Bluetooth settings.
- **Wireless microphone**. `ib6` exposes its own permission, scan, GATT and raw exchange bridge through `ob6`. Product identity and command meanings are separate from earbuds.
- **On-device playback**. GAIA feature `1D` has 23 operations that define file transfer, listing, playback and timer controls. `vp` and `gz5` match the Dart message table at pool `+0x50938`. It uses the GAIA business envelope. See [OPEN.md](OPEN.md) for the remaining per-operation payload work.
