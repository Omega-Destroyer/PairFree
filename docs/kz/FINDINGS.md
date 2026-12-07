# KZ — findings

KZAUDIO 1.0.8 (package `com.kzhifi.earphone`, versionCode 1, 68.6 MB, SHA-256 `97bebc53…208c54`) is a Flutter app with two Bluetooth stacks:

- **JieLi RCSP** for the Carol and Carol Pro families. The app embeds the JieLi Android SDK (`com.jieli.bluetooth`) and its own Flutter bridge (`com.yj.jie_li.manager`).
- **Qualcomm GAIA** for Qualcomm-based models. The app embeds the Qualcomm GAIA client (`com.qualcomm.qti.gaiaclient`) and a Flutter bridge (`com.yj.qualcomm_re`).

The two paths are chosen per product. The JieLi path is the one the 1.0.8 assets actually name: `assets/jiLi/carol/` and `assets/jiLi/carol_pro/`. The Qualcomm path is present in code and is used for models with aptX Adaptive and LDAC controls. The 1.0.8 product data does not list Krio; Krio is included here as the Qualcomm-based model the code is prepared for.

## What the app reads

- **JieLi discovery:** service `0000AE00-0000-1000-8000-00805F9B34FB`, write `0000AE01-…`, notify `0000AE02-…`; SPP fallback `00001101-0000-1000-8000-00805F9B34FB`.
- **Target info:** opcode `0x03`, a mask of attributes. The reply carries protocol version, power-up information, EDR address, firmware, SDK type, VID/PID and the supported-function bits (`ParseHelper.parseTargetInfo`).
- **System info:** opcode `0x07` to read and `0x08` to write, each with a function byte and an attribute mask or attribute list. Public attributes are in `AttrAndFunCode`; the app's `CommandBuilder` builds every screen's request.
- **Model data:** `com.jieli.jl_http.bean.ProductMessage` and the product endpoints supply key and LED tables. The app also stores a local EQ preset cache (`EqCacheUtil`).

## What the app shows

The Flutter strings name these screens and labels:

| Screen | Labels |
|---|---|
| Home | Battery, Noise reduction, Noise reduction control, Noise reduction transparency mode |
| Sound | Equalizer, Sound mode, Sound effect switch, Bass enhancement, Vocal enhancement, High resolution, Standard sound effects |
| Settings | Dual device connection, Game mode, Prompt tone, Find headphones, Firmware version, Firmware Upgrade, Sound quality selection |
| Qualcomm-only | aptX Adaptive, LDAC, GAIA Client version |

The noise mode enum in the JieLi SDK is explicit: `0` close, `1` denoise, `2` transparent (`VoiceMode`). The app labels those Off, Noise reduction and Transparency.

## What is not established

- The exact product IDs for Carol, Carol Pro and Krio are not in the APK; the app gets them from its product service.
- The Qualcomm path's GAIA vendor ID and feature IDs are in the embedded GAIA client but not yet exercised against a Krio.
- No KZ device was available for a capture. Every value table is therefore marked read from code or inferred from the app, not recorded from hardware.

## Files

- [PROTOCOL.md](PROTOCOL.md) — the JieLi RCSP frame and the GAIA path.
- [settings.md](settings.md) — the screens and their labels.
- [OPEN.md](OPEN.md) — what a capture must confirm.
