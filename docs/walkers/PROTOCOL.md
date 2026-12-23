# PROTOCOL — Walkers Link earbuds, muffs and walkie-talkie headsets

Five protocol families were found in the app. All are phone-initiated; the app never broadcasts. Every
family is described below with its transport, frame layout and worked examples. Checksum arithmetic for
every example is shown so it can be re-checked by hand; the same frames are in vectors.json.

| Family | Models | Transport | Frame summary |
|---|---|---|---|
| AB | Suppressor | BLE GATT | FF + type + id + len + payload, no checksum |
| GAIA | Silencer, Silencer 2, Razor XV, Atacs, Raptor, Restrictor | Classic RFCOMM and/or BLE GATT | Qualcomm GAIA framing, vendorId 10 |
| AWHA | Disrupter | Classic SPP (RFCOMM) | com.awota SDK frames, ctrl = (set<<7) or group + opcode |
| Muff | Recon BT, Firemax BT, Razor, Razor v2, XCel | BLE serial | 5A + function + six data bytes + additive checksum |
| WT | Razor WT, Recon WT | BLE serial | 5A + function + seven data bytes + additive checksum |

## AB (Suppressor) — new brand-specific BLE serial

**Transport.** Bluetooth LE GATT. The protocol channel is the app's config service
`436f756e-7472-796d-6174-68001e7c0000`: frames are written to characteristic `...0001` and replies arrive as
notifications on characteristic `...0002` (in the 2026-12-09 wire capture these were handles 0x000C and
0x0009; the app's characteristic manager selects exactly this pair for the Suppressor). The earbuds also
expose characteristics `0000ff14-...` and `0000ff15-...`; the app uses their presence to validate a
Suppressor connection, and the same two UUIDs appear in the app as private firmware-update notify/write
constants — they belong to the FOTA path together with service `ff12-0000-1000-8000-00805f9b34fb`, which
must never be exercised (see OPEN.md, "Never send").

**Frame.** Five bytes minimum, no checksum:

| Offset | Field | Notes |
|---|---|---|
| 0 | Start | always 0xFF |
| 1 | Type | 0x20 notify, 0x40 get (read), 0x80 set (write) |
| 2 | Command id | see table below |
| 3 | Length | payload length as a single byte (0 when no payload) |
| 4.. | Payload | little-endian multi-byte values |

**Command ids.** 1 BLE address, 2 sleep time, 3 battery, 4 firmware version, 5 restore defaults
(never send), 6 volume, 7 volume sync, 8 listening mode (the app's enum calls it ambient mode),
9 ambient enabled, 255 boot code (defined, never sent).

**Replies.** A get or set reply repeats the type and id; its payload starts with a result byte that the app
strips before parsing: 0 success, 1 not supported, 2 not allowed, 3 no resource, 4 format error,
5 parameter error, 0xFF fail. Set replies carry only the result byte (`FF 80 <id> 01 00` was observed for
every successful set). Get replies carry the value(s) after the result: battery three bytes, firmware version
three bytes, volume two bytes, listening mode / ambient enabled / volume sync one byte each, sleep time a
two-byte little-endian wire value.

**Field layouts.**
- Battery reply: three bytes after the result — left ear, right ear, case — each a percentage 0–255 as sent
  (the capture showed 100 / 100 / case 66).
- Volume set payload: two bytes, left then right; the app clamps to 0–14 and sets its max-volume state to
  14 on connect. Default level 4.
- Listening mode set payload: two bytes little-endian of a wire value 0–3 (Universal=0, Clear Voice=1,
  HF Boost=2, Power Boost=3). The reply's first byte is mapped through the app's enum as value+1, so wire
  0 shows as Universal.
- Sleep time set payload: one byte — the app casts its minute values to a byte: Off = 0xFF (from 65535),
  2Hrs = 0x78 (120), 4Hrs = 0xF0 (240), 6Hrs = 0x68 (104, truncated from 360). All four set bytes were
  observed on the wire in the 2026-12-09 capture. The get reply carries a two-byte little-endian wire value
  after the result (`... 00 F0 00` = 240 was observed), but the app's parser reads only the first byte masked
  to unsigned, so the enum values 360 (6Hrs) and 65535 (Off) can never match: a 6Hrs setting always reads
  back as Off after a re-read. This is an unconditional app bug, confirmed in source and on the wire.
- Firmware version reply: after the result, bytes 0–2 are major, minor, patch (the captured earbuds reported
  0.2.5).
- Ambient enabled: get reply byte 0 == 1 means on; set payload {1} turns ambient on, {0} off. The app reads
  this state on connect and re-enables it when off. (The Kotlin parameter is named "mute" but the wire
  polarity follows the get-parser: 1 = on. The capture shows exactly this sequence: a get returning off,
  then `FF 80 09 01 01` at connect.)
- Volume sync: payload {0} or {1}. Senders exist in the view model; no screen control was found.

**Worked examples.**
- Battery get: `FF 40 03 00` (type 0x40, id 3, length 0) — observed verbatim in the capture.
- Set volume left 8, right 12: `FF 80 06 02 08 0C`.
- Set listening mode Power Boost (wire 3 → little-endian 03 00): `FF 80 08 02 03 00` — observed verbatim.
- Set sleep 6Hrs (truncated byte 104 = 0x68): `FF 80 02 01 68` — observed verbatim.

**Recorded evidence.** A Bluetooth HCI snoop capture from the contributor's phone (system bug report of
2026-12-09, session ~14:59–15:03 local; kept in work/ on this machine, never submitted) records a full
Walkers Link session against real Suppressor earbuds. It confirms on the wire: every get command above with
replies matching these layouts; volume sets swept across the range up to 14 (0x0E), including asymmetric
left/right values, each answered `FF 80 06 01 00`; all four listening modes set in order; sleep sets for Off,
2Hrs (twice), 4Hrs and the truncated 6Hrs byte; the ambient-enabled get/set sequence at connect; volume sync
reported on. The captured BLE-address reply is deliberately not reproduced anywhere in this package — it
contains a real device address. A second capture (2026-12-10, touch-gesture session) is described next.

**Device-initiated frames and channel facts (2026-12-10 gesture capture).** Channel facts, both captures agree:
before any application frame the app writes `01 00` to the notify characteristic's CCCD (handle 0x000A in this
capture) as an ATT Write Request — the session's only write-with-response — then fires its get burst (battery,
firmware, volume, sleep, BLE address, listening mode, volume sync, ambient enabled; all eight within ~17 ms
here), and every application frame is an ATT Write Command (0x52, no response) to `...0001`. Immediately after
service discovery the phone requests a 20–30 ms connection interval, latency 2, supervision timeout 5 s.

