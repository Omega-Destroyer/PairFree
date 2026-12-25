# EPOS — settings

The labels are the English strings of EPOS Connect 2.5.0. Each row's commands, values and evidence are in `data/epos/research/controls.json`.

| Screen | Control | Kind | Values | Read / write (app's command names) |
|---|---|---|---|---|
| Home | Battery and charging | info | percent, charging state | GetBatteryPercent, GetChargingStatus, or GetLevelAndState (ADAPT E1, IMPACT 400) |
| Firmware Version | Firmware | info | three numbers | GetSwVersion |
| ANC and TalkThrough | ANC, TalkThrough, Off | choice | 0 off, 1 ANC, 2 TalkThrough | ANC_GetModeEx / ANC_SetModeEx |
| ANC and TalkThrough | ANC Level, TalkThrough Level | choice | Low, Medium, High | ANC_Get/SetAdjustableANCLevel, Get/SetAdjustableHearThroughLevel |
| ANC and TalkThrough | Adaptive | toggle | | GetAdaptiveANCStatus / EnableDisableAdaptiveANC |
| ANC and TalkThrough | Disable TalkThrough in Calls | toggle | | GetDisableHearThroughInCallStatus / DisableHearThroughInCall |
| Noise Cancellation | switch state, amount | choice, level | Off, On, Adaptive; 0 to 7 | Get/SetAdaptiveNoiseCancelationState, Get/SetAdaptiveNoiseCancelationLevel |
| Equalizer | preset | choice | Neutral, Club, Movie, Speech, Director | GetPreset / SetPreset |
| Home (ADAPT E1) | preset | choice | EPOS Signature, Voice Enhancement, Bass Boost, Treble Boost, Bass & Treble Boost | GetPreset / SetPreset |
| Adjustments (Director) | Boost, Spatial, Reverb, Dynamic Loudness Compensation | choice, toggle | see controls.json | Get/SetEQMode, VirtualSpeakerPosition, Reverb, DLC (each with the number 4) |
| Sidetone | Sidetone | level | 0 to 100 percent | GetSideToneGain / SetSideToneGain |
| Settings | Call Enhancement | toggle | | GetExternalisation / SetExternalisation |
| Settings | Incoming speech clarity, Call Volume Normalizer | toggle | | Get/SetSpeechEnhancement, GetNormalizer / EnableDisableNormalizer |
| Audio Limiter | Audio Limiter | choice | Off, EU/US, AU | GetVolumeLimiter / SetVolumeLimiter |
| Media Mode | Media Mode | choice | Focused, Dynamic | GetInterruptMusicState / SetInterruptMusicState |
| Tone & Voice Prompts | prompts | choice | by product: Off, Tones, Voice; Voice, Tones; Do not disturb, Voice and tones | GetAudioPromptsMode / SetAudioPromptsMode |
| Tone & Voice Prompts | No Prompts During Calls, Out of Range Warning | toggle | | Get/EnableDisableProductSoundsDuringCall, Get/SetPreLinklossNotificationSupport |
| Voice Prompt Language | language | choice | English, German, French (ADAPT E1, IMPACT 500 and 400), plus Spanish, Chinese, Japanese, Korean | GetVpLanguage / SetVpLanguage |
| Settings | Talk While Muted | toggle | | Get/SetTalkWhileMuteLedIndication |
| Busylight | Busylight | choice | Auto, On, Off | Output_Get/SetBusyLightControl |
| Call Settings | Boom arm and wear detection, answer and mute | toggle | | GetBoomArmMMIActionState / ConfigureBoomArmMMIAction, ConfigureMMI |
| Smart Pause | Smart Pause | toggle | | ConfigureMMI (kind 2) |
| Auto Power Off | Auto Power Off | choice | Off, 30 min (read), 1 h, 2 h, 6 h | GetAutoPowerOffTimerStatus and Value / EnableDisableAutoPowerOffTimer, SetAutoPowerOffTimerValue |
| Settings | Bluetooth Multipoint, Voice Assistant | toggle | | GetMultipointConnectionInSco / Set, GetVoiceAssistantMode / Set (3 is Alexa) |
| Boom Arm Side | Boom Arm Side | choice | right 0, left 1 | GetBoomArmPlacement / SetBoomArmPlacement |

The app also has Restore to default, Clear Pairing List and firmware update screens. PairFree does none of them.
