# Baseus priority GATT models

All five model names reach the legacy `EarPhoneActivity` panel in Baseus Android 2.18.0.
The APK sends the same unwrapped `ba/aa` audio commands for each. The
[shared command reference](COMMANDS.md) gives the payloads and reply fields.
The app's connection setup uses a separate model-keyed GATT configuration.

## What the APK establishes

| Exact APK name | Startup path | Settings commands confirmed from the panel |
|---|---|---|
| Baseus Eli Sport 1 | Individual legacy queries | EQ `30/31`. Gestures `21/22` with split double, triple and hold slots. |
| Bowie 35 Max | Status burst `01`, plus explicit bass query `53` | ANC `33/34/35`, spatial `42/43`, EQ `30/31`. The legacy layout gives no gesture editor. |
| Bowie P1 | Individual legacy queries | Shared double and triple press assignments through `21/22`. The legacy layout exposes the gesture editor. |
| Bowie WX5 Pro | Individual legacy queries | EQ `30/31`, spatial `42/43`, and v1 gestures. Double and hold are split, triple is shared. |
| Storm 5 | Status burst `01` | EQ `30/31`, spatial `42/43`, and v1 gestures. Double and hold are split. The standard editor uses its shared triple slot. |

The startup paths come from `EarphoneFunctionShowFragmentNewUI.checkQueryType`,
`DeviceManager.S0` and the explicit `s1` check for a separate bass query. The
individual legacy startup routine also sends some generic probes whose replies may
be absent. Use the assigned panel features and the responses to decide availability.

### Bowie P1

The v1 asset describes double and triple press as shared. The two actions are
`04` voice assistant and `05` low latency. Default double is `05`, default triple
is `04`. The APK matches the exact name in its shared gesture editor selector
`GestureShowMainViewModel.C`.

| Operation | Bytes |
|---|---|
| Read shared double press | `ba 21 00` |
| Read shared triple press | `ba 21 01` |
| Assign assistant to shared double press | `ba 22 00 04 04` |
| Assign low latency to shared triple press | `ba 22 01 05 05` |

The app also has a distinct `Baseus P1` entry. Its settings startup has its own
special case. Keep those exact names distinct until hardware identity confirms any
alias. Gesture action selection and the initial Bluetooth service lookup are
independent.

### Baseus Eli Sport 1

The bundled legacy layout and function choices match the separate model string
`Eli Sport 1`, including per-side triple press. That second entry has the newer
headphone panel and exact UUIDs in the configuration service. The APK routes
`Baseus Eli Sport 1` to the legacy panel and has no alias rewrite joining them.

A split left triple-press assignment to next track is `ba 22 01 03 ff`. The legacy UI
uses `DeviceManager.i1` to read both sides of that slot. The registered UUID group
for `Eli Sport 1` gives a starting point for a service discovery comparison.

### Bowie 35 Max

The ANC app code uses modes `00` normal, `01` cancellation and `02` transparency.
The model's cancellation submenu has commuting `65`, indoor `66`, outdoor `67`
and a custom strength option. The model follows the same subtype branch as Bowie
30 Max in `NoiseReduceViewModel.x` and `NoiseReduceDataModel.e`. The legacy popup reads `ba 33` and `ba 35`.
A cancellation change to outdoor uses `ba 34 01 67`. The app treats `aa 34 01`
as confirmation and re-reads the mode.

Its EQ writer uses the coefficient branch. The similar Bowie 30 Max uses the
ID-only branch. The model explicitly receives a bass query after the status burst.
A bass reply demonstrates firmware state independently of the model's static rows.

### Bowie WX5 Pro and Storm 5

Both use the legacy spatial sound and standard coefficient EQ paths. After a
`ba 42` reply, the scene picker writes `ba 43 mode`. The model and the active
capability checks control available modes. Each model has its own v1 gesture
allowlist in the [structured data](../../data/baseus/catalogue.json). Storm 5 adds
sleep-helper and noise-mode action IDs to its button editor. A button assignment
for an action is separate evidence from a standalone settings switch in the app.

## GATT evidence and implementation checks

The US, EU and China `app_device_ble_config` dictionaries have exact UUID rows for
78 other GATT models. None of these five exact names appears in the archived
dictionary rows or the discovery-override list. The APK includes no static UUID
row for them in the BLE SDK.

`HomeFragmentPresenter.s` supplies the stored device model to the BLE API.
`BleToolManager.A` records that model for the connection and
`onServicesDiscovered` calls `b0` with the saved name. `b0` exits when the
server-supplied map lacks that name. The service, write and notify fields start
empty. The discovery override on other models also requires a matching map row.
An inferred UUID from another product can serve as a capture comparison.

For these five, a service discovery report should include the exact Bluetooth
name, the vendor app's enrolled model label, service UUID, the write and notify
characteristic UUIDs and properties, and the negotiated ATT MTU. Read-only
`ba 02`, `ba 19` and a model-specific query for one visible setting can confirm
that the proposed service carries the audio protocol. For models with an EQ
editor, `aa 90` gives its catalogue channel. Capture a vendor-app setting change
with the acknowledgement and corresponding readback before enabling that write.
Use `ba 21` readback for each slot of Bowie P1.

The packet examples in this document are derived from APK code. Service discovery
and reply behavior for each physical model remain unverified.
