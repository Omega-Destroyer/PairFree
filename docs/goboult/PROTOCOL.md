# GOBOULT: protocol notes

Source: Goboult Amp 3.4.0 (`com.HeylinkAudio.boult`, version code 150), every split of the XAPK, read with jadx on 2026-12-24. The app is a build of a platform its maker (Dinghefeng) uses for several brands: it holds screens for JieLi earbuds, Bluetrum earbuds, earbuds with a screen charging case and a neckband with a screen. No open-source project for these earbuds was used. Nothing here has been tried on any device.

## 1. How PairFree tells which earbuds take which

The app finds a product by the advert it sends (JieLi's, or Bluetrum's under company `0x0642`, or GOBOULT's own under `0xB822`) and asks its maker's server which features it has. PairFree asks no server. It matches the word "GOBOULT" or "Boult" in the Bluetooth name, opens the standard serial service `00001101-0000-1000-8000-00805f9b34fb` (both families use it in the app), and sends one read-only probe of each family:

| Probe | Bytes | The answer that names the family |
|---|---|---|
| Bluetrum: ask how large a packet the earbuds take (information tag `FF`) | `seq 27 01 00 02 FF 00` | a response to command `27` |
| JieLi: target information | `FE DC BA C0 03 00 06 sn FF FF FF FF 00 EF` | a frame starting `FE DC BA` |

Each family ignores the other's probe. If the serial service does not open, JieLi's GATT service `ae00` (write `ae01`, notify `ae02`) is tried on the same address.

Two users reported GOBOULT earbuds with the Bluetooth name "GOBOULT Buds" (`data/goboult/reports/`): the Z40 Pro V2.0 (#326) and a Z40 (#445). The reports list the serial service and no vendor service, so they do not say which family either is. The app's maker's server does know, for the product the user picked on screen (section 7), but never for a MAC address PairFree has not had bound to one: a connected pair still answers only one of the two probes above, and PairFree still goes by that.

## 2. Never sent

Factory reset (Bluetrum `24`; JieLi's custom frame `AA F1 16 03 17 55` and the case's `AA F1 16 01 17 55`), clearing the paired devices (Bluetrum `2F`; the custom frame `AA F1 80 01 81 55`), Bluetrum's power-off timer (`23`: its value 0 powers the earbuds off), every firmware update, and JieLi's custom command (`FF`) as a whole. A restart (JieLi `E7` with parameter 0) is sent only after a confirmation on screen. `allowed` is a closed list in both families.

## 3. Bluetrum (`ui/earphone/lxearbuds`, Bluetrum's ABmate library)

Frames: `sequence(0..15) command type(1 request, 2 response, 3 notification) fragment((count-1)<<4 | index) length payload`. A request longer than the payload the earbuds take is split (15 bytes until tag `FF` says `packet - 5`). The information request (`27`) lists tags as `tag 0`; answers and notifications (`28`, or a change under its own number) are `tag length value`:

| Tag | Value | PairFree |
|---|---|---|
| 1 | left, right, case; top bit charging | batteries and charging |
| 2 | 4 bytes, shown as the fourth to the first | firmware |
| 3 | the name | Device name (10 characters, as the app's dialog) |
| 4 | `bands mode gains` | equalizer |
| 5 | `type 1 function` entries | buttons |
| 8 / 9 / 10 / 11 / 15 / 24 | 0 or 1 | game mode, in-ear detection, prompt language (0 English, 1 Chinese), automatic answering, light, 3D sound |
| 12 | 0 off, 1 noise cancelling, 2 transparency | noise mode |
| 17 / 19, 18 / 20 | current and number of steps | noise cancelling and transparency strength |
| 21 | `bands, then (mode, gains)` | the presets the earbuds keep |
| `FE` | 16-bit capabilities (1 two earbuds, 2 3D, 4 two devices, 8 noise cancelling) | read, kept for the report; nothing depends on it |

Writes (one byte unless said): `20` equalizer `10 mode gains`; `22` button `type 1 function`; `25` game mode; `26` in-ear; `29` language; `2A` find; `2B` automatic answering; `2C` noise mode; `2D` the name; `2E` light; `30`/`31` strength; `32` 3D sound. Key types 1 to 8 are single, double, triple and long press, left then right. Functions: 0 nothing, 1 call back, 2 voice assistant, 3 previous, 4 next, 5 volume up, 6 volume down, 7 play or pause, 8 game mode, 9 noise control.

The app's rows for automatic answering, language and 3D sound are in its request classes but on none of its screens; PairFree shows each only when the earbuds report it.

## 4. JieLi (`ui/earphone/jlbuds`, JieLi's RCSP library)

RCSP frames `FE DC BA flags opcode length(2) body EF`. A command's body is a sequence number and its parameters; an answer's a status, the sequence number and the data. PairFree sends:

| Opcode | What |
|---|---|
| `03` | target information (`FF FF FF FF 00`): firmware (attribute 5), largest volume (1), capabilities (19, bit 2 ringing) |
| `07` / `08` | system information, function `FF`: battery (0), volume (1), equalizer (4: `mode` and ten signed gains), high and bass (11: bass then high, 32-bit), presets (12: band count, frequencies, seven `mode gains`), noise mode (13) and all noise modes (14), each nine bytes `mode, largest left, largest right, current left, current right` |
| `09` | the earbuds report a system change (same layout as `07`'s answer) |
| `C0` / `C1` | settings attributes: batteries (0), name (1), buttons (2: `side, press, function`), light (3: `moment, effect`), microphone (4: 1 automatic, 2 left, 3 right), game mode (5: 1 off, 2 on), modes a held button cycles (10, a 32-bit mask, at least two) |
| `19` | ringing: `01 01 00 3C way 01` (way 0 both, 1 left, 2 right), `01 00 00 00 00 00` to stop |
| `C4` | the earbuds ask for the settings to be read again |
| `E7` | restart (`00`), after a confirmation |

Sides are 1 left and 2 right. The bundled tables name only 1 single and 2 double for the press; the maker's per-product settings tables (section 7, read 2026-12-24) show most products also offer 3 a long press and 4 a triple tap, which PairFree now reads, shows and writes too (`GoboultJieli.ACTIONS`). checked: 16 of the 17 products whose own table names both agree on that numbering; one (M82-5726F) swaps the two in its own table, so PairFree keeps the majority's. Button functions: 0 nothing, 3 previous, 4 next, 5 play or pause, 6 answer, 7 hang up, 8 call back, 9 volume up, 10 volume down, 11 take a photo, 12 voice assistant, 13 game mode, 255 noise control. Light moments 1 to 3 are unpaired, disconnected, connected; effects 0 to 6 are all off, red, blue, red flashing, blue flashing, red and blue fast, red and blue slow.

The app's library authenticates with JieLi's native code before RCSP: blocked: a key in native code (keys or credentials); checked: `AppApplication` sets `setUseDeviceAuth(true)`. PairFree sends the frames without it, and a model that insists stays silent.

## 5. Equalizers

| Family | Bands (Hz) | Range | Presets |
|---|---|---|---|
| Bluetrum | 8, 31, 62, 125, 250, 500, 1000, 2000, 4000, 16000 (the app's slider labels) | -12 to 12 | Default 0, Pop 1, Rock 2, Jazz 3, Classic 4, Country 5 (`PresetEqSetting`), or the earbuds' own list (tag 21), whose slots from 32 are custom |
| JieLi | 31, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000, or what the earbuds report | -8 to 8 | Default 0, Rock 1, Pop 2, Jazz 4, Classical 5 (`NewEqFragment`); custom is 6 |

A custom Bluetrum curve goes to the custom slot in use, else the earbuds' first custom slot, else 32. The app writes to whatever slot is selected, a preset's included; PairFree keeps to custom slots, so the presets stay as they are. The older JieLi screen (`EqFragment`, on no home screen) numbers the presets Classical 3, Jazz 4 and Country 5; PairFree follows the screen the app opens.

JieLi's screen also has three "Quick Tune" knobs (`QuickTune`): bass, vocal and treble are weighted averages of the bands, and turning one moves the bands by the weights (-8 to 8). PairFree has them as three rows (`GoboultQuickTune`).

## 6. Products with a screen on the case

The app drives earbuds with a screen charging case and a neckband with a screen: its own frames `AA .. 55` inside JieLi's custom command are relayed between case and earbuds, and the case takes pictures, weather, music and the caller's name. The server's screen-device list says which product has one (section 7). checked: every one of GOBOULT's 28 pid/vid pairs against that list on 2026-12-24 (`D12Manager`, `CustomCmdHelper`, `ScreenProtectionPresenter`); none of them are in it, so `data/completeness.json`'s `goboult-screen-case` is `not-applicable` rather than open for GOBOULT.

## 7. The server

The app's product list, each product's features and button choices and the pictures come from its maker's server. Every request carries a key of the app's own; a session token too, after sign-in, for everything the server ties to an account (binding a device to a user, the AI and translation features, section "phone features"). On 2026-12-24 the first run without even the key (`fetch.py`, three unsigned requests) answered status 500 and was taken for a sign-in requirement; once the app's own appkey header was added (`fetch2.py`, the owner's call: a fixed string built into every copy, not a credential), `api/device/getDeviceByType` and `api/device/getDeviceSetting` answered without any sign-in at all. `getDeviceByType` with `deviceType=1` (earbuds, GOBOULT's only populated type; 0 and 2-5 are empty) gives the full 28-product list (pid, vid, name); `getDeviceSetting` for each pid/vid gives a URL to a public, unauthenticated Aliyun OSS file naming exactly which controls, button taps and noise modes that product's own screen shows (`data/goboult/server_products.json`, which also compares every pid/vid against `getScreenDevice`'s list, itself public and not specific to GOBOULT). None of this ties a connected pair's MAC address to a pid/vid: the app does that only after its own user picks the product on screen (`BindDeviceRequest`, over the signed-in session), so PairFree still cannot use the table to identify a connected pair, only to check and document what PairFree already builds against a real, complete catalogue. Code read: `TokenInterceptor`, `WelcomeViewModel`, `LoginFromBoultActivity`, `BindDeviceRequest`. `data/completeness.json`'s `goboult-server-product-list` is `built`.

## 8. What rests on the code alone

Which of the 28 products a connected pair is (section 7); the Bluetrum equalizer's slider labels and ranges; the JieLi preset numbers; whether the earbuds answer the Bluetrum packet-size question; which family each of the 28 products really is (`family_guess` in `data/goboult/server_products.json` is inferred from which button-function codes a product's own table uses, not read from any field the server names); whether JieLi models answer PairFree's frames without the app's own authentication. checked: `BoultDeviceBeacon` (the app ties a connected address to a product only after its own user picks one on screen, never from a byte the earbuds send) and `AppApplication.setUseDeviceAuth(true)` (JieLi's native handshake key, section 4).
