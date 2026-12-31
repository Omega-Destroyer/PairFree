# PairFree Baseus implementation

PairFree matches the 140 production audio names admitted by Baseus Android 2.18.0,
plus the corresponding Bluetooth aliases. The test entry and three partial records
in the [APK catalogue](MODELS.md) are retained as research evidence.

| Models | Connection and framing |
|---:|---|
| 83 | Unwrapped BA/AA over GATT. 77 names have exact fixed UUID triplets. |
| 31 | Direct RFCOMM BA/AA, including the existing Bowie MH1 session. |
| 25 | Length- and CRC-checked 78 9C wrapped RFCOMM. |
| 1 | Sleep SK1 alarm frames over RFCOMM. |

For `Baseus EX`, the one model on the app's discovery list, the Android app first does as Baseus' app does (the first service, its
first characteristic notifying, its second written to). For it and the five models the layout list lacks in every region, PairFree
attempts the known Baseus audio GATT triplets. The platform must find the configured write and notify
characteristics before opening the command channel. For a device with a separate LE address, the app can retry a unique exact-name
match when Bluetooth scanning is available. Other layouts still need a service
discovery capture. See the [priority model notes](PRIORITY_MODELS.md).

## Settings

- Audio sessions request battery and firmware first. Models with the corresponding
  panel rows may supply noise modes, spatial sound, wear detection, low latency,
  LDAC, volume limit, bass modes, smart multipoint or legacy dual connection. Settings
  appear after the matching state reply. Direct serial uses the known response sizes.
  A firmware variant with a different length may require a model-specific parser.
  The model-specific ANC profiles follow the APK's scene lists and slider ranges.
  The Bowie H1 Pro profile requires firmware 3.x. The Bass BH1 NC and EH10 NC
  gain Adaptive on firmware 1.1.16. MC2 NC custom strength uses levels 1 to 3.
  When an extended report contains a transparency value, PairFree reuses it.
- EQ uses the coefficient rows in the [derived preset table](../../data/baseus/eq-presets.json).
  The session checks the current EQ ID, catalogue channel, spatial state and
  negotiated write limit before presenting the curves. It follows the APK's
  ID-only and dual-bank preset exceptions. Generic custom EQ uses the stock eight
  frequencies or the alternate grid selected by `DeviceManager.Y`. The two-bank
  editor and the ID-only models currently offer presets where the data supplies them.
  The active preset comes from `AA 30`. Custom gains appear after PairFree receives
  acknowledgement of its own write. The session does not restore a curve on reconnect.
- Gesture slots and choices come from the model's bundled settings. The session uses
  the split or shared v1 layout or the v2 format selected by `AA 8B`. The app sends
  writes to a slot after receiving its assignment. V2 slots with an ANC cycle or
  camera shutter action offer the child options from the catalogue after readback.
  The ANC cycle requires at least two modes. Shutter timing is stored on the device.
- Sleep SK1 uses the separate `55 AA` protocol. The alarm editor lists complete
  alarm records and can add, enable, edit and delete schedules. It exposes the
  repeat days, alarm volume, snooze and all three ringtones in the public SK1
  catalogue. A preview can stop from the editor and times out during a live session.
  The Sound tab offers the three speaker EQ presets from the public channel-100
  catalogue.
  PairFree syncs the local clock when saving and reads the alarm list back after a
  write. It also edits the 0 to 120 minute auto power-off timer and offers Standard
  and Enhanced sleep volume after firmware reports those settings.
- The six AeQur models with lamp support have their own mode, color and brightness
  controls where applicable. The lighting panel waits for a reply in the model's
  format. The three models with the Dynamic sound panel can select Off, Bass and
  Dynamic, with three bass strength choices when the firmware reports a level.
- The Smart connection panel, including on Bowie MH1, reads and assembles saved
  peers when multipoint and the firmware capability are both enabled. It can
  connect a saved device if a slot is free, disconnect a connected device and
  forget a disconnected device after confirmation. It can also enter and exit
  pairing mode when the peer list shows a free slot.
- Find earphones rings the left or right side on the models whose layout lists it. Rapid mode, the left and right adaptation and the ear
  tip use counter (with a confirmed reset) show on their models once the headphones answer. The device report prints the last reply to each
  read, without the paired devices' list, the quick call number or the speaker's alarm list.
- Quick call, the hearing break reminder and its quiet hours, personalised noise cancelling with its measurement, and the clock of the
  headphones with a screen follow the APK. The equalizer is withheld while `48` reports a high-resolution codec.
- Reply-gated channel balance uses `7A/7B`. SoundFit switching requires both a
  capability reply and evidence of an active SoundFit profile in that session.
- On Android, SK1 and models that report the Sleep mode setting offer a phone-side
  sleep player. It loops a user-selected file through the current audio route and
  stops at the selected duration or when the audio route disconnects. It uses
  a media playback foreground service with a Stop action.

## Verification and remaining work

The Android build and JVM tests exercise device lookup, packet framing, known GATT
notification boundaries, reply gating, gesture writes, alternate-grid EQ and
Sleep SK1 framing and alarm writes, lighting layouts, dynamic sound and multipart
peer replies. The GATT and serial tests use synthetic fixtures. The
[MH1 protocol](PROTOCOL.md) also compares its writer to the collaborator's hardware
capture. Physical verification of the newly routed models remains open.

