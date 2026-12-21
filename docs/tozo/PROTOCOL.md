# TOZO protocol

TOZO's earbuds are controlled by the TOZO Tech app (`com.woertec.tozo`, 5.5.2 read in full with jadx on 2026-12-21; the contributor's research package of pull request #300 was made from 5.5.3 and its numbers agree). The research package (`data/tozo/research/`, `FINDINGS.md`, `OPEN.md`, `settings.md`) is the contributor's, buddy4944, and is kept as it came; this file is PairFree's own account of what the app does and what PairFree builds from it. Not one product has been tried on a device: every frame below comes from the app's code and from the contributor's recordings of an AeroSound6 Pro (mark `0D0E`, firmware 0.0.69).

## 1. What the app holds

- 214 products in its function tables (`FunctionSupportHelp`, evaluated for every mark into `data/tozo/commands.json`): 189 earbuds and headphones, 17 smart charging cases (marks whose constant is a `Box` or which end in `09`) and 8 speakers. The contributor's package counts 192, 14 and 8: five marks sit on the other side of that line (for example `D309`, which the app names `GoldenX2ProBox`). The names in the table are the constants' names; the app's own list of Bluetooth names per product lives on its server (section 12).
- Three control stacks. `device.protocol` is 0 when the server says the product is on the unified protocol (`is_uniform_accord == 2`), else the chip type: 0 unified BLE (this file), 1 the Airoha SDK over a serial service, 2 JuXin's own BLE service. The chip comes from the mark's prefix in the app's table (Airoha 64 marks, JieLi 36, JuXin 21, WuQi 14, BES 14, Bluetrum 11 and others).
- Phone-side features that need no command: finding the earbuds and draining water (a tone the phone plays), the voice assistants (TOZO Chat AI, Bragi, live translation, the hearing profile in the cloud), the community and shop pages.

## 2. Finding the product

The app scans for LE adverts. `BleScanner.parseTozo` takes the first `0xFF` byte of the raw record: the next six bytes are the earbuds' classic Bluetooth address, the next is the product id, then the letters `W` `R` and a batch byte (kept unless the byte before the `0xFF` is 10), or the letters `WOER`. The product's mark is the id followed by the batch, the batch left out when it is `00` (`0D0E` for the AeroSound6 Pro). `TozoAdvert.parse` does the same, and `Transport.findTozoMark` reads it on Android (`TozoFinder`: one scan of at most 8 s, started after the channel is open and only where the user allowed scanning). The mark names the product's row in the function table, so the session knows which rows to show. Where it cannot be read (no scan permission, the desktop systems) the session works from the earbuds' answers: each row appears once its read has been answered, and the touch controls offer only what every version allows.

PairFree recognises the earbuds by the word TOZO in the Bluetooth name. The brand's own name table is on the server (section 12); no name in the app's code lists the earbuds' Bluetooth names.

## 3. Transport

BLE GATT. The service is `00004d45-0000-1000-8000-00805f9b34fb` on the recorded product; the app does not name it but finds the two characteristics by a lowercase UUID containing `b611` (write without response) and `b612` (notify) in any service, which is what the channel does when the named service is absent. MTU 512. A frame longer than 170 bytes goes out in pieces of 170 with 300 ms between them (the Airoha equalizer's frame). The OTA characteristics `b511` and `b512` are never used. PairFree tries the earbuds' classic address on LE first and, where the system allows scanning, the address a scan by name finds.

## 4. Frame

`cmd0 cmd1 length payload checksum`. `cmd0` is `00` for a read, `10` for a write, `20` for a notification; the charging case uses `01`, `11` and `21`. The length is the payload's size as one byte (the app writes `(byte) size`, so a payload over 255 bytes carries its size modulo 256; the Airoha equalizer's does) and the checksum is the sum of the payload's bytes modulo 256, the header not included. A reply to a read has the read's two command bytes. `TozoFrame` builds and reads them; the contributor's recordings (`vectors.json`, 19 frames) are the tests.

## 5. Commands

`BleBasicCmd` holds 132 ids; 131 are distinct (`110C` is both `CB_WALL_PAPER` and `SET_CB_MESSAGE_PUSH`). Every id of the contributor's list was compared with the app programmatically and agrees; the app calls `110D` `SET_CB_TIME_FORMAT` where the package says `SET_CB_CLOCK_DISPLAY`, and six ids that jadx prints as library constants were taken from the package's list. The ids PairFree uses are in the generated `TozoCommands`; each of the others is listed with its reason in `data/unused_ids.json`.

