# MOONDROP control protocol

Hexadecimal numbers are used for command IDs. In the tables below `u8` means an unsigned byte, `be` means most significant byte first, and `le` means least significant byte first. Android class names are from the supplied APK. Flutter addresses are offsets in its ARM64 `libapp.so`.

## GAIA control

The Android GAIA route selects BLE or Classic in `p50` from the product's transport setting. BLE service `00001100-d102-11e1-9b23-00025b00a5a5` has command `00001101`, response `00001102` and data `00001103` with the same suffix. Evidence is `qv4`, `cr0`, `er0` and `dr0`. The application enables notifications through the standard CCCD. Classic socket candidates in `zo4` and `fp4` include standard SPP `00001101-0000-1000-8000-00805f9b34fb` and `00001107-d102-11e1-9b23-00025b00a5a5`. Recorded Pudding hardware uses standard SPP.

| Offset in a raw BLE GAIA business message | Bytes | Meaning |
| --- | ---: | --- |
| 0 | 2 | Vendor in big-endian order. Qualcomm business commands use `001D`. |
| 2 | 2 | Big-endian word: feature in bits 15–9, type in bits 8–7, operation in bits 6–0. |
| 4 | To end | The command's payload. BLE supplies the record boundary. |

Types are 0 request, 1 notification, 2 response and 3 error. The builder and parser agree in `pz5`, and `h06` provides the type enumeration. The BASIC plugin reads the feature directory and can subscribe by feature. `commands.json` records the BASIC feature page reads and the capability-gated controls. Read the returned feature IDs before using a plugin. A chip family or BLE service UUID alone cannot distinguish Moondrop products.

### Classic RFCOMM framing and setup

Classic `p50 → fp4 → yx3` uses the `rf2.c` formatter selected by `ff2`. The writer `e94.u` adds `FF`, one transport-version byte, one flags byte and a payload-length field. The length counts the business command's payload only. The following four bytes are vendor and command word, both big-endian as on BLE. The stream reader `nf2.a` seeks `FF` and uses that length to recover frames across socket reads.

| Flags | Length | App behavior |
| --- | --- | --- |
| `00` | One unsigned byte | Ordinary outbound frame. Before version 4 the formatter's maximum-payload calculation caps Classic at 254 bytes. |
| `02` | Two bytes, big-endian | Used by the app writer for payloads over 255 bytes. The reader enables the length extension with version 4 or higher and flag bit 1. |
| Bit 0 set | As indicated by bit 1 | The reader accounts for an extra checksum byte. The app writer clears bit 0, and the reader path shown here skips that byte. |

The sender initializes and resets the transport version to 1 (`rf2`, `qf2` and `a01`). The BASIC plugin requests version 4 when its reported feature version is at least 2. `kz5.r/H` sends `00:0D` with parameter `07` and unsigned four-byte big-endian value 4. `kz5.z` reads the returned parameter and value, `qf2.e` updates the sender version, and the plugin then obtains packet-size and flow settings. This version byte is distinct from the GAIA business format. For comparison, PairFree's Sennheiser `Gaia3Packet` writer fixes the version to 3 and emits short lengths. Its default parser allows versions 3 and 4. A constructed Classic two-role battery read at transport version 4 is `FF 04 00 02 00 1D 1A 01 01 02`.

`t01` attempts an insecure socket first and allows a secure attempt when already bonded. Each bonded attempt has a 6-second deadline, and the unbonded attempt has a 12-second deadline. The Android sender queues application traffic through `e94`, `ty1.h` and `mu4`. The firmware's returned capabilities and timing remain model-specific.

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
- **Wireless microphone**. The RX has its own GATT service and appears in a distinct Flutter settings route. See the transport details below.
- **On-device playback**. GAIA feature `1D` defines 23 operations for file transfer, listing, playback and timers. The transport and the Flutter upload start request are documented below.


### On-device audio storage

