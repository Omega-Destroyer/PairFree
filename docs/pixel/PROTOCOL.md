# Google Pixel Buds protocol

What PairFree knows of how Google's Pixel Buds are controlled, and where each fact comes from.

Sources:
- **Google's Pixel Buds app** 1.0.990706425 (`com.google.android.apps.wearables.maestro.companion`, versionCode
  10260901), decompiled outside the repo on 2026-10-30. It is obfuscated, and its protobuf-lite classes keep no field
  names; the schemas below were read from the message info each class holds, and the names from the app's writers,
  readers, log strings and preference keys. Where this document names a class, it is the app's obfuscated name in
  that build. Everything here is from the app unless it says otherwise.
- **pbpctrl** (github.com/qzed/pbpctrl, Maximilian Luz, MIT or Apache-2.0, commit 2620367), a Linux tool used with a
  Pixel Buds Pro: the Maestro service, its method names, the HDLC framing and the RPC channels. PairFree's HDLC code
  follows its libmaestro.
- **OpenControl for Pixel Buds Pro 2** (github.com/tedsluis/opencontrolpixelbudspro2, tedsluis, AGPL-3.0, commit
  29ca74d): recordings of a Pixel Buds Pro 2 (firmware release_5.203) and a reading of an older build of the same app.
  AGPL, so facts only: the service and method ids it saw on the wire, the EQ write, field names it confirmed.

One model has been tried with PairFree: a user's Pixel Buds Pro (firmware release_5.9_signed, GitHub issue #4,
`data/pixel/reports/allegro_release_5.9.txt`) answered every setting the app's table gives it and status 2 for the
five it lacks (27, 28, 29, 37, 38), as PairFree expects. The Pixel Buds Pro family's messages have been seen on real earbuds by
both projects above; the Pixel Buds (2020) and A-Series' transport by nobody.

## 1. Transports and finding Pixel Buds

The app opens a classic RFCOMM channel by service UUID (grz, gpk), choosing by the services the earbuds list:

| Service | Byte-reversed form | What | Models |
|---|---|---|---|
| `25e97ff7-24ce-4c4c-8951-f764a708f7b5` | `b5f708a7-64f7-5189-4c4c-ce24f77fe925` | Maestro: Pigweed RPC in HDLC frames ("pigweed internal rfcomm socket") | Pro, Pro 2, 2a |
| `3a046f6d-24d2-7655-6534-0d7ecb759709` | `099775cb-7e0d-3465-5576-d2246d6f043a` | plain frames ("default internal rfcomm socket") | Pixel Buds (2020), A-Series |

With neither listed, the app falls back to Maestro; PairFree uses the model the name gives, else Maestro. Both carry
the same messages (section 4). The earbuds also have Google's Fast Pair message stream (its own RFCOMM service): the
battery and finding the earbuds go there too, but Fast Pair's noise-control write needs a MAC from the account key
Google Play services holds, so PairFree uses Maestro's instead (OpenControl section 4.1).

PairFree lists a paired device as Pixel Buds by either service, else by "Pixel" in the name (data/identify.json);
"Pixel Watch" is not ours. pbpctrl also checks the Class of Device (0x240404 Pro, 0x244404 Pro 2).

## 2. Frames

### 2.1 Maestro (Pro, Pro 2, 2a)

Pigweed's pw_hdlc UI frames (pbpctrl):

`7E` · address · control `03` · data · CRC-32 · `7E`

- The address is a varint whose bytes carry seven bits each from the lowest, shifted left one, the last byte with bit
  0 set. It names the peers: source << 6 | target << 10, four bits each (host 1, case 2, left 3 and right 4 Bluetooth
  core, Maestro A 10, Maestro B 13).
- The CRC is CRC-32 (IEEE, reflected) over address, control and data, little-endian.
- `7D` escapes `7D` and `7E`: `7D` then the byte xor `20`. The service id holds a `7E`, so every frame has an escape.

