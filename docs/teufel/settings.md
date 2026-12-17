# Teufel Go 1.20: settings by screen

Each setting lists its app label (string resource), the commands that read and write it in each protocol family, the values,
and the models that have it. Families:

- **G3** = GAIA v3, vendor `2CC2` feature `20`; ids are the command id in decimal / hex.
- **G1** = GAIA v1; vendor `2CC2` unless marked `000A`; ids hex.
- **R** = RACE; RACE ids.
- **SPK** = the ACTIONS speakers, same command ids as G1.

Frames and timing: PROTOCOL.md. Full per-command detail: commands.json.

Model short names:

| Group | Models |
|---|---|
| G3 | ATP AIRY TWS PRO |
| G1 | AS AIRY SPORTS, RB REAL BLUE, RBI REAL BLUE IN, NC REAL BLUE NC, RBP REAL BLUE PRO, SI SUPREME IN, SO SUPREME ON, RA2 ROCKSTER AIR 2 |
| R | AT2 AIRY TWS 2, AS2 AIRY SPORTS TWS 2, T2 REAL BLUE TWS 2, T3 REAL BLUE TWS 3, NC3 REAL BLUE NC 3, P2 REAL BLUE PRO 2 |
| SPK | Mo MOTIV GO 2, My MYND, R2 ROCKSTER 2, C2 ROCKSTER CROSS 2 (+ F x T), Ed ROCKSTER EDGE, G2 ROCKSTER GO 2, Ne ROCKSTER NEO (+ F x T) |

## Dashboard

