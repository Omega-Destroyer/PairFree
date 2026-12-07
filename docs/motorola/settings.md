# Motorola — settings

The labels are the English strings in Moto Buds 2.001.01.24.

| Screen | Control | Kind | Values / range | Wire |
|---|---|---|---|---|
| Home | Battery | info | left, right, case percentages | opcode 5 / 9 |
| About | Firmware version | info | profile and hardware version | opcode 0 / 4 |
| Noise Control | Noise Control | choice | Off, Noise Cancellation, Transparency | 512 / 513 |
| Noise Control | Adaptive | choice | None, Smart, Aware, Quiet, Adaptive transparency | 512 / 513, second byte |
| Equalizer | Equalizer | choice | Off, Brilliant treble, Bass boost, Vocal boost, Flat | 768 / 771 |
| In-ear Detection | In-ear Detection | toggle | Off, On | 1026 / 1027 |
| Dual Connection | Dual Connection | toggle | Off, On | 1030 / 1031 |
| Game Mode | Game Mode | toggle | Off, On | 782 / 783 |
| Hi-Res | Hi-Res Audio | toggle | Off, On | 780 / 781 |
| Spatial Audio | Spatial Audio | toggle | Off, On | 778 / 779 |
| Volume Boost | Volume Boost | toggle | Off, On | 787 / 788 |
| Auto Volume | Auto Volume | toggle | Off, On | 790 / 791 |
| Bass Enhancement | Bass Enhancement | toggle | Off, On | 796 / 797 |
| Conversation Awareness | Conversation awareness | toggle | Off, On | 529 / 530 |
| Find my earbuds | Ring my earbuds | action | ring / stop | 1029 |
| Fit Test | Fit Test | action | start / result | 1024 |

## Value tables

### ANC mode

| Raw | Label |
|---|---|
| 1 | Off |
| 2 | Noise Cancellation |
| 3 | Transparency |

The `NoiseConfig` companion names are `ANC_MODE_UNKNOWN`, `ANC_MODE_OFF`, `ANC_MODE_NOISE_CANCELLATION` and `ANC_MODE_TRANSPARENCY`.

### ANC type

| Raw | Label |
|---|---|
| 1 | None |
| 2 | Smart |
| 3 | Aware |
| 4 | Quiet |
| 5 | Adaptive transparency |

The `NoiseConfig` companion names are `ANC_TYPE_UNKNOWN`, `ANC_TYPE_NONE`, `ANC_TYPE_SMART`, `ANC_TYPE_AWARE`, `ANC_TYPE_QUIET` and `ANC_TYPE_ADAPTIVE_TRANSPARENCY`.

### Equalizer preset

| Raw | Label |
|---|---|
| 0 | Off |
| 1 | Brilliant treble |
| 2 | Bass boost |
| 3 | Vocal boost |
| 4 | Flat |

The `EqualiserConfig` companion names are `PRE_SET_EQ_OFF`, `PRE_SET_EQ_BRILLIANT_TREBLE`, `PRE_SET_EQ_BASS_BOOST`, `PRE_SET_EQ_VOCAL_BOOST` and `PRE_SET_EQ_FLAT`.

## What each screen sends

- **Home** reads battery (5); the buds notify changes on 9.
- **Noise Control** reads 512, then writes 513 with the mode and type.
- **Equalizer** reads 768 and the available sets, then writes 771 with the chosen set number.
- **In-ear Detection**, **Dual Connection**, **Game Mode**, **Hi-Res**, **Spatial Audio**, **Volume Boost**, **Auto Volume**, **Bass Enhancement** and **Conversation Awareness** each read their get opcode and write the matching set opcode with one byte.
- **Find my earbuds** sends 1029; the ring state comes back on 1038.
- **Fit Test** writes 1024 and reads the result from the fit status notification.

## Moto AI and CrystalTalk

The app has Moto AI, CrystalTalk and Case Recording screens. Their config types are in `BudsConfigType` (28, 29, 30, 31 and 27) and their opcodes are in `PduParser.g`; they are not in the first integration set because their payloads are multi-field.
