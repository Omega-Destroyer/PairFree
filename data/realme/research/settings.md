# realme Link settings (TL family)

The labels below are the app's own English strings from `realmeHeadset/res/values/strings.xml`. The command ids are the TL inner packet ids from `PROTOCOL.md`; a notification id is a status the app parses, not necessarily the request that produced it.

| Screen | Label | Read | Write | Values | Models | Evidence |
|---|---|---|---|---|---|---|
| Device home | Battery | 0x8106 | none | count then per-device level 0..100 and charging bit | TL models | `PollCommandManager.W`; `CommandUtil.d`; `BatteryInfo`; string `headset_item_group_title_battery` |
| Device details | Product ID | 0x8103 | none | status, then 3-byte product id big-endian | TL models | `PollCommandManager.n0`; `HeadsetUtil.c`; bundled `androidConfig.modelId` |
| Device details | Capabilities | 0x8100 | none | status, then bitset; bit i enables `Protocol.b2[i]` | TL models | `PollCommandManager.l0`; `Protocol.b2` |
| Device details | MTU | 0x8101 | none | status, then 16-bit MTU big-endian | TL models | `PollCommandManager.m0` |
| Device details | Vendor ID | 0x8102 | none | status, then 16-bit vendor id big-endian | TL models | `PollCommandManager.o0` |
| Device details | Firmware version | 0x8105 | none | comma-separated device type, version type and version | TL models | `PollCommandManager.p0`; `CommandUtil.j`; `VersionInfo` |
| Device details | Language | 0x8120 | none | status, then language byte | TL models with ear language | `PollCommandManager.R`; `getEarLanguageData` |
| Device home | Wear status | 0x8109 | none | device type and flags; bit 0 in case, bit 1 in ear | TL models | `PollCommandManager.b0`; `CommandUtil.f`; `StatusInfo` |
| Noise control | Noise control | 0x810C | 0x0404 | 1 Normal/Off, 2 Transparency, 4 Mild, 8 Noise cancellation/Deep, 16 Moderate/Medium, 32 Max/Smart | TL models with noise control | `SetCommandManager.a`; `TLHeadsetConnectionImp.H6`; `SdkProtocol.NOISE_REDUCTION_VALUE`; strings `voca_main_voice_reduction_default`, `headset_voice_reduction_transparent`, `headset_noise_reduction_mode_light`, `headset_noise_reduction_mode_medium`, `headset_noise_reduction_mode_deep`, `headset_noise_reduction_mode_smart` |
| Noise control | Noise control mode switching | none | 0x0404 | 3 Normal + Transparency; 9 Normal + Noise cancellation; 10 Transparency + Noise cancellation; 11 all three | TL models with mode switching | `SetCommandManager.a`; `TLHeadsetConnectionImp.I6`; `p6`; `SdkProtocol.NOISE_REDUCTION_REDUCTION_CYCLE_VALUE` |
| Noise control | Personalized noise cancellation | none | 0x0412 | 1 On, 2 Off | TL models with personalized noise | `SetCommandManager.v`; `TLHeadsetConnectionImp.t4` setting type 29; `ItemFactory.f0`; string `headset_personalization_noise` |
| Sound | Equalizer enable | 0x810F | 0x0406 | 0 Off, 1 On for the enable form | TL models with EQ | `SetCommandManager.o`; `TLHeadsetConnectionImp.y6`; string `headset_equalizer` |
| Sound | EQ mode | 0x810F | 0x0406 | 0 Balanced, 1 Bass Boost+, 2 Bright, 3 Clear Bass | TL models with EQ presets | `SetCommandManager.n`; `TLHeadsetConnectionImp.M6`; `ItemFactory.m0`; strings `headset_sound_effect_balanced`, `headset_dynamic`, `headset_sound_effect_brightness`, `headset_pure_bass` |
| Sound | Bass Boost+ level | 0x8124 | 0x041B | min and max come from the device status; current is in that range | TL models with bass engine | `PollCommandManager.Q`; `CommandUtil.c`; `SetCommandManager.l`; `BassEngineInfo` |
| Sound | Multi bass engine | 0x812C | 0x041B | status, count, then type/min/max/value entries | TL models with multi-band bass | `PollCommandManager.S`; `CommandUtil.l`; `SetCommandManager.l` |
| Sound | Volume enhancer | 0x8110 | 0x0407 | 0 Off, 1 On | TL models with high volume | `SetCommandManager.r`; `TLHeadsetConnectionImp.D6`; string `headset_volume_strengthen` |
| Sound | Spatial Audio (3D sound) | none | 0x041E | 1 On, 2 Off | TL models with 3D sound | `SetCommandManager.x`; `SpatialAudioOpHeadset.i`; string `headset_3d_sound` |
| Sound | Custom EQ | 0x8122 | 0x0418 | action, min, max, eq id, UTF-8 name, frequency/gain bands; default 6 bands 62, 250, 1000, 4000, 8000, 16000 Hz, -6..+6 dB | TL models with custom EQ | `SetCommandManager.p`; `EqInfo`; `CustomEqInfoKt`; `CustomEqActivity`; `CustomEqViewModel` |
| Device home | Game mode | 0x810D | 0x0403 | feature 6; 0 Off, 1 On | TL models with game mode | `SetCommandManager.y`; `TLHeadsetConnectionImp.B6`; string `voca_main_game_model` |
| Device home | Dual-device connection | 0x810D | 0x0403 | feature 17; 0 Off, 1 On | TL models with dual connection | `SetCommandManager.y`; `TLHeadsetConnectionImp.w6`; string `headset_double_device_connect` |
| Device home | Power saving mode | 0x810D | 0x0403 | feature 5; 0 Off, 1 On | TL models with power saving | `SetCommandManager.y`; `TLHeadsetConnectionImp.L6`; string `headset_item_power_saving` |
| Device home | Auto play/pause | 0x810D | 0x0403 | feature 4; 0 Off, 1 On | TL models with wear detection | `SetCommandManager.y`; `TLHeadsetConnectionImp.E6`; string `headset_smart_play_pause` |
| Device home | Stereo mode | 0x810D | 0x0403 | feature 7; 0 Off, 1 On | TL speakers and stereo-capable models | `SetCommandManager.y`; `TLHeadsetConnectionImp.J6`; string `headset_party_mode` |
| Device home | Auto answer | 0x810D | 0x0403 | feature 8; 0 Off, 1 On | TL models with auto answer | `SetCommandManager.y`; `PollCommandManager.x0` feature 8; `ItemFactory.o`; string `headset_setting_auto_answer_phone` |
| Device home | Enhance voices | 0x810D | 0x0403 | feature 9; 0 Off, 1 On | TL models with voice enhancement | `SetCommandManager.y`; `TLHeadsetConnectionImp.z6`; `ItemFactory.C`; string `headset_enhance_voice` |
| Device home | Personalized hearing | 0x810D | 0x0403 | feature 11; 0 Off, 1 On | TL models with personalized hearing | `PollCommandManager.x0` feature 11; `ItemFactory.e0`; string `headset_personalization_hearing` |
| Device home | Sound quality | 0x810D | 0x0403 | feature 24; 0 Off, 1 On | TL models with high-quality sound | `SetCommandManager.y`; `TLHeadsetConnectionImp.C6`; string `headset_quality_sound` |
| Device home | Smart de-wind technology | 0x810D | 0x0403 | feature 26; 0 Off, 1 On | TL models with wind-noise control | `SetCommandManager.y`; `TLHeadsetConnectionImp.v6`; string `headset_item_Anti_wind_noise` |
| Device home | 3D sound effect | 0x810D | 0x0403 | feature 27; 0 Off, 1 On | TL models with 3D sound | `SetCommandManager.y`; `TLHeadsetConnectionImp.s6`; `ItemFactory.k`; string `headset_3d_sound` |
| Device home | Bass Boost+ switch | 0x810D | 0x0403 | feature 54; 0 Off, 1 On | TL models with virtual bass | `SetCommandManager.y`; `TLHeadsetConnectionImp.N6(...,54)`; `ItemFactory.q0`; string `headset_virtual_bass` |
| Device home | Find my phone | 0x810D | 0x0403 | feature 38; 0 Off, 1 On | TL models with find phone | `SetCommandManager.y`; `TLHeadsetConnectionImp.A6`; `HeadsetFindPhoneSettingsActivity` |
| Device home | Auto power-off | 0x8111 | 0x040A | 0 Off, 5, 10, 15, 20, 25, 30 minutes | TL models with standby timer | `SetCommandManager.k`; `TLHeadsetConnectionImp.u6`; `DeviceUtils.o`; string `headset_stone_auto_power_off` |
| Device home | Find my earbuds | none | 0x0400 | 0 Stop, 1 Start | TL models | `SetCommandManager.q`; string `headset_find_earphone` |
| Notifications | Notification capabilities | 0x8200 | 0x0200, 0x0201, 0x0202, 0x0203, 0x0205 | status, count, event ids; register or cancel one event id, or register a list | TL models | `NotificationCommandManager.b`, `c`, `a`, `v`; event ids in `NotificationCommandManager.k` |
| Button settings | Single tap | 0x8108 | 0x0401 | function 1..9, 11..13, 17, 26, 27, 31 | TL models with button settings | `SetCommandManager.s`; `ParamsConverter.r`; `ParamsConverter.A`; `KeyFunctionInfo`; string `voca_main_key_click` |
| Button settings | Double tap | 0x8108 | 0x0401 | function 1..9, 11..13, 17, 26, 27, 31 | TL models with button settings | `SetCommandManager.s`; `ParamsConverter.r`; `ParamsConverter.A`; `KeyFunctionInfo`; string `voca_main_key_double_click` |
| Button settings | Triple tap | 0x8108 | 0x0401 | function 1..9, 11..13, 17, 26, 27, 31 | TL models with button settings | `SetCommandManager.s`; `ParamsConverter.r`; `ParamsConverter.A`; `KeyFunctionInfo`; string `voca_main_key_triple_click` |
| Button settings | Touch and hold | 0x8108 | 0x0401 | function 1..9, 11..13, 17, 26, 27, 31 | TL models with button settings | `SetCommandManager.s`; `ParamsConverter.r`; `ParamsConverter.A`; `KeyFunctionInfo`; string `headset_long_one` |
| Button settings | Play/Pause | 0x8108 | 0x0401 | function 1 | TL models with button settings | `ItemFactory.f`; string `voca_setting_value_play_or_pause` |
| Button settings | Next track | 0x8108 | 0x0401 | function 2 | TL models with button settings | `ItemFactory.f`; string `voca_setting_value_play_next` |
| Button settings | Previous track | 0x8108 | 0x0401 | function 3 | TL models with button settings | `ItemFactory.f`; string `voca_setting_value_play_previous` |
| Button settings | Voice assistant | 0x8108 | 0x0401 | function 4 | TL models with button settings | `ItemFactory.f`; string `voca_setting_value_wake_audio_assistant` |
| Button settings | Noise control | 0x8108 | 0x0401 | function 5 | TL models with button settings | `ItemFactory.f`; string `voca_setting_value_voice_reduction` |
| Button settings | Switch device | 0x8108 | 0x0401 | function 6 or 13 | TL models with button settings | `ItemFactory.f`; `ParamsConverter.A`; string `voca_setting_value_device_change` |
| Button settings | Game mode | 0x8108 | 0x0401 | function 7 or 17 | TL models with button settings | `ItemFactory.f`; `ParamsConverter.A`; string `voca_setting_value_game_model` |
| Button settings | Volume up | 0x8108 | 0x0401 | function 8 or 11 | TL models with button settings | `ItemFactory.f`; `ParamsConverter.A`; string `headset_setting_value_value_volume_increase` |
| Button settings | Volume down | 0x8108 | 0x0401 | function 9 or 12 | TL models with button settings | `ItemFactory.f`; `ParamsConverter.A`; string `headset_setting_value_value_volume_reduce` |
| Button settings | AI translate conversation | 0x8108 | 0x0401 | function 26 | TL models with AI translate | `ItemFactory.f`; `KeyAction.KeyOptionValue`; string `headset_ai_translate_title` |
| Button settings | AI translate live | 0x8108 | 0x0401 | function 27 | TL models with AI translate | `ItemFactory.f`; `KeyAction.KeyOptionValue`; string `headset_ai_translate_title` |
| Button settings | AI assistant | 0x8108 | 0x0401 | function 31 | TL models with AI assist | `ItemFactory.f`; `KeyAction.KeyOptionValue`; string `headset_ai_assist` |

The per-model subset is not universal. `models.json` gives the exact `itemType` list for each model: 34 models from a bundled RUS asset and 42 from `HeadsetLocalRusConfigManager`. An integrator should show only the rows whose feature is present in that list.
