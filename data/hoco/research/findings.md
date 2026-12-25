# HOCO: findings from hoco.music 1.3.32-gp (2026-12-24)

Status words: `read` (the code shows it), `inferred` (reasoned, with the reason), `server` (a public reply fetched without sign-in). Nothing was emulated or recorded, and nothing was tried on a device.

## 0. Summary for the builder

- The app (`com.hyst.hoco`, version code 255) is a WatchFun/WQ platform build that holds three earbud stacks: **JieLi RCSP** ("factory 100"), **Bluetrum ABmate** ("factory 200", the app calls it LanXun / lx) and a small "WQ" `57 51` protocol whose screens are speaker screens. PairFree already has both earbud stacks for GoBoult (`protocol/goboult/GoboultJieli.kt`, `GoboultBluetrum.kt`), which is the brand to copy.
- The app tells a product by its **BLE advert** (vendor id 0x80C0, 0x6801 or 0x5728 plus a product id), not by its name.
- The server list has 44 products. It does not say which chip each uses, so PairFree should probe both families on serial `00001101`, as for GoBoult.
- **No sign-in is needed** for the product list or the per-product records (section 9).
- **The app does not cover the requested HOCO EQ10 Plus, EQ22 ANC, ES78 or Borofone BW93** (section 11).
- Much of the app's settings code is dead: several activities are declared but nothing starts them (section 6).

## 1. Scope and files opened

- `hoco.music_1.3.32-gp_APKPure.xapk` (SHA-256 `0f7aa10881f8c44fa8cf06d01b2cd6f6c860a14419199858122583335480346a`): `com.hyst.hoco.apk` (8 dex files), `config.armeabi_v7a.apk` (30 native libraries; there is no arm64 split), `config.mdpi.apk`, `manifest.json`. Only the base APK has assets.
- Decompiled with jadx 1.5.6 to `E:\Builds\research\hoco-2026-12-24\jadx\` (309 decompile errors, none blocked a class quoted here).
- Packages: `com.wq.*` (devices, BLE, Bluetrum), `com.jieli.*` (SDK), obfuscated `defpackage` (device managers), `com.hc.glasses.*` (smart glasses; only its `EqInfoActivity` is used by earbuds), `cn.com.heaton.blelibrary` (BLE library).
- Assets opened: `ac693x_headset_json.txt`, `ac693x_headset_neck_json.txt`, `ac697x_headset_json.txt`, `ac695x_sound_card.json`, `manifest_headset_json.txt`, `data.json` (an animation), `guide_data.json`, `package_whitelist.txt`. **`assets/auth.properties` was not opened** (a credentials file by name).
- `defpackage/x00.java` holds the server addresses and, beside them, constants that look like service credentials. None are copied here.
- Server script: `E:\Builds\research\hoco-tools\fetch_hoco.py`; replies in `X:\Coding\PairFree\PairFree\server_dump\hoco\` (git-ignored).
- No prompt-injection content was found in the app's assets or the server replies.

## 2. Recognition, transport, connection

### 2.1 How the app picks a stack (read: `auh.e.onLeScan`, `auh.isChecked`, `k98.checkDevice`, `ok8.checkDevice`, `u54.mathBindDevice`, `v44.initData`)

The app scans BLE, parses each advert, keeps it only when the vendor id is in `{0x6801, 0x80C0, 0x5728}`, and connects when the classic address inside the advert equals an already connected classic device (or the user taps the pop-up). No name matching anywhere. `DeviceInitBean.isSupportSppScan` is false, so the classic-only probe in `fuh` (`01 27 01 00 01 FF` and `01 AB 01 00 00`, 15-byte reply with vid, pid, address) is not used.

| Stack | Advert | Product id | Vendor id |
|---|---|---|---|
| WQ `57 51` (checked first) | scan record holds `FF 57 51`, `0D FF A6 6A`, `0F FF A6 6A` or `1E FF D6 05` with a glasses type | from the bytes after the mark | the same |
| Bluetrum | manufacturer data under company `0x0642`, exactly 13 bytes | bytes 1-2, big-endian | bytes 10-12, big-endian |
| JieLi | JieLi's headset advert (`ParseDataUtil.isFilterBleDevice`, strategy 1) | the `pid` field | the **`uid`** field (`k98.checkDevice` copies uid into vid) |

Bluetrum beacon (read: `t24`, `u24`, `v24`): `[0]` low nibble = version 1 or 2; `[1..2]` product id; `[3..8]` classic address (version 2: each byte XOR `0xAD`); `[9]` flags, bit 0 needs authentication, bits 2-3 connection state (1 = connected); version 2 `[10..12]` vendor id (version 1 puts left, right and case batteries there, top bit charging). Bit 0 of `[10] & 0x0F == 1` is read as "case with a screen".

JieLi headset advert, after the AD type `FF` (read: `ParseDataUtil.c(byte[])`): company id (2, LE), uid (2, LE), pid (2, LE), one byte `deviceType << 4 | version`, then for version < 6 the classic address (6), status (1), batteries (3), and so on; version >= 6 has one more byte before the address. Device type 1 is treated as a case with a screen, others as earbuds.

The product id can also be read **over the control channel on JieLi**: settings attribute 6 is `vid uid pid`, big-endian pairs (read: `ParseHelper.parseADVInfo` case 6; `i98.h` passes `pid`, `uid` to `g98.updateGattDevice`). On Bluetrum no information tag carries the product id, so it needs the advert.

### 2.2 Transport

| Stack | Channel | Evidence |
|---|---|---|
| JieLi earbuds | RFCOMM `00001101-0000-1000-8000-00805f9b34fb` to the classic address (way 1) | read: `xo0.connectDeviceByMessage`, SDK default `UUID_SPP`; the app sets no custom SPP UUID in `i98.init` |
| JieLi, classic device that lists `ae00`/`ae97` in SDP | GATT over the classic link, service `ae97...fc`, write `ae98`, notify `ae99` | read: `u54` `searBoundDeviceSuccess`, `g98.connectGattDeviceBySpp` |
| Bluetrum earbuds | insecure RFCOMM `00001101` | read: `vb1` |
| Case with a screen (either) | BLE service `0000df97`, write `0000df98`, notify `0000df99` | read: `s61`, `l61` |
| WQ speakers | BLE service `00005700`, write `5701`, notify `5702` | read: `auh.init` |

The UUID `fe010000-1234-5678-abcd-00805f9b34fb` (seen in issues #273, #274) appears once, in `t5f` (the glasses OTA SPP manager, a copy of JieLi's). No earbud path uses it (checked: every split searched for it as text, UTF-16 and raw bytes; one hit, `classes5.dex`).

### 2.3 Authentication

- JieLi: the app sets `setUseDeviceAuth(true)` (preference `use_device_auth`, default true); the handshake (`RcspAuth`, `02 "pass"` and 17-byte challenges) is computed in `libjl_bluetooth.so` (exports `function_E1test`, `function_E21`, `register_jl_crypto`) with a built-in key. `blocked: keys or credentials; checked: com/jieli/bluetooth/impl/RcspAuth.java, BluetoothOperationImpl (isUseDeviceAuth), the library's exports.` Same position as boAt, KZ and GoBoult: send RCSP without it; a model that insists stays silent.
- Bluetrum: none. The app uses `dxa`, which passes at once. `ABAuthenticator` would load `libabauth`, which is in no split and nothing uses (checked: split library list).

