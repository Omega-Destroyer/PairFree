# Baseus Android audio model catalogue

This audit covers Baseus Android 2.18.0, package `com.baseus.intelligent`. The APK admits **141
exact model names** through its local audio settings check, including one Bowie Test entry.
Two further names have aliases, Bluetooth routes, settings profiles and gestures in the APK.
A third appears only in the gesture tables. The [structured catalogue](../../data/baseus/catalogue.json)
contains all 144 names, their exact spellings, and the per-model evidence.

The app also manages products such as chargers and dashcams. This audit covers the audio
category. The [PairFree implementation notes](IMPLEMENTATION.md) track coverage and testing. The
collaborator's project provides hardware evidence for [Bowie MH1](PROTOCOL.md).

## Public support listings

The unauthenticated support request `GET /app/category?version=1&fqa=0` returned **125
distinct audio models** across Baseus's US, EU and China hosts on November 24, 2026.
Every returned model matches an exact name in the APK audio settings check. The lists
contain 111 US, 111 EU and 114 China names, with 101 shared across all three.

The model tables show these regional results. The structured catalogue preserves the
matching public product names and categories, including Sleep SK1 under speakers in
all three regions. Sixteen APK audio names did not appear in these snapshots.
The app uses the authenticated route for Add Device enrollment, which remains unverified.

## How the app chooses a settings panel

`HomeFragmentPresenter.u` checks device type 2 and `DeviceManager.t` before opening an audio
panel. Sleep SK1 takes its own route. `q1` chooses the newer earbud panel, `p1` chooses the
headphone panel, and the remaining models go to the legacy panel. `DeviceManager.H0` and
`Q0` choose transport independently of the panel. All 60 exact Bluetooth aliases in
`DeviceManager.DEVICE_MAP` target models in the RFCOMM switch.

| Panel | Direct RFCOMM | Wrapped RFCOMM | GATT | Total |
|---|---:|---:|---:|---:|
| HeadPhoneMainActivity | 25 | 9 | 3 | 37 |
| EarPodNewActivity | 4 | 16 | 0 | 20 |
| EarPhoneActivity | 3 | 0 | 80 | 83 |
| SleepAlarmActivity | 1 | 0 | 0 | 1 |
| **Total** | **33** | **25** | **83** | **141** |

The three GATT models using the headphone panel are Bowie H1s, Bowie M2s Pro and Eli Sport 1.
Baseus Bass 1+, Baseus Bowie MA10s and Baseus Bowie Test use direct RFCOMM with the legacy panel.
See the [family protocol notes](TRANSPORT.md) for the two RFCOMM envelopes, GATT discovery,
shared gesture commands and the separate Sleep SK1 framing. The [command reference](COMMANDS.md)
adds the settings payloads and the [priority GATT notes](PRIORITY_MODELS.md) cover the five
models missing exact UUID records.

## How to read the per-model data

- `bluetooth_aliases` lists exact rewrites in `DeviceManager.DEVICE_MAP`. An empty list means
  the APK has no explicit alias in that map.
- `public_listings` contains the public product name and category from each matching region.
  A dash in the Public listing column means the model was absent from all three snapshots.
- `gatt` records the service, write and notify UUIDs from regional Bluetooth configuration
  for 78 of the 83 GATT models. The record includes the regions that returned the exact
  model name and whether the app discovers its UUIDs at connection time.
- `layout_id` is the value returned by `DeviceManager.i`. The same number can show different
  rows on different panels. `panel_rows` preserves the order and identifiers assigned by the
  selected panel's switch. They are UI identifiers. The matching control packets are defined
  in the panel and its feature managers.
- `static_controls` combines those assignments with the applicable sleep helper, hearing
  protection, smart connection and shutter checks. Find and Settings are common rows in
  `HeadPhoneMainActivity` and are omitted from the tables for readability. A dash means no
  rows were assigned by the extracted layout. Baseus AirNora and Encok WM01 have no layout
  case in the legacy selector. Sleep SK1 bypasses that selector.
