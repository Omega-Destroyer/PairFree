# OPEN items — Walkers Link research

Everything unfinished is listed here as `blocked: <reason>; checked: <what was opened and what it showed>`;
items resolved during research or review say RESOLVED with their evidence instead. Scope notes that are not
blockers follow the list, then "Never send", differences from other projects, and what a device recording
would settle.

## Open questions

1. AB sleep 6-hour readback — RESOLVED during research by source re-verification plus the 2026-12-09 device capture: the parser (ABSleepMode Companion.fromData) reads only the first response byte masked to unsigned and compares it against {65535, 120, 240, 360}, so SIX_HOURS (360) can never match and always falls back to Off; the capture shows the truncated set byte FF 80 02 01 68 on the wire and a get reply in [result][little-endian 16-bit] format — that captured reply is for the 4Hrs setting; no read-back after a 6Hrs set was observed, but the parser defect makes the Off fallback deterministic. No recording is needed — maintainers should implement the parser as the device intends (read the full little-endian value) rather than copying the app.
2. AWHA noise-cancelling wire values — blocked: needs a recording or device test to confirm the on-wire meaning of ON = 0xDC (held as signed −36) and OFF = 0x1C (28); checked: NoiseCancelling.java enum, EnvironmentMode.getByteArray assembly ([modeIndex, ncWire, focusWire, 0]) and the AWHAService HA-table get/set parsers. Values are reported exactly as the app holds them.
3. AWHA frame variant in use — blocked: cannot be determined statically which SPP service UUID and frame form the Disrupter firmware answers; checked: DevObjSPP.java where a runtime flag selects between service 00001101-0000-1000-8000-00805f9b34fb (short frames) and 000007E3-0000-1000-8000-00805f9b34fb ('P'-framed), both senders, and the two response matchers.
4. AWHA response header layout — blocked: needs a recording to confirm indices 12 (ack status) and 13 (return code, HA-group commands only) on the wire; checked: DevObjOTA.send_HA_command response match offsets {0, 1, 2, 11} = 'P', 'I', subtype echo, opcode echo, DevObjHAParser framing (frame total = byte[2] + 3, resync first-byte set) and the AWHAService consumption sites for data indices 3–5.
5. AWHA equalizer screen wording — blocked: needs a screenshot or recording of the Equalizer screen for band captions and gain units; checked: the string table for Hz and equalizer entries (found "Equalizer", help texts and "Active Preset" but no per-band captions), SoundEQGain.java fields f32..f16k plus global, and the AWHAViewModel EQ methods around lines 797–849; no equalizer screen composable was located.
6. AWHA ambient-mode reply semantics — blocked: needs a recording to see what the device returns for the opcode-11 get beyond the data[4] == 0 check; checked: AWHAService GET/SET_AMBIENT_MODE handlers, AmbientMode enum values (Max Protection = 19, Life Style = 18) and the set payload [v, 3, v, 3].
7. AWHA volume slider bounds — blocked: needs a recording or deeper UI trace to confirm the slider's own min/max against the max-volume state of 15; checked: AWHAViewModel.java (no clamp constants found), FeatureLayoutKt and the DeviceViewModel ambient-volume int state; controls.json marks this control inferred.
8. GAIA per-device transport selection — blocked: cannot be determined which models use classic RFCOMM versus BLE GATT at runtime; checked: GaiaCenter/GaiaViewModel service selection, GAIABREDRService.getTransport() = 1 and GAIAGATTBLEService.getTransport() = 0, and no per-model rule was found — routing.json lists both transports for the six GAIA models.
9. WT disabled-channel wire representation — blocked: needs a recording to confirm what sub/priority channel bytes the device sends when a channel is disabled; checked: WTSubChannel/WTPriorityChannel getters (report 0 when disabled), setters storing the raw value, and WalkieTalkieViewModel usage.
10. GAIA ambient-mute polarity — blocked: no screen caller exists, so the on-wire meaning of command 522 {0}/{1} cannot be confirmed from UI behaviour; checked: MainGaiaManager.setAmbientMute sends the flag verbatim (PAYLOAD_0 = {0}, PAYLOAD_1 = {1}) and a search for callers across all decompiled UI code found none.
11. AB volume-sync and ambient-enabled screens — blocked: this build offers no screen control or string for either; checked: ABViewModel senders around lines 454, 505 and 616 and full string-table searches for sync-related entries.
12. AWHA focus-selector title — RESOLVED during review: the app does hold a section-title string, string/listening_focus = "Listening Focus" (with description "Customize how you hear sounds to suit your environment"); controls.json now uses that label. Checked: strings-base-clean.txt lines 7284–7285 and the FRONT_FOCUS/SOUND_360 option captions.
13. AB battery/charging push first byte — blocked: needs an owner observation (put one bud in the case, take it out, watch for the push) to say what `FF 20 03 03 <b1> <b2> <b3>`'s b1 is (result byte or charging flag) and what triggers the push; checked: the single occurrence in the 2026-12-10 capture (@255.33 s, `00 64 64`), the get-reply layout FF 40 03 04 [result][left][right][case] from both captures, and ABDataPacket's id table (id 3 = battery). b2/b3 match the left/right percent layout.
14. AB sleep stored value after a truncated 6Hrs set — blocked: needs an owner observation or a device-side read to explain `FF 40 02 03 00 68 0C` (little-endian 3176, not any app enum value); checked: the 2026-12-10 connect-time get reply, the 2026-12-09 session's truncated set byte FF 80 02 01 68 (low byte matches), and ABSleepMode's parser which reads only the first byte. The app displays Off for any such value; what the device actually stored is unknown.
15. AB ambient-volume-by-touch — blocked: the tutorial says single tap raises and double tap lowers ambient volume on the right bud, but neither capture ever showed an FF 20 06 push or any AB frame for taps (taps produced AVRCP media commands only, even after streaming suspended); checked: both HCI captures in full, the suppressor_ambient_volume tutorial text, and ABViewModel's volume senders. Either the firmware does not implement the documented gesture, implements it without reporting, or reports it under a condition neither capture met — an owner test (tap while no media is connected, watch the app slider) would settle it.