## 3. Devices (server, `app/playback/series/detail` and `app/project/getInfo`)

pid and vid are hex. "Rec." is the per-product record: `1`/`2` = its `eqConfig.mode`, `-` = the server answered `data: null`, blank = not asked (speaker or glasses). Categories: EP true wireless, NC noise cancelling, OP open, GM gaming, SL sleep, OE headband, OA headband noise cancelling, AI "smart AI" earphones.

| pid | vid | List name | Cat. | Rec. | Record name / notes | App rules for this pid (section 7) |
|---|---|---|---|---|---|---|
| 6321 | 6801 | EQ27 | AI | 1 | EQ27 | |
| E001 | 80C0 | EQ33 | EP | 1 | EQ31 | |
| E002 | 80C0 | EQ5 | NC | 1 | HOCO EQ5 | |
| E004 | 80C0 | W68 | OE | 1 | HOCO W68 | single battery |
| E005 | 80C0 | W53 Plus | OA | 1 | HOCO W53 Plus ANC | single battery, no Transparent |
| E006 | 80C0 | BS65 | speaker | | | single battery |
| E008 | 80C0 | HT1 Pro | speaker | | | single battery, name 10 chars |
| E00A | 80C0 | HS1 | speaker | | | single battery |
| E00D | 80C0 | EQ34 Plus | NC | 2 | EQ34 Plus | |
| E00E | 80C0 | W63 | OA | 1 | W63 | single battery |
| E00F | 80C0 | EQ2 | EP | 1 | EQ2 Plus | |
| E010 | 80C0 | W35 Air | OE | 1 | W35 Air | single battery |
| E011 | 80C0 | W35 Max | OE | 1 | W35 Max | single battery |
| E012 | 80C0 | EQ35 | NC | 2 | EQ35 | wear detection |
| E013 | 80C0 | EA8 | OP | - | | |
| E015 | 80C0 | EQ32 | EP | 2 | EQ32 | noise section hidden (JieLi), rename keeps pairing |
| E016 | 80C0 | EQ100 | AI | 1 | HOCO EQ100 | |
| E017 | 80C0 | EQ36 | NC | 2 | HOCO EQ36 | wear detection, noise section hidden (JieLi) |
| E018 | 80C0 | W69 | OE | 2 | W69 Sorain BT headphones | single battery |
| E01B | 80C0 | W73 | OE | 1 | W73 | single battery |
| E01D | 80C0 | EQ37 | SL | 1 | HOCO EQ37 | sleep features |
| E01E | 80C0 | EA15 | OP | 1 | EA15 | no long press (Bluetrum) |
| E01F | 80C0 | W75 | OE | 2 | W75 | single battery |
| E020 | 80C0 | W76 | OA | - | | single battery |
| E021 | 80C0 | EQ38 | EP | - | | noise section hidden (JieLi) |
| E022 | 80C0 | EQ101 | NC | - | | |
| E023 | 80C0 | EA12 | AI | 2 | EA12 | noise section hidden (JieLi) |
| E028 | 80C0 | EQ43 | NC | 2 | EQ43 | |
| E02A | 80C0 | EQ2 Plus | EP | 2 | EQ2 Plus | rename keeps pairing |
| E02B | 80C0 | EQ30 | EP | 2 | EQ30 | rename keeps pairing |
| E02C | 80C0 | W35 | OE | 2 | W35 | single battery |
| E02D | 80C0 | EQ44 | NC | 2 | EQ44 | |
| E02E | 80C0 | EQ41 | EP | 2 | EQ41 | rename keeps pairing |
| E02F | 80C0 | EA16 | SL | 2 | EA16 (sleep eye mask) | sleep features, single battery |
| E030 | 80C0 | EA17 | OP | 2 | EA17 | |
| E031 | 80C0 | EA18 | OP | 2 | EA18 | rename keeps pairing |
| E032 | 80C0 | W74 | OA | 2 | W74 | single battery |
| E033 | 80C0 | EQ2 | EP | 2 | EQ2 | rename keeps pairing |
| E035 | 80C0 | EQ42 | GM | 2 | EQ42 | game skin, no rename |
| E036 | 80C0 | W126 | GM | 2 | W126 | game skin, no rename, single battery, reads EQ |
| E03A | 80C0 | EQ45 | EP | 2 | W79 | |
| E03C | 80C0 | EQ52 | AI | 2 | EQ52 | |
| F001 | 80C0 | HI170 | glasses | | | out of scope |
| F002 | 80C0 | W77 | glasses | | | out of scope |