- `protocol` records the legacy startup family, split triple-press behavior and the
  EQ editor preset writer where established by the APK. The [EQ table](../../data/baseus/eq-presets.json)
  indexes public preset packets and APK fallback coefficients by model.
- `gesture` records bundled layout types, assignable action IDs, defaults, button IDs and
  child choices where present. `mutex` records bundled rules the editor uses when limiting
  combinations. The outer arrays preserve distinct matching configurations in asset order.
  Bowie E3 2025 and Bass BS1 NC each have two v1 defaults in the APK. The catalogue preserves both entries. Active firmware assignments should be read from the
  device.
  There are 102 names with only v1 data, 14 with both v1 and v2 and 14 with only v2.
- The controls are static settings evidence. Startup status, capability replies, firmware
  versions and cloud catalogues can add or hide rows, change accepted values, and select EQ,
  gesture or multipoint variants. The APK's v2 gesture assets coexist with its runtime
  `AA 8B` version flag. A bundled action is evidence of an editor option for that profile.
  Physical button availability and acceptance of writes remain untested for the additional models.

The principal sources are `DeviceManager`, `DeviceResVersion1`, `HomeFragmentPresenter`,
`EarFunctionManager`, `EarFunctionManager2`, `FunctionManager` and the five
`assets/gesture/gesture_config_*.json` tables. All 141 admitted names have product resource
entries. The resource registry also contains records for other product categories.

## Firmware-dependent controls

The newer panels request EQ presets and tuning metadata from `/app/category/getModelParams`
by model, channel and version. For example, Bowie MC1 Pro waits for its firmware version
before asking for its EQ catalogue. An EQ row may include presets, a custom curve editor,
or SoundFit, depending on the returned settings and device capabilities. The catalogue
records the row and identifies where the full EQ payload still needs verification.

`EarPodNewActivity` can insert SoundFit and hearing protection after its capability checks.
Its Inspire XP1 handlers also sequence some EQ changes after spatial sound or enhanced
battery mode is disabled. A feature implementation should use the model's commands and
accepted values from the appropriate firmware path. See the [MH1 protocol](PROTOCOL.md)
for that model's preset and custom EQ format.

## Additional names in the APK

| Exact name | Evidence | Enrollment status |
|---|---|---|
| Baseus FloClip | Bluetooth alias `FloClip`, wrapped RFCOMM, `EarPodNewActivity` profile, product resources and v2 gestures | Misses the top-level audio check |
| Baseus Flopods air | Bluetooth alias `Flopods air`, wrapped RFCOMM, `EarPodNewActivity` profile, product resources and v2 gestures | Misses the top-level audio check |
| AirGo AS10 | v1 layout, action options and gesture combination rules | Asset entry only. The exact name has no control panel or Bluetooth route confirmed by the APK. |

## Per-model settings

The tables use exact model names so that close spellings remain searchable. Gesture columns
refer to bundled v1 and v2 data. PairFree device matching should validate advertised names,
hardware identity and the Bluetooth route on each model or proven alias.

### Headphone panel

