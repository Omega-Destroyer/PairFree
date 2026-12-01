# Technics settings map

The command IDs in this table are **decimal**. Reads use empty payloads unless indicated. Rows depend on the model, capability bytes, and a successful reply with recognized values. The [command inventory](../../data/technics/commands.json) includes the remaining customer IDs and their roles.

| Control | Read / write | Values |
| --- | --- | --- |
| Outside sound | 10 / 11 | Mode 0 off, 1 ANC, 2 ambient, then ANC and ambient levels. Edits use 1–100 and carry both levels. The AZ40 uses ambient and off. |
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
| Voice prompts | 67 / 68 and 69 | Read gives volume, outside prompt mode and connected-device prompt data. Volume 1–15, outside mode 0 tone or 1 mode name. |
| Switch during playback | 85 / 86 | Multipoint behavior capability. |
| Ringtone while talking | 87 / 88 | Separate one-byte switch. |
| Spatial audio and head tracking | 99 / 100 | Two booleans carried together. |
| A1000 volume balance | 110 / 111 | Signed byte, −16 to +16. Command 112 fixes the preview into stored settings. |
| Codec preference, LE Audio, maximum volume limit | 16, 89, 92 | Shown as read-only. The current codec has a separate read at 18. |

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

## Remaining workflows

- **EQ save.** The read, bank map and preview cover all five generations after a valid device curve is read. For persistent saving, the SDK uses separate transactions for per-slot UI data and coefficients. Device confirmation and recovery after a partial save on either side remain open.
- **Find sound.** Both SDKs provide Airoha `2C01`. Audio Connect sends blink, ring, target bytes `01 01 02` to start both sides. It sends `00 00 02` on Stop or after 60 seconds and warns the user to remove the headphones. The workflow needs equivalent confirmation and reliable timed stop in PairFree.
- **Fit test and ANC optimization.** The wearing test uses 79–82 and depends on model, per-bud result and calibration state. ANC optimization uses 56/57 and drives temporary, commit, and restore modes. The application interactions and test state are separate from the normal outside sound read and write.
- **Prompt persistence and connected devices.** IDs 70–73 cover connected-device prompt data, playback, commit and list retrieval. Commands 105/106 add battery prompt settings on newer firmware. A1000 adds a registered-device list and phone-switch request at 108/109. These need record parsing and playback or link-transition verification. The low battery prompt data is returned by the SDK's aggregate parser.
- **LE Audio and codec preference.** The LE Audio setting changes transport and clears existing pairings. It is read-only in PairFree. Codec option 17 may drop the link and needs model-specific recovery with both earbuds present. [AZ100E capture and transport notes](https://github.com/benk7557/technics-az100-windows-app/blob/fe4ce85/docs/PROTOCOL.md)
- **Device management.** Firmware update, immediate power-off, and initialization are excluded from the write allowlists. The APK exposes diagnostic, retail demo, firmware, and usage logging commands separately. Usage guides, account services, location history, and QR import/export are phone workflows. Leakage prevention is present in the SDK but globally hidden by `Constants.hasLeakagePrevention` in this APK.


## Fit-test calibration references

`DeviceMmiAiroha3.startWearingTest`, `DeviceMmiAiroha4.startWearingTest`, and `StageStartWearingTest` define the calibration sent before taking measurements. The start payload uses eight little-endian 32-bit fields followed by a little-endian CRC. The generation-3 calibration uses a different measurement scale from generation 4.

| Model | Golden calibration | Open calibration | CRC | Score thresholds |
| --- | --- | --- | --- | --- |
| EAH-AZ80 | 146800640 | 104857600 | 32687 | 85 upper, 60 lower |
| EAH-AZ60M2 | 138412032 | 104857600 | 51636 | 85 upper, 60 lower |
| EAH-AZ100 | 40000 | 13000 | 15730 | 70 upper, 10 lower |

`WearingTestManager` uses the upper threshold for its seal classification and the lower threshold for a separate very-low-score case. The UI starts a test session, asks for a measurement and processes the per-side score indications. Its separate keepalive and stop commands belong to that session.