The data is a pw_rpc packet (`pw.rpc.packet.RpcPacket`): 1 type (0 request, 1 response, 5 server error, 7 server
stream), 2 channel id, 3 service id (fixed32), 4 method id (fixed32), 5 payload, 6 status, 7 call id. Ids are pw_rpc's
65599 hash of the names: the length, plus each character times 65599 to the power of its position plus one (32-bit).
`maestro_pw.Maestro` hashes to `7EDE71EA` and `WriteSetting` to `9E8C9A1D`, the ids OpenControl saw a Pro 2 receive.

The phone reaches the earbuds on one of six channels (pbpctrl): 18, 19, 21 (Maestro A to the case, left, right),
23, 24, 26 (Maestro B to the same). The frame's address is the channel's pair: channel 18 is `00 2B`. pbpctrl sends
GetSoftwareInfo on each with call id `FFFFFFFF` and keeps the one that answers; PairFree does the same, in that order.

Google's app sends no GetSoftwareInfo request. `gnf.i()` opens a pending unary call on each of the four bud channels
(Maestro A and B to the left and right core: 19, 21, 24, 26), and `gkn.b()` calls it before connecting; no request
bytes go out. The Buds send their unsolicited GetSoftwareInfo response (call id `FFFFFFFF`) 22–102 ms after the
RFCOMM connection (OpenControl CAP-059), and `gnd.c` logs "SoftwareInfo received from %d". The responding core becomes
the primary route ("Update primary to %d") unless the response's field 6 is set (not-primary; `gnd.c` returns before
setting the route). Every later Maestro request goes to the primary route: OpenControl's 117 logs have no request on
the case channels 18/23, its 80 logs have 0 GetSoftwareInfo requests to 295 responses, and a fresh client needs no
opening request (its first request is ReadSetting 4:16 after the announcement). Other calls use call id 0.

### 2.2 Plain frames (2020, A-Series)

The app's own reader and writer (grp): group (1 byte), code (1 byte), length (2 bytes, big-endian), payload. No
checksum, no start byte; a length over 1024 from the earbuds is out of step. Handlers are registered per group (gjh;
grd for the 2020 model, gsb for the A-Series):

| Group | What |
|---|---|
| 135 | device and settings (section 4) |
| 136 | usage statistics (KPI events, gsh): never needed |
| 130 | firmware-update debug (2020) |
| 5 | crash and diagnostic reports (A-Series) |
| 2 | firmware update (gny): codes 1, 5, 7, 8, 13 |

The app's callers name the group plus one (gjv.m sends `i - 1`); the wire has 135.

## 3. Connecting

