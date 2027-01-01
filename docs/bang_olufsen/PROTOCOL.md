# Bang & Olufsen Play protocol

## Transport

Bluetooth LE GATT service `0xFE89` (`0000fe89-0000-1000-8000-00805f9b34fb`) with independent characteristics.
PairFree opens it through `PropertyGattChannel` with the aliases in `data/bang_olufsen/commands.json`.

PairFree's model table contains the 30 Play-stack models from the app (only Beoplay EX is hardware-tested).
`BangOlufsenCapabilities` gates the rows and writes per model: ANC presets vs simple ANC/Transparency,
Adaptive ANC, ToneTouch V2, left/right vs standard `0x180F` battery, extended battery, wind noise,
automatic standby and gesture capability. Both ToneTouch V1 (24-byte) and V2 (6-byte) are supported; the model capability chooses the frame size.

## Characteristics

| Alias | UUID | Use |
|---|---|---|
| `audio_control` | `4446cf5f-12f2-4c1e-afe1-b15797535ba8` | Audio source, playback, ANC/transparency preset and adaptive ANC |
| `battery` | `2b6dbfdc-e5cd-4e52-868d-6ed971d771ec` | Right percentage then left percentage |
| `battery_extended` | `49f11702-7daa-44a0-9561-e20004715368` | Remaining time, charging state and health |
| `volume` | `44fa50b2-d0a3-472e-a939-d80cf17638bb` | Volume step 0 to 127 |
| `tone_touch` | `95c09f26-95a4-4597-a798-b8e408f5ca66` | ToneTouch coefficients (V2: six bytes) |
| `power` | `7dd2f744-16c4-4c58-88a4-0fafecc78343` | Power state |
| `anc_presets` | `59d8c3dd-0bce-4183-902a-5fe4eff53e6f` | Six preset bytes |
| `action_notify` | `4a75c20f-13bd-44a1-b39d-a70f86f607a2` | Pairing/action state |
| `true_wireless` | `d5b5e4c2-d2a7-4eec-a2d0-6225033a4caf` | TrueWireless status and commands |

## AudioControlAndStatus

Five bytes on Beoplay EX:

- byte 0: audio source (`3` = Bluetooth)
- byte 1: playback status (`0` Playing, `1` Pause, `2` Stop)
- byte 2: ANC/transparency level (`0` off, `1` ANC, `2..7` transparency levels)
- byte 3: proximity sensor enabled
- byte 4: bit 7 adaptive ANC, bit 6 in call, bits 5..3 current default preset, bits 2..0 current in-call preset

Beoplay EX uses preset indexes: `0` ANC (-100), `1` transparency (+100), `2` neutral (0).
Write `SelectPreset` as `[0x10, preset]`; write adaptive ANC as `[0x0F, 0x00]` (on) or `[0x0E, 0x00]` (off).

Hardware checks on Beoplay EX confirmed the read layout, `SelectPreset` writes for 0/1/2 with audible
ANC/transparency changes, and `AdaptiveAncOn/Off` writes changing byte 4 bit 7 to 1/0. The baseline was restored.
No reset, firmware, pairing erase or similar command is ever sent.


## Additional Play controls implemented

- `AudioControlAndStatus` mode selection uses `SelectPreset` for models with `SupportsAncPresets`;
  models without presets use the app's `Anc_On`/`Anc_Off` and `Transparency_Level_0`/`_5`
  fallback sequence.
- **Volume**: one byte 0..127, read/write.
- **ToneTouch V1/V2**: V2 uses six bytes X/Y/Z (big-endian signed 16-bit writes); V1 uses the
  24-byte gain/filter frame with fractional-bit fields; both are shown as three labelled sliders
  (Beosonic X/Y/Z).
- **Wind noise** and **automatic standby** use the four-byte `HeadphoneFunctionConfiguration`/GVA value:
  byte 0 voice assistant status, byte 1 OTA status, byte 2 automatic standby (0 off, 1 automatic,
  2 always on), byte 3 wind-noise reduction. PairFree reads/writes wind noise and automatic standby
  while preserving the other bytes.
- **ANC presets characteristic** (`AncPresetsGuid`): six stored bytes; the app code read exposes
  reading the list and selecting the active preset through AudioControl, not editing the six values.
  PairFree therefore does not offer raw preset-table editing; the shared Home noise control selects
  the active mode.
- **HardwareUI/gesture customisation** is capability-gated and not enabled on DE10; no gesture UI is
  offered for Beoplay EX.
- Not implemented in this pass: prompts/voice language, pairing/action, TrueWireless/peer pairing,
  power-state writes and OTA/firmware discovery.


## Charging case battery and later fixes

The charging case is a separate BLE device; for Beoplay EX it is `Beoplay EX Case`. Other
`HasCleverCase` Play models (Beoplay EQ/EQI, Beocom/Cisco variants, Beoplay Eleven) carry case names in
the capability table but are untested. with its own Battery Service
(`0x180F`) and Battery Level characteristic (`0x2A19`). PairFree opens a second, short-lived property-GATT
channel to that device when the Beoplay EX connects and copies the case percentage into
`Command.BATTERY_CASE`; on Linux it first looks up the paired/known BlueZ `Beoplay EX Case` device by
name (no active advertisement required), then falls back to an LE scan, and retries every 120 s. The Linux GATT channel waits for BlueZ `ServicesResolved` before reading, since reading the case battery before service discovery returns ATT 0x0e and drops the link; the closed/asleep case must be awake (case open) for the connection to succeed.

Model lookup now uses the unique product type/chip stored when pairing (`LE-Beoplay H4`, for example, maps
to H4 Mk II rather than the first H4 row). LE scan names include the model's own Bluetooth names. Noise modes
and transparency are capability-gated, headphone models use the single-battery/headphones layout, and the
two GVA toggles preserve each other's bytes. ToneTouch V1 for older Play models remains deferred.
