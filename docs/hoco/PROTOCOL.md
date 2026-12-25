# HOCO: protocol notes

Source: hoco.music 1.3.32-gp (`com.hyst.hoco`, version code 255), every split of the XAPK, read with jadx. The full findings are kept at `data/hoco/research/findings.md`
(there was no pull request for this brand). The app is a WatchFun/WQ platform build that also drives smart glasses, a screen charging case and small Bluetooth speakers;
only the two earbud stacks are built here. No open-source project was used for either (docs/UPSTREAM.md: nothing to record). Nothing here has been tried on any device.

## 1. How PairFree tells which earbuds take which

hoco.music tells a product apart by its BLE advert's vendor id (`0x6801`, `0x80C0` or `0x5728`) and product id, then asks its maker's server which features that product has.
Scanning for that advert is blocked: it needs the `BLUETOOTH_SCAN` permission and a place in the connect flow to ask for it, which this pass does not add (data/completeness.json,
`hoco-bluetrum-product-id`); checked: findings section 2.1, and `BrandSpec.needsScan` (android/core/brands/BrandDriver.kt), which no code here sets. PairFree instead matches
the word "HOCO" in the Bluetooth name, opens the standard serial service `00001101-0000-1000-8000-00805f9b34fb` (both families use it), and sends one read-only probe of each
family, exactly as for GOBOULT:

| Probe | Bytes | The answer that names the family |
|---|---|---|
| Bluetrum: ask how large a packet the earbuds take (information tag `FF`) | `seq 27 01 00 02 FF 00` | a response to command `27` |
| JieLi: target information | `FE DC BA C0 03 00 06 sn FF FF FF FF 00 EF` | a frame starting `FE DC BA` |