The app also keeps pids 25346 (0x6302) and vids 0x5728 that the list does not name (`v44.initData`).

`eqConfig` is identical in every record, mode 1 or 2: nine presets (Chinese names; indexes 0-7 and 9) with the same ten gains as the app's own `EqCacheUtil` curves. **No reachable screen reads it** (section 6). Other record flags (`supportKeySetting`, `supportEditName`, `powerNum`, `headphonesNum`, `supportSleepModeNew`) are not read by any class in the app (checked: searched all sources); the rest are AI and translation features. Records for EQ34 Plus and EQ52 also carry `exceptionCode 3`, "The MAC address of the device is invalid" (the script sends no MAC).

## 4. JieLi (RCSP)

Frame: `FE DC BA flags opcode len(2, BE) body EF`. A command's flags are `C0`; its body is a sequence number then parameters. Identical to `GoboultJieli` / `KzRcsp` (read: `CommandBuilder`, `TwsOpImpl`, `RCSPController`).

| Opcode | Parameters | Use | Status |
|---|---|---|---|
| `03` | target info | SDK on connect | read |
| `07` | `FF mask(4)`: `0x10` equalizer, `0x2000` current noise mode, `0x4000` all noise modes | reads | read |
| `08` | `FF len type data` | equalizer (type 4), noise mode (type 13), volume (type 1) | read |
| `C1` | `FF FF FF FF` | settings: batteries, name, buttons, ids | read |
| `C0` | `len type data` (`len` = data + 1) | name (1), button (2), microphone (4), game mode (5) | read |
| `19` | `01 op timeout(2) way 01` | find | read |
| `FF` | vendor bytes | wear detection, sleep, factory reset | read |
| `E7` | restart | sent by the app after a rename | **NEVER_SEND** |

