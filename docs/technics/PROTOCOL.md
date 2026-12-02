# Technics Audio Connect protocol

## Sources

The reference is Android `com.panasonic.technicsaudioconnect`, Audio Connect 5.0.1 (104). APK SHA-256 is `20bc4ceab726768fd8eb806e408fb1ec7c516deb29a97fd3815d8c94f8e671ae`. JADX exposes the Panasonic model and UI layers, five `DeviceMmiAiroha*` implementations, the corresponding Airoha SDKs, and their Java serializers. The [command inventory](../../data/technics/commands.json) records the identifiers declared by `com.airoha.libbase.RaceCommand.constant.RaceIdPana`. The package also contains a legacy copy for AZ70W.

An independently published Windows implementation traces the AZ100E `00A1` over RFCOMM. Its captures corroborate the basic framing, UUID, and outside sound, ambient type, adaptive ANC and delay writes. TechnicsPods provides another implementation of the connection, battery and noise control. PairFree has no physical Technics measurement of its own. [AZ100E capture and protocol](https://github.com/benk7557/technics-az100-windows-app/blob/fe4ce85/docs/PROTOCOL.md) [TechnicsPods](https://github.com/MartinKayJr/TechincsPods/tree/a378106)

## Transport and recognition

Classic RFCOMM is resolved with SDP using `00000000-0000-0000-0099-aabbccddeeff`. PairFree can also try standard SPP or an Airoha GATT service at the paired address. A named LE sibling can be discovered when the platform supports scanning. The GATT service is `5052494D-2DAB-0341-6972-6F6861424C45`. The write and notify characteristics are `43484152-2DAB-3241-6972-6F6861424C45` and `43484152-2DAB-3141-6972-6F6861424C45`. These UUIDs are shared across brands. PairFree uses a model name to offer Technics, then verifies the exact catalogue family with command 0 before it reads settings or emits any write.

On Android 13 and later, Audio Connect's `BluetoothManager.isLEAudioConnection` checks whether the paired address belongs to the LE Audio profile's connected-device list. `DeviceManager` passes that result to the MMI. Generations 3–5 then select `GattLinkParam` for an active LE Audio connection and `SppLinkParam` otherwise. The stored LE Audio option and the live profile are separate. PairFree opens GATT directly for an LE-only bond or when Android reports the LE Audio profile connected. Otherwise it attempts Classic first, with GATT as its fallback. If a permitted scan is needed, it also looks for the corresponding `LE-` product name.

`StageGetLeAudioSetting` reads command 89 (`0059`), with one mode byte after the response status. `StageSetLeAudioSetting` sends command 90 (`005A`) with one byte, `00` for off or `01` for on. The vendor stage expects a `5B` status response and sends no commit command. PairFree reads 89 to verify the stored mode after the write, or during initialization if the control link drops and recovers. The reconnect path reads the mode without resending the write.

```text
05 type sizeLE[2] idLE[2] payload...
size = 2 + payload length
5A = request   5B = response   5D = indication
```

Most replies begin with status 0 on success. PEQ bank replies begin with a two-byte module ID and then status. An EQ NV read begins with a two-byte body size. Keys, battery and firmware may acknowledge first and return their data in a subsequent indication. The Airoha transport splits outgoing bytes into ATT-sized writes. PairFree feeds fragmented and coalesced input to the common RACE parser and waits for the matching payload when an acknowledgement has no data.

## Identification and state

In command 0's reply, bytes following status give the model ID (u16 LE), revision, and optional capability bytes. The first capability byte uses bit 2 for the earbud LED, 3 for a configurable outside sound cycle, 4 for touch controls, 5 for key customization, 6 for changing outside sound during a call, and 7 for an audio delay setting. The second includes bit 1 for headset call button customization, 2 for ANC adjustment, 3 for the fit test, 4 for charging errors, 5 for expanded prompts, 6 for multipoint behavior, and 7 for LE Audio. The third uses bit 0 for safe maximum volume. Interpret each byte within the generation that produces it.

| Query (hex) | Command payload | Successful data after status |
| --- | --- | --- |
| 0000 | empty | Model ID, revision, capabilities |
| 0CD4 | empty | Agent physical side, 0 left or 1 right |
| 0CD6 | role | Role and battery percentage. Role 0 is agent, 1 is partner |
| 0040 | empty | Case battery percentage |
| 1C07 | role 0 | Role, string byte count, firmware ASCII |
| 0012 | empty | Codec, sample rate, channel mode, bitrate and other stream data |

For earbuds, role and side are combined before publishing left/right battery. A value above 100 makes the percentage unavailable. Headphones display a single battery. The connected codec byte is 1 SBC, 2 AAC, 3 aptX, 4 aptX LL, 5 aptX HD, or 6 LDAC among the Bluetooth codecs.

## EQ

The active PEQ bank comes from module 0 of `0901`. Write `0900` with payload `00 00 bank` to select a bank. Panasonic commands 12/13 in the decimal inventory are separate; the app's sound mode selection uses the Airoha bank. Off/Direct = 0, BASS+ = 1, VOCAL = 2, Custom = 3, TREBLE+ = 4, DYNAMIC = 5, SUPER BASS+ = 9, Custom 2 = 10, and Custom 3 = 11. The AZ70W uses the short list (0, 1, 2, 3). Generation 2 adds 4 and 5. Generation 3 adds 9 and names 0 Direct. Generations 4 and 5 add 10 and 11.

Read `0A00` with `keyLE 1000LE` for the currently selected custom slot. Keys `EF00`, `EF01`, and `EF02` correspond to slots 1, 2, and 3. Records start with five bytes of rescale data, then one 18-byte record per filter. The filter holds enable, type, frequency, gain, bandwidth, and Q. The last four are signed 32-bit little-endian integers scaled by 100. Type 2 is peaking and type 3 is a low shelf. PairFree validates the widths, filter types, frequency order, and gain range before using the curve.

AZ70W and generations 2 and 3 use 100, 315, 1000, 3150 and 10000 Hz at Q 2. Generations 2 and 3 use –5 and –6 dB of master gain respectively, and pass rates `01`, `02`, `05`, and `06` (44.1, 48, 88.2 and 96 kHz) to `0E03`. That preview has a zero phase byte, a little-endian rate count and two zero bytes, followed by blocks of rate ID, coefficient count, and little-endian coefficient shorts. The AZ70W uses the AB153x native implementation with 0 dB master gain and the first two rates. The newer native library accepts Q directly and sorts using full gain precision. The legacy library accepts bandwidth and compares whole-decibel differences. AZ100 and A1000 use a fixed 20 Hz correction (−0.5 times the bass control) followed by 110 Hz low shelf (Q 1) and peaks at 250, 500, 1000, 2500, 4000, 8000, and 12000 Hz. The peaks use Q 3 for 250–1000 Hz and Q 3.5 for 2500–12000 Hz. Their master gain is –7.5 dB.

The confirmed device save uses separate coefficient and UI keys. AZ70W and generations 2 and 3 use coefficient key 62076 for Custom. Generations 4 and 5 use 58412 through 58414 for Custom 1 through 3. The coefficient record is the preview body with its phase byte removed. The save reserves the payload length using `0A03`, writes the fixed key with `0A01`, and applies the coefficients via `09FD` with payload `00 keyLE`. The SDK's reserve stage accepts a nonzero status. The write and apply stages require zero.

Earbuds resolve the relay peer with `0D00`. Only destination type 5 is used to wrap a peer command with `0D01`. PairFree saves the coefficients and then the UI record. It reads them back from each participating side and verifies that the active bank stayed the same. See the [settings map](SETTINGS.md) and [virtual testing](VIRTUAL_TESTING.md).
