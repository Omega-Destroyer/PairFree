# boAt: protocol notes

Source: boAt Hearables 1.8.4 (`com.boAt.hearables`, version code 208), every split of the XAPK, read with jadx on 2026-12-24, then 1.9.1 (version code 216) for what changed (section 13). `boat-hearables.apk` and `uptodown-com.boAt.hearables.apk` in the same folder are not the app's code (an ad-framework package and the Uptodown store client) and add nothing. Nothing here has been tried on any device.

## 1. Which earbuds take which protocol

The app asks boAt's server which "SDK type" a product is (`hearable_sdk_type`: AIROHA 1, JL 2, BLUETRUM 3, BES 4, GAIA 5, CEVA 6, WUQI 7, STONE_LUMOS 8, NON_SDK 9, PARTY_PAL 10) and which features it has. The list was read from the app on 2026-12-24, after the owner signed in (section 12). PairFree picks the family from the service the earbuds advertise and else from the model's name (`data/boat/commands.json`, `models`). Names are matched with and without "boAt " in front.

| Family | Classic serial service | Models |
|---|---|---|
| WuQi | `00007034-0000-1000-8000-00805f9b34fb` | Nirvana Ion, Ion ANC, Ion ANC Pro, Iris, Crystl; Rockerz 150 Pro, 255 ANC, Trinity |
| BES | `66666666-6666-6666-6666-666666666666` | Nirvana Ivy, Ivy Pro, Zenith, Zenith Pro, Nebula, Ion ANC 2, X TWS, Space 2; Airdopes 300, 800, 800 HiDef, Supreme, Ultra Pro, Prime series; Rockerz 210 ANC, 255 Z Plus, 650 Pro, Prime 205, 255Z, 415 |
| Airoha | `00000000-0000-0000-0099-aabbccddeeff` | Airdopes Flex 454 ANC, Nirvana Space, Lucid, 525ANC; Rockerz 255 Pro+, 330 Pro, 333, 333 Pro |
| JieLi | SPP `00001101-...` | Rockerz 301 ANC, Zen ANC, 512 ANC, Plus 550 ANC, 551 ANC Pro |
| Bluetrum | SPP, `b6632277-0642-458b-a7a0-23fb1dc92c93`, Google Fast Pair `df21fe2c-2515-4fdb-8886-f12c4d67927c` | Airdopes Stride, Airdopes Plus series, 172, 341ANC, 393ANC, 423 ANC, 441, Clip, ProClip, Harry Potter, Prime 513/700/702 ANC; Rockerz 255 Max, 351 ANC, Plus 450 ANC; Nirvana Crown, Ion V2, Eutopia 2 ANC |
| CEVA | SPP `00001101-...` | Nirvana Eutopia |

A name with the word "boAt" that the table lacks is tried the same way, as Bluetrum when no family's service is advertised. GAIA models have no settings screen in the app and NON_SDK ones no control channel (their equalizer runs on the phone).

## 2. Never sent

Factory reset: WuQi `05 01`, BES command `02`, Bluetrum `24`, JieLi custom commands `0A 01` and `1E 02 02 00` (the app's reset screen), Airoha's reset. Clearing the Bluetrum pairing list (`2F`). Every firmware update, and Beken's update commands under `01 E0 FC` (of that opening only the Nirvana Eutopia's four `DF` frames, section 14, are built). No Airoha NV write but the equalizer's and the button map's, written as the vendor's SDK writes them. `allowed` is a closed list in every family.

## 3. WuQi (`doe`, `mt1`, `woe`, `toe`)

Out: `08 EE 00 00 00 <group> <command> <length lo hi> <payload> <sum>`; back: `09 FF 00 00 01 <group> <command> <length lo hi> <payload> <sum>`. The length counts the whole frame and the sum is every byte before it, modulo 256.

Reads (group `01`, no payload): `05` batteries (`left right [case]`; one level on headphones), `02` firmware (four bytes), `08` equalizer (gains plus 120), `07` button map, `0C` noise mode (last byte 0 off, 1 noise cancelling, 2 ambient), `09` in-ear, `0A` two devices, `0B` spatial audio (on Rockerz 150 Pro the app takes this answer only to mark its equalizer screen as not on a custom curve, `equalizer/c.java` `B3`, so PairFree shows no row), `0F` codec (0 SBC, 1 AAC, 2 LDAC), `04` earbuds linked.

Writes: `02 01 <side> <press> <function>` (side 0 left, 1 right; press 0 double, 1 single, 2 long, 3 triple, 4 four; function 0 volume up, 1 volume down, 2 previous, 3 next, 4 play/pause, 5 assistant, 6 noise, 7 change equalizer (Dual EQ on Trinity), 8 mute, 9 Beast Mode, 10 Crest AI, FF default), `02 04` in-ear, `02 05` noise mode, `02 06` spatial (`02 07` on Crystl and Iris), `02 08` two devices, `06 01` Mimi (read `06 00`).

