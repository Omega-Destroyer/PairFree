# Teufel: how the Teufel Go app talks to its products

Read from Teufel Go 1.20 (`de.teufel.android.app.bluetooth.playstore`, versionCode 11834) by static analysis.
Nothing was sent to any product. Byte values are hex. "BE" = big-endian (high byte first), "LE" = little-endian.
Class and method names are the jadx names of the obfuscated app, given as evidence only. Every command, with its
payload and evidence, is in `commands.json`. Each screen's settings are in `settings.md`. Every control with its app labels,
slots and value tables is in `controls.json`; identification and per-product routing are in `routing.json`; and every worked
frame below (plus more) is in `vectors.json` with its inputs and evidence.

## 1. Overview

The app sorts every model into one of four platforms (`n7.q.l` maps a model class to `v7.s0`). All four are controlled over
**classic Bluetooth RFCOMM**. The app builds Bluetooth LE managers for GAIA and RACE, but its platform selector (`E7.f`) keeps only
the classic-Bluetooth managers, and every feature handler is built on those (`v7.C3235c.d`). LE is used only to find speakers
during discovery and, in code that is never reached, for firmware updates.

| Platform (`v7.s0`) | Models | Frames | Known to PairFree? |
|---|---|---|---|
| QCC_GAIA_3 | AIRY TWS PRO | Qualcomm GAIA v3, Teufel vendor `2CC2`, Teufel feature `20` | GAIA v3 framing yes (Sennheiser); Teufel's feature and commands are new |
| QCC_GAIA_1 | AIRY SPORTS, REAL BLUE, REAL BLUE IN, REAL BLUE NC, REAL BLUE PRO, SUPREME IN, SUPREME ON, ROCKSTER AIR 2 | GAIA v1 frames, Qualcomm vendor `000A` and Teufel vendor `2CC2` | framing yes (Sennheiser GAIA v2); Teufel's commands are new |
| AIROHA_RACE | AIRY TWS 2, AIRY SPORTS TWS 2, REAL BLUE TWS 2, REAL BLUE TWS 3, REAL BLUE NC 3, REAL BLUE PRO 2 | Airoha RACE, Teufel ids `EE00`–`EEFF` plus standard RACE ids | framing yes (JBL section 10); Teufel's `EExx` ids are new |
| ACTIONS | MOTIV GO 2, MYND, ROCKSTER 2, ROCKSTER CROSS 2 (+ Fender), ROCKSTER EDGE, ROCKSTER GO 2, ROCKSTER NEO (+ Fender) | the same GAIA v1 frames and `2CC2` commands as QCC_GAIA_1 | as QCC_GAIA_1 |

"ACTIONS" (Actions Semiconductor) only changes the firmware-update path (never send). The speakers' control protocol is
Teufel's GAIA v1 command set.

### 1.1 Finding the product and opening the link (all platforms)

- **Identification:** a model is matched only by its Bluetooth name. The phone's device name must equal one of the model's
  `bluetooth_names` (`models.json`), ignoring case (`p261v7.C0.G` at `p261v7/C0.java:242-255`; `p288xc.q.java:13` =
  `equalsIgnoreCase`). The device picker (`p202q7/C1524aa.java:120-125` via `n.AbstractC1419u.q/r`,
  `n/AbstractC1419u.java:435-436`) keeps only devices of type CLASSIC or DUAL whose name maps to a model in
  `p271w7.I.f29429a` (`p271w7/I.java:12-20`). That list leaves out ROCKSTER AIR 2, ROCKSTER EDGE and REAL BLUE PRO 2
  (`p271w7.B`, `p271w7.E`, `p271w7.w`). They are in `f29430b`, used for already-connected devices, so the app does not
  offer them for discovery.
- **Unsupported names:** "Teufel REAL BLUE TWS", "Teufel AIRY SPORTS TWS", "Teufel AIRY TWS", "Teufel REAL BLUE",
  "Teufel REAL BLUE NC" and "ROCKSTER 2 Channel 2" are on a "Product not supported" list (`p261v7.C0.H`,
  `p261v7/C0.java:258-262`). Two of them equal the only names of REAL BLUE and REAL BLUE NC (OPEN.md).
