# Technics Audio Connect protocol

Source: Android `com.panasonic.technicsaudioconnect`, Audio Connect 5.0.1 (104), APK SHA-256 `20bc4ceab726768fd8eb806e408fb1ec7c516deb29a97fd3815d8c94f8e671ae`, read with jadx (menus and two byte layouts from the bytecode, `-m fallback`). Its native PEQ libraries were run outside the app to check the equalizer. The research package is in [`data/technics/research/`](../../data/technics/research/FINDINGS.md); the command numbers PairFree uses are [`data/technics/commands.json`](../../data/technics/commands.json) (`RaceIdPana`). No Technics product has been tried with PairFree.

Two independent projects corroborate the framing, the serial service and the outside sound writes for the AZ100: [benk7557/technics-az100-windows-app](https://github.com/benk7557/technics-az100-windows-app/blob/fe4ce85/docs/PROTOCOL.md) (captures) and [TechnicsPods](https://github.com/MartinKayJr/TechincsPods/tree/a378106). Neither is the source of any command here.

## Transport and recognition

The control channel is the Airoha serial service `00000000-0000-0000-0099-aabbccddeeff` (RFCOMM). The app uses Airoha's GATT service `5052494D-2DAB-0341-6972-6F6861424C45` (write `43484152-2DAB-3241-...`, notify `43484152-2DAB-3141-...`) when Android has the earbuds connected on LE Audio and the model is of the third generation or later. PairFree opens GATT for an LE-only bond or a live LE Audio connection, else the serial port first with GATT behind it, and, where scanning is allowed, the `LE-` name of the product. Writes over GATT are split into values of the negotiated size; input is reassembled by the RACE length.

The paired name is matched against the catalogue names (`EAH-AZ100`, with or without `Technics ` and `LE-`). A later product is recognised by the headphone code `EAH-` or the word `Technics` (not the maker's hi-fi: `Technics SC`, `SL`, `SU`, `SA`, `SB`, `CD`, `Ottava`). Command 0 then decides the product; an ID the catalogue lacks gets noise control, ambient style, auto power off, voice assistant, codec, connection mode and whatever its capability bytes add, and nothing that depends on the model.

```text
05 type sizeLE[2] idLE[2] payload...
size = 2 + payload length
5A = request   5B = response   5D = indication
```

Replies start with a status byte (0 is success). PEQ bank replies start with a module ID and then the status; an EQ NV read starts with a length. Keys, the fit test, charging failures, restoring the controls and the broadcast steps acknowledge first and report in an indication.

## Identification and capabilities

After the status, command 0 returns the model ID (u16 LE), a revision and up to three capability bytes:

| Byte | Bit | Meaning |
| --- | --- | --- |
| 1 | 2 | Bluetooth light |
| 1 | 3 | Choice of the modes in the touch cycle |
| 1 | 4 | Touch sensor on or off |
| 1 | 5 | Touch assignments |
| 1 | 6 | Noise control on the call gestures |
| 1 | 7 | Audio delay |
| 2 | 0 | LDAC with multipoint (used in the app's warnings only) |
| 2 | 1 | A headset's call button |
| 2 | 2 | ANC adjustment (also the AZ60M2's wider range) |
| 2 | 3 | Ear tip fit test |
| 2 | 4 | Charging failure record |
| 2 | 5 | More kinds of connected device announcements |
| 2 | 6 | Ringtone and switching behaviour |
| 2 | 7 | LE Audio |
| 3 | 0 | Maximum volume |

Agent side (`0CD4`), batteries by role (`0CD6`), case battery (`0040`), firmware by role (`1C07`, both earbuds) and codec in use (`0012`; 1 SBC, 2 AAC, 3 aptX, 4 aptX LL, 5 aptX HD, 6 LDAC, 32 USB, 33 analog) are read on connect.

## Generations

The app's five classes, `DeviceMmiAiroha` to `DeviceMmiAiroha5`, are routed by the model and share the framing above.

- Airoha RACE / Panasonic MMI gen 1: AZ70W. Classic serial only.
- Airoha RACE / Panasonic MMI gen 2: A800, AZ60, AZ40.
- Airoha RACE / Panasonic MMI gen 3: AZ80, AZ60M2, AZ40M2. Guidance customization, maximum volume, wearing detection (77/78), LE Audio.
- Airoha RACE / Panasonic MMI gen 4: AZ100. Spatial audio, adaptive noise cancelling, three custom slots, charging failures, Auracast.
- Airoha RACE / Panasonic MMI gen 5: A1000. Balance, registered devices, the low battery announcement, pairing with another device; no touch menus.

## Settings

Numbers are decimal (`RaceIdPana`). The "Models" column is the app's own test, then the capability byte where one is read.

| Control | Read / write | Values | Models |
| --- | --- | --- | --- |
| Noise control | 10 / 11, commit 48 | mode 0 off, 1 cancelling, 2 ambient, then both levels 1 to 100 | All. No cancelling on the AZ40; no level on the AZ40M2; no ambient level on the AZ40 and AZ40M2 |
| Modes in the touch cycle | 21 / 22 | bit 1 off, 2 cancelling, 4 ambient; two at least | Byte 1 bit 3, not the AZ40 |
| Ambient style | 33 / 34 | 0 transparent, 1 attention, twice in the write | From gen 2 |
| Adaptive noise cancelling | 103 / 104 | 0, 1. The level slider is off while adaptive is on | AZ100, A1000 |
| ANC optimization | 56 / 57 | code 32 is 0 dB, each code half a dB (0 means the factory value); the write is `[code, 1]` | A800 and AZ60 -6..+2 dB; AZ80 and AZ100 -4..+4; AZ60M2 -4..+4 with byte 2 bit 2, else -6..+2; A1000 -3..+1 |
| Voice guidance language | 4 / 5 | 0 Japanese, 1 English, 2 German, 3 French, 4 Canadian French, then Spanish, Italian, Polish, Russian, Ukrainian, Mandarin, Cantonese | Written only on gen 1 (the first five). Later generations download a voice package and transfer it as firmware, so it is read only |
| Auto power off | 6 / 7 | `[enabled, minutes]`, 5, 10, 30, 60; off is sent with 5 | All |
| Voice assistant | 8 / 9 | 0 phone's own, 1 Google (read only), 2 Alexa, 255 off | The app writes 0 and 255, and Alexa (set up in the Alexa app first) on gen 1 to 3; LE Audio turns it off |
| Alexa wake word | 38 / 39 | `[enable, 0]` | A800, AZ60, AZ80, AZ60M2, with Alexa chosen |
| Bluetooth light | 19 / 20 | on, off | AZ70W, A800, AZ60, AZ40, byte 1 bit 2 |
| Touch sensor | 23 / 24 | on, off | Byte 1 bit 4, not the A1000 |
| Touch assignments | 25 / 26 | see Gestures | Byte 1 bit 5, not the A1000 |
| Restore the default controls | 27 | `[side, 0]` | Where the assignments are shown |
| Wearing detection | 35 / 36 (A800: detect, pause, touch) or 77 / 78 (detect, pause, touch, resume) | 0, 1; resume needs pause | A800, AZ80, AZ60M2, AZ100, A1000 (no touch); only the A800 can switch detection off |
| JustMyVoice | 46 / 45 | on, off | A800, AZ60, AZ40, AZ80, AZ60M2, AZ100 (as "Suppress sounds around you") |
| Call noise reduction | 52 / 53 | 0 normal, 1 strong | Not the AZ70W or A1000; on the AZ100 it is "Suppress sounds around the other party" |
| Audio delay | 58 / 59 | 0 auto, 1 music, 2 video | Byte 1 bit 7 |
| Multipoint | 50 / 51 | 0 off, 1 two, 2 three devices | A800, AZ60, AZ40: two; AZ80 on: three. LE Audio allows one device |
| Switching during music | 85 / 86 | on, off | From gen 3, byte 2 bit 6 |
| Ringtone while talking | 87 / 88 | on, off | From gen 3 but the A1000, byte 2 bit 6 |
| Connection mode and LDAC | 16 / 17 | 0 connection, 1 sound quality, 16 connection with LDAC chosen, 17 LDAC | LDAC on all but the AZ70W and AZ40; the switch works only under sound quality; the A1000 has LDAC alone (1 or 17). Needs both earbuds and LE Audio off |
| LE Audio | 89 / 90 | 0, 1; the app clears all pairings on earbuds when it changes (the A1000 asks to pair again) | From gen 3, byte 2 bit 7 |
| Spatial audio and head tracking | 99 / 100 | two booleans | AZ100, A1000; off while LE Audio is on |
| Voice guidance | 67 (volume 1 to 15, mode announcement, then 39-byte device records) / 68, 69, preview 71, keep 72 | | From gen 3 |
| Announcement per device | 70 | address then 0 connected, 1 tone, 2 phone, 3 computer, 4 player, 5 phone 2, 6 tablet, 7 device, 240 none (A1000) | 5 to 7 with byte 2 bit 5 |
| Low battery announcement | 240 item 105 / 106, keep 72 | on, off | A1000 |
| Volume balance | 110 / 111, commit 112 | -16..16 | A1000 (the app's home tile) |
| Maximum volume with touch and hold | 92 / 93 | 25 to 100 percent | From gen 3, byte 3 bit 0 |
| Connected device names | 73 | 32-byte names | From gen 3; the app reads them for its inquiry form |
| Registered devices | 108 / 109 | 40-byte records; write `[state, address]` | A1000 |
| Pair another device | 107 | 0 start, 1 stop | A1000 |
| Case firmware | 240 item 97 | text | Earbuds from gen 4 |
| Charging failures | 83 (`[side]`; indication `side, in a row, total LE16`), clear 84 | | AZ100 and later earbuds, byte 2 bit 4 |
| Body colour | 2 | 1 blue, 2 navy, 4 orange, 7 green, 8 grey, 11 black, 14 gold, 16 pink, 18 red, 19 silver, 20 brown, 22 violet, 23 white, 25 yellow, 26 other | From gen 4 |
| Find | `2C01` (blink, ring, side) | start `01 01 02`, stop `00 00 02`, stopped after 60 s | Earbuds |
| Recommended settings | 98 `[n]` | 0 One-touch Conversation (AZ100), 1 high resolution, 2 three devices (AZ100, A1000), 3 call noise suppression (AZ100) | Both earbuds; 1 and 2 need LE Audio off |

Bulk reads (240) carry a count, then item IDs; the reply holds `id, length, value` per item. Case firmware (97) and the low battery announcement (105) are read through it.

## Gestures

Read sends `side, sensor 0`; the indication returns status, side, sensor and twelve assignments. The write sends side, sensor and all twelve: general operations (single, double, triple, hold), incoming call (single, unused, unused, hold), on call (unused, double, triple, hold). The A800 uses side 0 and its noise cancelling button (double and triple press, plus the call rows with byte 2 bit 1).

Actions: 0 none, 16 play/pause, 17 previous, 18 next, 19 volume down, 20 volume up, 32 noise cancelling, 33 ambient, 34 sound control off, 35 cycle, 36 power off, 37 voice assistant, 48 answer, 49 reject, 64 hang up, 65 mute, 66 call noise reduction (AZ100: Voice Focus AI). PairFree offers each gesture the menu `KeyCustomizeManager` builds for that model: on the AZ40 no noise cancelling and no assistant on a tap; playback, volume, noise cancelling and the outside sound actions on the hold only with a maximum volume; no spatial audio (39) or leakage prevention (40) on any menu (the menu builders leave both out); rejecting by a tap and answering by a hold only from the AZ80 with a maximum volume; the call gestures' noise actions with byte 1 bit 6 (always on the AZ100).

## Equalizer

The active bank is module 0 of `0901`; `0900` with `00 00 bank` selects one. Off or Direct 0, BASS+ 1, VOCAL 2, Custom 3, TREBLE+ 4, DYNAMIC 5, SUPER BASS+ 9, Custom 2 10, Custom 3 11. The AZ70W has 0 to 3; gen 2 adds 4 and 5; gen 3 adds 9 and names 0 Direct; gens 4 and 5 add 10 and 11. The preset curves are held in the firmware.

A custom slot's curve is NV key `EF00` to `EF02`: five bytes of rescale data, then 18 bytes per filter (enable, type 2 peaking or 3 low shelf, frequency, gain, bandwidth, Q as signed 32-bit times 100). AZ70W and gens 2 and 3 use 100, 315, 1000, 3150 and 10000 Hz at Q 2 (master -5 and -6 dB; the AZ70W 0 dB with the AB153x library, rates 1 and 2, bandwidth input). The AZ100 and A1000 use a hidden 20 Hz correction (-0.5 times the bass gain), a 110 Hz low shelf (Q 1) and peaks at 250, 500, 1000, 2500, 4000, 8000 and 12000 Hz (Q 3 to 1 kHz, 3.5 above), master -7.5 dB. The preview goes to `0E03` with the coefficients for rates 44.1, 48, 88.2 and 96 kHz.

The device save writes the coefficient key (62076, or 58412 to 58414 for the three slots) and the UI key: reserve (`0A03`, whose status is nonzero), write (`0A01`), apply (`09FD` with `00 keyLE`). Earbuds do it on the agent and on the relay peer (`0D00` lists type and ID pairs; type 5 wraps a peer command in `0D01`), and read both records back with the bank unchanged.

## Ear tip fit and ANC optimization

The fit test sends `004F` with eight 32-bit fields and a CRC, then `0051`, then `0050`. The layout with `5, 5000000, golden, open, 8500000, 150000, 0, 0` is for model type 4 (AZ100; golden 40000, open 13000, CRC 15730, good from 70); the AZ80 (146800640, 104857600, CRC 32687) and AZ60M2 (138412032, CRC 51636) use `8, 1, golden, open, 3, 150, 7, 15` and are good from 85. The indication gives status, right score, left score. The app's longer wizard measures several tips (with `0052` in between) and recommends a size; PairFree measures once and shows both scores, so tips can be compared by running it again.

The optimization screen puts noise cancelling at full strength (adaptive off where it was on), writes `0039` with `[code, 1]`, then puts the outside sound (and adaptive) back.

## Auracast (AZ100, A1000, with LE Audio on)

| Command | Request | Reply or event |
| --- | --- | --- |
| `2208` | empty | status, state (0 idle, 1 scanning, 2 selecting, 3 receiving) |
| `2200` | 3 start, 0 stop | response, then scan reports: address type, address (6), advertising set, two bytes, advertising data (name type `30`, else `08`/`09`) |
| `2201` | address (6), type, set | indication: sub-group count, then id, five bytes, two length-prefixed blocks |
| `2209` | the code, 16 bytes, zero padded | unasked indication whose status 1 says a code is needed; after sending the code a response, then play |
| `2202` | sub-group ID | indication when playing; asked again every 2 s, five times |
| `2203` | empty | indication; status 1 means a wrong code |
| `2204` | empty | ends the broadcast session (not a reset of the headphones) |

The source's name and address stay in memory for the connection; reports list only which rows were shown.

## Never send

Command 1 (provisioning the model ID), 3 (body colour), 41 (erase the log), 65 (factory initialization), 66 (power off), and every firmware transfer: the FOTA commands (`1C01` to `1C19` but `1C07`), the voice and wake word packages (which are transferred the same way), flash and storage erase, assert and software reset. `TechnicsTalk.allowed` is a closed list.

## What the app has and PairFree does not show

- The Just My Voice trial (command 47): the phone records and plays back, which needs the microphone permission PairFree does not ask for. blocked: a permission the owner has not allowed; checked: `JustMyVoiceActivity`, `JustMyVoiceAPI33Activity`, PairFree's manifest.
- The QR code that shares a custom curve (A1000): the app's own format, shown and scanned with the camera; PairFree shares curves as equalizer profiles. blocked: a camera permission PairFree does not ask for; checked: `CustomShareMakeQRcodeFragment`, `CustomShareScanQRcodeFragment`.
- Home screen tiles, the earbuds' nickname, the body colour picked for the pictures, cleaning reminders and usage uploads are the app's own, not settings of the earbuds.
