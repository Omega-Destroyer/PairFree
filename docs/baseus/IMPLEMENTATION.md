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

For the five missing exact UUID rows and Baseus EX, PairFree attempts the two known
Baseus audio GATT triplets. The platform must find the configured write and notify
characteristics before opening the command channel. For a device with a separate LE address, the app can retry a unique exact-name
match when Bluetooth scanning is available. Other layouts still need a service
discovery capture. See the [priority model notes](PRIORITY_MODELS.md).

## Settings

- Audio sessions request battery and firmware first. Models with the corresponding
  panel rows may supply noise modes, spatial sound, wear detection, low latency,
  LDAC, volume limit, bass modes, smart multipoint or legacy dual connection. Settings
  appear after the matching state reply. Direct serial uses the known response sizes.
  A firmware variant with a different length may require a model-specific parser.
  Bowie H2, Storm 1, Storm 3, Bowie MC2 NC and Inspire XP1 also have the scene
  options established by the APK. MC2 NC and XP1 can adjust custom ANC strength.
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
  repeat days, alarm volume, snooze and any ringtone IDs already seen on the device.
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
  forget a disconnected device after confirmation.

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

The synthetic Sleep SK1 connected over RFCOMM. PairFree displayed the saved 07:01
alarm and a 30-minute auto power-off setting. Enabling Monday in the editor sent
clock sync `10 02`, save `02 02` with weekday mask `01`, and list readback `01 01`.
The fixture returned the updated alarm record and the editor closed.

The synthetic Bowie H1 paired for Classic audio. GATT opening timed out before
a command reached the fixture, including after the discovery fallback was added.
For GATT, the current test evidence covers packet handling at notification
boundaries and the configuration matched from the vendor source.

The remaining controls include advanced ANC and transparency scenes, the
separate `7A/7B` sound settings flow, SoundFit and assisted multipoint pairing.
The SK1 alarm ringtone catalogue comes from `app_alarm_default_resource` and the
full list and preview are still open, along with SK1 EQ profile choices and the
phone-side sleep media player. The MH1 sleep helper's phone-side timer is also open.
The [command reference](COMMANDS.md) gives the fields established so far.
Public EQ coefficients outside the generic encoder's range stay in the research
table with their issue noted. Physical captures can confirm the reply lengths and
coefficients for those presets and verify the new controls end to end.
