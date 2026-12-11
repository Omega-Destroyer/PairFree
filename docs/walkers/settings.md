# Settings by app screen — Walkers Link

Labels are quoted exactly as the app's string resources hold them. Read/write ids refer to commands.json;
evidence pointers live with each command and control entry. "Programmatic" means the app sends or parses
the command in code without a dedicated on-screen control.

## Suppressor (AB protocol)

| Setting | Label (app wording) | Read / Write | Values, ranges | Notes |
|---|---|---|---|---|
| Volume | "Volume" | ab.get_volume / ab.set_volume | 0–14, default level 4; max-volume state set to 14 on connect | two wire bytes: left, right; the capture swept levels up to 14 and showed the default 4 |
| Listening mode | "Listening Mode" | ab.get_listening_mode / ab.set_listening_mode | Universal=0, Clear Voice=1, HF Boost=2, Power Boost=3 (two-byte little-endian payload) | the app's enum calls this command AMBIENT_MODE |
| Auto off | "Auto Off" | ab.get_sleep_time / ab.set_sleep_time | wire bytes: Off=0xFF, 2Hrs=0x78, 4Hrs=0xF0, 6Hrs=0x68 | minute values 65535/120/240/360 are byte-cast; all four set bytes observed on the wire; the reply parser can never match 6Hrs — unconditional app bug confirmed in source (OPEN.md item 1) |
| Battery | "Battery" | ab.get_battery | left, right, case percentages 0–255 as sent | info display |
| Firmware version | "Firmware Updates" area | ab.get_firmware_version | major.minor.patch in reply bytes 0–2 | read-only |
| Ambient enabled | programmatic | ab.get_ambient_enabled / ab.set_ambient_enabled | {1} on, {0} off; wire polarity follows the get-parser (1 = on) | read at connect and re-enabled when off — the capture shows this exact sequence; managed in code, not shown on any screen |
| Volume sync | programmatic | ab.get_volume_sync / ab.set_volume_sync | {0} or {1} | senders exist in the view model; not offered on any screen in this build |
| Ear Balance | "Ear Balance" | modifies ab.set_volume bytes (no dedicated command) | per-ear offsets added to the ambient volume: left byte = ambient + left balance, right byte = ambient + right balance | UI states "Balanced" / "Unbalanced" via a toggle button plus a slider sheet; a change of i on one side applies -i to the other (zero-sum), which is why captures show asymmetric volume pairs |

**Touch behaviour (fixed by the device, not configurable from the app).** The app's seven Suppressor tutorial
pages document it verbatim; each page is an info control in controls.json (`ab.touch_*`). In short: ambient
volume single tap up / double tap down on the right bud only (not observed on the wire — OPEN.md item 15);
tap-and-hold 1 s cycles listening mode, which the device reports as `FF 20 08 01 <mode>` pushes (recorded);
single/double/triple taps are play-pause / next / previous via AVRCP on the classic link (recorded; triple tap
not observed); call answer/reject/end by tap (no HFP traffic in captures); case lid opens/closes power;
5 s hold in case enters pairing; the auto-shutoff timer resets on any interaction and its value is only
settable from the app. Factory reset is a device-side gesture (double tap, then 5 s hold) — never reproduce
from software.

## GAIA models (Silencer, Silencer 2, Razor XV, Atacs, Raptor, Restrictor)

| Setting | Label (app wording) | Read / Write | Values, ranges | Notes |
|---|---|---|---|---|
| Volume | "Volume" (string table also holds "Ambient Volume") | gaia.get_left_volume + gaia.get_right_volume / gaia.set_left_volume + gaia.set_right_volume | 0–14; Silencer 2 caps at 7 | wire bytes carry the per-ear balance offset from the app's local database: displayed value + balance = wire |
| Listening mode | "Listening Mode" | gaia.get_listening_mode / gaia.set_listening_mode | Universal=0, Clear Voice=1, HF Boost=2, Power Boost=3 | carried by commands whose constant names mention user EQ — historical |
| Auto off | "Auto Off" | gaia.get_sleep / gaia.set_sleep | 2Hrs=0, 4Hrs=1, 6Hrs=2, Off=3 | constant names mention bass boost — historical |
| Battery | "Battery" | gaia.get_battery | reply millivolts little-endian at payload indices 1–2; percent = round((mV − 3250) / 950) × 100 clamped at 0 | the original Silencer uses the received value directly as a percentage |
| Balance | "Balanced" | app-local database, no wire command | per-ear left/right balance values | applied to volume wire bytes; screen association not fully traced |
| RSSI telemetry | programmatic | gaia.get_rssi | reply payload index 1 | re-polled every 5 seconds by the view model |
| Charger events | programmatic | gaia.register_charger_notification / gaia.cancel_charger_notification / gaia.charger_event_notification | event 9 = charger; push byte index 1 == 1 means connected; app answers with status 0 or 5 | registered around connect |
| TWS routing / volume | no screen in this build | gaia.get_tws_routing, gaia.set_tws_routing, gaia.get_tws_volume, gaia.set_tws_volume | speaker + channel (stereo/left/right/mono) and volume 0–127 | probed at connect as a capability; no screen caller found |
| Equalizer presets | no screen in this build | gaia.get_eq_preset / gaia.set_eq_preset | preset index 0–6 | an equalizer manager exists but is not wired to the GAIA earbud screens |

