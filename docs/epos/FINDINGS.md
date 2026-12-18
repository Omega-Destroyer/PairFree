# EPOS — findings

EPOS Connect 2.5.0 (package `com.eposaudio.eposconnect`, versionCode 216, 12.5 MB, SHA-256 `e59a6b5a…1a68`) is a native Android app for EPOS enterprise headsets.

The app uses SPP, not BLE, for the supported products. `supported_devices.json` marks every entry `"bluetoothMode": "SPP"`. The Java side opens an RFCOMM socket and tries a fixed list of service UUIDs; the native library `libsrcp-lib.so` (from the ABI split, 465 KB in the armeabi-v7a split) owns the framing and the command table.

The native library names its channels and converters:

- `srcCore::SPPFramer`
- `srcCore::GaiaChannel`, `srcCore::GaiaDatagram`, `srcCore::GaiaEventsChannel`
- `GaiaConverter` with preprocess/postprocess and typed encode/decode
- `srcCore::NautilusChannel` and `srcCore::NautilusCodec`
- `srcCore::ElmarChannel`
- `SecomDialectConverter`

`GaiaChannel` and `GaiaDatagram` show that the wire protocol is GAIA. The Java `Commands` class gives the command ids the app sends, and `p112z2` holds the app's setting enums.

## What the app reads

- **Device list:** `assets/devices/supported_devices.json` maps the screen name, Bluetooth name, product id, SPP mode and whether firmware update/pairing are available.
- **Commands:** `com.epos.bluetoothnative.custom.Commands` returns JSON `{commandId, params, deviceId}` to the native bridge. The native library turns it into a GAIA frame.
- **Settings:** `p112z2.EnumC0469m` lists the app's setting names: SmartPause, CallEnhancement, SideTone, VoicePromptLanguages, AudioLimiter, ToneAndVoicePrompts, VoiceAssistant, Multipoint, NoiseCancellationValue, AutoPowerOff, BatteryPercentage, ChargingState, SoundPreset, NoiseCancellationState, ModeEx, AdjustableAncLevel, AdaptiveANCStatus, DisableHearThroughInCallStatus, BoomArmSide, Normalizer, MediaMode, BusyLight, FactoryReset.

## What the app shows

The English strings name ANC, Adaptive, ANC Level, TalkThrough, Noise Cancellation, Equalizer, Neutral, Club, Movie, Speech, Director, Call Enhancement, Sidetone, Bluetooth Multipoint, Voice Assistant, Voice Prompt Language, Tone & Voice Prompts, Battery, Firmware Version, Boom Arm Side, Busy Light and Media Mode.

The app's chip enum is `Capricon`, `Scorpio`, `Osbourne`, `Airoha`, `Unknown`. That enum is about the headset platform, not the wire protocol.

## What is not established

- The exact SPP UUID that answers first is not recorded; the app tries a list beginning with `A2129FF3-081B-4C45-8AFE-469D9C4842EB`.
- The GAIA vendor id and the setter command ids are inferred from the native `GaiaChannel` and from the getter/setter pairing in `Commands`.
- No EPOS headset was available for a capture.

## Files

- [PROTOCOL.md](PROTOCOL.md) — SPP transport, GAIA framing and command ids.
- [settings.md](settings.md) — screens and value tables.
- [OPEN.md](OPEN.md) — what a capture must confirm.