Settings attributes in a `C1` answer (`ParseHelper.parseADVInfo`, LTV): 0 batteries (left, right, case; top bit charging), 1 name, 2 buttons (`side, press, function` triples), 3 lights, 4 microphone, 5 game mode, 6 `vid uid pid`, 8 in-ear, 9 language.

Writes:

- **Noise mode**: `08 FF 0A 0D mode lmax(2) rmax(2) lcur(2) rcur(2)`. Modes 0 "Off", 1 "Denoise", 2 "Transparent" (header "Noise Control", `view_device_anc.xml`, `i68`). The app takes the earbuds' own entry for the mode and, for 1 and 2, sets both current levels to `max / 10 * 9` (`i98.setAncModelById`). The level slider is hidden on JieLi (`n98.intAncView` sets it false), though `i98.setAncModelByProgress` exists (12 steps: 0-4 transparency strong to weak, 5 off, 6-11 noise cancelling; level `step * max/5 + max/10`, transparency inverted).
- **Equalizer**: `08 FF 0C 04 mode g0..g9` (signed dB). If the earbuds flag a parametric ("dynamic") equalizer: `08 FF <n+3> 04 (mode|0x80) n g...` (`CommandBuilder.buildSetEqValueCmd`).
- **Button**: `C0 04 02 side press function`; side 1 left, 2 right; press 1 single, 2 double, 3 triple, 4 long.
- **Name**: `C0 n+1 01 name`, 20 characters (`dialog_edit_device_info.xml`). The app then restarts the earbuds (`i98.z.onSuccess` with `isImmediately`, from `EditDeviceDialog`) and, except on the pids marked "rename keeps pairing", removes the phone's pairing.
- **Find**: ring `19 01 01 00 3C way 01` (way 0 both, 1 left, 2 right); stop `19 01 00 00 3C 00 01` (`i98.findDevice`, `SearchDevParam.getParamData`).
- **Volume** (only when the earbuds lack volume sync): `08 FF 02 01 volume` (`v98`).
- **Microphone**: the app writes `C0 02 04 01` (Automatic) by itself every time the home card opens (`v98.init` to `p98.setMicChannel`). There is no control for it on a reachable screen. Do not copy the unasked write.
- **Game mode**: `C0 02 05 01|02` exists (`i98.setWorkMode`) but no reachable screen calls it.

Vendor commands (opcode `FF`, bytes after the sequence number):

| Bytes | Meaning | Models | Status |
|---|---|---|---|
| `FF FD F6 00` | ask wear detection | E012, E017 | read |
| `FF FD F6 01` / `02` | wear detection off / on ("Wear detection"; "Audio will pause when headphones are removed, and resume when you wear them again.") | E012, E017 | read (`WearTestBean`, `DeviceAncViewFragment`) |
| from earbuds `FF FD F6 01` / `02` | its state; the app answers the command (`f98.responseCustomParam`) | same | read |
| `FF F6 F3 01` | ask sleep state (sent on opening) | E01D, E02F | read; reply meaning inferred from the handler |
| from earbuds `FF F6 F3 00/01/02` | off / light / deep | same | inferred |
| `FF F6 F4 00/01/02` | sleep off / "Light Sleep" / "Deep Sleep" | same | read |
| `FF F6 F9 00` / `01` | play / pause the stored sound | same | read |
| `FF F6 F5 01` | ask whether a sound plays; reply `F5 00` playing, `F5 01` not | same | inferred |
| `FF F6 F0` ; `FF F6 F1 nn` | ask current sound ; play sound `nn` | same | read |
| `FF F6 F2 FF` | ask the timer; the app reads the last byte of the reply | same | read |
| `FF F6 F2 FC mm mm` | timer in minutes (BE); 0 is followed by `FF F6 F2 FD 00` | same | read |
| `FF F6 F2 FD 01/02`, `F6 F6 01`, `F7 01`, `F8 01` | constants in `o98`, no reachable sender | | read |
| `FF F6 FA` | factory reset (sleep models) | | **NEVER_SEND** |
| `FF FD F5 01` | factory reset | | **NEVER_SEND** |

