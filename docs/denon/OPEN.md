# Denon: evidence still needed

- PerL Pro — the [settings report](../../data/denon/reports/perl_pro_settings_450215.txt) covers profile and mode changes, the ANC level, spatial audio, ear detection, a touch assignment and Immersion. The [EQ report](../../data/denon/reports/perl_pro_eq_450215.txt) covers one gain change. Additional hardware checks are needed for the global ANC switch, EQ bypass, output gain, voice prompts, deep sleep, Multi-point, Music Takeover, discoverability and other firmware. Never submit keys, raw traffic, profile names or account data.
- PerL hardware — only a Pro was available. We checked `GetDeviceInfoResponse.getDeviceType` and the firmware thresholds in `NuraBluetoothManager`. A masked PairFree report from an ordinary PerL would confirm the name, features and supported settings. On Pro the case reported `FF`; a reading with the case open would help.
- PerL hearing profile creation and renaming — blocked: server authentication; checked: `DeviceManager.renameProfile` runs the `change_filter_name` end-to-end flow and profile creation runs the calibration screens against Nura's server.
- PerL fit test — not applicable on its own; checked: `runInteractiveSealTest` and `runInsertionTest` are called only from the calibration screens that make a profile.
- PerL sleep timer (`006C`/`006D`) — not applicable; checked: the plugin has `GetDeepSleepTimeoutCommand`/`SetDeepSleepTimeoutCommand`, but no screen or string offers a time; sleep is set through the auto-pause record (`0166`). The `D19570` power choices target other products. Changing voice language is a file transfer, which PairFree does not start.
- AH hardware — blocked: neither model was paired for this work; checked: `RaceCommands`, `BluetoothCommunicator`, the SDK stages and synthetic vectors for both model codes. Send a masked PairFree report with the printed model, transport, firmware and the settings shown. Include whether the left/right levels, noise control choices and saved gains agree with Denon Headphones.
- AH gesture editing — blocked: it is a write to the earbuds' stored key map (NV key `F2E7`, RACE `0A01`), and PairFree writes only equaliser keys to NV memory; checked: `MmiStageSetKeyMap.genRacePackets` and `KeyActionUtility.genKeyStruct`. The auto-pause choices come from the ARM64 callbacks at `B44910` and `B3DA50`.
- AH equaliser, connected devices and Auracast are built and not yet tried on real earbuds. A masked report after changing a band, and one near an Auracast broadcast, would confirm them.

## Never send

- Factory reset (`1101 95 00`), clear paired list (`2C82 1E 00 00`), reboot, power off, firmware transfer or
  installation, debug and factory commands. `1C07` is strictly a version read.
- Automatic key negotiation, server envelopes, unauthenticated settings, bulk messages, arbitrary pass-through commands, or vendor shortcuts
  that automatically restore gesture defaults. Do not request serial or connected-host dumps for diagnostics.
- On AH models, no arbitrary storage access, automatic name writes, persistent audio changes through NV, key-map edits or
  unbounded relays. The only NV writes are the equaliser's keys and a confirmed name to `F203` on a validated pair. Scan for, join or
  stop a broadcast only when the user asks (`2204` ends the broadcast session, not the earbuds).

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
- **AH custom EQ.** `libnative-peq.so` is the Airoha library other brands use. PairFree's port in `protocol/airoha/AirohaPeq.kt`,
  with a high shelf, matches its output for 30 curves at four sample rates (`data/denon/peq_vectors.json`, from the library
  run in an emulator). The [write sequence](PROTOCOL.md#audio-and-storage) follows `AirohaPeqMgr.UpdateAndSavePeqData`.