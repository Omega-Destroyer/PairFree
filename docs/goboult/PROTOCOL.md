# GOBOULT: protocol notes

Source: Goboult Amp 3.4.0 (`com.HeylinkAudio.boult`, version code 150), every split of the XAPK, read with jadx on 2026-12-24. The app is a build of a platform its maker (Dinghefeng) uses for several brands: it holds screens for JieLi earbuds, Bluetrum earbuds, earbuds with a screen charging case and a neckband with a screen. No open-source project for these earbuds was used. Nothing here has been tried on any device.

## 1. How PairFree tells which earbuds take which

The app finds a product by the advert it sends (JieLi's, or Bluetrum's under company `0x0642`, or GOBOULT's own under `0xB822`) and asks its maker's server which features it has. PairFree asks no server. It matches the word "GOBOULT" or "Boult" in the Bluetooth name, opens the standard serial service `00001101-0000-1000-8000-00805f9b34fb` (both families use it in the app), and sends one read-only probe of each family:

| Probe | Bytes | The answer that names the family |
|---|---|---|
| Bluetrum: ask how large a packet the earbuds take (information tag `FF`) | `seq 27 01 00 02 FF 00` | a response to command `27` |
| JieLi: target information | `FE DC BA C0 03 00 06 sn FF FF FF FF 00 EF` | a frame starting `FE DC BA` |

Each family ignores the other's probe. If the serial service does not open, JieLi's GATT service `ae00` (write `ae01`, notify `ae02`) is tried on the same address.

Two users reported GOBOULT earbuds with the Bluetooth name "GOBOULT Buds" (`data/goboult/reports/`): the Z40 Pro V2.0 (#326) and a Z40 (#445). The reports list the serial service and no vendor service, so they do not say which family either is.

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

Sides are 1 left and 2 right, presses 1 single and 2 double (the bundled tables name no other). Button functions: 0 nothing, 3 previous, 4 next, 5 play or pause, 6 answer, 7 hang up, 8 call back, 9 volume up, 10 volume down, 11 take a photo, 12 voice assistant, 13 game mode, 255 noise control. Light moments 1 to 3 are unpaired, disconnected, connected; effects 0 to 6 are all off, red, blue, red flashing, blue flashing, red and blue fast, red and blue slow. A product's own tables on the server can name other choices (section 7).

The app's library authenticates with JieLi's native code before RCSP: blocked: a key in native code (keys or credentials); checked: `AppApplication` sets `setUseDeviceAuth(true)`. PairFree sends the frames without it, and a model that insists stays silent.

## 5. Equalizers

| Family | Bands (Hz) | Range | Presets |
|---|---|---|---|
| Bluetrum | 8, 31, 62, 125, 250, 500, 1000, 2000, 4000, 16000 (the app's slider labels) | -12 to 12 | Default 0, Pop 1, Rock 2, Jazz 3, Classic 4, Country 5 (`PresetEqSetting`), or the earbuds' own list (tag 21), whose slots from 32 are custom |
| JieLi | 31, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000, or what the earbuds report | -8 to 8 | Default 0, Rock 1, Pop 2, Jazz 4, Classical 5 (`NewEqFragment`); custom is 6 |

A custom Bluetrum curve goes to the custom slot in use, else the earbuds' first custom slot, else 32. The app writes to whatever slot is selected, a preset's included; PairFree keeps to custom slots, so the presets stay as they are. The older JieLi screen (`EqFragment`, on no home screen) numbers the presets Classical 3, Jazz 4 and Country 5; PairFree follows the screen the app opens.

JieLi's screen also has three "Quick Tune" knobs (`QuickTune`): bass, vocal and treble are weighted averages of the bands, and turning one moves the bands by the weights (-8 to 8). PairFree has them as three rows (`GoboultQuickTune`).

## 6. Products with a screen on the case

The app drives earbuds with a screen charging case and a neckband with a screen: its own frames `AA .. 55` inside JieLi's custom command are relayed between case and earbuds, and the case takes pictures, weather, music and the caller's name. Only the server's screen-device list says which product has one, so PairFree has none of it (registry `goboult-screen-case`); checked: `D12Manager`, `CustomCmdHelper`, `ScreenProtectionPresenter`.

## 7. The server

The app's product list, each product's features and button choices and the pictures come from its maker's server. Every request carries a key of the app's own and, after sign-in, a session token; the app has no guest use. Requests without the key or a token answered status 500 on 2026-12-24, so PairFree has none of those tables: blocked: server authentication; checked: `TokenInterceptor`, `WelcomeViewModel`, `LoginFromBoultActivity`, and three unsigned requests.

## 8. What rests on the code alone

Everything. In particular: which family each product is; whether JieLi models answer without authentication; the Bluetrum equalizer's slider labels and ranges; the JieLi preset numbers; whether the earbuds answer the Bluetrum packet-size question; which button choices each product accepts.
