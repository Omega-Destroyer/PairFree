# realme Link settings (TL family)

The labels below are the app's own English strings from `realmeHeadset/res/values/strings.xml`. The command ids are the TL inner packet ids from `PROTOCOL.md`; a notification id is a status the app parses, not necessarily the request that produced it.

| Screen | Label | Read | Write | Values | Models | Evidence |
|---|---|---|---|---|---|---|
| Device home | Battery | 0x8106 | none | count then per-device level 0..100 and charging bit | TL models | `PollCommandManager.W`; `CommandUtil.d`; `BatteryInfo`; string `headset_item_group_title_battery` |
| Device details | Firmware version | 0x8105 | none | comma-separated device type, version type and version | TL models | `PollCommandManager.p0`; `CommandUtil.j`; `VersionInfo` |
| Device home | Wear status | 0x8109 | none | device type and flags; bit 0 in case, bit 1 in ear | TL models | `PollCommandManager.b0`; `CommandUtil.f`; `StatusInfo` |
| Noise control | Noise control | 0x810C | 0x0404 | 1 Noise cancellation, 2 Transparency, 4 Normal, 8 Mild, 16 Moderate, 32 Max | TL models with noise control | `SetCommandManager.a`; `TLHeadsetConnectionImp.H6`; strings `voca_main_voice_reduction`, `voca_main_voice_reduction_text`, `voca_main_voice_reduction_default`, `headset_voice_reduction_transparent`, `headset_noise_reduction_mode_light`, `headset_noise_reduction_mode_medium`, `headset_noise_reduction_mode_deep` |
| Noise control | Noise control mode switching | none | 0x0404 | 9 Smart, 10 Normal, 3 Transparency, 11 Noise cancellation | TL models with mode switching | `SetCommandManager.a`; `TLHeadsetConnectionImp.I6`; `p6`; `NoiseReductionInfo` |
| Sound | Equalizer | 0x810F | 0x0406 | 0 Off, 1 On for the enable form; eq id for the preset form | TL models with EQ | `SetCommandManager.o`; `TLHeadsetConnectionImp.y6`; string `headset_equalizer` |
| Sound | EQ mode | 0x810F | 0x0406 | 0 Bass Boost+, 1 Balanced, 2 Bright, 3 Dynamic | TL models with EQ presets | `SetCommandManager.n`; `TLHeadsetConnectionImp.M6`; strings `headset_virtual_bass`, `headset_sound_effect_balanced`, `headset_sound_effect_brightness`, `headset_sound_effect_dynamic` |
| Sound | Bass Boost+ level | 0x8124 | 0x041B | min and max come from the device status; current is in that range | TL models with bass engine | `PollCommandManager.Q`; `CommandUtil.c`; `SetCommandManager.l`; `BassEngineInfo` |
| Sound | Volume enhancer | 0x8110 | 0x0407 | 0 Off, 1 On | TL models with high volume | `SetCommandManager.r`; `TLHeadsetConnectionImp.D6`; string `headset_volume_strengthen` |
| Sound | Spatial Audio | none | 0x041E | 0 Off, 1 Fixed, 2 Head tracked | TL models with spatial audio | `SetCommandManager.x`; `SdkProtocol` spatial path |
| Sound | Custom EQ | 0x8122 | 0x0418 | action, min, max, eq id, UTF-8 name, frequency/gain bands | TL models with custom EQ | `SetCommandManager.p`; `EqInfo`; `CustomEqActivity`; `CustomEqViewModel` |
| Device home | Game mode | 0x810D | 0x0403 | feature 6; 0 Off, 1 On | TL models with game mode | `SetCommandManager.y`; `TLHeadsetConnectionImp.B6`; string `voca_main_game_model` |
| Device home | Dual-device connection | 0x810D | 0x0403 | feature 17; 0 Off, 1 On | TL models with dual connection | `SetCommandManager.y`; `TLHeadsetConnectionImp.w6`; string `headset_double_device_connect` |
| Device home | Power saving mode | 0x810D | 0x0403 | feature 5; 0 Off, 1 On | TL models with power saving | `SetCommandManager.y`; `TLHeadsetConnectionImp.L6`; string `headset_item_power_saving` |
| Device home | Auto play/pause | 0x810D | 0x0403 | feature 4; 0 Off, 1 On | TL models with wear detection | `SetCommandManager.y`; `TLHeadsetConnectionImp.E6`; string `headset_smart_play_pause` |
| Device home | Stereo mode | 0x810D | 0x0403 | feature 7; 0 Off, 1 On | TL speakers and stereo-capable models | `SetCommandManager.y`; `TLHeadsetConnectionImp.J6`; string `headset_party_mode` |
| Device home | Enhance voices | 0x810D | 0x0403 | feature 12; 0 Off, 1 On | TL models with voice enhancement | `SetCommandManager.y`; `TLHeadsetConnectionImp.K6`; string `headset_enhance_voice` |
| Device home | Sound quality | 0x810D | 0x0403 | feature 24; 0 Off, 1 On | TL models with high-quality sound | `SetCommandManager.y`; `TLHeadsetConnectionImp.C6`; string `headset_quality_sound` |
| Device home | Smart de-wind technology | 0x810D | 0x0403 | feature 26; 0 Off, 1 On | TL models with wind-noise control | `SetCommandManager.y`; `TLHeadsetConnectionImp.v6`; string `headset_item_Anti_wind_noise` |
| Noise control | Personalized noise cancellation | none | 0x0412 | 0 Off, 1 On | TL models with personalized noise | `SetCommandManager.v`; `TLHeadsetConnectionImp.K6`; string `headset_personalization_noise` |
| Device home | Auto power-off | 0x8111 | 0x040A | 0 Off, 5, 10, 15, 20, 25, 30 minutes | TL models with standby timer | `SetCommandManager.k`; `TLHeadsetConnectionImp.u6`; `DeviceUtils.o`; string `headset_stone_auto_power_off` |
| Device home | Find my earbuds | none | 0x0400 | 0 Stop, 1 Start | TL models | `SetCommandManager.q`; string `headset_find_earphone` |
| Button settings | Single tap | 0x8108 | 0x0401 | function 1..9 and 26, 27, 31 | TL models with button settings | `SetCommandManager.s`; `ParamsConverter.r`; `KeyFunctionInfo`; string `voca_main_key_click` |
| Button settings | Double tap | 0x8108 | 0x0401 | function 1..9 and 26, 27, 31 | TL models with button settings | `SetCommandManager.s`; `ParamsConverter.r`; `KeyFunctionInfo`; string `voca_main_key_double_click` |
| Button settings | Triple tap | 0x8108 | 0x0401 | function 1..9 and 26, 27, 31 | TL models with button settings | `SetCommandManager.s`; `ParamsConverter.r`; `KeyFunctionInfo`; string `voca_main_key_triple_click` |
| Button settings | Touch and hold | 0x8108 | 0x0401 | function 1..9 and 26, 27, 31 | TL models with button settings | `SetCommandManager.s`; `ParamsConverter.r`; `KeyFunctionInfo`; string `headset_long_one` |
| Button settings | Play/Pause | 0x8108 | 0x0401 | function 1 | TL models with button settings | `ItemFactory.f`; string `voca_setting_value_play_or_pause` |
| Button settings | Next track | 0x8108 | 0x0401 | function 2 | TL models with button settings | `ItemFactory.f`; string `voca_setting_value_play_next` |
| Button settings | Previous track | 0x8108 | 0x0401 | function 3 | TL models with button settings | `ItemFactory.f`; string `voca_setting_value_play_previous` |
| Button settings | Voice Assistant | 0x8108 | 0x0401 | function 4 | TL models with button settings | `ItemFactory.f`; string `voca_setting_value_wake_audio_assistant` |
| Button settings | Switch noise control modes | 0x8108 | 0x0401 | function 5 | TL models with button settings | `ItemFactory.f`; string `voca_setting_value_voice_reduction` |
| Button settings | Switch devices | 0x8108 | 0x0401 | function 6 | TL models with button settings | `ItemFactory.f`; string `voca_setting_value_device_change` |
| Button settings | Game mode | 0x8108 | 0x0401 | function 7 | TL models with button settings | `ItemFactory.f`; string `voca_setting_value_game_model` |
| Button settings | Volume up | 0x8108 | 0x0401 | function 8 | TL models with button settings | `ItemFactory.f`; string `headset_setting_value_value_volume_increase` |
| Button settings | Volume down | 0x8108 | 0x0401 | function 9 | TL models with button settings | `ItemFactory.f`; string `headset_setting_value_value_volume_reduce` |

The app also has in-ear detection, voice prompts, language selection, timers and AI features. Their labels are present, but this package does not give a verified write layout for every one of them; `OPEN.md` lists them as open work.
