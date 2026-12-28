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

## Addendum: the owner's full split bundle (2026-12-26)

The original analysis used the base APK. The follow-up used the full `.xapk`
(`com.denon.headphones.android.apk` plus `config.arm64_v8a.apk` and `config.xhdpi.apk`).

- **The app is Flutter, and the split does carry Dart AOT and native code.** `config.arm64_v8a.apk` holds
  `libapp.so` and `libflutter.so`, plus Airoha's `libnative-peq.so`, `libnative-anc*.so`, `libnative-ha.so`
  and Nura's `libnura-crypto.so`. The Dart snapshot retains method names and constants. [PERL.md](PERL.md)
  gives the offsets used to check the command layouts against the compiled ARM64 code.
- **`libnura-crypto.so` confirms the AES-GCM session (`aes_gcm_ae`, `aes_gcm_ad`, `cryptoGenerateChallengeResponse`,
  `cryptoValidateResponse`, `cryptoInit`, `cryptoLoadNonceAndCounters`), matching `NuraBluetoothDevice.startAppCryptoNegotiation`'s
  calls into `NativeWrapper` (`com.nuraphone.android.crypto.NativeWrapper`, same Kotlin class named in PROTOCOL.md) exactly.**
  `NuraBluetoothDevice.proceedWithConnection(key, nonce)` receives both from Flutter. PairFree requires
  an externally provisioned key, generates its own nonce and has no provisioning or account client.
  The [masked hardware report](../../data/denon/reports/perl_pro_eq_450215.txt) covers the driver session,
  the EQ gain edit and restoration. The synthetic unit-test key cannot provision a device.
- **The Airoha PEQ coefficient library the AH models' SDK calls (`libnative-peq.so`) is the same one JBL's, Dell's and
  Skullcandy's apps carry, and PairFree already has it ported and tested: `protocol/airoha/AirohaPeq.kt`.** The app's own
  `EquilizerAiroha.setEqSettings` (`com.nuraphone.android.flutter.EquilizerAiroha`) confirms the five fixed bands (400, 1000,
  2200, 5000, 10000 Hz; Q 1, 1.8, 1.8, 1.6, 0.707; band-pass on the first four, high-shelf on the last; category 101) and calls
  `AirohaSDK.getInst().getAirohaEQControl().setEQSetting(...)`, the standard SDK write entry point, confirming a write path
  exists in the app. What this reading does not establish is the Denon build's own NVDM read/write sequence (which category and
  group identifiers `AirohaPEQControl`'s dispatch actually uses on these two chips, and the save acknowledgement it waits for),
  since that dispatch sits inside the SDK's own native and Dart layers rather than the readable Java bridge. Building a write path
  without confirming that sequence risks sending a plausible-looking frame the device does not recognise, so PairFree still only
  shows the earbuds' saved gains; this is `needs-report`, not `blocked`, since the missing piece is a confirmed NV sequence a
  report or a further disassembly pass could supply.
