# Bang & Olufsen Play protocol

## Transport

Bluetooth LE GATT service `0xFE89` (`0000fe89-0000-1000-8000-00805f9b34fb`) with independent characteristics.
PairFree opens it through `PropertyGattChannel` with the aliases in `data/bang_olufsen/commands.json`.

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
