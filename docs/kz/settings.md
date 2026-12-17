# KZ Audio settings by screen

Model rows in this package are KZ Carol and KZ Carol Pro. The JieLi RCSP path (`jieLi-rcsp`, lower-case `jieli-rcsp`) is routed for both models; the Qualcomm GAIA path (`qualcomm-gaia`, lower-case `qualcomm-gaia`) is bundled through plugin `qualcomm_re` with no model binding in the APK. Each control below records the app's own label, screen, read and write command ids from commands.json, payload layout, values or range, defaults, and evidence. Where an item remains open for a device report or recording, OPEN.md names the exact question.

## Device status / About headphones

| Setting | Label | Screen | Kind | Read | Write | Values or range | Models | Evidence |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| battery | Battery | About headphones / device status | info | rcsp:cmd_7 rcsp:sysinfo_attr_0 rcsp:cmd_193 rcsp:adv_attr_0 | none | Percent 0..100; ADV up to three battery bytes left/right/case with bit7 charging and low7 quantity; GET_SYS_INFO attr0 one byte | KZ Carol, KZ Carol Pro | Dart BatteryLevelWidget/leftBattery/rightBattery; RcspDataHandler.parsePublicData attr0; ParseHelper.parseADVInfo attr0 |
| firmware_version | Firmware version: | About headphones | info | rcsp:cmd_3 rcsp:target_attr_5 gaia_v1v2:cmd_777 | none | JieLi TargetInfo attr5 two bytes BE formatted V_major.minor.patch4; Qualcomm V1/V2 777 response firmware string after status byte | KZ Carol, KZ Carol Pro | Dart string line 992 Firmware version:; ParseHelper.parseTargetInfo case 5; V1V2QTILPlugin fetch FIRMWARE_VERSION |

## Device settings / Noise reduction control

| Setting | Label | Screen | Kind | Read | Write | Values or range | Models | Evidence |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| device_name | 名称 | Device settings | text | rcsp:cmd_193 rcsp:adv_attr_1 | rcsp:cmd_192 rcsp:adv_attr_1 | UTF-8 name in ADV attr1 LTV len=name length+1 type 0x01; write uses SET_ADV_INFO 192 | KZ Carol, KZ Carol Pro | Android resource R.string.name String #630; HandsetManager.configDeviceName type1; ParseHelper.parseADVInfo attr1 |
| noise_mode | Noise reduction | Noise reduction control | choice | rcsp:cmd_7 rcsp:sysinfo_attr_13 rcsp:sysinfo_attr_14 | rcsp:cmd_8 rcsp:sysinfo_attr_13 | Values 0 Close, 1 Noise reduction, 2 Transparency; 9-byte VoiceMode [mode][leftMax u16 BE][rightMax u16 BE][leftCurVal u16 BE][rightCurVal u16 BE]; attr14 count plus 9-byte items | KZ Carol, KZ Carol Pro | Dart lines 1171 Noise reduction, 1865 Noise reduction control, 624 Transparency, 1186/1435 Close; RcspDataHandler attr13/14; BaseManager.convertItemList |
| noise_level | Noise reduction control | Noise reduction control | level | rcsp:cmd_7 rcsp:sysinfo_attr_13 | rcsp:cmd_8 rcsp:sysinfo_attr_13 | Minimum 0, maximum 65535; unit is 16-bit unsigned big-endian level in VoiceMode leftMax/rightMax and leftCurVal/rightCurVal fields; per-mode maximum supplied by device | KZ Carol, KZ Carol Pro | RcspDataHandler.parsePublicData attr13; com.jieli.bluetooth.bean.VoiceMode.getBytes |
| noise_mode_availability | Noise reduction | Noise reduction control | info | rcsp:cmd_7 rcsp:sysinfo_attr_14 | none | attr14 count byte plus count 9-byte VoiceMode records; accepted mode ids 0,1,2; UI order for three modes [1,0,2], for two modes with first 0 [second,0] | KZ Carol, KZ Carol Pro | RcspDataHandler.parsePublicData attr14; BaseManager.convertItemList; VoiceMode.isValidMode |
| adaptive_anc | 自适应降噪 | Noise reduction control | choice | gaia_v1v2:cmd_789 | gaia_v1v2:cmd_788 | Values 0 Close, 1 Noise reduction, 2 Transparency, 3 自适应降噪, 4 activeWindNoiseCancellation; V1/V2 command 788 writes one byte ordinal; 789 response payload status byte then byte1 ordinal; accepted 0..4 | KZ Carol, KZ Carol Pro | Android resource R.string.adaptive_anc String #533, desc #534, enable_adaptive_anc_tips #784; VoiceMode enum order normal, anc, transparent, adaptiveAnc, activeWindNoiseCancellation, unknown; CustomRepositoryImpl.onInfo VOICE_MODE; V1V2QTILPlugin 789/788 |

