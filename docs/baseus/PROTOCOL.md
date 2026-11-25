# Baseus Bowie MH1

The reference is Baseus Android 2.18.0, package `com.baseus.intelligent`. The XAPK SHA-256 is
`53453a50bd7f5d9475e2586801c082d25e28c4515b8bd5bad7af0ef7be338b22`.
Its 22 DEX files expose the device routing, command builders and UI callbacks. The ARM64 split includes
Thingclips BLE and OTA support and ByteDance audio processing. MH1's local control path goes through the Java
`ClassicBluetoothManager`, `ClassicBtDataRwManager` and `BluetoothDataWriteManager`.
The collaborator's `Baseus_MH1_headphones_ctl` archive supplies vendor-app captures on firmware 1.0.18.

## Transport

`DeviceManager.H0` selects Classic Bluetooth for MH1. `BluetoothDataWriteManager.b` leaves MH1 packets
unchanged, since it falls outside `DeviceManager.Q0`. The app opens standard SPP UUID
`00001101-0000-1000-8000-00805f9b34fb`. The hardware SDP capture shows RFCOMM channel 1.
Requests are `BA id optionalPayload`. Replies and unsolicited updates are `AA id payload`.
The raw dialect has no length field or checksum. PairFree uses the captured and app-derived reply sizes for this model
to handle split and coalesced reads. An `AA` byte inside a known payload is ordinary data.
Other Baseus models can have different lengths or envelopes. See the [APK catalogue](MODELS.md)
and the [transport family notes](TRANSPORT.md).

| Read | Write | Value or effect |
|---|---|---|
| `02` | | Battery. The capture has two `percent,index` pairs with indexes 0 and 1. PairFree displays the first as the headset battery. |
| `19` | | Five-byte version reply. Status 0, two version bytes, then a second copy. The first version byte packs major/minor in its high/low nibbles and the second holds the patch. `00 10 12 10 12` means 1.0.18. |
| `21 slot` | `22 slot action action` | Shared button assignment. Slots 0/1/2 are double press, triple press and hold. The read reply gives the slot and two action bytes. See the table below. |
| `23` | `24 flag` | Low latency. |
| `30` | `31 preset filters` | Active EQ identifier. See [equalizer](#equalizer). |
| `33` | `34 mode scene` | Noise off `00 ff`, transparency `02 ff`, noise cancellation `01 scene`. Scene codes 0x68 adaptive, 0x66 indoor, 0x67 outdoor, 0x65 commuting, 0x6c traveling, or 1–5 for custom strength. |
| `42` | `43 mode` | Spatial normal/off 0, music 1, cinematic 2. |
| `51` | `52 flag` | Wind noise reduction. |
| `53` | `54 flag` | Bass boost. |
| `74` | `75 flag` | LDAC. Changing it can interrupt the Bluetooth connection as the headset switches codecs. |
| `78` | `79 flag 00` | Sleep mode switch. The first response byte gives its state. `SleepHelperActivity` schedules the timer locally, and `SleepHelperViewModel.N` sends the zero final byte for either switch position. |
| `93` | `94 enabled level` | Volume limit. `00 ff` disables it. Enabled values are 75, 80, 90, 95 and 100 as decimal dB bytes, with `ff` selecting 85 dB. |
| `96` | `97 flag` | Dual-device connection switch. |

The vendor's `HeadPhoneMainActivity` uses `BA01` as a broad status query and the capture shows the resulting
burst of separate `AA` events. PairFree uses the individual setting queries. It skips the identity field
(`AA80`), so Bluetooth addresses never enter its device report. The allowlist excludes reset, reboot,
and firmware-update operations. The integration uses the Bluetooth path locally.

### Button assignments

The MH1 entries in `gesture_config_layout.json`, `gesture_config_layout_v2.json` and the matching function-list
assets give the same four assignable functions for all three slots. The old layout's default actions are
spatial on double, low latency on triple and assistant on hold.

| Action | Byte |
|---|---|
| Voice assistant | `04` |
| Low latency | `05` |
| Spatial audio | `07` |
| Bass boost | `0d` |

`GestureBleManager` writes the same action to both slots of the device protocol's dual-field layout. Firmware can
return other values. PairFree's choices are limited to the model's four functions, with the current mapping
shown only after the respective slot has replied.

### Equalizer

`EarEqDefaultRegulationPresenter.o/p/v/w` serializes each filter as four little-endian 16-bit values.
These are frequency in Hz, `120 + 10 × gain dB`, `10 × Q`, and filter type. The
`BA 31 preset` prefix is followed immediately by those records. There is no row count.
The custom ID is `65`. All eight custom rows use Q 1 and filter type 1 over the 100, 200, 400, 800,
1000, 3000, 6000 and 10000 Hz centers. Gain runs from −6 to +6 dB. The collaborator's +1, +2,
−1, −2 and end-stop captures independently confirm the gain conversion.

PairFree encodes the seven factory curves present in the capture set. Available IDs are 0 Baseus Classic,
1 Powerful Bass, 3 Hi-Fi Live, 6 Pop, 7 Jazz, 9 Clear Treble and 10 Acoustic.
The preset filters have their own center, Q and type values, so the writer sends each preset's captured
curve instead of projecting it onto the custom grid. The app's EQ UI checks spatial mode before writing.
PairFree offers EQ while `AA42` reports Normal. `AA31 01` acknowledges a write and `AA30` identifies
the selected preset or custom curve. `AA30` gives no custom gain bytes. PairFree can display a
custom curve it acknowledged during this connection.

## Virtual testing

PairFree Dev connected over Android emulator RFCOMM to a synthetic Bowie MH1. It displayed firmware 1.0.18,
70% headset battery and Indoor ANC. The status responses and stored changes in this test came from the synthetic headset.

| Action in PairFree | Captured write and readback |
|---|---|
| Switch to Transparency | `ba3402ff`, followed by `ba33` and `aa3302ff`. |
| Assign Bass Boost to double press | `ba22000d0d`, followed by `ba2100` and `aa21000d0d`. |
| Switch on sleep mode | `ba790100`, followed by `ba78` and `aa780100`. |
| Select Powerful Bass | `ba3101` plus nine filter rows, followed by `aa3101` and preset ID 1 in `aa30`. |
| Increase 100 Hz by 1 dB in a new custom curve | `ba3165640082000a000100…` plus the other seven filters. The peer acknowledged the write and returned custom ID 101. The Sound tab displayed +1 dB. |

JVM tests cover reply fragmentation and coalescing, exact EQ payloads, the guard for spatial mode and
the settings write allowlist.

## Remaining work

- PairFree has the local switch for an already active SoundFit profile. The device must send support
  and enabled-state replies before the row appears. The older MH1 capture contains the `BA 5B`
  request and no matching reply. The vendor hearing test and profile binding go through Mimi and
  Baseus authentication.
- The public US, EU and China catalogues return the same seven preset IDs and filter descriptions at
  firmware 1.0.18 and without a specified version. The collaborator's seven captured presets match
  that list. A different firmware catalogue would need its version and an EQ capture.
- The smart connection list, saved-peer commands and pairing action use the [capability and record
  layout](COMMANDS.md#smart-connection-peers). Captures can verify them on MH1 hardware.
- Android's Sleep audio panel loops a selected local file and applies the phone-side timer. The
  clock and playback run on the phone. The `BA 79 flag 00` switch remains the device's Sleep
  mode setting.
- The hardware source is a capture of the vendor app. Physical verification of PairFree can check settings writes,
  LDAC reconnect, presets, a custom curve and the three button slots on the same headset.
