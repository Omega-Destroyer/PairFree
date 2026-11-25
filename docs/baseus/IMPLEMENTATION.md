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
  writes to a slot after receiving its assignment. V2 actions that require an
  additional child configuration remain under investigation.
- Sleep SK1 uses the separate `55 AA` protocol. PairFree reads battery, the number
  of saved alarms, the EQ ID and the power-off timer. It offers the Standard and
  Enhanced sleep volume settings when the firmware reports one of them.

## Verification and remaining work

The Android build and JVM tests exercise device lookup, packet framing, known GATT
notification boundaries, reply gating, gesture writes, alternate-grid EQ and
Sleep SK1 framing. The GATT and serial tests use synthetic fixtures. The
[MH1 protocol](PROTOCOL.md) also compares its writer to the collaborator's hardware
capture. Physical verification of the newly routed models remains open.

A synthetic Bowie MC2 NC connected through Android's RFCOMM stack on the emulator.
PairFree displayed left 75%, right 70% and case 79%. Selecting Transparency sent
an inner `BA 34 02 FF` and read back `AA 33 02 FF`. Editing the left single press
sent `BA 8D 00 03 00` and read that assignment back with `BA 8C 00 03`.

The synthetic Bowie H1 paired for Classic audio. GATT opening timed out before
a command reached the fixture, including after the discovery fallback was added.
For GATT, the current test evidence covers packet handling at notification
boundaries and the configuration matched from the vendor source.

Additional firmware-specific controls include lamp effects, advanced ANC scenes,
dynamic sound variants, peer-list operations, SoundFit, v2 child actions and
the Sleep SK1 alarm editor. The [command reference](COMMANDS.md) gives the fields
established so far. Public EQ coefficients outside the generic encoder's range stay
in the research table with their issue noted. Captures can confirm the encoder
and reply lengths required to expose those presets.
