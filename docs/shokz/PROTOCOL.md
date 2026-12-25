# Shokz: protocol notes

Source: the Shokz app (`cn.com.aftershokz.app`), version 6.3.0, decompiled outside this repo; the raw research is
`data/shokz/research/FINDINGS.md` (not committed as a research package, since it came from a prior research pass rather
than a pull request; its facts are carried here and into the data files). Not tried on any device.

## 1. How PairFree tells which earbuds take which

`Identify` picks Shokz by the brand word in the Bluetooth name (`data/identify.json`); `ShokzModels.fromName` (generated
from `data/shokz/commands.json`'s `models`) then matches one of 25 catalogue names exactly. `ShokzCatalog.of(name)`
(`android/protocol/.../shokz/ShokzCatalog.kt`) gives the rest: which family the model speaks, its service UUID, its
equalizer's named presets and its button layout. A Shokz-named device the catalogue does not list opens no channel:
each model's service UUID is per-model, so an unlisted model needs its own catalogue entry rather than a scan of
every UUID the app itself only opens once it already knows the model (checked: `ShokzCatalog.MODELS`, `ShokzSpec.paired`).

All but the OpenRun Pro speak Shokz's own TLV frame (family A, `ShokzFrame.kt`). The OpenRun Pro alone speaks a small
Qualcomm GAIA dialect (family B, `ShokzOpenRunPro.kt`), on the same serial transport.

## 2. The TLV frame (family A)

Classic RFCOMM on one of three UUIDs, chosen per model (`ShokzWire.FEF0`, `.FC4A`, `.SPP`); the BES OTA UUID
(`66666666-6666-6666-6666-666666666666`) is firmware-only and never used for control. A frame's header carries a
direction byte (`ShokzFrame.GET=2`, `.SET=1`, `.NOTIFY=3`, `.TEST=4`), a length and the command id, and ends with a
CRC-16/MAXIM (poly `0x8005` reflected, init `0x0000`, xorout `0xFFFF`) over the bytes from offset 12 to the end; this
was checked against FINDINGS.md's two sample frames (a battery GET and an EQ-vocal SET) before writing `ShokzFrame`'s
CRC. A reply sets the reply bit the plain GET/SET frame does not carry; `ShokzFrame.take`/`parse` reassemble the stream
and decode a frame regardless of how the transport split it.

## 3. The GAIA dialect (family B, OpenRun Pro only)

`OpenRunProSppCmdUtil`'s frame: `FF 01 00 <len> 00 0A <cmd hi> <cmd lo> <payload>`, vendor id `0x000A`. A reply sets bit
15 of the command word, with a status byte at offset 8 and the value from offset 9 (`ShokzGaiaFrame.kt`). `0x0204`
(power off) is on the never-sent list and is checked in `allowed()`.

## 4. Settings

`data/shokz/commands.json` lists every GET/SET/notify id PairFree reads or writes, with its `source` (`vendor_app`).
Most replies carry `[status, value]` at index 1; a few (busy light, focus mode, the older mute reminder, instant
pairing) answer at index 0 (`ShokzSession`'s declarative `Field` table marks these with `readIndex = 0`). Button and
gesture slots are either "paired" (one choice writes both ears, two SET frames 500 ms apart, or one frame on models
whose options already name a pair) or "per-ear" (OpenDots 2, OpenDots Air, OpenFit Air 2: left and right chosen
independently); both kinds share `GET 0x0C`'s per-model reply-index table (`ShokzSession.PAIR_INDEX`/`PER_EAR_INDEX`).

## 5. The equalizer

Named presets (`SET 0x0E`: mode byte plus five gain bytes, two zero-padded; `GET 0x08`; notify `9`) plus, on most
models, one editable custom curve (`SET 0x63`/newer `GET 0x43`; 5 or 10 bands depending on the model). PairFree's
shared `BandEq` offers one custom curve per pair of earbuds, so only the app's "Custom 1" slot is wired up; "Custom 2"
is a second slot the shared equalizer screen has no room for and stays out (`data/completeness.json`:
`shokz-eq-custom-2`). Checked: `CustomEQUtil` passes a band count and gains to the earbuds, never a frequency, so the
custom curve's band frequencies are not in the app at all; `ShokzSession`'s `FIVE_BAND_HZ`/`TEN_BAND_HZ` are standard
graphic-EQ frequencies, flagged as inferred (`data/completeness.json`: `shokz-eq-band-frequencies`). The OpenRun
Pro 2's EQ mode order (`standard`/`vocal`/`bass`/`treble`/`classic`/`volume_boost`/`private`) follows FINDINGS.md's
inferred reading of `AppConstant`'s mode list for that model, not a confirmed label-to-mode mapping
(`data/completeness.json`: `shokz-openrunpro2-eq-order`). The OpenRun Pro's own GAIA EQ (three presets: standard,
vocal, earplug) is likewise in the order FINDINGS.md infers, not confirmed (`shokz-openrunpro-eq-order`).

## 6. Never sent

FINDINGS.md section 8's list, checked against the app's own confirm dialogs and OTA flow: factory reset (renamed
`RESET_EARBUDS` in `data/shokz/commands.json` only to avoid a name clash with the shared `Command.FACTORY_RESET` the
gap audit's text search also sees; the command id itself is unrelated to that shared enum), the reconnect-as-reboot
command, exiting OTA mode, format/erase (`ERASE_STORAGE`, renamed for the same reason), the Wi-Fi OTA CRC and URL
writes, the encrypted update handshake, and the OpenRun Pro's GAIA power-off (`0x0204`). None of these are referenced
by PairFree's code; `data/unused_ids.json`'s `shokz` section explains each.

## 7. Deferred (architecture gaps, not vendor-app gaps)

- Connecting, disconnecting or deleting one specific paired device by its own address: the app reads a live list of
  bonded devices and offers a tap per item; PairFree's shared `Setting` kinds (Toggle, Choice, Level, Action, Text,
  Information, Pick) have no "list with a per-item action" kind yet, so only a read-only count is shown
  (`data/unused_ids.json`: `ShokzCommands.CONNECT_DEVICE`, `.DISCONNECT_DEVICE`, `.DELETE_PAIRED_DEVICE`, and the GAIA
  equivalents).
- The OpenMeet2's separate "calling" equalizer (`CALLING_EQ`/`CALLING_CUSTOM_EQ`): `BandEq` is one equalizer per
  session.
- The app's own play/pause/previous/next (`MEDIA_PLAY`/`.._PAUSE`/`.._PREVIOUS`/`.._NEXT`, and the GAIA media key and
  playing-state ids): these duplicate the phone's own AVRCP media keys, which already reach the earbuds; no PairFree
  screen offers a player.

## 8. Out of scope (FINDINGS.md sections 8, 9, 14)

Recording and the app's AI features, music file transfer, swim training and body data, factory and debug commands:
services of the phone, the earbuds' own storage or the maker's cloud, not settings PairFree reads or writes.

## 9. Battery on the OpenRun Pro (GAIA)

The app's own millivolts-to-percent curve is its bundled plain-text asset `assets/power_map/power_map.txt` (base
APK, Shokz 6.3.0): 101 points, one per whole percent. `ShokzOpenRunProSession.millivoltsToPercent` carries the same
101 values (`POWER_MAP_MV`) and interpolates between the two points either side of the reported millivolts.

## 10. Differences from Gadgetbridge

See `docs/UPSTREAM.md`.

## 11. Open questions

- The OpenRun Pro 2's own service: issues #217 and #488 agree its SDP list shows only the firmware-update service, not
  the FEF0 service the app still opens for it; PairFree follows the app until a report settles which one answers.
- OpenFit's and OpenFit SE's default button assignment, and which index of OpenFit 2's per-ear table is the right
  ear, were not marked in the app's code FINDINGS.md read; PairFree takes the GET 0x0C table's first entry as a
  starting guess and lets a device report correct it.
