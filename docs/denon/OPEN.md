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

## Addendum: the owner's full split bundle (2026-12-26)

PR #519's analysis above worked from a base APK alone. The owner's reference package is the full `.xapk`
(`com.denon.headphones.android.apk` plus `config.arm64_v8a.apk` and `config.xhdpi.apk`), which changes two of
the findings above:

- **The app is Flutter, and the split does carry Dart AOT and native code.** `config.arm64_v8a.apk` holds
  `libapp.so` (the compiled Dart, tree-shaken for release: its own method and string literals are stripped,
  leaving only third-party package paths readable as plain text) and `libflutter.so`, plus Airoha's
  `libnative-peq.so`, `libnative-anc*.so`, `libnative-ha.so` and Nura's `libnura-crypto.so`. The base-APK-only
  finding that these are missing no longer holds; what remains missing is the Dart source itself, since this
  release build does not keep readable identifiers for the app's own logic.
- **`libnura-crypto.so` confirms the AES-GCM session (`aes_gcm_ae`, `aes_gcm_ad`, `cryptoGenerateChallengeResponse`,
  `cryptoValidateResponse`, `cryptoInit`, `cryptoLoadNonceAndCounters`), matching `NuraBluetoothDevice.startAppCryptoNegotiation`'s
  calls into `NativeWrapper` (`com.nuraphone.android.crypto.NativeWrapper`, same Kotlin class named in PROTOCOL.md) exactly.**
  That confirms the protocol, but not a way to use it: `NuraBluetoothDevice.proceedWithConnection(key, nonce)` receives both
  from Flutter, and the Dart code that supplies them is the stripped part of `libapp.so` above. The app also bundles Firebase
  Remote Config, Messaging, Analytics, Crashlytics and In-App Messaging (visible as `package:firebase_*` paths in the same
  tree-shaken strings), consistent with per-device key material coming from an authenticated backend rather than anything
  local; PairFree does not call a maker's servers or hold an account, so this item's status stays blocked under the keys-or-credentials rule either way.
  No working AES-GCM session was built from this: an earlier pass in this integration ported the generic GCM maths and wrote an
  unwired `DenonPerlSession` around a placeholder key for its own unit test only; that code never had a real key to use and has
  been removed rather than kept as unused scaffolding.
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
