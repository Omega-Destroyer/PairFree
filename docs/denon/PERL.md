# PerL and PerL Pro settings over SPP

The [public GAIA reads](PROTOCOL.md) identify the earbuds first. Only Denon firmware (PerL ≥250000,
PerL Pro ≥450000) gets the Sound tab key prompt. The EQ editor requires Pro firmware ≥450203.
`saveProEq` in Denon Headphones 2.3.4 also accepts some earlier **Nura**
firmware outside the Denon range. PerL and the two Airoha products do not use this editor.

## Authentication

In the official app `manager.connect.proceed` receives a key and nonce from Flutter. PairFree takes an
externally provisioned 16-byte key from a masked field and generates a fresh 12-byte nonce locally. It
never contacts a provisioning service; finding the key is up to the user. Once the earbuds have proved a key, PairFree
keeps it on this device, one per pair, as it keeps realme's (`DenonKeys`), and tries it on the next connection. It stays
out of reports and frame logs. **Forget key and lock settings** deletes it. Closing the link, a timeout or a failed
verification clears the session and its queue, and only the public reads continue.

Commands below are hexadecimal. The outer requests use short GAIA 1 frames, flags zero, vendor `6872`.
Byte counts are decimal. Acknowledgements start with a one-byte status, zero for success.

| Request | Body | Reply after status |
|---|---|---|
| `0002` | Empty | `8002`: 16-byte challenge |
| `0003` | Nonce then 16-byte app proof | `8003`: 16-byte device proof |
| `0006` | 16-byte tag then ciphertext | `800A` (reads and writes) or `A00A` (writes only): 16-byte tag then ciphertext |

`NuraBluetoothDevice`, `EntryAppEncrypted` and `libnura-crypto.so` establish the framing and AES-128-GCM
convention. `J0` is the nonce followed by a big-endian 32-bit counter, with bit 31 set for device-to-app.
Each direction starts at 1. The proofs authenticate empty plaintext with the challenge (app) or the literal
`Kyle is awesome!` (device) as additional data. Verify the device proof before sending any settings command.
After the proofs, start each direction at 2, use empty additional data, and advance by `1 + floor(length / 16)`
for that direction's plaintext length (`aes_gcm_ae` at `32E8` in `libnura-crypto.so` advances the stored counter
once for `J0`, then its helper at `34D8` once per full block and not for a partial one; checked 2026-12-31). Seal only when the conversation sends the request. No automatic retries.

## Authenticated settings

Request plaintext starts with a big-endian u16 opcode. Reply plaintext starts with another status byte,
then the result, without an echoed opcode. Only one authenticated request may be in flight.

An optional read with an authenticated error or unknown layout leaves the affected row hidden. Before a
change to the settings below, read the setting again and preserve unrelated fields. A successful set has
an empty result; verify the complete expected state with another read. A failed verification clears the
session and pending edits. [Pro EQ](#active-profile-and-curve) rechecks the active slot and uses the
curve loaded for that slot.

| Get → set | GET result | SET body | App evidence (`libapp.so`, hex offsets) |
|---|---|---|---|
| `0166` → `0167` | Pause, resume, deep sleep, transparency on removal | Four bytes. For the first three: 0 never, 1 either, 2 both. Resume uses insertion; pause and sleep use removal. Last byte 0 off, 1 on. | `6F5A98`, `9A7CB4`, `6F5920`, `DED2D4`, `B44CA8` |
| `0087` → `0176` | Balance (two bytes), attenuation, signed voice gain | Voice gain only: −10, 0, +10 dB | `6F8A1C`, `9A781C`, `6F8770`, `B44180`, `6F8670` |
| `0087` → `0088` | Same four bytes as above | Output gain only: `FD` EU limiter (−3 dB), `00` normal, `06` high gain (+6 dB) | `9A7ADC`, `6F8D28`, `6F8E40`, `6F90D0`, `6F9108`, `B45E38` |
| `0185` → `0184` | Three booleans, PerL Pro only | Multi-point, unchanged middle byte, Music Takeover. The latter requires Multi-point. | `6F245C`, `6F255C`, `9A81DC`, `AEC1E4`, `AEC7A8`, `6F22FC` |

These GETs have empty bodies. Turning off Multi-point can disconnect the control link before verification.
PairFree asks for confirmation and reads fresh values on the next unlock.

The app maps `194598` to `nuratrue` and `194595` to `nurapro` (`A8B8B8`–`A8B8F4`).
Both use the single-byte gain setter (`6F7CA4`, `6F8C7C`); the two-byte branch at `6F9028` is for other models.
`194587`–`194589` are gain choices. PairFree requires a known existing byte for the field being changed,
warns before a gain change and checks all four bytes afterwards. It never enables high gain on connection.

The consumer auto-pause presets also set resume, sleep and transparency to `01 02 00` (`B447A4`, `B44970`).
The shipped head detection panel (`DECE48`, `DED194`–`DEDEA8`) edits each field independently.
PairFree uses that form to preserve existing choices. A custom combination may have no preset label in
Denon Headphones. The support check at `6F5B98` covers both Denon firmware ranges.

After explicit confirmation, `enterDiscoverableMode` (`B42FB4`) uses `EnterDiscoverableCommand`
(`B43080`): `00BE 0078` requests a 120-second pairing window. This action has no state read-back.
PairFree checks the authenticated acknowledgement and never repeats the request automatically.

Personalised controls use slot `p` (0–2). Read the mode and active slot again before editing.
Headset indications trigger authenticated reads; their payloads never authorise writes.

### Listening profiles

`GetProfileNameCommand` (`700AB4`, parser `9A8CBC`) sends `001A p`. Only a 33-byte result with first byte
`01` marks an occupied slot. The 32 bytes after it are the profile's name, shown on screen only (reports list
setting keys, not values). Only show a picker for multiple
occupied profiles and only allow mode changes with a known selected hearing profile (`6FFD80`, `700D94`).
Neutral uses EQ slot 3; `0041` still identifies the selected hearing profile on firmware 450215.

