# Settings by app screen

The labels below are the app's own English strings from Xiaomi Earbuds 1.32.0i. The per-model list of visible settings comes from Xiaomi's server-side product catalogue (`DeviceModel.hasFunction`), so a setting may exist in the protocol and still be hidden for a given model.

## About earphones

| Label | Read | Write | Value and layout | Models |
|---|---|---|---|---|
| Battery | `rcsp:0x02` | — | Target-info type 7: three bytes [left, right, case]; bit 7 charging, low 7 bits percent, `FF` means unavailable. Type 2 is a separate single quantity, not this row. | all |
| Version | `rcsp:0x02` | — | Target-info type 1: four bytes, one decimal digit per nibble. | all |
| Device name | `rcsp:0x02` | — | Target-info type 0: UTF-8 product name. | all |

## Noise cancellation

| Label | Read | Write | Value and layout | Models |
|---|---|---|---|---|
| Noise cancellation | `rcsp:0xF3` config 11 | `rcsp:0x08` vendor TLV type 4 | Read the first byte of config 11. Write `02 04 <mode>`: 00 Off, 01 Noise cancellation, 02 Transparency. | models with anc |
| Adjust noise cancellation | `rcsp:0xF3` config 11 | `rcsp:0xF2` config 11 | Second byte of config 11. Noise values: 00 Balanced, 01 Light, 02 Deep, 04 Wind resistance. Transparency values: 00 Regular, 01 Enhance voice, 02 Enhance ambient sound, 03 Enhance voice+. Write `[mode, level]`; set the mode first. | models with anc |
| Automatic | `rcsp:0xF3` config 37 | `rcsp:0xF2` config 37 | One byte: 00 Off, 01 On. | models with anc |
| Smart noise cancellation | `rcsp:0xF3` config 102 | — | Read-only status byte. | models with smart noise |

## Sound settings

| Label | Read | Write | Value and layout | Models |
|---|---|---|---|---|
| Equalizer | `rcsp:0xF3` config 7 | `rcsp:0xF2` config 7 | One byte preset: 00 Balanced sound, 01 Enhance voice, 05 Enhance bass, 06 Enhance treble, 07 Boost volume, 10 Custom, 11 Classic, 12 Audiophile, 13 Decrease bass, 14 Harman AudioEFX, 15 Harman Master, 16 Standard mode, 17 Outdoor mode, 18 Underwater mode. The visible list is per model. | all |
| Equalizer (custom bands) | `rcsp:0xF3` config 55 | `rcsp:0xF2` config 55 | Sub-command 3 selects a preset: `01 <mode>`. Sub-command 4 sets bands: `01 0A 01 01 01 00 <count>` then per band `<freq u16 BE> <gain u8, negative as 128 + abs>`. Sub-command 5 previews the same list. Sub-command 6 resets: `04 01 01 01`. | models with custom eq |
| Adaptive sound | `rcsp:0xF3` config 41 | `rcsp:0xF2` config 41 | One byte: 00 Off, 01 On. | models with adaptive sound |
| Adaptive volume | `rcsp:0xF3` config 72 | `rcsp:0xF2` config 72 | One byte: 00 Off, 01 On; `DeviceConfigAdaptiveVolume` writes 1 for on and 0 for off. | models with adaptive volume |
| Dimensional audio | `rcsp:0xF3` config 29 | `rcsp:0xF2` config 29 | One byte bitfield: bit 7 on, bits 6-5 preference (00 High quality, 01 Low latency), bit 4 head tracking, bit 3 virtual surround. | models with spatial audio |
| Track head movement | `rcsp:0xF3` config 29 | `rcsp:0xF2` config 29 | Bit 4 of the same byte. | models with head tracking |
| Audio mode | `rcsp:0xF3` config 29 | `rcsp:0xF2` config 29 | Bits 6-5: 00 High quality, 01 Low latency. | models with spatial audio |

## Gestures

