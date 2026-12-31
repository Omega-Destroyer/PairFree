# Denon: evidence still needed

- PerL Pro — the [settings report](../../data/denon/reports/perl_pro_settings_450215.txt) covers profile and mode changes, the ANC level, spatial audio, ear detection, a touch assignment and Immersion. The [EQ report](../../data/denon/reports/perl_pro_eq_450215.txt) covers one gain change. Additional hardware checks are needed for the global ANC switch, EQ bypass, output gain, voice prompts, deep sleep, Multi-point, Music Takeover, discoverability and other firmware. Never submit keys, raw traffic, profile names or account data.
- PerL hardware — only a Pro was available. We checked `GetDeviceInfoResponse.getDeviceType` and the firmware thresholds in `NuraBluetoothManager`. A masked PairFree report from an ordinary PerL would confirm the name, features and supported settings. On Pro the case reported `FF`; a reading with the case open would help.
- PerL hearing profile creation, naming and deletion, fit tests and connected-device management remain outside the implemented settings. The `001A` slot check discards the name. The `006C`/`006D` timer commands lack confirmed PerL choices; automatic/manual power choices at `D19570` target other products. Changing voice language involves a transfer, which PairFree does not initiate.
- AH hardware — blocked: neither model was paired for this work; checked: `RaceCommands`, `BluetoothCommunicator`, the SDK stages and synthetic vectors for both model codes. Send a masked PairFree report with the printed model, transport, firmware and the settings shown. Include whether the left/right levels, noise control choices and saved gains agree with Denon Headphones.
- AH gesture editing — `BluetoothCommunicator` supplies four default actions per side, and `KeyActionUtility` has additional SDK events. A labelled selection and corresponding redacted key-map change for each choice would settle the per-gesture menus. The ARM64 callbacks at `B44910` and `B3DA50` established the AH auto-pause choices.
- AH custom equaliser editing — blocked: `EquilizerAiroha`, `AirohaPEQControl`, `AirohaPeqMgr` and `NativePeq` require per-rate coefficients and peak calculations for both earbuds. The ARM64 split includes `libnative-peq.so`, but the final shelf and peak outputs still need Denon reference vectors for all four sample rates; checked: the PEQ storage stages give path key `E401` (`F233` older), count and pairs of path/group keys, `E42C` (`F27C`) selecting custom category 101, `EF00`'s five-byte header then 18-byte bands (enabled, type, frequency, gain, bandwidth and Q) and `EF10`'s category, payload ID, rate mask, band count and master gain, so the layout is mapped but the DSP coefficients are not.
- Connected devices and Auracast — blocked: host records, scan choices and full state meanings still need mapping; checked: `NuraBluetoothManager.deviceList` forwards `9009` as hex, `NuraBluetoothPlugin` requests details for state 3 and passes Dart's scan value through, and `command_race.xml` supplies only the wire fields. A labelled, anonymized sequence of state values would help. Omit names, addresses and broadcast codes.

## Never send

- Factory reset (`1101 95 00`), clear paired list (`2C82 1E 00 00`), reboot, power off, firmware transfer or
  installation, debug and factory commands. `1C07` is strictly a version read.
- Automatic key negotiation, server envelopes, unauthenticated settings, bulk messages, arbitrary pass-through commands, or vendor shortcuts
  that automatically restore gesture defaults. Do not request serial or connected-host dumps for diagnostics.
- On AH models, no arbitrary storage access, automatic name writes, persistent audio changes through NV, key-map edits or
  unbounded relays. The only NV write is a confirmed name to `F203` on a validated pair. Do not scan for,
  join, stop or reset broadcasts during discovery.

## Differences from other projects

OpenNura confirms the PerL authentication boundary. PairFree uses an externally supplied key for [PerL settings](PERL.md).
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
- **AH custom EQ.** `libnative-peq.so` exports the Airoha functions used by other brands with a shared
  implementation in `protocol/airoha/AirohaPeq.kt`. `EquilizerAiroha.setEqSettings` passes the
  [five bands and category 101](settings.md#tap-assignments-and-custom-equaliser) to
  `AirohaPEQControl.setEQSetting`. The [read path](PROTOCOL.md#audio-and-storage) identifies the stored
  gains. Editing still needs Denon reference outputs for the shelf and peak calculations, and confirmation
  of the writes and acknowledgements on both earbuds.
