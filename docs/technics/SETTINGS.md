# Technics settings map

The command IDs in this table are **decimal**. Reads use empty payloads unless indicated. Rows depend on the model, capability bytes, and a successful reply with recognized values. The [command inventory](../../data/technics/commands.json) includes the remaining customer IDs and their roles.

| Control | Read / write | Values |
| --- | --- | --- |
| Outside sound | 10 / 11, 48 | Mode 0 off, 1 ANC, 2 ambient, then ANC and ambient levels. Edits use 1–100 and carry both levels. The AZ40 uses ambient and off. Command 48 commits an accepted normal change. |
| Outside sound cycle | 21 / 22 | Selection bitmask 1 off, 2 ANC, 4 ambient. Preserve two selections. |
| Ambient style | 33 / 34 | 0 transparent or 1 attention, repeated in the setter. |
| Adaptive ANC | 103 / 104 | 0 manual, 1 adaptive. |
| Language | 4 / 5 | IDs 0–11 for Japanese, English, German, French, Canadian French, Spanish, Italian, Polish, Russian, Ukrainian, Chinese, Cantonese. |
| Automatic power-off timer | 6 / 7 | Enable and duration in minutes. |
| Assistant | 8 / 9 | 0 system, 1 Google, 2 Alexa, 255 disabled. Alexa is shown if already configured. Account provisioning is part of the vendor app. |
| LED and touch | 19 / 20, 23 / 24 | Separate boolean settings gated by the reported capabilities. |
| Gesture or NC button assignments | 25 / 26 | Read sends side and sensor 0. Indication carries status, side, sensor and the 12 assignments. Write carries side, sensor and all 12 assignments. |
| Wearing detection | 35 / 36 or 77 / 78 | A800 uses three fields. Newer devices use four, including resume when worn. A write keeps the remaining fields. |
| JustMyVoice | 46 / 45 | Separate one-byte switch. Command 47 starts its test. |
| Multipoint | 50 / 51 | 0 off, 1 two devices, 2 three devices on generation 3+. |
| Call noise reduction | 52 / 53 | 0 normal, 1 high. |
| Audio delay | 58 / 59 | 0 automatic, 1 music, 2 video. |
| Voice prompts | 67 / 68, 69, 70, 71, 72 | Read gives volume from 1–15, outside prompt mode 0 tone or 1 mode name, and connected-device records. Command 71 previews guidance and 72 commits accepted edits. |
| Switch during playback | 85 / 86 | Multipoint behavior capability. |
| Ringtone while talking | 87 / 88 | Separate one-byte switch. |
| Spatial audio and head tracking | 99 / 100 | Two booleans carried together. |
| A1000 volume balance | 110 / 111, 112 | Signed byte, −16 to +16. Command 112 commits an accepted change. |
| Codec preference | 16 / 17 | Connection priority, sound quality, and LDAC where the APK lists it. An earbud model must report both batteries. If LE Audio is available, its reported setting must be off. Active codec is read at 18. |
| LE Audio | 89 / 90 | 0 off, 1 on. Changing mode requires confirmation and, for true wireless models, both earbuds reporting a battery level. |
| Maximum volume limit | 92 / 93 | 25 to 100 percent, on firmware advertising the feature. |
| ANC optimization | 56 / 57 | Offset codes 20–40 correspond to −6 to +4 dB in half-step increments. |
| Case firmware | 240, subcommand 97 | ASCII version after the item status. |
| A1000 low-battery announcement | 240, subcommand 105 / 106, 72 | The first byte after the item status is the switch. Command 72 commits it. |
| A1000 audio connections | 108 / 109 | Each registered record is 40 bytes. The write sends the new state and the six address bytes from the selected record. |

## Gestures

