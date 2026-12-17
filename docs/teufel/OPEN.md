# Teufel: what is open, what never to send, and what to record

Every item is in the form `blocked: <reason>; checked: <what was opened and what it showed>`. Nothing here was settled by a
device or a recording. Short model names are those of settings.md.

## 1. Open items

### AIRY TWS PRO (GAIA v3)

1. **Battery and charger notifications.** blocked: needs a recording; checked: `e8.AbstractC1465n3.z1` handles feature `20` id 60 (battery) and Qualcomm basic feature 0 id 0 (charger) as notifications. The app never sends a registration for them; the only register command, basic 7 `[06]` in `e8.I4.F`, is for the firmware-update feature.
Do the earbuds send these unasked?

2. **Frames without a checksum.** blocked: needs a device; checked: `e8.r.P1` always writes flags `01` and the XOR checksum. PairFree's GAIA v3 sender writes no checksum.
Do the earbuds accept frames without a checksum, and does the reply carry one?

3. **RFCOMM service.** blocked: needs an SDP listing; checked: `a8.C0715a` case 1 prefers SPP `1101`, then `2101`, then `00001107-D102-11E1-9B23-00025B00A5A5`.
Which of them do the earbuds list?

4. **ANC level values 24/25.** blocked: the code only uses 0 and 1 on this model; checked: `z7.C4009y0` maps 1 = adaptive on, anything else off; `z7.C3987v` (ANC level 0/1/2 on GAIA v1) is not bound to this model.
What other values mean on the AIRY TWS PRO is unknown.

5. **Touch options per gesture.** blocked: Compose layout not traced to the per-slot lists; checked: `A7.r` maps six actions (0–5) for any side/gesture; `R7.AbstractC0491e4` lists the same six for the screen; `q7.C2637fa` has 2 sides × 4 gestures. Whether every gesture slot offers all six actions is not shown.
The protocol accepts the six values per slot as far as the app is concerned.

6. **Error code.** blocked: app bug or decompiler; checked: `AbstractC1465n3.T1` takes the GAIA v3 error name (`h8.EnumC1790b`) from the command-id field of the ERROR packet, not from the payload.
PairFree should read the error code from the payload; a recording of any refused command would show where it is.

7. **Firmware version layout.** blocked: needs a recording; checked: `e8.I4.t` needs ≥ 10 bytes; `z7.Q0` shows bytes 7.8.9 and keeps bytes 4–5 as "product version". The meaning of byte 6 (msbHi) is not used.
Record command 82 once.

8. **EQ only with audio playing.** blocked: needs a device; checked: `p7.r` writes EQ changes only while `AudioManager.isMusicActive()`.
Do the earbuds accept command 42 while idle?
### GAIA v1 headphones and ROCKSTER AIR 2

9. **Mimi preset contents** (`5017`, `501B`). blocked: needs server data (Mimi SDK fitting / personalization request), not contacted; checked: `Y7.G.o/J` only forward SDK bytes, split at 98. PairFree builds the Mimi Profile on/off and intensity rows only; the preset install and hearing test are tracked as `teufel-mimi-profiles` in data/completeness.json.

10. **GET_MIMI_TECH_LEVEL payload byte 1.** blocked: unknown; checked: `Y7.G.t` reads byte 2 only.

11. **Battery units.** blocked: needs a recording; checked: `z7.M2.e` skips the millivolt table only for REAL BLUE PRO.
Does REAL BLUE PRO's `000A:0302` return percent, and the others millivolts? Readings ≤ 3000 mV show 100 % in the app (quirk).

12. **Names on the "unsupported" list.** blocked: needs a user with those headphones; checked: `v7.C0.H` lists "Teufel REAL BLUE" and "Teufel REAL BLUE NC" as unsupported (`Bc.c` case 8 shows "Product not supported" first). The device picker `q7.C2577aa` and the model list `f29429a` treat them as REAL BLUE and REAL BLUE NC.
Which wins, and are the first-generation models named the same?

13. **ROCKSTER AIR 2 availability.** blocked: release gating; checked: it is missing from `w7.AbstractC3396I.f29429a` (picker and auto-detection), present only in `f29430b`.
v1.20 most likely does not offer it.

14. **MCU-relayed event byte.** blocked: unknown; checked: `AbstractC1465n3.y1` skips payload byte 0 of an MCU-relayed event (`0851` with `4003` at bytes 1–2).

15. **Party Link long-form status and battery capacity.** blocked: field names absent; checked: `b5.AbstractC0901a.B`, `e8.s` case 7, `d8.c`.
Meaning of byte x in PARTY_LINK_TWS_GET_STATUS's long form, and the units of BATTERY_CAPACITY's two fields.

16. **EQ pad rate limit.** blocked: obfuscated flow operator; checked: `p7.m` → `Dc.Y(Dc.z(1000, …))`.
Whether pad moves are debounced or sampled at 1 s is not shown.
### RACE earbuds and headphones

