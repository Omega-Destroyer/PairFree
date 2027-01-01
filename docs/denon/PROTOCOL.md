# Denon wire protocol

Command IDs, selectors and bytes below are hexadecimal. Sizes, percentages, frequencies and firmware numbers
are decimal. Each connection starts with empty state. A Bluetooth name selects a candidate route. Neither the
standard serial service nor the shared Airoha service identifies Denon by itself.

## PerL and PerL Pro: GAIA

`BluetoothCommunicator.ConnectingThread`, `GAIACommand`, `GAIAResponse` and the Flutter `command.raw` bridge
use Classic RFCOMM, SPP `00001101-0000-1000-8000-00805f9b34fb`. PerL Pro's observed Bluetooth name ends with
a space and three digits. Remove the suffix for matching and mask it in reports. The PerL catalogue name and
the same optional suffix rule are untested. PairFree checks the response before sending further reads.

| Field | Encoding |
|---|---|
| Start, version, flags | `FF`, then `01`, `03` or `04`, then flags. Bit 0 adds an XOR checksum at the end, bit 1 selects a two-byte length. |
| Payload length | One byte or big-endian u16. Excludes vendor, word and checksum. Short length on version 1. |
| Vendor and command | Big-endian u16 each. `6872` uses the Nura command number and bit 15 for an acknowledgement. `001D` uses feature bits 15–9, type bits 8–7 and seven operation bits. |
| Payload | `6872` replies start with status (`00` success). For `001D`, type 0 is request, 1 event, 2 reply, 3 error. Successful replies start directly with the result. |

The app's information reads use GAIA 1. Its raw path can send GAIA 4 with extended length on the Pro. The
tested Pro answered both with GAIA 3. The shared `Gaia3Parser` accepts version 1 only when requested by Denon.

### Opening and refreshing

1. `FF 01 00 00 68 72 00 01` → `FF 03 00 09 68 72 80 01 00 04 2C 1D 80 00 06 DE A7` (synthetic identity).
   `GetDeviceInfoResponse` reads two big-endian u32 values after status: serial and firmware.
   `getDeviceType` and `NuraBluetoothManager.handleConnected` give these exclusive upper limits:
   serial 30000000–49999999 and firmware ≥250000 for PerL, 70000000–89999999 and ≥450000 for Pro.
   The example identifies PerL Pro firmware 450215. Discard the serial.
2. `FF 01 00 00 68 72 01 62` gets `8162`. After status, `GetExtendedDeviceInfoResponse` reads serial u32,
   firmware u32, base serial u32, pair number u16, peer serial u32 and signed peer RSSI i16, big-endian.
   Equality of serial and base serial means primary right. RSSI `8000` means no peer. Keep only the model,
   firmware, side, link status and signal. `IndicationFromHeadset.parse` takes two bytes after status on `000E`.
   Identifier `0A` means a peer transition; refresh extended information. An event cannot satisfy a pending read.
3. `FF 04 02 00 00 00 1D 00 01` → `FF 03 00 0D 00 1D 01 01 00 0D 01 0C 01 01 03 04 02 06 02 00 04`.
   The first payload byte is the continuation flag. Remaining pairs are feature and version. Ask `0002` for
   the next page only on a continuation with new entries. The hardware returned a single page. Feature `06`
   is reserved for upgrades; leave it alone.
4. When feature `0D` is present, `1A00` reads the list of supported battery components (`1B00`: `01 02 03`).
   Keep unique IDs `01` left, `02` right, `03` case. `FF 04 02 00 03 00 1D 1A 01 01 02 03` →
   `FF 03 00 06 00 1D 1B 01 01 4B 02 46 03 FF`: 75%, 70%, case unavailable. Accept only advertised
   components and levels 0–100; the `FF` sentinel clears a stale reading. Merge partial level events.
5. Refresh extended information and battery levels every 30 seconds where discovery succeeded. Opening and
   polling never authenticate, write settings or subscribe to events.

### Unlocking settings

In Denon Headphones, `NuraBluetoothPlugin` handles `manager.connect.proceed` and passes the key and nonce
to `NuraBluetoothDevice.proceedWithConnection`. `NativeWrapper` calls `libnura-crypto.so` for the
authentication exchange. PairFree has no account or key provisioning client. It generates a fresh nonce
locally and requires the owner to supply the key for this pair.

On a verified PerL or PerL Pro, entering the key in Sound starts the
[authenticated settings session](PERL.md) on this same channel. Pro EQ requires Pro firmware ≥450203.
Encrypted reads answer with `800A`; firmware 450215 answered writes with `800A` or `A00A`. Accept the
latter only for an outstanding write. Check the tag and both statuses. Read back every edited setting;
entering discoverable mode is a confirmed action with only an acknowledgement.

