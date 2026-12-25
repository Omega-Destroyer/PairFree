# Lenovo: protocol notes

Source: three apps, decompiled 2026-12-24 (full findings: `E:\Builds\research\lenovo-2026-12-24\FINDINGS.md`, outside the repo). Smart Connect
(`com.motorola.mobiledesktop` 09.0.4.005.0) has no earbud protocol of its own: it only shows Motorola's Moto Buds, already in `data/motorola`. Smart Wearable
(`com.lenovo.smartwearable` 1.2.0) covers one product, the Lenovo PS-1551B ("Aurora"). Smart Wearable+ (`com.lenovo.benio.smart.wearable` 1.2.6, a Flutter UI
over a Java SDK built by the ODM Benio/Bird) is the wider app. No open-source project for either protocol was found. Nothing here has been tried on any
device.

thinkplus models (the GM2 Pro, issues #461/#486, wishlist `lenovo-gm2-pro`; the XT62, issue #449) are in none of the three apps: `checked:` all three
decompiles, the Flutter string pool, the Smart Connect device tables and the Smart Wearable+ server list for `thinkplus`, `GM2` and `XT62`, no hit. Their
maker's app is still unknown; ask the requester which app they use.

## 1. How PairFree tells which earbuds take which

A product's exact Bluetooth name is matched first (`LenovoModels.fromName`): the PS-1551B opens Smart Wearable's protocol, every other name opens Smart
Wearable+'s. A name that is not in the table but holds the word "Lenovo" is still opened over Smart Wearable+ (the wider app), never guessed as the serial
protocol, since nothing about an unknown name says which of the two it needs. Neither app scans to find its control channel: Smart Wearable+ opens GATT
straight on the already classic-bonded address, and Smart Wearable's PS-1551B is plain classic SPP; PairFree needs no scan permission for either.

## 2. Never sent

- Smart Wearable: `ADevFACIN` (factory reset, behind a confirmation). The BES OTA service (`66666666-...`/`77777777-...`).
- Smart Wearable+: command 15 (cancel bond), 29 (close headset, powers an earbud off) and 32 (disconnect host). All of JieLi's own OTA traffic on the same
  AE00 service (`com.jieli.*` frames, not `BN` frames) and anything to a DFU-mode advertiser.
- Neither protocol has a restart command apart from Smart Wearable+'s command 29, which is never sent.

Private in reports: Smart Wearable's `SNGet` reply (left and right serial numbers); the Aurora BLE advertisement's MAC; Smart Wearable+'s device-info reply
(manufacturer and model strings, kept out of the report, only the firmware bytes taken from it).

## 3. Smart Wearable ("Aurora"): Lenovo PS-1551B

Classic RFCOMM serial, UUID `33333333-3333-3333-3333-333333333333` (a placeholder-style UUID; PairFree still matches the product by its Bluetooth name
first, never the UUID alone). Chip: Bestechnic (BES).

Framing: the host writes ASCII `ADev<Name>[=<value>]\r\n`, no `AT+` prefix. The earbuds answer `AT+ADev<Name>=<value>\r\n`. No checksum, no length, no
sequence number; PairFree splits on CRLF rather than trusting one socket read as one line, as the app does. A reply line with a colon instead of `=` (the
earbuds' own `AT+ADevX:1` form) is ignored, matching the app's parser. The app paces writes 60 to 100 ms apart; PairFree uses 100 ms.

| Command | Value | PairFree |
|---|---|---|
| `DEVINF` | 7 space-separated fields: noise mode (1/2/3), left connected, left battery %, right connected, right battery %, case battery %, activity state | noise mode, batteries |
| `BTVER` | firmware `x.y...` | firmware |
| `SETANC=n` / (no read alone; read via `DEVINF`) | 1 off, 2 ambient, 3 ANC | noise mode (shared `Command.ANC_MODE`: wire 1&harr;0 off, 3&harr;1 ANC, 2&harr;2 transparency) |
| `BTNINFL` / `BTNINFR`, `BTNSETL=g:a` / `BTNSETR=g:a` | `gesture:action` pairs, space separated; gestures 1 single, 2 double, 3 triple, 4 long press; actions 0 not assigned, 1 play/pause, 2 next, 3 previous, 4 voice assistant, 5 volume up, 6 volume down, 7 ANC mode on/off/ambient | 8 touch-control rows per side |
| `EQGET` / `EQSET=n` | preset 1 Extra Bass, 2 Natural, 3 Vocal, 4 Jazz, 5 Treble, 6 Custom | equalizer preset |
| `EQIGET` / `EQISET=b0 ... b9` | 10 signed bands, -6..6 dB, 31/63/125/250/500/1k/2k/4k/8k/16k Hz | equalizer custom curve |
| `PlayGet` / `PlaySet=n` | auto play/pause 0/1 | toggle |
| `BlockTouchGet` / `BlockTouchSet=n` | 1 = touch blocked | shared `Command.TOUCH_DISABLED` |
| `AutoPowerOffGet` / `AutoPowerOffSet=n` | units of 10 minutes: 0 never, 3, 6, 12 | choice row (Never/30 min/1 hr/2 hr) |
| `VoiceAssistantGet` / `VoiceAssistantSet=n` | 0/1, usable only with both earbuds connected | toggle, plus per-side rows |
| `VoiceKGet` / `VoiceKSet=l r` (space, not colon) | which side carries the assistant gestures: `1 0`, `0 1`, `1 1`; at least one side stays on | two toggles |
| `FINDMEGET` / `FINDMESET=n` | 0 off, 1 beeping | Find action (Beep/Stop) |
| `SNGet` | `leftSN rightSN`, `--------` for an absent side | read on connect, kept only for the report, never shown as a setting (private) |
| `MulGet` | multipoint instructions only (hold the function button 3 s) | read on connect to match the app exactly; its reply is not surfaced, since the app itself ignores it |
| `BTMAC`, `GETANC`, `MulSet` | not declared in the app's own Java | not sent |

On connect the app sends `SNGet`, `DEVINF`, `PlayGet`, `EQGET`, `MulGet`, `VoiceAssistantGet`; PairFree does the same. `DEVINF` is also the poll (no separate
battery-only read).

## 4. Smart Wearable+ ("BN"): Lenovo G40, LEGION GH500, S40, S20, QD700, and the ODM's server-listed names

The phone must already hold the headset bonded over classic Bluetooth; the app then opens **GATT on that same address** (service `0000AE00-...`, write
`AE01`, notify `AE02`, JieLi's generic service, also used by PairFree's KZ and GOBOULT: matched by exact Bluetooth name, never by the service alone). The
app asks for no larger MTU, so a write over 20 bytes is split into raw 20-byte chunks the firmware reassembles the way it reassembles a serial stream
(`LenovoBnGattChannel`, reusing the same MTU-3 split PairFree's Airoha brands use, `RacePacket.gattWrites`, though nothing here is RACE framing). One request
is in flight at a time, 3 s timeout, one resend, as the app does.

Frame: `42 4E | flags | 01 | len LE16 | cmd LE16 | items... | checksum LE32`. `len` is the item bytes' length plus 6; the whole frame is `len` plus 6. The
checksum is the 32-bit little-endian sum of every byte before it. `flags`: the app sends `0x81` with a payload (set), `0x01` without (get). On receive, bit
6 set or bit 7 clear means a reply to a request; bit 7 set and bit 6 clear means an unasked state report. Items are `type LE16, length LE16, value`, read one
after another to the checksum (so a reply to a set, which carries a result item first, and an unasked report, which does not, both parse with the same
walk). A set's result item (type 13) is 0 ok, 1 failed, 2 unsupported, 3 wrong state, 4 unknown operation, 5 unknown attribute id; PairFree only applies a
reply whose result is 0 (or has none, an unasked report), matching the app's own rule to offer a setting only once its get answers.

| Cmd | What | PairFree |
|---|---|---|
| 1 | device info: manufacturer, model, ids, left/right/case hardware and firmware | firmware version (from the software-version field) |
| 2 | device status: Bluetooth/HID/ANCS connected, connection count, left/right online, master id | left/right online (information rows) |
| 9 | battery: left, right, case (each `& 0x7F`, top bit masked off), DC-in | batteries |
| 11 | EQ mode (item 3): 0 default, 1 popular, 2 rock, 3 electron, 4 ballad, 5 classical, 6 jazz, 7 country, 8 customization | equalizer preset (BandEq) |
| 13 | custom EQ (item 6): count, then up to 11 signed bytes | equalizer custom curve, 10 fixed bands (BandEq) |
| 12 | field/sound effect (item 4): 0 off, 1 3D panorama, 2 3D surround, 3 flowing vocals, 4 game gain, 5 battlefield, 6 spatial audio | choice row |
| 14 | auto off (item 5, minutes): 0 never, 15, 30, 60 | choice row |
| 8 | supported actions (a list of item 8) | the action choices offered on every key row |
| 16 | key action: get returns a list of `keyType LE16, action LE16`; set writes one pair (item 9) | one choice row per key the earbuds report, 27 possible key types (power/volume/left/right/lighting/sound-effect button, each click/double/triple/long as the model has them), 17 possible actions |
| 17 / 20 | voice prompt language (item 14) / supported languages (list of item 14): 0 Chinese, 1 English, 2 French, 3 Spanish, 4 Russian, 5 Arabic, 6 Japanese, 7 Korean | choice row |
| 18 / 19 | favourite EQ list / favourite effect list (each a list of item 3 or item 4) | one toggle per EQ mode and per effect; at least one of each list must stay on, matching the app's own rule |
| 24 | low latency switch (item 16) | toggle |
| 25 | handset ("DAC") gain switch (item 16) | toggle |
| 31 | microphone gain switch (item 16) | toggle |

No model in the app has an ANC screen: the server marks T08/T21/T24 as supporting ANC, but the SDK's own enum gives "open" and "transparent" the same wire
value, so command 33 could not drive a real noise control even if a screen called it; blocked: the command cannot do what it would be built for; checked:
the Dart object pool and method cross-references never call it (`data/completeness.json`, `lenovo-benio-anc`; `data/unused_ids.json`,
`LenovoCommands.BN_CMD_ANC_MODE`).

### 4.1 Models

| Bluetooth name | Kind | In the app's own code | On the ODM's server list only |
|---|---|---|---|
| Lenovo G40, LEGION GH500, QD700, Lenovo S40, Lenovo S20 | headset/headphone/TWS | yes | no |
| Lenovo O40, T08, T21, T24, CS-A100W, A60, GUDE X20S, COUPANG B20S, AL-SoundPro, BENIO O50 | TWS/headphone/unknown | no | yes |

The server-listed names (fetched without sign-in, `E:\Builds\research\lenovo-tools\fetch_models.py`, raw replies outside the repo) are not all Lenovo-badged;
other sellers use the same ODM platform. Whether they answer `BN` frames the same way the five coded models do is open (`data/completeness.json`,
`lenovo-benio-server-models`, needs-report).

## 5. Equalizers

| App | Bands (Hz) | Range | Presets |
|---|---|---|---|
| Smart Wearable | 31, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000 | -6..6 dB | Extra Bass, Natural, Vocal, Jazz, Treble, Custom |
| Smart Wearable+ | 31, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000 (the app labels three of these "bass", "midrange" and "treble" instead of a number) | -8..8 dB | Default, Popular, Rock, Electron, Ballad, Classical, Jazz, Country, Customization |

Neither app offers a frequency or Q for any band, so PairFree keeps them fixed. A custom curve on Smart Wearable+ also sets EQ mode 8 (customization), as the
app does.

## 6. The server (Smart Wearable+ only)

Both protocols' value tables are in the apps; nothing needed for control comes from a server. `https://iot.bengnio.com:8003` gives, without sign-in, the
model list (`POST /headsetModel/findByAll`) and each model's fixed gestures (`GET /headsetManualOperation/getList`); PairFree reads every `BN` command from
the earbuds themselves instead, so none of that data feeds the brand's build. Smart Wearable's own server (`smartdm.lenovo.com`) is firmware and telemetry
only, not contacted.

## 7. What rests on the code alone

Everything: nothing here has been tried on real earbuds. In particular: which of the EQ, effect, language, key and switch commands each Smart Wearable+
model answers; whether the server-listed models accept `BN` frames at all; whether these headsets show AE00 over classic SDP or only LE GATT; the meaning of
`DEVINF`'s activity-state field beyond what the app's own screens use it for.