| Model | Transport | Layout | Gesture data | Public listing | Static controls |
|---|---|---:|---|---|---|
| Baseus AS01 | Direct RFCOMM | 3 | v1 | CN | EQ, Gesture editor, Smart connection |
| Baseus AS01 Air | Wrapped RFCOMM | 8 | v2 | CN | Spatial audio, EQ, Gesture editor, Smart connection |
| Baseus Bass BC1 | Direct RFCOMM | 3 | v1 | US, EU, CN | EQ, Gesture editor, Smart connection |
| Baseus Bass BC1 Lite | Wrapped RFCOMM | 8 | v1, v2 | US, EU, CN | Spatial audio, EQ, Gesture editor, Smart connection |
| Baseus Bass BC1 星光版 | Wrapped RFCOMM | 8 | v2 | CN | Spatial audio, EQ, Gesture editor, Smart connection |
| Baseus Bass BD1 | Direct RFCOMM | 3 | v1 | US, EU, CN | EQ, Gesture editor |
| Baseus Bass BF1 | Direct RFCOMM | 8 | v1 | CN | Spatial audio, EQ, Gesture editor, Smart connection |
| Baseus Bass BH1 | Direct RFCOMM | 8 | v1 | US, EU, CN | Spatial audio, EQ, Gesture editor, Sleep helper, Hearing protection, Smart connection |
| Baseus Bass BH1 Air | Direct RFCOMM | 16 | v1 | US, EU, CN | Spatial audio, Noise control, EQ, Low latency, Gesture editor, Smart connection |
| Baseus Bass BH1 Lite | Direct RFCOMM | 8 | v1 | US, EU, CN | Spatial audio, EQ, Gesture editor, Sleep helper, Hearing protection, Smart connection |
| Baseus Bass BH1 NC | Direct RFCOMM | 16 | v1 | US, EU, CN | Spatial audio, Noise control, EQ, Low latency, Gesture editor, Sleep helper, Hearing protection, Smart connection |
| Baseus Bass BP1 NC | Wrapped RFCOMM | 16 | v1 | US, EU, CN | Spatial audio, Noise control, EQ, Low latency, Gesture editor, Sleep helper |
| Baseus Bass BP1 Pro | Direct RFCOMM | 17 | v1, v2 | US, EU, CN | Dynamic sound, Spatial audio, Noise control, EQ, Low latency, Gesture editor, Smart connection |
| Baseus Bass BS1 | Direct RFCOMM | 3 | v1 | US, EU, CN | EQ, Gesture editor, Smart connection |
| Baseus Bass BS1 Lite | Direct RFCOMM | 3 | v1 | — | EQ, Gesture editor |
| Baseus Bass BS1 NC | Direct RFCOMM | 16 | v1 | US, EU, CN | Spatial audio, Noise control, EQ, Low latency, Gesture editor, Smart connection |
| Baseus Bass BS2 Lite | Direct RFCOMM | 3 | v1 | US, EU, CN | EQ, Gesture editor, Smart connection |
| Baseus Bass E19s | Direct RFCOMM | 3 | v1 | US, EU, CN | EQ, Gesture editor, Smart connection |
| Baseus Bass EH10 NC | Direct RFCOMM | 16 | v1 | US, EU | Spatial audio, Noise control, EQ, Low latency, Gesture editor, Sleep helper, Hearing protection, Smart connection |
| Baseus Bass EP10 NC | Wrapped RFCOMM | 16 | v1 | US | Spatial audio, Noise control, EQ, Low latency, Gesture editor, Sleep helper |
| Baseus Bass EP10 Pro | Direct RFCOMM | 17 | v1, v2 | US, EU | Dynamic sound, Spatial audio, Noise control, EQ, Low latency, Gesture editor, Smart connection |
| Baseus Bass TWS 1 | Direct RFCOMM | 3 | v1 | — | EQ, Gesture editor, Smart connection |
| Baseus Bass W04 | Wrapped RFCOMM | 8 | v1 | CN | Spatial audio, EQ, Gesture editor, Smart connection |
| Baseus BH1 NC Lite | Wrapped RFCOMM | 16 | v1 | US, EU, CN | Spatial audio, Noise control, EQ, Low latency, Gesture editor, Sleep helper, Hearing protection, Smart connection |
| Baseus Bowie E3 2025 | Direct RFCOMM | 3 | v1 | CN | EQ, Gesture editor |
| Baseus Bowie M3s | Direct RFCOMM | 17 | v1, v2 | CN | Dynamic sound, Spatial audio, Noise control, EQ, Low latency, Gesture editor, Smart connection |
| Baseus Bowie MC1 | Direct RFCOMM | 3 | v1 | US, EU, CN | EQ, Gesture editor |
| Baseus Bowie MC1 Pro | Direct RFCOMM | 3 | v1 | US, EU, CN | EQ, Gesture editor, Smart connection |
| Baseus Bowie MF1 | Direct RFCOMM | 8 | v1 | US, EU, CN | Spatial audio, EQ, Gesture editor |
| Baseus Bowie MH1 | Direct RFCOMM | 16 | v1, v2 | US, EU, CN | Spatial audio, Noise control, EQ, Low latency, Gesture editor, Sleep helper, Hearing protection, Smart connection |
| Baseus Bowie MP1 | Wrapped RFCOMM | 16 | v1, v2 | US, EU, CN | Spatial audio, Noise control, EQ, Low latency, Gesture editor, Smart connection |
| Baseus EH10 NC Lite | Wrapped RFCOMM | 16 | v1 | US, EU | Spatial audio, Noise control, EQ, Low latency, Gesture editor, Sleep helper, Hearing protection, Smart connection |
| Baseus Eli 15i Fit | Direct RFCOMM | 8 | v1 | US, EU, CN | Spatial audio, EQ, Gesture editor |
| Baseus Eli Sport2 | Direct RFCOMM | 8 | v1 | US, EU | Spatial audio, EQ, Gesture editor, Smart connection |
| Bowie H1s | GATT | 16 | v1 | — | Spatial audio, Noise control, EQ, Low latency, Gesture editor |
| Bowie M2s Pro | GATT | 7 | v1 | US, EU, CN | Spatial audio, Noise control, EQ, Wear detection, Gesture editor |
| Eli Sport 1 | GATT | 3 | v1 | US, EU, CN | EQ, Gesture editor |