## Equalizer

| Setting | Label | Screen | Kind | Read | Write | Values or range | Models | Evidence |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| equalizer_preset | Equalizer | Equalizer | choice | rcsp:cmd_7 rcsp:sysinfo_attr_12 rcsp:sysinfo_attr_4 | rcsp:cmd_8 rcsp:sysinfo_attr_4 | Values 0 自然, 1 摇滚, 2 流行, 3 经典, 4 爵士, 5 乡村, 6 自定义; preset block attr12 count N frequencies u16 BE plus seven mode/gain entries; SET attr4 non-dynamic data [mode][10 signed gains] | KZ Carol, KZ Carol Pro | Dart line 775 Equalizer; Android array eq_mode_list; EqCacheUtil.EQ_VALUES; CommandBuilder.buildSetEqValueCmd; RcspDataHandler attr4/12 |
| equalizer_custom | Equalizer | Equalizer | eq | rcsp:cmd_7 rcsp:sysinfo_attr_4 rcsp:sysinfo_attr_12 | rcsp:cmd_8 rcsp:sysinfo_attr_4 | Ten bands at 31,63,125,250,500,1000,2000,4000,8000,16000 Hz; signed byte gains; custom edits set mode 6; dynamic form [mode bit7][count][gains]; default flat ten zeros | KZ Carol, KZ Carol Pro | Dart line 775 Equalizer; EqCacheUtil.EQ_VALUES and DEFAULT_EQ_FREQS; EqManager.setEq/resetEq; CommandBuilder.buildSetEqValueCmd |
| qualcomm_equalizer | Equalizer | Equalizer | eq | gaia_v3_music:cmd_0 gaia_v3_music:cmd_1 gaia_v3_music:cmd_2 gaia_v3_music:cmd_4 gaia_v3_music:cmd_5 | gaia_v3_music:cmd_3 gaia_v3_music:cmd_6 | V3 feature5: state byte 0 NOT_PRESENT or 1 PRESENT; presets count+bytes; selected preset byte; set preset 0 OFF or 63 USER or other PRE_SET; band config 7-byte BandInfo freq u16 BE, Q u16 BE/4096, filter u8 0..13, gain sint16 BE/60; set gains [start][end][signed16 BE gains] gain=(int)(d*60) | KZ Carol, KZ Carol Pro | Dart line 775 Equalizer; V3MusicProcessingPlugin commands/notifications; MusicProcessingRepositoryImpl; BandInfo, Filter, PreSet, PreSetType, EQState |

## Sound effect / High and bass

