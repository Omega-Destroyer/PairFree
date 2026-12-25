# Technics settings by screen

The command IDs are hexadecimal. The control inventory carries menu order, numerical units, model gates and the source location for each control. The app reads current state before it offers an edit. A command table entry can exist without a visible control.

## Home
| Label | Read | Write | Model scope and behavior |
| --- | --- | --- | --- |
| Battery status | 0x0CD4, 0x0CD6 | — | All nine families. Map agent/partner result to the physical side. Headphones show one battery; values above 100 are unavailable. |
| Charging case battery level | 0x0040, 0x00F0 | — | AZ70W, AZ60, AZ40, AZ80, AZ60M2, AZ40M2, AZ100. Unsigned percent (0–100); out-of-range values are unavailable. |
| Ambient Sound Control | 0x000A | 0x000B, 0x0030 | All nine families. Send mode and both cached strengths, then commit. AZ40 shows modes 0 and 2. |
| Noise Cancelling | 0x000A | 0x000B, 0x0030 | AZ70W, A800, AZ60, AZ80, AZ60M2, AZ100, A1000. Second octet of setter after mode. Keep the current ambient level. |
| Ambient Sound | 0x000A | 0x000B, 0x0030 | AZ70W, A800, AZ60, AZ80, AZ60M2, AZ100, A1000. Third octet of setter after mode. Keep the current ANC level. AZ40 and AZ40M2 have a fixed level UI. |
| Adaptive | 0x0067 | 0x0068 | AZ100, A1000. Adaptive mode governs the manual ANC adjustment. |
| Body color | 0x0002 | — | All nine families. Device colour read on units that report it; the app also has a local body colour preference. |

