# Yandex Drops: the Bluetooth protocol

Vendor: **Yandex** (Яндекс). Product: **Yandex Drops** (Яндекс Дропс) wireless earbuds.
App read: **Яндекс Алиса** (`com.yandex.aliceapp`, version 26.33.0.universal, versionCode 263303155),
pulled from the reporter's own phone. All statements below are from that app's code; nothing was sent to
any device and no Bluetooth session was opened.

Evidence is named as the class and method where the fact was read (`defpackage` classes are R8-renamed;
the names are stable for this build only). The app's own log strings (`GattSetupHelper`, `GattCommandManager`,
`ResponseManager`, `IotGattCallback`, `cherry_*` analytics events) are quoted where they helped.

## 1. What this protocol is

It is **not** a maker of another chip family (no GAIA, no Airoha RACE, no BMAP). It is Yandex's own
**protobuf-over-GATT** protocol, called **cherry** inside the app (`com.yandex.cherry.lib.bluetooth...`),
and two more families of the same app that share the envelope: **nota** (Yandex's own wearable voice-recorder pin, a different product, section 2b) and **monocle** (section 2b). `quark` is the name of monocle's second channel, not a device.

- Every request is a serialised `satelite.Protocol.Request` protobuf.
- Every reply and every notification is a serialised `satelite.Protocol.Response` protobuf.
- Settings travel as typed **properties** (`satelite.Props.DeviceState`, 13 property types), read with
  `GetProp`, written with `SetProp`, and pushed by the device as `PropUpdateNotification`.
- Actions (play/pause, find my earbuds, time sync, OTA, …) travel as `satelite.action.ActionRequest`
  inside the same `Request` envelope.
- After an optional authentication handshake the requests carry a 16-byte HMAC in `Request.mac` (field 100).

PairFree has no family like this, so a new `Talk` is needed; nothing can be reused from GAIA, RACE or the
brand serial protocols except the general GATT plumbing.

## 2. GATT layout

The app finds its product by **BLE advertisement manufacturer data**, not by name: `defpackage.fhf`
(`onScanResult`) accepts a scan result only when the advertisement has manufacturer-specific data for
**company id 2309 (0x0905)** and the first byte of that data maps to `cherry` (23 / 0x17) or
`blueberry` (41 / 0x29) in `defpackage.exl`. `defpackage.kn3` is the full Yandex device-type table behind
that byte (yandexstation 1, cherry 23, nota 36, monocle 37, blueberry 41, …).

After connecting, the app talks over three GATT services. The mapping is built in `defpackage.zap.h`,
which returns a pair of *(characteristic, service)* for a protocol family and channel version; the caller
`defpackage.y2d` checks the write property on the first and the notify/indicate property on the second.

| Channel | Service | Characteristic | Direction | Evidence |
|---|---|---|---|---|
| state (protobuf) | `14bfa8af-f184-4487-ba10-c23450958a95` | `14bfa8af-f184-4487-ba10-c23450958a96` | write | `zap.h`, `d1d.c`, `c3d.e` |
| state (protobuf) | `14bfa8af-f184-4487-ba10-c23450958a95` | `14bfa8af-f184-4487-ba10-c23450958a97` | notify | `qff.onCharacteristicChanged` (`cherry_state`), `a3d.a` |
| audio | `65786365-6c70-6f69-6e74-2e636f820000` | `65786365-…-2e636f820004` | write | `d1d.c` via `c3d.c`, `zap.h` |
| audio | `65786365-6c70-6f69-6e74-2e636f820000` | `65786365-…-2e636f820003` | notify | `qff` (`c3d.b` → `o12.a`) |
| metrics | `664578b6-c390-42d8-956e-c1ae8b646436` | `ea85aa00-e701-4d5d-96b9-f38ae3d7ee16` | notify | `qff` (`c3d.h` → `nj6.e`), `zap.h` |
| metrics | `664578b6-c390-42d8-956e-c1ae8b646436` | `ea85aa00-e701-4d5d-96b9-f38ae3d7ee17` | write | `zap.h`, `d1d.c` via `c3d.i` |

Two transports of the app are in this table. The newer one maps a channel to its characteristics in `zap.h` (family and channel enums `pzq` and `i1r`); for the cherry and blueberry families it returns a pair for the **state channel only** and rejects the others with "Cherry connection supports only the state channel". The rows for the audio and metrics services are the older `c3d` connection helper's, which `d1d` still writes the heartbeat and metrics frames through (section 9); none of them is a setting. PairFree opens the state service only.

The three service UUIDs are exactly the three in the PairFree device report for Yandex Дропс (issue #249,
which lists SDP services), which is independent confirmation that this is the protocol the earbuds speak.
The capture below shows them in the earbuds' SDP records over BR/EDR.
Notifications for the state channel are enabled on `…8a97` by writing the standard CCCD
(`00002902-0000-1000-8000-00805f9b34fb`) in `a3d.b`, which also enables `…0003` and `ea85aa00-…ee16`.

There is no pairing requirement visible in this path: the app connects, discovers services, enables
notifications, and starts writing. Classic Bluetooth (A2DP/HFP) is the audio side only and carries no
control traffic.

## 2a. What the HCI capture shows (2026-12-14)

A btsnoop capture of the official app on the reporter's phone, with the Drops connected and the noise mode
switched through the app's own buttons, confirms the transport and answers the questions the code left open.

- **The state GATT service is exposed over BR/EDR, not LE.** The earbuds' SDP records carry
  `14bfa8af-f184-4487-ba10-c23450958a95` with L2CAP PSM `0x001F` (GATT over BR/EDR, the service list in the
  #249 report is the SDP one), and the app connects the GATT with transport BR/EDR: the enum `defpackage.p1d`
  is AUTO 0, BREDR 1, LE 2, and `defpackage.fb0` passes that number to `connectGatt`. No LE connection to the
  earbuds was made; the LE advertising reports are only the scan filter's input (manufacturer data 0x0905).
- **ATT channel:** host CID `0x004B`, device CID `0x0144`. The state characteristic's value handle is
  `0x000D` for writes and `0x000A` for notifications. Writes are ATT Write Commands (`0x52`, no response);
  notifications are Handle Value Notifications (`0x1B`). Every value carries the frame byte: writes were
  `00` + `Protocol.Request`, notifications `00` + `Protocol.Response`.
  A connection after the phone forgot and re-paired the Drops shows the service discovery: declaration
  handle `0x0009` is `…8a97` with properties `0x10` (notify), value handle `0x000A`; declaration handle
  `0x000C` is `…8a96` with properties `0x0C` (write, write without response), value handle `0x000D`.
- **No authentication is used by this firmware.** The app sent plain `GetProp{all}`, `GetProp{types}` and
  `SetProp`; the earbuds answered plain `get_prop_response`, `action_response`, `log_report` and
  `activation_response`. No response carried `auth_required` (field 16) or `session_start_response` (field 15);
  no request carried `request_id` (14) or `mac` (100). The NOTA session is not needed.
- **Observed writes, without the frame byte:** `12 02 10 01` (GetProp all); `12 0B 0A 09 04 02 0B 01 05 08 03 06 09`
  (GetProp the nine types); `1A 06 0A 04 12 02 08 02`, `…08 03`, `…08 01` (noise mode On, Transparent, Off);
  `1A140A1222101A0E6F70716A6C6B67666974686E6D65` (SetProp AiVoice keywords 111,112,113,106,108,107,103,102,105,116,104,110,109,101 — the
  fast-command configuration). TimeSync, Log and Activation requests appear too. The frame byte `00` goes
  before each.
- The noise-mode writes went through the app's own buttons (Активно, Прозрачно, Выключено), and the device
  accepted them: the plain mode is enough to change the setting.

## 2b. The other families in the same app (nota, monocle, blueberry)

`defpackage.zap.h` is the one place that names every family's services, so it settles which channel belongs to which family (checked 2026-12-15 against `pzq`: MONOCLE 0, MONOCLE_LITE 1, NOTA 2, CHERRY 3, BLUEBERRY 4; `i1r` channels AUDIO 0, STATE 1, METRICA 2, QUARK 3; `h1r` WRITE 0, NOTIFY 1):

| Family | State service | Other channels in `zap.h` |
|---|---|---|
| cherry (Yandex Drops), blueberry | `14bfa8af-f184-4487-ba10-c23450958a95` (write `...a96`, notify `...a97`) | none ("Cherry connection supports only the state channel") |
| monocle, monocle lite | the same state service | quark: service `BAAAAAAD-C0DE-FACE-DEAD-BEEFCAFE1234`, write `...1337`, notify `...1248`; audio and metrica rejected ("monocle doesn't support audio protocol channel") |
| nota | the same state service | audio: service `b902d70e-9ddf-4454-bf5f-a251294ce190`, write `...ce192`, notify `...ce191` (this is an **audio** channel, not the state channel); metrica: service `664578b6-c390-42d8-956e-c1ae8b646436`, write `ea85aa00-e701-4d5d-96b9-f38ae3d7ee17`, notify `...ee16` |

`DeviceInfo.platform` (`it8`) names the family the device reports once it is connected: UnknownPlatform 0, Cherry 23, Nota 36, Monocle 37, MonocleLite 40, Blueberry 41. The device-type byte of the advertisement (`kn3`, 39 types) is the same numbering.

- **Nota is the "Yandex Pin"**, a wearable voice recorder (`nota_*` strings: battery, find device, play sound, firmware, "Jeeves" requests), on Bluetooth LE (`fqj` opens it with the LE default; the cherry path in `pf` uses BR/EDR). It is the only family that authenticates (section 7). Binding it to an account needs an owner certificate the app downloads from Yandex's server (`msk`, path `nota/v1/owner_certificate`; errors "Nota rejected owner binding", "Account has no access to the Nota device"). That is server authentication, which PairFree never performs: blocked, see the registry item `yandex-nota`.
- **Monocle** has an enum entry, the channel mapping above, a platform value and one log line ("Successfully registered monocle device", `wes`); the app holds no product name, string, screen or control for it. PairFree's session speaks the state service, so a monocle that lists the same service gets the same property reads; nothing is built for it beyond that.
- **Blueberry** (advertisement byte 41, platform 41) takes the cherry path (`exl`, `fhf`, `zap.h`): the same messages. Which retail product it is, the app does not say.

## 3. Framing

The state channel carries one protobuf message per write, wrapped in a one-byte frame type
(`defpackage.och.i`, called from `defpackage.y2d.a` with the negotiated MTU):

| First byte | Meaning | Rest of the write |
|---|---|---|
| `00` | the whole message follows | the serialised `Protocol.Request` |
| `01` | first fragment of a longer message | 4-byte **big-endian** total length, then the first fragment |
| (none) | continuation of the fragment started by an `01` write | the next bytes of the message |

If the message fits in `MTU - 1` bytes the app always uses the `00` form; only longer messages are
fragmented. The app asks for **MTU 517** (`defpackage.vn3`, `requestMtu(517)`); the older writer in
`defpackage.d1d` sends the `00`-prefixed whole message without any fragmentation, so a device that runs
the older stack must accept at least the messages it is sent (all of them are short: the longest is a
`SetProp` with an equalizer curve).

Notifications use the same framing in the other direction. `defpackage.q1q.c` reads the first byte: on
`00` it parses the rest of the value as `satelite.Protocol.Response` (`q1q.b`); on `01` it takes the next
4 bytes as the big-endian total length and starts a buffer (`q1q.a`), and later values (any other first
byte) are appended until the length is filled. The capture shows only the `00` form, and a notification of
a long `get_prop_response` (about 700 bytes) arrived whole.

Write type: the state writes in the capture are ATT Write Commands (`0x52`, write without response) to the
value handle `0x000D`. The app's own `d1d` writer uses the default write type; the newer transport's
`y2d` writes each chunk of the `00`/`01` frame. The metrics channel uses write without response (`d1d.c`,
the `r0d` branch sets write type 1).

## 4. Envelope

`satelite.Protocol.Request`:

| Field | Number | Type | Meaning |
|---|---|---|---|
| `get_props_info_request` | 1 | message | which properties exist and their meta |
| `get_prop_request` | 2 | message | read properties |
| `set_prop_request` | 3 | message | write properties |
| `ota_request` | 5 | message | firmware update |
| `activation_request` | 6 | message | device validation / activation |
| `log_request` | 7 | message | crash dumps and logging switches |
| `action_request` | 8 | message | play/pause/find/volume/time sync/… |
| `get_hardware_request` | 9 | message | hardware parameters |
| `set_hardware_request` | 10 | message | hardware parameters |
| `session_start_request` | 11 | message | start the authenticated session |
| `factory_request` | 13 | message | factory/service commands |
| `request_id` | 14 | int32 | sequence number, replies echo it |
| `mac` | 100 | bytes | 16-byte HMAC once the session is authenticated |

`satelite.Protocol.Response` mirrors it: `get_props_info_response` 1, `get_prop_response` 2,
`set_prop_response` 3, `prop_notification` 4, `ota_response` 5, `activation_response` 6, `log_report` 7,
`action_response` 8, `ancs_notification` 9, `get_hardware_response` 10, `set_hardware_response` 11,
`event` 12, `factory_response` 13, `request_id` 14, `session_start_response` 15, `auth_required` 16,
`mac` 100.

`request_id` is assigned by the session object (`defpackage.ghg.R`: the counter starts at 1 and is
incremented per request) and the reply's `request_id` is what matches it (`defpackage.d2s`,
`defpackage.l4h`).

## 5. Properties: how settings are read and written

- `GetPropRequest` (field 1 = repeated `types`, field 2 = `all`): `all: true` asks for every supported
  property; otherwise the list names the property types wanted.
- `GetPropResponse` (field 1 = `values` of type `DeviceState`).
- `SetPropRequest` (field 1 = `values` of type `DeviceState`): only the properties present are written.
- `SetPropResponse` (field 1 = repeated `SetPropStatus`, field 2 = the resulting `DeviceState`).
  `SetPropStatus` is per property type: field 1 = type, field 2 = status.
- `PropUpdateNotification` (field 1 = `values`): the device pushes changed properties without a request.

Property types (`satelite.Props.DeviceState` field numbers, identical in `GetPropRequest.types`):

| Number | Property | Message |
|---|---|---|
| 1 | Battery | `satelite.prop.Battery.BatteryValue` |
| 2 | Anc | `satelite.prop.Anc.AncValue` |
| 3 | Equalizer | `satelite.prop.Equalizer.EqualizerValue` |
| 4 | AiVoice | `satelite.prop.AiVoice.AiVoiceValue` |
| 5 | DeviceInfo | `satelite.prop.DeviceInfo.DeviceInfoValue` |
| 6 | Gestures | `satelite.prop.Gestures.GesturesValue` |
| 7 | BluetoothDevices | `satelite.prop.BluetoothDevices.BluetoothDevicesValue` |
| 8 | EarDetect | `satelite.prop.EarDetect.EarDetectValue` |
| 9 | Multipoint | `satelite.prop.Multipoint.MultipointValue` |
| 10 | Volume | `satelite.prop.MusicVolume.VolumeValue` |
| 11 | AudioStorageInfo | `satelite.prop.StorageInfo.AudioStorageInfoValue` |
| 12 | Speaker | `satelite.prop.Speaker.SpeakerValue` |
| 13 | Security | `satelite.prop.Security.SecurityValue` |

The per-property byte layouts are in `settings.md`; the values in `controls.json`.

## 6. Actions

`satelite.action.ActionRequest` is a oneof; the field number is the action's identity:

| Field | Action | Request fields | Response fields |
|---|---|---|---|
| 1 | Play | — | result 1 |
| 2 | Pause | — | result 1 |
| 3 | Forward | — | result 1 |
| 4 | Backward | — | result 1 |
| 5 | ResetToDefault | `to_default` 1 (bool) | result 1 |
| 6 | AnswerCall | — | result 1 |
| 7 | HangCall | — | result 1 |
| 8 | AssistantPlay | `action` 1 (enum) | result 1 |
| 9 | FindEarphone | `find_earphone` 1 (enum: FindBoth 0, FindLeft 1, FindRight 2, FindMain 3) | result 1 |
| 10 | PhoneCall | `number` 1 (string) | result 1 |
| 11 | GetEarSensorData | `side` 1 | result 1, side 2, ph3_diff 3, ph4_diff 4, ph3_cal 5, ph4_cal 6 |
| 12 | SetVolumeLevel | `volume_percent` 1 (int32) | result 1 |
| 13 | DisconnectBtDevice | `address` 1 (bytes) | result 1 |
| 14 | ConnectBtDevice | `address` 1 (bytes) | result 1 |
| 15 | ForgetBtDevice | `address` 1 (bytes) | result 1 |
| 16 | SyncQuasarConfig | `value` 1 (string) | result 1 |
| 17 | TransmitAudio | `cmd` 1 | result 1, cmd 2 |
| 18 | TimeSync | `time` 1 (int64) | result 1 |
| 19 | GetStoredAudioSegment | — | result 1, timestamp 2, size 3, state 4, failure_reason 5 |
| 20 | TransmitStoredAudio | `timestamp` 1, `cmd` 2 | result 1, timestamp 2, cmd 3, failure_reason 4 |
| 21 | RemoveStoredAudio | `timestamp` 1 | result 1, timestamp 2, failure_reason 3 |
| 22 | (TransmitStoredAudioFinish, response only) | — | — |
| 23 | ResetCaseMaxLevel | — | — |
| 24 | SwitchToShippingMode | — | — |
| 25 | GetEmbeddedAudioCount | — | result 1, count 2 |
| 26 | GetEmbeddedAudioInfo | `id` 1 | result 1, id 2, name 3 |
| 27 | PlayEmbeddedAudio | `id` 1 | result 1, id 2, name 3 |
| 28 | GetAudioConfig | — | result 1, value 2 |
| 29 | SetAudioConfig | `value` 1 | result 1, value 2 |
| 30 | RebootDevice | — | result 1 |
| 31 | TransmitStoredEvents | `cmd` 1 | result 1, cmd 2 |
| 32 | RemoveStoredEvents | — | result 1 |
| 33/34 | TransmitStoredEventsFinish / Data (response only) | — | — |

`ActionSoundPromptPlayRequest` (sound id 1) exists as a message but is not reachable through this
`ActionRequest` in this build.

**Which of these the app builds.** A search of every `defpackage` class for the generated request types (2026-12-15) finds a builder for AssistantPlay (the spotter and assistant sounds), TimeSync, the stored-audio and stored-event transfers, TransmitAudio, ResetToDefault, RemoveStoredAudio, SwitchToShippingMode, SetVolumeLevel, PhoneCall, GetStoredAudioSegment, ResetCaseMaxLevel, Play, Pause, Forward and Backward (the last four and SetVolumeLevel and PhoneCall come from the assistant's voice directives, not from a control). FindEarphone, ConnectBtDevice, DisconnectBtDevice, ForgetBtDevice, AnswerCall, HangCall, GetEarSensorData, SyncQuasarConfig, the embedded-audio actions, the audio-config pair and RebootDevice exist in the schema only: no class builds them, so the app never sends them and no reply is known. An earlier version of this package said FindEarphone was built in `d1d.c`; it is not.

Result codes (`wi`, field 1 of every response): Unknown 0, Success 1, Failure 2, InvalidState 3, InvalidValue 4.

## 7. Session and authentication (NOTA)

The app can talk to a device in two modes: **plain** and **authenticated**. It starts plain.

1. A plain request goes out as the bare `Protocol.Request`. A device that wants authentication answers
   with `Response.auth_required` (field 16); `defpackage.ghg.R` treats that as "start a session", and
   `defpackage.cij` matches the `auth_required` reply to the plain request it answers.
2. `SessionStart` (`defpackage.lnd`, the request with `request_id` 1) sends `app_key_id` (8 bytes) and
   `app_nonce` (16 random bytes).
3. The device answers `SessionStartResponse` with `status`, the echoed `app_nonce`, and `device_nonce`
   (16 bytes). The app rejects the reply if the nonce is not 16 bytes or the echo differs
   (`defpackage.lnd.R`).
4. Session key = first 16 bytes of `HMAC-SHA256(command_key, "NOTA-SESSION-K1" || device_nonce || app_nonce)`
   (`defpackage.h1s`, key derivation in `lnd.R`).
5. The session start reply itself must carry a MAC computed with that key and **salt = app_nonce**, tag
   byte `02`; `defpackage.h1s.c` verifies it before the session is accepted.
6. From then on every request is sealed: `mac = first 16 bytes of HMAC-SHA256(session_key, 0x01 || "" || body)`
   and is appended as protobuf field 100 (`defpackage.tpj.a` encodes, `defpackage.h1s.c` decodes).
7. The command and wrap keys (`command_key`, 16 bytes; `wrap_key`, 16 bytes) come from `SecurityValue`
   (`app_key_id` 1, `device_public_key` 2, `wrapped_key` 3) and the ECDH/HKDF construction in
   `defpackage.fk3`: a 32-byte ECDH secret, the 13-byte device id, a 16-byte binding nonce, and
   `AES/GCM/NoPadding` unwrapping of the 32-byte `wrapped_key` under the wrap key. The app holds no
   long-term secret for this beyond the device's own public key; the keys are per device.

**Consequence for PairFree:** the HCI capture (section 2a) shows the Drops firmware answering plain requests, so the cherry session sends plain `GetProp` and `SetProp` and builds no authenticated session. The key derivation above is the nota family's: it needs a binding the app makes with a Yandex-signed owner certificate fetched from the vendor's server (section 2b), which PairFree cannot obtain (hard rule: no vendor server). If other firmware answers `auth_required`, PairFree records it and shows it in the device report (`authentication required: true`); nothing is sent that it cannot seal. The registry item `yandex-auth-firmware` asks for the one recording that would show it.

## 8. Worked examples

All bytes are the payload written after the frame byte (`00`), so the write to `…8a96` starts with
`00` followed by the hex below.

**a. Read every property — the app's first state read.** `Request{get_prop_request:{all:true}}`:
```
12 02 10 01
```
`12` = field 2 (get_prop_request), length 2; inside, `10` = field 2 (all), `01` = true. The app's
`GetState` message object builds exactly this (`defpackage.d1d.c`).

`GetPropsInfo` (`Request{get_props_info_request:{}}`, bytes `0A 00`) is the schema's way to ask which
properties exist and with what limits, but **the app never builds it** in this build; `GetProp{all:true}`
is used instead.

**b. Read the nine properties the app asks for on connect.** `Request{get_prop_request:{types:[4,2,11,1,5,8,3,6,9]}}`:
```
12 0B 0A 09 04 02 0B 01 05 08 03 06 09
```
`12` = field 2, length 11; inside, `0A` = field 1 (types, packed repeated enum), length 9, then the
values `04 02 0B 01 05 08 03 06 09` in the order the app sends them (`defpackage.d1d.c` builds that
list for `GetStateWithoutBluetoothList`: AiVoice 4, Anc 2, AudioStorageInfo 11, Battery 1, DeviceInfo 5,
EarDetect 8, Equalizer 3, Gestures 6, Multipoint 9).

**c. Set noise control to On.** `Request{set_prop_request:{values:{anc:{mode:2}}}}`:
```
1A 06 0A 04 12 02 08 02
```
`1A` = field 3 (set_prop_request), length 6; `0A` = field 1 (values), length 4; `12` = field 2 (anc),
length 2; `08` = field 1 (mode), `02` = On.

**d. The same write with an authenticated MAC.** Body plus `A2 06 10` plus 16 bytes of HMAC:
```
1A 06 0A 04 12 02 08 02 A2 06 10 <16 bytes of HMAC-SHA256>
```
`A2 06` = field 100 (100<<3|2 = 0x322, varint `A2 06`), `10` = 16 (length), then the truncated HMAC.

## 9. The other two channels

- **Audio** (`65786365-…`): not protobuf. The app writes 6-byte little-endian frames such as
  `0x8007 0x0002 <16-bit value>` (AVRCP heartbeat) and `0x8008 0x0002 0x3A98` (audio heartbeat, 15000),
  built in `defpackage.d1d.c` from the `AvrcpHeartBeat` and `AudioHeartbeat` messages. Nothing here
  controls a setting.
- **Metrics** (`664578b6-…`): a small notify stream parsed by `defpackage.nj6.e`; the app answers with a
  metric acknowledgement. It carries no user setting.

## 10. What a reimplementation has to do

1. Match the earbuds by the state service `14bfa8af-…8a95` (PairFree's device report lists that service
   but not the advertisement manufacturer data the app itself matches on).
2. Connect, discover, enable notifications on `…8a97` (and optionally `…0003`, `ea85aa00-…ee16`).
3. Send `GetProp{all}` (and `GetPropsInfo` if the device answers it, for the supported modes and the
   equalizer band frequencies), parse `Props.DeviceState`, and keep it updated from
   `PropUpdateNotification`.
4. Write settings as `SetProp` with only the changed properties, and check `SetPropStatus` per property.
5. Handle `auth_required` with the NOTA session if the device asks for it.

## 11. What PairFree builds (2026-12-15)

`YandexSession` (`android/protocol/.../yandex/`) is one `Talk` over the state service, opened on the classic radio first and over LE next (`brands/Yandex.kt`, `GattSpec.classic`). It sends `GetProp{all}` and `GetPropsInfo` on connecting and a battery `GetProp` every 30 seconds, and accepts only a closed list of messages: the two reads (never type 13, the security key material), a `SetProp` of anc (mode 1..4), the equalizer (as many floats as the earbuds named bands), ai_voice (auto start 0..3, keywords 0 and 100..116, notify 0..2, filtering 0..3), gestures (slots 0..6), ear detection and multipoint, and one action: `TimeSync`, once, when `DeviceInfo.time_synced` says the clock is not set. A message goes out as one frame `00` + protobuf (longer than the MTU is refused); notifications are reassembled from `00` and `01` frames.

| Row | Message | Evidence |
|---|---|---|
| noise control (shared) | `SetProp{anc{mode}}`, Off 1, On 2, Transparent 3 | captured (`vectors.json`) |
| adaptive noise control | `SetProp{anc{mode 4}}`; off goes back to mode 2 | enum `tp0`; mode 4 not captured |
| Alice in the earbuds | `SetProp{ai_voice{auto_start 1 or 0, keywords as held}}` | `r4t`, `lz6.setSpotterEnabled`; not captured |
| wake phrase and five command switches | `SetProp{ai_voice{keywords}}` in the order of `yv8` | captured byte for byte |
| extra filtering, sound on a command | `SetProp{ai_voice{filtering 8 / notify 5}}` | enum names only |
| touch controls | `SetProp{gestures{left, right, enabled}}`, written whole | schema only; the app reads it (`a7d`) |
| in-ear detection, two devices at once | `SetProp{ear_detect{enabled}}`, `SetProp{multipoint{mode}}` (On 0, Off 1) | schema only |
| equalizer | `SetProp{equalizer{points}}` over the bands of `GetPropsInfo` | schema only; shown unconfirmed |
| paired devices | read only: how many and their state | schema; names and addresses are never shown or reported |

Where the earbuds' reply to any of these differs, the device report's `Last answer to a write` and `Writes the earbuds refused` lines say how (SetPropStatus per property). `authentication required: true` on its first line means the firmware wants the NOTA session (section 7): blocked: the session needs an owner certificate from the vendor's server (server authentication); checked: `msk`, `lk3`, `fk3` and the registry item `yandex-nota-pin`.

Never sent (`data/unused_ids.json`, each with what was checked): firmware (`Ota`), `Activation`, `Log`, `Factory`, `SetHardwareParam`, `ResetToDefault`, `SwitchToShippingMode`, `ResetCaseMaxLevel`, `ForgetBtDevice`, `RemoveStoredAudio`, `RemoveStoredEvents`, `PhoneCall`, `SyncQuasarConfig`, `SessionStart`.
