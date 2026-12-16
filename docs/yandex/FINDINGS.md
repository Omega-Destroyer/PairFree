# Yandex Drops research: findings

Vendor: **Yandex** (Яндекс). Product: **Yandex Drops** (Яндекс Дропс) wireless earbuds.
App read: **Яндекс Алиса**, Android package `com.yandex.aliceapp`, version **26.33.0.universal**
(versionCode **263303155**, minSdk 32, targetSdk 36). Research date: **2026-12-07**.

The APKs are the ones installed on the reporter's own phone (Xiaomi 24030PN60G, Android 16), pulled over
adb; that is the same phone that filed PairFree issue #249 with the Drops device report, so the build
read here is the build that produced the report. Nothing was captured from the earbuds, no Bluetooth
session was opened, and no vendor server was contacted.

## One paragraph

Yandex Drops speak Yandex's own **protobuf-over-GATT** protocol, called **cherry** inside the app
(`com.yandex.cherry.lib.bluetooth…`). A request is a serialised `satelite.Protocol.Request`; a reply or a
notification is a `satelite.Protocol.Response`. Settings are typed **properties** in
`satelite.Props.DeviceState` (battery, noise control, equaliser, gestures, in-ear detection, multipoint,
AI voice, volume, storage, speaker, security, device info) read with `GetProp` and written with `SetProp`;
actions (media keys, find my earbuds, volume level, time sync, OTA) sit in `satelite.action.ActionRequest`
inside the same envelope. The three GATT services are exactly the three LE services in the PairFree device
report, which confirms the identification. A write carries a one-byte frame type (`00` whole message,
`01` + 4-byte big-endian length for a fragmented one) and, once a NOTA session is established, a 16-byte
HMAC-SHA256 in `Request.mac` (field 100). This is a new protocol family for PairFree: nothing of GAIA,
Airoha, BMAP or the brand serial protocols applies.

## What is covered

- Transport: three services, six characteristics, notification enabling, write type, MTU handling and the
  two frame forms.
- Envelope: every `Protocol.Request` and `Protocol.Response` field with its number.
- Properties: all 13 types, every field with its number, type and meaning, and the enums behind the
  values that matter (noise modes, gesture actions, gesture events, multipoint, in-ear state).
- Actions: all 34 action field numbers with their request and response fields, and a Never send list.
- Session: the NOTA handshake (SessionStart, nonce echo, HMAC session key, per-request MAC, key unwrap).
- The app's labels for what it actually shows for Drops: the four noise-control modes, the three battery
  readouts and the firmware-update flow.

## What is not covered

- The audio stream itself (proprietary codec traffic), only its heartbeat frames.
- The other Yandex families in the same app: `nota` (the Yandex Pin voice recorder, authenticated through a server-issued owner certificate) and `monocle` have been read since (`PROTOCOL.md` section 2b); the Yandex speakers in the device-type table are held.
- Any per-model capability table: the app holds codenames, not marketing models, and the model catalogue
  reaches it from the server side (see `OPEN.md`).
- Whether retail firmware demands the NOTA session. The app starts plaintext and only starts the session
  when a response carries `auth_required`; no recording exists to say what the earbuds do.

## The HCI capture (2026-12-14)

One btsnoop capture of the official app with the reporter's own Drops connected answers what the code could
not. The app talks **GATT over BR/EDR** (the SDP record of `14bfa8af-…8a95` carries L2CAP PSM `0x001F`; the
app connects with transport BREDR, `defpackage.p1d`/`fb0`), uses ATT value handle `0x000D` for writes
(Write Command) and `0x000A` for notifications (Handle Value Notification), and puts the frame byte `00`
before every request and every response. **It sent plain `GetProp` and `SetProp` and the earbuds answered
plainly: no `auth_required`, no `session_start_response`, no `request_id`, no `mac`.** The noise-mode
writes `1A 06 0A 04 12 02 08 02` (On), `…08 03` (Transparent) and `…08 01` (Off) and the nine-type
`GetProp` list were seen byte for byte as the vectors give them; the AiVoice keyword write
(`SetProp{ai_voice{keywords_handle_enabled}}`) was seen too. The capture itself stays outside the package. A later capture after the phone forgot and re-paired the Drops shows the GATT discovery: value handle `0x000A` is …8a97 (notify) and `0x000D` is …8a96 (write, write without response).

## Files

| File | Contents |
|---|---|
| [PROTOCOL.md](PROTOCOL.md) | Transport, GATT layout, framing, envelope, properties, actions, the NOTA session, four worked examples, and the two other channels |
| [settings.md](settings.md) | Every property type with its fields, and the screens the app has for them |
| [models.json](../../data/yandex/research/models.json) | The Drops product and the two internal codenames the stack accepts |
| [commands.json](../../data/yandex/research/commands.json) | Every request and notification the app can send or handle, with the Never send entries marked |
| [controls.json](../../data/yandex/research/controls.json) | The controls the app offers, with its own labels, the value tables and the layout each writes |
| [routing.json](../../data/yandex/research/routing.json) | How the app finds a Drops device, and the service route PairFree should use |
| [vectors.json](../../data/yandex/research/vectors.json) | Ten frames with their inputs; six of them were observed byte for byte in the 2026-12-14 capture |
| [OPEN.md](OPEN.md) | The Never send list, what is blocked and what was checked, and what a recording would settle |

## Inputs and SHA-256

| Input file | Bytes | SHA-256 |
|---|---|---|
| `com.yandex.aliceapp-base.apk` | 59 772 721 | `a8adc231e1a33786085a585ca9f8975688ed9f2e96747f020a2da0c866e0f7c` |
| `com.yandex.aliceapp-arm64_v8a.apk` | 25 658 691 | `e56c89c81ea45af03c5c7739e9fc77df0fe81ef87f501aac79875fcff9148d74` |
| `com.yandex.aliceapp-ru.apk` | 135 863 | `2db84fce86551c1fa81e8a89307c5b3b15aec06486c9c8dc2df8a76e2f5713f3` |
| `com.yandex.aliceapp-xxxhdpi.apk` | 428 573 | `9f16259679fb7797b7d87aa67e0554010eb8c234ac2ce78b8bbc763aecde2808` |

The APKs, the decompiled tree and the raw notes stay outside this package and outside the repository.

## How it was checked

- Decompiler: jadx 1.5.7 over base + `ru` + `arm64_v8a` + `xxxhdpi`, JDK 17; 43 961 Java sources, 735
  methods jadx could not render (none of them on the paths described here).
- The `0x0905` manufacturer-data filter, the six UUIDs, the property and action field numbers, and the
  enums were read a second time in the compiled forms the app itself uses (`newMessageInfo` field
  descriptors for every protobuf class), so the layouts in `settings.md` are the schema's own numbers,
  not an inference from byte order.
- Every worked frame in `vectors.json` was rebuilt from those field numbers with an independent
  encoder written for this package and decoded back with a second parser. The frames marked `recorded`
  were then seen byte for byte in the HCI capture of the official app (the two GetProp frames, the three
  noise-mode frames and the AiVoice frame); the rest stay `inferred`, and the authenticated example shows
  the envelope only.
- The three service UUIDs were matched against the LE services in the reporter's PairFree device report
  (issue #249), which the app never saw: an independent confirmation that this is the protocol the
  earbuds advertise.