| Setting | Label | Screen | Kind | Read | Write | Values or range | Models | Evidence |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| high_gain | High | Sound effect | level | rcsp:cmd_7 rcsp:sysinfo_attr_11 | rcsp:cmd_8 rcsp:sysinfo_attr_11 | Minimum -2147483648, maximum 2147483647; unit signed 32-bit big-endian integer in attr11 bytes 4-7; wrapper default -12 with no Java bound | KZ Carol, KZ Carol Pro | Dart line 1295 High; Android resource high_tone String #1291; CommandBuilder.buildSetHighAndBassCmd; RcspDataHandler attr11 |
| bass_gain | 低音 | Sound effect | level | rcsp:cmd_7 rcsp:sysinfo_attr_11 | rcsp:cmd_8 rcsp:sysinfo_attr_11 | Minimum -2147483648, maximum 2147483647; unit signed 32-bit big-endian integer in attr11 bytes 0-3; wrapper default -12 with no Java bound | KZ Carol, KZ Carol Pro | Android resource low_tone String #1290; CommandBuilder.buildSetHighAndBassCmd; RcspDataHandler attr11 |
| qualcomm_audio_effect | Sound effect switch | Sound effect | list | gaia_v1v2:cmd_853 | gaia_v1v2:cmd_852 | One integer byte forwarded to V1/V2 command 852; fetch 853 returns status byte then byte1 value | KZ Carol, KZ Carol Pro | Dart lines 1023 Sound effect switch, 631 Standard sound effects, 355 Bass enhancement, 767 Vocal enhancement, 1087 High resolution; V1V2QTILPlugin AUDIO_EFFECT |
| qualcomm_audio_info | Sound quality selection | Sound quality selection | list | gaia_v1v2:cmd_815 | gaia_v1v2:cmd_814 | One integer byte forwarded to V1/V2 command 814; fetch 815 returns status byte then byte1 value | KZ Carol, KZ Carol Pro | Dart line 633 Sound quality selection; V1V2QTILPlugin AUDIO_INFO; CustomRepositoryImpl.onInfo AUDIO_INFO |

## Volume and prompt tone

| Setting | Label | Screen | Kind | Read | Write | Values or range | Models | Evidence |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| volume | Volume setting | Volume | level | rcsp:cmd_7 rcsp:sysinfo_attr_1 | rcsp:cmd_8 rcsp:sysinfo_attr_1 | Minimum 0, maximum 255; unit unsigned volume byte 0..255; GET_SYS_INFO mask 0x00000002; device max volume in TargetInfo powerup attr1 third byte; volume sync flag attr1 byte3 bit0 | KZ Carol, KZ Carol Pro | Dart line 477 Volume setting; CommandBuilder.buildGetVolumeCmd mask 2; RcspDataHandler attr1; MethodChannelImpl.setMainVolume |
| prompt_tone | Prompt tone | Prompt tone | toggle | gaia_v1v2:cmd_801 | gaia_v1v2:cmd_800 | Values 0 Close, 1 Open; V1/V2 command 800 one byte 1/0; 801 response status byte then byte1 bool | KZ Carol, KZ Carol Pro | Dart line 948 Prompt tone; V1V2QTILPlugin VOICE_HINT 801/800; CustomRepositoryImpl.onInfo VOICE_HINT |
| hint_volume | Prompt tone | Prompt tone | level | gaia_v1v2:cmd_825 | gaia_v1v2:cmd_824 | Minimum 0, maximum 255; unit unsigned byte 0..255 passed unchanged from MethodCallHandlerImpl; fetch 825 returns status byte then byte1 value | KZ Carol, KZ Carol Pro | Dart HintVolume key; MethodCallHandlerImpl fetchHintVolume/setHintVolume; V1V2QTILPlugin HINT_VOLUME 824/825 |
| language_settings | Language Settings | Language Settings | list | gaia_v1v2:cmd_851 | gaia_v1v2:cmd_850 | One integer byte forwarded to V1/V2 command 850; fetch 851 returns status byte then byte1 language code; Dart labels include English and Chinese | KZ Carol, KZ Carol Pro | Dart lines 657 Language Settings, 568 Language, 1557 English, 985 Chinese; MethodCallHandlerImpl setHintLanguage/fetchHintLanguage; V1V2QTILPlugin HINT_LANGUAGE 850/851 |

## Button settings / Touch controls

