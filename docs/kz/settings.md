# KZ — settings

The labels below are the English strings in KZAUDIO 1.0.8 (`assets/flutter_assets`, `libapp.so`) and the JieLi SDK's own names.

| Screen | Control | Kind | Values / range | Wire |
|---|---|---|---|---|
| About headphones | Battery | info | three percentages | sysinfo 0 |
| About headphones | Firmware version: | info | string | target info 5 |
| Noise reduction | Noise reduction | choice | Off, Noise reduction, Transparency | sysinfo 13, mode byte |
| Noise reduction | Noise reduction control | level | 0–100 % of the model maximum | sysinfo 13, current field |
| Noise reduction | Adaptive noise reduction | toggle | Off, On | sysinfo 21 |
| Sound | Equalizer | choice | Standard sound effects, Bass enhancement, Vocal enhancement, High resolution | sysinfo 4, mode byte |
| Settings | Dual device connection | toggle | Off, On | sysinfo 27 |
| Find headphones | Find | action | start / stop | opcode `0x19` |
| Settings | Prompt tone | toggle | Off, On | app settings; not a device attribute in the JieLi table |
| Settings | Game mode | toggle | Off, On | Qualcomm GAIA path only |
| Sound quality selection | LDAC | toggle | Off, On | Qualcomm GAIA path only |
| Sound quality selection | aptX Adaptive | info | codec state | Qualcomm GAIA path only |

## Value tables

### Noise mode

| Raw | Label |
|---|---|
| 0 | Off |
| 1 | Noise reduction |
| 2 | Transparency |

The JieLi SDK's `VoiceMode` uses the same values: close, denoise, transparent.

### Equalizer preset

| Raw | Label |
|---|---|
| 0 | Standard sound effects |
| 1 | Bass enhancement |
| 2 | Vocal enhancement |
| 3 | High resolution |

The app's EQ screen also offers a custom curve. Its ten gains are written in the same attribute 4 value, after the mode byte.

## What each screen sends

- Opening **Noise reduction** reads attribute 13 and 14, then writes attribute 13 with the chosen mode and the cached maxima.
- Opening **Sound** reads attribute 4 and the preset list, then writes attribute 4 with the chosen mode and the ten gains.
- Opening **Settings** reads attribute 27 for Dual device connection and the target-info function mask for the supported features.
- **Find headphones** sends opcode `0x19`; the stop action sends the same opcode with the stop parameters.

## What is not a device setting

- **Prompt tone** is stored by the app, not in the public sys-info table.
- **Game mode**, **LDAC** and **aptX Adaptive** are Qualcomm GAIA features; they are not part of the JieLi RCSP attribute table.