17. **Auto-off read offset.** blocked: two parsers disagree; checked: `q8.Y0.v` (NC3, P2) reads `EE01`'s value at payload bytes 1–2; `q8.Y0.d0` (TWS) reads bytes 0–1 (both LE, both treat `FF` as failure).
Record `EE01` on one earbud model and one headphone model after setting 30 min.

18. **Colour read offset.** blocked: offset 0 versus 1; checked: `q8.Y0.G` reads `EE1F`'s colour at byte 0, while every other `EE` read skips byte 0.
Record `EE1F`.

19. **EQ choices by exact name.** blocked: needs the real names; checked: `q8.Y0.z0/k0` pick the NV keys `E42C` versus `F27C` with a case-sensitive comparison against "REAL BLUE NC 3"; `q8.Y0.c` picks the coefficient asset by name, and "Teufel …" aliases fall back to the REAL BLUE TWS 2 asset.
Which name does each product show?

20. **REAL BLUE NC 3 EQ group.** blocked: number versus subset; checked: `z7.C3862e0.a` writes custom group 4 for NC3, while `q8.Y0.k0` writes a 2-group subset to `F234`.
Record `0901 00 00` before and after an EQ change.

21. **EQ coefficients.** settled locally: checked: PairFree's `AirohaPeq` port (verified against JBL's `libnative-peq-serialize.so`) was fed the 7 tuning bands plus the 3 pad bands and the master gain for 615 sampled grid points across the five `*_peq_coefficients.json` assets (128 grid points each, the 0.1-step points sampled): 298 of 615 blobs are byte-identical to the assets, and at the rest the DSP response differs by at most 0.075 dB (the biquad stages are the same bands in a different cascade order with occasional last-bit rounding; the master differs by one LSB at 3 points). The vendor assets are not committed to the repository; `TeufelPad.raceBlob` generates the two 210-byte blocks with `AirohaPeq` at 44.1 and 48 kHz and `TeufelRaceTalk` writes them in the app's order. A device report is still worth having (item 21's listening test), tracked as `teufel-physical-confirmation`.

22. **`0D00` reply layout.** blocked: needs a recording; checked: `q8.Y0.y` and `r8.C3023b.a` require an even-length payload, so they assume no status byte.

23. **Firmware reply for payload `01 FF`.** blocked: needs a recording; checked: `q8.Y0.D` takes the length at byte 3 and keeps 5 characters.

24. **`EE8B` byte order.** blocked: left/right order inferred; checked: `o8.C2408m` and `q8.Y0.B`.
Record with one earbud in the case.

25. **REAL BLUE TWS 2 `0E06` mode bytes.** blocked: constants only; checked: `q8.Y0.q0/s0/r0`.
Confirm `00 0A 01 01 01`, `00 0A 09 04 01` and `00 0B 01` with a recording.

26. **Ids with no builder.** blocked: no implementation in v1.20; checked: every reference in smali to these enum fields.
LDAC `EE2A`/`EE2B`, Dolby `EE2C`/`EE2E`/`EE2F`, spatializer and head tracking `EE30`–`EE33`, Auracast `EE3B`–`EE3F`, ANC and transparency levels `EE19`–`EE1C`, smart transparency `EE06`–`EE08`, auto-off while ANC `EE45`/`EE46`. Payloads unknown.

27. **REAL BLUE PRO 2 DSP firmware version.** blocked: app quirk; checked: `v7.C3235c.d` routes this model's `DspFirmwareVersion` to the GAIA manager (`z7.F1(a(),1)`), which cannot reach a RACE link.
The DSP version of this model is not read by the app.
### Speakers (ACTIONS)

28. **Advertising.** blocked: needs an LE scan; checked: `e8.K4` case 16, `q7.C2577aa`, `q7.C2861y7`.
Which service or manufacturer data each speaker advertises, which company id (`0x0AD2` or `0x2CC2`), whether the `*_BLE` advertiser shares the classic address, and whether device id bytes 0–1 equal the model numbers in models.json.

29. **RFCOMM service and first traffic.** blocked: needs a recording; checked: `a8.C0715a`, `q7.S4`, `q7.W4`, `q7.C2605d2`.
Which RFCOMM UUID the speakers expose, and the order of the first commands.

30. **MOTIV GO 2 volume range.** blocked: no range in the code; checked: `w7.o` declares `MasterVolume(null)`.
Record `0866` at minimum and maximum volume.

31. **SET_SOURCE width.** blocked: needs a recording; checked: `AbstractC1465n3.p2` writes 2 bytes BE (`[00][code]`, confirmed in fallback output), while `K0` reads 1 byte.
Record a source switch.