`zf1` accepts the operation ID and a caller-supplied byte array. `oz0` and `gz5` forward the payload through the GAIA feature and route replies back to Flutter. The native bridge's 65,535-byte argument guard is a per-message limit. The normal Flutter upload path starts with `1D:01`. At `0xa62d3c–0xa62eac` it UTF-8 encodes the requested filename, checks a 240-byte limit, and allocates the name length plus seven bytes.

| Upload start offset | Size | Field |
| --- | ---: | --- |
| 0 | 2 | File index, unsigned little-endian |
| 2 | 4 | File size in bytes, unsigned little-endian |
| 6 | 1 | UTF-8 filename length in bytes |
| 7 | Variable | UTF-8 filename |

For file index 2 and 1024 bytes named `a.wav`, the constructed payload is `02 00 00 04 00 00 05 61 2E 77 61 76`. The filename only illustrates the encoding. For the extended start reply of at least 11 bytes, `0xa619c0` reads the session ID at offset 2 and the recommended chunk size at offset 4, both unsigned little-endian 16-bit integers. The app also has a short-response fallback.

| Operation | Payload from byte 0 | Evidence |
| --- | --- | --- |
| `1D:02` upload chunk | File index u16le, session ID u16le, sequence u16le, byte offset u32le, chunk length u16le and then chunk data | Flutter `0xa61168–0xa61540` |
| `1D:03` finish upload | File index u16le, session ID u16le and file CRC32 u32le | Flutter `0xa629b4–0xa62b94` |

The upload loop waits for each chunk acknowledgement before advancing. It allows up to three attempts with a 500 ms delay before retries. It awaits the finish result and has a best-effort abort path. Evidence is Flutter `0x10cff74–0x10d052c` and `0x10d0974–0x10d0f98`. The remaining reply formats and media limits are tracked in [OPEN.md](OPEN.md).

### Wireless microphone RX GATT

| Suffix of `8af0b4d0-8d24-4b6b-8c14-47c81a40xxxx` | Role |
| --- | --- |
| `0000` | Service |
| `0001` | Request characteristic, write with response |
| `0002` | Response characteristic, indications |
| `0003` | Event characteristic, notifications |
| `0004` | Transport Information, read |

`oe0` discovers all four characteristics. `ob6.d` requires transport information bytes `4D 57 02 00 FF 00` before entering the CCCD setup. `cp1` completes the response CCCD before subscribing to events and `ob6.e` requests an ATT MTU of 247. `vb6.a` accepts PDUs 2–255 bytes long. A PDU that fits MTU minus 3 is sent intact. Larger PDUs use a five-byte prefix `F0 <total PDU length:u8> 00 <zero-based index:u8> <fragment count:u8>` and up to MTU minus 8 data bytes per fragment. `ob6.f` reassembles each incoming characteristic separately and starts a 2-second expiry on the first fragment. These fields describe the RX transport. The microphone setting PDUs are still being traced.

### Comture USB DAC controls

`q51` and `pk6` supply seven-byte messages to the USB transmitter. This table covers that message layer. The transmitter handles model/interface details separately.

| Control | Seven-byte request | Value |
| --- | --- | --- |
| Read filter, gain and LED | `C0 A5 A3 00 00 00 00` | Reply offsets 3, 4 and 5 respectively |
| Read volume | `C0 A5 A2 00 00 00 00` | Reply offset 4. `FF` maps to UI zero, otherwise `100 − value`. |
| Set filter | `C0 A5 01 value 00 00 00` | Filter index |
| Set gain | `C0 A5 02 value 00 00 00` | Gain index |
| Set volume | `C0 A5 04 value 00 00 00` | UI zero becomes `FF`, otherwise `100 − UI volume` |
| Set LED | `C0 A5 06 value 00 00 00` | LED state |

The getter path in `q51.d–g` sends the request, waits 100 ms, then reads the reply via `pv5.m`. The setters use `pv5.t`. Apply these observations to the Comture path where the selected product exposes the matching control.