A synthetic Bowie MC2 NC connected through Android's RFCOMM stack on the emulator.
PairFree displayed left 75%, right 70% and case 79%. Selecting Transparency sent
an inner `BA 34 02 FF` and read back `AA 33 02 FF`. Editing the left single press
sent `BA 8D 00 03 00` and read that assignment back with `BA 8C 00 03`. A later
run selected Traveling and saw `BA 34 01 6C` followed by `AA 33 01 6C`. Assigning
Noise control to left double press and adding Cancelling to its cycle produced
`BA 8F 00 00 06 02 01 00` with matching `AA 8E` readback and updated toggles.
With synthetic capability replies, the same model sent pairing start and stop
`BA 3C 01/00`, wrote a balance step with `BA 7B` and read it back through
`AA 7A`. SoundFit Off sent `BA 4F 00` and updated the row after `AA 4F 01`.

The synthetic Sleep SK1 connected over RFCOMM. PairFree displayed the saved 07:01
alarm and a 30-minute auto power-off setting. Enabling Monday in the editor sent
clock sync `10 02`, save `02 02` with weekday mask `01`, and list readback `01 01`.
The fixture returned the updated alarm record and the editor closed. On the same
emulator, choosing Human Voice Enhancement sent opcode `12`, behavior `02`,
payload `0C`, and a matching readback. Ringtone 2 preview sent `05 02 02 01 40`
and automatically stopped with `05 02 02 00 40` about 12 seconds later. Selecting
a WAV from Downloads preserved the file across the Bluetooth reconnect. Playback
continued while PairFree was backgrounded and stopped from the Device panel.

The synthetic Bowie H1 paired for Classic audio. GATT opening timed out before
a command reached the fixture, including after the discovery fallback was added.
For GATT, the current test evidence covers packet handling at notification
boundaries and the configuration matched from the vendor source.

## Remaining evidence

- SoundFit profile creation follows Baseus and Mimi authentication before the
  hearing test produces a device profile. The local switch is implemented.
  The proprietary profile workflow and its authenticated services remain outside
  PairFree's offline app.
- **A bug of Baseus' app, copied on purpose** (owner, 2026-11-29). Its encoder leaves a negative value out of a filter row (a gain below -12 dB, or
  a negative Q), so 205 rows in 108 preset banks on 11 models go as 6 bytes instead of 8. PairFree sends the same bytes. How the headphones read
  a short row is not known from the app: if such a preset sounds wrong, a user's report (the model, the preset, what it sounds like, and
  whether it also sounds wrong from Baseus' app) would let it be fixed, for example by holding the gain at -12 dB. Two banks hold text where a
  number belongs, which the app cannot send either.
- Physical testing of the added controls and the discovery-dependent GATT
  layouts remains open. The [command reference](COMMANDS.md) records the
  APK and public catalogue evidence.

## Bass BC1

The [BC1 quick guide](https://www.manualslib.com/manual/4015521/Baseus-Bass-Bc1.html?page=15)
lists low latency, three spatial modes and bass boost. The static layout in
`catalogue.json` omits them. Keep the APK evidence intact. Only the exact
direct RFCOMM product uses `BaseusBc1` in the catalogue session.

* Read `23`, `42` and `53` once on connect. Only a binary `23` enables
  `24`. A missing answer times out after 800 ms. Silence cannot establish that
  firmware lacks a feature.
* On firmware **3.0.15**, use the reported mapping below. Skip the queued
  `55` query once the firmware is known. Ignore saved calibration without
  changing it. Each control still needs a valid live reading.
* Other firmware also queries `55`. Label one observation per connection in Device after changing the official
  app settings. Three distinct observed spatial IDs in 0–2 map to Normal,
  Music and Cinema. Only the observed Normal ID permits EQ once mapped.
* Compare the two Normal readings with just bass changed. Exactly one of
  `53` and `55` must change from zero to one, while the other stays constant
  or absent. Send only the matching `54` or `56` flag, never both.
* The local calibration is keyed by device and firmware. Clearing it sends
  nothing. There are no assumed defaults. The report includes read outcomes
  and the last write result. Only acknowledgement 01 plus a matching new
  read counts as confirmed.

### Owner report on firmware 3.0.15

The owner tested low latency, notification buttons, bass boost and all
three spatial modes with the calibration build. The PairFree 0.45.0-dev
Android report from 2026-12-31 identifies a direct RFCOMM Bass BC1.

| Read or acknowledgement | Payload | Meaning |
|---|---|---|
| 19 | 00 30 0F 30 0F | Firmware 3.0.15 |
| 23 | 00 | Low latency off |
| 42, 43 | 00, 01 | Normal, with successful write and matching readback |
| 53, 54 | 01, 01 | Bass boost on and write acknowledged |
| 55 | No reply | Timed out on this connection |
| 30 | 0A | Acoustic preset |

The four labelled observations mapped Normal to 0, Music to 1 and Cinema
to 2 and selected the 53/54 pair. The report contains the final Normal
reading. The owner then confirmed the automatic build worked without
calibration, the settings persisted after reconnecting and changes synced
in both directions with the Baseus app. Replay tests also cover first use
without saved samples. EQ interaction was not separately confirmed on
hardware.