- **LE discovery (speakers):** the app scans for service `00001802-0000-1000-8000-00805f9b34fb` or
  `ce1eb45c-1bd2-45be-8163-acc88be94cb2` (`p202q7/C1524aa.java:96`). It also accepts a result that carries manufacturer
  data under company `0x0AD2` whose byte 4 bit 0 is set (`p060e8/K4.java:268-282` case 16). Teufel manufacturer data
  (company `0x0AD2`, else `0x2CC2`; parsed in `p202q7/C1808y7.java:89-105`, record class `p261v7.B0` at
  `p261v7/B0.java:9-26`):

  | Offset | Size | Field | Use in the app |
  |---|---|---|---|
  | 0 | 2 BE | device id | parsed, never compared |
  | 2 | 1 | colour id (`models.json` _about) | stored as the product colour |
  | 3 | 1 | capabilities | parsed, unused |
  | 4 | 1 | power state | bit 0 must be set (company `0x0AD2` only) |

- **RFCOMM:** secure socket (`createRfcommSocketToServiceRecord`, `p034c8/C0812l.java:201`, `Z2/c.java:194`). If no UUIDs
  are cached the app runs SDP (`fetchUuidsWithSdp`, 2000 ms wait, `p034c8/C0812l.java:181-187`). Service UUID
  (`p005a8/a.java:92-106` case 1; constants `p047d8/C0996d.java:36-44`):
  - RACE models: `00000000-0000-0000-0099-AABBCCDDEEFF` (`p203q8/C1848m.java:60`, `U2/c.java:12`, `W2/b.java:12-15`).
  - All others: `00001101-0000-1000-8000-00805f9b34fb` (SPP) if the device lists it, else
    `00002101-0000-1000-8000-00805f9b34fb` if listed, else `00001107-D102-11E1-9B23-00025B00A5A5`.

  A 5000 ms timeout closes the RFCOMM socket (`p034c8/C0810j.java:43-50`). On Android 12+ the app requests bonding for
  a listed set of speakers (`Ac/C0058s.java:343-346`).
- **Nothing is sent on connect.** Reads are started by the screens: the dashboard manager (`p202q7/C1552d2.java`,
  dashboard "1.0 Dashboard") launches them in parallel, and the manager sends them one at a time, so the order on air is
  not fixed.

## 2. GAIA v1 frames (QCC_GAIA_1 models and the ACTIONS speakers)

Builder `e8.r.P1`; reader `e8.C1383a.a`; checksum `g8.C1693c.a`.

| Offset | Size | Value |
|---|---|---|
| 0 | 1 | `FF` |
| 1 | 1 | version `01` |
| 2 | 1 | flags: the app always sends `01` (bit 0 = a checksum byte follows); the reader honours bit 0 |
| 3 | 1 | payload length N (0..254) |
| 4 | 2 BE | vendor: `2CC2` Teufel, or `000A` Qualcomm (`f8.c` and Mimi `f8.e` commands, and the battery/charger event registrations of the headphones) |
| 6 | 2 BE | command id; bit 15 (`8000`) set = acknowledgement |
| 8 | N | payload |
| 8+N | 1 | checksum = XOR of every byte before it, starting with the `FF` |

- **Reader:** it reassembles byte by byte into a 264-byte buffer and drops a frame with a wrong checksum. That was checked in
  jadx fallback (bytecode) output; the normal decompilation misleads here. It also drops unknown (vendor, command) pairs.
  The length byte is used signed, so a device frame with a payload of 128 bytes or more is never completed. No reply in
  this app is that long.
- **Acknowledgement:** a frame with the request's command plus `8000`. Payload byte 0 is the status: `00` = success,
  anything else is failure (the app has no table of codes). Data starts at payload byte 1.
- **Timing (`e8.AbstractC1465n3.S1/T1`):** one command in flight, held by a mutex from write to ack. The app waits up to
  **10 000 ms** for the ack: the field is 5000 at construction and set to 10000 by `A1()`, which `MainApplication` calls.
  Exceptions:
  - 500 ms: the battery, charging, internal/external-battery and TWS-battery reads (`R1(..., 28)`) and Qualcomm `0302`.
  - 30 s: the firmware-update commands.

  After each ack the app waits **50 ms** before the next command.