### Newer earbud panel

| Model | Transport | Layout | Gesture data | Public listing | Static controls |
|---|---|---:|---|---|---|
| Baseus Bass BC2 | Wrapped RFCOMM | 8 | v2 | US, EU, CN | Spatial audio, EQ, Gesture editor, Smart connection |
| Baseus Bass BC2s | Wrapped RFCOMM | 8 | v2 | US, EU, CN | Spatial audio, EQ, Gesture editor, Smart connection |
| Baseus Bass BF1 Lite | Wrapped RFCOMM | 8 | v2 | US, EU, CN | Spatial audio, EQ, Gesture editor, Smart connection |
| Baseus Bass BP1 Ultra | Wrapped RFCOMM | 16 | v2 | US, EU | Spatial audio, Noise control, EQ, Low latency, Gesture editor, Sleep helper, Hearing protection, Smart connection, Remote shutter (capability gated) |
| Baseus Bass BS2 NC | Wrapped RFCOMM | 16 | v2 | US, EU, CN | Spatial audio, Noise control, EQ, Low latency, Gesture editor, Sleep helper, Smart connection, Remote shutter (capability gated) |
| Baseus Bass EP10 Ultra | Wrapped RFCOMM | 16 | v2 | US, EU | Spatial audio, Noise control, EQ, Low latency, Gesture editor, Sleep helper, Hearing protection, Smart connection, Remote shutter (capability gated) |
| Baseus Bass GH03 | Wrapped RFCOMM | 21 | v2 | US, EU, CN | Spatial audio, EQ, Low latency, Bass boost, Gesture editor, Smart connection |
| Baseus Bass WM01s | Wrapped RFCOMM | 19 | v2 | CN | Spatial audio, EQ, Low latency, Gesture editor, Sleep helper, Smart connection |
| Baseus Bass WM02s | Wrapped RFCOMM | 19 | v2 | US, EU, CN | Spatial audio, EQ, Low latency, Gesture editor, Sleep helper, Smart connection |
| Baseus Bowie M4s | Wrapped RFCOMM | 16 | v2 | CN | Spatial audio, Noise control, EQ, Low latency, Gesture editor, Sleep helper, Hearing protection, Smart connection, Remote shutter (capability gated) |
| Baseus Bowie MC2 | Wrapped RFCOMM | 19 | v1, v2 | US, EU, CN | Spatial audio, EQ, Low latency, Gesture editor, Smart connection |
| Baseus Bowie MC2 Air | Direct RFCOMM | 19 | v1, v2 | US, EU, CN | Spatial audio, EQ, Low latency, Gesture editor, Smart connection |
| Baseus Bowie MC2 NC | Wrapped RFCOMM | 16 | v2 | US, EU, CN | Spatial audio, Noise control, EQ, Low latency, Gesture editor, Smart connection |
| Baseus Bowie MC2 S | Direct RFCOMM | 19 | v1, v2 | US, EU, CN | Spatial audio, EQ, Low latency, Gesture editor, Smart connection |
| Baseus Bowie MC2 S 先锋版 | Direct RFCOMM | 19 | v2 | CN | Spatial audio, EQ, Low latency, Gesture editor, Smart connection |
| Baseus Bowie MS1 | Wrapped RFCOMM | 16 | v1, v2 | US, EU, CN | Spatial audio, Noise control, EQ, Low latency, Gesture editor, Sleep helper, Hearing protection, Smart connection |
| Baseus Inspire XC1 | Wrapped RFCOMM | 18 | v1, v2 | US, EU, CN | Spatial audio, EQ, Low latency, LDAC, Enhanced battery life, Gesture editor, Smart connection |
| Baseus Inspire XH1 | Wrapped RFCOMM | 16 | v1, v2 | US, EU, CN | Spatial audio, Noise control, EQ, Low latency, Gesture editor, Sleep helper, Hearing protection, Smart connection |
| Baseus Inspire XP1 | Wrapped RFCOMM | 16 | v1, v2 | US, EU, CN | Spatial audio, Noise control, EQ, Low latency, Gesture editor, Smart connection |
| Baseus NoraClip Air | Direct RFCOMM | 19 | v1, v2 | CN | Spatial audio, EQ, Low latency, Gesture editor, Smart connection |