Recheck the destination's occupancy, current mode (`0042`) and selected profile (`0041`) before sending
`001B p` (`SetCurrentProfileIDCommand`, `700668`) or `000C mode` (`SetPersonalisedModeCommand`, `700CA8`).
Mode is `00` personalised, `01` neutral. PairFree uses the `700344` path without the legacy temporary ANC
override `00BA`. Wait 600 ms after a successful acknowledgement. Verify **both** mode and profile, then
replace the EQ editor, settings and slot list. A profile event before transmission cancels the switch.
An event during the write cannot replace its verification; an event during read-back permits one fresh
read of the pair. Never repeat the write.

`DeleteProfileCommand` (`ACD00C`) sends `0044 p`. `DeviceManager.deleteProfile` refuses the selected profile and the
screen asks for confirmation; PairFree offers only the other slots, checks the slot, mode and selection first and
reads `001A p` again 600 ms after the acknowledgement. Renaming (`change_filter_name`) and creating a profile go
through Nura's server, which PairFree does not contact.

### Connected devices

`GetRemoteNamesCommand` (`6F2660`, parser `9A8E70`) sends `017D`. After the status: a flags byte, two name lengths,
then the names. Bits 0–1 and 2–3 of the flags say what each has (1 calls, 2 music).

### Per-profile settings

| Get → set | GET body → result | SET body | App evidence (`libapp.so`) |
|---|---|---|---|
| `011E` → `011D` | `p` → level (0–6), enabled (0/1) | `p`, level, 1; `p`, `FF`, enabled to toggle without changing level | `6FD7B8`, `9A7FBC`, `6FD308`, `6FD294`, `6FDDF0`, `CEA414` |
| `017A` → `017B` | `p` → enabled (0/1) | `p`, enabled; PerL Pro only | `6F95E8`, `9A965C`, `6F9470`, `6F977C`, `AA51F0` |
| `0173` → `0174` | `p` → eight touch actions | `p` and the refreshed map with one action replaced | `6F4D18`, `9A57D8`, `6F4870`, `6F4BD8`, `A8A5B4` |
| `011B` → `011A` | `p` → global ANC enabled (0/1) | `p`, enabled | `6FED14`, `6FEB9C`, `9A965C` |
| `0102` → `0101` | `p` → ANC level | `p`, `06` cancellation or `00` transparency | `6FE7F0`, `6FE670`, `9A4C9C` |

Despite the name, Global ANC Enabled takes a profile. The app's Home control (`AF33DC`, `AF9928`,
`AC9894`–`AC9AE4`) interprets disabled as Off and selects levels 6 and 0 for Noise cancellation and
Transparency. PairFree reads both registers, enables before setting the level and returns the level to 6
before disabling. It omits unchanged writes and verifies both registers after each change, waiting 600 ms.
An unexpected value hides the control. Indication `07` requests both reads. The separate `0048`/`0049`
commands are for Nuraphone (`6FF388`).

