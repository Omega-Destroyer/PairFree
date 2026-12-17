# Motorola — settings

Labels are the English strings in Moto Buds 2.001.01.24. Values are wire bytes unless the row says phone-side. Read and write columns name command ids in `commands.json`. Model gating comes from `assets/buds_features.json` feature ids and the screen checks listed in the Evidence column.

## Settings table

| Screen | Control | Kind | Label | Read | Write | Values and range | Models and rules | Evidence |
|---|---|---|---|---|---|---|---|---|
| Home | Battery | info | Battery | pdu:5, pdu:9 |  | Three bytes left, right, case: 0xFF absent; bit7 charging flag; low 7 bits percent capped at 100. Notification 9 repeats 5. | All models | BudsProxy.k lines 1320-1345; BatteryInfo; ChargeStatus; low_battery_notification_description_text |
| More / Device details | Firmware version | info | Firmware version | pdu:0, pdu:4 |  | Profile version from 0; opcode 4 bytes 87..90 firmware version string and 91..93 hardware version bytes. | All models | HardwareInfo; BudsProxy.k opcode 4; MoreFragment; fw_current_version |
| Device details | Device Name | text | Device Name | pdu:3 | pdu:7 | Read NUL-terminated UTF-8; write UTF-8 bytes without NUL (StringsKt.s returns UTF-8). | All models | BudsDetailedInfoViewModel.Z line 2230; AndroidBudsClient.setName; BudsProxy.q(7) |
| Noise Control | anc_mode | choice | Noise Control | pdu:512 | pdu:513 | Wire two bytes mode,type. Off=00 00; Adaptive=01 01; Noise Cancellation=01 03; Transparency=02 00. Layout order Off, Transparency, Adaptive, Noise Cancellation. Read state 02 04 displays Transparency. | All models with feature 104 (all except moto buds loop) | BudsDetailFragment.setupANCSetting lines 813-822; z2 case 21 lines 355-420; BudsSession.q; NoiseConfig; layout_anc.xml |
| Noise Control | anc_type | choice | Noise Control | pdu:512 | pdu:513 | Second byte of the same two-byte ANC payload; only written in fixed pairs above. Values by mode: 00 Off (mode 0), 01 Adaptive (mode 1), 03 Noise Cancellation (mode 1), 04 Transparency read state (mode 2). | All models with feature 104 | BudsDetailFragment.setupANCSetting; BudsSession.q; NoiseConfig; z2 case 21 |
| Equalizer | equalizer | choice | Equalizer | pdu:768, pdu:769, pdu:770 | pdu:771 | 1 Brilliant treble; 2 Bass boost; 3 Vocal boost; 4 Balanced; 63 Manual; 0 Off in assistant/device-state mapping. Default Balanced 4. Reset dialog resets to preset 4 and zero gains. | All models; 5-band only XT2645-1/Violin | SoundsFragment.T lines 2807-2822; EqualizerViewModel lines 64-68; EqualizerFragment.s0 line 59; EqualizerFragment reset lines 243-338; DeviceClientImpl.F line 239 |
| Equalizer | equalizer_bands | eq | Manual | pdu:772, pdu:773 | pdu:774 | Set 63; left gain float LE; right gain float LE; band count int LE (5 or 10); each band 16 bytes type int LE default 16777216, gain float LE, frequency float LE, Q float LE default 0.75. Defaults left/right -8.0, gain 0.0, Q 0.75. 5-band frequencies 100,300,1000,3000,10000 Hz; 10-band 47,234,469,844,1313,2250,3750,5813,9000,13875 Hz. Gains clamp +/-10 dB (5 band) or +/-3 dB (10 band). | XT2645-1 / Violin uses 5 bands; other seven models use 10 bands | DeviceClientImpl parser lines 1005-1025; BudsProxy.f lines 1196-1212; BudsSession.r lines 1060-1110; EqualiserBandUnit.e/f |
| Equalizer | equalizer_reset | action | Reset |  | pdu:771, pdu:774 | Dialog text Reset all equalizer settings for this device?; positive resets preset to 4 and zero gains. | All models | EqualizerFragment lines 243-275; EqualizerViewModel.s; menu_reset_equalizer |
| Spatial Audio | spatial_audio | choice | Spatial Audio | pdu:778 | pdu:779 | 0 Off -> 00 00; 1 On -> 01 00; 2 On | Head tracking -> 01 01. Read maps (1,0)->1, (1,1)->2, else 0. | Feature 106: moto buds 2 plus, Moto Buds +, moto buds 2 ultra; Head tracking feature 107 only moto buds 2 ultra | BudsProxy parser/r SpatialAudioConfig; DolbyUtil.d; SoundsFragment lines 2911-2925; spatial_audio_content; headtracking; on_title |
| Hi-Res Mode | hi_res | toggle | Hi-Res Mode | pdu:780 | pdu:781 | 0 Off, 1 On. Enabling conflicts with Low Latency and dialog enable_hi_res turns Low Latency off; dialog hi_res_dialog_disabled warns turning off disconnects/reconnects. | Feature 109: all except moto buds loop | BudsProxy parser HiResConfig; BudsProxy.s(10,state); SoundsFragment gating; hi_res_title; enable_hi_res |
| Low Latency Mode | low_latency | toggle | Low Latency Mode | pdu:782 | pdu:783 | 0 Off, 1 On. Enabling conflicts with Hi-Res and dialog enable_low_latency turns Hi-Res off. | Feature 110: all eight models | BudsProxy parser/r case 782; BudsProxy.s(11,state); gaming_mode_title; enable_low_latency |
| Volume boost | volume_boost | toggle | Volume boost | pdu:787 | pdu:788 | 0 Off, 1 On. Visible only with feature 113 and India channel id 1 from opcode 12. | Feature 113 and India SKU: moto buds 2, Moto Buds, moto buds bass, Moto Buds +, moto buds 2 ultra, moto buds 2 fusion | BudsDetailedInfoViewModel Z/opcode 12 lines 577/949/952; BudsFeatureManager.f ordinal 10; SoundsFragment lines 437-451; volume_boost_title |
| Auto Volume | auto_volume | toggle | Auto Volume | pdu:790 | pdu:791 | 0 Off, 1 On. | Feature 111: moto buds loop | BudsProxy parser case 790; BudsProxy.s(25,state); auto_volume; auto_volume_content |
| Bass Enhancement | bass_enhancement | toggle | Bass Enhancement | pdu:796 | pdu:797 | 0 Off, 1 On. | Feature 112: all except moto buds loop | BudsProxy parser case 796; BudsProxy.s(30,state); bass_enhancement; bass_enhancement_content |
| Leakage Compensation | leakage_compensation | toggle | Leakage Compensation | pdu:799 | pdu:800 | 0 Off, 1 On. | Feature 124: moto buds 2 ultra | BudsProxy parser case 799; BudsProxy.s(42,state); leakage_compensation_title |
| Dual connection | dual_connection | toggle | Dual connection | pdu:1030 | pdu:1031 | Read two bytes support/state or special read support 1 state byte0; write two bytes support (cached or 1), state 0/1. Conflicts with Case recording and Moto AI dialogs listed below. | Feature 120: all eight models | BudsProxy.s lines 1747-1773; BudsProxy parser 1082-1113 and 1030/1039; DeviceClientImpl.D type 13; BudsDetailFragment setupDualConnectionSetting; dual_connection_subtitle |
| Case recording | case_recording | toggle | Case recording | pdu:792 | pdu:793 | 0 Off, 1 On. Shown only for feature 102 and when IoT service supports_moto_gestures plus journal or audiorecorder action support is present. Subtitle case_recording_subtitle. | Feature 102: moto buds loop | BudsFeatureManager.f ordinal 16; BudsProxy parser case 792; BudsProxy.s(27,state); CaseRecordingFragment; case_recording_title |
| In-ear Detection | in_ear_detection | toggle | In-ear Detection | pdu:1026, pdu:1028 | pdu:1027 | 0 Off, 1 On. Notification 1028 left/right in-ear status; 1037 repeats state. Content in_ear_detection_content. | Feature 116: all eight models | BudsProxy parser 1026/1037; BudsProxy.s(5,state); in_ear_detection_header; in_ear_detection_content |
| Adaptive hearing | adaptive_hearing | action | Adaptive hearing | pdu:514, pdu:519 | pdu:515 | Status read 514 byte0 state byte1 schemePresent; write 515 one byte state 1 use/start, 0 off/cancel. Dialogs: Take an adaptive hearing test / Start test / Cancel; Testing in progress; Use existing profile? / Use profile / Test again; Test failed / Try again; Result fail no-noise Got it; Adaptive hearing profile has been applied. Notification 519 byte0=1 success. | Feature 105: Moto Buds and moto buds bass | BudsDetailFragment lines 900-930 and 1630-1725; BudsDetailedInfoViewModel.S/V lines 2106-2180; BudsProxy parser 514/519; adaptive_hearing; adaptive_hearing_desc_string |
| Sound recognition | sound_recognition | toggle | Sound recognition | pdu:520 | pdu:521 | 0 Off, 1 On; support from supported-config record type 22. Description danger_detection_page_subcontent; title also use_sound_recognition. | Feature 118: moto buds 2 plus, moto buds 2 ultra | BudsDetailedInfoViewModel.M line 2022; DangerDetectionFragment; PduParser.g(37)=520/521; danger_detection_title |
| Conversation awareness | conversation_awareness | toggle | Conversation awareness | pdu:529 | pdu:530 | byte0 state 0/1; byte1 own-voice duration seconds; byte2 other-voice duration seconds. Write 1 byte if durations absent, 2 bytes if own >0, 3 bytes if both >0. Support record type 26. Description conversation_awareness_desc. | Feature 127: moto buds 2 ultra | BudsProxy parser 529/531; BudsProxy.r lines 1707-1718; BudsDetailFragment lines 944-975; PduParser.payloadToConfigs record 26 |
| Conversation awareness | conversation_awareness_own_voice_timeout | level | Own voice detection timeout | pdu:529 | pdu:530 | Wire byte1 own-voice duration seconds. UI SeekBar sb_own_voice max=3; displayed seconds clamp(progress,0,14)+6 gives choices 6,7,8,9 seconds; read maps d 6..20 to progress d-6. Write preserves byte2 other duration. Other duration maps 15->0,30->1,45->2,60->3 in UI state and is not edited by this slider. Range 6..9 seconds. | Feature 127: moto buds 2 ultra | layout_connected_device_section.xml sb_own_voice android:max=3; BudsDetailFragment lines 944-975; BudsDetailedInfoViewModel lines 1469-1485; own_voice_detection_timeout_title/desc |
| More | max_volume_protection | toggle | Maximum volume protection | pdu:523 | pdu:524 | 0 Off, 1 On. Info dialog title Soften sharp sounds, message maximum_volume_protection_info_dialog_message; off toast max_volume_protection_disabled_toast. | Feature 125: moto buds 2 ultra | BudsDetailedInfoViewModel; BudsProxy parser case 523; PduParser.g(39)=523/524; maximum_volume_protection |
| More | boost_voice_strongly | toggle | Voice enhancement | pdu:526 | pdu:527 | 0 Off, 1 On. | Feature 126: moto buds 2 ultra | BudsProxy parser case 526; PduParser.g(40)=526/527; boost_voice_strongly |
| Fit test | fit_test | action | Fit test | pdu:1025 | pdu:1024 | Write 1 start, 0 cancel; notification 1025 left,right pass/fail bytes. Result strings fit_test_pass_text, fit_test_failure_left_text, fit_test_failure_right_text, fit_test_failure_both_text; buttons start_fit_test, try_again, done. | Feature 117: all except moto buds loop | BudsDetailedInfoViewModel.Y line 2194 and listener lines 1225-1265; FitTestFragment; BudsProxy parser FitConfig; fit_test_title |
| Ring my earbuds | find_my_earbuds | action | Ring my earbuds | pdu:1038 | pdu:1029 | Write left byte, right byte: 1 ring, 0 stop. Buttons Ring left and Ring right. Warning find_my_earbuds_info and in_ear_warning_ring_buds. | Feature 121: all eight models | FindMyBudsFragment lines 150-330/388-391; BudsSession.s lines 1111-1118; BudsProxy.r FindDeviceConfig; find_my_earbuds_title |
| LE Audio | le_audio | toggle | LE Audio | pdu:1034 | pdu:1035 | Read two bytes support/state; write one byte state 0/1. Caution le_audio_enable_caution_message Please turn off LE Audio to enable this feature; switching dialog le_audio_profile_change_message_title/content; setup text le_audio_setup_confirm_bt_content. App checks Android SDK >=33 LE Audio and feature 128. | Feature 128: moto buds 2 ultra | BudsProxy parser/s LeAudioConfig; BudsDetailedInfoViewModel lines 670-687/762-779/818-835; le_audio_enable_caution_message; PduParser.g(9)=1034/1035 |
| Gestures | gestures_tap | gesture_map | Gestures | pdu:256, pdu:257 | pdu:258, pdu:260 | Payload unit, slot index, action. Variant 0 Tap slots 1 Double Tap, 2 Triple Tap, 3 Press and hold, optional 6 Long-press on both earbuds. Unit 0 left, 1 right; combined writes are sent per unit. Action table below. | Variant 0: moto buds 2, Moto Buds, moto buds bass, Moto Buds +, moto buds 2 fusion | BudsProxy toggle parser lines 318-345/1116-1125; BudsSession.t lines 1115-1128; GestureControlsFragment lines 347-360; GestureAction Companion.a; GestureRepositoryImpl.a lines 62-118 |
| Gestures | gestures_press | gesture_map | Gestures | pdu:256, pdu:257 | pdu:258, pdu:260 | Payload unit, slot index, action. Variant 1 Press slots from gestures.types: 0 Single press, 1 Double press, 2 Triple press, 3 Press and hold, 4 Up and down, 5 Side to side, 6 Long-press on both earbuds. Head-gesture slots 4/5 use Off, Accept Call, Decline call; standard slots use action table below. | Variant 1: moto buds loop, moto buds 2 plus, moto buds 2 ultra (head gestures 4/5 only loop and ultra; bass has 6 without 4/5) | BudsProxy toggle parser/serializer; BudsSession.t; GestureControlsFragment titles; GestureAction Companion.a; GestureNodControlsViewModel; GestureRepositoryImpl.a; gesture variants in buds_features.json |
| Head gestures | head_gestures | gesture_map | Head gestures | pdu:256, pdu:257 | pdu:258 | Slots 4 Up and down, 5 Side to side; actions 0 Off, 5 Accept Call, 6 Decline call; writes use primary earbud unit 0/1; subtitle gesture_nod_subtitle. | Gesture types 4/5: moto buds loop, moto buds 2 ultra | GestureNodFragment line 153; GestureNodControlsViewModel lines 63/880-1045; head_gesture_title |
| Gestures | gesture_tutorial | action | View Tutorial | pdu:259 | pdu:258, pdu:260 | Start demo 260 state 1 (stop 0); tutorial writes unit 255 at 258 {255,index,action}; notification 261 reports unit 255/index/action. Accepted pairs: action 1 index 0/1, action 5 index 4, action 6 index 5, action 7 index 3, action 18 index 6; index 2 rejected. Labels view_tutorial_title, view_tutorial_sub_title, gesture_tutorial_subtitle, btn_start_gesture_tutorials, try_again_gesture_tutorials, gesture_tutorial_exit. | Models with gestures | GestureTutorialsViewModel lines 165-172/202; BudsSession.t unit 255; BudsProxy demo state |
| Head gestures | gesture_reset | action | Reset |  | pdu:258 | Dialog reset_gesture_title / Reset / Cancel; reset writes payload {253,4,253} twice (fd 04 fd). Notification unit 253/254 triggers reset state. | Head gesture models: moto buds loop, moto buds 2 ultra | GestureNodControlsViewModel$resetGestureSettings$1$1 lines 75/87; BudsDetailedInfoViewModel reset handling line 1018; GestureControlsFragment lines 881-889 |
| Audio Share | audio_sharing | action | Share your audio | pdu:2561 | pdu:2560 | Action byte 0 disconnect/stop, 1 share/connect, 2 join; 3-byte BE broadcastId; nameLen; UTF-8 name; codeLen; code. Read status byte0 0/1/2 else -1; fields as parsed. Titles audio_share_title, as_sharer_title, audio_sharing_in_progress. | Feature 119: moto buds 2 plus, moto buds 2 ultra | PduParser.a; DeviceClientImpl.a/b/g; BudsDetailedInfoViewModel.K lines 1969-1995; BudsProxy parser audio sharing |
| Audio Share | audio_sharing_join | action | Join an audio stream | pdu:2561 | pdu:2560 | Join action byte 2 via PduParser.a(2, cfg) with broadcastId, name, code. Titles audio_join_title Join Audio Share, join_audio_title Join an audio stream, stop_sharing_message. | Feature 119: moto buds 2 plus, moto buds 2 ultra | BudsDetailedInfoViewModel.K; PduParser.a; audio_join_title; join_audio_title |
| Device details | crystal_talk | toggle | Crystal Talk |  |  | Phone-side preference: config type 22 stored in SharedPreferences crystal_talk_toggle_map and surfaced through CrystalTalkStatusProvider; no wire write path in this build (PduParser.g type 22 returns 65535). Subtitle crystalTalk_subtitle. | Feature 114: all eight models | TwsBudsInterfaceImpl lines 70-210; CrystalTalkStatusProvider; MotoBudsPreferencesManager.u line 222; PduParser.g type 22; crystalTalk_title |
| More | moto_ai | info | Moto AI |  |  | Phone-side custom AT BVRA=1 sends broadcast action com.motorola.buds.ACTION_TRIGGER_MOTO_AI in package com.motorola.motobuds; gesture action 15 invokes runtime title Moto AI / Motorola QIRA / Lenovo QIRA; no PDU opcode (config types 28/29 map 65535). | Feature 101: moto buds loop, moto buds 2 plus, moto buds 2, moto buds 2 ultra, moto buds 2 fusion | assets/buds_features.json custom_at_commands; BudsFeatureManager; GestureAction.MotoAi; PduParser.g types 28/29; moto_ai_title |
| More | ambient_sounds | choice | Ambient sounds |  |  | Phone-side playback via AmbientSoundService and AmbientSoundFragmentKt; no PDU opcode. Presets Rain, Forest, Ocean, Fire, Night, Off; timers 15/30/45/60/90. | Feature 129: moto buds 2 ultra | AmbientSoundFragmentKt; ambient_sound_title; ambient_sound_desc; feature 129 |
| More | find_hub | toggle | Find Hub |  |  | Phone-side local preference FMD_TOGGLED and launch of Google Find Hub package com.google.android.apps.adm; no wire write found. Subtitle fmd_hub_subtitle. Protocol FMD opcodes 1536/1537 have no UI caller. | Feature 115: moto buds loop, moto buds 2 plus, moto buds 2, moto buds 2 ultra, moto buds 2 fusion | FindMyDeviceFragment lines 75-90; BudsProxy parser lines 664-669; PduParser.g(24); fmd_title |

