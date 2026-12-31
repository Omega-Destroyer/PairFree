# Denon Headphones 2.3.4

The initial analysis used `Denon+Headphones_2.3.4.apk`, `com.denon.headphones.android`, version code 2242. SHA-256:
`533d905b0126b6fc90206fbed15885505ffe1a11014f2f614d1d36b027f6ac05`.
It contains six DEX files, the manifest, Flutter assets including `assets/l10n/denon/en.json` and compiled
`res/xml/command_race.xml`. There is no `lib/` directory, Dart AOT library or native audio library. JADX reported
errors in the overall decompilation; the results here come from the specific readable callers, parsers and resources
identified below, with the PerL Pro exchanges checked independently on hardware.

The supplied `Denon+Headphones_2.3.4.xapk` (SHA-256
`cd3816ba2f5246c1a9f64c6289a1ab0eae572c8f214d0e9b99fcbc892177c263`) adds the ARM64 split.
REA package inventory `ev_270afacc2ad41234070359c1ee30ff11bdcb9eef17db34432e4109be0bae07a8`
identified the packaged APKs. Local JADX and static ARM64 analysis of `libapp.so` and `libnura-crypto.so`
supplied the [authenticated settings details](PERL.md). No vendor code was run for this analysis.

## What the build covers

| Denon products | App path | PairFree |
|---|---|---|
| PerL, PerL Pro | `NuraBluetoothManager` → `NuraTrueDevice` or `NuraProDevice` → `BluetoothCommunicator` over SPP | Identification, firmware, battery levels, primary side and peer link. Unlock for profiles, noise control, Immersion, touch assignments, gain, head detection, prompts and pairing. Pro adds spatial audio, Multi-point, Music Takeover and, from 450203, five-band EQ. |
| AH-C500W, AH-C840NCW | `C500Device` or `C840Device` → `AirohaTWSDevice` → Airoha SDK or custom RACE | Model-checked serial and GATT paths, battery, firmware, codec, auto-pause, switches, noise control, pairing, name, saved gains and gesture display. Constructed examples only. |

`NuraBluetoothPlugin` returns the two Denon flags and the C500W/C840NCW types to Flutter. The build also contains
older Nura device classes and a separate `nura` string bundle. Nuraphone, NuraLoop, NuraLite, NuraSport and the
earlier NuraTrue/Pro firmware ranges do not establish additional **Denon** products. No speaker, USB or Wi-Fi
control route was found in the Denon device dispatch. These findings apply to this app version.

## Evidence and files

- [PROTOCOL.md](PROTOCOL.md) describes the two transports, frame layouts, sequencing and worked examples.
  The Java sources named there are under `com.nuraphone.android` or `com.airoha` in the APK.
- [settings.md](settings.md) connects English labels to the app's calls and identifies model and firmware gates.
  [OPEN.md](OPEN.md) records the missing evidence, dangerous operations and the comparison with OpenNura.
- `data/denon/research/` holds the product inventory (`models.json`), identification and transport (`routing.json`),
  command catalogue (`commands.json`), screens and values (`controls.json`) and examples (`vectors.json`).
  In these files `read` means inspected in the app. `inferred` distinguishes Qualcomm operations confirmed by
  direct device reads from a recording made by the official app. No such recording was used.
- `data/denon/commands.json` feeds the table generator. `data/denon/test_vectors.json` contains the complete
  test exchanges. `data/denon/reports/perl_pro_450215.txt` records the Windows SPP test of the compiled session,
  including a second pass through its poll list. `perl_pro_eq_450215.txt` records a reversible gain change.
  `perl_pro_settings_450215.txt` records the profile, mode, noise, spatial and head detection checks.
  All identity fields and authentication inputs in the examples are synthetic.

PairFree requires no account, server call, vendor library or firmware file. Editing PerL settings
requires the user to supply a device key provisioned outside PairFree.