Sleep labels: "Sleep Mode", "Light Sleep", "Deep Sleep" (with their tips `string_sleep_shallow_tip`, `string_sleep_deep_tip`), "Set Auto-Off Timer", "None", "Custom Timer". The sounds themselves come from the server (`app/sleep/list`) and are copied into the earbuds' storage with JieLi's file transfer. `blocked: the vendor's media is not copied and the transfer writes the earbuds' storage (owner's decision); checked: SleepActivity, jw0, the o10 paths.` PairFree can offer mode, timer and the sounds already stored.

### 4.1 JieLi buttons (screen "Shortcut", "Tap Control" on sleep models; `ComKeySettingFragment`, `KeySetDialog`)

Rows are whatever attribute 2 reports. Sides "Left"/"Right", presses "single click", "double click", "three click", "long click". Sleep models drop single click (`m98`). Picker list and order (`i98.getKeyFunctionList`):

| Value | Label |
|---|---|
| 5 | Play/Pause |
| 9 | Volume Up |
| 10 | Volume Down |
| 3 | Previous Track |
| 4 | Next Track |
| 2 | Voice Assistant |
| 255 (12 on sleep models) | ANC Control (only if the earbuds report noise cancelling) |
| 14 | Sleep Mode (sleep models only) |
| 0 | None |

The row text of the current function comes from the bundled table for the chip type (`yoc.getCacheProductMessage`): `ac693x` (SDK type 2) and `ac697x` (4): 0, 2, 3, 4, 5, 9, 10; the neckband form of ac693x (advert version 3): left only, 0, 3, 4, 5, 9, 10; `manifest_headset` (10): adds 12 "ANC" and 14 "Sleep Mode". In the ac693x and ac697x tables value 2's English title is wrong ("Previous Track"; the Chinese title says voice assistant). Defaults come from the earbuds.

## 5. Bluetrum (ABmate)

Frame: `seq(0..15) command type(1 request, 2 response, 3 notification) ((count-1)<<4 | index) length payload` (read: `red`, `iid`, `jid`). Payload per frame is 15 until the earbuds report their packet size (tag `FF`), then `packet - 5`. Identical to `GoboultFrames`.

On opening: `27` with `FF 00`, then `27` with `tag 00` for tags 1 to 24 and `FE` (`j44.defaultInfoRequest`).

A response to `20`, `23`-`32` is one byte, 0 = success; to `21`/`22` it is `type 01 status` triples. Notifications: command `28` carries `tag length value` entries; other notifications use the tag as the command.

| Tag | Value (parser) |
|---|---|
| 1 | left, right, case; top bit charging (`x44`, `n34`) |
| 2 | firmware, 4 bytes, little-endian |
| 3 | name |
| 4 | `count mode gains` (current equalizer) |
| 5 | `type 1 function` entries (buttons) |
| 6 volume, 7 playing, 8 work mode (0/1), 9 in-ear, 10 language, 11 auto answer, 13 is a pair, 14 pair connected, 15 light, 22 left is main, 24 3D sound | one byte |
| 12 | noise mode 0 off, 1 noise cancelling, 2 transparency |
| 16 | firmware checksum (4, reversed) |
| 17 / 19 ; 18 / 20 | noise cancelling level / count ; transparency level / count |
| 21 | `count, then (mode, gains)` |
| 23 | colour (4) |
| `FE` | capabilities (2) |
| `FF` | largest packet (1) |

| Command | Payload | Screen use | Status |
|---|---|---|---|
| `20` | `0A mode g0..g9` | equalizer | read |
| `22` | `type 01 function`; types 1 L single, 2 R single, 3 L double, 4 R double, 5 L triple, 6 R triple, 7 L long, 8 R long | Shortcut | read |
| `27` | tags | reads | read |
| `2A` | 0..5 | Find device | read; meanings inferred |
| `2C` | 0 Off, 1 Denoise, 2 Transparent | Noise Control | read (`yj8`) |
| `2D` | name bytes | Edit name | read |
| `30` / `31` | noise cancelling / transparency level | sent 200 ms after a mode tap with level 4 (`yj8`, `nk8.setAncModelByProgress`); slider shown only on pid E027, which the list does not have | read |
| `25` | 0/1 game mode | defined and wired (`nk8.setWorkMode`), no reachable switch | read |
| `21`, `23`, `26`, `29`, `2B`, `2E`, `32` | music control, auto-off, in-ear, language, auto answer, light, 3D sound | request classes exist, **never constructed** (checked: every `new` and factory call) | read |
| `24` | none | factory reset | **NEVER_SEND** |
| `2F` | none | clear pairing (sent when a device is deleted from the app) | **NEVER_SEND** |