## Scope notes (not blockers)

- The Shotsync wristband, its Point Strike game (a shooting trainer under ui/games/pointStrike — not an audio
  feature) and the four Bullseye WiFi device names are listed in models.json and routing.json as kind `other`
  but were not analysed: they are out of scope for audio protocol research. Checked: their device-table
  entries, manager/wifi/bullseye presence and the game package.
- The GAIA library defines a larger Qualcomm command table than the app exercises; only the commands with a
  sender or parser in the app are documented here. Checked: manager/gaia/* and the GAIA packet/command tables.

## Never send

None of the following was sent during this research, and none should ever be sent from scripts:

- ab.restore_default — AB command id 5 (factory-reset identifier; no call site found).
- gaia.vm_upgrade_connect / gaia.vm_upgrade_control / gaia.vm_upgrade_disconnect — GAIA commands 1600/1602/1601, plus the upgrade probe the app runs at connect.
- muff.firmware_update — Muff function byte 0xC7 and any firmware-transfer flow built on it.
- The AB firmware-update service ff12-0000-1000-8000-00805f9b34fb and the config service 436f756e-7472-796d-6174-68001e7c0000 (the app's connectForFOTA path).
- AWHA firmware-manager update flows. The version read (Device group opcode 13) is safe; anything that writes DSP/OTA-group traffic during an update session is not.
- As a rule: no factory reset, reboot, power-off or erase traffic from any family.

## Differences from other projects

No open-source projects were consulted: the app was fully readable (jadx decompiles plus resource/string
tables) and every fact in this package comes from it. Where an earlier research pass disagreed with a source
re-verification, the source won — specifically, a GAIA BREDR worked example that carried length byte 04 for
the empty-payload battery get was corrected to 00 after reading buildBytes (the length field holds the
payload length only).

## What a recording would settle

For the contributor's Suppressor (AB protocol): the 2026-12-09 capture settled item 1 (sleep bug), the volume
clamping and all four listening-mode wire values; the 2026-12-10 gesture capture settled the touch questions —
holds push listening-mode changes (recorded) and taps are AVRCP media control (recorded). What remains open is
items 13–15: an owner observation of the battery/charging push (one bud in and out of the case), what the
device stored after a 6Hrs set, and whether ambient-volume-by-touch exists at all (tap with no media connected
and watch the app's Volume slider). If a Disrupter is ever available: open the Equalizer screen (item 5),
toggle Noise Cancelling (item 2) and switch ambient mode (items 3, 4, 6) while recording.
