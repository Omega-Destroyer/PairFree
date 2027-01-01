# Denon settings and labels

English labels come from `assets/l10n/denon/en.json` in Denon Headphones 2.3.4. The screen groupings here
follow PairFree. The APK's Flutter bridge passes values between Dart and the Android transports.

## PerL and PerL Pro

| Screen | Label | Commands | Meaning |
|---|---|---|---|
| Device | Firmware | `6872:0001`, `0162` | Decimal firmware number |
| Device | Primary earbud, Other earbud, Signal between earbuds | `6872:0162`, event `000E` identifier `0A` | Left or right, connected or disconnected, RSSI in dBm when available |
| Home | Battery | `001D:1A00`, `1A01` | Left, right and case percentages as available |
| Sound | Enter device key | `6872:0002`, `0003`, `0006` | [User-supplied key](PERL.md#authentication) on PerL ≥250000 and PerL Pro ≥450000. |
| Sound | Listening profile | `001A`, `0041` → `001B` | Occupied slots 0–2, shown by number and name. Check mode and slot before and after a switch. |
| Sound | Delete profile | `001A`, `0042`, `0041` → `0044` | A slot other than the selected one, after confirmation. Read the slot again afterwards. |
| Device | Connected devices | `017D` | Up to two names and which has calls or music. |
| Sound | Personalised mode | `0042` → `000C` | 0 personalised, 1 neutral. Selected hearing profile required. |
| Sound | Equaliser, band gains | `0181` → `0182` | PerL Pro ≥450203. Active slot PS key, bypass word 0: 0 on, 1 off. Five gains from −6 to +6 dB in 0.1 dB steps. |
| Home | Noise cancellation, Off, Transparency | `011B` → `011A`, `0102` → `0101` | Per personalised profile. Global enable and level 6 or 0. |
| Sound | Immersion, Immersion level | `011E` → `011D` | Per personalised profile, level 0–6. |
| Sound | Spatial audio | `017A` → `017B` | PerL Pro only, per personalised profile. |
| Sound | Output gain | `0087` → `0088` | EU limiter, normal or high gain. Confirm first. |
| Controls | Left and right earbud | `0173` → `0174` | Eight alternating actions. [Options and hold restrictions](PERL.md#per-profile-settings). |
| Device | Auto-pause, auto-resume, deep sleep, removal transparency | `0166` → `0167` | Edit one field of the refreshed four-byte record. |
| Device | Voice prompt volume | `0087` → `0176` | −10, 0 or +10 dB. |
| Device | Multi-point, Music Takeover | `0185` → `0184` | PerL Pro only. Multi-point must be on for Takeover. |
| Device | Enter discoverable mode | `00BE 0078` | User-confirmed 120-second window. |

For both products, the `nuratrue` and `nurapro` resources describe a fit test, personal hearing profiles,
Immersion, noise cancellation, Transparency, touch button assignments, auto-pause, voice language, pairing
and a paired-device list. Spatial Audio, a sound profile and codec settings also appear in the Denon bundle.
These screens depend on Dart and the authenticated device path. `IndicationFromHeadset.Identifier` lists
changes for generic mode, cable, audio prompt, profile, Immersion, button press, ANC parameters and level,
touch dial, Immersion level, peer, spatial audio, focus, remote devices and codec (IDs 0 through 14 in order).
PairFree refreshes peer information on a peer event. It reloads settings on mode or profile changes and
refreshes individual controls for Immersion, spatial and ANC level events. It does not create, delete
or rename hearing profiles.

The shared English resources mention Gaming Mode and Low Power. The labels alone do not establish
that either option is available for these models. We found no public timer or find-my-earbuds control
in the Android command dispatch.

## AH-C500W and AH-C840NCW

The Java bridge shares this path. Each setting needs a successful read on the matched model. The app's
Multi-point and LE Audio warnings and the pairing prompt are reflected in the shared confirmation dialogs.

| Screen | Label | Read → write | Values and conditions |
|---|---|---|---|
| Home | Battery | `0CD4`, `0D00`, `0CD6` | Agent and partner mapped to physical sides, case independent. 0–100%. |
| Device | Firmware | `1C07` | Agent version string |
| Device | Audio Codec | `2C83:0019` or `0022` | 0 SBC, 1 LC3, 2 AAC from the combined parser. The individual parser passes the byte to Dart. |
| Controls | Touch Control On/Off | `2C83:001F` → `2C82:001F` | 0 on, 1 off |
| Device | Auto-pause | `2C83:0002` → `2C82:0002` | 0 never, 1 either removed, 2 both removed. Both earbuds required. |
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
gains to ±12 dB in the SDK; the app's screen (`ProEqWidget`, shared with PerL Pro, read from `libapp.so` with Blutter) is a
−6 to +6 dB slider, and `cached.set_preset_eq_airoha` passes the five gains to `EquilizerAiroha.setEqSettings`. PairFree writes the
curve the same way; see [PROTOCOL.md](PROTOCOL.md#audio-and-storage).

### Other app screens

The auto-pause binding follows `changeAutoPauseBehaviour` and the ARM64 callbacks at `B44910` and `B3DA50`.
Connected devices (`9009`) and Auracast (`2200`–`2209`) are read from the Dart snapshot; see [the protocol](PROTOCOL.md#connected-devices-and-auracast).
Both are built and untried; gesture editing is not, see [OPEN.md](OPEN.md).
