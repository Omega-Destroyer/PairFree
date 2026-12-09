# KZ — open questions

## 1. Model identity

- blocked: no KZ headset was available, so the advertised names and product IDs are not confirmed; checked: KZAUDIO 1.0.8 assets name Carol and Carol Pro, and the product service supplies the rest.
- blocked: the 1.0.8 assets do not name Krio; checked: the Qualcomm GAIA client and the aptX/LDAC strings are present, but no Krio product record is in the APK.

## 2. Qualcomm path

- blocked: the GAIA vendor ID and feature IDs are not confirmed on hardware; checked: the app embeds `com.qualcomm.qti.gaiaclient` and `com.yj.qualcomm_re`, and the Flutter strings name aptX Adaptive, LDAC and game mode.
- blocked: the switch that chooses JieLi or Qualcomm per product is in the product data, not in the APK; checked: both bridges exist and the JieLi assets are the only product assets shipped.

## 3. Values

- blocked: the nine-byte voice-mode maxima are device-specific; checked: `VoiceMode` defines the fields and `BaseManager.setVoiceMode` writes the cached record.
- blocked: the ten EQ gains and their frequency grid are model-specific; checked: `EqManager` and `EqCacheUtil` keep the preset cache, and `CommandBuilder.buildSetEqValueCmd` writes the ten bytes.
- blocked: the key and LED tables come from the product service; checked: `com.jieli.jl_http.bean.ProductMessage` and `ProductUtil` consume them, and the APK has no local table.

## 4. Next capture

- Open the JieLi service and log the target-info reply; it gives the model name, firmware and function mask.
- Read attributes 13, 14 and 21 before writing anything.
- Record the exact `0x19` payload the find screen sends and the stop payload.
- For a Qualcomm model, record the GAIA vendor ID and the feature IDs used by game mode, LDAC and aptX Adaptive.