Immersion changes use indications `04` and `09`; spatial audio uses `0B`. The app handles possible
A2DP route changes around spatial audio. PairFree leaves audio routing to the host.
Firmware 450215 can still return the previous Immersion level just after a successful SET.
Wait 600 ms before verifying Immersion and spatial changes. Recheck that the profile is still valid
before sending the delayed GET.

Touch actions alternate left/right in this order: tap, double tap, tap and hold, triple tap.
The Denon firmware ranges satisfy the eight-byte gate (`6F4B60`). Picker `D2EA04`, gates `D2EF80`
and labels `D307E0` match the action array at `300542`: `00` none, `01` media and answer/end,
`02` media, `03` Immersion, `08` Transparency, `0A/0B` previous/next, `0C/0D` volume up/down,
`12` media and answer, `13` assistant, `15` Transparency with pause, `16/17` Immersion up/down,
`18` spatial audio (Pro, excluding hold). An unknown assignment disables editing the map.

## Active profile and curve

| Opcode | Parameters | Successful result |
|---|---|---|
| `0042` | Empty | Mode byte: 0 personalised, 1 neutral |
| `0041` | Empty | Current personalised slot 0–2; `FF` has no usable profile |
| `0181` | Slot byte | Stored Pro EQ PS key, 102 bytes |
| `0182` | Slot byte then PS key | Empty; read `0181` again and compare all 102 bytes |

Neutral mode uses slot 3. Recheck the active slot before writing. Headset indication `000E` with identifier
`00` or `03` invalidates the editor and pending edits. If a request was already sent, authenticate its reply
before reading the new profile. Edits during a save are combined, then checked against the last confirmed
curve. PairFree uses the full save operation. It does not send the separate live parameter command `0183`.

The PS key is an EQ record, separate from the device credential. Its header is three little-endian u16s:
`1001`, `0000`, `0018` (24 words). Each 32-bit word stores the high 16 bits first, with each half
little-endian. Word 0 is bypass (0 on, 1 off), word 1 the processing mode, word 2 the band count.
If the record does not parse, PairFree leaves the editor out for that profile and keeps the other settings.
Keep word 3 verbatim. The app's `toData` writes a fixed-point value there; `fromData` reads word 2
for that value. Both words held 5 on the tested device.

Starting at word 4 each band takes four words: filter type, signed frequency × 2¹², signed gain in dB × 2²⁰,
and signed Q × 2²⁴. Only word 0 and the gain words `6 + 4 × band` can change. The tested filters were
four peaking bands (type 13 at 400, 1000, 2200 and 5000 Hz) and a second-order high shelf
(type 11 at 8500 Hz, labelled 10000 Hz by `fcToDisplay`). The editor uses −6…+6 dB in 0.1 dB steps.

## Evidence

The ARM64 split of the supplied 2.3.4 XAPK contains the Dart AOT library. Relevant offsets in `libapp.so`:
`runAppEncryptedCommand` `6D97B0`, `GetPersonalisedModeCommand` `700DE8`, `GetCurrentProfileIDCommand`
`700860`, `GetProEqCommand` `6FCCAC`, `saveProEq` `AB4EA4`, `SetProEqCommand` `AB5134`,
`toPsKey` `AB5268`, `ProEq.fromPskey` `9A836C`, `ProEq.fromData` `9A8484`, `toData` `6FBA60`,
`ProEqBand.fromData` `9A8910`, band `toData` `6FC178`, `enableProEq` `AB7B80` and `fcToDisplay` `B0578C`.

The [Windows EQ check](../../data/denon/reports/perl_pro_eq_450215.txt) verified the personalised
path through a full save. The [settings check](../../data/denon/reports/perl_pro_settings_450215.txt)
records profile transitions, read-backs and restoration. `pro_eq` in [test_vectors.json](../../data/denon/test_vectors.json)
is a constructed transcript using an independent AES/CTR and GHASH implementation with synthetic inputs.
It contains no owner key, authentication exchange or curve from the device.

To reproduce the focused checks, run `./gradlew :protocol:test --tests '*Denon*' :core:test --tests '*Denon*'` from
`android/`. `DenonPerlCryptoTest` checks known answers and tag rejection. `DenonPerlSessionTest`
checks each frame of the synthetic exchange, failed verification, profile changes and the individual
settings. `DenonSpecTest` runs the shared driver on a simulated link and checks that the key and
handshake stay out of reports, logs and published settings.
