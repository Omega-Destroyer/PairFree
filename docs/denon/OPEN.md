# Denon: evidence still needed

- PerL and PerL Pro settings — blocked: the official path requires per-device credentials and a native authenticated session; checked: `NuraBluetoothPlugin` passes key and nonce from Flutter on `manager.connect.proceed`, `NuraBluetoothDevice.proceedWithConnection` starts negotiation and `NativeWrapper` provides the native operations. The base APK contains neither the Dart caller nor native libraries. A documented, authorized local interface would be needed. Do not submit keys or account data.
- PerL hardware — blocked: only a Pro was available; checked: `GetDeviceInfoResponse.getDeviceType`, the firmware thresholds in `NuraBluetoothManager` and the Pro hardware runs (three so far, the latest with the model-prefixed firmware value). A masked PairFree report from an ordinary PerL would confirm the name, feature list and battery components. On Pro the case reported `FF`; a reading with the case open would help.
- AH hardware — blocked: neither model was paired for this work; checked: `RaceCommands`, `BluetoothCommunicator`, the SDK stages and synthetic vectors for both model codes. Send a masked PairFree report with the printed model, transport, firmware and the settings shown. Include whether the left/right levels, noise control choices and saved gains agree with Denon Headphones.
- Auto-pause and gesture editing — blocked: the three pause choices and per-gesture action menus are selected in the missing Dart code; checked: `NuraBluetoothPlugin` passes integers, `BluetoothCommunicator` passes through pause values and supplies four default actions per side, and `KeyActionUtility` has additional SDK events. The English strings list choices without a numeric binding. A labelled selection and corresponding redacted selector or key-map change for each choice would settle the mapping.
- Custom equaliser editing — blocked: no native PEQ binary, reference coefficient vectors or Flutter slider definitions in this split; checked: `EquilizerAiroha`, `AirohaPEQControl`, `AirohaPeqMgr` and `NativePeq` require per-rate coefficients and peak calculation. A matching ABI split or reference output for the five unchanged filters at all four rates, plus the slider range and step, would allow verification.
- Connected devices and Auracast — blocked: host records, scan choices and full state meanings are in the missing Flutter code; checked: `NuraBluetoothManager.deviceList` forwards `9009` as hex, `NuraBluetoothPlugin` requests details for state 3 and passes Dart's scan value through, and `command_race.xml` supplies only the wire fields. A matching Dart split or a labelled, anonymized sequence of state values is needed. Omit names, addresses and broadcast codes.

## Never send

- Factory reset (`1101 95 00`), clear paired list (`2C82 1E 00 00`), reboot, power off, firmware transfer or
  installation, debug and factory commands. `1C07` is strictly a version read.
- Credential negotiation, server envelopes, bulk messages, arbitrary pass-through commands, or vendor shortcuts
  that automatically restore gesture defaults. Do not request serial or connected-host dumps for diagnostics.
- No arbitrary storage access, automatic name writes, persistent audio changes through NV, key-map edits or
  unbounded relays. The only NV write is a confirmed name to `F203` on a validated pair. Do not scan for,
  join, stop or reset broadcasts during discovery.

## Differences from other projects

OpenNura confirms the PerL authentication boundary. PairFree stops at the information and battery reads.
The shared RACE helpers implement the Airoha envelope, but other brands' presets, DSP settings and PEQ library
variants do not establish Denon's values. See the Denon entry in `docs/UPSTREAM.md`.