PairFree reads on connecting: firmware (`0001`), battery (`0002`, then every 30 s), the noise mode (`0030`), and, where the product has the row or is not known, the custom noise level (`000F`), the mode at start (`0012`), the touch controls (`0003`), the ten-band equalizer (`000B`) or the senior one (`0018`), game mode (`0006`), wear detection (`0016`), two devices at once (`0025`), LDAC (`0029`), the sound effect (`0013`), the volume balance (`0026`), voice wake-up (`002A`) and the head movement switch (`0015`). A write is followed by a read of the same setting.

## 6. Noise control

Modes: 0 normal, 1 noise cancelling, 2 transparency, 3 wind noise reduction, 4 leisure, 5 custom pattern, 6 adaptive. Writes (`setAncMode`): normal and noise cancelling `1004` with 0 or 1, transparency `1005`, wind `1007`, leisure `1008`, custom pattern `100E`, adaptive `1011`, each with the payload `01`. The lists by product (`CommonAncBean`): version 1 (48 marks) normal, noise cancelling, transparency, wind, leisure, custom; version 2 (28 marks) the same with adaptive in place of custom; version 3 (4 marks) normal, noise cancelling, transparency. The shared noise control offers the four modes it has (off, noise cancelling, transparency, adaptive) that the product's list holds; wind, leisure and custom pattern are the row `tozo_noise_more`. The custom level is `100F` with twice the level (1 to 10); the X1 (mark `45`) writes `|2 * level - 22|` (`AncConvertAdapter`). The mode at start (`1012`) is the app's "Remember my settings", which writes the mode in use; PairFree offers any mode of the list.

The notifications for a single mode (`2011` and the transparency, wind, leisure and adaptive ones) and the replies to the single-mode reads make the session read `0030` again; the app takes the mode from that read as well.

## 7. Equalizer

The ten-band equalizer (`000B` read, `100B` write): ten gains as signed bytes in tenths of a dB, ten Qs in tenths, and a save byte; the bands are 20, 50, 100, 200, 400, 800, 1600, 3200, 6400 and 12800 Hz with Q 0.5, 0.6, 0.7, 0.8, 1.0, 1.2, 1.4, 1.6, 1.8 and 2.0; the app's range is plus and minus 5 dB in steps of 0.5. The 32 presets are only curves (`CommonEQBean`): the app writes the curve. Four marks (the first version) offer five of them and no custom curve. The recorded `100B` frame with a flat curve is the first test.

Products whose function table has the senior equalizer (25 marks) read `0018` and write `1018`: the save byte, then per band the frequency (two bytes, little endian), the gain in tenths and a Q byte (the recorded reply has Q bytes 0 to 2 where the base curve has none). PairFree writes the bands the earbuds reported with the user's gains; a preset is written on the base bands with Q 0.