| Label | Read | Write | Value and layout | Models |
|---|---|---|---|---|
| Gestures | `rcsp:0xF3` config 2 | `rcsp:0xF2` config 2 | Repeated triples `[setType, leftAction, rightAction]`; setType 1 Double tap, 2 Triple tap, 3 Press and hold, 4 Single tap, 5 Swipe. Write one triple; `FF` leaves a side untouched. | all |
| Press and hold to switch between two noise control modes | `rcsp:0xF3` config 10 | `rcsp:0xF2` config 10 | Two bytes `[leftMask, rightMask]`; bit 0 Off, bit 1 Noise cancellation, bit 2 Transparency. `FF` leaves a side untouched. | models with anc |

Gesture slots and their app labels, in payload order:

| setType | Side | Label |
|---|---|---|
| 1 | left | Double tap left earphone |
| 2 | left | Triple tap left earphone |
| 3 | left | Press and hold left earphone |
| 5 | left | Swipe left earphone |
| 1 | right | Double tap right earphone |
| 2 | right | Triple tap right earphone |
| 3 | right | Press and hold right earphone |
| 5 | right | Swipe right earphone |

Gesture actions:

| Value | Label |
|---|---|
| 0 | Voice assistant |
| 1 | Play/Pause |
| 2 | Previous song |
| 3 | Next song |
| 4 | Volume up |
| 5 | Volume down |
| 6 | Noise cancellation |
| 8 | None |
| 9 | Take photo |
| 10 | Record audio |
| 11 | Adjust volume |
| 12 | AI Subtitles |
| 13 | Previous/next song |

## More settings

| Label | Read | Write | Value and layout | Models |
|---|---|---|---|---|
| Dual connection | `rcsp:0xF3` config 4 | `rcsp:0xF2` config 4 | One byte: 00 Off, 01 On. | models with dual connection |
| In-ear detection | `rcsp:0x09` autoPlay | `rcsp:0x08` type 6 | Vendor TLV type 6, one byte: 00 On, 01 Off (inverted). Config 62 is only the capability. | models with in-ear detection |
| Game mode | `rcsp:0xF3` config 47 | `rcsp:0xF2` config 47 | One byte: 00 Off, 01 On. | models with low latency |
| Auto-answer calls | `rcsp:0xF3` config 3 | `rcsp:0xF2` config 3 | One byte: 00 Off, 01 On. | models with auto answer |

## Find earphones

| Label | Read | Write | Value and layout | Models |
|---|---|---|---|---|
| Left | — | `rcsp:0xF2` config 9 | `[01, 01]` rings the left earbud. | all |
| Right | — | `rcsp:0xF2` config 9 | `[01, 02]` rings the right earbud. | all |
| Both | — | `rcsp:0xF2` config 9 | `[01, 03]` rings both. | all |
| Stop | — | `rcsp:0xF2` config 9 | `[00, 00]` stops the alarm. | all |

The app uses config id 9 rather than opcode 0x42. The alarm is loud; warn the user before ringing.

## Not shown as a user control

| Config id | Name | Reason |
|---|---|---|
| 1 | audio mode | App-internal mode; no user row in the screens read. |
| 5 | open compactness | Case/cover state; not a user setting. |
| 6 | compactness listener | Case/cover state; not a user setting. |
| 12 | remind lost | Notification-only state. |
| 13 | device call listener | Call-listener feature; no screen read. |
| 30 | spatial audio config | Model-specific; no screen read. |
| 36 | virtual surround | Model-specific; no screen read. |
| 39 | serial number | Device identity; PairFree does not display it. |
| 40 | device time | App writes the phone time; not a user setting. |
| 60 | ear-canal fit test | Fit-test flow; model-specific. |
| 61 | ear-canal fit result | Fit-test result; model-specific. |
| 68-70, 95-100 | voice assistant | Voice-assistant feature; not implemented. |
| 75, 112-114 | recording | Recording feature; not implemented. |
| 79, 85, 87 | personal spatial audio | Adaptation flow; model-specific. |
| 84 | swim length | Swim model feature; model-specific. |
| 93 | restricted config | App-internal. |
| 102 | smart noise status | Read-only status. |
| 103 | commuting immerse | Model-specific. |
| 104, 118 | Dolby audio | Model-specific. |
| 114-116 | case sound | Case feature. |
| 61166 | log mode | Log upload; never sent. |