The button map's answer is one byte, then for each side pairs `enabled function` in the order single, double, long, triple, four; with two sides one byte separates them.

## 4. BES (`x70`, `jt1`, `m70`, `zsc`)

The channel is BES's TOTA: the same handshake, key agreement and AES-128-CBC layer as Skullcandy's Icon 180 family (`docs/skullcandy/PROTOCOL.md` section 12, `BesTota`). The key is made afresh on each connection; no key of the vendor's is involved. Inside: `08 63 <length> <command> [arguments]`; answers carry four bytes, then `08 63 <length> <2 bytes> <command> <data>`.

| Command | Read | Write | Answer data |
|---|---|---|---|
| `01` button | | `side(1,2) press(1 single, 2 double, 3 triple, 4 long, 5 up, 6 down) function` | |
| `04` battery | `1` left, `2` right, `3` case | | `which percent` (the app takes 10 off on Rockerz 255 Z Plus, Prime 255Z and Prime 205) |
| `07` in-ear | `00` | `00 on` | `00 a v1 b v2`; on when `v1` and `v2` are 1 |
| `10` button map | (none) | | pairs `slot function`; slots 1 to 12 are single, double, triple, long, up, down, left then right |
| `11` model string | (none) | | `length(2) text`, the product's own model name (the Ivy Pro's and Zenith Pro's Gemini firmwares are told by it) |
| `12` noise | `01` | `02 mode` (1 ANC, 2 ambient, 4 off (3 on Zenith), 5/6/7 low/mid/high) | `mode` |
| `13` equalizer | `05` | `02 1/2` on/off, `03 preset`, `04 g1..g7` | `on preset g1..g7` |
| `14` Dolby | `01` | `02 1/2`, `03 1 natural/2 movie` | `state type` |
| `15` spatial, `17` CEVA spatial | `01` | `02 1/2` | `1` on, `2` off |
| `16` Mimi | `01` | `02 1/2` | `01 state` |
| `1A` two devices | `00` | `00 on` | `01 state` |
| `1D` spatial mode | `01` | `02 0 off/1 on/2 360` | `mode` |
| `20`/`21` head tracking off/on, `27` re-centre, `63` read | | | `state` |
| `80` codec | `01` | | `? code` (1 AAC, 2 SBC, 4 LDAC) |
| `81` Beast Mode | `FF` | `0/1` | `state` |

The app reads BES firmware versions only over its update protocol (`10 63`), so PairFree shows none.

Button functions: 0 nothing (15 on Ivy Pro, Zenith Pro, Ion ANC 2 and Prime Raga), 1 previous, 2 next, 3 noise, 4 call back, 5 volume up, 6 volume down, 7 play, 8 stop, 9 assistant, 10 play/pause, 11 Beast Mode, 12 Dolby or spatial, 16 Crest AI.

## 5. Bluetrum (`com.bluetrum.devicemanager`)