Airoha chips (`otaType == 1`) take the same ten-band frame with Airoha's PEQ coefficients after it (`EqSynthesisUtils.dealEqDataFor_AIROHA`): per sample rate (44100 and 48000, ids 1 and 2; the X1 also 88200 and 96000, ids 5 and 6) a four-byte header and the coefficients Airoha's PEQ library makes for the ten bands, which PairFree computes with `AirohaPeq` (the library its JBL and Skullcandy sessions use). Plain ten-band marks write `100D`; the one Airoha mark with the senior equalizer (`9C`) writes the same payload on `1019` (the app's `setSeniorEQ10BandGainForAIROHA` calls `dealEqDataFor_AIROHA` with the gains and Qs only). The frame is a few hundred bytes, so it goes out in pieces. The contributor's package missed this container (it found no native library in 5.5.3 and the `100B` frame only).

## 8. Touch controls

`0003` read, `1003` write: ten bytes, the left earbud then the right, each single, double, triple, long press and a zero. Action ids: 0 none, 1 play and pause, 2 next, 3 previous, 4 voice assistant, 5 volume up, 6 volume down, 7 game mode, 8 switch noise modes, 9 transparency, 10 noise cancelling off, 11 TOZO Chat AI, 12 Bragi AI. The product's version (16 of them: 1 to 14, 7 new, 9 new; `TouchConvertAdapter` gives each mark its version) has a list of click actions, a list of long press actions and defaults; the contributor's lists were checked for every version. Which gestures the app lets the user change (`TouchControlSettingActivity`): the single tap of a noise cancelling product's left earbud is the mode key unless the version is 7, 7 new or 11 to 14; version 10 keeps its single tap and long press; version 5 has no single tap; version 4 keeps its triple tap; before version 5 the two earbuds' volume keys are kept opposite. A gesture the app keeps fixed is shown and cannot be changed.

## 9. Other settings

Game mode (`0006`, `1006`), wear detection (`0016`, `1016`) and two devices at once (`0025`, `1025`) are the shared rows. LDAC (`0029`, `1029`) restarts the earbuds and switches dual device connection and head tracking off: the row asks first. The sound effect (`0013`, `1013`): 0 ordinary, 1 spatial, 3 head tracking (products with head tracking); changing it can restart the earbuds and head tracking switches LDAC off and sets the equalizer to Standard, so the row asks first as well. Head tracking products have the app's calibration (`1014`, no payload) as an action. The volume balance is `0026` with 0 to 11 (the app does not say which end is which earbud; the contributor's probe found `0026` and the custom level `000F` accepted by the AeroSound6 Pro although the app hides both for it, and PairFree follows the app's table). Voice wake-up (`002A`, `102A`). The head movement switch (`0015`, `1015`, payload `b b 0 0`): nod twice to answer a call, shake the head twice to decline; products with a gyroscope.

## 10. Other stacks

The Airoha SDK stack (`HeadsetAirohaControl`, a serial service with the UUID `00000000-0000-0000-0099-AABBCCDDEEFF`) and JuXin's (`HeadsetJuxinControl` and `JuXinBlemanager`, BLE service `faa0`, write `faa1`, notify `faa2`) belong to the products the server gives another protocol. JuXin frames start `AA` (sent) or `A5` (received) with a checksum of every preceding byte; the opcodes the contributor read in `BleInterface`: `12` and `19` game mode, `14` and `15` battery, `17` device information, `38` and `39` buttons, `41` and `42` the equalizer (80 bytes: ten bands of frequency, gain times ten plus 120, Q times ten and filter type 1, each as two bytes), `66` hardware version, `70` to `75` noise cancelling model, level and depth; the OTA opcodes `67`, `68` and `69` are never sent. checked: `TOZOBleControlImpl.getOrCreateBleManager` chooses the manager by `device.getProtocol()`, which is server data (section 12), and `JuXinBlemanager` maps only battery, firmware, connection state, touch, ten-band equalizer, game mode and the Airoha equalizer onto it; the two stacks' sessions are open items in data/completeness.json.

## 11. The charging case, speakers and the cloud

The smart charging case is a second BLE device with its own link (`DeviceType.CHARGING_BOX`; service `000001ff-3c17-d293-8e48-14fe2e4da212`), commands `01xx`, `11xx` and `21xx` for its battery, screen, clock, language and wallpapers and the audio transfer of the wallpapers. checked: `TOZOBleControlImpl.findDeviceAndAddSendDataTask` writes to the manager of one `DeviceType`, so a second link is needed, and PairFree's conversation carries one channel per pair of earbuds. The 8 speakers are held back (owner, 2026-10-30). The voice assistants, live translation and the voice button (`1023`) need TOZO's servers and an account. Power off (`1010`) is in the speakers' function table only.

## 12. The server

The product table (Bluetooth names, `is_uniform_accord`, `chip_type`) is `getDeviceListV4` on `app-api.tozostore.com`, a POST the app signs (`TozoHttp.postToServer`: a token, an account and `sign = md5(timestamp + secret)`). One unsigned request on 2026-12-21 (`E:\Builds\research\tozo-tools\fetch_device_list.py`) answered HTTP 200 with `{"code":4003,"message":"鉴权失败1."}` (authentication failed) and the fetch stopped there, as the rules say. blocked: server authentication; checked: `TozoHttp`, the signed request, the one reply.

## 13. Never sent

Power off (`1010`), the voice button's setting (`1023`), the equalizer reset (`100C`), every `11xx` write of the charging case, the firmware characteristics (`b511`, `b512`) and all OTA code. `TozoSession.allowed` is a closed list of the reads and writes above.

## 14. What the contributor's package got right and wrong

Right: the frame, every command id, the touch lists and versions, the mark rules, the recorded frames. Stale or wrong: its text says 62 commands and 12 vectors where its files hold 131 and 19; vectors named `set_*` carry `status: read` although they are built from the app's code; the counts of the equalizer's second version (29 where the app's function has 185 marks that are not excluded) and of the chat assistant's noise reduction (2 where 212) are inverted; five marks are the other kind; it found no native library and so no Airoha coefficient container; the product names are constants' names. See `docs/UPSTREAM.md`.

## 15. Open

`data/completeness.json` lists, by id, the second link to the case, the Airoha SDK and JuXin stacks, the ear fit test (it plays an audio file of the app), the senior equalizer's own frequency and Q, the neck-care setting, the mark on Windows and Linux and every hardware confirmation.
