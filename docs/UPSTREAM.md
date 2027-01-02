# Where PairFree differs from other open-source projects

PairFree works each brand's protocol out from the brand's own app first, and from recordings of that app
talking to real earbuds ([the source order in docs/ADDING_A_VENDOR.md](ADDING_A_VENDOR.md#standing-decisions-owner)). Open-source projects for the same brands are a check and fill
gaps. Where the vendor's app or a recording shows something an open-source project does differently, it is
listed here, with the evidence, so it can be reported to that project as an issue or a pull request.

Each entry says what PairFree found, where the evidence is, and whether it has been reported yet. A project
whose code PairFree may only use for facts (an AGPL or unlicensed project) can still get an issue.

Add an entry whenever a brand's work finds such a difference, in the same change that records it in the
brand's protocol doc. When it is reported, add the link; when the project fixes it, say so and leave the entry.

## OpenSCQ30 (Soundcore)

[github.com/Oppzippy/OpenSCQ30](https://github.com/Oppzippy/OpenSCQ30), GPL-3.0-or-later.

| What | PairFree's evidence | Reported |
|---|---|---|
| Space A40 (A3936): turning one side's single press off. OpenSCQ30 turns both sides' single, double and long presses off together; the Soundcore app sends `04 83` for the chosen side only, and the next state still has the other side on. | Owner's recording, `data/soundcore/reports/A3936_06.43.txt`; `docs/soundcore/PROTOCOL.md` section 6 | No |
| Space A40 EQ write: the Soundcore app sends gender `FF` where OpenSCQ30 sends `00`, and an empty HearID curve as `FF` bytes ending in `00` where OpenSCQ30 sends all `FF`. | Same recording; `docs/soundcore/PROTOCOL.md` section 8 | No |
| Q20i (A3004) EQ presets: the Soundcore app uses the A3005's preset set (Bass Booster as preset `7E 7E`, Rock ending +4, +5 dB), not the common set OpenSCQ30 gives the A3004. | User's recording, GitHub issue #11, `data/soundcore/reports/A3004_05.08.txt`; `docs/soundcore/PROTOCOL.md` section 12 | No |
| Q20i (A3004) noise mode: the Soundcore app writes `06 81` with six bytes, the four sound mode bytes then the wind noise suppression bit (`01`) and the adaptive sensitivity as reported (`FC`); OpenSCQ30 writes the four. | User's recording, GitHub issue #11, and the app's own code (`A3004CmdService.M0`, Soundcore 5.0.35); `docs/soundcore/PROTOCOL.md` section 12 | No |
| Sport X20 (A3968) noise-control cycle for a single earbud: OpenSCQ30 reads `value >> 4` (the high nibble) for the single-earbud group. The Soundcore app reads six bits (`A3968AnalysisService`: `BytesUtil.K(b, 1)` to `K(b, 6)`, where `K(b, n)` is `(b >> (n - 1)) & 1`) and writes them with `CmmBtCmdService.F0` (bits 1, 2, 4, 8, 16, 32), so the single-earbud group is bits 3 to 5; the same for the Liberty 4 NC, the Liberty 4 Pro, P40i, Liberty 5, A30i, Liberty Buds and P31i. The Liberty 5 Pro pair, the P42i and the Liberty Buds 2 have the adaptive mode and keep four bits per group. OpenSCQ30 has no sample with the single-earbud group set. | Soundcore 5.0.35 `A3968AnalysisService`, `D1205AnalysisService.e1`, `BytesUtil.K`, `DeviceInfoUtil.O`; `docs/soundcore/PROTOCOL.md` section 14 | No |
| Sleep A20 (A6611): OpenSCQ30's library does not support it. A user's recording confirms its EQ (bytes 30-51), touch controls (53-56) and sleep timer (67-70, `15 85` writes, `15 03` reads). | User's recording, GitHub issue #8, `data/soundcore/reports/A6611_03.22.txt`; `docs/soundcore/PROTOCOL.md` section 11 | No |
| Sleep A20 prompts and alarms: the A20's auto power-off and mode switch prompts are `10 77` and `10 75` (`CmmBtCmdService.N3`, `O1`), the numbers OpenSCQ30 gives the A30's noise cancelling prompt and calls-in-Bluetooth switch (A30: `10 9E`, `10 9F`). The A20's alarm record is seven bytes when read (the A30's eight) and written as eight with a snooze of 0. OpenSCQ30 keeps the D1301's alarm writes unreachable (`set_alarm` is `#[allow(dead_code)]`); PairFree builds them. | Soundcore 5.0.35 `A6611AnalysisService.e1`, `Cmm2BtAnalysisRDService.r0`, `CmmBtCmdService.m3`; `docs/soundcore/PROTOCOL.md` section 11 | Possibly (the A20's prompt numbers) |
| A3951 family (A3930, A3931, A3935, A3951) noise-control cycle: not a state byte but `06 02` (read, three flags) and `06 82` with three bytes (ANC, transparency, normal); OpenSCQ30 lists no cycle for them. | Soundcore 5.0.35 `A3951DeviceManager.Q0`, `b0`, `Q1`; `docs/soundcore/PROTOCOL.md`, The 2026-12-12 audit | Possibly |
| Touch-control reset (`04 82`): OpenSCQ30 lists `reset_button_configuration` for 40 models; the Soundcore app's shared controls screen ends in a Reset footer for 16 more (A3035, A3040, A3062, A3943, A3944, A3968, A3994, D1101, D1102, D1105, D1203, D1204, D1206, D1302, D1303, A6611). | Soundcore 5.0.35 `LeftCustomFragment.initView`, `CustomUIViewModel.k`; `docs/soundcore/PROTOCOL.md` section 11 | Possibly |
| Models the Soundcore app 2.9.9 reads without a feature OpenSCQ30 lists for them (`soundcore_app.lacks` in `data/soundcore/devices.json`). | Soundcore app 2.9.9's parsers; `docs/soundcore/PROTOCOL.md` section 10 | No |
| Rock preset: the exposed Soundcore 3.3.0 tables for A3040/A3936/A3947/A3952/A3953 store visible gains `3, 2, -1, -1, 1, 3, 3, 3`; the recorded OpenSCQ30-derived `type_2` table stores `3, 2, -1, -1, 1, 3, 4, 5`. This is a raw-table discrepancy; final EQ serialization and hardware behavior have not been compared, and PairFree's preset data is unchanged. | [Protocol follow-up, 2026-11-13](soundcore/PROTOCOL_RESEARCH_2026_11_13.md): actual A3947/A3953 `g(17)` getters executed offline; all five source matrices compared. External fixtures: `E:\Builds\research\soundcore-protocol-2026-11-13\builder-probe\eq-results.json` and `preset-comparison.json`. | No |
| P30i (A3959) and R50i NC sound mode block: OpenSCQ30 names the sixth byte "adaptive noise cancelling sensitivity level" (a slider 0 to 10) and reads the third as the ambient mode again; the Soundcore app's own code reads the third as the transparency option and the sixth as `isEnvironmentDetection` (1 means on), and no screen of the app offers a sensitivity slider or shows "wind detected". A user's R50i NC found the slider returns to 0. P31i (D1202) and R60i NC share the ANC page; their block is eight bytes with the side tone at the third byte. | Soundcore 5.0.35, `A3958AnalysisService.y3`, `A3958CmdService.M0`, `D1202AnalysisService.y3`, `D1202CmdService.M0` (`docs/soundcore/PROTOCOL.md` section 14); GitHub issue #43 | No |
| P30i (A3959) and R50i NC sound modes write: the Soundcore app sends the mode in the first byte and 0 in the third, and 0 for the sensitivity byte the earbuds report as `FF`; OpenSCQ30 writes the mode twice. PairFree keeps the third byte as reported and writes 0 for `FF`. | User recording, GitHub issue #45, `data/soundcore/reports/A3959_01.65.txt`; `docs/soundcore/PROTOCOL.md` section 14 | No |
| Liberty 5 (A3957) reply byte 136: OpenSCQ30 calls it "immersive experience" (disabled or enabled). The Soundcore app reads the byte at that place as the spatial audio switch, followed by the effect and the sound mode (`A3957AnalysisService`, `D3DolbySoundHandler` writes `10 81` with the three), and the A3957 has no game or movie immersive item; the P40i and P41i's immersive experience (game or movie) is a different byte (status in the high four bits, `12 81`). | Soundcore 5.0.35 `A3957AnalysisService`, `A3957MainVM`, `HomeImmersiveItemBinder`; `docs/soundcore/PROTOCOL.md` (the 2026-12-12 audit) | No |
| P20i, P25i, R50i (A3949): OpenSCQ30 takes no vendor service for the family. The Soundcore app opens a service of each product's own, `0cf12d31-fac3-4553-bd80-d6832e7b3949`, `...394a` and `...394b` (`A3949ProductModel`, `A3949P25ProductModel`, `A3949R50ProductModel.getSppUUID`); an R50i that lists none could not be opened on the serial port (issue #189). | Soundcore 5.0.35 product models; `docs/soundcore/PROTOCOL.md` section 1 | No |
| A3954 (Liberty 4 Pro) noise slider (1 to 11): on a real pair 1 to 5 is transparency and 7 to 11 noise cancelling; OpenSCQ30's a3954 module reads 1 to 5 as noise cancelling and 7 to 11 as transparency. A slider sent on the wrong side for its mode is moved back by the earbuds. | A user's Liberty 4 Pro, firmware 04.29 (pull request 42, issue #50 with a screen recording; `docs/soundcore/PROTOCOL.md` section 14) | No |
| A3954 (Liberty 4 Pro) sound modes write: the Soundcore app sends five bytes (mode, slider, automatic pressure update, wind noise suppression, `FF`); OpenSCQ30's `SoundModes::bytes` sends four. | Soundcore 5.0.35, `A3954CmdService.M0` (`docs/soundcore/PROTOCOL.md` section 14) | No |
| A3954 state: the app reads `easyChatOn` right after the spatial audio triple, then the dual-device audio focus byte, then the EQ compensation byte (pull request 42 split the second byte from the first). | Soundcore 5.0.35, `A3954AnalysisService.e1` | No |

## GalaxyBudsClient (Samsung)

[github.com/timschneeb/GalaxyBudsClient](https://github.com/timschneeb/GalaxyBudsClient), GPL-3.0.

| What | PairFree's evidence | Reported |
|---|---|---|
| Finding a renamed pair by the model id in its service list: GalaxyBudsClient has the lookup, but its parsing reads the UUID's prefix instead of the id, so it never matches. | Samsung's Galaxy Buds plugin 9.0.10 (`BluetoothUuidUtil.getDeviceIdFromUUID`); `docs/samsung/PROTOCOL.md` section 4 | No |
| Buds4 family state bytes 40 to 50: GalaxyBudsClient reads a hearing test value at 40, no auto adjust sound, and lighting at 50, so charging, extra clear calls and extra high ambient land on the wrong bytes. | Samsung's plugin; `docs/samsung/PROTOCOL.md` section 12 | No |
| Buds4 family writes that differ: 121 (touch and hold's modes), 130 (ambient per earbud, no tone), 144 (touch lock, 10 bytes), 146 (touch and hold codes and each side's assistant), 175 (seamless connection, 1 = on), and the custom curve as equalizer 6 before 134 and 137. | Samsung's plugin; `docs/samsung/PROTOCOL.md` section 12 | No |
| Galaxy Buds3 state bytes from 41: GalaxyBudsClient has head tracking at 41 and a lighting byte; Samsung's Buds3 plugin has auto adjust sound at 41, head tracking after it, no lighting byte, then adapt sound, the hot command version, voice boost, volume normalization and the digital assistant. Buds2 Pro revision 14 and later adds voice boost and volume normalization. | Samsung's Buds3 and Buds2 Pro plugins (`jellymgr`, `zenithmgr`); `docs/samsung/PROTOCOL.md` section 13 | No |
| Models GalaxyBudsClient lacks: Buds On (SM-U600), H1 (SM-U700), T1 (SM-R545), with their model ids. | Samsung's plugin; `samsung_app` in `data/samsung/devices.json` | No |
| Buds FE (SM-R400N) and Buds Core (SM-R410): GalaxyBudsClient's spec lists `double_tap_volume` for both, but neither model's own plugin (`pearlmgr`, `pianomgr` 8.5.26070351) wires the row into its Labs screen or references `DoubleTapSideActivity`, though the class, its layout and its string survive in both APKs as dead code from the shared `hearablemgr` library. Samsung's `budsunitemgr` plugin for the Buds4 family already omits the same feature for the same reason (section 12 above). | `pearlmgr` and `pianomgr` 8.5.26070351, decompiled outside the repo (GitHub issue #528); `samsung_app.features` for SM-R400N and SM-R410 in `data/samsung/devices.json`; `docs/samsung/PROTOCOL.md` section 7 | No |

## Gadgetbridge (Sony)

[codeberg.org/Freeyourgadget/Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge), AGPL-3.0.

| What | PairFree's evidence | Reported |
|---|---|---|
| Table set 2's noise control reply `17`: 7 bytes in Sony's app; Gadgetbridge reads 8 from the WF-1000XM4, laid out like `15`. Possibly both are right for different firmware; PairFree goes by the length. | Sony / Sound Connect 13.3.0; `docs/sony/PROTOCOL.md` section 5 | No |

## Gadgetbridge (EarFun)

[codeberg.org/Freeyourgadget/Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge), AGPL-3.0 (facts only). Read at commit 562ae7700189.

| What | PairFree's evidence | Reported |
|---|---|---|
| EQ master gain: EarFun's app writes `FE 98` (-6 dB) on the Qualcomm models (`Qualcomm10Equailzer`, `Qualcomm6Equailzer`); Gadgetbridge writes `FF 98` (-1.7 dB). | EarFun Audio 20.1.61; `docs/earfun/PROTOCOL.md` section 6 | No |
| EQ gain steps: EarFun's app maps its 21 slider positions on the 10-band models to -6, -5, -4, -3.5 .. 3.5, 4, 5, 6 dB (half-dB steps near 0), and on the 6-band models (Air S) sends the position itself in dB, up to 10 dB; Gadgetbridge sends 0.6 dB a step on both. | Same; `gainQcc` and `Qualcomm6Equailzer.getSendGain` | No |
| The Air Pro 4+ and 5 (not in Gadgetbridge) end each EQ band with `0D` (`TW700Equailzer`). | Same | No |
| In-ear detection on the Air Pro 4: Gadgetbridge's single switch writes `0349` 00 (on) or 01 (off) and reads `034A`, 00 meaning on; EarFun's app on TW600 does the same (`emulator_vectors.json` case `0349`: off 01, on 00). They agree. | EarFun's app on TW600 (`docs/earfun/VIRTUAL_TESTING.md`) | No |

## bosectl (Bose)

[github.com/aaronsb/bosectl](https://github.com/aaronsb/bosectl), MIT.

| What | PairFree's evidence | Reported |
|---|---|---|
| Multipoint (1.10): bit 0 is on, bit 1 supported, bit 2 can be turned off. bosectl reads bit 1 as on. | Bose's app 13.3.4; `docs/bose/PROTOCOL.md` section 6 | No |
| The button's action masks (1.9): Bose's app reads bit 0 in the last byte; bosectl reads them the other way round. | Bose's app 13.3.4; `docs/bose/PROTOCOL.md` section 6 | No |
| Mode configuration (31.6), 48-byte status: the wind block is byte 46 (bosectl: 45, with 46 unknown); its 47-byte parser agrees with the app. | Bose's app 13.3.4, `AudioModesModeConfigResponse`; `docs/bose/PROTOCOL.md` section 7 | No |
| Mode list: the app lists modes whose prompt is not None; bosectl treats a blank or "None" name as a free slot. The 31.3 switch carries the voice prompt flag 1 in the app's list; bosectl lets the caller choose (default 0). The level of a mode is a 31.6 SETGET, and 31.9 resets a mode: not in bosectl. | Bose's app 13.3.4; `docs/bose/PROTOCOL.md` section 7 | No |

## nada and nadamas (Nothing and CMF)

[github.com/chukfinley/nada](https://github.com/chukfinley/nada), [github.com/ezvk/nadamas](https://github.com/ezvk/nadamas), MIT.

| What | PairFree's evidence | Reported |
|---|---|---|
| EQ preset numbers (`C01F`, `F010`): Nothing X uses 0 balanced, 1 voice, 2 more treble, 3 more bass, 4 Dirac, 5 custom, consistently in three places; nada and nadamas number them in screen order (1 more bass, 3 voice). Not settled on hardware yet. | Nothing X 3.4.15; `docs/nothing/PROTOCOL.md` section 5 | No |

- **Ear (3a) bass boost (2026-12-01):** nadamas lists it; Nothing X 3.10.5's feature table has the model's `ultraBass` off. PairFree follows
  Nothing X.

## Earshot (Skullcandy / Bragi, research only)

[github.com/HellzYeahh/earshot](https://github.com/HellzYeahh/earshot), MIT. Read at revision
`a581f96efb5a91b0622a5be9600a02a72b4e1649` on 2026-11-06. Its Crusher 1080 ANC implementation is
explicitly untested on hardware; this finding is also static vendor-app evidence, not a capture.

| What | PairFree's evidence | Reported |
|---|---|---|
| BOS-RPC STATUS success: Earshot's BragiConnection accepts an absent or empty status body as success, and VirtualCrusher emits an empty STATUS. Skullcandy's SDK only recognizes a STATUS success when body byte 0 exists and equals zero; a missing byte follows its error path. Use the explicit success byte when building future PairFree support, pending contrary hardware evidence. | Skullcandy 5.0.6, `com/bragi/sdk/android/transport/rpc/l.invoke` (STATUS handling and getOrNull at payload offset 4); reference `app/src/main/kotlin/dev/earshot/bt/BragiConnection.kt` around 231-235 and `virtual/VirtualCrusher.kt` around 186-188; `docs/skullcandy/PROTOCOL.md` section 4 | No |

## Huawei MBB reference comparisons

The [Huawei model audit](huawei/MODELS.md) pins the public references and keeps their evidence separate from PairFree validation.

| Difference | PairFree evidence | Reported |
| --- | --- | --- |
| The older OpenFreebuds Pro 3 profile labels preset 1 Bass and 2 Treble. | LibreBuds c7b0833 publishes a FreeBuds Pro 3 reply offering 2, 3, 5 and 9. PairFree uses the reported IDs with the matching profile labels. [Capture](https://github.com/librebuds/librebuds/blob/c7b0833/test-vectors/round2/equalizer.jsonl) | No |
| LibreBuds and HuaweiPods offer settings the older AI Life app has no command for (spatial audio, rest reminders, paired devices and more). | HUAWEI Audio Connect 2.0.7.390 builds the same frames for them (docs/huawei/PROTOCOL.md section 15): confirmed from the maker's app, untried. | No |
| Wind noise reduction is written as key 29 of `2B B4` for the FreeBuds SE 4 ANC. | Audio Connect's noise control screen writes `2B 94` and reads `2B 95` for the models its files flag for wind noise (the SE 4 ANC and SE 5 MAX). PairFree follows the app. | No |
| The sound quality read (`2B A3`) is sent with an empty tag 1. | Audio Connect declares one byte for tag 1 and sends none (`d.q1`). PairFree follows the app. | No |
| FreeBuds Pro 2 and 5i are offered press-and-hold choices. | Audio Connect's touch files for them (ZAA7, ZAA9, ZAAD) write no `2B 16` hold choice (the 5i only the call one), so PairFree offers none. | No |
| The older OpenFreebuds EQ state request contains tags 1 through 8. | LibreBuds c7b0833 and HuaweiPods e2cf07e document the single tag 2 request, including FreeBuds 5 compatibility. [LibreBuds EQ facts](https://github.com/librebuds/librebuds/tree/c7b0833/android/protocol) | No |

## OpenSCQ30: the voice prompt of the V20i and V40i (A3876, A3878)

OpenSCQ30 (commit bc77a29) sets `voice_prompt` on these with `01 90` (`common/modules/flag.rs`, `flag!(VoicePrompt)`). The Soundcore app 5.0.35 shows
their "voice prompt" switch from the state byte its parser names the touch tone (`A3876AnalysisService`, `A3878AnalysisService`) and writes it as the touch
tone, `01 83` (`A3876MoreDataProvider`, `SoundcoreMoreVM.sendTouchToneCmd`). PairFree follows the app. Not tried on the earbuds, so which of the two (or
both) the earbuds take is not known.

## Baseus MH1 headphones control utility

The collaborator supplied `Baseus_MH1_headphones_ctl-main.zip` with a Python utility and its vendor-app captures.
The archive has no license file. PairFree uses the capture facts and independently implements the protocol.

- Captured SDP and control packets confirm the Bowie MH1 raw serial route. The utility names `BA01` as both status and reset.
  `HeadPhoneMainActivity` sends it as a status query, and the capture shows the status fields it returns.
- The capture notes include eight-band custom EQ examples. Baseus 2.18.0's `EarEqDefaultRegulationPresenter`
  establishes the encoding, and the custom EQ UI checks `AA31` for status 1.
- The utility leaves sleep mode and some gesture assignments outside its scope. The APK supplies the sleep switch at
  `SleepHelperViewModel.N`, the local timer in `SleepHelperActivity`, and the MH1 gesture lists under `assets/gesture/`.
  See [Baseus protocol](baseus/PROTOCOL.md).

## Fairbuds EQ tool (Fairphone)

[jurf/fairbuds](https://github.com/jurf/fairbuds), MIT, revision `985dac10af87cddda509fe4bbf9bbcb2cf0d1429`.
It confirms the QXW GATT path and gain encoding on original Fairbuds. Its eight-band writer and
presets differ from Fairbuds Android 5.3.0, whose five-row write does not fit firmware 6.5 (its handler copies eight rows). PairFree follows the tool and the firmware there. See [Fairbuds protocol](fairbuds/PROTOCOL.md) for the evidence.

## OpenSCQ30: the Liberty 4 NC (A3947) state reply

OpenSCQ30 (commit bc77a29) stops reading the A3947's state after the low battery byte (offset 157); its own test vector and a real device's reply (firmware 04.88) both carry one more byte, FF, which the Soundcore app 3.3.0 and 5.0.35 do not read either (so this is not a bug there).
It calls the five bytes at offset 32 an unknown version; the app reads them as the charging case's firmware string, only from a long enough frame and a new enough firmware.
It offers the low battery prompt on all firmware; 5.0.35 shows it only for 03.81 to 03.99 and 04.81 and up, and 3.3.0 does not have it.
It leaves bytes 133 to 138, 140, 142 and 145 to 147 as unknown; the app names them (personal ANC test, device colour, side tone, wear detection, LDAC, two connections), as PairFree's table now skips them knowingly. Read in the Soundcore app, 2026-12-03.

## Gadgetbridge and earshot's notes: Sony's GATT route while LE Audio is on

Gadgetbridge (GPLv3, facts only) speaks to Sony earbuds over RFCOMM alone and has no GATT route; an outside research note (`earshot`, Sony headset protocols) says Sony's GATT needs "MTU handling and the READY_TO_START handshake". Sound Connect 13.3.0 (read 2026-12-03) shows a GATT route to `5b833e20-...` while LE Audio is on, with the MTU requested (517) and no READY_TO_START or DETERMINE_MTU step on the HPC service; see [Sony protocol](sony/PROTOCOL.md).

## SOUNDPEATS: the Dolby support hint (`03 62`)

PairFree's notes had `03 62` as 0 when the phone supports Dolby and 1 when not. SOUNDPEATS 2.5.3 (`HomeViewModel` through `GetIsDolbySupportedUseCase`) and PeatsAudio 1.9.45 both send 1 when supported; corrected 2026-12-03. No open-source project is involved.

## Mooncontroller and MiuixMoondrop (Moondrop)

[github.com/guwen777/Mooncontroller](https://github.com/guwen777/Mooncontroller) (commit `681c2bb`) and [github.com/huime180/MiuixMoondrop](https://github.com/huime180/MiuixMoondrop) (commit `7ef7b02`), both GPL-3.0 (facts only). They report hardware observations for Space Travel 2, Golden Ages 2, EDGE and Pudding, which `docs/moondrop/PROTOCOL.md` section 19 uses with attribution. Where the Moondrop app 2.28.0c-261203ai differs from them:

| What | PairFree's evidence | Reported |
|---|---|---|
| 9ECA characteristics: MiuixMoondrop's protocol notes list write `0001`, reply `0002`, notify `0003`, capability `0004` and firmware `0005`. The app's client discovers and uses only `0001` (write) and `0003` (device notifications and command replies); command replies arrive on `0003`, matched by command ID. `0002`, `0004` and `0005` may exist on particular firmware. | `x30` (discovery), `z30.k` (receive path) and `docs/moondrop/PROTOCOL.md` section 2 | No |
| GAIA battery reply: an outside example shows a count before the role and level pairs. The app's `lz5.E` reads a flat run of role and level pairs and strips no count. | `lz5.E`, `docs/moondrop/PROTOCOL.md` section 5 | No |
| Audio Curation modes: the app's parser names mode types 1 static ANC, 2 leakthrough ANC, 3 adaptive ANC, 4 adaptive leakthrough ANC; Mooncontroller's Space Travel 2 and Golden Ages 2 tables write 1 off, 2 ANC, 4 transparency, 3 anti-wind. Which table a model uses is not settled without a recording of the official app. | `fz5`, `docs/moondrop/OPEN.md` | No |

## Beyerdynamic: contributor research (pull request #294) against the reading of MIY 2.10.0.1928 and the current app 3.1

Not an open-source project but an independent reading of the same apps, submitted as pull request #294 by @YoannDev90 (package v1, copied to `data/beyerdynamic/research/`). The apps win where they differ; PairFree's working notes are [docs/beyerdynamic/PROTOCOL.md](beyerdynamic/PROTOCOL.md), [MODELS.md](beyerdynamic/MODELS.md) and [SETTINGS.md](beyerdynamic/SETTINGS.md). Differences settled from the decompiled apps on 2026-12-17:
- **Transport of the first-generation models.** The package routes Amiron wireless, Aventho wireless and Lagoon ANC as `gaia1` over the GAIA serial service `00001107-d102-11e1-9b23-00025b00a5a5`. The MIY app (`LegacyHeadphoneDevice`, `SppInterface`, `assets/capabilities.json`) puts them on the legacy property protocol over RFCOMM `00001101-0000-1000-8000-00805f9b34fb`, with a BLE compatibility mode using the same property UUIDs; only Blue Byrd (2nd gen.), Blue Byrd ANC (2nd gen.), Xelento wireless (2nd gen.) and Free BYRD speak BHP over GAIA (GAIA v1 with vendor `2E50`, GAIA v3/v4 with vendor `001D` feature 64). PairFree follows the app.
- **GAIA v3 frame length.** The package's `PROTOCOL.md` describes the frame after the version as a 16-bit length (`FF 03 <length u16 BE>`). The app and its own vectors use `FF <version> <flags> <len u8> ...` (flags `00` normal short length, `02` extended with the following u16 length, `01` checksum), as `BeyerWire.kt` does. The framing was corrected in PairFree and the vector check passes.
- **Lagoon ANC.** The package lists noise cancelling and transparency for Lagoon ANC; the MIY app exposes no ANC or transparency property write for it. PairFree offers what the app exposes (prompt, LED color, Pause audio automatically, EQ, sidetone) and tracks the ANC gap as `beyerdynamic-lagoon-anc-controls` in `data/completeness.json` (needs a report).
- **Product ids and hidden ids.** The BHP models are the protobuf software variants 1 to 4 (Blue Byrd (2nd gen.) 1, Blue Byrd ANC (2nd gen.) 2, Xelento wireless (2nd gen.) 3, Free BYRD 4); the first-generation models have no numeric id and are matched by exact name or alias through the capability asset. The current app's enum also names XELENTO TWS (10), XELENTO 1010 (11) and AVENTHO Y Leather (14), which have no connection controller, features or labels in the APK; they are tracked as `beyerdynamic-hidden-modern-models` (needs a report/newer app).
- **Exact names and labels.** The app's product and preset spellings are title case (`Blue Byrd`, `Blue Byrd ANC (2nd gen.)`, `Xelento wireless`; legacy preset `Bass boost`, `Smooth treble`, `V-shape`, `Speech`; current-app `Original`, `Bass boost`, …, `Brilliance` and the modern presets 0..17). PairFree's identify entries, `rows.json` and vendor preset names follow the app text resources instead of the package's paraphrases. The BHP "Disable all touch controls" field (23) is true when touch is disabled, while Out-Of-Ear Auto-Pause (22) is inverted on the wire (0 = on); the package's notes did not distinguish them.
- **Voice prompt volume (MMX 150) and AVENTHO 300 Music EQ.** `OPEN.md` listed voice prompt volume as not settled and wrapped AVENTHO 300's Music equalizer in an unsure outer frame. The current app has a `PROMPT_VOLUME` read/write (0..255) for MMX 150, and its Music equalizer (Qualcomm Music Processing vendor `001D`, feature 5, command 6, start/end band plus signed int16 gains in 1/60 dB) is framed as a standard GAIA v3 wrapper `FF 03 00 04 00 1D 0A 06 ...`; PairFree builds both.
- **Current-app noise controls not built.** ANC level, transparency gain, wind-noise mode, adaptive ANC level and the earbuds color command have serializers/parsers (`p274w5`) in the app 3.1, but no controller or screen calls them and the APK has no labels, bounds or color palette for them. They are tracked as `beyerdynamic-modern-anc-level-and-color` (needs a report or recording).
- **AVENTHO 200 custom keys.** The public listing mentions custom keys, but the 3.1 APK's AVENTHO 200 adapter only exposes wearing detection and latency and has no key editor; tracked as `beyerdynamic-aventho-200-keys` (needs a newer app/capture).
- **Mimi profiles.** Installing a fitted Mimi profile requires the authenticated Mimi personalization service of the MIY app (hard rule: server authentication), so only existing profile settings and in-app EQ values are offered; tracked as `beyerdynamic-mimi-profiles` (blocked).
- **Speakers.** The MIY BHP software-variant enum also has Headset (0), Space (5), Space Max (6), TWS24 (7) and TWS24 Pro (8) without named headphone retail entries; speakers are held as future work and nothing speaker-specific is built or sent.


## Yandex: contributor research (pull request #272) against the reading of Alice AI 26.33.0

No open-source project for Yandex's earbuds is known, so the check is the contributor's package (and its HCI capture) against the app. The app wins where they differ; the corrections below were made in `docs/yandex/` and `data/yandex/research/` on 2026-12-15 (the owner's review is `E:/Builds/releases/posts-2026-12-11/review-272.md`):
- **Which channels belong to which family.** The package listed the audio and metrics services as channels of the Drops, and the NOTA audio service as its "state" channel. `zap.h` gives cherry and blueberry the state channel only; the other rows are the older `c3d` helper's. NOTA's own services are an audio channel (`b902d70e-...`) and a metrica channel, and its state channel is the same `14bfa8af-...` service.
- **What NOTA is.** The Yandex Pin, a wearable voice recorder, authenticated through an owner certificate the app downloads from the vendor's server; it is not a second generation of the earbuds' protocol.
- **FindEarphone.** The package said `d1d.c` builds it. No class of the app builds it; neither do ConnectBtDevice, DisconnectBtDevice, ForgetBtDevice, AnswerCall, HangCall, GetEarSensorData, SyncQuasarConfig, the embedded-audio and audio-config actions or RebootDevice.
- **Where the assistant's switches are.** The package said the five fast-command switches had a screen. The screen `r4t` holds one switch (auto start); the switches come from the account's synced device config and the app holds no label for them.
- **Value tables.** DevicePart is UnknownPart 0, EarphoneLeft 1, EarphoneRight 2, ChargeCase 3, MainDevice 4 (the package listed LEFT, RIGHT, CASE, MAIN, UNKNOWN as 0..4); the platform, colour, logs mode, firmware part type, action result and SetProp status tables were added from the app's enums (`docs/yandex/settings.md`).
- **Transport.** `routing.json` said `ble`; the capture and the app's `connectGatt` show GATT over BR/EDR for cherry and blueberry; only NOTA uses LE.

## realme Link 5.8.811.2814 against the realme research pull requests (#291, #374) and QuickBuds

Read on 2026-12-15 from the app itself (`E:\Builds\research\realme-2026-12-15`, outside the repo; PairFree's facts are in `docs/oneplus/PROTOCOL.md` section 14).
QuickBuds (GPL-3.0, facts only) agrees with the app on the noise bits, the preset bytes and the 01, 02, 04, 08, 10, 20 noise values; the two pull requests differ from the app as follows.
- **Noise values.** The app writes `0404` with the value `1 << index`: off 0x01, transparency 0x02, light 0x04, noise cancelling (deep) 0x08, medium 0x10, smart 0x20 (`TLHeadsetConnectionImp.O5`). Pull request #291's claim that its value 4 is "Normal" was wrong; the cycle write is `0404 02 <type> <mask>` with the type 1, or 2 on the models whose `noiseControlProtocol` is FREE_STYLE.
- **Equalizer presets.** `0406` takes 0 Nature Balance, 1 Bass Boost, 2 Clear Vocals, 3 Clear Bass (`T5` maps the app's 2, 1, 4, 8 to 0, 1, 2, 3); the older models' three presets are 0 Balanced, 1 Bass Boost+, 2 Bright. The "Bass Boost+, Balanced, Bright, Dynamic" labels of the earlier package are wrong for the newer models. The custom equalizer is HeyMelody's `0418` and `0122`, with 62, 250, 1000, 4000, 8000, 16000 Hz (100, 170, 400, 4300, 9500, 12000 Hz on the Air 5 Pro and Air6 Pro).
- **Key functions.** The numbers in the packages are the app's item ids; the bytes on the wire are play or pause 1, previous 5, next 6, voice assistant 3, noise control 8, switch device 13, game mode 17, volume up 11, volume down 12, Ask AI 31, face-to-face translation 26, live translation 27, none 0 (`ParamsConverter.A`). The record is device type, button, action, function.
- **Switches** are `0403` with the feature ids 4 (wear detection), 5 (power saving), 6 (game mode), 7 (stereo), 8 (auto answer), 9 (enhance voices), 11 (hearing), 12 (personalised noise cancellation), 17 (two devices), 24 (high quality), 26 (wind noise), 27 (spatial audio), 29 (bass), 38 (find my phone), 54 (virtual bass), not the ids listed in the earlier package.
- **0x041E** is the spatial audio type the phone prefers (sent as 0 on connecting; 1 only on realme phones); the on and off of spatial audio is feature 27. The "spatial type 0, 1, 2" of 5.5.514 is not in 5.8.811.
- **Byte order.** The product id is three bytes, shown reversed (bytes `14 54 06` are 065414); the MTU read sends `00 02` (512, little endian), not `02 00`.
- **Capability bits.** The app's table (`Protocol.b2`) uses HeyMelody's bit numbers (0: 0105 and so on); the packages' bit numbers were positions in a shortened list.
- **Transport.** realme Link opens the standard serial port `00001101-0000-1000-8000-00805f9b34fb` for 31 of its 34 bundled models and the protocol's own `0000079a-d102-11e1-9b23-00025b00a5a5` for the T110, the T01 and the DIZO Buds Z Power (`BRClientDevice.f0`, `sppUUIDType`); the older models differ, per family.
- **Per-model data** that both packages called server-only is in the app: 34 JSON configs and the code-built lists of 24 older models.

## Teufel: contributor research (pull request #193) against the reading of Teufel Go 1.20 and PairFree's GAIA and Airoha code

No open-source project for Teufel's earbuds and headphones was found; the check is the contributor's package (pull request #193, copied to `data/teufel/research/` and `docs/teufel/`) against Teufel Go 1.20 (`de.teufel.android.app.bluetooth.playstore`, versionCode 11834) and PairFree's existing GAIA v2/v3 (Sennheiser) and Airoha RACE (JBL) code. The app's code wins where they differ; the readings were checked on 2026-12-17:
- **GAIA framing and checksum.** PairFree's Sennheiser GAIA v3 code sends flags `00` with no checksum. Teufel Go always sets flags `01` and appends the XOR checksum over every byte including `FF`; the Teufel talks (`TeufelGaia3Talk`, `TeufelGaia1Talk`) build flags `01` + checksum frames and their parser drops frames with a wrong checksum (the fallback bytecode of `e8.C1383a` shows the mismatch branch jumping to the error path; the normal decompilation suggested otherwise). The package's worked frames were recomputed with the checksum and match `TeufelCodec` (`TeufelTest.wireVectorsMatchTheCodec`).
- **RACE id byte order and frame length.** Teufel's RACE enum (`r8.EnumC3028g`) holds byte-swapped canonical ids; `TeufelCodec.race` writes canonical ids little-endian, e.g. canonical `EE18` -> `18 EE`, `0CD6` -> `D6 0C`, with the frame `05 type len(u16 LE = payload+2) id(u16 LE) payload` (6 bytes + payload, no checksum). The bundled Airoha FOTA library's ids are never sent; the ordinary TWS relay `0D01` is not a firmware command (`[05][peer id][inner frame]`) and is allowed only for the battery, firmware, auto-off and EQ NV writes the app relays. `EE15` (call touch action) is sent only for REAL BLUE PRO 2; the REAL BLUE TWS 3 handler rejects call options.
- **RACE EQ coefficients.** The app bundles precomputed `*_peq_coefficients.json` grids (2 blocks of 103 shorts, 10 bands). PairFree's `TeufelPad.raceBlob` generates the same 420-byte two-block blob with `AirohaPeq` (`Library.SERIALIZE`, 44.1 kHz and 48 kHz) from the model's 7 fixed tuning bands, 3 pad bands and master gain. Checked locally (2026-12-17) at 615 sampled 0.1-step grid points across the five assets: 298 blobs are byte-identical and the rest have the same filter response within 0.075 dB (the same biquad stages in a different cascade order with last-bit rounding; the master differs by one LSB at 3 points). The vendor assets are not committed; see `docs/teufel/PROTOCOL.md` section 6.
- **Inferred values in PairFree.** The REAL BLUE PRO 2 EQ slider band centres are not in the app; PairFree uses 100 Hz, 1 kHz and 10 kHz (inferred, tracked by `teufel-physical-confirmation`). The REAL BLUE PRO 2 touch rows come from its handler tables and the shared `touch_controls_*` labels because 1.20 has no P2 screen branch (`teufel-p2-touch-options`). The AIRY TWS PRO firmware text is read from payload bytes 7, 8 and 9 as the app's `z7.Q0` shows them but is unrecorded.
- **Speakers and Mimi.** Ten speakers in the app (nine ACTIONS speakers and ROCKSTER AIR 2) are recorded in `data/teufel/commands.json` with `built: false` and the device page, and held as future work (owner, 2026-10-30; `teufel-speakers-held`). Mimi Profile preset contents and the Mimi hearing test depend on Mimi's authenticated SDK/server (`teufel-mimi-profiles`); only the profile switch and intensity are built. Firmware-update traffic is never sent (`teufel-firmware-update`).

## Motorola: contributor research (pull request #292) against the reading of Moto Buds 2.001.01.24

No open-source project for Motorola's Moto Buds was found, so the check is the contributor's package (pull request #292, @YoannDev90, copied to `data/motorola/research/` and `docs/motorola/`) against Moto Buds 2.001.01.24 (`com.motorola.motobuds`, `com.motorola.budslib.kmp`). The package was checked against the app's `BudsPacket`, `PduParser`, `assets/buds_features.json` and builders during intake; `tools/check_research.py --brand motorola` reports 0 errors and 0 warnings, and no open-source project was available for a further comparison. The package's `docs/motorola/` and `data/motorola/research/` are kept as the contributor's record.

## KZ: contributor research (pull request #293) against the reading of KZ Audio 1.0.8

No open-source project for KZ Audio's earbuds was found, so the check is the contributor's package (pull request #293, @YoannDev90, copied to `data/kz/research/` and `docs/kz/`) against KZ Audio 1.0.8 (`com.kzhifi.earphone`) and the two stacks it bundles, JieLi RCSP (`com.yj.jie_li`) and Qualcomm GAIA (`com.yj.qualcomm_re`). The app's code wins where they differ; the readings were checked on 2026-12-17:
- **Selected voice modes write.** The package's settings table lists the noise-mode read as attr14 and the write as attr13, but `HandsetManager.setSelectedVoiceModes` also writes attr10 with a 4-byte BE bitmask of enabled modes and requires at least two; PairFree builds the three HOME toggles over attr10 and keeps attr13 for the current mode and level.
- **In-ear detection value.** `ParseHelper.parseADVInfo` case 8 reads the outer LTV length byte instead of the value byte; PairFree reads the value byte and notes this as inferred until a device report (`kz-jieli-in-ear-attr8`).
- **Target volume and max.** TargetInfo attr1 carries the volume in the second byte and max volume in the third (`ParseHelper.parseTargetInfo` case 1); PairFree reads them from there, with 255 until the target info answers.
- **GAIA v1/v2 find device.** The app forwards one integer byte to 818 and displays the 819 reply without a value table; PairFree's find action sends 1 to start and 0 to stop, inferred from the screen's toggle (`kz-gaia-v12-find-device-values`).
- **GAIA v3 equalizer range and step.** The wire gain is `(int)(dB * 60)` in signed 16 bits; PairFree offers 0.5 dB steps between -12 and +12 dB (`kz-gaia-v3-eq-gain-range`) and shows frequency and Q read-only because the gain command carries gains only.
- **JieLi authentication.** The app's JieLi channel runs a native authentication handshake before RCSP; PairFree sends the RCSP frames without it (`kz-jieli-authentication`), so Carol or Carol Pro units that require the handshake may not answer on that route.
- **No open-source differences.** The package's "Other sources" section reports none; nothing here changes that.

## Quicky and OpenQCY (QCY)

[Quicky](https://github.com/hui1601/Quicky) (no licence: facts only) and the OpenQCY Flutter client by httpkiwi (`HttpKiwi-OpenQCY`, MIT), checked against QCY 4.0.7 and QCY Audio 1.2.2 on 2026-12-17 (issue #190):

| What | PairFree's evidence | Reported |
|---|---|---|
| Dynamic EQ (item `27`) off: Quicky's `internal/command/AdaptiveEQ.go` (`NewAdaptiveEQCommand(false)`) sends `02`, and OpenQCY's `lib/core/qcy/commands.dart` (`buildToggleCommand`) sends `02` off for every toggle. QCY's own panel for the MeloBuds N65 (32891) lists item 39 as `sub_items` `27 01 01` (on) and `27 01 00` (off), and QCY 4.0.7 `SingleSwitchItemView.switchChange` sends those bytes as they are (QCY Audio 1.2.2 `ItemViewSwitch` -> `DataBean.getCmdData(39, 1/0)`). PairFree writes the panel's off byte: 00 on the 50 models whose `zero_off` lists the item, else 02. | `server_dump/qcy/panels/32891.json`; QCY 4.0.7 `SingleSwitchItemView.java`, `QCYConnectManager.java`; `docs/qcy/PROTOCOL.md` section 3 | No |
| Choosing a parametric preset: OpenQCY's `buildEqPresetSelectCommand` sends item `22` with `[presetIndex, 0, 0]` and no bands or master gain. QCY 4.0.7 `QCYConnectManager.setEQData` sends the preset's own band list with the panel's master gain through `JLDeviceImpl.setEQWtihQFG` (item 20, six bytes a band) or `setEQWtihQFG2` (item 22, seven bytes a band with the panel's types) on JieLi models, and through the `0000000B` characteristic `[type, gains]` on non-multi-EQ models; PairFree follows the app (`QcySession.eqPreset`). | QCY 4.0.7 `QCYConnectManager.java` `setEQData`, `JLDeviceImpl.java`; `docs/qcy/PROTOCOL.md` section 7 | No |

## pbpctrl: how Google's Pixel Buds app opens Maestro

[pbpctrl](https://github.com/qzed/pbpctrl) (Maximilian Luz, MIT or Apache-2.0, commit `2620367`) and Google's Pixel Buds app 1.0.990706425 (`com.google.android.apps.wearables.maestro.companion`) differ in how they open a Maestro channel (`docs/pixel/PROTOCOL.md` section 2.1):

| What | PairFree's evidence | Reported |
|---|---|---|
| Opening the channel: pbpctrl sends `GetSoftwareInfo` with call id `FFFFFFFF` on each of the six channels (18, 19, 21, 23, 24, 26) and keeps the one that answers (`libmaestro/src/protocol/utils.rs`). The app sends no request: `gnf.i()` opens pending calls on the four bud channels (19, 21, 24, 26), `gkn.b()` connects, and the Buds' unsolicited response names the primary route unless field 6 is set (`gnd.c`). OpenControl's 80 logs have 0 requests and 295 responses, its 117 logs no request on channels 18/23, and a fresh client's first request is `ReadSetting 4:16` after the announcement (CAP-059). | decompiled `gnf.java`, `gnd.java`, `gkn.java`; OpenControl `PROTOCOL.md` section 2.2a; PairFree follows pbpctrl (`PixelSession.start`, section 2.1) | No |

## redmi-buds-linux and the Xiaomi Earbuds app

[redmi-buds-linux](https://github.com/creeperkafasi/redmi-buds-linux) (creeperkafasi, MIT, commit `e8a9b48`), through the research package of pull request #296, and the Xiaomi Earbuds app 1.39.0 (`com.mi.earphone`) differ in a few places (`docs/xiaomi/PROTOCOL.md` section 9):

| What | PairFree's evidence | Reported |
|---|---|---|
| The handshake: the project's notes and captures use only the framed AUTH_CHECK and AUTH_SEND_CALC_RESULT under app 1 and say the raw `00 | random` form is unused. The app starts `BluetoothAuth` for every device and holds both forms (`startAuthSppDevice`, `startAuthBleDevice`; the raw one when the product is not the command-auth product). | `BluetoothAuth.u and w` in the app; the captures through the package. PairFree sends the framed form. | No |
| The transform's key: the project describes a vendor key at `.data` 0xa6b0 of `libxm_bluetooth.so`. It feeds only `function_E1test`, whose result `function_E21` overwrites, so the answer needs no secret; PairFree's own `XiaomiAuth` (SAFER+ Ar' per the Bluetooth specification) reproduces the three recorded answers. | `XiaomiTest.theHandshakeAnswersMatchTheOnesRecordedFromRealEarbuds`. | No |
| Per-model features: the package's lists (`anc`, `eq_presets`, `gestures`) come from public names; the app has no such list and gets it from Xiaomi's server. | The app's `DeviceConfigDao.getDeviceConfig(vid, pid)` and the absence of any local table. | No |


## TOZO: contributor research (pull request #300) against the reading of TOZO Tech 5.5.2

The research package of pull request #300 (buddy4944, built from TOZO Tech 5.5.3) and the 5.5.2 app differ in a few places (`docs/tozo/PROTOCOL.md` section 14):

| What | PairFree's evidence | Reported |
|---|---|---|
| Counts: the text says 62 commands and 12 vectors; the package's own files hold 131 commands and 19 vectors. | `data/tozo/commands.json` against the package's `commands.json` and `vectors.json`. | No |
| Vectors named `set_*` carry `status: read`, although no recording holds them; they are built from the app's code. | The package's `vectors.json` against the recorded frames (only the reads and the ANC writes were recorded). | No |
| The counts of the second equalizer version (29) and of the chat assistant's noise reduction (2) are inverted: the app's function has 185 and 212 marks. | `FunctionSupportHelp` (5.5.2), evaluated for the 214 marks. | No |
| Five marks are the other kind (earbuds, case or speaker): the app lists 17 cases, the package 14. | `FunctionSupportHelp` kind functions. | No |
| No Airoha equalizer container: the package found no native library; the Airoha writes (`100D`, `1019`) carry the standard 21 bytes plus the PEQ coefficient container for 44100 and 48000 Hz (88200 and 96000 on the X1 mark). | `AirohaPeq` of the app, `TozoTest`. | No |
| Product names are the app's constant names, not Bluetooth names (those are on the authenticated server); `110D` is `SET_CB_TIME_FORMAT` in the app, the package calls it `SET_CB_CLOCK_DISPLAY`. | `TozoCommands` class of the app. | No |
| The package says the custom pattern and balance are accepted on the AeroSound6 Pro (`anc_v2`), where the app hides them; PairFree follows the app's table. | The package's probe against `FunctionSupportHelp`. | No |

## EPOS: contributor research (pull request #295) against the reading of EPOS Connect 2.5.0

No open-source project for EPOS headsets was found, so the check is the contributor's package (pull request #295, @YoannDev90) against EPOS Connect 2.5.0 (`com.eposaudio.eposconnect`), its classes and its native library `libsrcp-lib.so`, which was run in an emulator so that every command's packet and reply layout could be read off it. The package's commits are in the history under their author; its files were then rewritten (`data/epos/research/`, `docs/epos/`). Differences, all settled from the app (2026-12-24):

- **The protocol is Nautilus, not GAIA.** A packet is `EB FE 01 00 01 00 00 00`, the length, a CRC-8 and the module and command, the same layout Sennheiser's Momentum 3 uses; the package had GAIA v1 frames (`FF 01 ...`) with vendor `000A`, so every worked frame was wrong.
- **The framing** has the bytes `2A` and `3F` escaped and one `2A` after the packet (the app does this in Java, `p100w1/b.java`); the package did not have it.
- **The service** the app opens is `1ddce62a-ecb1-4455-8153-0743c87aec9f` whenever the headset lists that service, `A2129FF3-...` or `63331358-...`; the package had `A2129FF3-...` first of ten tried in turn.
- **The command ids** in `Commands.java` are old ids of the library's table and are not what the app sends: id 353 there is "set multipoint mode", and in the table it is a device reset. The app names commands (`getSupportedCommands`), and the library maps each to a module and command number.
- **Products:** 22 (`supported_devices.json`), not 6, with features that differ by product (the ADAPT E1's presets, the older ADAPT line's prompt switch, the IMPACT 1000 group's call settings).
- **Settings** the package did not list: TalkThrough and ANC levels, adaptive ANC, call settings by boom arm and wear, smart pause, media mode, busylight, the Director preset's four settings and more.

Not reported to the contributor beyond the reply on the pull request.

## Gadgetbridge: Shokz against the reading of the Shokz app 6.3.0

Checked against Gadgetbridge's Shokz support and `cn.com.aftershokz.app` 6.3.0's own code (`data/shokz/research/FINDINGS.md` section 10; no pull request, a prior research pass). The app wins where they differ:

| What | Gadgetbridge | The app |
|---|---|---|
| Service | Opens FEF0 for every Shokz device | FEF0 for most models; FC4A for OpenSwim Pro 2, OpenDots Air, OpenDots 2, OpenMeet2, OpenFit Air 2, OpenRun Air 2 and OpenRun Pro 2s; plain SPP for OpenRun Pro, OpenFit and OpenFit SE |
| Head tracking read | `GET 0x3C` | `GET 0x3A` (`0x3C` reads the noise-reduction switch in the app) |
| Noise-reduction read | `GET 0x3E` | `GET 0x3C` (`0x3E` reads the latency mode in the app) |
| `GET 0x1E` | Named "MP3 mode set" | Call status |
| Header | `01 00` | `01 00` too, except the app's Flutter screen (OpenFit 2 AI), which sends `01 01`; no difference on the classic models |

Confirmed by the app: the frame layout and CRC, the OpenRun Pro 2's second gain-set bytes, the MAC-zeroed payload for turning multipoint off, OpenSwim's two button shortcuts, the language codes and the battery steps.

Gadgetbridge-only, not seen in the app's code: a reported bug where the OpenRun Pro 2 sends a wrong CRC and device count on the paired-devices list once more than two devices are paired. PairFree's own paired-list read (`ShokzSession.pairedListRow`) takes the count byte as the app's own GET does, with no workaround for that case; a report would be needed to reproduce it.

Not reported to the Gadgetbridge project (no pull request exists for this difference).

## OpenSCQ30: equalizer writes against the Soundcore app 5.0.35

Checked 2026-12-22 against `CmmBtCmdService.j5` and the models' `CmdService` classes (the app picks the builder by the model's flags):

| What | The app | OpenSCQ30 | PairFree |
|---|---|---|---|
| A3947, A3955, A3035, A3040 (`t6`/`p6`/`o6`) and A3954, D1202 (`n6`/`l6`): the two bytes after the curve | Gender 0 and the age range, which is the HearID status byte the earbuds report (0xFF for both when that byte is FF, FE or FD: no HearID data). | Zeros (A3040: 0 and 1; A3035: FF FF always). | As the app. |
| A3040 (`A3040CmdService.j5`) | The HearID write only when the earbuds hold custom HearID values, else `02 83`: preset, curve, corrected curve (22 bytes). | The HearID write always. | As the app. |
| A3388, A3876 (`q6`) | `02 83`: preset, curve, corrected curve. | Agrees. | Agrees. |
| Touch lock on the Liberty 4 NC (`04 86`) | Not a touch lock: it is `enableWearBtnRelate`, with no screen. | A touch lock. | Not offered. |

A3944, A3949 (A3948 services) and A3959 (A3958) agree: `02 83` with preset, curve and corrected curve. Not yet compared: A3035 (`o6`) and each model's state offsets (registry `soundcore-openscq30-layouts-vs-app`). Not reported to the project.

## Technics: benk7557/technics-az100-windows-app and TechnicsPods against Audio Connect 5.0.1

Checked 2026-12-24 against `benk7557/technics-az100-windows-app` (`docs/PROTOCOL.md` at fe4ce85, MIT), which records captures and tests on a real AZ100E, firmware JNZ1ZE 1.040. Its framing, services, outside sound, ambient style, adaptive noise cancelling, codec, LE Audio and battery messages agree with the app. It adds facts from hardware that PairFree uses: model reply `a1 00 00 fa f9 01` (the capability bytes of that unit), a `68` (adaptive) reply takes about 0.9 s, and keymap, charging, firmware and battery reads answer with a status and then an indication. No difference from the app was found; the project's own list of what it will not send is its own choice. Not reported to the project.

Credit: [benk7557/technics-az100-windows-app](https://github.com/benk7557/technics-az100-windows-app) and [TechnicsPods](https://github.com/MartinKayJr/TechincsPods).

## Denon Headphones 2.3.4 and OpenNura

[OpenNura](https://github.com/jamesy0ung/opennura) at `246fce787e36af1129bcdcd0dc2bb51df7d62822` (GPL-3.0) corroborates the
per-device authentication requirement in `NuraBluetoothDevice.proceedWithConnection`. PairFree uses no OpenNura code or credentials.
The Denon build selects PerL and PerL Pro within the NuraTrue and NuraPro families by firmware. The shared Airoha SDK covers a
separate pair of Denon models, AH-C500W and AH-C840NCW.

The Android bridge exposes raw Qualcomm GAIA transport but this base APK lacks the Dart caller. On PerL Pro 450215 we verified
the Basic feature list and Battery operations directly over SPP. These replies use a GAIA response type without the extra status
that precedes a Nura information reply. The [masked hardware results](../data/denon/reports/perl_pro_450215.txt) distinguish the
two from the constructed RACE examples. We found no conflict with OpenNura on the information reads.

The ARM64 split in the full 2.3.4 XAPK supplied `libapp.so` (the Flutter caller) and
`libnura-crypto.so` (the native session library) for static inspection. Its Airoha `libnative-peq.so`
also has a counterpart in `protocol/airoha/AirohaPeq.kt`; see [the remaining AH checks](denon/OPEN.md).
[PerL settings](denon/PERL.md) use an owner-supplied key. Denon Headphones 2.3.4 also has `0044` (delete a hearing
profile) and `017D` (connected device names), and reads a 32-byte profile name in `001A`. The ARM64 app provides the command layouts and
model gates. On PerL Pro 450215 we verified a gain edit, switching profiles, changing Personalised mode
and restoring the starting values over Windows SPP. No provisioning service or credentials are bundled.

## btd700-tray and btd700ctl (Sennheiser's BTD 700 dongle)

[btd700-tray](https://github.com/phatnguyen-v1/btd700-tray) (MIT) and [btd700ctl](https://github.com/sobalap/btd700ctl) (LGPL 2.1) name the dongle's report layout and command numbers. No code was taken from either; `data/sennheiser/btd700.json` holds the numbers and
[`docs/sennheiser/PROTOCOL.md`](sennheiser/PROTOCOL.md) section 8 the meaning of each byte. The reads were checked on a real dongle with firmware 3.17.0. The factory reset (`13`) is left out on purpose.

## jabra-battery and Jabridge (Jabra's Link dongles)

[jabra-battery](https://github.com/etix/jabra-battery) (MIT) and [Jabridge](https://github.com/Watchdog0x/jabridge) (Apache 2.0) show that Jabra's USB dongles carry GNP packets in HID reports. No code was taken from either; `data/jabra/link.json` holds the
report id and addresses, which were checked on a real Link 390, and [`docs/jabra/PROTOCOL.md`](jabra/PROTOCOL.md) says what the dongle answered.