### Legacy audio panel

| Model | Transport | Layout | Gesture data | Public listing | Static controls |
|---|---|---:|---|---|---|
| AeQur 30 Air | GATT | 13 | — | — | EQ, Ambient lamp |
| AeQur DS10 | GATT | 13 | — | US, EU, CN | EQ, Ambient lamp |
| AeQur G10 | GATT | 11 | v1 | US, EU, CN | EQ, Lighting effects, Gesture editor, Rapid mode, Spatial audio |
| AeQur GH02 | GATT | 14 | v1 | US, EU, CN | EQ, Lighting effects, Rapid mode, Spatial audio |
| AeQur N10 | GATT | 9 | — | US, EU, CN | EQ, Ambient lamp, Desktop mode, Spatial audio |
| AeQur VO20 | GATT | 13 | — | US, EU | EQ, Ambient lamp |
| AirGo 1 Ring | GATT | 8 | v1 | US, EU, CN | EQ, Gesture editor, Spatial audio |
| AirGo AG20 | GATT | 3 | v1 | US, EU, CN | EQ, Gesture editor |
| AirGo AS01 | GATT | 3 | v1 | US, EU, CN | EQ, Gesture editor |
| AirNora 2 | GATT | 7 | v1 | US, EU, CN | Noise control, EQ, Gesture editor, Wear detection, Spatial audio |
| AirNora 3 | GATT | 8 | v1 | — | EQ, Gesture editor, Spatial audio |
| Baseus AirNora | GATT | — | v1 | US, EU, CN | — |
| Baseus Bass 1+ | Direct RFCOMM | 3 | v1 | — | EQ, Gesture editor |
| Baseus Bowie MA10s | Direct RFCOMM | 16 | v1 | US, EU | Noise control, EQ, Gesture editor, Low latency, Spatial audio |
| Baseus Bowie Test | Direct RFCOMM | 7 | — | — | Noise control, EQ, Gesture editor, Wear detection, Spatial audio |
| Baseus BowieE2 | GATT | 4 | v1 | US, EU, CN | Gesture editor |
| Baseus BowieE3 | GATT | 4 | v1 | US, EU, CN | Gesture editor |
| Baseus BowieE8 | GATT | 5 | v1 | US, EU, CN | Gesture editor, Wear detection |
| Baseus E9 | GATT | 2 | v1 | US, EU, CN | EQ, Gesture editor, Wear detection |
| Baseus Eli Sport 1 | GATT | 3 | v1 | — | EQ, Gesture editor |
| Baseus EX | GATT | 2 | v1 | US, EU, CN | EQ, Gesture editor, Wear detection |
| Baseus P1 | GATT | 12 | — | US, EU, CN | EQ |
| Baseus P1 Lite | GATT | 12 | — | US, EU, CN | EQ |
| Baseus P1x | GATT | 12 | — | US, EU, CN | EQ |
| Baseus Storm 1 | GATT | 1 | v1 | US, EU, CN | Noise control, EQ, Gesture editor, Wear detection |
| Baseus Storm 3 | GATT | 1 | v1 | US, EU, CN | Noise control, EQ, Gesture editor, Wear detection |
| Baseus W04 Pro | GATT | 4 | v1 | US, EU, CN | Gesture editor |
| Baseus W04+Pro | GATT | 5 | v1 | US, EU, CN | Gesture editor, Wear detection |
| Baseus W05Lite | GATT | 4 | v1 | US, EU, CN | Gesture editor |
| Baseus WM02 | GATT | 4 | v1 | US, EU, CN | Gesture editor |
| Baseus WM02+ | GATT | 4 | v1 | US, EU, CN | Gesture editor |
| BaseusEncokW04 | GATT | 4 | v1 | US, EU, CN | Gesture editor |
| BaseusEncokW11 | GATT | 4 | v1 | US, EU, CN | Gesture editor |
| BaseusEncokW12 | GATT | 4 | v1 | US, EU, CN | Gesture editor |
| Bass E12x | GATT | 3 | v1 | — | EQ, Gesture editor |
| Bowie  H1S | GATT | 16 | v1 | US, EU | Noise control, EQ, Gesture editor, Low latency, Spatial audio |
| Bowie 10 Max | GATT | 16 | v1 | — | Noise control, EQ, Gesture editor, Low latency, Spatial audio |
| Bowie 30 | GATT | 6 | v1 | US, EU, CN | Noise control, EQ, Gesture editor |
| Bowie 30 Max | GATT | 15 | v1 | US, EU, CN | Noise control, EQ, Spatial audio |
| Bowie 35 | GATT | 6 | v1 | — | Noise control, EQ, Gesture editor |
| Bowie 35 Max | GATT | 15 | — | — | Noise control, EQ, Spatial audio |
| Bowie D05 | GATT | 8 | v1 | US, EU, CN | EQ, Gesture editor, Spatial audio |
| Bowie E10 | GATT | 3 | v1 | US, EU, CN | EQ, Gesture editor |
| Bowie E12 | GATT | 3 | v1 | US, EU, CN | EQ, Gesture editor |
| Bowie E13 | GATT | 3 | v1 | US, EU, CN | EQ, Gesture editor |
| Bowie E5 | GATT | 3 | v1 | US, EU, CN | EQ, Gesture editor |
| Bowie E5x | GATT | 3 | v1 | US, EU, CN | EQ, Gesture editor |
| Bowie EZ10 | GATT | 3 | v1 | US, EU, CN | EQ, Gesture editor |
| Bowie H1 | GATT | 6 | v1 | US, EU, CN | Noise control, EQ, Gesture editor |
| Bowie H1 Pro | GATT | 15 | — | US, EU, CN | Noise control, EQ, Spatial audio |
| Bowie H1i | GATT | 8 | v1 | US, EU, CN | EQ, Gesture editor, Spatial audio |
| Bowie H1s Pro | GATT | 15 | v1 | CN | Noise control, EQ, Spatial audio |
| Bowie H2 | GATT | 10 | v1 | US, EU, CN | Noise control, Gesture editor, Wear detection |
| Bowie M1 | GATT | 1 | v1 | US, EU, CN | Noise control, EQ, Gesture editor, Wear detection |
| Bowie M2 | GATT | 1 | v1 | US, EU, CN | Noise control, EQ, Gesture editor, Wear detection |
| Bowie M2+ | GATT | 1 | v1 | US, EU, CN | Noise control, EQ, Gesture editor, Wear detection |
| Bowie M2s | GATT | 7 | v1 | US, EU, CN | Noise control, EQ, Gesture editor, Wear detection, Spatial audio |
| Bowie M3 | GATT | 7 | v1 | US, EU, CN | Noise control, EQ, Gesture editor, Wear detection, Spatial audio |
| Bowie MA10 | GATT | 6 | v1 | US, EU, CN | Noise control, EQ, Gesture editor |
| Bowie MA10 Pro | GATT | 16 | v1 | US, EU, CN | Noise control, EQ, Gesture editor, Low latency, Spatial audio |
| Bowie MA20 | GATT | 6 | v1 | US, EU, CN | Noise control, EQ, Gesture editor |
| Bowie MA20 Pro | GATT | 16 | v1 | US, EU, CN | Noise control, EQ, Gesture editor, Low latency, Spatial audio |
| Bowie MZ10 | GATT | 1 | v1 | US, EU, CN | Noise control, EQ, Gesture editor, Wear detection |
| Bowie P1 | GATT | 4 | v1 | — | Gesture editor |
| Bowie U2 | GATT | 3 | v1 | US, EU, CN | EQ, Gesture editor |
| Bowie U2 Pro | GATT | 6 | v1 | US, EU, CN | Noise control, EQ, Gesture editor |
| Bowie W04 | GATT | 8 | v1 | US, EU, CN | EQ, Gesture editor, Spatial audio |
| Bowie W04 Plus | GATT | 7 | v1 | US, EU, CN | Noise control, EQ, Gesture editor, Wear detection, Spatial audio |
| Bowie W04 Pro | GATT | 8 | v1 | US, EU, CN | EQ, Gesture editor, Spatial audio |
| Bowie W04+ | GATT | 5 | v1 | US, EU, CN | Gesture editor, Wear detection |
| Bowie WM01 | GATT | 3 | v1 | US, EU, CN | EQ, Gesture editor |
| Bowie WM01Plus | GATT | 3 | v1 | US, EU, CN | EQ, Gesture editor |
| Bowie WM03 | GATT | 8 | v1 | US, EU, CN | EQ, Gesture editor, Spatial audio |
| Bowie WM05 | GATT | 1 | v1 | US, EU, CN | Noise control, EQ, Gesture editor, Wear detection |
| Bowie WX5 | GATT | 8 | v1 | US, EU, CN | EQ, Gesture editor, Spatial audio |
| Bowie WX5 Pro | GATT | 8 | v1 | — | EQ, Gesture editor, Spatial audio |
| C-Mic CM10 | GATT | 5 | v1 | US, EU, CN | Gesture editor, Wear detection |
| Eli 10i Fit | GATT | 3 | v1 | EU | EQ, Gesture editor |
| Eli 1i Fit | GATT | 3 | v1 | CN | EQ, Gesture editor |
| Eli Fit | GATT | 3 | v1 | US, EU, CN | EQ, Gesture editor |
| Encok WM01 | GATT | — | v1 | — | — |
| M2s Ultra | GATT | 7 | v1 | US, EU, CN | Noise control, EQ, Gesture editor, Wear detection, Spatial audio |
| Storm 5 | GATT | 8 | v1 | — | EQ, Gesture editor, Spatial audio |

### Sleep panel

| Model | Transport | Layout | Gesture data | Public listing | Static controls |
|---|---|---:|---|---|---|
| Baseus Sleep SK1 | Direct RFCOMM | — | — | US, EU, CN | Alarm schedules, Alarm preview, Sleep sounds, Sleep-mode settings, Auto power-off, EQ profiles |