32. **ACTIVE_SOURCES event `97`.** blocked: the app keeps it raw; checked: `d8.C1325y`, `z7.L5`.
Record while plugging and unplugging AUX/USB.

33. **Battery reply widths.** blocked: needs a recording; checked: `0302` is parsed as 2 bytes while event `8A` is 1 byte; `0913` is parsed as two s16 but only ≥ 3 bytes are checked (`e8.C1490s` case 7, `q7.M`).
Record `0302` and `0913` on a MYND.

34. **EQ read precision.** blocked: app precision loss; checked: fallback bytecode of `AbstractC1465n3.h0` divides by 10 as integers.
PairFree should decode gain = signed byte / 10 itself. Record `090D` after setting −3.5 dB.

35. **Speaker features declared but not implemented.** blocked: no implementation in v1.20; checked: `v7.C3235c.d` maps SourceVolume, XlrInput, SourceClipping and PartyLinkWired to empty placeholders, and nothing references their ids.
Wired party link `0920`–`0928`, XLR `088A`/`088E`, auto-on `088C`/`088D`/`0890`/`0891`, source volume `0888`/`0889`/`090C`, paired devices `0892`/`0894`, auto-connect `0895`–`0897`, source clipping `0872`, sources `0882`/`0884`. Payloads unknown.

36. **ROCKSTER EDGE XLR button.** blocked: possible app bug; checked: `n7.q.C` maps the XLR source button to code 1, the same as AUX.
Ask an Edge owner whether the XLR chip works in the app.

37. **Unused feature flags.** blocked: no reader found; checked: the boolean fields of `v7.C3237d`, `C3224P`, `C3223O`, `C3246l` and `i0` outside `v7`.
Meaning of `UserPanelLocked.lockUserInterfaceNeeded` and the ActionsUpgrade flags in the UI.

38. **REAL BLUE PRO 2 touch-control screen.** blocked: v1.20 has no P2 touch-control screen branch, so the P2 labels and gesture restrictions are not confirmed by a P2 screen; checked: R7.K0 branches only W (RBP -> R7/r4), X (T3 -> R7/z4), C1946i (ATP -> R7/S3) and C1953p (AS2 basic toggle); p261v7.C1938c lines 420-421 map feature V (RealBluePro2TouchControls) to A7.L(g(),0) and the handler/enums A7.a0/A7.W/A7.U/A7.Y exist. controls.json r_p2_touch_media and r_p2_touch_calls record the enum tables and the shared touch_controls_* labels; PairFree builds the P2 touch rows from those tables and tracks the missing P2 screen as `teufel-p2-touch-options` in data/completeness.json. A P2 screen in another app version or a recording of the P2 touch settings is still needed to confirm the displayed option list.

Settled during the review: a GAIA frame with a wrong checksum is dropped (jadx fallback output of `e8.a` (`e8.C1383a`) shows the mismatch branch jumping to the error path; the normal decompilation suggested otherwise). Also settled while finishing the package: the RACE builder writes the two id bytes big-endian from the enum constant, which is the byte-swapped canonical id, so canonical ids reach the wire little-endian (canonical EE18 -> `18 EE`, canonical 0CD6 -> `D6 0C`); `race:0D01` is the ordinary TWS relay wrapper (`[05][peer id][inner frame]`), not a never-send command; and `race:EE15` (call touch action) is sent only for REAL BLUE PRO 2 (the T3 handler rejects call options).

## 2. Never send

| What | Ids | Why |
|---|---|---|
| GAIA v3 firmware update | Qualcomm vendor `001D` feature 6 (upgrade) commands 0, 1, 2; basic feature commands 7/8 with `[06]` | firmware update (`e8.I4.a/h/K/F/U`) |
| GAIA v1 firmware update | `000A:0640`–`0643` (VM_UPGRADE_*); `000A:4001`/`4002` with event `12` (GAIA VMU packet) | firmware update (`b6.C0909g`) |
| Airoha FOTA | RACE `1C00`–`1CFF` except the `1C07` version read; `0402`, `0404`, `0430`, `0431`, `0433`, `0E01`, `0E02` and their `0D01` relays | firmware update and flash operations of the bundled Airoha FOTA library (`q8.e1`, `q8.d1`, `G2.*`, `H2.*`) |
| Raw NV writes | RACE `0A01` to any key other than `EF00`, `EF10`, `F234`, `F27C`, `E42C` with the layouts in settings.md; `0A03` and `09FD` outside that sequence | arbitrary flash writes |
| Actions OTA | RFCOMM `0000E003-0000-1000-8000-00805F9B34FB`; BLE service `e49a25f8-f69a-11e8-8eb2-f2801f1b9fd1` (write `e49a25e0-…`, notify `e49a28e1-…`) | firmware update (`y8.*`) |
| Remove paired device | `2CC2:0894` | deletes pairings; no builder, layout unknown |
| Paired-device list | `2CC2:0892` | no builder; the reply would hold phone addresses (personal data) |
| MCU tunnel with anything else | `2CC2:0851` with an inner command not used by ROCKSTER AIR 2 (inner `0302`, `0856`, `0857`, `085F`, `0860`, `0866`, `0867`, `0900`, `0828`–`082A`, `0830`–`0832`, `090D`, `090F`, `0904`–`0908`, `4001`, `4002`) | arbitrary MCU commands |
| Every id with no builder | listed in items 26 and 35, plus `0812`–`0814`, `0818`, `029B`, `0220`, `02A0`, `5010`, `5018`, `501C`, `2C10`/`2C11` on RACE, and the wired party-link ids `0920`–`0928` | layout unknown; do not guess |
| Mimi preset with anything but a real preset | `000A:5017`/`501B`, RACE `EE38` | content comes from Mimi's server |
| Panel lock | `2CC2:0855 [01]` | can be sent (the app does), but locks the speaker's buttons; PairFree should only send it on a deliberate user action |

