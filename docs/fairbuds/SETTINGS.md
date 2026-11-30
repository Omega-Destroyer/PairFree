# Fairbuds features and evidence

The Fairbuds Android APK 5.3.0 contains five internal model entries. See [protocol](PROTOCOL.md) for firmware boundaries, framing and source methods.

| App entry | Bluetooth name | PairFree controls |
|---|---|---|
| `FAIRBUDS` | Fairbuds | Left/right battery, firmware version, four presets and eight-band custom EQ on firmware 6.5 |
| `FAIRBUDS_V1_1` | Fairbuds | Left/right battery, firmware version, three factory presets and five-band custom EQ over QXW |
| `FAIRBUDS_V2` | Fairbuds 2 | Left/right/case battery, firmware, five factory presets, custom EQ over RFCOMM or BLE, noise modes and gains, supported wind and environment toggles, ring each side or both |
| `FAIRBUDS_XL_V1` | Fairbuds XL | Headphone battery, firmware version, four city-named presets and five-band custom EQ |
| `FAIRBUDS_XL_V2` | Fairbuds XL | Headphone battery, firmware version, four renamed presets and five-band custom EQ |

## Feature audit

| Feature | Evidence and disposition |
|---|---|
| Presets, custom curve, reset curve, saved profiles | `EQPreset`, `EqBandDefaults`, `EQRepositoryImpl` and provider writers. PairFree uses its Sound tab and profile store. The original and XL use device preset IDs. Fairbuds 2 resolves preset categories through its PEQ subset. |
| ANC, off and transparency | The app has them for the Fairbuds 2 only. The original Fairbuds' firmware 6.5 takes a mode too (QXW `2C`, [firmware notes](PROTOCOL.md#what-the-firmware-handles-beyond-the-app)), so PairFree offers it there. The XL's mode has no command PairFree could establish (below). |
| Button and gesture remapping | Not applicable: the app has no editor and its Product Tips screens document fixed controls (checked: the UI, the provider adapters, the 6.5 firmware's QXW command table, which has no key command). |
| Wind, environment, advanced ANC | Wind and environment are offered on the Fairbuds 2 once the earbuds answer their reads, although the app has no screen for them (checked: every string and the repositories). Adaptive ANC, in-ear ANC and conversation denoising have only calls in Airoha's bundled SDK, with no screen and no readable firmware to show the earbuds implement them (the Fairbuds 2 image is encrypted or compressed); they are on the wish list. |
| Find | The Fairbuds 2 settings entry calls the Airoha ring stages. PairFree offers left, right, both and stop on its Device tab. The vendor's getter reads local SDK state. PairFree displays successful ring and stop writes during the current connection. |
| Battery | Both revisions of Fairbuds read the two buds. Fairbuds 2 also reads the case. XL reads the single headphone battery. |
| Multipoint, codecs, auto-pause | Not applicable: the app has no such settings (checked: `AppSetting`, home, tips and provider adapters). Wear detection can be switched on the original Fairbuds 6.5 through its firmware's own command. |
| Appearance, onboarding, help and data export | App-local UI and storage in `DeviceColorSelectionViewModel`, `DataExportViewModel`, onboarding and `AppSetting`. PairFree uses its own appearance and device report. |
| Firmware and reset | Firmware version reads are implemented. Upgrade and reset paths are excluded from the write allowlists. |

## Gestures shown in the app

The built-in English product tips are selected by `ProductTipsScreenKt.productTipsFor` and
`ProductTipDetailsViewModel.getProductTipSlides`. Their text is in the APK's
`fairsound.ui.core.generated.resources/values/strings.commonMain.cvr`. These are the actions the 5.3.0 screens display.

| Model | Music / media | Calls | Noise and other controls |
|---|---|---|---|
| Fairbuds, both revisions | Single tap either to play/pause. Double tap either for next track. Triple tap either for previous track. Swipe up/down on either for volume. | Tap or swipe up to answer, swipe down to reject and hold to end. | Hold right to change noise mode. Hold left for voice assistant. |
| Fairbuds 2 | Single tap either to play/pause. Double tap left for previous track and right for next. Hold left for volume down and right for volume up. | Single tap either to answer, double tap either to end and hold either to decline. | Triple tap either to cycle noise modes. |
| Fairbuds XL, both generations | Press the joystick center to play/pause. Left/right selects track and up/down adjusts volume. Double click announces battery. | Press joystick center to accept, hold it for two seconds to reject or end. | Press ANC button to cycle noise modes or hold it for three seconds to pair. |

The original Fairbuds case button reports case charge on a single press. With both buds in the case, hold it for
three seconds to enter pairing. The Fairbuds 2 tutorial gives a four-second case-button hold for pairing.

The original Fairbuds 6.5 firmware dispatches local touch events at file offset `0ff15a`: single tap sends event `09`,
double `0a`, triple `0b`, hold `06`, swipe down `16` and swipe up `17`. This confirms distinct double- and
triple-tap events and two swipe directions at the input layer. Downstream call and role branches decide how to act.
The 6.5 QXW command switch has no key-map read or write path.

The original Fairbuds printed guide, page 4, agrees with the app on double-tap next, triple-tap previous,
swipe direction, call gestures and right-hold ANC. Fairphone's ANC troubleshooting guide also specifies right hold.
The general touch-controls article assigns track and call gestures differently. [Printed Fairbuds guide](https://support.fairphone.com/hc/en-us/article_attachments/20614016078226#page=4) [ANC troubleshooting](https://support.fairphone.com/hc/en-us/articles/33914529746450-How-to-troubleshoot-Active-Noise-Cancellation-on-Fairbuds-and-Fairbuds-XL) [Web touch guide](https://support.fairphone.com/hc/en-us/articles/37563873441042-How-to-use-Fairbuds-touch-controls-for-audio-calls-and-Active-Noise-Canceling)

The Fairbuds 2 printed diagrams on PDF pages 4–5 agree with the app. On the long-press page, the icons,
English and German labels all show left down and right up. The French labels and the web touch guide reverse
those directions. Left down and right up is the best-supported documented default. [Printed Fairbuds 2 guide](https://us.support.fairphone.com/hc/en-us/article_attachments/39728595533074#page=5) [Web touch guide](https://support.fairphone.com/hc/en-us/articles/39360815477010-How-to-use-Fairbuds-2-touch-controls-for-audio-calls-and-Active-Noise-Canceling)

The Fairbuds XL printed guide, page 4, and web guide both show one joystick press to end an active call.
The APK tutorial says to hold. Verify both XL firmware generations in an actual call. [Printed XL guide](https://support.fairphone.com/hc/en-us/article_attachments/21114707170322#page=4) [Web joystick guide](https://us.support.fairphone.com/hc/en-us/articles/37565172162322-How-to-use-Fairbuds-XL-joystick-and-button-controls-for-audio-calls-and-ANC)

## Verification

- Protocol tests replay synthetic QXW, GAIA v2, and RACE messages. They cover firmware-derived model selection, batteries, presets, EQ, malformed packets, ANC writes, Find, and PEQ error handling.
- PairFree Dev connected over Android emulator BLE to a synthetic Fairbuds revision 1.1. The peer answered firmware 6.6 and left/right battery 77%/83%. The Sound tab selected Bass Boost, opened a new custom EQ, then increased 100 Hz by 1 dB. The peer received and answered the preset and custom readbacks. See [virtual testing](VIRTUAL_TESTING.md).
- A synthetic original Fairbuds on firmware 6.5 reached the eight-band Sound UI, accepted Studio and received the 30-byte custom packet with a +1 dB change at 60 Hz. The simulated peer returned general status only.
- PairFree Dev connected over Android emulator RFCOMM to a synthetic Fairbuds 2. The app read firmware, both buds, the case and the active preset, switched to transparency, sent and stopped a Find tone for both buds, and selected Balanced with readback.
- The Fairbuds 2 Bluetooth LE test completed a custom save with replies from the simulated agent and partner. It reassembled the long writes and read back the five gains after increasing 200 Hz by 1 dB.
- The supplied vendor APK is ARMv7-only. Installing the unmodified splits on the available x86_64/arm64 emulator returned `INSTALL_FAILED_NO_MATCHING_ABIS`.
- [Physical-device checks](HARDWARE_CHECKS.md) cover 6.5 listening and reconnect, 6.6 and both XL generations' EQ readback, and Fairbuds 2 PEQ and touch.
