# Yandex Drops research: what is open

Everything here was read from the Yandex Alice app (`com.yandex.aliceapp` 26.33.0.universal) with jadx
1.5.7, plus one HCI capture of that app with the reporter's own Drops (btsnoop log, 2026-12-14). The
capture stays outside the package; no vendor server was contacted and the app, not this research, sent
every command.

## Never send

These are in the app and are listed so that a build does not send them. `commands.json` marks each with
`never_send: true`.

- `Action.ResetToDefault` — restores the earbuds' settings.
- `Action.RebootDevice` — reboots the earbuds.
- `Action.SwitchToShippingMode` — shipping mode.
- `Action.ResetCaseMaxLevel` — case charge calibration reset.
- `Action.ForgetBtDevice` — removes a paired peer.
- `Action.RemoveStoredAudio`, `Action.RemoveStoredEvents` — deletes recordings/events from the device.
- `Action.PhoneCall` — places a call from the earbuds.
- `Action.SyncQuasarConfig` — pushes an opaque configuration blob of unknown format.
- `Ota.*` — firmware update (GetOtaInfo, StartOta, DataSegment, ApplyOta).
- `Activation.*` — device binding/activation.
- `Log.*` — crash dump read, erase, logging switches.
- `Factory.*`, `SetHardwareParam` — factory and calibration traffic.

## Blocked

- answered by the HCI capture (2026-12-14): this Drops firmware needs no NOTA session. The app talked GATT over BR/EDR, sent plain `GetProp`/`SetProp` and the earbuds answered plain responses; no `auth_required` (16), no `session_start_response` (15), and no `request_id` (14) or `mac` (100) in any request. checked: the capture, and `defpackage.q1q`/`defpackage.ghg.R` (the plain path the app takes when no session exists). Other firmware may differ.
- answered: the framing is symmetric. `defpackage.q1q.c` reads the first byte of a notification: `00` means the rest is the whole `Protocol.Response`, `01` means the next 4 bytes are the big-endian total length and the value starts the buffer (`q1q.a`); later values are appended until it is full. checked: `q1q.c`, `q1q.a`, `q1q.b`; the capture shows the `00` form only.
- blocked: labels for the touch/gesture slots, the equalizer bands, multipoint and in-ear detection are not held by this APK; the app has no screen for them on Drops, and its string table has no keys for them. checked: every `cherry_*` key in `res/values/strings.xml` (listed in `settings.md`), the Compose screens `defpackage.v45` (the four noise modes) and `defpackage.r4t` (the "Алиса в наушниках" screen, which holds one switch for the assistant's auto start), and the whole `values` folder (the app's default locale is Russian).
- blocked: which retail product the internal codename `blueberry` (advertisement byte 41) is; the app carries codenames, not marketing names. checked: `defpackage.kn3` (the full table of 39 device types), `defpackage.exl` (the two types the cherry stack accepts), `defpackage.fhf` (the scan filter that uses them).
- blocked: the app's model catalogue reaches it from the account/server side; the local APK holds no list of supported Drops models beyond the codename byte. checked: `defpackage.kn3`, `defpackage.nn3`, `defpackage.fhf`; no bundled asset with model names was found in `assets/`.
- answered by a fresh re-pair capture (2026-12-14): the GATT discovery shows the state characteristic declarations at `0x0009` and `0x000C`. Value handle `0x000A` is `14bfa8af-f184-4487-ba10-c23450958a97` (properties `0x10`, notify) and value handle `0x000D` is `14bfa8af-f184-4487-ba10-c23450958a96` (properties `0x0C`, write and write without response). checked: the Read By Type responses after the phone forgot and re-paired the Drops; `defpackage.zap.h`, `defpackage.y2d`, `defpackage.qff`, `defpackage.d1d.c`.

## Differences from other projects

No open-source project was consulted for this vendor: no public implementation of this protocol was found
to compare against, and the app was readable throughout, so there was nothing to fill in from outside.
Every fact in this package comes from the app.

## Questions a recording settles

1. Answered by the capture: a plain `GetProp` is answered with a plain `get_prop_response`; no
   `auth_required`, so the NOTA session is not needed on this firmware. Whether an older or newer firmware
   asks for it is not known.
2. Answered by the re-pair capture: value handle `0x000D` is `…8a96` (write, write without response) and
   `0x000A` is `…8a97` (notify).
3. What MTU the earbuds grant. The app asks for 517 through the newer GATT manager
   (`defpackage.vn3`), but the command writer (`defpackage.d1d`) sends whole messages without checking,
   so the granted MTU matters only for the equalizer write.
4. The band count and frequencies the device reports in `EqualizerMeta.point_frequencies`, which no
   screen in the app shows.
5. The label the app would use for gestures and multipoint on a device that exposes them — none exists
   in this build.

## Answered later (integration, 2026-12-15)

- The fast-command switches have no screen in the app: their configuration is the Yandex account's synced device config (`peripheral_devices`), and the APK holds no label for them. checked: `jil`, `hld`, `fvh.onConfig`, `yv8`, `w7c`, `d1d.c`, the Russian strings and the assets. See `settings.md`, AiVoice.
- NOTA is the Yandex Pin (a wearable voice recorder), authenticated through an owner certificate from the vendor's server. blocked: server authentication; checked: `lf5`, `fk3`, `imr`, `msk`, `lk3`, `xsk`, `jk3`, `h1s`, `lnd`, `zap.h`. See `PROTOCOL.md` section 2b.
- Monocle: no product, string or screen. checked: `zap.h`, `it8`, `exl`, `wes`, the resources.
- The earbuds' answer to `GetPropsInfo`, and to every property PairFree reads but the app never shows (gestures, multipoint, in-ear detection, the equalizer), is not recorded; PairFree builds them from the schema and marks the equalizer unconfirmed.

## Not covered

- The app's other Yandex audio devices (the same `kn3` table lists stations, modules and the `nota` and
  `monocle` families). Their protocols are separate families in the same app; only the `cherry`/`blueberry`
  family is described here.
- The audio channel's own stream format. Only its heartbeat frames are documented; the audio payload
  itself is a proprietary codec stream and is not part of controlling the earbuds.
- The account/server side of the app. Nothing was sent to it and no request shape is described.