Each family ignores the other's probe. If the serial service does not open, JieLi's own GATT service is tried over the classic link: `0000ae97-0000-1000-8000-00805f9b34fc`
(write `ae98`, notify `ae99`; findings section 2.2 — a different base UUID suffix, `...34fc`, from the Bluetooth SIG base `...34fb` JieLi's LE-only products use elsewhere).

On JieLi, the product id is also readable over the control channel itself (settings attribute 6: `vid, uid, pid`, big-endian pairs), so PairFree learns it without any scan;
Bluetrum carries no such attribute (findings section 2.1), so its per-model rules (section 7 below) do not apply yet on that chip.

The three requested models that prompted this research (HOCO EQ10 Plus, issue #268; EQ22 ANC, #273; Borofone BW93, #274) are in neither the app nor its 44-product server
list (findings section 11); the plain EQ10 Harmony's own product page describes a JieLi AC6973D4 chip with no companion app at all, a different product from the Plus that
was reported. PairFree still tries any device with "HOCO" in its name with the read-only probes above: if an EQ10 Plus or similar answers as a compatible chip variant it
gets what its answers offer; if not, the probes go unanswered and the device stays unrecognised, which does no harm. The device pages must not say these are supported
until a report shows one of them answering.

## 2. Never sent

JieLi: the custom frames `FF FD F5 01` and `FF F6 FA` (factory reset), `E7` restart (only from the Restart action's own confirmation; the app sends it itself after a rename,
not copied here), function `0E` restore, OTA `E1`-`E8`. Bluetrum: `24` factory reset, `2F` clear pairing (sent by the app when a device is deleted), every OTA path. The
screen case's `88 88 12` and wallpaper writes, and the WQ speaker protocol's `57 51 07`/`08`, are out of scope entirely (section 8), not only never sent.

## 3. Bluetrum (ABmate)

Frames: `sequence(0..15) command type(1 request, 2 response, 3 notification) fragment((count-1)<<4 | index) length payload`, identical to GOBOULT's. The information
request (`27`) lists tags as `tag 0`; answers and notifications (`28`, or a change under its own number) are `tag length value`. HOCO's own screens reach only part of what
the chip's SDK offers:

| Tag | Value | PairFree |
|---|---|---|
| 1 | left, right, case; top bit charging | batteries and charging |
| 2 | 4 bytes | firmware |
| 3 | the name | Device name (10 characters, as the app's dialog) |
| 4 | `bands mode gains` | equalizer |
| 5 | `type 1 function` entries | buttons |
| 12 | 0 off, 1 noise cancelling, 2 transparency | noise mode |
| 21 | `bands, then (mode, gains)` | not read: the four fixed presets below already match what the earbuds send (`bt_eq_normal`'s vector), and no HOCO product on the server list
  has more than those; `checked:` findings section 6.1, the vectors of section 12 |
| 6/7/8/9/10/11/15/16/17-20/22-24, `FE` | music control, auto power-off, in-ear, language, auto answer, light, playing state, firmware checksum, noise/transparency level and
  step count, left-is-main, 3D sound, capabilities | not built: their request classes exist in the app but nothing on any reachable screen ever constructs one (except the
  level, shown only on a product `E027` HOCO's own list does not have); `checked:` findings section 5 ("request classes exist, never constructed"; "slider shown only on
  pid E027, which the list does not have") |

Writes: `20` equalizer `10 mode gains`; `22` button `type 1 function`; `2A` find (`0` stop, `1` ring); `2C` noise mode (one byte); `2D` the name. Key types 1 to 8 are single,
double, triple and long press, left then right. Functions: 0 nothing, 1 call back, 2 voice assistant, 3 previous, 4 next, 5 volume up, 6 volume down, 7 play or pause, 8 game
mode. Function 9 (noise control) exists in the SDK's picker (the screen-case form has it) but not in the true-wireless picker list PairFree copies (findings section 5): not
offered as a button function here.

## 4. JieLi (RCSP)

RCSP frames `FE DC BA flags opcode length(2) body EF`, identical to GOBOULT's and KZ's. A command's body is a sequence number and its parameters; an answer's a status, the
sequence number and the data.

| Opcode | What |
|---|---|
| `03` | target information (`FF FF FF FF 00`) |
| `07` / `08` | system information, function `FF`: equalizer (4: `mode` then ten signed gains), current noise mode (13) and all noise modes (14), each nine bytes `mode,
  largest left, largest right, current left, current right` |
| `09` | the earbuds report a system change (same layout as `07`'s answer) |
| `C0` / `C1` | settings attributes: batteries (0), name (1), buttons (2: `side, press, function`), product id (6: `vid, uid, pid`) |
| `19` | ringing: `01 01 00 3C way 01` (way 0 both, 1 left, 2 right), `01 00 00 00 00 00` to stop |
| `C4` | the earbuds ask for the settings to be read again |
| `FF` | wear detection and sleep (below) |
| `E7` | restart, only from the Restart action's own confirmation |

Sides are 1 left and 2 right, presses 1 single, 2 double, 3 triple, 4 long. Button functions (findings section 4.1): 0 nothing, 2 voice assistant, 3 previous, 4 next, 5 play
or pause, 9 volume up, 10 volume down, 255 noise control (12 on sleep models, which also drop the single-click row and add 14 sleep mode).

Left out: the app's own silent writes on connecting, which no screen lets the user change: the microphone channel (`C0 02 04 01`, sent every time the home card opens) and
attributes 3 (light), 4 (microphone), 5 (game mode), 8 (in-ear) and 9 (language), none of which has a reachable row; checked: findings section 4, 6 ("no control for it on a
reachable screen"; "defined and wired, no reachable screen calls it").

The home screen's manual volume slider (`08 FF 02 01 volume`) is blocked: it is gated behind the app's own `isSupportVolumeSync()` capability check (`v98.java`), and which
bit of target information that reads is not identified in the findings; checked: `v98.java` (`initVolume`, `handleDeviceConnected`, `setVolumeByRotate`), `ADVInfoResponse`
and `DeviceInfo.isSupportVolumeSync` — showing the slider regardless would fight a model that already syncs its volume through the phone (data/completeness.json,
`hoco-jieli-volume-sync`).

The app's library authenticates with JieLi's native code before RCSP (same position as GOBOULT, boAt and KZ): blocked: a key in native code (keys or credentials; data/completeness.json
`hoco-jieli-authentication`); checked: `RcspAuth`, `BluetoothOperationImpl.isUseDeviceAuth`, `libjl_bluetooth.so`'s exports. PairFree sends the frames without it; a model that insists stays silent.

### 4.1 Wear detection and sleep (vendor opcode `FF`)

Every vendor command's payload starts with the same `FF` marker the sys/adv ones use, then a two- or three-byte sub-command. PairFree sends every ask below on connecting and
shows the row only once the earbuds answer, rather than gating it on the product id (which the server's list ties to E012/E017 for wear and E01D/E02F for sleep): a model
that does not implement a sub-command simply never answers it, which is the same pattern every other brand's unsupported GET uses.

| Bytes | Meaning |
|---|---|
| `FF FD F6 00` ask, `01`/`02` off/on | Wear detection |
| `FF F6 F3 01` ask; reply `00`/`01`/`02` | Sleep mode: off, light, deep |
| `FF F6 F4 00`/`01`/`02` | set sleep mode |
| `FF F6 F2 FF` ask; reply `FC mm mm` (minutes, big-endian) or `FD 00` | Sleep timer |
| `FF F6 F2 FC mm mm` | set sleep timer |
| `FF F6 F5 01` ask; reply `00` playing / `01` not | whether the stored sound plays |
| `FF F6 F9 00`/`01` | play / pause the stored sound |

Not built: choosing which of the earbuds' stored sounds plays (`FF F6 F0` ask current, `FF F6 F1 nn` play sound `nn`); the sounds themselves come from the server and are
copied into the earbuds' own storage by JieLi's file transfer, which PairFree does not do (data/completeness.json, `hoco-sleep-sound-choice`); checked: findings section 4,
`SleepActivity`, `jw0`/`o10`. PairFree offers mode, timer and play/pause of whatever is already on the earbuds, as the owner's equalizer-only NV rule allows for data already
stored on the device.

## 5. Per-model hide rules (`data/hoco/products.json`, findings section 7)

Once JieLi's attribute 6 names the product, `HocoStack.product` looks it up in `HocoProducts` (generated from `data/hoco/products.json`, the server's 35 answered records)
and PairFree applies the same exceptions the app's own code does on top of what the earbuds answer:

- `no_transparent` (W53 Plus, pid `E005`; pid `E024` has the same rule but no name in the server's list): the Transparent option is left out of the noise picker even if
  the earbuds list it.
- `hidden_noise_jieli` (EQ32, EQ36, EQ38, EA12): the whole noise section is hidden on the JieLi path even when the earbuds answer with noise cancelling.
- `game_skin` (EQ42, W126): the four presets keep their mode numbers but swap gains and labels (`HocoJieliEq.GAME_NAMES`/`GAME_GAINS`, findings section 6.1's table).
- `no_rename`, same two products: the rename row is left out.
- `single_battery`: left for the generic behaviour (a battery not answered is simply not shown; no override needed).
- `wear_detection`, `sleep`: self-gated by the earbuds' own answer (section 4.1), so no override is needed for these two.
- `rename_keeps_pairing`: not reflected in the UI; PairFree's rename note (data/hoco/rows.json, `setting_hoco_note_name`) is written to be safe for every model rather than
  naming the eight products the app itself does not warn about.

Bluetrum carries no product id on the wire, so none of these apply there yet. Its own hide rules that would need a pid (no-transparent if W53 Plus turns out to be a
Bluetrum product, no long press on EA15) are blocked for the same reason; checked: findings sections 2.1 and 5 (no information tag carries a product id on this chip),
data/completeness.json `hoco-bluetrum-product-id`.

## 6. Equalizers

| Family | Bands (Hz) | Range (custom) | Presets | Custom mode |
|---|---|---|---|---|
| Bluetrum | 30, 60, 120, 250, 500, 1000, 2000, 4000, 8000, 16000 | -5 to 5 | Normal 0, Bass Boost 1, Bass Reduction 2, Classic 3 (`EqualizerBaseFragment`) | 32 |
| JieLi | same bands | -5 to 5 | same four, swapped to Music/Game/Bass Boost/Bass Reduction on the game headsets (section 5) | 9 |

The presets' own gains (up to 8 in either direction) are sent exactly as the app holds them; only the custom slider is kept to -5..5. `bt_eq_normal`'s vector in the research
package (`00 20 01 00 0C 0A 00 00 08 08 04 00 00 00 00 02 02`) matches the JieLi mode-0 curve exactly, so one gain table serves both families.

## 7. Other stacks (out of scope)

The screen charging case's own BLE protocol (`88 88 ..`), the WQ `57 51` speaker protocol and the smart-glasses code are read in the findings (sections 2.2, 8) but are out of
scope: no case or speaker is a listed earbud product, and speakers are the owner's one standing exception (held for later work).

## 8. The server

`https://sg-hoco.hocotech.net/api/` answers the product list and each product's `eqConfig` without sign-in (findings section 9); `data/hoco/products.json` is the derived
table. The server does not say which chip each product uses (open question 1 of the findings); a user report (the probe's answer, or the SDP services it lists) settles it
per model.

## 9. What rests on the code alone

Which chip family most products are (JieLi's own settings read settles it once connected; Bluetrum's does not say); whether JieLi models answer without authentication;
HOCO's Bluetooth names per model (the app never matches names, so none are known); the find command's exact `2A` values beyond what the vectors show; and the sleep state's
read values, inferred from the handler rather than a recording.