- **Events:**
  - Register with `4001` and payload `[event id]`; cancel with `4002 [event id]`.
  - The device sends `4003` with `[event id][data]` (`d8.e1`, parser `AbstractC1465n3.O1`). The app never acknowledges events.
  - Event registrations use vendor `2CC2`, except that the QCC headphones register battery `8A` and charger `09` with vendor
    `000A`. The cancel of the battery event uses `2CC2`.
  - Many dashboard values are polled until their first event arrives: every 2000 ms, 5000 ms for Dynamore, 15000 ms for
    sound mode and party link, 1000 ms for noise mode on the headphones.
- **MCU tunnel (`2CC2:0851`, ROCKSTER AIR 2 only):**
  - Request payload: `[inner command u16 BE][inner arguments]`. Inner "get" commands carry one argument byte `00`.
  - Reply payload: `[00 status][inner command u16, bit 15 may be set][inner status, 00 = ok][result...]`.
  - Events from the MCU arrive as a `0851` packet whose payload bytes 1..2 are `4003`; the event follows from byte 3.
  - Tunnelled commands use a second mutex (`AbstractC1465n3.f18684l`).

### 2.1 Worked frames (built by hand from the layouts above; not recorded)

| What | Frame |
|---|---|
| Qualcomm battery read (headphones) | `FF 01 01 00 00 0A 03 02 F4` |
| register battery events (headphones) | `FF 01 01 01 00 0A 40 01 8A 3F` |
| set noise control to ANC (REAL BLUE NC / PRO) | `FF 01 01 01 2C C2 08 17 01 0E` |
| auto-off 30 min (Qualcomm timer 0, 1800 s) | `FF 01 01 03 00 0A 01 09 00 07 08 F1` |
| speaker master volume 30 | `FF 01 01 01 2C C2 08 67 1E 61` |
| its expected ack | `FF 01 01 01 2C C2 88 67 00 FF` |
| speaker event "master volume 40" | `FF 01 01 02 2C C2 40 03 85 28 FD` |
| ROCKSTER AIR 2 battery read through the tunnel | `FF 01 01 03 2C C2 08 51 03 02 00 4A` |

### 2.2 Differences from PairFree's GAIA v2 (docs/sennheiser/PROTOCOL.md 3, 4.9)

- The frame is the same shape. The Teufel app always sets flags `01` and appends the checksum. PairFree's Teufel GAIA talks
  build the same flags `01` + XOR-checksum frames (`TeufelCodec.gaia`) rather than the flags-0 frames of its Sennheiser GAIA
  v2 code, and accept only complete checksummed frames.
- Vendor ids: `2CC2` for Teufel, `000A` for Qualcomm. The RFCOMM service is SPP rather than a vendor UUID.
- Timing: 10 s ack timeout (500 ms for battery reads) and a 50 ms gap.
- The Qualcomm user-EQ group write (`021B`: `[count u16]`, then `(param u16, value u16)` pairs, then `00 00`) and the parameter
  id formula `0x0100 | band<<4 | type` match what PairFree builds. Units: frequency Hz×3, gain dB×60 (signed), Q×4096.
  Master gain is parameter `0101`.

## 3. GAIA v3 frames (AIRY TWS PRO)

Builder `e8.r.P1` (GAIA3 branch); reader `e8.C1383a.a` (version ≥ 3); commands `e8.I4`; packet class `g8.C1695e` (the app's
`Gaia3Packet`).

| Offset | Size | Value |
|---|---|---|
| 0 | 1 | `FF` |
| 1 | 1 | version `03` |
| 2 | 1 | flags `01` (checksum follows) |
| 3 | 1 | payload length N (0..254) |
| 4 | 2 BE | vendor: `2CC2` Teufel; `001D` Qualcomm for the firmware-update and notification-registration packets |
| 6 | 2 BE | command word = feature << 9 \| type << 7 \| command id |
| 8 | N | payload |
| 8+N | 1 | checksum = XOR of every byte before it, starting with the `FF` |

