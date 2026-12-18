# EPOS — settings

The labels are the English strings in EPOS Connect 2.5.0.

| Screen | Control | Kind | Values / range | Wire |
|---|---|---|---|---|
| Home | Battery: | info | voltage and charging state | 174 / 176 |
| Firmware Version | Firmware | info | version string | 106 |
| ANC and TalkThrough | ANC | choice | Off, ANC, TalkThrough, Adaptive | 24 read, 25 write |
| ANC and TalkThrough | ANC Level | level | 0–100 % | 25 with level byte |
| Equalizer | Equalizer | choice | Neutral, Club, Movie, Speech, Director | 134 / 132 |
| Call Enhancement | Call Enhancement | toggle | Off, On | 146 / 144 |
| Sidetone | Sidetone | level | 0–100 % | 138 / 136 |
| Bluetooth Multipoint | Bluetooth Multipoint | toggle | Off, On | 355 / 353 |
| Tone & Voice Prompts | Tone & Voice Prompts | toggle | Tones, Voice prompts | 186 / 184 |
| Voice Prompt Language | Voice Prompt Language | choice | language slot | 190 / 188 |
| Voice Assistant | Voice Assistant | toggle | Off, On | 602 / 600 |
| Call Settings | Boom Arm Side | choice | Boom arm on left side, Boom arm on right side | app-level setting |
| Busy Light | Busy Light | choice | Off, On, Auto - always on during calls | app-level setting |
| Media Mode | Media Mode | choice | Focused, Dynamic | app-level setting |

## Value tables

### ANC

| Raw | Label |
|---|---|
| 0 | Off |
| 1 | ANC |
| 2 | TalkThrough |
| 3 | Adaptive |

The app also exposes an adjustable ANC level and an adaptive on/off. The level is a second byte in the set command; the adaptive state has its own status in the app's `NoiseCancellationUpdate`.

### Sound preset

| Raw | Label |
|---|---|
| 0 | Neutral |
| 1 | Club |
| 2 | Movie |
| 3 | Speech |
| 4 | Director |

The order follows the app's preset list; the strings give the labels and their descriptions.

### Voice prompt language

The device stores a language slot. The app downloads the available languages from EPOS Connect and maps the slot to a language name.

## What each screen sends

- **Home** reads voltage (174) and charging state (176).
- **ANC and TalkThrough** reads state (24), then writes state (25) and the level.
- **Equalizer** reads the preset (134) and writes the chosen preset (132).
- **Call Enhancement** reads 146 and writes 144.
- **Sidetone** reads 138 and writes 136.
- **Bluetooth Multipoint** reads 355 and writes 353.
- **Tone & Voice Prompts** reads 186 and writes 184.
- **Voice Prompt Language** reads 190 and writes 188.
- **Voice Assistant** reads 602 and writes 600.

## App-level settings

Boom Arm Side, Busy Light, Media Mode, Auto Power Off and Audio Limiter are app-level settings; the app writes them through the native channel but they are not in the `Commands` table above. They are listed here so the UI is complete.
