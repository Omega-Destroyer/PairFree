# Denon Headphones 2.3.4

This analysis targets the supplied `Denon+Headphones_2.3.4.apk`, `com.denon.headphones.android`, version code 2242. SHA-256:
`533d905b0126b6fc90206fbed15885505ffe1a11014f2f614d1d36b027f6ac05`.
It contains six DEX files, the manifest, Flutter assets including `assets/l10n/denon/en.json` and compiled
`res/xml/command_race.xml`. There is no `lib/` directory, Dart AOT library or native audio library. JADX reported
errors in the overall decompilation; the results here come from the specific readable callers, parsers and resources
identified below, with the PerL Pro exchanges checked independently on hardware.

## What the build covers

| Denon products | App path | PairFree |
|---|---|---|
| PerL, PerL Pro | `NuraBluetoothManager` → `NuraTrueDevice` or `NuraProDevice` → `BluetoothCommunicator` over SPP | Read-only identification, firmware, battery levels, primary side and peer link. The PerL Pro was tried on Windows. |
| AH-C500W, AH-C840NCW | `C500Device` or `C840Device` → `AirohaTWSDevice` → Airoha SDK or custom RACE | Model-checked serial and GATT paths, battery, firmware, codec, switches, noise control, pairing, name, saved gains and gesture display. Constructed examples only. |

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
  including a second pass through its poll list. All identity fields in the examples are synthetic.

No account, server call, extracted credentials, vendor library or firmware is required by PairFree.