- **Packet type:** 0 command, 1 notification, 2 response, 3 error (`h8.EnumC1792d`).
- **Teufel commands:** all use vendor `2CC2`, feature `0x20`. The command word is therefore `4000 | id`, and a response is
  `4100 | id`.
- **Responses have no status byte:** the value starts at payload byte 0.
- **Errors:** an ERROR packet with the same feature and id is a failure. The app takes the error name from the command-id
  field rather than the payload, which looks like an app bug.
- **Matching:** the reply is the first GAIA v3 packet with the request's feature and command id (`e8.C1459m3`); the vendor
  is not compared.
- **Timing:** one command in flight, ack timeout 10 000 ms, then 50 ms before the next command (`e8.I4.H` passes 50).
- **Notifications** (`AbstractC1465n3.z1`):
  - feature `0x20`, id `3C` (60): battery, `[left %][right %]`, `FF` = unknown;
  - Qualcomm basic feature 0, id 0: charger, `[01]` connected, else disconnected;
  - Qualcomm upgrade feature 6, id 0: firmware-update data.

  The app never registers for the first two. Whether the earbuds send them unasked is open.

### 3.1 Teufel feature `0x20` commands (ids decimal / hex)

| Id | Meaning | Request payload | Response payload |
|---|---|---|---|
| 21 / 15, 22 / 16 | noise control get / set | set: `[mode]` | `[mode]`: 0 off, 1 noise cancelling, 2 transparency |
| 24 / 18, 25 / 19 | ANC level get / set (AIRY TWS PRO: adaptive ANC, 1 on, 0 off) | set: `[level]` | `[level]` |
| 28–30 / 1C–1E | touch enable / disable / get state for a side | `[side]`: 0 left, 1 right, 2 volume sliders | get: `[01]` = enabled |
| 31 / 1F, 32 / 20 | touch action set / get | set `[side][gesture][action]`, get `[side][gesture]` | `[action]` |
| 35 / 23, 36 / 24, 37 / 25 | system sounds disable / enable / get | — | get: `[01]` = on |
| 38 / 26, 39 / 27 | auto-off get / set | set: seconds u16 BE | seconds u16 BE |
| 41 / 29 | EQ band get | `[A0 \| band]` | `[band]`, master s16, frequency u16, gain s16, Q u16 (all BE) |
| 42 / 2A | EQ set (24 bytes) | `03`, master s16, then 3 × (`A0 \| band`, frequency×3 u16, gain×60 s16, Q×4096 u16) | — |
| 60 / 3C | battery | — | `[left][right]`, `FF` unknown |
| 70 / 46, 71 / 47, 72 / 48 | multipoint enable / disable / get | — | get: `[01]` = on |
| 80 / 50, 81 / 51 | smart pause (TWS on-ear) set / get | `[0 off, 1 single, 2 both]`; the app writes only 0 and 2 | `[mode]` |
| 82 / 52 | firmware version | — | ≥ 10 bytes: vendor id, product id, product version (u16 BE each), then 4 version bytes; the app shows bytes 7.8.9 (PairFree reads those three bytes as `p[7].p[8].p[9]`; OPEN item 7) |
| 96 / 60 | colour | — | `[colour id]` |

Gesture values: 0 single tap, 1 double tap, 2 triple tap, 3 press and hold. Action values: 0 none, 1 play/pause, 2 next,
3 previous, 4 ANC/transparency/off toggle, 5 voice assistant.

The app also has GAIA v3 code that the AIRY TWS PRO feature set never uses:

| Ids | Feature |
|---|---|
| 3/4/5 | on-ear detection enable / disable / get |
| 6/7/8 | voice assistant |
| 9/10/11 | auto play |
| 12/13/14 | Dynamore |
| 26/27 | ANC button cycle: `[transparency mask][ANC mask]`, bit n = level n+1 |

The EQ group nibble is always 10, which gives `A1`/`A2`/`A3`.

### 3.2 Worked frames (built by hand from the layout; checked with my own script, `work/scripts/gaia3_examples.py`; not recorded)