In commands.json 96 rows carry `never_send: true`; the ordinary TWS relay `0D01` is not one of them (only the Airoha FOTA relays are).

None of Teufel's command tables (`f8.c`, `f8.e`, `f8.h`, `r8.EnumC3028g`, Teufel feature `20`) has a factory-reset, reboot or
power-off command. The bundled Airoha SDK classes are not used for any such command in Teufel's code paths.

## 3. Differences from other projects

No other open-source project was consulted: the app gave everything that could be read statically. The comparison is with what
PairFree already documents.

- **GAIA v1 / v2** (docs/sennheiser/PROTOCOL.md 3, 4.9):
  - Teufel always sends flags `01` with an XOR checksum over every byte including `FF`, where PairFree sends flags 0.
  - Vendors `2CC2` and `000A`.
  - RFCOMM service SPP / `2101` / `1107-D102`, not a vendor UUID.
  - Timing: 10 s ack timeout (500 ms for battery reads) and a 50 ms gap, versus PairFree's 3 s / 50 ms.
- **GAIA v3:**
  - Teufel feature `20` on vendor `2CC2`.
  - Same command-word layout; responses carry no status byte.
  - Teufel sends the checksum.
  - The app reads the error name from the command field (item 6).
- **Airoha RACE** (docs/jbl/PROTOCOL.md section 10):
  - Same frame. Teufel's app never reads the chip name (NV `1002`), never checks a status byte, and waits 5 s with no gap.
  - REAL BLUE TWS 2's `0E06` payloads use the shape PairFree lists for the AB1562 (`00 0A filter mode 01` / `00 0B 01`) with
    mode `01` for ANC and `04` for transparency.
  - The EQ write uses the PEQ NV keys and step order PairFree documents (section 11.2), but with precomputed coefficients from
    app assets, not the native PEQ library. This app has no native PEQ library: its native code is Mimi's hearing-test engine,
    Oboe and libc++.

## 4. What to record (phone HCI snoop log of the Teufel app 1.20 with the product)

- **AIRY TWS PRO:**
  1. Connect.
  2. Open the dashboard.
  3. Switch noise control Off → Noise Cancelling → Transparency, and adaptive ANC on/off.
  4. Change auto-off.
  5. Toggle multipoint, smart pause, system sounds and the volume slider.
  6. Change one touch action on each side.
  7. Move the EQ pad to Neutral and Bass boost, with music playing.
  8. Put one earbud in the case and take it out, and plug the case into a charger.

  This settles items 1, 2, 4, 7 and 8, and checks section 3 of PROTOCOL.md byte for byte. Also record the SDP record (item 3).
- **GAIA v1 headphones:**
  - REAL BLUE PRO: one dashboard open (`000A:0302` value versus the shown percent); the ANC Button screen with Low + Mid +
    Transparency (expect `2CC2:081B 01 03`).
  - Any model: confirm the battery and charger registrations are acked and that events `8A`/`09` follow.
  - Move the EQ pad to Bass boost and compare `021A`/`021B` with PROTOCOL.md section 5.
- **RACE models:**
  - For each model: connect, dashboard, settings page, noise mode, auto-off (items 17, 18), multipoint, touch (T3, P2), on-ear
    detection, and two EQ pad positions.
  - On an earbud model, repeat with one earbud in the case (items 22–24).
  - On NC3, `0901 00 00` before and after an EQ change (item 20).
  - On T2, a noise-mode change (item 25).
- **Speakers:**
  - An LE scan of each speaker, with advertising and scan response (item 28).
  - Connect and dashboard (item 29).
  - Volume at minimum and maximum on MOTIV GO 2 (item 30).
  - A source switch (item 31), plugging and unplugging AUX/USB (item 32).
  - `0302` and `0913` on MYND (item 33).
  - EQ set to −3.5 dB then read back (item 34).