Find values (`nk8.findDevice`, inferred from the sequences): both = `01`; left only = `05` then `02` 300 ms later; right only = `03` then `04`; stop = `00`, `03`, `05` 100 ms apart. So 0 stop, 1 ring both, 2 ring left, 3 stop left, 4 ring right, 5 stop right.

Buttons, picker order (`nk8.getKeyFunctionList`, not filtered by model): 8 Game Mode, 7 Play/Pause, 5 Volume Up, 6 Volume Down, 3 Previous Track, 4 Next Track, 2 Voice Assistant, 1 Redial, 0 None. No "ANC Control" for true wireless here (the screen-case form has 9). Pid E01E hides the long-press rows.

## 6. Screens, and what is dead code

Reachable: home card (`JLHomeFragment` / `LxHomeFragment` / `WqSpeakerFragment`), `DeviceSetActivity` with `DeviceSetRootView` (noise, `ComKeySettingFragment`, `EqualizerBaseFragment`), `EqInfoActivity` (custom EQ), `SearchDevice02Activity` (find), `SleepActivity`, rename dialog.

**Nothing starts** (checked: every reference to each class name): `JLEqualizerActivity`, `LxEqualizerActivity`, `BoxEqualizerActivity`, `JLKeySettingActivity`, `LxKeySettingActivity`, `KeyBoxSettingActivity`, `JLBaseSetActivity`, `LXBaseSetActivity`, `DevSettingDetailsActivity`, `LxConnectActivity`, `JLKeySettingFragment`, `DeviceInfoActivity`. They hold the JieLi light, microphone, game-mode and in-ear lists (`DevSettingDetailsActivity`, attributes 3, 4, 5 and 8 with the bundled tables), the server's nine presets and further button screens. Treat those as "defined, not offered"; the owner may decide to offer what the earbuds report.

Settings menu (`DeviceSetActivity`): "Edit name" (hidden on E035/E036), "Find device", "Reset to Factory Settings" (**sends reset**), "Clear Pairing Records" (**also sends the factory reset**: `u44.clearCache` calls `reSetFactory`), "OTA Upgrade" (firmware, **NEVER_SEND**).

Home volume dial: phone media volume (and command type 1 on JieLi without sync). Shortcut screen also shows a fixed "Hang Up" / "Answer/Hang Up" row that writes nothing.

AI chat and translation screens temporarily rewrite the single taps to left = 3, right = 4 and restore them (`u44.setNewKeySetting` / `recoveryKeySetting`). Not a setting; do not copy.

### 6.1 Equalizer (the reachable one)

Ten bands, labelled 30, 60, 120, 250, 500, 1K, 2K, 4K, 8K, 16K (`BleEqNewBean.DEFAULT_EQ_FREQS`; the writes carry gains only). Custom slider range **-5 to +5** (`VerticalSeekBarView`); presets go up to +10. No band frequency or Q.

Four presets on the device page (`EqualizerBaseFragment.initView`), each sent as `mode` + ten gains:

| mode | Label | Gains | Label on game skin (E035, E036) | Gains there |
|---|---|---|---|---|
| 0 | Normal | 0,8,8,4,0,0,0,0,2,2 | Music | 3,1,0,-2,-4,-4,-2,0,1,2 |
| 1 | Bass Boost | 3,1,0,-2,-4,-4,-2,0,1,2 | Game | 0,8,8,4,0,0,0,0,2,2 |
| 2 | Bass Reduction | -2,0,2,4,-2,-2,0,0,4,4 | Bass Boost | -2,0,2,4,-2,-2,0,0,4,4 |
| 3 | Classic | 0,0,0,4,4,4,0,2,3,4 | Bass Reduction | 0,0,0,4,4,4,0,2,3,4 |