## Value and action tables

### ANC wire pairs (`anc_mode`, `anc_type`)

| App option | Wire byte0 mode | Wire byte1 type | UI order |
|---|---:|---:|---|
| Off | 0 | 0 | 1 |
| Transparency | 2 | 0 | 2 |
| Adaptive | 1 | 1 | 3 |
| Noise Cancellation | 1 | 3 | 4 |

Read state `02 04` (mode 2 type 4) is also displayed as Transparency by `z2` case 21; the UI writes only the four pairs above. The second byte meaning is mode-dependent: type 1 with mode 1 is Adaptive, type 3 with mode 1 is Noise Cancellation, type 0 or 4 with mode 2 is Transparency, type 0 with mode 0 is Off.

### Equalizer preset table

| Wire preset byte | Label | Source |
|---:|---|---|
| 0 | Off | assistant/device-state mapping only |
| 1 | Brilliant treble | SoundsFragment.T lines 2807-2822 |
| 2 | Bass boost | SoundsFragment.T |
| 3 | Vocal boost | SoundsFragment.T |
| 4 | Balanced | SoundsFragment.T; default EqualizerFragment.s0 |
| 63 | Manual | SoundsFragment.T |

### Spatial Audio state mapping

| Wire bytes | State value | Label |
|---|---:|---|
| 00 00 | 0 | Off |
| 01 00 | 1 | On |
| 01 01 | 2 | On | Head tracking |