## Settings
| Label | Read | Write | Model scope and behavior |
| --- | --- | --- | --- |
| Ambient mode | 0x0021 | 0x0022 | A800, AZ60, AZ40, AZ80, AZ60M2, AZ40M2, AZ100, A1000. Duplicate the selected ambient style in the two request fields. |
| Touch Sensor Noise Cancelling Settings | 0x0015 | 0x0016 | AZ70W, AZ60, AZ40, AZ80, AZ60M2, AZ40M2, AZ100. Bitmask 1 off, 2 cancelling, 4 ambient. Keep at least two modes selected. AZ40 has two outside modes. |
| Optimizing noise cancellation | 0x0038 | 0x0039, 0x000B, 0x0030 | A800, AZ60, AZ80, AZ60M2, AZ100, A1000. Raw code = 32 + 2 × dB (0 is a distinct factory-default sentinel). Setter second byte is 0 preview, 1 execute, 2 save; restore outside state after the workflow. |
| Voice guidance language | 0x0004 | 0x0005 | All nine families. Unsigned language ID. Screen filters available languages by model, region and installed guidance capabilities. |
| Auto power off | 0x0006 | 0x0007 | All nine families. Disabled uses enabled=0. A timed value uses enabled=1 and its minute count. A1000 excludes USB/analog audio playback. |
| Select voice assistant | 0x0008 | 0x0009 | All nine families. Value 2 requires the vendor Alexa setup. LE Audio forces the assistant off. Phone assistant and Google choice availability are evaluated by the app. |
| Bluetooth LED blinking | 0x0013 | 0x0014 | AZ70W, AZ60, AZ40, AZ80, AZ60M2, AZ40M2, AZ100. Single byte; first capability byte bit 2. |
| Touch sensor operations | 0x0017 | 0x0018 | AZ70W, AZ60, AZ40, AZ80, AZ60M2, AZ40M2, AZ100, A800. Single byte; visibility requires the key-enable capability. |
| Wear detection | 0x0023 | 0x0024 | A800. A800 toggle; wear3 models use always-on wear detection. Preserve the other fields. |
| Music playback | 0x0023, 0x004D | 0x0024, 0x004E | A800, AZ80, AZ60M2, AZ100, A1000. Offset 1, 0 continues and 1 pauses when removed. Preserve the other fields. |
| Touch sensor operations | 0x0023, 0x004D | 0x0024, 0x004E | A800, AZ80, AZ60M2, AZ100. Offset 2, 0 disallows and 1 allows while removed. A1000 hides this control. Preserve the other fields. |
| Resume playback if worn again within one minute | 0x004D | 0x004E | AZ80, AZ60M2, AZ100, A1000. Offset 3, 0 disabled and 1 enabled. Pause must be enabled before resume applies. |
| JustMyVoice | 0x002E | 0x002D | A800, AZ60, AZ40, AZ80, AZ60M2, AZ100. Single byte. On models with Voice Focus AI the label changes to Suppress sounds around you. |
| JustMyVoice test | — | 0x002F | A800, AZ60, AZ40, AZ80, AZ60M2, AZ100. Starts microphone check. The app also uses Android recording/playback for the trial; it is a separate workflow from the toggle. |
| Noise reduction strength for the other party | 0x0034 | 0x0035 | A800, AZ60, AZ40, AZ80, AZ60M2, AZ40M2. Normal 0, Strong 1. |
| Suppress sounds around the other party | 0x0034 | 0x0035 | AZ100. Same strength command; mode 1 enables the other-party processing. The call lifetime can clear this state. |
| Number of multi-point connections | 0x0032 | 0x0033 | A800, AZ60, AZ40, AZ80, AZ60M2, AZ40M2, AZ100, A1000. Generation 2 offers 0/1. Generation 3+ offers 0/1/2. LE Audio and spatial restrict the available counts. |
| During music playback | 0x0055 | 0x0056 | AZ80, AZ60M2, AZ40M2, AZ100, A1000. Setting is gated by the multipoint behavior capability and active multipoint. |
| During a call | 0x0057 | 0x0058 | AZ80, AZ60M2, AZ40M2, AZ100. Setting is gated by multipoint behavior and hidden on A1000. |
| Connection mode | 0x0010 | 0x0011 | All nine families. Masks 0 and 1. On compatible models the screen also has a switch for LDAC, with mask 17 for sound quality plus LDAC. Both earbuds must be online on a TWS model and LE Audio must be off. |
| LDAC | 0x0010 | 0x0011 | A1000. A1000 has a dedicated LDAC menu. Bit 4 is LDAC; mask 17 also allows AAC. On other LDAC-compatible models the toggle is part of Connection mode. The control checks both earbuds on a TWS model and requires Classic Audio. |
| Suppression of sound interruptions and delays | 0x003A | 0x003B | A800, AZ60, AZ40, AZ80, AZ60M2, AZ40M2, AZ100, A1000. Single byte, available with the audio-delay capability. |
| LE Audio Connection Settings | 0x0059 | 0x005A | AZ80, AZ60M2, AZ40M2, AZ100, A1000. Separate from the active LE profile. With an accepted change, reconnect and read 89 if needed. AZ100 warns pairing information can be cleared. A1000 follows its separate Fast Pair instructions. |
| Spatial Audio | 0x0063 | 0x0064 | AZ100, A1000. Write the first octet and preserve head tracking as appropriate. Enabling can turn LDAC off and restrict multipoint to 2. LE Audio and spatial are mutually exclusive. |
| Dolby Head Tracking™ | 0x0063 | 0x0064 | AZ100, A1000. Second octet, dependent on spatial audio being active. |
| Find headphones | — | 0x2C01 | AZ70W, AZ60, AZ40, AZ80, AZ60M2, AZ40M2, AZ100. Play sound and stop use separate flag values. Blink and ring start with 1,1 and stop with 0,0. Side 2 chooses both. |
| Select the best eartips for Active Noise Cancelling | 0x0051 | 0x004F, 0x0050, 0x0052 | AZ80, AZ60M2, AZ100. Select supported calibration, start, wait for measurement, read side scores, then stop. Keepalive applies during the longer wizard. |
| Max volume with touch and hold | 0x005C | 0x005D | AZ80, AZ60M2, AZ40M2, AZ100, A1000. One byte limit; only offered when safe maximum volume is supported and touch-and-hold volume actions are available. |
| Left and right volume balance | 0x006E | 0x006F, 0x0070 | A1000. Signed octet; negative moves toward left, positive toward right; 0 center. |
| Volume level | 0x0043 | 0x0044, 0x0048 | AZ80, AZ60M2, AZ40M2, AZ100, A1000. Offset 1 of 67 response. Preview and commit use separate stages. |
| Listen | — | 0x0047 | AZ80, AZ60M2, AZ40M2, AZ100, A1000. Empty request previews the startup sound at the current staged level. |
| Announcement when changing modes | 0x0043 | 0x0045, 0x0048 | AZ80, AZ60M2, AZ40M2, AZ100, A1000. Offset 2 of 67 response; 255 indicates unavailable. |
| Announcement when connecting a device | 0x0043 | 0x0046, 0x0048 | AZ80, AZ60M2, AZ40M2, AZ100, A1000. Read 39-byte per-device records and carry forward the six-byte reference. Code 255 is unavailable and 240 is the none sentinel. The UI gates additional prompt labels by capability. |
| Announcement when battery level is low | 0x00F0, 0x0069 | 0x006A, 0x0048 | A1000. Bulk subitem 105. Edit command 106 then commit 72. |
| Connected device | 0x0049 | — | AZ80, AZ60M2, AZ40M2, AZ100. Read NUL-padded 32-byte UTF-8 names. Display connected devices. |
| Manage connected devices (Multipoint) | 0x006C | 0x006D | A1000. Use the 40-byte records from the 5D result; match the raw six-byte reference and keep the untouched state on other records. |
| Pairing with a device other than this smartphone | — | 0x006B | A1000. Pairing start 0, stop 1. This requests a pairing window on the already selected headset. |
| Headphone information | 0x1C07, 0x00F0, 0x0061 | — | All nine families. Headphone/earbud firmware via Airoha version query. AZ100 case uses bulk item 97. |
| Audio/Sound Quality | 0x0012 | — | All nine families. Read the active codec and stream information; A1000 values 32 and 33 signify its USB and analog inputs. |
| Charging failed. | 0x0053 | — | AZ80, AZ60M2, AZ40M2, AZ100, A1000. Read the charging state per side when advertised. |
| Search | 0x2208 | 0x2200 | AZ100, A1000. Scan mode 3 starts; 0 stops. The first visit reads the existing receive state and may start a scan. Requires LE Audio enabled. |
| Nearby broadcasts | 0x2208 | 0x2201, 0x2202, 0x2203, 0x2204, 0x2209 | AZ100, A1000. Choose a received broadcaster descriptor. Select, wait for subgroup and encryption indications, accept user-entered code if needed, then play a selected subgroup. Reset clears only the BIS session. The vendor waits up to 10 seconds for selection and retries the play request at 2-second intervals while waiting for receive state. |
| One-touch Conversation Mode | 0x0019, 0x0021 | 0x0062 | AZ100. Guide 0 changes the saved configuration. After acceptance reread right touch map and ambient type. The walkthrough identifies the right single-tap assignment and changes Ambient mode to Attention. The device acknowledges selector 0 before the app reloads its actual settings. |
| Listening to high-resolution sound sources | 0x0010 | 0x0062 | AZ100, A1000. Guide 1; scope is the model gate and the device support for LDAC. |
| Connect three devices simultaneously | 0x0032 | 0x0062 | AZ100, A1000. Guide 2; requires three-device multipoint availability. |
| Suppress sounds around the other party during a call | 0x0019 | 0x0062 | AZ100, A1000. Guide 3; read back the right gesture map where supported. |
| Customize the home screen | — | — | AZ80, AZ60M2, AZ40M2, AZ100, A1000. Local app ordering of quick tiles. Selected tiles call their own underlying device setting from Home. |
| Customize touch sensor | 0x0019 | 0x001A | AZ70W, AZ60, AZ40, AZ80, AZ60M2, AZ40M2, AZ100. One map per side (0 left, 1 right); sensor 0. Preserve every non-edited slot. The incoming and on-call rows use their own menu tables and capability filters. An individual action can appear with multiple resource labels in the SDK menu declarations; use the model/capability-specific menu choices. |
| Customize touch sensor | 0x0019 | 0x001A | A800. Sensor selector is 0. Preserve every non-edited slot and read back after writing. The A800 uses map side 0. Call slots on A800 require headset call button customization. An individual action can appear with multiple resource labels in the SDK menu declarations; use the model/capability-specific menu choices. |