| Setting | Label | Screen | Kind | Read | Write | Values or range | Models | Evidence |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| button_settings | Headphone button customization | Button settings | gesture_map | rcsp:cmd_193 rcsp:adv_attr_2 | rcsp:cmd_192 rcsp:adv_attr_2 | Slots Left key_num 1 byte0 and Right key_num 2 byte0; actions 1 Single Tap Setting byte1 and 2 Double Tap Setting byte1; function byte2 values 0 None, 3 Previous Track, 4 Next Track, 5 Play/Pause, 6 Answer Call, 7 Hang Up, 8 Call Back, 9 Volume Up, 10 Volume Down, 11 Take Photo (ac697x omits 11) | KZ Carol, KZ Carol Pro | Dart lines 944 Button settings, 2053 Headphone button customization, 772 Headphone button function; bundled ac693x/ac697x headset assets; ParseHelper.parseADVInfo attr2; HandsetManager attr2 |
| qualcomm_key_setting | Button settings | Button settings | list | gaia_v1v2:cmd_779 | gaia_v1v2:cmd_778 | Raw byte array forwarded to V1/V2 command 778; fetch 779 returns status byte then remaining bytes | KZ Carol, KZ Carol Pro | Dart line 944 Button settings; MethodCallHandlerImpl setKeySetting/fetchKeySetting; V1V2QTILPlugin KEY_SETTING 778/779 |

## Work mode / Find / Playback

| Setting | Label | Screen | Kind | Read | Write | Values or range | Models | Evidence |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| work_mode | Game mode | Game mode | choice | rcsp:cmd_193 rcsp:adv_attr_5 | rcsp:cmd_192 rcsp:adv_attr_5 | Values 1 Normal Mode, 2 Gaming Mode; ADV attr5 one byte; SET_ADV_INFO 192 writes attr5 | KZ Carol, KZ Carol Pro | Dart line 1373 Game mode; bundled work_mode table; MethodChannelImpl.setWorkMode attr5; ProductUtil.getWorkModeName |
| qualcomm_game_mode | Game mode | Game mode | toggle | gaia_v1v2:cmd_787 | gaia_v1v2:cmd_786 | Values 0 Close, 1 Open; V1/V2 786 one byte bool; 787 response status byte then byte1 bool | KZ Carol, KZ Carol Pro | Dart lines 1373 Game mode, 1186 Close, 1597 Open; V1V2QTILPlugin GAME_MODE 786/787; CustomRepositoryImpl.onInfo |
| find_device | Find headphones | Find headphones | action | none | rcsp:cmd_25 | SearchDevParam 6 bytes [type][op][timeout u16 BE][way][player]; start type 1 op 1 timeout 60 way from playFlag or 0 player 0; stop type 2 op 0 zeros; success rings locally 60000 ms | KZ Carol, KZ Carol Pro | Dart lines 1782 Find headphones, 224 Play Sound; CommandBuilder.buildSearchDevCmd; CmdManager.playSound; RingHandler.playAlarmRing |
| qualcomm_find_device | Find headphones | Find headphones | action | gaia_v1v2:cmd_819 | gaia_v1v2:cmd_818 | One integer byte forwarded to V1/V2 command 818; fetch 819 returns status byte then byte1 value | KZ Carol, KZ Carol Pro | Dart line 1782 Find headphones; MethodCallHandlerImpl setFindDevice/fetchFindDevice; V1V2QTILPlugin FIND_DEVICE 818/819 |
| qualcomm_playback | Pause/play | Music playback | list | gaia_v1v2:cmd_805 gaia_v1v2:cmd_848 | gaia_v1v2:cmd_802 gaia_v1v2:cmd_803 gaia_v1v2:cmd_804 | Empty payload commands 802 previous song, 803 next song, 804 play/pause; fetch 805 and 848 return status byte then byte1 1 playing else 0 | KZ Carol, KZ Carol Pro | Dart lines 644 Pause/play, 690 Pause, 339 Previous song, 260 Next song; MethodCallHandlerImpl lastSong/nextSong/playOrPause/fetchMusicState/fetchPlayState; V1V2QTILPlugin 802-805, 848 |
| qualcomm_call_control | Call adjustment | Call adjustment | list | none | gaia_v1v2:cmd_849 | One integer byte forwarded to V1/V2 command 849; no GET command in V1/V2 plugin | KZ Carol, KZ Carol Pro | Dart line 245 Call adjustment; MethodCallHandlerImpl setControl; V1V2QTILPlugin SET_CONTROL 849 |

