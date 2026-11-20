# Fairbuds features and evidence

The Fairbuds Android APK 5.3.0 contains five internal model entries. See [protocol](PROTOCOL.md) for firmware boundaries, framing and source methods.

| App entry | Bluetooth name | PairFree controls |
|---|---|---|
| `FAIRBUDS` | Fairbuds | Left/right battery, firmware version, three factory presets, five-band custom EQ |
| `FAIRBUDS_V1_1` | Fairbuds | Same settings over QXW |
| `FAIRBUDS_V2` | Fairbuds 2 | Left/right/case battery, firmware, five factory presets, custom EQ, noise modes and gains, supported wind and environment toggles, ring each side or both |
| `FAIRBUDS_XL_V1` | Fairbuds XL | Headphone battery, firmware version, four city-named presets and five-band custom EQ |
| `FAIRBUDS_XL_V2` | Fairbuds XL | Headphone battery, firmware version, four renamed presets and five-band custom EQ |

## Feature audit

| Feature | Evidence and disposition |
|---|---|
| Presets, custom curve, reset curve, saved profiles | `EQPreset`, `EqBandDefaults`, `EQRepositoryImpl` and provider writers. PairFree uses its Sound tab and profile store. The original and XL use device preset IDs. Fairbuds 2 resolves preset categories through its PEQ subset. |
| ANC, off and transparency | The Fairbuds 2 home selector, `ANCManager` and Airoha MMI path apply only to Fairbuds 2 in this APK. Blocked for in-app adjustment on Fairbuds and XL. Checked: the home `ANCUiState` gate and method lists of `TWS2ProviderAndroid` and `FairbudsXLProviderAndroid`. [App guide](https://us.support.fairphone.com/hc/en-us/articles/37215074377874-How-to-use-the-Fairbuds-app-with-your-Fairbuds-or-Fairbuds-XL) |
| Button and gesture remapping | The support pages describe customization and list physical defaults. Blocked for a model-specific editor. Checked: home, settings, tips and onboarding screens, provider methods and the Airoha SDK. The APK’s tips describe gestures. The bundled Fairbuds 2 SDK has a generic key-map API, with no Fairbuds-specific action choices or loaded key table visible to the app. [Fairbuds controls](https://support.fairphone.com/hc/en-us/articles/37563873441042-How-to-use-Fairbuds-touch-controls-for-audio-calls-and-Active-Noise-Canceling) [Fairbuds 2 controls](https://support.fairphone.com/hc/en-us/articles/39360815477010-How-to-use-Fairbuds-2-touch-controls-for-audio-calls-and-Active-Noise-Canceling) [XL controls](https://us.support.fairphone.com/hc/en-us/articles/37565172162322-How-to-use-Fairbuds-XL-joystick-and-button-controls-for-audio-calls-and-ANC) |
| Fairbuds 2 key-map investigation | SDK `m8.l0` and `com.airoha.libmmi.stage.d` contain key-map flows through NV read/write `0a00`/`0a01` and peer relay `0d01`. The 1568 branch has keys `f2e7` and `f2ea`. The later `f8.c`/related flows use keys `f2d6` and `f2ef`. A capture from both buds can establish which keys and entries apply to this product. Preserve the other entries in any subsequent writer. |
| Wind, environment, advanced ANC | PairFree adds the two toggles on successful readback. The SDK also has full adaptive ANC, ANC/passthrough in-ear detection and conversation denoising commands. Blocked for additional controls pending product capability and active layout evidence. Checked: `MainDeviceScreenKt.NOISE_MODES` exposes three modes, `AirohaProviderAndroid`, `AirohaExtensionsKt`, `m8.l0`, `w5.h` and `m8.e0` expose separate SDK routes. |
| Find | The Fairbuds 2 settings entry calls the Airoha ring stages. PairFree offers left, right, both and stop on its Device tab. The vendor's getter reads local SDK state. PairFree displays successful ring and stop writes during the current connection. |
| Battery | Both revisions of Fairbuds read the two buds. Fairbuds 2 also reads the case. XL reads the single headphone battery. |
| Multipoint, codecs, auto-pause | The hardware provides behavior such as multipoint on XL and wear detection on Fairbuds 2. Blocked for device settings in this app version. Checked: `AppSetting`, home, tips and provider adapters. The embedded Airoha SDK contains generic status and control APIs. |
| Appearance, onboarding, help and data export | App-local UI and storage in `DeviceColorSelectionViewModel`, `DataExportViewModel`, onboarding and `AppSetting`. PairFree uses its own appearance and device report. |
| Firmware and reset | Firmware version reads are implemented. Upgrade and reset paths are excluded from the write allowlists. |

## Verification

- Protocol tests replay synthetic QXW, GAIA v2, and RACE messages. They cover firmware-derived model selection, batteries, presets, EQ, malformed packets, ANC writes, Find, and PEQ error handling.
- PairFree Dev connected over Android emulator BLE to a synthetic Fairbuds revision 1.1. The peer answered firmware 6.6 and left/right battery 77%/83%. The Sound tab selected Bass Boost, opened a new custom EQ, then increased 100 Hz by 1 dB. The peer received and answered the preset and custom readbacks. See [virtual testing](VIRTUAL_TESTING.md).
- PairFree Dev connected over Android emulator RFCOMM to a synthetic Fairbuds 2. The app read firmware, both buds, the case and the active preset, switched to transparency, sent and stopped a Find tone for both buds, and selected Balanced with readback.
- The supplied vendor APK is ARMv7-only. Installing the unmodified splits on the available x86_64/arm64 emulator returned `INSTALL_FAILED_NO_MATCHING_ABIS`.
- Physical confirmation is pending. First traces should include an original Fairbuds custom EQ readback on each firmware line, a GAIA firmware/preset and EQ round trip on each XL generation, and a Fairbuds 2 PEQ transaction with both buds and the case present.
