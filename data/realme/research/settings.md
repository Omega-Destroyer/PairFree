# Settings by app screen

| Screen/label | Read | Write | Layout/value meaning | Models |
|---|---|---|---|---|
| Earbud settings / Noise control | `010C`, `010D` | `0404` | Ear/type and mode or level fields; model-specific values | model-dependent |
| Equalizer / EQ mode | `0504` | `0406` | Preset/mode byte | model-dependent; preset table server/model-specific |
| Equalizer / Equalizer | `0122`, `0506` | `0418` | Operation, signed min/max, EQ id, name, bands, frequencies, signed gains | model-dependent |
| Earbud settings / Game mode | `010D` | `0403` | Feature id + 0/1 | model-dependent |
| Earbud settings / Dual-device connection | `010D` | `0403` | Feature id + 0/1 | model-dependent |
| Earbud settings / Triple-device connection | `010D` | `0403` | Feature id + 0/1 | model-dependent |
| Personalization / Gesture operation | `0108` | `0401` | Four-byte key record: ear/button/action/function | model-dependent |
| Earbud settings / Earbuds in/out | `0109` | notification | Ear-role wear status | TWS models |
| Earbud settings / Find my earbuds | none | `0400` | 0 stop, 1 start on model-dependent implementations | model-dependent; user action only |
| Earbud settings / Spatial Audio | `012A` | `0422` | Spatial mode/type byte; raw mode table is not recovered | model-dependent |
| Sound effect / Hi-Res mode | `010D` | `0403` | Feature id + 0/1; may reconnect the earbuds | model-dependent |
| Hearing test / Hearing test | `0116` | `040D`, `040E` | Tone and audition/save layout; earbuds generate curves | model-dependent |
| Personalized noise cancellation | `011A` | `0412` | Action byte and ear-canal test data | model-dependent |
| Stereo mode | app pairing flow | legacy/speaker branch | Speaker left/right pairing | speaker models |
| Auto power-off | none fully recovered | none fully recovered | Interval and units not recovered | speaker/legacy model-dependent |

Exact app English labels are preserved in `controls.json`; model-specific enum tables remain open until the server whitelist or a device recording supplies them.
