# Denon settings and labels

English labels come from `assets/l10n/denon/en.json` in Denon Headphones 2.3.4. The screen groupings here
follow PairFree. The APK's Flutter bridge passes values between Dart and the Android transports.

## PerL and PerL Pro

| Screen | Label | Read | Meaning |
|---|---|---|---|
| Device | Firmware | `6872:0001`, `0162` | Decimal firmware number |
| Device | Primary earbud, Other earbud, Signal between earbuds | `6872:0162`, event `000E` identifier `0A` | Left or right, connected or disconnected, RSSI in dBm when available |
| Home | Battery | `001D:1A00`, `1A01` | Left, right and case percentages as available |
| Sound | PerL Pro equaliser | `6872:0002`, `0003`, `0006` | PerL Pro ≥450203. User-supplied device key; active slot from `0042` and `0041`. [Read `0181`, save `0182`](PERL.md). |
| Sound | Listening profile | `0041` → `001B` | Slot 0–2, fresh `0041` before the write and after it. |
| Sound | Personalised mode | `0042` → `000C` | 0 personalised, 1 neutral, verified by `0042`. Hearing profile required. |
| Sound | Equaliser, band gains | Active slot PS key | Bypass word 0: 0 on, 1 off. Five gains from −6 to +6 dB in 0.1 dB steps. |

For both products, the `nuratrue` and `nurapro` resources describe a fit test, personal hearing profiles,
Immersion, noise cancellation, Transparency, touch button assignments, auto-pause, voice language, pairing
and a paired-device list. Spatial Audio, a sound profile and codec settings also appear in the Denon bundle.
These screens depend on Dart and the authenticated device path. `IndicationFromHeadset.Identifier` lists
changes for generic mode, cable, audio prompt, profile, Immersion, button press, ANC parameters and level,
touch dial, Immersion level, peer, spatial audio, focus, remote devices and codec (IDs 0 through 14 in order).
PairFree refreshes peer information on a peer event and reloads an unlocked Pro EQ on a mode or profile event.
It can switch the active listening profile and Personalised mode itself; it does not create, delete or rename
hearing profiles.

The shared English resources also name High-gain mode, Gaming Mode (reduced latency), Low Power, Voice prompt
volume and Enable EU volume limiter. `button_*` includes track and call controls, volume, mute, voice assistant,
Immersion level, toggles for Spatial Audio and Transparency, and a combined transparency and pause action. These
are labels in a shared resource bundle. The APK does not establish a per-ear selection menu or wire binding
for the PerL family. We found no public timer or find-my-earbuds control in the Android command dispatch.

## AH-C500W and AH-C840NCW

The Java bridge shares this path. Each setting needs a successful read on the matched model. The app's
Multi-point and LE Audio warnings and the pairing prompt are reflected in the shared confirmation dialogs.

| Screen | Label | Read → write | Values and conditions |
|---|---|---|---|
| Home | Battery | `0CD4`, `0D00`, `0CD6` | Agent and partner mapped to physical sides, case independent. 0–100%. |
| Device | Firmware | `1C07` | Agent version string |
| Device | Audio Codec | `2C83:0019` or `0022` | 0 SBC, 1 LC3, 2 AAC from the combined parser. The individual parser passes the byte to Dart. |
| Controls | Touch Control On/Off | `2C83:001F` → `2C82:001F` | 0 on, 1 off |
| Sound | Equaliser | `2C83:0021` → `2C82:0021` | 0 off, 1 on. Independent of curve editing. |
| Device | Multi-point | `2C83:0010` → `2C82:0010` | 0 off, 1 on. Turning it off disconnects active devices. |
| Device | Music Takeover | `2C83:001C` → `2C82:001C` | 0 pause the first source before switching, 1 let the second source take over. Multi-point must be on. AH-C500W ≥3.0.6; AH-C840NCW ≥3.0.61. |
| Device | LE Audio | `2C83:001D` → `1101` | Individual 0 off, nonzero on (PairFree accepts 1 or 2); combined 2 on, 0 or 1 off. `B1 00` on, `B2 00` off. May require pairing again. |
| Device | Enter discoverable mode | `1101 02 00` | User-confirmed two-minute pairing window. A new connection may replace this one. |
| Device | Set Device Name | `0A00:F203` → `0A01:F203` | Both earbuds; maximum 30 UTF-8 bytes. Manually restart after saving. |
| Home | Noise cancellation, Off, Transparency | `0E30`, `0901:0005` → `0E06` | Denon app modes 0, 1, 2 correspond to PairFree modes 1, 0, 2. Require reported support. [Wire values](PROTOCOL.md). |

The app reads back Music Takeover after 500 ms. PairFree uses its shared delayed read-back (3 seconds).
When a change disconnects the buds, the next session discovers all settings afresh.

### Tap assignments and custom equaliser

`BluetoothCommunicator.setGestureInfo`, `KeyActionUtility` and `KeyActionInfo` show these defaults for both sides.
Receive gesture type and event separately. The action IDs forwarded to Flutter differ from the stored event IDs.

| Left / right slot | Gesture | Stored type | AH-C500W default | AH-C840NCW default |
|---|---|---|---|---|
| 1 / 2 | Tap | `01` | Play/Pause | Play/Pause |
| 3 / 4 | Double tap | `02` | Next track | Next track |
| 5 / 6 | Press and hold | `05` | Voice assistant | Noise cancellation |
| 7 / 8 | Triple tap | `03` | Previous track | Previous track |

`0000` disabled, `000A`/`000B` volume up/down, `0020` assistant, `0053` **and** `0055` play/pause,
`005A`/`005B` next/previous, `0090` transparency, `0091` cancellation and `0092` switch between them.
PairFree displays recognized assignments without changing the map. The app's missing-action sentinel 209
does not identify a user selection.

`EquilizerAiroha.setEqSettings` builds category 101 with five bands: 400, 1000, 2200, 5000 and 10000 Hz.
Q values are 1, 1.8, 1.8, 1.6 and 0.707. The first four use band-pass type `02`, the last high-shelf `04`.
Sample rates are 44100, 48000, 88200 and 96000 Hz (mask `66`). `PEQControl.UserInputConstraint` bounds
gains to ±12 dB in the SDK. The AH slider step and limits remain unverified. PairFree reads saved AH gains only.

### Other app screens

Auto-pause behaviour lists Never auto-pause, Pause when one ear bud removed and Pause when both ear buds
removed. `0002` carries one of three values (0, 1 or 2). The resources do not bind them to particular choices.
Connected devices (`9009`) forwards an opaque list. Auracast passes scan and source selections through Dart.
These screens remain unavailable; see [OPEN.md](OPEN.md).