Four assignments per context are ordered single, double, triple, hold. Contexts are listening, incoming call, active call. The earbud UI edits all four listening positions, single tap and hold for incoming calls, and double, triple and hold during calls. Headsets map double and triple presses of the NC button for listening. If firmware advertises call button customization, incoming and active calls get double, triple and hold options. The app also filters actions by model, assignment context, and capabilities. PairFree preserves all unused slots in a per-side edit.

| Decimal action | Function |
| --- | --- |
| 0 | None |
| 16, 17, 18 | Play/pause, previous, next |
| 19, 20 | Volume down, up |
| 32, 33, 34, 35 | ANC, ambient, outside sound off, cycle |
| 36, 37, 38 | Power off, voice assistant, Google fetch |
| 39, 40 | Spatial audio, leakage prevention |
| 48, 49 | Answer, reject |
| 64, 65, 66 | Hang up, mic mute, call noise reduction / voice focus AI |

## Device workflows

- **Custom EQ save.** The Sound tab offers a device save after it reads the active custom slot and the device acknowledges a preview. It confirms the selected bank and previous UI record before writing the coefficients and UI gains. The result requires reading back the saved records. Earbuds include the relay peer. After a verification failure, selecting the custom slot again reloads device state for a retry.
- **Find sound.** Confirmed start uses Airoha `2C01 01 01 02` for blink and ring on both sides. Stop sends `2C01 00 00 02` on request or after 60 seconds. If the link drops and the same connection session reopens, PairFree sends stop after identifying the model.
- **Ear tip fit.** PairFree reports the current fit on each side from the final scores and queues stop after a result, error, or timeout. The longer Audio Connect wizard also recommends sizes across test runs.
- **ANC optimization.** PairFree temporarily sets ANC to full strength, executes the selected offset, restores the previous outside sound and reads both settings back. The control is available in manual ANC mode on models advertising optimization.
- **Connected devices and announcements.** Command 73 lists current device names. Command 67 holds 39-byte prompt records with a six-byte address, 32-byte name, and label code. Command 70 writes the reported address and selected label. Addresses stay out of the screens and device reports. Command 71 previews guidance. A1000 records from 108 supply the selected device and its state for 109.
- **Codec preference.** The confirmation describes a possible link interruption before command 17. PairFree's standard connection recovery reopens the control channel and reads the resulting preference.
- **LE Audio and administration.** PairFree confirms the mode change before sending it. Audio Connect's AZ100 path warns that changing it clears all stored pairings. The A1000 uses the separate `hasLeaGfpPairing` path. Its confirmation describes an audio interruption and reconnect, and its instructions ask the user to unpair and re-pair the selected device. Firmware update, initialization and immediate power-off are excluded from the write allowlists. The JustMyVoice trial includes phone microphone recording and playback. Other vendor workflows include account services, location history and QR sharing. [AZ100E capture and transport notes](https://github.com/benk7557/technics-az100-windows-app/blob/fe4ce85/docs/PROTOCOL.md)


## Fit-test calibration references

`DeviceMmiAiroha3.startWearingTest`, `DeviceMmiAiroha4.startWearingTest`, and `StageStartWearingTest` define the calibration sent before taking measurements. The start payload uses eight little-endian 32-bit fields followed by a little-endian CRC. The generation-3 calibration uses a different measurement scale from generation 4.

| Model | Golden calibration | Open calibration | CRC | Score thresholds |
| --- | --- | --- | --- | --- |
| EAH-AZ80 | 146800640 | 104857600 | 32687 | 85 upper, 60 lower |
| EAH-AZ60M2 | 138412032 | 104857600 | 51636 | 85 upper, 60 lower |
| EAH-AZ100 | 40000 | 13000 | 15730 | 70 upper, 10 lower |

`WearingTestManager` uses the upper threshold for its seal classification and the lower threshold for a separate very-low-score case. The single measurement uses 79, 81 and 80 in that order. The response to 79 starts measurement. The second indication for 81 contains status, right score and left score. Keepalive 82 refreshes the vendor wizard during its longer multi-measurement session.
