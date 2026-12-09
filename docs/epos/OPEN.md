# EPOS — open questions

## 1. Service UUID

- blocked: the app tries ten SPP UUIDs and the answering one is not recorded; checked: `SystemBluetooth` builds the list and the first entry is `A2129FF3-081B-4C45-8AFE-469D9C4842EB`.
- blocked: the native framer's exact start and length handling is not exercised; checked: `libsrcp-lib.so` exports `srcCore::SPPFramer` and `GaiaConverter`, and the Java bridge passes `protocolType: 1` and `useDelimiter: false`.

## 2. GAIA vendor and setters

- blocked: the GAIA vendor id is not confirmed; checked: `GaiaChannel` and `GaiaDatagram` are present, and the worked frames use `000A`.
- blocked: the setter ids for ANC, adaptive ANC and the level are inferred; checked: `Commands` has the getter 24 and the app's ANC screen calls `ANC_SetAdjustableANCLevel` and `EnableDisableAdaptiveANC`.
- blocked: the native command table is compiled into `libsrcp-lib.so`; checked: `DeviceCommunication.getSupportedCommands` exists but no device was available to call it.

## 3. Values

- blocked: the preset order is inferred from the app's list; checked: `Commands.setSoundPreset` takes one byte and the strings name Neutral, Club, Movie, Speech, Director.
- blocked: the ANC state values are inferred; checked: `NoiseCancellationUpdate` and the ANC/TalkThrough fragments name the four states.
- blocked: the language slot table is downloaded; checked: `Commands.setVoicePrompt_Language` takes one index and the language screen lists the choices.

## 4. Chip families

- blocked: the app's chip enum (`Capricon`, `Scorpio`, `Osbourne`, `Airoha`) is not mapped to products; checked: `p112z2.EnumC0477v` and the supported-devices list.
- blocked: the `Nautilus` and `Elmar` channels are not exercised; checked: their symbols in `libsrcp-lib.so`; the supported products use the GAIA channel.

## 5. Next capture

- Open each of the ten SPP UUIDs and record which one answers.
- Send `FF 01 00 04 00 0A 00 18` and record the reply.
- Change ANC, preset and sidetone in the app and record the exact writes.
- Call `getSupportedCommands` through the native bridge and save the returned table.