Frames: `sequence(0..15) command type(1 request, 2 response, 3 notify) fragment((count-1)<<4 | index) length payload`. The Fast Pair channel also carries Google's own message stream (group, code, two bytes of length; its third byte is `00`, where a frame of Bluetrum's has the type): PairFree takes only the battery from it (group `03`, code `03`) and drops the model ID and address. Airdopes Stride alone gets no read after a write and shows its rows before the earbuds report them, as its owner needed (pull request #557). On Bluetrum chipsets where standard SPP Channel 1 remains silent, the serial connection is registered under Google Fast Pair UUID (`df21fe2c-2515-4fdb-8886-f12c4d67927c`) on RFCOMM Channel 5.

The information request (`27`) lists tags as `tag 0`; answers and notifications (`28`) are `tag length value`: 1 battery `left right case` (top bit: charging), 2 firmware, 4 equalizer `bands mode gains`, 5 buttons (`type 1 function`, types 1 to 8 are single, double, triple, long, left then right), 8 game mode, 9 in-ear, 12 noise mode, 24 spatial, 25 two devices. Writes: `20` equalizer `10 mode gains` (mode 0 to 6 preset, 32 custom), `22` button `type 1 function` (0 nothing, 1 recall, 2 assistant, 3 previous, 4 next, 5 volume up, 6 volume down, 7 play/pause, 8 game mode, 9 noise, 10 spatial, 11 quick switch), `25` game mode, `26` in-ear, `32` spatial, `33` two devices `1 1 on`, `35` noise `1 1 mode` (0 off, 1 on, 2 transparency, 3 commute, 4 indoor, 5 adaptive) or `2 1 level` (0, 2, 4: the app's three strengths, read back as information tag 17).

## 6. JieLi (`o80`, JieLi's RCSP library)

RCSP frames `FE DC BA flags opcode length(2) body EF` over the serial service. Batteries: the advanced settings (`C1`, attribute 0). Equalizer: system information attribute 4 (`07` read, `08` write): `mode=0` and ten signed gains. Noise mode: the Rockerz 512 ANC, Plus 550 ANC, 301 ANC and Zen ANC take RCSP's voice mode (attribute 13); the others boAt's custom command (`FF`): read `FE 01 17`, answer and write `17 03 type mode level` (type 1 noise cancelling, 2 off, 3 ambient; mode 1 noisy, 2 commute, 3 indoor, 5 adaptive; level 0 to 2).

The app authenticates with JieLi's native library before talking: blocked: a key in native code (keys or credentials); checked: `home/b.java` sets `setUseDeviceAuth(true)`, and the handshake is in `libjl_bluetooth.so`. PairFree sends the frames without it. The app's JieLi screens write no button settings; checked: every `CustomCmd` and SDK call in `o80`, `xad`, `bad`, `ntb`.

## 7. Equalizers

| Family | Bands (Hz) | Range | Presets |
|---|---|---|---|
| WuQi | 100, 200, 400, 800, 1600, 3200, 6400, 12800 | ±8 (±5 Trinity) | earbuds Default 0, Pop 1, Rock 2, Jazz 3, Classic 4, custom 5; headphones and neckbands Default 0, Balanced 1, Pop 2, Rock 3, Jazz 4, Club 5, custom 6 |
| BES | 60, 120, 250, 750, 2000, 5000, 15000 | ±5 | per model (`fi0`), Default being "equalizer off" |
| Airoha | the same seven | ±5, Q 2 for a custom curve | the curves of `EqRepository`, gain and Q per band |
| JieLi | 31, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000 | ±8 | `EqCacheUtil` |
| Bluetrum | 31, 63, 160, 250, 400, 1000, 2000, 4000, 8000, 16000 | ±6 | per model, below |

Bluetrum's presets are Default, Balanced, Pop, Rock, Jazz and Club (0 to 5); Rockerz Plus 450 ANC and Prime 513 ANC have the first five; Harry Potter's list on the server has no Rock, so Jazz is 3 and Club 4; Airdopes Clip and ProClip have Default, Private Mode and Bass Boost, and hold a custom curve in steps of -2 to 2, a third of the screen's (`BluetrumEqHelper`, `ADProClipEQGainConverter`).

WuQi's write is `03 81 <preset> 03 <gains + 120>`: eight gains on headphones, ten for the left and ten for the right on earbuds (bands nine and ten stay 0).

## 8. Airoha (the app's default)

RACE as Airoha's SDK drives it: battery, case battery, noise mode (`0E06`: off `00 0B 01`, noise cancelling filter 3, ambient filter 5), the equalizer as a PEQ curve in category 101, tap buttons through the gesture key map (ids 1 to 4: single left, single right, double left, double right; actions 0 nothing, 1 and 2 volume, 6 next, 7 previous, 8 play/pause, 10 noise, 160 assistant, 209 default). The app's library `libnative-peq` is not in its own package, so its equalizer write could not be compared; PairFree computes the coefficients as for JBL's Airoha models.

The app's switches (class `lia`) are RACE `0320` `index value` to set and `0321` `index` to read, answered `index value`: 0 in-ear detection, 1 two devices, 6 the voice prompt for in-ear detection, 3 speak-through (never read by the app, so its row shows no choice until one is made). Flex 454 ANC, Lucid and Space list them.

The app's own frames: Mimi read `0101 01`, write `0100 01 on` (relayed to the other earbud); Dolby (Nirvana 525ANC) read `0111 01` and `0111 02` (type), write `0110 01 on` and `0110 02 type` (1 natural, 2 movie).

## 9. What rests on the code alone

Everything. In particular: which service each model really opens; the reply layouts of BES (the four bytes before `08 63`), WuQi's button map and Bluetrum's information entries; whether JieLi models answer without authentication; the SDK's noise filter numbers on each Airoha chip.

## 10. The Nirvana Crown's charging case (`bluetrumCase`)

The case is a Bluetooth LE device of its own. It advertises manufacturer data under company `0x0642`, ten bytes: type, two bytes, the earbuds' address with every byte XOR `0xAA`, one byte. PairFree scans for the advert naming the connected earbuds and opens service `fae0` (write `fae2`, notify `fae3`) as a second link beside the earbuds' serial channel.

Frames: `51 57 58 <command> <type: 1 request, 2 response, 3 notify> <function> <length> <payload> <crc>`, the CRC-8 reflected with polynomial `0x8C` over every byte before it.

| Command | Function | Payload |
|---|---|---|
| `01` light | 1 volume, 2 tap, 3 incoming call, 7 charging, 8 lock, 9 long press | `r g b` (the app's nine colours) |
| `01` light | 11 on/off | `0/1` |
| `02` motor | 1 strength, 2 on/off | `1 low, 2 mid, 3 high` / `0/1` |
| `03` taps | 1 single, 2 double | `action call`: 0 nothing, 1 play/pause, 3 next, 4 previous, 5 game mode, 6 assistant (2 is the phone's camera, which only boAt's app can use); call 1 mutes (single) or declines (double) |
| `03` taps | 4 long press | `0 nothing, 2 assistant, 3 noise control` |
| `06` device information | 0 | read `tag`; answer `tag length value`; tag 17 is the screen lock |
| `08` lock | 0 | `1 lock, 0 unlock` |
| `07` | | factory reset, never sent |

Only the lock is read back (the app reads nothing else from the case), so the other rows show a value once chosen.

The app first trades a challenge with the case over Bluetrum frames (`CCCommManager`, `ExampleAuthenticator`): it checks the case's answer to its own challenge and then answers the case's. Answering takes a constant the app holds: blocked: keys or credentials; checked: `ExampleAuthenticator.generateDevAuthResponseData`. PairFree sends its frames without it; a case that insists stays silent and shows no rows. The case takes firmware and resources only over the update protocol, which is never built.

## 11. Per-product choices

The button choices are the app's own lists, per product: BES `m70.f()` (1.8.4) and `v70.l()` (1.9.1), offered together since each choice is in one version of the app; Bluetrum `BluetrumKeyMapper.loadAllDefaultFunctions()`; both evaluated from the app's instructions for every name; WuQi `xad.e4()`/`g4()`, Airoha `bad.L3()` (`data/boat/buttons.json`, `tools/gen_boat_buttons.py`). Airdopes Plus Nova and Harry Potter are different: the server's list carries their button mapping (`mapped_feature_functionalities` per press and side), and the app offers that in place of its own list (`BluetrumKeyMapper`). Names it has no function for, "Siri" among them, are dropped. No other product's entry has one. On the Plus 22x, Plus 42x, Spark, Aura, Neo, Wave, 423 ANC and Rockerz 351 ANC the app writes the "recall" number for spatial audio.

Noise modes by name: low, mid and high on the Ivy Pro and Zenith Pro (BES) and the Prime 700 and 702 ANC (Bluetrum). PairFree shows the Adaptive, Commute, Noisy and Indoor profiles where the earbuds report one, on the Eutopia 2 ANC and on the JieLi 551 ANC Pro. The server's list does not say which other products have them (its "ANC Modes" entries say at most "normal").

"Ring My Buds" is a sound the phone plays on one side or both (`AudioTrackPlayer`); PairFree does the same, on the products the server's list gives it, and sends nothing to the earbuds.

## 12. boAt's product list

The app keeps the server's list in its database (table `ProductsInfo`: name, category, SDK type, feature names). It was read on 2026-12-24 in an emulator after the owner signed in, and again with 1.9.1: 172 products, 89 of them NON_SDK and 29 speakers. Only that table was read; no request was made by anything but the app. The raw rows are vendor data and stay out of the repository; `data/boat/commands.json` holds the names, families and feature flags. Products the code names but the list lacks (Airdopes 441, Plus 422 ANC, Plus Aura) are kept. The list calls the Rockerz 150 Pro NON_SDK while the app's code has a WuQi branch for it; PairFree keeps the branch.

## 13. What 1.9.1 changes

- New names: Airdopes 148 (a picture choice against the older 141; neither has controls), Nirvana Ion ANC 2 (already on the server's list) and new Stone speakers (held).
- Narrower BES button lists, and server-driven ones for "new keymap" products (section 11). After the owner accepted 1.9.1's new terms it fetched the list again: the same 172 products and features, now with mappings for two Bluetrum products.
- A new Bluetooth LE service `fff0` (`ffa1`, `ffa2`) in the BLE library's class `vl0`, which no class of the app's own refers to.

## 14. CEVA: the Nirvana Eutopia (`lt1`, `exa`, `a96`, `lcd3d`)

Frames over the serial service: `01 E0 FC <length> DF <which> <data>` both ways. The app sends `DF 0B` (battery: two bytes of millivolts, big end first, turned into a percentage by a table from 3500 mV to 4200 mV), `DF 01`, `DF 06` (firmware: the first byte after `06` and on, each shown by its hex digits with dots between) and, from its head-tracking screen, `DF 08 20` (calibrate by hand). That screen draws a 3D video on the phone from a stream of head angles, which PairFree never asks for. The same `01 E0 FC` opening carries Beken's update commands, so `allowed` holds only these four frames.
