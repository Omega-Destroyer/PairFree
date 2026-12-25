# Shokz app 6.3.0 (cn.com.aftershokz.app, versionCode 269): findings, 2026-12-24

Research only, outside the repo. The packed Java has now been recovered and read, so this replaces the earlier version of this file.

Status words: `read` (code or resource shows it), `inferred` (reasoned, with from what), `recorded` (a user's report), `GB` (Gadgetbridge, AGPLv3, facts only). Nothing was tried on a device by us. No vendor server was contacted and no key or credential is recorded. No prompt-injection text was seen.

## 0. How the Java was recovered

The app is packed with NetEase Yidun (`classes.dex` is a 56 KB wrapper, the code is encrypted in `assets/nedata.db`).

- Own emulator only: AVD `PairFreeShokz` (created under this folder with its own `ANDROID_AVD_HOME`, android-30 google_apis x86_64, port 5590, no window). No emulator was running before; the existing AVDs were not touched. It was stopped and its AVD deleted afterwards.
- Network off before install: airplane mode, all interfaces down (ping: unreachable), and an iptables reject for the app's uid. The app made no requests.
- One change to the installed app, not to the APK: the packer picks `libnesec-x86.so` on any x86 device, which a translated arm64 process cannot load, so as root `libnesec.so` was copied over `libnesec-x86.so` in the installed lib folder.
- The packer decrypted the dex; Android's verifier then rejected the first one ("outs_size > registers_size") and the app crashed before any screen. No account, terms, permissions or personal details were involved. The process was stopped (SIGSTOP) and its memory read from `/proc/<pid>/mem`.
- Five dex files with valid checksums were carved (`dex/`, 9507 + 8410 + 7078 + 7088 + 9161 classes) and decompiled with jadx (`jadx/`, 235 of 12225 classes with decompile errors). Raw memory copies were deleted.

Also read: the Dart half (`bl/`, Blutter), resources and layouts, assets, the native libraries, Gadgetbridge commit 02d33e3 (`service/devices/shokz`, `devices/shokz`), issues #217 and #488, `data/wishlist.json`, `data/completeness.json` (no Shokz entry).

Java paths below are under `jadx/sources/`; `CDU` = `cn/com/aftershokz/app/util/common/DeviceTypeUtil.java`, `CMD` = `.../common/CommonDeviceSppCmdUtil.java`, `NEW` = `.../common/CommonDeviceDataUtilNew.java`, `mod:x` = `com/shokz/android/module/product/x`.

## 1. Transport and protocol families

- **Classic RFCOMM only** for control: `createRfcommSocketToServiceRecord(uuid)` with the model's UUID, then 500 ms before the first write (`cn/com/aftershokz/app/util/SPPConnect.java`; `read`). BLE GATT in the app is JieLi firmware update only.
- UUIDs (`DeviceTypeUtilKt`): **FEF0** `0000fef0-0000-1000-8000-00805f9b34fb`, **FC4A** `0000fc4a-0000-1000-8000-00805f9b34fb`, **1101** (plain SPP). Which model uses which is in section 2. `MultiSPPConnect` tries FC4A, then FEF0.
- `66666666-6666-6666-6666-666666666666` is `BES_OTA_SERVICE_OTA_UUID` in this app (`com/bes/bessdk/BesSdkConstants.java`): **the firmware channel. Never open it for control.** It is the only vendor UUID both user reports list (OpenRun Pro 2), so PairFree must not fall back to it.
- **Family A, "Shokz TLV"** (all models but one). **Family B, Qualcomm GAIA** (OpenRun Pro only).

### Family A frame (`CMD` `getFinalCmd`, `getLayerCmd`, `getTransferLayerCmd`, `getTLVCmd`; `read`)

```
0  A5 5A
2  u16 LE   n + 44          (n = value length)
4  01 00 00 00              (the Dart page of OpenFit 2 AI writes 01 01 00 00)
8  u16 LE   n + 40          payload length
10 u16 LE   CRC-16/MAXIM of the payload (check value 44C2)
12 u32 1, u32 n+32,  u32 2, u32 4, u32 direction,  u32 3, u32 4, u32 command,  u32 4, u32 n, value
```

- Direction: 1 SET, 2 GET, 3 notify, 4 test.
- Replies to GET and SET carry the command with bit 15 set (`0x8000 | id`); notifies do not.
- In a reply the direction byte is at frame offset 28, the command at 40, the value length at 48 and the value at 52 (`NEW.getValueArray`, `CMD.getCmdRespType`).
- Most GET replies start with a status byte (0 ok) and notifies do not; several toggle parsers read index 0 as the value (section 5 gives each as written).
- Frames whose byte 6 is 4 are file transfer (OpenSwim music, traces); Dart treats any non-zero byte 6 as audio.
- Reassemble by the length field.
- Pacing: the app spaces grouped queries by 100 ms and writes left then right button mapping 500 ms apart.

Vectors (computed by my own `tools/vectors.py` from the read layout, not by running the app's code). They carry the Dart page's header; for the classic path set byte 5 to 00 (the CRC does not cover it):

```
get battery   a5 5a 2c 00 01 01 00 00 28 00 a7 74 01 00 00 00 20 00 00 00 02 00 00 00 04 00 00 00 02 00 00 00 03 00 00 00 04 00 00 00 03 00 00 00 04 00 00 00 00 00 00 00
set EQ vocal  a5 5a 34 00 01 01 00 00 30 00 5a 7a 01 00 00 00 28 00 00 00 02 00 00 00 04 00 00 00 01 00 00 00 03 00 00 00 04 00 00 00 0e 00 00 00 04 00 00 00 08 00 00 00 02 fc 00 03 02 02 00 00
```

### Family B, OpenRun Pro (`cn/com/aftershokz/app/util/openrunpro/OpenRunProSppCmdUtil.java`; `read`)

SPP 1101. `FF 01 00 <len> 00 0A <cmd hi> <cmd lo> <payload>` (GAIA, vendor 0x000A). Replies have bit 15 set; byte 8 is the GAIA status, the value starts at byte 9.

| command | what | payload |
|---|---|---|
| 70 01 | device type | |
| 70 06 | firmware version | |
| 03 02 | battery: u16 big-endian millivolts at bytes 9..10, turned into percent with `assets/power_map/power_map.txt` | |
| 70 09 / 70 0A | EQ read / set | mode: 0 Standard, 1 Vocal, 2 Earplug (order inferred from the three buttons) |
| 70 10 / 70 11 | volume read / set | u8 |
| 70 07 / 70 08 | prompt language read / set | u8 |
| 70 0D / 70 0E | multipoint read / set | 0/1 |
| 70 05 | multipoint connect mode | 0/1 |
| 70 04 | paired devices | |
| 70 02 / 70 03 | connect or disconnect / delete paired device | flag, MAC from payload byte 1 |
| 70 12 | playing state | |
| 02 1F | media key | 41 vol+, 42 vol-, 44 play, 45 stop, 46 pause, 4C previous, 4B next |
| 02 1D | start pairing | |
| 02 04 | **power off: NEVER_SEND** | |

## 2. Models and how they are recognised

`CDU` `DeviceType` and `nameTypeMap`, `ProductTypeInt`; `read`. A model is chosen by the Bluetooth name, compared lower-cased and trimmed, exactly. Otherwise: a name starting `OpenRun Pro 2s` is BOS_PLUS; else the type remembered for that address; the app also has `getDeviceType` (GET 0x25). Old names are kept.

| type id | enum | model (model no.) | Bluetooth names | UUID | family |
|---|---|---|---|---|---|
| 1 | OPEN_RUN_PRO | OpenRun Pro (S81x) | OpenRun Pro by Shokz | 1101 | B |
| 2 | OPEN_FIT | OpenFit (T91x) | OpenFit by Shokz; cws by shokz | 1101 | A |
| 3 | CCT | OpenFit Air (T51x) | OpenFit Air by Shokz; cct by shokz; cct | FEF0 | A |
| 4 | BOS / BOS_JOJO | OpenRun Pro 2 (S82x) | OpenRun Pro 2 by Shokz; OpenRun Pro2 by Shokz; bos; bos by shokz / OpenRun Pro 2 JOJO by Shokz | FEF0 | A |
| 5 | VA | OpenMeet (C61x) | OpenMeet by Shokz; OpenMeet; va; va by shokz | FEF0 | A |
| 6 | SL | OpenSwim Pro (S71x) | OpenSwim Pro by Shokz; sl; seal; sl by shokz; seal by shokz | FEF0 | A |
| 11 | HC (PTT variant is type 16) | OpenComm2 2025 Upgrade / PTT (C12x) | OpenComm2 by Shokz_II; OpenComm 3 by Shokz; OpenComm2 2025 Upgrade | FEF0 | A |
| 11 | HCTM | OpenComm2 (TOKYO MER edition) | OpenComm2 by Shokz_MER | FEF0 | A |
| 12 | UCS | OpenFit 2 (T92x) | OpenFit 2 by Shokz; OpenFit 2; ucs; ucs by shokz | FEF0 | A |
| 13 | THK | OpenDots ONE (E310) | OpenDots ONE by Shokz; OpenDots by Shokz; OpenDots One; Thinking; Thinking By Shokz; thk; think | FEF0 | A |
| 14 | CCT_SE | OpenFit Air SE | OpenFit Air SE by Shokz | FEF0 | A |
| 15 | UCS_PLUS | OpenFit 2+ | OpenFit 2+ by Shokz; OpenFit 2+; ucs+; ucs plus by shokz | FEF0 | A |
| 17 | CWS_SE | OpenFit SE | OpenFit SE by Shokz | 1101 | A |
| 18 | NT | OpenFit Pro (T010) | OpenFit Pro by Shokz; NT By Shokz | FEF0 | A |
| 19 | ORCA | OpenSwim Pro 2 (S720) | OpenSwim Pro 2 by Shokz; ORCA by Shokz | FC4A | A |
| 20 | LOOKING | OpenDots Air (E210) | OpenDots Air by Shokz; Looking By Shokz | FC4A | A |
| 21 | THK_SE | OpenDots ONE SE (E311) | OpenDots ONE SE by Shokz | FEF0 | A |
| 22 | BEING / BEING_JOJO | OpenDots 2 (E320) | OpenDots 2 by Shokz; Being by Shokz / OpenDots 2 Dio by Shokz | FC4A | A |
| 23 | UCS_SE | OpenFit 2 SE | OpenFit 2 SE by Shokz | FEF0 | A |
| 24 | IWE | OpenMeet2 (C620) | OpenMeet2 by Shokz; IWE by Shokz | FC4A | A |
| 25 | XS | OpenFit Air 2 (T520) | OpenFit Air 2 by Shokz; XS by Shokz | FC4A | A |
| 26 | NCE | OpenRun Air 2 (S610) | OpenRun Air 2 by Shokz; NCE by Shokz | FC4A | A |
| 27 | UAS | OpenFit 2 AI (T922) | OpenFit 2 AI by Shokz; UAS by Shokz; UAS | FEF0 | A |
| 28 | BOS_PLUS | OpenRun Pro 2s (S822) | OpenRun Pro 2s by Shokz; BOS+ | FC4A | A |
| 29 | SL_SE | OpenTri | OpenTri by Shokz | FEF0 | A |

No control in the app (no `DeviceConfig` UUID entry in the name map; not-applicable): 10 OpenComm2 (original, "OpenComm2 by Shokz"), 10000 OpenRun, 10001 OpenRun SE, 10002 OpenRun Air, 10003 OpenMove, 10004 OpenSwim, 10005 OpenComm, 10006 OpenDots (first), 10007 RoadWave; and the AfterShokz codes in `assets/product_type/type.txt`.

For PairFree: brand word `shokz` in `data/identify.json`, then these exact names. `recorded`: "OpenRun Pro 2 by Shokz" (#217, #488).

## 3. Settings per model

From the commands each screen's classes build (`tools/matrix.py`, `matrix.txt`; `read`). Common to every family A model: firmware version, battery (plus case on true-wireless), EQ, multipoint switch and paired devices.

| model | settings beyond the common ones |
|---|---|
| OpenFit, OpenFit SE | button controls, media and volume |
| OpenFit Air (and SE) | double-click and press-and-hold, continuous volume adjustment, mistouch prevention (EQ mode 4 is called Private on newer firmware) |
| OpenRun Pro 2 | EQ extras Classic, Volume Boost, Private (by firmware date and, for Classic, US/Canada region or the vibration switch), Classic-mode button switch, prompt language and volume |
| OpenRun Pro 2s | Classic, Dolby, metronome, controls (Double, Triple, Long) |
| OpenFit 2, 2+, 2 SE | physical and touch controls, Dolby; 2+ also call mic noise reduction |
| OpenDots ONE, ONE SE | Dolby, touch gestures, sensitivity, wear detection, call mic noise reduction, find |
| OpenDots 2 | Dolby, pinch and tap controls, press sensitivity, wear detection, drop alert, single-ear stereo, interchangeable left/right |
| OpenDots Air | Dolby, pinch and tap controls, sensitivity, wear detection, call noise reduction, interchangeable left/right |
| OpenFit Air 2 | press controls, press sensitivity, call noise reduction, latency mode, find |
| OpenRun Air 2 | press controls, call noise reduction |
| OpenFit Pro | noise reduction and depth, Dolby (Music/Movie), head tracking, controls, wear detection, latency mode, rename, find, 10-band custom EQ |
| OpenMeet | prompts (type, volume, language, button sounds), busy light, focus mode, mute reminder, auto power off, computer audio priority |
| OpenMeet2 | OpenMeet's plus separate call EQ, mic noise reduction level, lift-to-mute, ringtone and ringtone volume, volume dial direction |
| OpenComm2 2025 / PTT | PTT app compatibility, instant pairing mode, prompt language |
| OpenSwim Pro, OpenTri | Bluetooth / MP3 mode, playback order, two button shortcuts |
| OpenSwim Pro 2 | the above plus diving mode, smart swim algorithm, swim training and data, Wi-Fi music import |
| OpenFit 2 AI | controls, prompts, storage, recording and AI features (section 9) |
| OpenRun Pro | EQ (3 modes), volume, language, multipoint |

Rename: GET 0x44 / SET 0x64 (`BtRenameVM`).

## 4. Equalizer

Write: SET 0x0E, value 8 bytes `[mode, up to 7 signed gains, zeros]` (the app sends 5 gains). Read: GET 0x08, reply `[status, mode, 5 gains...]`; notify 9 `[mode, 5 gains]`.

Mode numbers (`AppConstant`): 1 Standard, 2 Vocal, 3 Bass Boost, 4 Treble Boost, 5 Custom 1, 6 Custom 2, 7 Swimming, 8 Classic, 9 Private, 10 Volume Boost, 11 Smart (personal) EQ, 12 Swimming vocal.

Gain tables (`AppConstant`, `EQ_*`):

| name | set 1 | set 2 |
|---|---|---|
| Standard | 0,0,0,0,0 | 0,0,0,0,0 |
| Vocal | -4,0,3,2,2 | -6,-2,4,5,1 |
| Bass | 2,1,-2,-1,0 | 9,-7,0,0,0 |
| Treble | -1,0,0,1,3 | 0,0,1,4,5 |
| Classic | | 0,0,1,4,5 (`EQ_BONE_2`, OpenRun Pro 2s) |

Per model (`CommonDeviceDataUtil.getDefaultEqData`, `getBOSDefaultEqData`, `CustomEQUtil.get*EQModeDataList`; `read`). "zeros" means the mode byte alone selects the sound.

| model | modes: gains |
|---|---|
| OpenFit, OpenFit SE | 1, 2, 3, 4: set 1 |
| OpenFit Air, OpenRun Pro 2 | 1, 2, 3, 4: set 2. OpenRun Pro 2 adds 8, 10, 9 with zeros |
| OpenFit 2 / 2+ / SE | 1, 2 (set 1 vocal), 3 (set 1 bass), 4 (set 2 treble), 9 zeros by firmware date |
| OpenFit Pro | 1, 2 (set 1), 3 (set 1), 4 (set 2), 9 zeros |
| OpenDots ONE / SE | 1, 2 (set 1), 3 (set 1 bass), 9 zeros |
| OpenComm2, OpenMeet | 1, 2 (set 1) |
| OpenMeet2 | 1, 2 (set 1), 3 (set 1) |
| OpenDots 2, OpenDots Air, OpenFit Air 2 | 1, 2, 3, 9: zeros |
| OpenRun Air 2 | 1, 2, 10, 9: zeros |
| OpenRun Pro 2s | 1, 2, 3, 4 zeros; 8 `0,0,1,4,5` |
| OpenSwim Pro, OpenTri | Bluetooth: 1 zeros, 2 set 1 vocal; MP3: 1, 7 zeros |
| OpenSwim Pro 2 | Bluetooth: 1 zeros, 2 set 1 vocal; local (MP3): 1 zeros, 7 Swimming `2,1,-2,-1,0` (the app's `EQ_DYZQ`), 12 Swimming vocal zeros (`OrcaEQModeVM.getEQConfig`) |
| OpenFit 2 AI (Flutter page, `default_eq_mode_provider.dart`) | 1 zeros, 2 set 1 vocal, 3 set 1 bass, 4 set 1 treble, 9 zeros. The Java list `getUasEQModeDataList` has zeros for all |

Gain tables are per model. Never copy one to another.

Custom EQ: range -5..+5, two slots (mode 5 and 6). Bands are fixed, no frequency or Q in any write (so no frequency/Q editing).
- 5 bands (labels Bass, Midrange, Treble): the older generic screen writes SET 0x0E `[5|6, 5 gains]` (`CommonDeviceCustomEQActivity`); newer screens write SET 0x63 `[mode, count, gains, zero pad]`, value length 8 or 12 depending on the caller (`setCustomEQ` flag).
- 10 bands (OpenFit Pro only, `isSupportTenPoint`): SET 0x63 `[5|6, 10, 10 gains]`, 12 bytes. Band frequency labels were not found (checked: `layout_custom_eq_ten_ten_point` shows only "+5 0 -5 (HZ)", strings, `CommonCustomEQTenPointActivity`).
- Read on newer models: GET 0x43 reply `[status, mode, count, gains]` (needs 8+ bytes for 5 bands, 15 for 10).
- OpenMeet2 call EQ: SET 0x52 `[mode, gains]`, custom SET 0x53; GET 0x72 / 0x73.
- OpenFit 2 AI custom names at most 4 characters (other screens: 8).

## 5. Values and reply layouts

All `read` from `CMD`, `NEW`, the enums under `com/shokz/android/module/common/data` and the screens named. Ids are hex.

| setting | SET | value | GET | reply (index in value) |
|---|---|---|---|---|
| battery L, R | | | 03 | [1], [2]; percent = (v+1)*10, cap 100 (notify: [0], [1]) |
| case battery | | | 0B | [1] percent (notify [0]). The Dart page reads 0..9 as tenths |
| firmware | | | 02 | [1..] text |
| earbuds connected | | | 0D | [1], [2]; **0 = connected** |
| multipoint | 11 on (no value) / 10 off (value: this phone's MAC) | | 10 | [1] = 1 on; [2] = 1 supported |
| connect / disconnect a device | 0B / 0C | MAC 6 | | |
| delete paired device | 09 | MAC 6, 00 00 | | |
| pair a second device | 1D start / 23 stop | none | 04 | count at [1], then index, MAC 6, connected, name length, name |
| computer audio priority | 1A | 0/1 | 16 | |
| prompt language | 02 | 0 English, 1 Chinese, 2 Japanese, 3 Korean (not on OpenFit 2 AI) | 06 | [1] |
| prompt volume | 15 | 0 Medium, 1 High, 2 Low | 11 | |
| prompt type (OpenMeet) | 1C | voice 0,0,0,0; tone 0,0,1,0; none 1,0,0,0 | 18 | |
| button sounds | 16 | 0/1 | 12 | |
| Dolby | 2B | 0/1 | 2B | |
| phone has Dolby | 31 | 0/1 | | |
| Dolby mode (OpenFit Pro) | 3D | 0 Music, 1 Movie | 3B | |
| head tracking (needs Dolby) | 3C | 0/1 | 3A | |
| noise reduction (both buds worn) | 3E | 0/1 | 3C | |
| noise reduction depth | 3F | 0..100 | 3D | |
| latency mode | 60 | 0 Standard, 1 Low latency, 2 High stability | 3E | |
| wear detection | 1F | 0/1 | 22 | |
| interchangeable left/right | 20 | 0/1 | 23 | |
| drop alert | 68 | 0/1 | 47 | |
| single-ear stereo | 109 | 0/1 | 9B | |
| call mic noise reduction | 38 | 0/1 | 34 | |
| tap/pinch sensitivity (OpenDots) | 39 | 0 / 1 (two choices) | 35 | |
| press sensitivity | 69 | left, right: 0..6, 3 default | 90 | |
| large touch area (OpenDots ONE) | 2C | value | 2C | |
| mistouch prevention (OpenFit Air) | 3A | 0/1 | 36 | |
| continuous volume (OpenFit Air) | 28 | **0 = on, 1 = off** | 27 | [1] = 0 on |
| Classic-mode button (OpenRun Pro 2) | 27 | 0/1 | 20 | |
| busy light | 18 | 0/1 | 14 | [0] = 1 |
| focus mode ("refuse call") | 17 | 0/1 | 13 | [0] = 1 |
| mute reminder | 19 (OpenMeet) / 51 (OpenMeet2) | 0/1 | 15 / 71 | [0] / [1] = 1 |
| lift-to-mute | 54 | 0/1 | 74 | [0]=0, [1]=1 |
| mic noise reduction (OpenMeet2) | 58 | 0 Medium, 1 High, 2 Low | 77 | |
| ringtone / ringtone volume | 55 / 56 (57 preview) | 0..4; volume 0 Medium, 1 High, 2 Low | 75 / 76 | |
| volume dial direction | 59 | 0 back to front, 1 front to back | 78 | |
| auto power off | 1B | u32 minutes: 15, 30, 60, 120, 240, 360, 480; 0 never | 17 | |
| PTT company | 33 | 0 Shokz, 1 Zebra, 2 Relay, 3 Icom, 4 Pryme, 5 Zello, 6 BONX, 8 Standard | 2F | |
| instant pairing mode | 35 | 0/1 | 31 | [0] = 1 |
| find earbud | 21 | 1 left / 2 right, 1 start / 0 stop | 26 | |
| metronome on / speed / volume | 6C / 6D / 6E | u8 | 49 / 4A / 4B | |
| source (OpenSwim) | 25 | 0 Bluetooth, 1 MP3 | 1C | [0]=0 then [1] |
| playback order (OpenSwim) | 26 | 0 in order, 1 shuffle, 2 repeat | 1D | [1] |
| diving mode / smart algorithm | 83 / 8B | 0/1 | 5B / 60 | |
| volume | 0A | u8 (GB: 0..16) | 07 | [1] |
| media keys | 03 play, 04 pause, 07 previous, 08 next | none | 05 | [1] = FF playing |

SET replies: status first (0 ok, 1 playing music, 2 in a call, 3 not in a call, 4 storage full, 5 narrowband call, 255 invalid data).

## 6. Button and gesture controls

SET 0x13 `[ear, slot, action, funcType]`. ear: 1 left, 2 right, 0 both (OpenRun Pro 2s, OpenRun Air 2). funcType: 0 (OpenFit, OpenFit 2, OpenFit Air, OpenDots ONE), 1 audio / 2 call (the newer screens), 0 music / 3 recording (OpenFit 2 AI).

Action codes (`NEW.getKeyCustomNameByValue`): 0 None, 1 Play/Pause, 2 Previous track, 3 Next track, 4 Volume up, 5 Volume down, 6 Voice assistant, 7 and 11 Answer/End a call, 8 and 10 Reject a call, 12 Noise control, 13 Start/Stop recording, 14 Mark important, 15 Metronome, 16 Wake up Xiaofan (China).

Read: GET 0x0C with a u32 type (0 default; 1 audio, 2 call on newer screens; OpenFit 2 AI sends 1 byte, 0 or 3). Reply indices including the status byte, (left, right): slot 16 (7,8), 17 (9,10), 18 (11,12), 19 (13,14), 20 (15,16); OpenDots 2/Air slot 33 (2,5), 34 (3,6); OpenFit 2 touch long press (2,4) (right index inferred). OpenFit and OpenFit Air: `[status, left double, left long, right double, right long]`.

Options in the app's order. (L,R) pairs are one choice that writes both ears.

- **OpenFit Air** (slot 1 double click, 2 press-and-hold): double (1,3), (1,1), (1,2), (1,6), (0,0); hold (5,4), (2,3), (6,6), (0,0). The layout shows the first of each as "Default".
- **OpenFit, OpenFit SE** (slot 1, 2): double (1,1), (1,3), (1,2), (1,6); hold (2,3), (5,4), (6,6). Defaults not marked in code.
- **OpenFit 2 family**, physical keys: slot 16 click (1,1), (0,0); 17 double (3,3), (2,3), (2,2), (0,0); 19 triple (2,2), (3,3), (0,0); 18 hold (5,4), (4,5), (6,6), (0,0). Touch long press (slot 2): (0,0), (6,6).
- **OpenDots ONE** (`THKKCSettingVM.initData`): slot 33 single-finger double tap and slot 1 two-finger double pinch: (1,1), (0,0); calls (7,7), (0,0). Slot 34 triple tap (newer firmware): (2,3), (0,0). Slot 2 two-finger long press: (5,4), (6,6), (2,3), (0,0); calls (8,8), (0,0).

Per-ear lists (the app marks the first entry as default on the newer screens):

| model, slot (label) | left ear | right ear | calls |
|---|---|---|---|
| OpenDots 2, 16 Pinch x1 | 1,2,3,4,5,6,0 | same | 11,0 |
| 17 Pinch x2 | 2,3,1,4,5,6,0 | 3,2,1,4,5,6,0 | 10,0 |
| 18 Pinch and hold | 5,4,0 | 4,5,0 | 10,0 |
| 33 Tap x2 | 1,2,3,4,5,6,0 (older firmware 1,2,3,6,0) | same | |
| 34 Tap x3 | 0,2,3,4,5,6,1 | same | |
| OpenDots Air, 16 Pinch x1 | 5,2,3,1,4,6,0 | 4,2,3,1,5,6,0 | left 5,4,0; right 4,5,0 |
| 17 Pinch x2 | 2,3,1,4,5,6,0 | 3,2,1,4,5,6,0 | 10,0 |
| 33 Tap x2 | 1,2,3,4,5,6,0 | same | |
| 34 Tap x3 | 0,2,3,1,4,5,6 | same | |
| OpenFit Air 2, 16 Press x1 | 1,2,3,6,0 | same | 11,0 |
| 17 Press x2 | 3,1,2,6,0 | same | 10,0 |
| 19 Press x3 | 2,1,3,6,0 | same | |
| 18 Press and hold | 5,4,1,2,3,6,0 | 4,5,1,2,3,6,0 | |
| OpenFit Pro, 16 Click | 1,0 | same | 11,0 |
| 17 Double | 3,2,6,0 | same | 10,0 |
| 19 Triple | 2,3,6,0 | same | |
| 18 Press and hold | 12,0 | same | |
| 20 Click then hold | 5,4,0 | 4,5,0 | |
| OpenRun Air 2 (both ears), 16 Press | 1,0 | | 11,0 |
| 17 Double press | 3,2,6,0 | | 0,10 |
| 19 Triple press | 2,3,6,0 | | |
| 18 Long press | 6,0 | | 10,0 |
| OpenRun Pro 2s (both ears), 17 Double | 3,15,2,6 | | |
| 19 Triple | 2,15,3,6 | | |
| 18 Long | 15,6,2,3 (15 only with metronome support) | | |

- **OpenSwim Pro / OpenTri** (`SWKeyCustomVM`): SET 0x24 `[mode]`, GET 0x1B reply [1]; (long-press multi-function, long-press both volume keys): 1 = (assistant, mode switch), 2 = (mode switch, assistant), 3 = (both mode switch), 4 = (both assistant).
- **OpenFit 2 AI** (Flutter `key_custom_setting_page_controller.dart`): slots 16 click, 17 double, 19 triple, 18 hold, 20 click then hold; pairs (L,R), * default: 16 (1,1)*, (0,0); 17 (3,3)*, (2,3), (2,2), (5,4), (4,5), (16,16), (0,0), recording (14,14)*, (0,0); 19 (2,2)*, (2,3), (3,3), (5,4), (4,5), (0,0); 18 (13,13)*, (5,4), (4,5), (6,6), (0,0); 20 (5,4)*, (0,0).

## 7. Notifications (direction 3)

Notify ids (`CMD.getCmdRespType`): 1 all status, 2 charging, 3 earbud battery, 4 earbuds connected, 5 volume, 6 playing, 7 case battery, 8 buttons, 9 EQ, 10 paired list, 11 paired device update, 12 source mode, 13 play order, 14 wearing, 15 ringing, 19..22 file sync, 23 noise reduction, 24 head tracking, 32 Wi-Fi result, 33 audio play state, 34 swimming state, 66..68 head alignment / call / operation type. The Dart page adds 0x43 call status, 0x44 gesture, 0x60..0x63 recording and AI. Test-direction ids 5, 8, 12, 19 are sensor and diagnostic streams.

## 8. NEVER_SEND

- Service `66666666-...` and `86868686-...` (BES firmware and its test channel), JieLi `ae00`, GAIA upgrade, the Wi-Fi updater. All firmware.
- SET 0x12 factory reset; SET 0x14 exit update mode; SET 0x22 "reconnect device" (used around updates; treat as a reboot).
- SET 0x90 format (erases the device); SET 0xA0, 0xA1 Wi-Fi firmware checksum and URL.
- SET 0x2F and 0x30 (encrypted handshake of the firmware updater); SET 0x104 (AI SDK auth code).
- GAIA 02 04 (power off) on OpenRun Pro.
- Destructive or unwanted, leave out: 0x7F, 0x80, 0x103 (delete songs, folders, recordings), 0x70, 0x71 (Wi-Fi, stores a password), test-direction writes (0x06 Dolby tuning, 0x0A noise-reduction tuning), 0x61, 0x62, 0x65 (diagnostics and head-tracking calibration).

## 9. Ids without a use in PairFree (listed so none is "unread")

- Recording and AI (OpenFit 2 AI; microphone streams to Shokz's cloud, offline recordings): SET 0x05, 0x100, 0x101..0x103, 0x105, 0x106, 0x108, 0x10E, 0x121; GET 0x94, 0x95, 0x96 (storage: u32 left KB, u32 right KB; percent of 32744), 0x99 (ready to format), 0x9A, 0xA1.
- Music files and playlists (OpenSwim): SET 0x40..0x4A (sync and playback), 0x78..0x82, 0x87, 0x91; GET 0x40, 0x42, 0x55..0x5A.
- Swim training, traces, body data (OpenSwim Pro 2): SET 0x73..0x77, 0x8C, 0x8D, 0x8E, 0x107, 0x108; GET 0x50..0x54, 0x57, 0x61, 0x64, 0x98.
- Factory and debug screens: GET 0x21, 0x25, 0x38, 0x39, 0x3F, 0x45, 0x46, 0x93; SET 0x3B, 0x44, 0x61, 0x62, 0x66, 0x67; test direction.

## 10. UPSTREAM differences (Gadgetbridge; app wins)

1. Service: GB opens FEF0 for every Shokz device; the app uses FC4A for OpenSwim Pro 2, OpenDots Air, OpenDots 2, OpenMeet2, OpenFit Air 2, OpenRun Air 2 and OpenRun Pro 2s, and plain SPP for OpenRun Pro, OpenFit and OpenFit SE.
2. Head tracking read: GB sends GET 0x3C; the app's is GET 0x3A (0x3C reads the noise-reduction switch).
3. Noise-reduction read: GB sends GET 0x3E; the app's is GET 0x3C (0x3E reads the latency mode).
4. GB names GET 0x1E "MP3 mode set"; in the app it is the call status.
5. Header: GB and the app's Java send `01 00`; the app's Flutter page (OpenFit 2 AI) sends `01 01`. No difference for the classic models.
6. Confirmed by the app: the frame and CRC, the OpenRun Pro 2 gain bytes (set 2), MAC on multipoint off, OpenSwim's two button shortcuts, language codes, battery steps.
7. GB only, not seen in the app's code: the OpenRun Pro 2 sends a wrong CRC and count on the paired list with more than two devices.

## 11. Server, sign-in, crypto

- Control needs no server data and no sign-in: model table, UUIDs, commands and values are all in the app. Some options are gated by firmware build date (`AppConstant` `*_VERSION_TIMES`, compared with the date in names like `HU_R_43_20250815`) and Classic mode by US/Canada region.
- `libnative_encrypt.so` is called only by `cn/com/aftershokz/app/ui/ota/OtaEncryptManager` (firmware update). Control has no authentication.
- The app has accounts, device binding, `/app/...` APIs and firmware downloads; none were called and none is needed.

## 12. Command table (Java builder, every method with a fixed id)

See the appendix (`tools/cmdtable.py` over `CMD`; values are the Java literals). The Dart page adds GET 0x01 (device info), 0x94, 0x96, 0x99, 0x9A, 0xA1 and SET 0x05, 0x100, 0x104, 0x105, 0x108, 0x10E, 0x121.

## 13. Open questions

1. Nothing was tried on hardware. The two reporters of #217 and #488 (OpenRun Pro 2) could confirm FEF0 connects; their SDP list shows only `66666666`, which GB's note ("does not show up in discovered services") also saw. needs-report.
2. OpenRun Pro EQ value-to-label order (0, 1, 2): inferred from button order; a user's device report would settle it.
3. 10-band frequencies: not found (section 4).
4. OpenFit and OpenFit SE button defaults, and OpenFit 2's right-ear touch index: not marked in code; a read from a device settles them.

## 14. What can be built

- All family A models from the app's own code, as classic RFCOMM with a per-model UUID; OpenRun Pro as a small GAIA session. Every command above has app evidence, so no `unverified` entries are needed.
- Suggested first scope: identify, battery, firmware, EQ (modes and custom), multipoint and paired devices, controls, the toggles of section 5, noise reduction and Dolby on OpenFit Pro, OpenSwim source and order.
- Leave out: recording/AI, music transfer, swim data, Wi-Fi, firmware.
- Registry: no Shokz entry in `data/completeness.json`; `data/wishlist.json` has `shokz-openrun-pro-2` (#217; #488 is the same model).

## 15. Not read, and why

- `libnesec*.so` internals (the packer; its output was taken from memory instead).
- `libvitasync_coder.so` (audio codec), `libjl_ota_auth.so` (firmware).
- BES, JieLi, GAIA upgrade classes and file-transfer packet bodies: firmware and storage, not settings.
- `SPPConnect`'s send loop (queue pacing): jadx could not decompile it (checked: its output has only the signature and the queue's packet class, `SendPacket(data, delayMs)`). The other classes among the 235 with errors were not needed for anything above.

## Appendix: command table

| dir | id | builder method | value |
|---|---|---|---|
| SET | 0x02 | setDeviceTipLanguage | {languageValue, 0, 0, 0} |
| SET | 0x09 | deletePairDevice | MAC 6 + 00 00 |
| SET | 0x0A | setCurrentVolume | {volume, 0, 0, 0} |
| SET | 0x0E | setCurrentEq | [mode, 7 gain bytes] |
| SET | 0x0E | setPersonalEQ | [11 or 1, 0,0,0,0,0, result, 0] |
| SET | 0x10 | closeMultiConnect | MAC 6 |
| SET | 0x11 | openMultiConnectStatus | none |
| SET | 0x12 | factoryReset | {0, 0, 0, 0} |
| SET | 0x13 | setKeyCustom | {earType, operateType, code, funcType} |
| SET | 0x14 | exitOTAMode | none |
| SET | 0x15 | setTipAudioVolume | {value, 0, 0, 0} |
| SET | 0x16 | setKeyTipAudio | {open ? 1 : 0, 0, 0, 0} |
| SET | 0x17 | setRefuseCallStatus | {open ? 1 : 0, 0, 0, 0} |
| SET | 0x18 | setBusyLightStatus | {open ? 1 : 0, 0, 0, 0} |
| SET | 0x19 | setMicMuteRemind | {open ? 1 : 0, 0, 0, 0} |
| SET | 0x1A | setComputerPriority | {open ? 1 : 0, 0, 0, 0} |
| SET | 0x1B | setAutoSleepTime | see source |
| SET | 0x1C | setTipAudioType | {!open ? 1 : 0, 0, type == 2 ? 1 : 0, 0} |
| SET | 0x1D | setToPairingStatus | none |
| SET | 0x1E | setPlayTipAudio | {value, 0, 0, 0} |
| SET | 0x1F | setWearDetectionStatus | {value, 0, 0, 0} |
| SET | 0x20 | setEarAdaptiveStatus | {value, 0, 0, 0} |
| SET | 0x21 | operateDeviceRinging | {direction, value, 0, 0} |
| SET | 0x22 | reconnectDevice | none |
| SET | 0x23 | setExitPairingStatus | none |
| SET | 0x24 | setKeyCustomMode | {mode, 0, 0, 0} |
| SET | 0x25 | setDeviceMode | {mode, 0, 0, 0} |
| SET | 0x26 | setPlayMode | {mode, 0, 0, 0} |
| SET | 0x27 | setVibrateMode | {open ? 1 : 0, 0, 0, 0} |
| SET | 0x28 | setAudioSwitch | {!open ? 1 : 0, 0, 0, 0} |
| SET | 0x2B | setDolbySwitchStatus | {enable ? 1 : 0, 0, 0, 0} |
| SET | 0x2C | setWideAreaTouchSwitchStatus | {value, 0, 0, 0} |
| SET | 0x2F | sendEncryptText | see source |
| SET | 0x30 | getEarbudTimestamp | see source |
| SET | 0x31 | notifyDeviceIsSupportDolby | {support ? 1 : 0, 0, 0, 0} |
| SET | 0x33 | setPTTCompanyType | {type, 0, 0, 0} |
| SET | 0x35 | setInstantModeSwitchStatus | {switchOn ? 1 : 0, 0, 0, 0} |
| SET | 0x38 | setCallMode | {mode, 0, 0, 0} |
| SET | 0x39 | setWideAreaTouchMode | {mode, 0, 0, 0} |
| SET | 0x3A | setTouchSensitivityMode | {mode, 0, 0, 0} |
| SET | 0x3B | setAudioEncodingFormat | {format, 0, 0, 0} |
| SET | 0x3C | setHeadTrackingSwitchState | {open ? 1 : 0, 0, 0, 0} |
| SET | 0x3D | setDolbyEQMode | {mode, 0, 0, 0} |
| SET | 0x3E | setANCSwitchState | {open ? 1 : 0, 0, 0, 0} |
| SET | 0x3F | setANCDepth | {depth, 0, 0, 0} |
| SET | 0x41 | notifyDeviceStartSyncFileDirs | see source |
| SET | 0x42 | notifyDeviceStartSyncOrderList | see source |
| SET | 0x43 | playAudio | see source |
| SET | 0x44 | setEQModeAdaptiveSwitchStatus | {value, 0, 0, 0} |
| SET | 0x45 | notifyDeviceToDeleteSongList | {0, 0, 0, 0} |
| SET | 0x46 | updateFileSyncState | {(!isTransferring ? 1 : 0), 0, 0, 0} |
| SET | 0x47 | sendOrderListPacketData | see source |
| SET | 0x48 | stopFileSync | {0, 0, 0, 0} |
| SET | 0x49 | notifyDeviceStartSyncSongs | see source |
| SET | 0x4A | notifyDeviceOrderListSyncEnd | see source |
| SET | 0x51 | setMicMuteRemindNew | {open ? 1 : 0, 0, 0, 0} |
| SET | 0x52 | setCallingEQ | [mode, 7 gains] |
| SET | 0x53 | setCallingCustomEQ | [mode, n, gains] (8) |
| SET | 0x54 | setRaiseMuteStatus | {open ? 1 : 0, 0, 0, 0} |
| SET | 0x55 | setRingType | {type, 0, 0, 0} |
| SET | 0x56 | setRingVolume | {value, 0, 0, 0} |
| SET | 0x57 | setPlayRing | {value, 0, 0, 0} |
| SET | 0x58 | setMicNoiseReductionMode | {mode, 0, 0, 0} |
| SET | 0x59 | setVolumeKnobDirection | {direction, 0, 0, 0} |
| SET | 0x60 | setLatencyMode | {mode, 0, 0, 0} |
| SET | 0x61 | setANCDataTransportSwitchState | {open ? 1 : 0, 0, 0, 0} |
| SET | 0x62 | setAntiLag | {open ? 1 : 0, 0, 0, 0} |
| SET | 0x63 | setCustomEQ | [mode, n, gains, zero pad to 8 or 12] |
| SET | 0x64 | setDeviceBtName | see source |
| SET | 0x65 | setCyweeProcess | {step, 0, 0, 0} |
| SET | 0x66 | setDeviceGuideStatus | {open ? 1 : 0, 0, 0, 0} |
| SET | 0x67 | setThreeWayCallingSwitch | {open ? 1 : 0, 0, 0, 0} |
| SET | 0x68 | setDropDetectionStatus | {value, 0, 0, 0} |
| SET | 0x69 | setPressureSensitivity | {leftValue, rightValue, 0, 0} |
| SET | 0x6C | setMetronomeStatus | {value, 0, 0, 0} |
| SET | 0x6D | setMetronomeBPMValue | {value, 0, 0, 0} |
| SET | 0x6E | setMetronomeVolumeLevels | {value, 0, 0, 0} |
| SET | 0x70 | controlWifi | {enable ? 1 : 0, 0, 0, 0} |
| SET | 0x71 | connectWifi | see source |
| SET | 0x73 | setBodyInfo | {gender, age, bArrShortToByteArray_Little[0], bArrShortToByteArray_Little[1], bArrShortToB |
| SET | 0x74 | setOrcaFreeTrainingConfig | {!reportDistance ? 1 : 0, !reportPace ? 1 : 0, !reportDuration ? 1 : 0, !reportCalorie ? 1 |
| SET | 0x75 | setOrcaTrainingGoalConfig | {bArrIntToByteArray_Little[0], bArrIntToByteArray_Little[1], bArrIntToByteArray_Little[2], |
| SET | 0x76 | setOrcaCourseTrainingReportType | {reportType, 0, 0, 0} |
| SET | 0x77 | setTrainingMode | {mode, 0, 0, 0} |
| SET | 0x78 | setOrcaSendingSwimData | see source |
| SET | 0x79 | setOrcaRTC | see source |
| SET | 0x7A | setSongListSync | see source |
| SET | 0x7B | playOrcaSongList | see source |
| SET | 0x7C | playOrcaThisSong | see source |
| SET | 0x7D | setFastSeek | see source |
| SET | 0x7E | setMusicPlayTime | see source |
| SET | 0x7F | orcaSetSongDelete | see source |
| SET | 0x80 | deleteFolder | see source |
| SET | 0x81 | setDeviceSwimmingState | {state, 0, 0, 0} |
| SET | 0x82 | orcaSetSongListControl | see source |
| SET | 0x83 | setDivingMode | {mode, 0, 0, 0} |
| SET | 0x87 | orcaSetSyncSimpleLst | see source |
| SET | 0x8B | setSmartAlgorithm | {mode, 0, 0, 0} |
| SET | 0x8C | setCoursePoolLength | {bArrShortToByteArray_Little[0], bArrShortToByteArray_Little[1], 0, 0} |
| SET | 0x8D | setSwimLevel | {level, 0, 0, 0} |
| SET | 0x8E | notifyDeviceSyncEnd | {0, 0, 0, 0} |
| SET | 0x8F | setStartWiFiScan | {0, 0, 0, 0} |
| SET | 0x90 | orcaFormatEarPhone | {0, 0, 0, 0} |
| SET | 0x91 | closeMultiConnectByWifi | MAC 6 |
| SET | 0xA0 | setWifiOtaCrc | crc |
| SET | 0xA1 | setWifiOtaUrl | see source |
| SET | 0x101 | requestOfflineAudioMetadata | {1, 0, 0, 0} |
| SET | 0x102 | requestOfflineAudioFile | see source |
| SET | 0x103 | deleteOfflineAudioFile | see source |
| SET | 0x106 | switchOfflineAudioMasterEar | {0, 0, 0, 0} |
| SET | 0x107 | setOrcaTrackStatus | {function.getValue(), 0, 0, 0} |
| SET | 0x108 | setSendingTraceData | see source |
| SET | 0x109 | setSingleEarStereoSwitchStatus | {enable ? 1 : 0, 0, 0, 0} |
| SET | 3/4/7/8 | musicControl | none |
| SET | 0x0B/0x0C | connectOrDisconnectDevice | see source |
| GET | 0x02 | getDeviceVersionCmd | none |
| GET | 0x03 | getDevicePower | none |
| GET | 0x04 | getPairList | none |
| GET | 0x05 | getDeviceMusicStatus | none |
| GET | 0x06 | getDeviceTipLanguage | none |
| GET | 0x07 | getCurrentVolume | none |
| GET | 0x08 | getCurrentEQ | none |
| GET | 0x0B | getBoxPower | none |
| GET | 0x0C | getKeyCustom | u32 type |
| GET | 0x0D | getDeviceConnectStatus | none |
| GET | 0x10 | getMultiConnectStatus | none |
| GET | 0x11 | getTipAudioVolume | none |
| GET | 0x12 | getKeyTipAudioStatus | none |
| GET | 0x13 | getRefuseCallStatus | none |
| GET | 0x14 | getBusyLightStatus | none |
| GET | 0x15 | getMicMuteRemindStatus | none |
| GET | 0x16 | getComputerPriority | none |
| GET | 0x17 | getAutoSleepTime | none |
| GET | 0x18 | getTipAudioType | none |
| GET | 0x19 | getChargeStatus | none |
| GET | 0x1B | getKeyCustomMode | none |
| GET | 0x1C | getDeviceMode | none |
| GET | 0x1D | getPlayMode | none |
| GET | 0x1E | getCallStatus | none |
| GET | 0x20 | getVibrateMode | none |
| GET | 0x21 | getDeviceMacAddress | {0, 0, 0, 0} |
| GET | 0x22 | getWearDetectionStatus | none |
| GET | 0x23 | getEarAdaptiveStatus | none |
| GET | 0x24 | getDeviceWearingStatus | none |
| GET | 0x25 | getDeviceType | none |
| GET | 0x26 | getFindPromptSoundStatus | none |
| GET | 0x27 | getAudioSwitch | none |
| GET | 0x2B | getDolbySwitchStatus | none |
| GET | 0x2C | getWideAreaTouchSwitchStatus | none |
| GET | 0x2F | getPTTCompanyType | none |
| GET | 0x31 | getInstantModeSwitchStatus | none |
| GET | 0x34 | getCallMode | none |
| GET | 0x35 | getWideAreaTouchMode | none |
| GET | 0x36 | getTouchSensitivityMode | none |
| GET | 0x37 | getCustomWideAreaTouch | u32 type |
| GET | 0x38 | getAudioEncodingFormat | none |
| GET | 0x39 | getEQModeAdaptiveSwitchStatus | none |
| GET | 0x3A | getHeadTrackingSwitchState | none |
| GET | 0x3B | getDolbyEQMode | none |
| GET | 0x3C | getANCSwitchState | none |
| GET | 0x3D | getANCDepth | none |
| GET | 0x3E | getLatencyMode | none |
| GET | 0x3F | getANCDataTransportSwitchState | none |
| GET | 0x40 | getCurrentSelectedAudio | {0, 0, 0, 0} |
| GET | 0x42 | getDeviceAudioInfo | none |
| GET | 0x43 | getCurrentEQNew | none |
| GET | 0x44 | getDeviceBtName | none |
| GET | 0x45 | getInBoxStatus | {0, 0, 0, 0} |
| GET | 0x46 | getThreeWayCallingSwitch | {0, 0, 0, 0} |
| GET | 0x47 | getDropDetectionStatus | none |
| GET | 0x49 | getMetronomeStatus | none |
| GET | 0x4A | getMetronomeBPMValue | none |
| GET | 0x4B | getMetronomeVolumeLevels | none |
| GET | 0x50 | getCourseId | {0, 0, 0, 0} |
| GET | 0x51 | getTrainingMode | {0, 0, 0, 0} |
| GET | 0x52 | getSwimConfig | {0, 0, 0, 0} |
| GET | 0x53 | getWifiInfo | none |
| GET | 0x54 | getAlgorithmVersion | {0, 0, 0, 0} |
| GET | 0x55 | getCmpListInfo | {0, 0, 0, 0} |
| GET | 0x56 | getCmpList | {0, 0, 0, 0} |
| GET | 0x57 | getOrcaActiveSync | {0, 0, 0, 0} |
| GET | 0x58 | getAudioPlayState | {0, 0, 0, 0} |
| GET | 0x59 | getDeviceAvailableMemory | {0, 0, 0, 0} |
| GET | 0x5A | getDeviceSwimmingState | {0, 0, 0, 0} |
| GET | 0x5B | getDivingMode | {0, 0, 0, 0} |
| GET | 0x5D | getCurrentWifiInfo | {0, 0, 0, 0} |
| GET | 0x5E | getQQMusicQAuth | {0, 0, 0, 0} |
| GET | 0x60 | getSmartAlgorithm | {0, 0, 0, 0} |
| GET | 0x61 | getCoursePoolLength | {0, 0, 0, 0} |
| GET | 0x62 | getQMusicSyncState | {0, 0, 0, 0} |
| GET | 0x63 | getWiFiScanResult | {0, 0, 0, 0} |
| GET | 0x64 | getSwimCourseContent | {0, 0, 0, 0} |
| GET | 0x71 | getMicMuteRemindStatusNew | none |
| GET | 0x72 | getCallingEQ | {0, 0, 0, 0} |
| GET | 0x73 | getCallingCustomEQ | {0, 0, 0, 0} |
| GET | 0x74 | getRaiseMute | none |
| GET | 0x75 | getRingType | none |
| GET | 0x76 | getRingVolume | none |
| GET | 0x77 | getMicNoiseReductionMode | none |
| GET | 0x78 | getVolumeKnobDirection | none |
| GET | 0x90 | getPressureSensitivity | none |
| GET | 0x92 | getDualEarFirmwareVersion | {0, 0, 0, 0} |
| GET | 0x93 | getDualEarMac | {0, 0, 0, 0} |
| GET | 0x95 | getOfflineAudioOverview | {0, 0, 0, 0} |
| GET | 0x98 | getOrcaTrackStatus | {0, 0, 0, 0} |
| GET | 0x9B | getSingleEarStereoSwitchStatus | none |
| TEST | 0x06 | setDolbyValue | {earAngle, speakerAngle, reverb, centerReverb} |
| TEST | 0x07 | getDolbyValue | none |
| TEST | 0x0A | setANCParams | see source |
| TEST | 0x0B | getANCParams | none |