## Sound Enhancement
| Label | Read | Write | Model scope and behavior |
| --- | --- | --- | --- |
| 2D code | — | — | A1000. Create or scan a QR representation of a custom curve. Applying it enters the ordinary EQ preview/save flow. |
| Sound Enhancement | 0x0901 | 0x0900 | All nine families. Module u16le=0; bank at write offset 2. Available banks and order depend on the screen generation. |
| CUSTOM | 0x0901, 0x0A00, 0x0D00 | 0x0900, 0x0E03, 0x0A03, 0x0A01, 0x09FD, 0x0D01 | All nine families. Five bands gen 1–3, eight gen 4–5; fixed frequency/Q. Preview uses the vendor coefficients; save uses separate coefficient and UI NV records. See docs/technics/PROTOCOL.md. |

## Eligibility details

- **Manual ANC adjustment.** The physical slider window is −6 to +2 dB on A800 and AZ60, −4 to +4 dB on AZ80 and AZ100, and −3 to +1 dB on A1000. AZ60M2 uses −4 to +4 dB when the reported ANC customization flag is true and −6 to +2 dB otherwise. Every window uses 0.5 dB steps.
- **Announcement when connecting a device.** The control table records all nine displayed choices in the radio group's order. The additional labels need both capability and voice-guidance resource version. The None choice has its own model gate.
- **Ambient Sound Control.** AZ40 has Ambient Sound and Off. AZ40M2 has ANC with the vendor's no-level UI variant. A1000 has physical controls and its wearable behavior hides the general key editor.
- **Sound sharing.** A1000 saves custom curve shares through the Sound screen's 2D code path. The underlying band controls use the ordinary EQ edit workflow.
- **Auracast.** The screen shows Search, Stop searching, Nearby broadcasts and Receiving broadcast. Source selection temporarily moves an entry into the selected list. Broadcast state and subgroup ID come from the device.