## Microphone / In-ear / LED / Dual connection

| Setting | Label | Screen | Kind | Read | Write | Values or range | Models | Evidence |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| mic_channel | 麦克风 | Mic channel | choice | rcsp:cmd_193 rcsp:adv_attr_4 | rcsp:cmd_192 rcsp:adv_attr_4 | Values 1 Automatic, 2 Always Left Ear, 3 Always Right Ear; ADV attr4 one byte; SET_ADV_INFO 192 writes attr4 | KZ Carol, KZ Carol Pro | Android resource mic String #943; bundled mic_channel table; MethodChannelImpl.setMic attr4; ProductUtil.getMicChannelName |
| in_ear_detection | 入耳检测 | In-ear detection | info | rcsp:cmd_193 rcsp:adv_attr_8 | none | ADV attr8 value byte option id looked up in product config; parser case 8 reads outer LTV length byte paramData[0] instead of value byte | KZ Carol, KZ Carol Pro | Android resource in_ear_check String #863; ParseHelper.parseADVInfo case 8; ProductUtil.getInEarCheckOption |
| led_settings | 闪灯设置 | LED settings | info | rcsp:cmd_193 rcsp:adv_attr_3 | none | Repeated pairs [scene][effect]; scenes 1 Unpaired, 2 Disconnected, 3 Connected plus soundbox 4..7; effects 0 All Off, 1 Solid Red Light, 2 Solid Blue Light, 3 Red Light Flashing, 4 Blue Light Flashing, 5 Alternate Fast Flash of Red and Blue Lights, 6 Alternate Slow Flash of Red and Blue Lights | KZ Carol, KZ Carol Pro | Android resource light_settings String #876, light_frequency #900; ParseHelper.parseADVInfo attr3; bundled led_settings scenes/effects |
| dual_connection | Dual device connection | Dual device connection | toggle | gaia_v1v2:cmd_806 | gaia_v1v2:cmd_807 | Values 0 Close, 1 Open; V1/V2 807 one byte bool; 806 response status byte then byte1 bool | KZ Carol, KZ Carol Pro | Dart lines 780 Dual device connection, 1186/1435 Close, 1597 Open; V1V2QTILPlugin CARRY_TWO_DEVICES 806/807; CustomRepositoryImpl.onInfo |

## What PairFree builds (2026-12-17)

`data/kz/rows.json` holds the words and choices of these rows; the settings below are built by `KzJieLiTalk`, `KzGaiaTalk` and their equalizers. Nothing has been tried on a device.