## AH-C500W and AH-C840NCW: RACE

`BluetoothCommunicator.ConnectedThread` uses `00000000-0000-0000-0099-aabbccddeeff` over RFCOMM.
`isAirohaDevice` also recognizes this advertised service in reverse byte order.
`ConnectedThreadAirohaLE`, `GattLinkParam` and `UuidTable` select the following GATT route with LE Audio:

| Service | Characteristic | Direction |
|---|---|---|
| `5052494d-2dab-0341-6972-6f6861424c45` | `43484152-2dab-3241-6972-6f6861424c45` | Write |
| Same | `43484152-2dab-3141-6972-6f6861424c45` | Notify, CCCD `01 00` |

Use the same RACE byte stream on either channel. Each GATT write carries at most the negotiated MTU minus three,
capped at 512 bytes. Reassemble fragmented notifications. The frame is `05`, type (`5A` request, `5B` response,
`5C` or `5D` device event), u16 little-endian length **including** the command ID, u16 little-endian ID and
payload. There is no checksum. Serialize requests. A success ACK can precede a result on `5D`.

| Request ID and payload | Result | Source in the app |
|---|---|---|
| `0CC4` empty on GATT | `00 40` required before model read | `CommonStageGetDeviceRole`, `AirohaConnector` |
| `2C83 20 00` | `00 20 00` then 21 model bytes; require exactly one of `C500` or `C840` | `NuraBluetoothManager.getModelName`, `CustomCmdListenerToGetModelName` |
| `0CD4` empty | `00 side`, 0 left agent, 1 right | `MmiStageCheckAgentChannel` |
| `0D00` empty | Pairs of type and destination ID, no status. One type `05` identifies a peer. | `MmiStageGetAvaDst` |
| `1C07 00` | `5D` payload `00 00 count` then agent version bytes | `MmiStageGetFwVersion`, `DeviceInfoListener` |
| `0CD6 role` | `00 role level`. Roles 0 agent, 1 present partner, 2 case. Mask with `7F`, accept 0–100. | `MmiStageTwsGetBattery`, `BluetoothCommunicator.CustomCmdListener` |
| `2C83 selectorLE` | `00 selectorLE value…` | `RaceCommands`, `BluetoothCommunicator` |
| `2C82 selectorLE value` | `00 selectorLE`; read back the selector | `CustomCmdListenerTouchControl`, `CustomCmdListenerEQSwitch` |
| `1101 action 00` | Status only. `02` pairing, `B1` enable LE Audio, `B2` disable LE Audio. Confirm first. | `NuraBluetoothManager.enterPairing`, `BluetoothCommunicator.setLEAudio` |

`05 5A 04 00 83 2C 20 00` asks for the model. The app can also read Device Information `180A`/`2A24`.
PairFree uses the RACE response on the selected link to avoid correlating separate addresses by serial.
`05 5A 05 00 82 2C 1F 00 01` turns touch **off**. A successful `05 5B 05 00 82 2C 00 1F 00` acknowledges
the request; `05 5A 04 00 83 2C 1F 00` → `05 5B 06 00 83 2C 00 1F 00 01` confirms the new state.

`airohaCommonBlock` uses a text comparison against `3.3.3` or `3.3.31`. The second term adds nothing to
the first. For example, `3.3.10` uses individual reads. On eligible firmware selector `0022` returns
`00 22 00`, 13 private serial bytes, touch, codec, auto-pause, EQ, Multi-point, Music Takeover and LE Audio
in that order. Discard the serial. Accept auto-pause values 0–2. Fall back to individual reads on failure.
Music Takeover has its own **numeric** version check. See [settings.md](settings.md) for each selector and value.

On `0901` notifications the module precedes status: `65 00`, `66 00`, `67 00` give single battery updates,
`68 00` a link change and `05 00` a noise change. A `5D 0D00` updates destinations. An incoming `5A 0900`
payload `14 00 00 side` signals a handover. Refresh roles before assigning levels again. See
`AirohaMmiMgr.checkNotifyFromDevice`, `checkTwsLinkStatusChangeReport` and `isDeviceRhoDone`.

### Audio and storage

`0A00 keyLE maxLE` returns `lengthLE data` without a key echo or status. Keep one such read pending, check
the declared length and stop on timeout. The maximum is 1000 for chip and PEQ, 100 for names and key maps.
`0D01` relays to the single discovered peer: `05 id` and a complete RACE frame. Require `5D` on the outside,
the right destination, exact inner length, matching ID and `5B` inside. Never use a guessed destination.