### Gesture slots and actions

Slot indices in opcode 258 payload `{unit,index,action}`:

| Index | Variant 0 label | Variant 1 label |
|---:|---|---|
| 0 | Single Tap | Single press |
| 1 | Double Tap | Double press |
| 2 | Triple Tap | Triple press |
| 3 | Press and hold | Press and hold |
| 4 | Up and down | Up and down |
| 5 | Side to side | Side to side |
| 6 | Long-press on both earbuds | Long-press on both earbuds |

Standard action bytes (`GestureAction.Companion.a`):

| Action byte | Label | Notes |
|---:|---|---|
| 0 | Off | GestureNod off_title; GestureAction Off label resource null |
| 1 | Play / Pause | play_pause_title |
| 2 | Previous | previous_title |
| 3 | Next | next_title |
| 4 | Voice Assistant | voice_assistant |
| 5 | None | standard slots; Accept Call in head-gesture screen |
| 6 | None | standard slots; Decline call in head-gesture screen |
| 7 | Noise Control | AncOnOff |
| 8 | Noise Control | TransOff |
| 9 | Noise Control | AncTrans |
| 10 | Noise Control | AllNoise |
| 11 | Volume up | volume_up_title |
| 12 | Volume down | volume_down_title |
| 13 | Off | fallback Off |
| 14 | Off | fallback Off |
| 15 | Moto AI | runtime title Moto AI / Motorola QIRA / Lenovo QIRA |
| 16 | Off | fallback Off |
| 17 | Audio Share | audio_share_gesture |
| 18 | Launch Live translation | live_translation |

