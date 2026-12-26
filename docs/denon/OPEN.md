# Denon: evidence still needed

- PerL Pro EQ — checked: authenticated read, gain edit, full read-back and restoration on firmware 450215 over Windows SPP. The bypass switch, neutral slot, profile transitions and other firmware still need hardware checks. Report whether changes are audible and persist after reconnecting. Never submit keys, raw traffic or account data. See [PERL.md](PERL.md).
- PerL hardware — blocked: only a Pro was available; checked: `GetDeviceInfoResponse.getDeviceType`, the firmware thresholds in `NuraBluetoothManager` and the Pro hardware runs (three so far, the latest with the model-prefixed firmware value). A masked PairFree report from an ordinary PerL would confirm the name, feature list and battery components. On Pro the case reported `FF`; a reading with the case open would help.
- AH hardware — blocked: neither model was paired for this work; checked: `RaceCommands`, `BluetoothCommunicator`, the SDK stages and synthetic vectors for both model codes. Send a masked PairFree report with the printed model, transport, firmware and the settings shown. Include whether the left/right levels, noise control choices and saved gains agree with Denon Headphones.
- Auto-pause and gesture editing — blocked: the numeric choices and per-gesture action menus still need mapping; checked: `NuraBluetoothPlugin` passes integers, `BluetoothCommunicator` passes through pause values and supplies four default actions per side, and `KeyActionUtility` has additional SDK events. A labelled selection and corresponding redacted selector or key-map change for each choice would settle the mapping.
- AH custom equaliser editing — blocked: `EquilizerAiroha`, `AirohaPEQControl`, `AirohaPeqMgr` and `NativePeq` require per-rate coefficients and peak calculations for both earbuds. The ARM64 split includes `libnative-peq.so`, but the final shelf and peak outputs still need Denon reference vectors for all four sample rates; checked: the PEQ storage stages give path key `E401` (`F233` older), count and pairs of path/group keys, `E42C` (`F27C`) selecting custom category 101, `EF00`'s five-byte header then 18-byte bands (enabled, type, frequency, gain, bandwidth and Q) and `EF10`'s category, payload ID, rate mask, band count and master gain, so the layout is mapped but the DSP coefficients are not.
- Connected devices and Auracast — blocked: host records, scan choices and full state meanings still need mapping; checked: `NuraBluetoothManager.deviceList` forwards `9009` as hex, `NuraBluetoothPlugin` requests details for state 3 and passes Dart's scan value through, and `command_race.xml` supplies only the wire fields. A labelled, anonymized sequence of state values would help. Omit names, addresses and broadcast codes.

## Never send

- Factory reset (`1101 95 00`), clear paired list (`2C82 1E 00 00`), reboot, power off, firmware transfer or
  installation, debug and factory commands. `1C07` is strictly a version read.
- Automatic key negotiation, server envelopes, unauthenticated settings, bulk messages, arbitrary pass-through commands, or vendor shortcuts
  that automatically restore gesture defaults. Do not request serial or connected-host dumps for diagnostics.
- No arbitrary storage access, automatic name writes, persistent audio changes through NV, key-map edits or
  unbounded relays. The only NV write is a confirmed name to `F203` on a validated pair. Do not scan for,
  join, stop or reset broadcasts during discovery.

## Differences from other projects

OpenNura confirms the PerL authentication boundary. PairFree offers authenticated settings only for PerL Pro EQ.
The shared RACE helpers implement the Airoha envelope, but other brands' presets, DSP settings and PEQ library
variants do not establish Denon's values. See the Denon entry in `docs/UPSTREAM.md`.