Device-initiated frames of type 0x20 do exist:
- `FF 20 08 01 <mode>` — listening-mode change push: single byte, no result byte (the app's NOTIFY branch does
  not strip one). Observed five times on touch-panel holds, cycling forward Universal → Clear Voice → HF Boost
  → Power Boost → Universal with wrap-around (@40.71, 44.39, 47.87, 132.35, 550.05 s of that capture). The app
  sends nothing after any push — no poll, no ack on the wire.
- `FF 20 03 03 <b1> <b2> <b3>` — battery/charging-state push, observed once (@255.33 s) as `00 64 64`. b2/b3
  match the get reply's left/right percent layout; b1 is unconfirmed (result byte or charging flag — OPEN.md).
  No case byte, unlike the get reply.

Touch media gestures are NOT AB frames: single/double/triple taps appear as AVRCP passthrough commands on the
classic audio link (PLAY 0x44, PAUSE 0x46, FORWARD 0x4B, each press+release; no BACKWARD and no HFP traffic in
this capture). No ambient-volume push (`FF 20 06 ...`) was ever observed — see OPEN.md.

Two more wire facts from this session: the sleep get reply was `FF 40 02 03 00 68 0C` (little-endian 3176, not
any app enum value; its low byte equals the truncated 6Hrs set byte 0x68 sent in the 2026-12-09 session — the
stored state after that set is not a valid enum value, and the app's first-byte parser reads it as Off); and
with the left bud in the case the battery get reply was `FF 40 03 04 00 64 64 64` (left 100, right 100,
case 100 — the in-case bud still reports its own percent).

## GAIA (Silencer line) — known Qualcomm family, Walkers' numbers on top

This is the Qualcomm/CSR GAIA protocol PairFree already implements for other vendors. What differs here:
vendorId **10** (0x000A), the command numbers below, and the CSR BLE characteristic UUIDs. The app treats
the 0x8000 bit of a response status as the acknowledgement marker.

**Classic RFCOMM frame** (built by the app's GAIA BREDR packet builder; parse side symmetric):

| Offset | Field | Notes |
|---|---|---|
| 0 | Start | 0xFF |
| 1 | Type | 0x01 |
| 2 | Flags | 0 = no checksum, 1 = XOR checksum appended |
| 3 | Payload length | payload bytes only (max 254) |
| 4–5 | Vendor id | big-endian; Walkers uses 00 0A |
| 6–7 | Command id | big-endian |
| 8.. | Payload | |
| last | XOR checksum | only when flags = 1, over all preceding bytes |

Total length = payload + 8 (+1 with checksum). The parser derives payload length from the total:
total−9 when the flag bit is set, else total−8.

**BLE GATT frame.** No header, no length, no checksum: vendor id (2 bytes big-endian), command id (2 bytes
big-endian), then payload. The app's BLE characteristic map holds the CSR GAIA endpoints under base
`d102-11e1-9b23-00025b00a5a5`: Command `00001101-…`, Response `00001102-…`, Data `00001103-…`; the GATT
service watches and writes on the Data endpoint characteristic.

**Response convention.** Payload index 0 is result/status; data starts at index 1 (battery millivolts are a
little-endian 16-bit pair at indices 1–2, RSSI at index 1, API version bytes at 1–3, TWS speaker at 1 and
channel at 2, TWS volume at 2).

**Commands used by Walkers.** Left earbud volume: get 647 / set 519 (the app's constant names mention LED
control — historical). Right earbud volume: get 662 / set 534. Sleep ("auto off"): get 661 / set 533 with
payload {0} = 2Hrs, {1} = 4Hrs, {2} = 6Hrs, {3} = Off. Listening mode: get 672 / set 544 (constant names
mention user EQ — historical), wire values Universal=0 … Power Boost=3; the reply's index-1 byte maps to
the app enum as value+1. Battery: 770, reply millivolts little-endian at indices 1–2; percent =
round((mV − 3250) / 950) × 100 clamped at 0 — except the original Silencer, for which the app uses the
received value directly as a percentage. RSSI: 769 (re-polled every 5 s). API version: 768. TWS routing:
get 676 / set 548 (payload speaker + channel; reply index 1 = speaker 0 master / 1 slave, index 2 = channel
0 stereo / 1 left / 2 right / 3 mono). TWS volume: get 677 / set 549 (0–127). Ambient mute: 522 with the
flag verbatim ({0} or {1}); no screen caller found. Charger events: register notification 16385 (event 9 =
charger), cancel 16386, event push 16387 whose index-1 byte == 1 means charger connected; the app answers
the event with status 0 or 5. Defined but not sent from any screen: AV remote control 543, trim TWS volume
550, EQ presets get 660 / set 532 (an equalizer manager exists but is not wired to the GAIA earbud screens).
VM upgrade connect/control/disconnect 1600/1602/1601 are firmware-update traffic — never send.

**Connect behaviour.** The app probes features in order: get 647, then {662, 661, 672, 660}, then
{676, 677}, then a 543 probe, then an upgrade probe; feature indices are LED=0, EQ=1, TWS=2, REMOTE=3,
UPGRADE=4. Max volume state is 7 for Silencer 2 and 14 for the other GAIA models. Volume sent on the wire
carries a per-ear balance offset from the app's local database: displayed ambient volume plus left/right
balance = wire bytes. A fitment check re-sends {0} to both volume commands, then restores stored state.

**Worked examples.**
- Battery get over RFCOMM (no checksum): `FF 01 00 00 00 0A 03 02` — start, type, flags 0, payload length
  0, vendor 00 0A, command 03 02 (770).
- The same over BLE GATT: `00 0A 03 02`.
- Set left volume to 10 over RFCOMM (command 519 = 0x0207): `FF 01 00 01 00 0A 02 07 0A`.

## AWHA over classic SPP (Disrupter) — new; com.awota SDK

**Transport.** Classic Bluetooth serial (RFCOMM). The SDK connects to one of two service UUIDs:
`00001101-0000-1000-8000-00805f9b34fb` ("AW" variant) or `000007E3-0000-1000-8000-00805f9b34fb`
("HA" variant). A flag chosen at connect time picks the UUID and, with it, one of two frame formats. Which
format the Disrupter firmware answers is not determinable from the app alone (OPEN.md).

**Request frame, full form** (the SDK's OTA-layer sender; constant for 'P' is 80 = 0x50):

| Offset | Field | Notes |
|---|---|---|
| 0 | 0x50 ('P') | start |
| 1 | 0x41 ('A') | |
| 2 | Subtype | hardcoded 0x0B for these commands |
| 3 | 0x00 | |
| 4 | Length | total frame length − 5 |
| 5 | ctrl | (setFlag << 7) or group; groups: Device=0, DSP=1, HA=2, ZEN=3 |
| 6 | Opcode | selects the command within the group |
| 7 | Payload length | |
| 8.. | Payload | |

**Request frame, short form** (the SDK's other sender): just ctrl, opcode, payload length, payload — no
'P' header. The app's command-name strings are log labels only; the selector is always group + opcode.

**Response framing.** The parser resynchronises on a first byte in {0x00, 0x40, 0x01, 0x81, 0x02, 0x82,
0x42} and takes a whole frame as byte[2] + 3 bytes long. For the full form the response starts 'P' (0x50),
'I' (0x49), subtype echo; absolute index 11 echoes the opcode, index 12 is an ack status (0 = OK) and, for
HA-group commands only, index 13 carries a return code — the same result table as AB (0 success … 0xFF fail).
The SDK hands callers a data array copied from absolute index 10 onward, so every `data[n]` offset in the
catalogue below is relative to that copy: data[0] = absolute index 10, and for HA commands data[3] is the
return-code slot. For the short form the app matches response[0] == ctrl and response[1] == opcode.
Field semantics below were read from the service layer's parsers; a recording would confirm the exact
response header on the wire (OPEN.md).

**Command catalogue** (group.opcode → meaning, reply field the app reads):
- Device (0) op 4: connection status — data[3], bit 6 and bit 0 (ear-side flag) read by the service.
- Device (0) op 5: battery — data[3], [4], [5] = left, right, case percent.
- Device (0) op 13: firmware version — data[3..5] left and data[6..8] right, each major.minor.patch.
- HA (2) op 29: volume — get returns wire levels at data[4], [5] (left, right); set sends two bytes. The
  app's displayed ambient volume plus per-ear balance = wire byte; when both computed values are ≤ 0 the
  app mutes first (op 21) and then writes.
- HA (2) op 5: sound mode — get returns data[4] = environment index; set sends {modeIndex}. The index is
  focus group × 4 + listening mode: 0 Front+Universal, 1 Front+Clear Voice, 2 Front+HF Boost,
  3 Front+Power Boost, 4 … 7 the same four under 360.
- HA (2) op 21: ambient mute — get: data[4] == 0 means muted; set sends {1} unmuted / {0} muted. Driven
  automatically by the volume logic above; no dedicated screen control found.
- HA (2) op 9: HA table — get (request {modeIndex}) returns flags in data[4]; set sends
  [modeIndex, noiseCancelling wire, listeningFocus wire, 0]. NoiseCancelling wire values are ON = 0xDC
  (signed −36) and OFF = 0x1C (28) — odd, reported exactly as the app holds them (OPEN.md). ListeningFocus
  wire: Front = 1, 360 = 0.
- HA (2) op 11: ambient mode — get checks data[4] == 0; set sends [v, 3, v, 3] where v is 19 for
  "Max Protection" or 18 for "Life Style".
- DSP (1) op 9: equalizer switch — {b}; reply data[3] == 1 means on.
- DSP (1) op 7: equalizer bands — set sends 20 bytes, the ten signed band gains repeated twice; get parses
  response indices 3–12 (ten band gains). Bands are 32, 64, 125, 250, 500, 1k, 2k, 4k, 8k, 16k per the app's gain-holder
  field names; on-screen band captions were not found in the string table (OPEN.md).
- DSP (1) op 8: equalizer global gain — set sends {g, g}; get reads data[3].
- DSP (1) op 6: custom-equalizer flag — {b}; reply data[3] == 1 means on.

**Worked examples.**
- Battery get (Device group, opcode 5, read → ctrl 0x00; total 8 bytes so length field = 3):
  `50 41 0B 00 03 00 05 00`.
- Set volume left 8 right 8 (HA group, set flag → ctrl = 0x80 or 2 = 0x82; opcode 29 = 0x1D; total 10 so
  length field = 5): `50 41 0B 00 05 82 1D 02 08 08`.

## Muff serial (Recon BT, Firemax BT, Razor, Razor v2, XCel) — new BLE serial

**Transport.** Bluetooth LE; the app subscribes to notifications and then sends a read frame.

**Frame.** Eight bytes:

| Offset | Field | Notes |
|---|---|---|
| 0 | Start | always 0x5A |
| 1 | Function | see below |
| 2 | Battery level | percent (reply) |
| 3 | Always 0x00 | |
| 4 | Volume | wire value; displayed = wire − 1 |
| 5 | Sleep mode | Off=4, 2Hrs=1, 4Hrs=2, 6Hrs=3 (note: differs from AB and GAIA) |
| 6 | Listening mode | app enum values: Universal=1 … Power Boost=4 |
| 7 | Checksum | sum of bytes 0–6, masked to one byte |

**Function bytes.** Read = 0xAA, write = 0xBB, update = 0xC7 (firmware-update traffic — never send),
read/max volume = 0xFA, notify-volume = 0xAF, plain notify = 0x00.

**Parsing.** The app rejects frames shorter than 8 bytes or carrying the write function; when a notification
carries a multiple of 8 bytes it reads the last 8, otherwise the first 8; it verifies start byte, a valid
function and the checksum.

**Single-feature writes.** A write carries one feature's value in its slot (volume at 4, sleep at 5,
listening at 6) and blanks the other two slots to 26 (0x1A, "no change"). The battery slot carries the last
known battery level. Volume wire range is 0–10 normally (displayed 0–9); if the device answers a volume
read with a notify-volume frame first, the app raises its max state to 14 and the wire range extends to 15.

**Worked examples.**
- Read request: `5A AA 00 00 00 00 00` + checksum (90 + 170 = 260; 260 mod 256 = 4) →
  `5A AA 00 00 00 00 00 04`.
- Volume read request: `5A FA 00 00 00 00 00` + checksum (90 + 250 = 340; mod 256 = 84 = 0x54) →
  `5A FA 00 00 00 00 00 54`.
- Write listening mode Clear Voice (wire 2), battery slot 0, volume and sleep blanked to 26:
  `5A BB 00 00 1A 1A 02` + checksum (90+187+0+0+26+26+2 = 331; mod 256 = 75 = 0x4B) →
  `5A BB 00 00 1A 1A 02 4B`.

## WT serial (Razor WT, Recon WT) — new BLE serial

**Transport.** Bluetooth LE, same manager style as Muff.

**Frame.** Nine bytes:

| Offset | Field | Notes |
|---|---|---|
| 0 | Start | always 0x5A |
| 1 | Function | read = 0xAA, write = 0xBB, max-volume query = 0xFA (same values as Muff) |
| 2 | Battery level | percent (reply); writes carry 0 here |
| 3 | Volume | wire 0–7; displayed = wire + 1 → UI 1–8 |
| 4 | Main channel | wire 0–21; displayed = wire + 1 → UI 1–22 |
| 5 | Sub channel | wire 0–99; displayed as-is (no offset) |
| 6 | Priority channel | wire 0–22; displayed as-is (no offset) |
| 7 | Vox mode | Disable=0, Low=1, High=2 |
| 8 | Checksum | sum of bytes 0–7, masked to one byte |

**Parsing.** The app requires exactly nine bytes, start byte 0x5A, a valid function and a matching
checksum. When sub or priority channel is disabled the app's getter reports 0; what the earbuds put on the
wire for "disabled" needs a recording (OPEN.md). Channel presets with names are an app-local feature stored
on the phone — no wire traffic.

**Worked example.**
- Read request: `5A AA 00 00 00 00 00 00` + checksum (90 + 170 = 260; mod 256 = 4) →
  `5A AA 00 00 00 00 00 00 04`.
