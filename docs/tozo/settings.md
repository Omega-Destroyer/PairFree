# TOZO App Settings by Screen

| Screen | Label | Read / Write | Values / Range | Models |
|---|---|---|---|---|
| Home | Battery | `0002` / — (notify `200E`) | 1 byte single % or 2 bytes `[left %, right %]` (0–100) | all |
| Home | Connection Status | `0031` / — (notify `200D`) | 1 or 2 bytes per-earbud connection state | all |
| Noise Control | Noise Cancellation / Mode | `0030` / `1004`, `1005`, `1007`, `1008`, `100E`, `1011` (notify `2030`) | `0` Normal Mode (written via `1004 00`), `1` Noise Cancellation (`1004 01`), `2` Transparency Mode (`1005 01`), `3` Reduce Wind Noise (`1007 01`), `4` Leisure Mode (`1008 01`), `5` Custom pattern (`100E 01`), `6` Adaptive Mode (`1011 01`) | `isSupportNoiseReduce` (80 marks) |
| Noise Control | Custom pattern | `000F` / `100F` (notify `2019`) | UI `1..10` step (`AncConvertAdapter`: `TOZO` = `level * 2` -> `2..20`; `X1` = `\|level * 2 - 22\|`; `AIROHA` = `level * 2 - 22`). Recorded on `0D0E` fw `0.0.69` even though hidden in app UI. | `isSupportANC_V1` |
| Noise Control | Remember my settings | `0012` / `1012` (notify `2023`) | `0..6` (same mode table as active ANC mode) | `isRememberType` |
| Spatial Audio / 3D Effect | Spatial Audio | `0013` / `1013` (notify `2017`) | `0` Ordinary / Music Mode, `1` Spatial Audio / Movie sound effect, `3` Head Tracking (`isSupportHeadTrack` models only) | `isSupprotEffect3D` |
| Sound / EQ | Custom EQ & 32 Presets (10-band) | `000B` / `100B` (reset `100C`, notify `2012`) | 10 bands `[20, 50, 100, 200, 400, 800, 1600, 3200, 6400, 12800]` Hz; gain in `0.1 dB` signed byte, Q in `0.1` byte, + `isSave` byte. All 32 TOZO EQ presets (`Standard`, `Bass +`, ..., `R&B`) are hardcoded 10-band curves in `DeviceValueContainer` written via `100B` (`EQ_V1`/`EQ_V2`) or `1018` (`EQ_V3`/`Senior EQ`). | all |
| Sound / EQ | Senior EQ | `0018` / `1018` (notify `201F`) | `N * 4` bytes `[freq_LE16 (2B), gain_0.1dB (1B), raw_q (1B)]` (`parseSeniorEqGain` reads Q raw; `base_q_senior` is all `0.0f`; `1018` write has 1-byte `isSave` prefix) | `isSupportSeniorEq` / `isSupportEQ_V3` |
| Touch Control | Touch Control (`V1`–`V14`, `V7NEW`, `V9NEW`) | `0003` / `1003` | 10 bytes: left `[single, double, triple, long, 0]` + right `[single, double, triple, long, 0]`; actions `0..12` including `9` (`PASS_THROUGH` -> `"Switch modes"`). Full per-version UI lists & defaults in `controls.json`. | `isSupportTouch` (196 marks) |
| Device Settings | Game Mode | `0006` / `1006` (notify `200F`) | `0` Off, `1` On | `isSupportGame` (105 marks) |
| Device Settings | In-ear Detection | `0016` / `1016` (notify `201E`) | `0` Off, `1` On | `isSupportWearDetection` (15 marks) |
| Device Settings | Dual-Device Connection | `0025` / `1025` (notify `201C`) | `0` Off, `1` On (disabled when LDAC is on) | `isSupportDualDeviceConnection` (21 marks) |
| Device Settings | LDAC | `0029` / `1029` (notify `2020`) | `0` Off, `1` On (disables Dual-Device & Head Tracking; restarts earbuds — offered behind confirmation, not never-send) | `duelDeviceAndLDAC` (28 marks) |
| Device Settings | Volume Balance | `0026` / `1026` (notify `201D`) | `0..11` integer steps. Recorded on `0D0E` fw `0.0.69` even though hidden in app UI. | `isSupportVoiceBalance` (53 marks) |
| Device Settings | Firmware Version | `0001` / — | 3 bytes (`x.y.z`) or 6 bytes (`left`, `right`) | all |
| Find My Earbuds | Find My Earbuds | — / — | Phone-side `MediaPlayer` + `AudioManager` tone over Bluetooth A2DP (`FindDeviceActivity`, no BLE command) | `isSupportFindDevice` |
| Water Drainage | Water drainage for earbuds | — / — | Phone-side `MediaPlayer` 30s drainage tone over Bluetooth A2DP (`EarphoneDrainageActivity`, no BLE command) | `isSupportDrain` |
| Media Control | Player Operate | — / `1027` | `1` Pause, `2` Play, `3` Prev, `4` Next, `5` Seek Back, `6` Seek Fwd, `7` Vol -, `8` Vol + (`DeviceCommandHandler`) | `isSupportAudioControl` |
| Spatial / Head | Head Tracking & Action | `0015` / `1014`, `1015`, `1017` (notify `2016`, `201A`) | `1014` center calibration; `1017` angle stream (`2016`: 5B pitch/yaw/roll); `0015`/`1015` head call control | `isSupportHeadTrack` / `isSupprotEffect3D` |
| Voice Control | Wake Word & Voice Control | `002A`, `002B` / `102A`, `102B` (notify `2021`) | `002A`/`102A` wake-up toggle (`0`/`1`); `002B`/`102B` 3-byte voice control flags | `isSupportAi` |
| Cervical Spine | Posture Monitoring | `002C` / `102C` (notify `2024`, `2025`) | `enable` (1B) + threshold/interval LE16 (2B); `2025` angle stream | `isSupportCervicalSpineHealth` |
| Ear Fit Test | Ear Fit Test | — / `102D`, `102E` (notify `2027`) | Pre-start, start, and 1 or 2 byte fit result | `isSupportFit` |
| Smart Charging Box | Box Screen, Clock, Language & Wallpaper | `0101`–`010D` / `1103`–`110D` (notify `2101`–`2109`) | Battery (`0102`, notify `2106`), brightness (`0104`/`1104`, notify `2103`), duration LE16 s (`0105`/`1105`, notify `2104`: V1 `5/30/60/300`, V2 `10/30/60/300`), language (`0106`/`1106`, notify `2105`: `0..9` V1, `0..12` V2), wallpaper (`0107`/`1107`, notify `2102`), time (`1103`: `[yr-2000, mo, day, hr, min, sec]`), time format (`010D`/`110D`, notify `2109`: `0`=24h, `1`=12h) | `isChargingBox` |