Maestro (Google's app: `gnf`, `gnd`, `gkn`, `gok` and the Maestro handlers):
1. Before connecting, `gnf.i()` opens pending GetSoftwareInfo calls on the four bud channels and sends no request (section 2.1); the Buds' unsolicited response sets the primary route unless field 6 is set (`gnd.c`).
2. On the primary route: SubscribeToSettingsChanges, SubscribeRuntimeInfo, GetHardwareInfo and SetWallclock (payload `1:<epoch ms>`, once per connection; OpenControl CAP-079), then ReadSetting for fields 1 to 38 except 6, 8, 9, 10, 14, 20 and 33 (`gok.a`).

PairFree opens instead with GetSoftwareInfo sent on each of the six channels (18, 19, 21, 23, 24, 26): the first channel to answer is used from then on, without checking field 6 or following a later announcement. There it sends GetHardwareInfo, SubscribeRuntimeInfo, SubscribeToSettingsChanges and ReadSetting for its 18 shown fields. It sends no SetWallclock.

The battery, the placement and every change made on the earbuds or in Google's app then stream.

Noise mode: Google's app builds one `WriteSetting 4:{13:mode}` (`goa.a`, which logs "update anc state: %s"; its callers are `hub`, `idb` and `gfv`) and queues it on `gpa`; `gok` and `gnu` have no other writer of field 13. OpenControl verified `WriteSetting 4:{13:n}` on a Pro 2: 18 of 22 and 22 of 26 writes answered RESPONSE OK, each pushed back as `13 = n` on both bud channels within 0.15 s, and 4 answered FAILED_PRECONDITION with no bud worn; with in-ear detection off it is accepted with no bud worn. WriteSetting 4:{13:n} is absent from all 96 older captured logs (0 of 96); the official app's older captures changed the mode over Fast Pair's Message Stream (`08 12` on DLCI 0x04). PairFree sends the same single `WriteSetting 4:{13:n}` on its working channel and reads field 13 back 3 s later.

Plain frames (gpp, gpd, gpe): code 4, empty, when the channel opens; the earbuds send their software, hardware and
runtime info. Then a read of each setting (the 2020 model's 1 to 12, the A-Series' 1, 3, 5, 7, 8, 10 to 14), the
setup-finished one first. A write is code 9, followed at once by a read of the same field.

PairFree sends one message at a time, waiting up to 1 s for a reply where one comes, and 40 ms between them.

## 4. Messages

The same messages travel both transports; Maestro wraps them in RPC calls, the plain frames send them as group 135
codes.

| Maestro method | Plain code | Message | Fields |
|---|---|---|---|
| GetSoftwareInfo | 2 (from the earbuds) | software info (sgu) | 4 (or 3): 1 case, 2 right, 3 left, each {1, 2 version string}. Field order from pbpctrl. |
| GetHardwareInfo | 5 (from the earbuds) | hardware info (sgo) | 1 device type (section 7), 2 SKU, 4/7 serial numbers (never kept), 5/6 hardware versions |
| SubscribeRuntimeInfo | 6 (from the earbuds) | runtime info (sgr) | 6 (or 4) battery: 1 case, 2 left, 3 right, each {1 level %, 2 state: 1 not charging, 2 charging}; 7 (or 5) in the case: 1 right, 2 left. Order from pbpctrl. |
| ReadSetting | 8 (to the earbuds) | read (sgq) | the field's number, in the family's slot |
| WriteSetting | 9 (to the earbuds) | write (sgv) | the family's settings message, in its slot, with one field set |
| ReadSetting's reply, SubscribeToSettingsChanges | 10 (from the earbuds) | setting value (sgt) | as the write |
| SubscribeToOobeActions | 11 (from the earbuds) | setup gesture (sgp) | not used by PairFree |

The slots: 1 common (sfl: 1 setup mode), 2 the 2020 model's settings (shi), 3 the A-Series' (shn), 4 the Allegro
settings of the Pro, Pro 2 and 2a (sff), 5 another (shp). Maestro answers a read of a setting the earbuds lack with a
non-zero status (pbpctrl: 2); the plain frames, as far as the app shows, not at all.

## 5. Settings

`data/pixel/commands.json` holds each field, its type and the row PairFree shows; the app's settings writer
interface (gnv) has one method per setting, implemented for each family (gok for Allegro, gpd for the 2020 model, gpe
for the A-Series), which ties the three numberings together. never: PairFree never writes it.

### 5.1 Allegro: Pixel Buds Pro, Pro 2, 2a (sff, a 39-way oneof)

| Field | Type | Setting | PairFree |
|---|---|---|---|
| 1 | bool | automatic updates | never |
| 2 | bool | in-ear detection | Device |
| 3 | bool | setup finished | never |
| 4 | bool | gestures (touch controls on) | Controls |
| 5 | bool | diagnostics | never |
| 6 | bool | setup mode | never |
| 7 | message | press and hold: 1 left, 2 right, each {4: {1: action}} | Controls |
| 8, 9, 10 | bool, enum, enum | (9, 10: noise state per earbud count; the app never writes them) | — |
| 11 | bool | multipoint | Device |
| 12 | message | the modes press and hold steps through: 1 noise cancelling, 2 off, 3 transparency, 4 adaptive; the app keeps two on | Controls |
| 13 | enum | noise control: 1 off, 2 noise cancelling, 3 transparency, 4 adaptive | Home |
| 14 | bool | ear tip seal test | never (section 9) |
| 15 | bool | volume EQ | Sound |
| 16 | message | the EQ in use (section 6) | Sound |
| 17 | sint32 | balance, -100 (left) to 100 (right) | Sound |
| 18 | message | the user's saved EQ ("Last saved") | Sound |
| 19 | bool | mono audio | Sound |
| 21 | bool | volume level notifications | Device |
| 22 | bool | conversation detection (the app's "speech detection") | Sound |
| 27 | bool | case sounds: other alerts | Device |
| 28 | bool | case sounds: earbud returned | Device |
| 29 | enum | head gestures: 1 off, 2 on | Controls |
| 32 | bool | an automatic test (CATEGORY_RV_BLOCK_AUTO_TEST) | never |
| 34 | bool | the "phone booth" state, synced by the app | — |
| 36 | bool | sleep mode (follows a Pixel Watch) | — (section 9) |
| 37 | message | noise control during Live Translate: {1 on} | Device |
| 38 | bool | tap to mute during calls | Controls |
| 20, 23–26, 30, 31, 33, 35, 39 | | not named by the app's code | — |

The app's balance slider also turns mono on past ±50; PairFree writes the balance alone.

Press and hold's actions (gtp, mapped to the wire by gqd): 1 check notifications, 2 previous, 3 next, 4 play/pause
(pbpctrl), 5 noise control, 6 digital assistant, 7 Live Translate. The app offers noise control, the digital assistant
and Live Translate (iaw, hng, guy) and writes one side at a time. Translate, Duo and a playlist take a byte form in
the action's field 2 instead (`01 v 00`: v 1 Translate, 2 Duo, 4 a playlist); the app no longer offers them, and
PairFree shows them as set in Google's app.

### 5.2 Pixel Buds (2020) (shi)

| Field | Type | Setting | PairFree |
|---|---|---|---|
| 1 | bool | in-ear detection | Device |
| 2, 3, 7 | bool | read by the app, never written | — |
| 4 | message | touch actions, two slots per earbud (1 left, 2 right, each {1 slot one, 2 slot two}) | — (below) |
| 5 | bool | Adaptive Sound (the app's "noise detection") | Sound |
| 6 | bool | sharing detection ("shared mode"); needs in-ear detection | Device |
| 8 | bool | setup finished | never |
| 9 | message | attention alerts: 1 on, 2 a baby crying, 3 a dog barking, 4 sirens | Sound |
| 10 | bool | diagnostics | never |
| 11 | bool | gestures (touch controls on) | Controls |
| 12 | enum | the EQ: 0 default, 1 bass boost | Sound |

The app writes an alert sound with the alerts on ({1 on, n: value}) and turning them off as {1 off}. Its touch screen
writes only the Pro family's press and hold; the 2020 model's two slots are written only with what is already there,
so PairFree, which offers only what Google's app offers, leaves them alone.

### 5.3 A-Series (shn)

| Field | Type | Setting | PairFree |
|---|---|---|---|
| 1 | bool | in-ear detection | Device |
| 3, 7 | bool | read by the app, never written | — |
| 5 | bool | Adaptive Sound | Sound |
| 8 | bool | setup finished | never |
| 10 | bool | diagnostics | never |
| 11 | bool | gestures | Controls |
| 12 | enum | the EQ: 0 default, 1 bass boost | Sound |
| 13 | bool | loudness compensation | Sound |
| 14 | int32 | the bass level: the app's slider runs from -1 to 4 and sends its value plus 1 | Sound |

## 6. The EQ (Allegro fields 16 and 18)

Five floats, 1 low bass, 2 bass, 3 mid, 4 treble, 5 upper treble, in dB from -6 to 6 (the app's user_eq_range 12);
the app's sliders move in 0.5 dB steps (user_eq_increment). OpenControl saw the five-float write on a Pro 2 and
confirmed the band order. A preset is written as its curve (gol), so presets and the user's curve are the same
write. Google's presets (gol, and its EQ function's own description):

| Preset | Low bass | Bass | Mid | Treble | Upper treble |
|---|---|---|---|---|---|
| Default | 0 | 0 | 0 | 0 | 0 |
| Heavy bass | 5 | 3 | 0 | 0 | 0 |
| Light bass | -5 | -1.5 | 0 | 0 | 0 |
| Balanced | -3.5 | 0.5 | 1 | -1 | 2.5 |
| Vocal boost | -1 | 0 | 4 | 2 | 0 |
| Clarity | -2 | 0 | 2 | 3 | 5 |

Field 18 is the curve the user saved, Google's "Last saved". PairFree's EQ screen moves in half dB (0.12.0), the app's own step, so a curve from Google's app shows as it is; presets go out exactly. The app names the bands,
not their frequencies.

## 7. Models and features

The device type (hardware info field 1) names the model (ifw, and OpenControl's reading of the code names):

| Type | Code name | Model | Family | Transport |
|---|---|---|---|---|
| 1 | Presto | Pixel Buds (the app's default name; by elimination the 2020 model) | Presto | plain |
| 2 | Stretto | Pixel Buds A-Series | Stretto | plain |
| 4, 5 | Allegro | Pixel Buds Pro | Allegro | Maestro |
| 6 | Largo | Pixel Buds Pro 2 | Allegro | Maestro |
| 9 | AG12AG22 | Pixel Buds 2a | Allegro | Maestro |

The app bundles a feature list per device type with each feature's minimum firmware, as the default of the flag
`MaestroDeviceConfig__all_devices_configs` (devices.json `features`; pmv, read with gxl). Its feature ids have no names
in the code; a few can be placed by where the app checks them (31 press and hold's Live Translate option, 41 and 32
Live Translate, 42 the digital assistant, 24 cleaning reminders), the rest not. PairFree does not need them: the
earbuds answer only for what they have. Adaptive noise control is offered on the Pro 2, and on any model that reports
the adaptive state.

## 8. Never sent

Group 2, 5, 130 and 136 frames on the plain transport (firmware update, crash reports, update debug, statistics);
firmware update on Maestro; and writes of automatic updates, setup finished, setup mode, diagnostics, the seal test
and the automatic test. `PixelSession.allowed` checks every message.

## 9. Left out, and why

- **Finding the earbuds** goes through Fast Pair's message stream, a second channel PairFree does not open.
- **The ear tip seal test** is built (2026-11-10, read from the app's `gxc`, `gxb` and the flag defaults): the RPC service `maestro_pw.EartipFitTest` on each earbud's own channel (the working channel's source to `left_bt_core`, then `right_bt_core`: channels 19 and 21 when the working channel uses Maestro A (18, 19 or 21), 24 and 26 on Maestro B). `SubscribeToResults` (server stream) then `StartTest` (empty), result `{1: fit float, 2: noise float}`, `EndTest` (empty). Verdict as the app's `gxc.l`: the fit is good when 80 < fit <= 200 and the noise is 0 to the limit (20; 40 on device types 6, 9 and 12); 255 or more in either is a failed run. Allegro field 14 (`seal_test`) is a different, settings-side flag and stays never-sent. Only invented replies test it; `data/pixel/commands.json` `maestro.fit_test` holds the numbers.
- **Find my device** is Google Play services': the app's `FmdWorker` binds Play services' Find My Device proxy
  (`com.google.android.gms.nearby.discovery.fastpair.ACTION_BIND_FMD_PROXY`, open only to Google's apps) to pass on
  the user's consent, and ringing goes over the Fast Pair message stream with the account key Play services holds. No
  new permission would reach it, so PairFree offers a row that opens Google's Find Hub
  (`https://www.google.com/android/find`) and sends nothing to the earbuds (owner, 2026-11-04).
- **Spatial audio and head tracking** are Android's own settings (the app calls `Spatializer`), which only system
  apps may change.
- **Sleep mode** (36) follows a Pixel Watch's sleep state, which the app syncs from the watch.
- **The experimental features** ("Feature A", which needs LE Audio) and the phone booth state (34): not named well
  enough to show.
- **The Dosimeter, HeadGesture, Multipoint and JitterBuffer services** (hearing exposure, head gesture events,
  forcing a multipoint switch, buffering): not settings.

## 10. Open questions

- Everything here, on real earbuds with PairFree; above all the plain transport of the 2020 model and the A-Series,
  which no recording shows: whether the earbuds send their info after code 4, and how they answer a read they lack.
- Which device type 5 is (the app names it Pixel Buds Pro and treats it as type 4).
- The battery's and firmware's order of left, right and case (pbpctrl's, which this follows, says the firmware's
  "might not be correct").
- Whether another app holding the Maestro channel (Google's own, or Play services) keeps PairFree out. On Android 17 OpenControl saw a second RFCOMM connect to an open server channel refused by the stack ("already at opened state"), with both sockets closed, 15 of 15 times on the Message Stream's server channel 2 (DLCI 0x04). Whether the same rule reaches Maestro's server channel 1 (DLCI 0x02) was never seen in its captures; the Maestro channel was never contended there. A Pixel Buds 2a report with drops (issue #378) does not tell a stack close from the Buds' own close.
- Whether PairFree's opening (GetSoftwareInfo requests on all six channels, including the case channels 18 and 23, the first answer kept and no re-homing) keeps the channel open where the app's (no request, waits for the Buds' unsolicited announcement, primary route from its core, ignores field 6-set answers) does. No capture of a Pixel Buds 2a or of PairFree on a phone shows this.
- Whether a Buds-initiated close looks different in PairFree's reports from a socket closed by the Android stack: the Buds send `DISC` on MAESTRO when the hosting bud enters the case or leaves the ear (ACL still up; OpenControl CAP-066, CAP-070, CAP-072), or the ACL drops with reason 0x13 with both buds docked; PairFree's connection report prints only "closed after N s (X bytes sent, Y received)": Conversation catches the read's `channel closed` IOException and EarbudsConnection records no close reason.
- The settings fields the app never names (section 5.1).

## 11. The original Pixel Buds (2017, "Bisto Apollo")

Not controllable by PairFree, and nothing is sent to them. Issue #379 (PairFree 0.24.0, a Pixel 6 on Android 17) is a pair of the first-generation earbuds, the ones with the cord between them. They carry the 2020 model's Bluetooth name, "Pixel Buds", so the name gave them device type 1 and the plain frames' channel `3a046f6d-...`, which they refuse (two "read failed" at once). Besides the audio, hands-free and media services (`1108`, `110b`, `110e`, `111e`) they list three of their own: `1949e969-995a-412b-a0c4-122368f4fa04`, `81c2e72a-0591-443e-a1ff-05f988593351` and `f8d1fbe4-7966-4334-8024-ff96c9330e15`. `PixelModels.isFirstGeneration` takes all three together (either byte order), with neither control service of sections 2.1 and 2.2, as the 2017 pair; `PixelSpec.paired` then returns null, so the earbuds drop to "Missing your earbuds?" and its report instead of a channel that cannot open. The three services are held in `data/pixel/commands.json` (`first_generation`).

Google ran these earbuds from the Google app's headphone settings (code name Bisto, the earbuds Apollo), not from the Pixel Buds app, which does not know them (its device-type table starts at the 2020 model).

blocked: the transport, framing and commands are in no file PairFree holds; checked: Google app 8.10.22.16 (x86, APKMirror, signed by Google's Android platform key, SHA-256 of the file `2a267df9...94d90`), whole, with jadx (30,444 classes, 4 dex files) and its manifest, resources and native libraries. It holds none of the three UUIDs, no Bluetooth socket or GATT code at all, and no class implementing the "bisto" work interface (`search.core.work.m.a`; only its proxy `m.a.a` and four `WorkProxy` stubs that forward an `Intent` to a worker the APK does not contain). What it does hold about the earbuds is server flags and event names: `Bisto__apollo_configurable_double_tap` (the double-tap customisation is a server flag), `Bisto__apollo_ota_system_url`, `_version` and `_minimum_system_version` (firmware update: never sent), the `com.google.android.apps.gsa.bisto.MAGIC_PAIR` broadcast, and Assistant query triggers (`QueryTriggerType.BISTO`). Its `VENDOR_SPECIFIC_HEADSET_EVENT` receiver with company id 224 belongs to Android Auto's vehicle integration. The Pixel Buds app 1.0.990706425 does not hold the three UUIDs either, and no open-source project describes the 2017 earbuds' protocol.

What would settle it (the registry item `pixel-buds-gen1-socket-fails`): a build of the Google app (or the module or app it delegates the "bisto" work to) that holds the worker, searched for a class implementing `search.core.work.m.a`, `UUID.fromString` of the three services and the RFCOMM or GATT calls; or a Bluetooth HCI snoop log of Google's app controlling the earbuds. From the public support pages the earbuds' settings are the double-tap actions (check notifications, next track), battery, connection status, firmware version and serial numbers, the tutorials, and a reset with a 40 s case-button hold, which would never be sent; the values are not known.