| What | Frame |
|---|---|
| battery read | `FF 03 01 00 2C C2 40 3C 6F` |
| noise control: noise cancelling | `FF 03 01 01 2C C2 40 16 01 45` |
| noise control read | `FF 03 01 00 2C C2 40 15 46` |
| adaptive ANC on | `FF 03 01 01 2C C2 40 19 01 4A` |
| auto-off 900 s | `FF 03 01 02 2C C2 40 27 03 84 F1` |
| left earbud, double tap = next track | `FF 03 01 03 2C C2 40 1F 00 01 02 4C` |
| smart pause on (both) | `FF 03 01 01 2C C2 40 50 02 00` |
| EQ pad at the neutral point (0.5, 0.5): master 0; band 1 117 Hz 0 dB Q 0.25; band 2 1000 Hz 0 dB Q 0.70; band 3 3500 Hz 0 dB Q 0.25 | `FF 03 01 18 2C C2 40 2A 03 00 00 A1 01 5F 00 00 04 00 A2 0B B8 00 00 0B 33 A3 29 04 00 00 04 00 3A` |
| EQ pad at (0.25, 0.25): master −2 dB; band 1 83 Hz +1.5 dB; band 2 750 Hz +2 dB Q 0.475; band 3 3500 Hz −1.5 dB | `FF 03 01 18 2C C2 40 2A 03 FF 88 A1 00 F9 00 5A 04 00 A2 08 CA 00 78 07 99 A3 29 04 FF A6 04 00 46` |

### 3.3 Differences from PairFree's GAIA v3 (Sennheiser)

- Same command-word layout and packet types.
- Vendor `2CC2`, feature `0x20` (Sennheiser uses `0495`). RFCOMM service: SPP / `2101` / Qualcomm `1107-D102`, chosen from SDP.
- The Teufel app sends the checksum (flags `01`). PairFree's Teufel GAIA v3 talk also sends flags `01` and the XOR checksum,
  and its parser rejects a frame whose checksum does not match.

## 4. Airoha RACE frames (the six AIROHA_RACE models)

The RACE frame is the one PairFree already speaks (`jbl/RacePacket.kt`, docs/jbl/PROTOCOL.md section 10):

```
05  type  length(2, LE, = payload + 2)  id(2, low byte first)  payload      no checksum
```

Types: `5A` command (the app only sends this), `5B` response, `5C` command without response, `5D` indication. What
differs, or is new:

- **Teufel's ids:** the enum `r8.EnumC3028g` stores each id as the two wire bytes read big-endian, so its constant is the
  byte-swapped canonical id. The builder (`r8.C3026e.b`, checked; `p216r8/e.java` and `d.java` use `p164n7/q.java:430-446`
  with the big-endian flag false) writes the constant big-endian, putting the canonical id on the wire little-endian:
  canonical `0CD6` (`GET_BATTERY_LEVEL`) has enum constant `0xD60C` and goes out as `D6 0C`; canonical `EE18`
  (`SET_NOISE_CONTROL_MODE`) has enum constant `0x18EE` and goes out as `18 EE`. Teufel's own commands are canonical
  `EEnn` and wire `nn EE`. `commands.json` gives both forms (`wire_bytes`).
- **Teufel's commands** sit in `EE01`–`EE51`; notifications are `EE17`, `EE81`, `EE8A`, `EE8B`, `EE99` and `EE31`–`EE33`.
  Standard RACE ids used:
  - `0CD6` battery and `1C07` firmware version; both replies are accepted only as `5D` indications;
  - `0901`/`0900` PEQ group (and the ANC module on REAL BLUE TWS 2);
  - `0E06` ANC (REAL BLUE TWS 2 only);
  - `0D00`/`0D01` relay to the other earbud;
  - `0A00`/`0A01`/`0A03` NV read/write/reclaim, `0E03` real-time PEQ and `09FD` save status (EQ write only).
- **No chip read:** the app never reads the chip name (NV `1002`) and has no per-chip logic of its own.
- **Status byte:** the app never checks one. A reply is any `5B` or `5D` with the request's id, or for battery and firmware
  only a `5D`. Parsers read values from byte 1 (boolean reads, levels) or byte 2 (battery, firmware). Two parsers disagree
  with that (auto-off, colour; OPEN.md).