`AirohaConnector` reads chip name `1002`. AB157/158/159, MT283 and MT2851 prefixes use the newer branch.
AB1565/1568 or remaining MT use `1001` byte 0 > 1 to select it. An unknown branch ends storage discovery.

- `MmiStageGetAudioFeatureCapability` on the newer branch sends `0E30 00 01 00 00 00 00`. The vector begins
  two bytes into the payload, with at least six entries. ANC requires byte 0 ≥ 1; PairFree also requires
  byte 1 ≥ 2 for hybrid transparency. Byte 7 equal to 2 enables a final `02` on each mode and gain write.
  `0901 05 00` → `05 00 00 filter [gainLE] [mode]`. Filters `00`, `01`–`04`, `05`–`07` or `0C`–`0E`
  mean off, cancellation and transparency respectively. Other filters grant no write. `0E06` payloads are
  `00 0B` off, `00 0A 01 00` cancellation or `00 0A 05 06` transparency. Only a successful `5B 00 0A`
  permits the latter two to be followed by `00 0F 00 00` (0 dB). No persistent gain change. Read the mode back.
- `MmiStageGetKeyMap` reads `F2D6` on the newer branch and `F2E7` on the older. Each record contains type,
  key ID, event u16LE and state mask u32LE. Display only unambiguous assignments. No default restoration.
- `MmiStageGetClassicUserDeviceName` reads `F203`. When both values agree, the user can confirm a name of up to
  30 UTF-8 bytes. Keep the Denon prefix for rediscovery. `MmiStageSetClassicDeviceName` writes `0A01 03 F2`
  followed by the name without a terminator. Recheck the peer, write the agent, then the peer after success,
  then check both values. A destination change cancels the transaction. If a reply was outstanding when
  the peer or role changed, defer further storage operations until reconnect to avoid accepting a stale reply.
  Never retry, restart, or write a different key. An interrupted change may need repair
  in Denon Headphones.
- `AirohaPeqMgr`, `PeqStageReadAudiPath`, `PeqStageReadPeqSubset`: path key `E401` (`F233` older), count u16LE
  then pairs of u16LE path and group key. Accept only path 0 and `E402` (`F234`). Groups are a u16LE count,
  each a u16LE entry count and four bytes per entry. First entry's last u16LE is the coefficient key. Only
  `E42C` (`F27C`) selects custom category 101 (a table without it is still written to; the curve is then shown once saved). `EF00` stores a five-byte header then 18-byte bands: enabled,
  type, frequency, gain, bandwidth and Q (four signed i32LE hundredths). `EF10` holds category, payload ID,
  rate mask (i32LE), band count u16LE and master gain i32LE. Require five active bands and matching extension
  before displaying gains.
- Writing the AH curve follows `AirohaPeqMgr.UpdateAndSavePeqData` (the flow in [JBL's notes](../jbl/PROTOCOL.md), section 11.2):
  the sync frame, real-time coefficients, then `EF00`, `EF10`, `EF20`, `E42C`, the group table and the save status, relayed to the
  other earbud first, then the custom group is picked. PairFree reads `EF00`/`EF10` again afterwards. Denon differs from JBL in:
  the peak is written twice (8 bytes) in the sync and in `EF20`; `PeqBandInfo` holds floats, so the library gets their exact values
  and the stored hundredths are cut, not rounded; payload ID 101, rate mask `0x66`, auto-rescale off, master gain 0. The high shelf
  (type 4) and the peak were checked against the app's own `libnative-peq.so` (`data/denon/peq_vectors.json`, 30 curves at four
  rates). Only these equalizer keys are written.

### Connected devices and Auracast

- `9009`, no payload: status, count, then a length byte and a name per host (`get_airoha_connected_device_list` in the Dart
  snapshot). Read on connecting and with the periodic refresh.
- Auracast is the Airoha broadcast sink `2200`–`2209` that Technics also uses (`TechnicsBroadcast`). The Java bridge's
  `joinSelectedAuracastChannel` stops the scan, sets the code, resets the selection, waits a second, selects and plays.
  `_firmwareVersionCheck` gates it: AH-C500W from firmware 3.3.3, AH-C840NCW from 3.3.31. Scanning, joining and stopping
  happen only when the user asks; broadcast codes stay out of reports.

## Never send

See [OPEN.md](OPEN.md) for the exclusions. Both sessions check a closed set of requests at serialization time.
Device reports omit the Bluetooth name, pair number, serials, raw replies, keys, authentication data, user names and connected hosts.