Head gesture actions (`GestureNodControlsViewModel`): 0 Off, 5 Accept Call, 6 Decline call. Defaults: press-and-hold slot 3 uses AI action 15 or Voice Assistant 4 depending on model/support; TWS allowed default list `[10,7,8,9]`, OWS single AI action; both-long slot 6 defaults to 18 Launch Live translation when Audio Share is unavailable or dynamic AT is handled, otherwise 17 Audio Share; `GestureRepositoryImpl.a` may turn off Dual connection when enforcing OWS defaults.

### Fit test result mapping

| Notification 1025 bytes left,right | Result label | Failure kind |
|---|---|---|
| 01 01 | You have a good fit on both earbuds | pass |
| failure left, pass right | Adjust the left earbud or try another ear tip size | 1 |
| pass left, failure right | Adjust the right earbud or try another ear tip size | 2 |
| both fail | Adjust both earbuds or try another ear tip size | 3 |

### Dialog and rule strings

- Low Latency vs Hi-Res: `enable_low_latency` and `enable_hi_res` explain that enabling one turns off the other; `hi_res_dialog_disabled` and `hi_res_failed_title` also shown.
- Case Recording vs Dual connection: `title_case_recording_enable_dialog` Disable Dual connection to enable Case recording; `desc_case_recording_enable_dialog` Case recording activates the buds' microphone, which conflicts with Dual connection since both paired devices can't use the mic at the same time; `title_dual_conn_enable_with_case_recording_enabled_dialog` Disable Case recording to enable Dual connection; Moto AI variants `title_dual_conn_enable_with_moto_ai_case_recording_enabled_dialog`, `title_moto_ai_enable_dialog`, `title_dual_conn_enable_with_moto_ai_enabled_dialog`.
- LE Audio vs Dual connection: `le_audio_enable_caution_message` Please turn off LE Audio to enable this feature; `le_audio_profile_change_message_title` Switching to LE Audio...; `le_audio_profile_change_message_content` Please wait about 10 seconds.
- Gesture reset dialog: `reset_gesture_title` Are you sure you want to reset gestures?; `reset_gesture_positive` Reset; `cancel_title` Cancel.