- **Timing:** one command in flight, 5000 ms reply timeout, no pause between commands.
- **Relay (TWS earbuds):**
  1. `0D00` with an empty payload; the reply is (type, id) byte pairs, and type `05` gives the peer id.
  2. Then `0D01` (`RELAY_COMMAND`; `Y0.Y` builds `[05][peer id][inner frame]` and sends it with
     `md.d.p(i.RELAY_NOTIFICATION, payload)` via `Y0.p0`) with `05`, the peer id and the whole inner frame.
  3. The answer is a `5D` `0D01` frame with the inner frame from payload byte 2 (`p060e8/C1135p3`; notification
     `r8.i.RELAY_NOTIFICATION` constant 269). `0D01` is an ordinary write, not a never-send command; the firmware-update
     relays of the bundled Airoha FOTA library are the never-send ones (OPEN.md).

  Relayed: battery, firmware and auto-off of the other earbud, and every NV step of the EQ write.

  Example relayed battery read, peer id P: `05 5A 0B 00 01 0D 05 P 05 5A 03 00 D6 0C 00`.
- **Noise control:**
  - Most models: `EE18 [mode]` / `EE17`, mode 0 off, 1 ANC, 2 transparency, 3 conversation (REAL BLUE NC 3 only).
  - REAL BLUE TWS 2: Airoha `0E06` — `00 0A 01 01 01` ANC, `00 0A 09 04 01` transparency, `00 0B 01` off — read with
    `0901 05 00`.
- **EQ write (EQ pad models):** the DSP coefficients are not computed in the app. They are precomputed blobs in the app's
  assets, one 2-D grid per model, chosen by Bluetooth name. The write sequence, NV keys, data layouts and tuning bands are in
  `settings.md` (Sound) and `commands.json`. PairFree generates the 420-byte two-block blob itself with `AirohaPeq` in
  `TeufelPad.raceBlob`; checked: against the app's five assets at 615 sampled grid points the generated blobs matched 298
  exactly and stayed within 0.075 dB of the same filter response elsewhere (section 6).

Worked frames (built by hand; not recorded):

| What | Frame |
|---|---|
| AIRY TWS 2: noise cancelling on (canonical EE18) | `05 5A 03 00 18 EE 01` |
| REAL BLUE TWS 3: left double tap = volume up (canonical EE13) | `05 5A 05 00 13 EE 00 02 07` |
| battery read, local earbud (canonical 0CD6) | `05 5A 03 00 D6 0C 00` |
| auto-off 1800 s (canonical EE02) | `05 5A 04 00 02 EE 08 07` |

## 5. The EQ pad ("EQ Explorer", feature PlayfulEqualizer) — AIRY TWS PRO, the GAIA v1 headphones and the RACE models

Computed in the app (`p7.r.d`) from a point (x, y), both 0..1. Per-model parameters come from `n9.y.f` → `p7.C2474e`.
All arithmetic is 32-bit float, and conversions to integers truncate toward zero.

1. Band 1 frequency f1 = bassMin + trunc(x × (bassMax − bassMin)). REAL BLUE IN uses a piecewise rule instead:
   x < 0.5 → 100 + trunc(2x × 100); else 200 + trunc((x − 0.5) × 2 × 50).
2. Band 2 frequency f2 = 500 + trunc(x × (midMax − 500)).
3. Band 3 frequency f3 = trebleMin, or for x > 0.5: trebleMin + trunc((trebleMax − trebleMin) × (x − 0.5) / 0.5).
4. Band 1 and band 3 gains:
   - x ≤ 0.5: g1 = 8 × (0.5 − x), g3 = 0;
   - x > 0.5: g1 = 0, g3 = 8 × (x − 0.5).
5. Band 2 gain and Q:
   - y < 0.5: Q2 = 0.25 + 0.45 × y / 0.5, g2 = 8 × (0.5 − y);
   - y ≥ 0.5: Q2 = 0.25 + 0.45 × (1 − (y − 0.5)/0.5), g2 = −8 × (y − 0.5).