(The gains are sent exactly so: "Normal" really carries the app's "Classical" curve.)

"Custom Equalizer" (`EqInfoActivity`): the fixed first entry "Custom" (cannot be renamed or deleted) is built without a mode, so it is sent with **mode 0**; user-added entries are sent with **mode 9 on JieLi** and **32 on Bluetrum** (`nk8.setEqInfo`). The app never reads the equalizer back except `queryEqInfo` on E036.

The unreachable screens' table, for reference: 0 Default (flat), 1 Classical, 2 Pop, 3 Rock, 4 Jazz, 5 Country, 6 Blues `-3,6,-3,3,-2,0,4,7,9,10`, 7 Classic `0,0,0,0,0,0,-6,-6,-6,-8`, 8 Electronic `6,5,0,-5,-4,0,6,8,8,7`, 9 Custom; there custom is mode 6 (JieLi) / 20 or 32 (Bluetrum).

## 7. Per-model rules (`v44`, by product id)

- Single battery, and then no Shortcut section (`DeviceSetRootView` adds `ComKeySettingFragment` only when `isShowSetView`): E004, E005, E006, E007, E008, E009, E00A, E00E, E010, E011, E018, E019, E01A, E01B, E01F, E020, E024, E025, E026, E02C, E02F, E032, E036.
- No Transparent button: E005, E024.
- Noise section hidden on the JieLi path even if reported (`n98`): E015, E017, E021, E023. Otherwise JieLi shows it when the earbuds report noise cancelling and a non-empty mode list; Bluetrum when tag 12 arrives.
- Noise level slider (Bluetrum): E027 only.
- Wear detection: E012, E017.
- Sleep (`u54.isSleepModeDevice`: E01D, E02F): the sleep screen's entry on the noise card is shown for E01D (`v44.getIsSupportSleepMode`); the sleep switch on the equalizer page is shown for E02F (`v44.isShowSleepGlasses`).
- No long press (Bluetrum): E01E.
- Game skin, no rename row: E035, E036.
- Rename without removing the phone's pairing: E015, E02A, E02B, E02E, E031, E033, E037, E03D.
- Name length: 10 for E008 in `getDeviceNameMax`, otherwise 20.

## 8. Other stacks (not earbuds PairFree would build now)

**Case with a screen** (no listed product; `s61`, `l61`, `x24`): BLE `88 88 cmd type(1 ask/set, 2 answer) len data`. 1 battery (`status, left, right, case`), 2 EQ get, 3 noise support, 4 noise get, 5 buttons get, 6 EQ set (`01 mode`), 7 noise set (`01 mode`), 8 button set (`02 action function`; actions 0-3 left single/double/triple/long, 4-7 right), 9 name, 10 find (`01 way`), 11/12 volume get/set, 13 SD state, 14 status, 15 link status, **18 factory reset (NEVER_SEND)**, 19/20 sleep music in/out, 21/23 packet size, 24-26 wallpaper, 36/37 game mode (1 off, 2 on).

**WQ `57 51`** (speaker screens; `buh`, `cuh`, `zth`): `57 51 cmd len(2) data 57 51`. 0 battery (left, case, right), 1 play state, 2 name, 3 EQ (`mode` for presets; `65` + ten gains each +10 for custom), 4 audio input, 5 light, **7 factory reset (NEVER_SEND)**, **8 power off (NEVER_SEND without confirmation)**, 9 sound effect. Speakers are out of scope.

## 9. Server data

- Base `https://sg-hoco.hocotech.net/api/` (the Play build: `BuildConfig.IS_GP_VERSION`; the other build uses `hoco.hocotech.net`).
- Fetched without sign-in, GET only, 4 s apart, headers `appVersion`, `osType`, `language`, `User-Agent` and (for the record) `project: <pid>-<vid>` in decimal. No MAC, uid, token or location. Nothing was refused.
  - `app/playback/getType` (empty list), `app/playback/series`, `app/playback/series/detail?pageNum=1&pageSize=1000` (44 products), `app/project/getInfo` for the 39 headphone pid-vid pairs (35 records, 4 null).
- Not requested: `app/account/registerTourist` (creates an account), every login, AI, translation, feedback and OTA path, `app/sleep/list`, `app/project/getDeviceNameList` (the glasses screens' list), images.
- The app sends its own MAC and uid headers with these; they are not needed.

## 10. NEVER_SEND

| Stack | What |
|---|---|
| JieLi | custom `FF FD F5 01` and `FF F6 FA` (factory reset); `E7` restart (offer only behind a confirmation; the app sends it after a rename); function command `0E` restore; all OTA `E1`-`E8` |
| Bluetrum | `24` factory reset; `2F` clear pairing; `23` auto-off (on GoBoult's notes value 0 powers off); every OTA path |
| Screen case | `88 88 12` factory reset; wallpaper `18`-`1A` |
| WQ | `57 51 07` factory reset; `57 51 08` power off |

A rename on JieLi should not be followed by the app's restart and unpairing without the user's confirmation.

## 11. The requested models (issues #268, #273, #274; wishlist `mivi-hoco-acwo-onn-generic`)

**Not covered by this app.** Neither the app's code and assets nor any server reply names EQ10 Plus, EQ22 ANC, ES78 or BW93, or the word Borofone (the only "EQ10" hits are EQ100). No product id maps to them. The three reports show serial `00001101` plus `fe010000-...`, not JieLi's `ae00`; the app does not use `fe010000` on any earbud path (section 2.2).

`blocked: only a report can tell whether these speak either protocol; checked: all splits, every source and asset searched for the names and the UUID, the 44-product list and 35 records.` What would settle it: a read-only probe on serial (`00 27 01 00 02 FF 00`, and `FE DC BA C0 03 00 06 01 FF FF FF FF 00 EF`), or their BLE advert (company `0x0642` or JieLi's with id 80C0/6801/5728), or a screenshot of hoco.music showing them connected. Issues #268/#273/#274 should not be told they are supported when HOCO ships.

## 12. Building it: detection, vectors, differences

Detection proposal: brand word "hoco" in the Bluetooth name, serial `00001101`, the two read-only probes as for GoBoult; model rules by name against the list (names presumably "HOCO EQ36" and so on; inferred from the server's record names and issue #268). On JieLi the pid from settings attribute 6 is better than the name. Using the Bluetrum advert for the pid needs `BLUETOOTH_SCAN`.

Differences from PairFree's GoBoult stacks (same frames):

- JieLi "Voice Assistant" is **2** here (12 on GoBoult); noise control is 255, or 12 on sleep models; sleep is 14.
- Custom EQ mode is 9 (JieLi) and 32 (Bluetrum); range -5..5; four presets with the curves above.
- JieLi noise levels: 90 % of the earbuds' largest, no slider.

Vectors (hand-built from the serializers; `read`, not emulated; `ss` = sequence):

| Name | Bytes |
|---|---|
| bt_info_packet_size | `00 27 01 00 02 FF 00` |
| bt_noise_off / denoise / transparent (seq 1) | `01 2C 01 00 01 00` / `...01` / `...02` |
| bt_level_nc_4 (seq 2) | `02 30 01 00 01 04` |
| bt_eq_normal (seq 0) | `00 20 01 00 0C 0A 00 00 08 08 04 00 00 00 00 02 02` |
| bt_key_left_double_next (seq 0) | `00 22 01 00 03 03 01 04` |
| bt_find_both (seq 0) | `00 2A 01 00 01 01` |
| jl_eq_bass_boost | `FE DC BA C0 08 00 0F ss FF 0C 04 01 03 01 00 FE FC FC FE 00 01 02 EF` |
| jl_key_left_single_playpause | `FE DC BA C0 C0 00 06 ss 04 02 01 01 05 EF` |
| jl_find_left / stop | `FE DC BA C0 19 00 07 ss 01 01 00 3C 01 01 EF` / `... ss 01 00 00 3C 00 01 EF` |
| jl_wear_ask / on | `FE DC BA C0 FF 00 05 ss FF FD F6 00 EF` / `... F6 02 EF` |
| jl_sleep_deep | `FE DC BA C0 FF 00 05 ss FF F6 F4 02 EF` |
| jl_settings_read | `FE DC BA C0 C1 00 05 ss FF FF FF FF EF` |

Upstream differences: none; no open-source project was used.

## 13. Open questions

1. Which chip each product uses. `blocked: not in the app or server; checked: both server endpoints' fields, the app's tables.` A user's report (SDP services, or the probe's answer) settles it per model.
2. Whether JieLi models answer without authentication. `blocked: keys or credentials (the handshake); checked: RcspAuth, libjl_bluetooth.so exports.` A user report.
3. HOCO Bluetooth names per model. `blocked: the app never matches names; checked: k98, ok8, auh, u54.` Reports.
4. EQ10 Plus, EQ22 ANC, ES78, BW93: section 11.
5. Find values `2A` 0..5 and the sleep replies are inferred; a recording would confirm them.
6. For the owner: offer the reachable four presets plus custom only (what the app shows), or also the nine presets the app and server define but never display, and the game mode / microphone switches of the dead screens?

## 14. What remains unread, and why

- `assets/auth.properties`: credentials file, not opened.
- `com.hc.glasses` (smart glasses), AI, translation, voice notes, wallpaper, mall and statistics code: not earbud controls.
- Speaker screens (`WqLampModeFragment`, `WqMusicModeFragment`, sound-card and soundbox assets): speakers are out of scope; WQ frames are listed in section 8.
- JieLi SDK internals for watches, file browsing, OTA: out of scope or never sent.
- Native libraries other than `libjl_bluetooth` (exports), `libjl_enc` (`HashDecryption.decryptData`, the advert hash check, not needed to read an advert) and `libjl_eq` (curve plotting): media, video and support libraries.