| Screen | Row keys | Protocol and commands | Notes |
| --- | --- | --- | --- |
| Home | `kz_noise_level` | JieLi attr13 (GET_SYS_INFO 0x2000, SET_SYS_INFO attr13) | Level 0..per-ear max from the current VoiceMode; written as leftCur/rightCur. |
| Home | `kz_noise_close`, `kz_noise_anc`, `kz_noise_transparency` | JieLi GET_ADV_INFO attr10 (read), SET_ADV_INFO attr10 (write) | Toggles over enabled modes; at least two modes stay on (disabled or refused otherwise); written as the 4-byte BE bitmask built by HandsetManager.setSelectedVoiceModes. The research table listed only attr14/attr13 for noise mode. |
| Home | `kz_noise_mode` | GAIA v1/v2 789 read, 788 write | Choice off, anc, transparency, adaptive, wind (the app's ordinal 0..4); read 789, write 788. Shared ANC_MODE shows values 0..2. |
| Sound | `kz_high`, `kz_bass` | JieLi GET_SYS_INFO 0x800, SET_SYS_INFO attr11 | Signed levels limited to -12..12 (the app's default; the Java wrapper has no bound). Data is bass int32 BE then high int32 BE. |
| Sound | `kz_volume` | JieLi GET_SYS_INFO 0x2 / SET_SYS_INFO attr1; target attr1 max | Level 0..100 from the max volume the target info reports (255 before it does). |
| Sound | Equalizer (`KzJieLiEq`) | JieLi GET_SYS_INFO 0x1010, SET_SYS_INFO attr4, attr12 read | Ten bands (attr12 frequencies when reported, else the app's cache), presets 0..6 (Natural, Rock, Pop, Classical, Jazz, Country, Custom) using attr12 gains when reported or the app's cached curves, custom curve mode 6 with ten signed bytes; read back 0x1010 after writes. Not confirmed; not restored on connect. |
| Sound | Equalizer (`KzGaiaEq`) | GAIA v3 MUSIC 0,1,2,3,4,5,6 and notifications 0,1,2 | Bands from BandInfo (frequency, Q, filter shown read-only), presets Off, Custom (USER 63) and `Preset N`, custom gains written with command 6 as signed 16-bit BE `(dB*60)` and read back with command 5. 0.5 dB steps, ±12 dB screen range (inferred; see OPEN.md). |
| Sound | `kz_hint_volume` | GAIA v1/v2 825 read, 824 write | Level 0..255 one byte. |
| Controls | `kz_key_left_single`, `kz_key_left_double`, `kz_key_right_single`, `kz_key_right_double` | JieLi GET_ADV_INFO attr2, SET_ADV_INFO attr2 | One choice per side/action triple the earbuds report; functions 0,3..11 from the bundled table, function 255 as noise control, unknown values as `function_N`; written as triples `[keyNum][action][function]`. |
| Controls | `kz_previous`, `kz_next`, `kz_play_pause` | GAIA v1/v2 802/803/804 (empty payload); read 805 and 848 | Actions on the Controls tab; state shown read-only as `kz_playback_state`. |
| Controls | `kz_find` | JieLi opcode 25 start/stop; GAIA v1/v2 818 write, 819 read | Action; JieLi sends SearchDevParam type 1 start / type 2 stop (60 s timeout); GAIA sends 1 start / 0 stop (inferred value; see OPEN.md). |
| Device | `kz_device_name` | JieLi GET_ADV_INFO attr1, SET_ADV_INFO attr1 | Text up to 20 UTF-8 bytes; written without the app's immediate/reboot path. |
| Device | `kz_mic_channel` | JieLi attr4 | Choice automatic, left, right (1, 2, 3). |
| Device | `kz_led_unpaired`, `kz_led_disconnected`, `kz_led_connected` | JieLi attr3 read only | Effects 0..6 from the bundled table; no LED write in the app's wrapper. |
| Device | `kz_in_ear_detection`, `kz_language`, `kz_charging_left`, `kz_charging_right`, `kz_charging_case` | JieLi attr8, attr9, attr0 read only | Read-only information rows; in-ear reads the value byte (the app reads the length byte; inference). Charging shows the bit 7 of each battery byte. |
| Device | `kz_prompt_tone` | GAIA v1/v2 801 read, 800 write | Toggle (0 close, 1 open). |
| Device | `kz_playback_state` | GAIA v1/v2 848 (else 805) read | Read-only information: playing or paused. |
| Device | `kz_language` (GAIA) | not built | GAIA v1/v2 850/851 integer values are not mapped in the app; see OPEN.md (`kz-gaia-v12-language`). |
| Device | Game mode | Shared GAME_MODE | JieLi attr5 work mode 1 normal/2 gaming (GET_ADV_INFO/SET_ADV_INFO); GAIA v1/v2 787/786 (0/1). |
| Device | Dual connection | Shared MULTIPOINT | GAIA v1/v2 806/807 (0/1); not exposed by the app's JieLi wrapper (attr27 SDK-only). |
| Device | Device information | Shared FIRMWARE_VERSION | JieLi target attr5 `V_major.minor.patch4`; GAIA v1/v2 777 text; GAIA v3 BASIC command 5 application version. |