6. If the model's "independent" flag h is false: g1 −= g2 × x and g3 −= (1 − x) × g2.
7. Master gain = base − headroom − max(g1, g2, g3). The headroom term applies only when flag i is set:
   - if g1 > 0: max(0, √(g1² + max(g2, 0)²) − 4);
   - else if g3 > 0 and g2 > 0: max(0, √(g3² + g2²) − 4);
   - else if g3 > 0 and flag j is set: −max(0, √(g3² + g2²) − 4);
   - else 0.
8. Bands 1 and 3 have Q 0.25. Some models append fixed extra bands (below).

| Model(s) | base dB | bass Hz | mid max Hz | treble Hz | flags h / i / j | extras |
|---|---|---|---|---|---|---|
| AIRY TWS PRO, AIRY SPORTS, REAL BLUE, REAL BLUE NC, REAL BLUE PRO, SUPREME ON | 0 | 50..185 | 1500 | 3500..7500 | off / off / off | — |
| SUPREME IN | −4 | 50..185 | 1500 | 3500..7500 | off / off / off | band 4: −3 dB, 4000 Hz, Q 0.35; band 5: −2 dB, 9000 Hz, Q 0.41 |
| REAL BLUE IN | 0 | 100..250 (piecewise) | 3000 | 3000..6000 | off / off / off | — |
| AIRY TWS 2 | −3.7 | 50..185 | 1500 | 3500..7500 | on / on / on | — |
| AIRY SPORTS TWS 2 | −1.0 | 50..185 | 1500 | 3500..7500 | on / on / on | — |
| REAL BLUE TWS 3 | −12.2 | 50..185 | 1500 | 4000..5000 | on / on / on | — |
| REAL BLUE TWS 2 | 0 | 50..185 | 1500 | 3500..7500 | off / off / off | — |
| REAL BLUE NC 3 | 0 | 50..185 | 1500 | 3500..7500 | on / on / off | — |

Flags decoded from the constructor masks in `n9.y.f` (`p7.C2474e`: bit 128 clear = h, 256 clear = i, 512 clear = j); masks:
2047 default, 1022 SUPREME IN, 1921 REAL BLUE IN (`p7.d`), 1150 AIRY TWS 2 and AIRY SPORTS TWS 2, 1054 REAL BLUE TWS 3,
2046 REAL BLUE TWS 2, 1663 REAL BLUE NC 3. REAL BLUE PRO 2 has no pad (3-band EQ instead).

Named pad points (`p7.w`):

| Point | x | y |
|---|---|---|
| Neutral | 0.5 | 0.5 |
| Bass boost | 0 | 0.5 |
| Treble boost | 1 | 0.5 |
| Podcast | 0.8 | 0.15625 |
| Techno | 0.15 | 0.875 |
| Pop | 0.55 | 0.1875 |
| Rock | 0.2 | 0.15625 |
| Classic | 0.8 | 0.78125 |

How the bands are written:

- **GAIA v3:** command 42 (section 3).
- **GAIA v1:**
  1. `SET_EQ_CONTROL 01` (custom) if it is not already custom;
  2. Qualcomm `021A` parameter `0101` = master;
  3. `021B` group: band 1 frequency, band 1 gain, band 2 gain, band 2 frequency, band 2 Q, band 3 frequency, band 3 gain,
     then the model's fixed extras (band 1 and 3 Q 0.25, plus SUPREME IN's bands 4 and 5).
- **RACE:** the point is snapped to the model's coefficient grid and the blob is written (section 4).

The app only writes EQ changes while the phone is playing audio (`AudioManager.isMusicActive`, `p7.r`).

## 6. How PairFree implements Teufel

