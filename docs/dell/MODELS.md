# Dell Audio model coverage

The supplied 1.2.0 build 89 contains seven headsets, one speakerphone and one pair of earbuds. Every row uses Airoha RACE over the paired Classic or GATT routes. Exact capabilities on a connected unit are established by the settings it reports and, for some controls, its chip family. The offline pairing wizard displays seven models and the code contains two additional profiles, WL727 and WL127. No Dell hardware has been tested.

| Model | LE product ID | Model-specific evidence and controls | Remaining per-model evidence |
| --- | --- | --- | --- |
| WL3024 | A522 | Headset. Baseline RACE telemetry, EQ and call settings when reported. The app names it in the earlier-generation auto-off flow. | Confirm the shared timer frames and reported call controls on hardware. |
| WL5024 | A520 | ANC headset. Baseline, noise modes and call settings when reported. The app names it in the earlier-generation auto-off flow. | Confirm the shared timer frames, ANC persistence and supported wear controls on hardware. |
| WL7024 | A526 | ANC headset. Dell documents wear detection and independent media pause/mic mute. Baseline, noise modes, Quick Pause and its separate sensitivity setting when reported. | Confirm sensor settings, firmware storage and active EQ presets. |
| EB525 | AB30 | Earbuds. Agent/partner and case telemetry, separate case firmware, event-based case charging, Find sound, five transparency levels, wear and insertion-answer bits, contextual left/right press profiles. | Confirm Find sound, case charging, paired EQ save and call/media choices on hardware. Individual bud charging needs a paired trace. |
| SL525 | 8222 | Speakerphone. Baseline telemetry, reported EQ and AI microphone settings. The app's speakerphone read calls the same native microphone API as the headset flow. | Confirm the firmware response for this SKU and any speakerphone-only controls. |
| WL327 | A536 | ANC headset. Baseline, runtime noise controls, Find sound and firmware-reported controls. | Confirm exact options the connected firmware advertises and any LE address differences. |
| WL527 | A533 | Adaptive ANC headset. Five-level transparency, adaptive ANC and Find sound. | Hardware validation. |
| WL727 | A530 | Adaptive ANC headset. Five transparency levels, Adaptive ANC and read-only Conversation Focus status. | Hardware validation. |
| WL127 | A53B | Headset with a distinct product profile and UI art. Baseline RACE telemetry and firmware-reported settings. | Confirm advertisement type and the actual firmware control list on a paired unit. |

Every model also shows the devices it is connected to when it reports them, and lets the user move each band's frequency and Q. Baseline means agent battery and firmware and the read-gated controls in the [protocol notes](PROTOCOL.md). Preset names follow the firmware group table, including existing custom slots. PairFree loads stored slots, applies edits live, creates Custom 1 when absent and saves an existing active slot after firmware preflight. This save covers single units and EB525 pairs with matching records and supported sample rates.

APK references include the native `p114y3.Q` enum and `H3.M.e` product switch, the Flutter `lI` enum and nine product implementations mapped at object pool `0x4B40`. These sources establish catalogue inclusion. Public materials establish the product type and advertised ANC support. [Dell Audio](https://www.dell.com/support/kbdoc/en-us/000222464/what-is-dell-audio), [Dell Pro headset guide](https://www.dell.com/en-us/learn/products/lp/audio-headset-buying-guide), [Dell WL7024 wear detection](https://www.dell.com/support/kbdoc/en-ca/000223535/microphone-muted-or-media-playback-paused-on-the-dell-wl7024).