## Disrupter (AWHA protocol)

| Setting | Label (app wording) | Read / Write | Values, ranges | Notes |
|---|---|---|---|---|
| Ambient volume | "Ambient Volume" | awha.get_volume / awha.set_volume | max-volume state 15; wire byte = displayed value + per-ear balance | when both computed values are ≤ 0 the app sends the mute command first (awha.set_ambient_mute: {1} unmuted, {0} muted) |
| Listening mode | "Listening Mode" | awha.get_sound_mode / awha.set_sound_mode | wire index = focus group × 4 + listening: 0–3 Front with Universal/Clear Voice/HF Boost/Power Boost, 4–7 the same under 360 | the view model combines its two selectors into this one index |
| Listening focus | options captioned "FRONT" and "360"; no title string exists | awha.get_sound_mode / awha.set_sound_mode (combined) | Front contributes +0, 360 contributes +4 to the index; as an HA-table byte: Front=1, 360=0 | icon toggle in the mode sheet |
| Ambient mode | "Mode" (resource ambient_mode) | awha.get_ambient_mode / awha.set_ambient_mode | Max Protection=19, Life Style=18; wire payload [v, 3, v, 3] | help text: "Noise suppression for hearing protection." for Max Protection |
| Noise cancelling | "Noise Cancelling" | awha.get_ha_table / awha.set_ha_table | On = wire byte 0xDC (held as signed −36), Off = 0x1C (28) | odd values reported exactly as the app holds them — OPEN.md; carried in the HA-table write alongside mode and focus |
| Equalizer | "Equalizer" | awha.get_eq_switch + awha.get_eq_bands + awha.get_eq_global / matching set commands | switch {0\|1}; global gain {g, g} signed byte; ten band gains (32, 64, 125, 250, 500, 1k, 2k, 4k, 8k, 16k per field names) sent twice as 20 bytes; custom flag {b} | on-screen band captions and gain units were not located in the string table — OPEN.md |
| Battery | "Battery" | awha.get_battery | left, right, case percentages at data[3], [4], [5] | info display |
| Firmware versions | "Firmware Updates" area | awha.get_firmware_version | left major.minor.patch at data[3..5], right at data[6..8] | the update check requires both battery levels above 30 percent; update flows are never-send (OPEN.md) |

## Muffs (Recon BT, Firemax BT, Razor, Razor v2, XCel)

| Setting | Label (app wording) | Read / Write | Values, ranges | Notes |
|---|---|---|---|---|
| Volume | "Volume" | muff.read + muff.read_max_volume / muff.write | displayed = wire − 1; UI 0–9 by default (wire max 10); after a notify-volume answer the app raises its state to 14 and the UI range becomes 0–14 (wire up to 15) | single-feature write blanks the other slots to 26 |
| Auto off | "Auto Off" | muff.read / muff.write | wire enum: Off=4, 2Hrs=1, 4Hrs=2, 6Hrs=3 | differs from both AB and GAIA mappings |
| Listening mode | "Listening Mode" | muff.read / muff.write | Universal=1, Clear Voice=2, HF Boost=3, Power Boost=4 (app enum values) | parsed through the shared ListeningMode enum |
| Battery | "Battery" | muff.read | percent at frame index 2 | single unit; no case byte |

## Walkie-talkie headsets (Razor WT, Recon WT)

| Setting | Label (app wording) | Read / Write | Values, ranges | Notes |
|---|---|---|---|---|
| Volume | "Volume" | wt.read + wt.read_max_volume / wt.write | displayed = wire + 1 → UI 1–8; wire 0–7; max-volume state set to 8 after the query | |
| Main channel | "Main Channel" | wt.read / wt.write | displayed = wire + 1 → UI 1–22; wire 0–21; setter stores value − 1 | numeric selector; no per-value text in the app |
| Sub channel | "Sub Channel" | wt.read / wt.write | wire 0–99, displayed as-is (no offset) | getter reports 0 when disabled; on-wire disabled representation needs a recording — OPEN.md |
| Priority channel | "Priority Channel" | wt.read / wt.write | wire 0–22, displayed as-is (no offset); screen help mentions channels other than the main one | same disabled-state caveat as sub channel |
| Vox | "Vox" | wt.read / wt.write | Disable=0, Low=1, High=2 | enum declaration order is Low, High, Disable; UI list order not traced |
| Battery | "Battery" | wt.read | percent at frame index 2 | |
| Channel presets | "Active Preset" | app-local only | named presets with UUIDs stored on the phone (DataStore) | no wire traffic |

## Cross-cutting

- Firmware-update and factory-reset flows exist for every family. All such commands are marked never_send in
  commands.json and listed under "Never send" in OPEN.md. None were exercised during this research.
- The app's own command-name strings (for example LED control, bass boost, user EQ on GAIA; voice prompt on
  the ambient-mute command) are historical log labels; the wire behaviour above follows what each sender and
  parser actually does.