- **Sessions:** `TeufelGaia3Talk`, `TeufelGaia1Talk` and `TeufelRaceTalk` behind `TeufelTalk` (`android/protocol/src/main/kotlin/.../protocol/teufel/`), one per family; `TeufelCodec` builds and parses frames and `TeufelPad` ports the EQ pad and builds the EQ writes. Every sent frame goes through a closed `allowed` whitelist; firmware-update ids, raw NV keys and unknown ids are absent from it.
- **GAIA v1 and GAIA v3:** PairFree builds flags `01` frames with the XOR checksum over every byte and accepts only complete checksummed frames whose (vendor, command) and payload pass the whitelist. Timing follows the app: 10 s reply timeout, 50 ms gap; GAIA v1 battery reads wait 500 ms. GAIA v1 EQ writes send `SET_EQ_CONTROL 01`, master `021A 0101` and the `021B` group; GAIA v3 sends command 42 with payload group byte `03`. GAIA v1 battery reads parse millivolts through the per-model tables except REAL BLUE PRO (percent); readings at or below 3000 mV show 100 % as in the app. Events are registered as the app does (`000A:4001` for battery 8A and charger 09; Teufel vendor events for the rest) and notifications/acks update state. Charging and the product colour ID (where the model reads one) show as read-only Device rows once their first reply arrives.
- **RACE:** 5 s reply timeout, no gap. Battery, firmware and auto-off are read locally and, on TWS models, relayed to the peer with `0D01` (`[05][peer id][inner frame]`) after `0D00` names the peer. The EQ pad write runs the app's sequence: custom group `0900 00 00 <group>`, AIRY SPORTS TWS 2's `0E10` init, `0E03` real-time coefficient blob, `0A03` reclaim + `0A01` `F27C` (or `E42C` on REAL BLUE NC 3) blob, `EF00` bands, `09FD` save status, `F234` subset, every NV step relayed to the peer first on TWS. PairFree leaves the `0A00 EF00` read-back unsent (its reply is accepted and parsed only if one arrives). RACE responses are matched by canonical id as the builder writes them little-endian (`05 type len(u16 LE = payload+2) id(u16 LE) payload`).
- **RACE EQ coefficients:** the app ships precomputed blobs in `*_peq_coefficients.json`; PairFree generates the same 420-byte two-block blob with `AirohaPeq` (44.1 kHz then 48 kHz, `Library.SERIALIZE`) from the model's 7 fixed tuning bands, 3 pad bands and master gain (REAL BLUE TWS 2's asset was generated 4 dB lower, as in the app). Checked locally against the app's five assets across 615 sampled 0.1-step grid points: 298 blobs are byte-identical and the remainder have the same filter response within 0.075 dB (the same biquad stages in a different cascade order with last-bit rounding; the master differs by one LSB at 3 points). The vendor assets are not in the repository.
- **Inferred or unconfirmed details:** P2's three EQ sliders write bands 0, 1, 2 as gain × 10 (`EE25`/`EE24`); PairFree centres them at 100 Hz, 1 kHz and 10 kHz because the app gives no centre frequencies (`teufel-physical-confirmation`). P2 touch rows come from the handler tables and shared labels because 1.20 has no P2 screen branch (`teufel-p2-touch-options`). AIRY TWS PRO firmware is shown as payload bytes 7, 8 and 9 (`p[7].p[8].p[9]`) once at least 10 bytes arrive; the app's exact formatting is unrecorded (OPEN item 7). GAIA v1 firmware uses bytes 13..16 when at least 17 bytes arrive (REAL BLUE PRO as major.minor.patch, other models as the u16 at 13 and the u16 at 15) and otherwise the u16 at bytes 7..8 (OPEN items 7-11). RACE auto-off reads `EE01` at payload bytes 0-1 little-endian for TWS earbuds and bytes 1-2 for headphones/NC3/P2 (the app's two parsers, OPEN item 17); colour reads `EE1F` byte 0 (OPEN item 18).
- **Not built (checked:):** the ten speakers are recorded and held as future work (owner, 2026-10-30; `teufel-speakers-held`); Mimi preset installation and the Mimi hearing test need Mimi's authenticated SDK and servers (`teufel-mimi-profiles`), so PairFree builds only the Mimi Profile on/off and intensity rows; firmware-update traffic is never sent (`teufel-firmware-update`). None of Teufel's command tables has a factory-reset, reboot or power-off command (checked: OPEN.md section 2 and commands.json).
- **Verification:** `TeufelTest` covers every wire vector in `vectors.json`, the pad curves, opening frames and allowed lists for every built model, state parsing and row changes, the RACE relay and EQ write sequence, and rejection of never-send frames. `ConversationTest` runs every built model's session through the shared clock. No product was tried on hardware; OPEN.md has the recording checklist.