| Setting (label) | Read | Write | Values | Models |
|---|---|---|---|---|
| Battery (earbuds) | G3 60 (`[left][right]`, `FF` unknown; also unsolicited notification 60); R `0CD6 00` local + relayed to the peer (byte 2 = level), notification `EE8B` | — | percent | ATP; AT2 AS2 T2 T3 |
| Which earbuds are connected | G3 60 (a value of `FF` = that earbud is not connected); R `0D00` (peer present) else NV `F2B5` | — | — | ATP; AT2 AS2 T2 T3 |
| Battery (single) | G1 `000A:0302` (u16; RBP percent, others millivolts mapped by per-model tables in commands.json); events `8A` (registered with `000A:4001 8A`). R `0CD6 00`, `EE8A`. SPK `0302` (u16 BE), event `8A` | — | percent | G1 headphones, NC3, P2, all SPK |
| Charging (dashboard_charging) | G3 notification basic/0; G1 event `09` (registered `000A:4001 09`); R `EE29`, `EE99`; SPK `0857`, event `09` | — | 1 = charging / charger connected | all with Battery |
| Noise Control (dashboard_noise_control, noise_control_mode_off / _anc / _transparency / _conversation) | G3 21; G1 `0816`; R `EE17` (T2: `0901 05 00`), notifications `EE17`/`EE81` | G3 22 `[mode]`; G1 `0817`; R `EE18 [mode]` (T2: `0E06`) | 0 off, 1 noise cancelling, 2 transparency, 3 conversation (NC3 only). T2 reads Airoha filter ids 0/1/9 | ATP; NC RBP; AT2 AS2 T2 T3 NC3 P2 |
| Adaptive Noise Canceling (noise_control_mode_adaptive_anc_title) | G3 24 (`[01]` = on); R `EE40` | G3 25 `[01/00]`; R `EE41 [01/00]` | on/off | ATP; P2 |
| ANC level Low/Medium/High (noise_control_advanced_anc_*_label) | G1 `0819` | G1 `081A [0/1/2]` | 0 low, 1 mid, 2 high | RBP |
| Volume (speakers) | SPK `0866` (u8), event `85` | SPK `0867 [u8]`, range 0..100 (Mo: none declared) | raw slider value | all SPK; RA2 through the tunnel |
| Mute | SPK `0876`, event `86` | SPK `0877 [0/1]` | 0 not muted, 1 muted | My C2 Ne |
| Input source (dashboard_audio_input_sources_title) | SPK `0880` (u8), event `97` (raw) | SPK `0881 [00][code]` (2 bytes) | Mo My C2 Ed G2: 0 Bluetooth, 1 AUX, 2 USB (Ed's XLR button sends 1) | Mo My C2 Ed G2 |
| Party Link (multi-speaker broadcast) | SPK `0903`, event `92` | SPK `0901` start / `0902` stop | 1 = on | all SPK |
| Party Link Stereo | SPK `0906` (state, or long form with the partner's colour and name), event `8D`; channel `0907` | `0904` start / `0905` stop; `0908 [0 left, 1 right, 2 mono]` (swap = write the opposite of the read) | state 0 off, 1 pairing, 2 connected | Mo R2 C2 Ed G2 Ne; RA2 through the tunnel |
| Dynamore (dashboard_dynamore) | G1/SPK `080E`, event `88`; G3 14 (no model) | `080C` on / `080D` off; G3 12/13 | on/off | RBP, Mo G2 |
| ECO mode (dashboard_eco_mode) | SPK/RA2 `0832`, event `89` | `0830` on / `0831` off | on/off | Mo My G2 (and RA2) |

## Sound (EQ)

| Setting | Read | Write | Values | Models |
|---|---|---|---|---|
| EQ pad "EQ Explorer" (eq_explorer_*) | G3 41 `[A1..A3]` per band; G1 `029A` per parameter (and `0294` EQ control); R `0901 00 00` (group), `0A00 EF00` (band data) | G3 42 (24 bytes); G1 `0214 01` once, then `021A 0101` master and `021B` group; R `0900 00 00 <group>` then the NV write sequence below | pad point → three bands (PROTOCOL.md section 5); named points Neutral, Bass boost, Treble boost, Podcast, Techno, Pop, Rock, Classic | ATP; AS RB RBI NC RBP SI SO; AT2 AS2 T2 T3 NC3 |
| Bass / Mids / Treble sliders and presets (eq_bars_bass / _mids / _treble) | R `EE24 [band]` (byte 2 = gain × 10, signed); SPK `090D [band]`; RA2 through the tunnel | R `EE25 [band][gain×10 s8]`; SPK `090F [band][gain×10 s8]` | bands: 0 bass, 1 treble (2-band) or 0 bass, 1 mids, 2 treble (3-band). Ranges: P2, Mo, My, C2, G2 ±6 dB; Ed, Ne, RA2 ±10 dB. Presets are app-side tables per model (models.json `eq_presets`) | P2; all SPK; RA2 |
| Sound mode tiles (standard / custom / outdoor / eco) | SPK `086E`, event `95` | SPK `086D [mode]` | R2 C2 Ne: 0 standard, 1 user EQ, 2 outdoor, 3 eco. Ed: 0 standard, 1 outdoor. Mo My G2 use eco on/off (`0830`/`0831`) instead | R2 C2 Ed Ne |

RACE EQ write, in order, each step waiting for its reply. On TWS earbuds every NV step is relayed to the other earbud first
(`0D01`), then sent locally.

1. AIRY SPORTS TWS 2 only: `0A01` key `EF10`, 18 bytes: 101, 2, 44100, 10 as int32 LE, then 0 as int16 LE.
2. `0E03`: `00 02 00 00 00` + the model's coefficient blob for the snapped pad point (from app assets; 420 bytes, two
   blocks for rate ids 1 and 2).
3. `0A03` reclaim 424, then `0A01` key `F27C` (`E42C` when the name is exactly "REAL BLUE NC 3"): `02 00 00 00` + blob.
4. `0A03` reclaim 185, then `0A01` key `EF00` with 185 bytes:
   - `01`;
   - master × 100 (int32 LE);
   - 10 bands × 18 bytes: enabled, type `02`, then frequency, gain, bandwidth (frequency/Q) and Q, each × 100 as int32 LE.
   Bands 0–6 are the model's fixed tuning bands (table below); 7–9 are the pad bands.
5. `0A03` reclaim 6, then `09FD 00 7C F2` (`00 2C E4` for "REAL BLUE NC 3").
6. `0A03` reclaim 14, then `0A01` key `F234` with the PEQ subset table:
   - AIRY TWS 2 / AIRY SPORTS TWS 2 (matched by name):
     `03 00 | 02 00 | 00 00 60 F2 | 01 00 7A F2 | 01 00 | 01 00 7B F2 | 01 00 | 00 00 7C F2`;
   - "REAL BLUE NC 3": `02 00 | 01 00 | 00 00 60 F2 | 01 00 | 00 00 2C E4`;
   - others: `02 00 | 01 00 | 00 00 60 F2 | 01 00 | 00 00 7C F2`.

   The reclaim size 14 fits the 2-group form, not the 24-byte 3-group form (app quirk).

Fixed tuning bands stored in `EF00` bands 0–6 (`o8.C2402g`; gain dB, Q, frequency Hz):

| Model | Bands 0–6 |
|---|---|
| REAL BLUE TWS 2 | (−6, 0.35, 250) (−2, 1.4, 1300) (−2, 0.5, 2000) (−9, 1.45, 4600) (+5, 2.5, 7000) (−1, 0.7, 9000) (+10, 2.0, 11600) |
| AIRY TWS 2 | (−1.5, 0.6, 40) (−0.8, 1.0, 80) (−7, 0.65, 185) (0, 1, 1000) (0, 1, 2000) (0, 1, 4000) (0, 1, 8000) |
| AIRY SPORTS TWS 2 | (−2, 2, 3100) (−10, 2, 4500) (−11, 3, 13500) (0, 1, 1000) (0, 1, 2000) (0, 1, 4000) (0, 1, 8000) |
| REAL BLUE NC 3 | (0, 1, 40) (0, 1, 80) (0, 1, 185) (0, 1, 1000) (0, 1, 2000) (0, 1, 4000) (0, 1, 8000) |
| REAL BLUE TWS 3 | (+5, 0.5, 850) (−2.32, 1.8, 1300) (+2.5, 1.8, 2700) (−6.6, 0.87, 4500) (+2.5, 3.5, 6900) (+4, 2.6, 11100) (+13, 0.22, 12000) |

These bands only reach `EF00` (UI and read-back data). What the DSP plays is the asset blob.

Choosing the blob:

- **Snapping:** x' = (band 1 frequency − 50)/135 and y' = (4 − band 2 gain)/8. The app looks for an exact match, then rounds
  both to one decimal. Each grid has 128 points: 0..1 in 0.1 steps plus the named pad points.
- **Asset by Bluetooth name:** "AIRY TWS 2"/"tatws2_ble" → AIRY TWS 2; "AIRY SPORTS TWS 2"/"TASTWS2_BLE" →
  AIRY SPORTS TWS 2; "REAL BLUE TWS 3"/"trbtws3_ble" → REAL BLUE TWS 3; "REAL BLUE NC 3" → REAL BLUE NC 3. Any other name,
  including the "Teufel …" aliases, gets the REAL BLUE TWS 2 grid (app quirk).
- **Read-back:** `0A00 EF00` (length 1000). The master is the int32 LE at payload byte 3, divided by 100. Bands start at
  payload byte 9 in 18-byte steps.

Custom group number written with `0900`: 3 for AT2/AS2, 4 for NC3, 2 for T2/T3. "Teufel default sound" is group 1.

## Device settings

| Setting (label) | Read | Write | Values | Models |
|---|---|---|---|---|
| Auto-Off Timer (device_settings_auto_off_timer) | G3 38 (u16 BE s); G1 `000A:0189 [00]` (reply `[00][s u16]`); R `EE01` (LE; offset differs by model, OPEN.md); SPK `0189` | G3 39 `[s u16 BE]`; G1 `000A:0109 [00][s u16]`; R `EE02 [s u16 LE]`; SPK `0109 [s u16 BE]` | UI list: 300, 600, 900, 1800, 3600, 10800 s, 0 = never ("Never" hidden on T2). App refuses values outside 0..10800 | all but R2 and RA2 |
| Smart pause (device_settings_smart_pause) | G1 `0804`; R `EE05` | G1 `0802` on / `0803` off; R `EE03` / `EE04` | on/off | RBP SO; P2 |
| Smart pause, earbuds (device_settings_smart_pause_tws_subtitle) | G3 81; R `EE1E` | G3 80; R `EE1D` | 0 off, 2 both earbuds (1 "single" exists but the switch never writes it) | ATP; T3 |
| Multipoint Connection (device_settings_multipoint) | G3 72; R `EE0B`; SPK `084E` | G3 70 on / 71 off; R `EE09` / `EE0A`; SPK `084C` / `084D` | on/off | ATP; AT2 AS2 T3 NC3 P2; Mo My Ed G2 Ne |
| System Sounds (device_settings_sound_icon) | G3 37; G1/SPK `082A`; R `EE23` | G3 35 off / 36 on; G1/SPK `0828` off / `0829` on; R `EE20` off / `EE21` on | `01` = on, except RB RBI NC RBP My C2, where the app inverts the read (`01` = off) | ATP; RB RBI NC RBP RA2; NC3 P2; all SPK |
| Voice assistant (device_settings_voice_assistant) | G1 `0807`; R `EE28`; G3 8 (no model) | G1 `0805` on / `0806` off; R `EE26` / `EE27`; G3 6/7 | on/off | AS RBI RBP SI SO; NC3 P2 |
| Auto Play (device_settings_auto_play) | G1 `080B`; G3 11 (no model) | G1 `0809` / `080A`; G3 9/10 | on/off | AS RBI SI |
| Dynamic Bass (dynamic_bass_title) | G1 `0848`; R `EE42` | G1 `0846` / `0847`; R `EE43 [01/00]` | on/off | RBP; P2 |
| ANC Button (device_settings_anc_button_title) | G1 `081C`; G3 27 (no model) | G1 `081B [transparency mask][ANC mask]`; G3 26 | bit n = level n+1; at least one bit | RBP |
| Touch Controls on/off per side (touch_controls_left_touch / _right_touch, device_settings_toggle_touch_controls_title) | G3 30 `[side]`; G1 `0821 [side]`; R `EE12 [side]` | G3 28 / 29; G1 `081F` / `0820`; R `EE10` / `EE11` | side 0 left, 1 right; AS2 uses 2 = both. P2 has the RACE handler (`p261v7.C1938c` maps its touch feature to `A7.L(g(),0)`) but v1.20 has no P2 touch screen branch in `R7.K0` (OPEN.md item 38) | ATP; RBP; AS2 T3; P2 handler only |
| Volume Slider (device_settings_touch_slider_title) | G3 30 `[02]` | G3 28 `[02]` / 29 `[02]` | on/off; the app asks for both earbuds connected | ATP |
| Touch Controls actions (device_settings_touch_controls_title) | G3 32 `[side][gesture]`; G1 `0823`; R `EE14` | G3 31 `[side][gesture][action]`; G1 `0822`; R `EE13` | see the table below; full per-slot tables per feature version are in controls.json (`g3_touch_media`, `g1_touch_media`, `r_t3_touch_media`, `r_p2_touch_media`) | ATP; RBP; T3; P2 handler only |
| Touch Controls, Calls (touch_controls_calls) | G1 `0825`; R `EE16` | G1 `0824`; R `EE15` | 0 none, 1 accept/end, 2 reject. `EE15` is sent only for P2; the T3 handler rejects call options and ATP/AS2/AT2/T2 have no call touch feature. P2 has no touch screen branch in v1.20 (OPEN.md item 38) | RBP; P2 handler only (ATP and T3: "doesn't support any Call option") |
| LED Brightness (device_settings_led_brightness_title) | SPK `0840` | SPK `0841 [u8]` | Mo {0, 8, 36, 85}; R2 {2, 6, 24, 100}; C2 {0, 25, 50, 100}; Ne {3, 15, 100}; My Ed G2 0..100 | all SPK |
| Lock User Interface on Product (device_settings_user_panel_locked) | SPK `0854`, event `83` | SPK `0855 [0/1]` | 0 unlocked, 1 locked | R2 Ed |
| Battery-friendly Charging (battery_charging_title) | SPK `0912`, event `98` | `0910` on / `0911` off | on/off (caps the charge at 90 %) | My |
| Battery Capacity (battery_capacity_title) | SPK `0913` (two s16 BE: current, maximum; shown as current×100/maximum %) | — | — | My |
| Firmware Version (device_settings_firmware_version) | G3 82; G1 `000A:0304`; R `1C07` (`00` headphones, `01 FF` earbuds) and MCU `EE4E 01`; SPK `0304` (ASCII), `0856 [00 DSP / 01 MCU]` | — | text | all |
| Product colour (image) | G3 96; R `EE1F`; SPK/RA2 `0900`; speakers also from manufacturer data | — | colour ids (models.json) | all with GetColor |

Touch-control values (the app's displayed labels; the full slot lists in payload order and per-feature-version tables are in
controls.json):

| Family / model | Sides and gesture slots (wire values) | Action values (wire byte -> app label) |
|---|---|---|
| G3 ATP | sides 0 left, 1 right; gestures 0 `Single Tap`, 1 `Double Tap`, 2 `Triple Tap`, 3 `Tap + Hold for 1.5 s` | 0 `None`, 1 `Play/Pause`, 2 `Next Track`, 3 `Previous Track`, 4 `Anc/Transparency/Off Toggle`, 5 `Voice Assistant` |
| G1 RBP | sides 0 left, 1 right; gestures 1 `Single Tap`, 2 `Double Tap`, 3 `Triple Tap` | 0 `None`, 1 `Play / Pause`, 2 `Next Track`, 3 `Previous Track`, 5 `Transparency Mode`, 6 `Dynamore`; enum 4 START_STOP_VOICE_ASSISTANT exists in `A7.i0` and the handler accepts it, but the RBP screen option list does not offer it and no RBP media string names it |
| R T3 | sides 0 left, 1 right; gestures 1 `Single Tap`, 2 `Double Tap`, 3 `Triple Tap` (Volume Up/Down hidden for Triple Tap; middle press 4 rejected by the T3 handler) | 0 `None`, 1 `Play/Pause`, 2 `Next Track`, 3 `Previous Track`, 4 `Voice Assistant On/Off`, 5 `Active Noise Cancelling On/Off`, 6 `Transparency Mode On/Off`, 7 `Volume Up`, 8 `Volume Down` |
| R P2 (handler only in 1.20; no P2 screen branch) | sides 0 left, 1 right; gestures 1 `Single Tap`, 2 `Double Tap` | 0 `None`, 1 `Play/Pause`, 2 `Next Track`, 3 `Previous Track`, 4 `Voice Assistant`, 5 `Transparency Mode`; calls 0 `None`, 1 `Accept / End Call`, 2 `Reject Call` (labels from the shared touch_controls_* resources; see OPEN.md item 38) |

## Speaker-only screens

| Setting | Read | Write | Values | Models |
|---|---|---|---|---|
| Source Mute, "Microphone Input" (source_mute_title) | `0870 [source]`, event `93` | `0871 [source][0/1]` | ROCKSTER 2 source codes 0 BT1, 1 BT2, 2 line 1, 3 line 2, 4 line 3, 5 instrument, 6 mic; the app uses 6 | R2 |
| Voice Clarity (switch on the microphone screen) | `0875`, event `94` | `0873` on / `0874` off | on/off | R2 |
| DMX Light Show / Light Control | `0941` status, `0943` effect, `0945` colour preset, `0947` shuffle | `0942`, `0944`, `0946`, `0948` (1 byte each) | status 0/1; effect 0 "Lively" (light organ), 1 "Mellow"; presets 0–3 light organ, 0x10–0x13 mellow; shuffle 0/1 (every 15 min) | R2 |
| Internal battery attached | `085F`, event `9A` | — | 0 detached, 1 attached | R2 Ne |

## Hearing profile (Mimi)

| Setting | Read | Write | Models |
|---|---|---|---|
| Mimi Profile on/off (device_settings_mimi_title) | G1 `000A:5012`; R `EE34` | G1 `000A:5011`; R `EE35` | RBP; P2 |
| Intensity | G1 `5014` (u16 / 32767); R `EE37` (× 100) | G1 `5013`; R `EE36` | RBP; P2 |
| Profile (preset) | — | G1 `5017` id, then `501B` in two parts (`[01]` + 98 bytes, then `[02]` + the rest); R `EE38` (preset payload + id) | RBP; P2 |
| Hearing test (phone-side engine; earbuds only start/stop) | R `EE4F` (absolute volume supported?), `EE39` (fitting value), notification `EE3A` (pause) | R `EE50` start / `EE51` stop | P2 |

The preset bytes come from Mimi's SDK and servers (OPEN.md). The hearing test itself runs on the phone (native library
`libhte-native-lib.so`, Mimi's Hearing Test Engine); it plays tones and sends nothing to the device.

## Firmware update (never send)

Every product has an update feature: GaiaUpgrade (GAIA v3 upgrade feature 6, or GAIA v1 VM upgrade `0640`–`0643`), Airoha FOTA
(RACE `1Cxx` and others), or Actions OTA (RFCOMM `0000E003-…`, BLE `e49a25f8-…`). PairFree must not use any of them
(OPEN.md "Never send").
