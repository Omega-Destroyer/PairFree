# Beyerdynamic model coverage

The two reference apps cover **22 named model routes**. The current Play listing independently names all 13 models with controllers in the newer APK. MIY includes nine named routes, including first-generation Blue Byrd. Its public OTA list covers a subset. Color variants can share a route. [beyerdynamic on Google Play](https://play.google.com/store/apps/details?id=com.beyerdynamic.app) · [MIY on Google Play](https://play.google.com/store/apps/details?id=com.beyerdynamic.android) · [MIY update compatibility](https://support.beyerdynamic.com/hc/en-us/articles/9855152187420-How-can-I-perform-a-software-update-for-my-product-using-the-MIY-app)

This matrix follows the archived Android apps. PairFree implements these routes in the shared Android and Windows driver. No Beyerdynamic model has been tried on any device yet. The [virtual test record](VIRTUAL_TESTING.md) tracks Android Bluetooth sessions against synthetic peers. The [protocol notes](PROTOCOL.md) explain how to confirm capabilities against the connected firmware. The finished research package is in `data/beyerdynamic/research/` (`FINDINGS.md`, `models.json`, `routing.json`, `commands.json`, `controls.json`, `vectors.json`, `settings.md`, `OPEN.md`).

## MIY 2.10.0.1928

| Model | Default route | Identity and settings evidence |
| --- | --- | --- |
| Amiron wireless | Legacy SPP / BLE compatibility | Exact name or Amiron alias. EQ and sidetone use firmware gate 1315. |
| Aventho wireless | Legacy SPP / BLE compatibility | Exact name or Aventho alias. EQ and sidetone use gate 1315. Model-specific handling of leading bytes on SPP. |
| Blue Byrd, first generation | Legacy SPP / BLE compatibility | Named class, onboarding art and capability-table entry. Voice prompt language, brightness and assistant present; no sidetone or EQ gate. |
| Lagoon ANC | Legacy SPP / BLE compatibility | Exact name or Lagoon alias. Legacy controls: prompt, LED color, Pause audio automatically (gyro), EQ and sidetone gates. The app has no ANC or transparency write: needs a report. |
| Xelento wireless, first generation | Legacy SPP / BLE compatibility | Exact name or Xelento alias. Legacy table contains EQ, sidetone, prompt groups, assistant and brightness gates. [Vendor feature table](https://support.beyerdynamic.com/hc/en-us/articles/8146027611804-Which-MIY-features-are-available-for-XELENTO-wireless) |
| Blue Byrd (2nd gen.) | BHP over GAIA | BHP software variant 1. The legacy capability asset also has a name entry. The model's constructor selects BHP. |
| Blue Byrd ANC (2nd gen.) | BHP over GAIA | BHP software variant 2. Adds ANC. Derive available values from the device's metadata. |
| Xelento wireless (2nd gen.) | BHP over GAIA | BHP software variant 3. Transport and model tuple distinguish it from first-generation Xelento. |
| Free BYRD | BHP over GAIA | BHP software variant 4. Color identity is separate. The vendor documents EQ presets, ANC/transparency, in-ear detection, touch toggle, assistant and low latency on supported firmware. [Vendor feature table](https://support.beyerdynamic.com/hc/en-us/articles/8145524006556-Which-MIY-features-are-available-for-Free-BYRD) |

The MIY protobuf software-variant enum also includes Headset (0), Space (5), Space Max (6), TWS24 (7) and TWS24 Pro (8). These values reach a generic BHP handler. Model-specific capabilities and retail identity for those values need separate evidence before adding device entries.

### Legacy firmware gates

These are the integers in the asset. The MIY comparison uses `major * 1000 + minor * 100 + patch`, so `1.3.15` becomes `1315`. Also check that the underlying property is available. The four named BHP models use runtime metadata.

| Model | Capability thresholds |
| --- | --- |
| Amiron wireless | LED toggle, voice prompt toggle and brightness 1056. Assistant 1057. Prompt groups 1058. EQ, sidetone and voice-prompt partition info 1315. |
| Aventho wireless | LED and prompt toggles 1046. Prompt groups, brightness and assistant 1047. EQ, sidetone and voice-prompt partition info 1315. |
| Blue Byrd first gen. | LED toggle/brightness, prompt toggle/language and codec 1004. Assistant 1005. |
| Lagoon ANC | LED and prompt toggles, prompt language and codec 130. Light Guide demo 1004, color 1009. Assistant 1014. Prompt groups and gyro 1018. EQ, sidetone and voice-prompt partition info 1315. |
| Xelento wireless first gen. | LED and prompt toggles 1054. Codec 1055. Brightness 1056. Prompt groups and assistant 1068. EQ and sidetone 1069. |

Evidence is in `BdHeadphone`, `HeadphoneData`, `LegacyHeadphoneRepository`, `BhpHeadphoneRepository` and the capability asset.

## beyerdynamic 3.1

| Model | Wire ID (decimal) | Control route | Distinct settings evidence |
| --- | --- | --- | --- |
| AMIRON 100 | 0 | Custom SPP | 5-band EQ, V1 keys, ANC/transparency, wearing detection, low latency and voice prompts. Wuqi is used for OTA. |
| VERIO 200 | 1 | GAIA with standard SPP UUID | 5-band EQ, V1 keys, assistant, power-off timer and prompt language |
| AMIRON 300 | 2 | Custom SPP | 5-band EQ, V2 keys, ANC/transparency, wearing detection and prompts. Airoha is selected for OTA. |
| AVENTHO 300 | 3 | GAIA with custom UUID | EQ including separate GAIA Music Processing band writes, adaptive ANC/transparency, wearing detection, sidetone and LED brightness. Dolby/head tracking and remaining battery time are enabled from feature version 2. |
| AVENTHO 200 | 4 | GAIA with custom UUID | 5-band EQ, ANC/transparency levels, sidetone, low latency, wearing detection and LE settings. The vendor lists custom keys publicly. The reference controller has no key editor path. |
| AVENTHO 100 | 5 | GAIA with custom UUID | 5-band EQ, MFB keys, ANC/transparency, sidetone, low latency and prompts |
| AMIRON 200 | 6 | Custom SPP | 5-band EQ, V2 keys, assistant, power-off timer and prompts. Airoha is selected for OTA. |
| AMIRON ZERO | 7 | Custom SPP | 5-band high-resolution EQ, V2 keys, assistant, power-off timer and prompts. BES is selected for OTA. |
| MMX 150 wireless | 8 | Custom SPP | 10-band EQ with gaming presets, MFB keys, prompt volume, sidetone mode and gain |
| MMX 230 wireless | 9 | GAIA with custom UUID | 10-band EQ with gaming presets, MFB keys, ANC/transparency, sidetone and low latency |
| AVENTHO Y | 12 | Custom SPP | 10-band EQ, MFB keys, ANC/transparency, sidetone and low latency |
| MMX 100 wireless | 13 | Custom SPP | 10-band EQ with gaming presets, MFB keys, LED mode, low latency and prompts |
| MMX 130 wireless | 16 | Custom SPP | 10-band EQ with gaming presets, MFB keys, LED mode, low latency and prompts |

The enum also includes XELENTO TWS (10), XELENTO 1010 (11) and AVENTHO Y Leather (14). The first two have no entries in the connection-controller map or public compatibility list. The leather entry is hidden in the app model list and has no separate controller in the map. These IDs have no controller, features or labels in the APK; they need a report. ID 15 is unassigned in this APK. MMX 130 wireless is enum position 15 with wire ID 16. The MIY BHP software-variant enum also has Headset (0), Space (5), Space Max (6), TWS24 (7) and TWS24 Pro (8) without named retail entries; no speaker controls are built.

Controller sources in table order are `p122j6.N4`, `c7.C2158b3`, `p218r6.C3399q7`, `D6.G6`, `p314z6.C4221r6`, `p263v6.W5`, `p170n6.T3`, `p071f6.C2577u4`, `T6.K4`, `X6.C1744c6`, `H6.C0661p6`, `L6.R4` and `P6.O4`. Registry evidence is in `p194p5.EnumC3166t`, `Z4.i` and `N4.T1/S1/C1130s0`. In that chain, AMIRON ZERO goes through factory case 7 and AMIRON 300 through case 8. Both use custom SPP, but their EQ encoding and preset curves differ.

## Validation coverage

Capture a legacy SPP discovery and BLE compatibility session, a MIY GAIA session with settings metadata, and one newer session per UUID. Use available readback and an EQ or gesture round trip to check payload conventions. Record feature version, firmware and tested settings per model. A route-level capture verifies the transport. Capability and setting coverage is per device and firmware.
