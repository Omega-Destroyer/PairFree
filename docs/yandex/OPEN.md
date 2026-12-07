# Yandex Drops research: what is open

Everything here was read from the Yandex Alice app (`com.yandex.aliceapp` 26.33.0.universal) with jadx
1.5.7. No Bluetooth session was opened, no device was addressed, and no vendor server was contacted.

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

- blocked: whether the Drops firmware requires the NOTA session before it accepts a SetProp is not visible in the app's code; the app starts plaintext and only starts the session when a response carries `auth_required`, and no recording exists to say which the device does. checked: `defpackage.ghg.R` (sends unsealed while the session state is not ready, seals only when a session object exists), `defpackage.cij` (matches `auth_required` to the plain request), `defpackage.lnd.R` (the SessionStart exchange and its nonce checks), `defpackage.h1s`/`defpackage.tpj` (the HMAC envelope).
- blocked: how the earbuds fragment a long notification (device to app); the app parses each notification in one piece and no reassembly code was found on the notification path. checked: `defpackage.q1q` (parses the notification body directly), `defpackage.qff.onCharacteristicChanged` (routes by characteristic, no buffering), `defpackage.och.i` (fragmentation exists only on the write side, `00` whole / `01` + 4-byte big-endian length + fragments).
- blocked: labels for the touch/gesture slots, the equalizer bands, multipoint and in-ear detection are not held by this APK; the app has no screen for them on Drops, and its string table has no keys for them. checked: every `cherry_*` key in `res/values/strings.xml` (listed in `settings.md`), the Compose screens `defpackage.v45` (the four noise modes) and `defpackage.r4t` (the "Алиса в наушниках" informational screen), and the whole `values` folder (the app's default locale is Russian).
- blocked: which retail product the internal codename `blueberry` (advertisement byte 41) is; the app carries codenames, not marketing names. checked: `defpackage.kn3` (the full table of 39 device types), `defpackage.exl` (the two types the cherry stack accepts), `defpackage.fhf` (the scan filter that uses them).
- blocked: the app's model catalogue reaches it from the account/server side; the local APK holds no list of supported Drops models beyond the codename byte. checked: `defpackage.kn3`, `defpackage.nn3`, `defpackage.fhf`; no bundled asset with model names was found in `assets/`.
- blocked: whether the write characteristic on retail hardware is `…8a96`, `…8a97` or both; the app's generic transport asks for a write characteristic and a notify characteristic from a pair table (`defpackage.zap.h`) and the two versions of the state pair differ only in which of `…8a96`/`…8a97` is the write side. checked: `defpackage.zap.h`, `defpackage.y2d` (uses the first element as the write characteristic and the second pair's element as the notify characteristic), `defpackage.qff` (notifications arrive on `…8a97`), `defpackage.d1d.c` (writes go to the message object's characteristic, `…8a96` for every state message).

## Differences from other projects

No open-source project was consulted for this vendor: no public implementation of this protocol was found
to compare against, and the app was readable throughout, so there was nothing to fill in from outside.
Every fact in this package comes from the app.

## Questions a recording settles

1. Does the earbuds' first response to a plain `GetPropsInfo` carry `auth_required`? A recording of the
   app connecting once (PairFree's "Record from the official app") answers it and decides whether the
   NOTA session must be implemented at all.
2. Which characteristic accepts the write on retail hardware: `…8a96` or `…8a97` (or either).
3. What MTU the earbuds grant. The app asks for 517 through the newer GATT manager
   (`defpackage.vn3`), but the command writer (`defpackage.d1d`) sends whole messages without checking,
   so the granted MTU matters only for the equalizer write.
4. The band count and frequencies the device reports in `EqualizerMeta.point_frequencies`, which no
   screen in the app shows.
5. The label the app would use for gestures and multipoint on a device that exposes them — none exists
   in this build.

## Not covered

- The app's other Yandex audio devices (the same `kn3` table lists stations, modules and the `nota` and
  `monocle` families). Their protocols are separate families in the same app; only the `cherry`/`blueberry`
  family is described here.
- The audio channel's own stream format. Only its heartbeat frames are documented; the audio payload
  itself is a proprietary codec stream and is not part of controlling the earbuds.
- The account/server side of the app. Nothing was sent to it and no request shape is described.
