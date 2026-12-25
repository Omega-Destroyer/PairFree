# Philips: protocol notes

Source: the Philips Headphones app (`com.tpvison.headphone`, made by TPVision under licence), version 1.3.18,
decompiled outside this repo from `philips-headphones-1-3-18.xapk`. No research pull request for this brand; every
fact below came from reading the app's own code (`blesdk/SdkApi.java`, `blesdk/HeadPhoneSdkController.java`,
`utils/Utils.java`, `ui/home/MyHome.java`, the `model/support/*Support.java` classes, `tool/Define.java` and
`tool/Tool.java`). Not tried on any device.

## 1. How PairFree tells which earbuds take which

`Identify` has no service of Philips' own to go by (`hasOwnService` returns false for it); it falls back to a whole
word of the Bluetooth name ("Philips") or, for the four catalogue names that do not carry that word (`Fidelio L4
SE`, `Fidelio L5`, `The Ringo Duo`, `The Buds`), an exact model-name match (`PhilipsModels.fromName`, step 4 of
`Identify.maker`; also listed in `data/identify.json`'s `names` as a regression check). `PhilipsModels` is generated
from `data/philips/commands.json`'s `models` (93 entries read from `Utils.java`'s named constants and arrays).

## 2. The frame: "Philips API Command"

Classic Bluetooth SPP, the standard UUID (`Wire.SPP_UUID`; `tool/Define.java`'s `Define.SPP_UUID` is the same
constant read from the app's build config). A frame is:

```
FF 01 LEN 04 71 CMD_HI CMD_LO [data...] XOR
```

`LEN` is the whole frame's length counting the checksum byte itself; `XOR` is the running exclusive-or of every byte
before it, over the frame with `LEN` already final (`SdkApi.SendCommand`, `Tool.XorCheckSum`). The reply carries the
same two-byte command id at offset 5-6 and the payload from offset 7 to `LEN - 2` (`SdkApi.isNotificationApiCommand`,
`.readReturnApiCommand`). A command the model's firmware does not support never answers, so PairFree treats a row as
offered once its own GET has answered, the way SOUNDPEATS' session does (`docs/soundpeats/PROTOCOL.md` section 2).
PairFree's own frame reader (`PhilipsFrameReader`) buffers across reads; the app's own `BleService.parseCmd` only
splits frames that arrived whole in one read, so PairFree's reader is not a straight port of it.

A handful of catalogue models (`ble_only` in `data/philips/commands.json`, about 17 of the 93) speak the same frame
over Bluetooth LE GATT instead (`tool/Define.java`: service `80727376-7380-8372-6965-688072797869`, characteristic
`80727376-7380-8365-8665-667669658073`). PairFree does not open that channel yet (`data/completeness.json`:
`philips-ble-only-models`); it is the same frame format, so a BLE link for these models is future wiring, not a
second protocol to read. Checked: `tool/Define.java`'s `uuid1`/`uuid2` constants and `BrandSpec`'s default `open`
(classic RFCOMM serial only, `android/core/.../brands/BrandDriver.kt`); no BLE override is written for Philips yet.

## 3. Settings read and sent

`data/philips/commands.json` names every id by the app's own `GET_<hex>`/`SET_<hex>` constant from `SdkApi.java`.
Most of the per-feature switches decode as bit 0 of a single reply byte and write a single 0/1 byte
(`SdkApi.Get_Return`/`HeadPhoneSdkController`'s matching setters): touch lock, side tone, low latency, LDAC, dynamic
bass, spatial audio, bone-conduction microphone, multipoint, auto power off, voice assistant, ear detection and
"enhance nearby voices". Three of these are rendered through PairFree's shared `Command` (the only shared commands
the device screens draw generically without a brand-specific row: `TOUCH_DISABLED`, `MULTIPOINT`, `LDAC`); the rest
are the brand's own rows (`data/philips/rows.json`), since `Command.DYNAMIC_BASS` and `Command.SPATIAL_AUDIO` exist
in the generated enum but are not drawn by any shared screen (checked: no reference to either in
`android/app/src/main/kotlin`), so using them would have shown nothing.

Battery: `GET_LEFTEAR_BATTERY_LEVEL`/`GET_RIGHTEAR_BATTERY_LEVEL`/`GET_CHARGEBOX_BATTERY_LEVEL`, one percent byte
each; headphones (one earpiece, no case) only ask the first. Firmware and the chipset vendor string
(`GET_FW_VERSION`, `GET_CHIPSET_VENDOR`) are plain UTF-8 text, null-padded, decoded the same way the app's own
`getChipsetVersion`/`getChipsetVendor` do (`Tool.bytesToString`, trimmed).

## 4. Noise control

One `AMB_STATUS` value (`GET_8021`/`SET_8022`), not the shared `Command.ANC_MODE` (Philips has six selectable modes
that do not map cleanly onto that enum's five labels, and the choice is model-dependent in which of them exist).
Values, cross-checked across `choice/NoiseControlDlg.java`, `choice/NoiseControlDlgT3508.java`, `ui/home/MyHome.java`,
`status/NtfBarService.java` and `blesdk/HeadPhoneSdkController.java`:

| Value | Mode |
|---|---|
| 0 | Off |
| 1 | Noise cancelling (high) |
| 2 | Noise cancelling (low) |
| 3 | Adaptive noise cancelling |
| 4 | Wind noise reduction |
| 5 | Awareness (transparency) |
| 6 | Custom / slide (an adjustable intensity level; PairFree shows the mode itself without its own slider control) |
| 7 | PSAP (hearing-aid preset mode) |

`GET_ANC_SUPPORT_LIST` (`GET_8020`) gates which of 0-6 a model offers; PairFree does not offer 7 (PSAP), which needs
its own preset/band screen the app's hearing-aid mode has and PairFree does not (`data/completeness.json`:
`philips-psap-mode`). "Enhance nearby voices" (`GET_8025`/`SET_8026`) is a separate toggle layered on top of
Awareness, not a mode of its own. Checked: `SdkApi.java`'s `NOTIFICATION_PSAP_PRESET_CHANGE` (0x81e5) and
`NOTIFICATION_PSAP_SET_RTK_COMMAND_RESULT` (0x81f0) constants were found, but their GET/SET pair and payload were
not traced this pass.

## 5. The generic equalizer

Non-Airoha models offer a six-band, gain-only curve (`GET_CUSTOMIZATION_EQ_SUPPORT_LIST` 0x80A0 gates it,
`GET_CUSTOMIZATION_EQ_BAND_VALUE`/`SET_..._BAND_VALUE` 0x80A1/0x80A2 read and write it, `GET_..._RANGE_VALUE` 0x80A3
gives the ± range in dB). The six bytes are sign-magnitude, not two's complement: bit 7 is the sign, bits 0-6 the
magnitude (`SdkApi.Get_Customization_Eq_Brand_Current_Value`'s `Math.abs(x) - 128` decode, the exact inverse of
`MyHome.java`'s encode-side `StrictMath.abs(x) + 128`). The wire carries no frequency at all for any band
(`ui/home/MyHome.java`'s six sliders are named `genre_seek_bar1`..`6`, nothing else); PairFree draws the curve on the
same brand-neutral frequency set `BandEq.eqPresetOnlyBandsHz` already gives any six-band curve (62/250/1000/4000/
8000/16000 Hz), for labelling only, since nothing on the wire depends on them (`data/completeness.json`:
`philips-eq-band-frequencies-cosmetic`).

Named presets (`GET_EQUALIZER_STATUS`/`SET_EQUALIZER_STATUS_VALUE`, 0x8091/0x8092) are not sent: the wire byte for
each preset name is each model's own screen's own index (`MyHome.java` sends `soundType.index`, which is 1/2/3/4 for
the first four presets a given screen shows, 0xFF for Custom, 0x4F for "Custom Plus"), and `EqualizerSupport.java`'s
bit order does not match that index order, so there is no single id-to-byte table across the catalogue's 93 models;
building this needs each model's own screen read (`data/unused_ids.json`: `PhilipsCommands.GET_8091`,
`.SET_8092`). A nine-band "Custom Plus" curve (`CustomEqPlusSupport`/`CUSTOMIZATION_PLUS_EQ_BAND_VALUE`) exists on
some models and is not built either (`data/completeness.json`: `philips-custom-eq-plus`). Checked:
`ui/home/MyHome.java`'s preset send call sites and `model/support/EqualizerSupport.java`'s bit order, which does not
match the byte `MyHome.java` actually sends; `model/support/CustomizationEqSupport.java`'s `CustomEqPlusSupport`
field.

### Airoha-chip models

Philips Fidelio L4, Fidelio T1, Fidelio T2 and the `name155x`/`name156x`-listed TAT/TAH/TAA codes (`Utils.java`)
run their equalizer through the Airoha chip's own NV-key path instead of the generic commands above
(`blesdk/EQDeviceFactory.getEQDevice` returns `Airoha156xEQDevice`, a 461-line class not yet read past its size and
its place in the factory; `Utils.isAirohaEq()`). PairFree checks the model's catalogue `chip` field and the runtime
`GET_CHIPSET_VENDOR` string and does not send the generic customisation-EQ commands to these models; porting
`Airoha156xEQDevice`'s NV-key writes (as JBL's and Skullcandy's PEQ already do, CLAUDE.md's Airoha NV rule) is a
registry item (`data/completeness.json`: `philips-airoha-eq`), not a hard blocker. Checked:
`blesdk/EQDeviceFactory.java` in full (which chip-chip models it routes where) and `Airoha156xEQDevice.java`'s size
and place in the factory; its NV-key layout itself is the open part.

## 6. Never sent

Firmware update (feature bit `FotaSupport`, the `830x`/`83ax` write-file family) and factory reset were not read as
exposed by any screen this pass turned up; none of PairFree's code references their ids, so there is nothing to
list in `data/unused_ids.json` for them (they were never enumerated into `data/philips/commands.json` in the first
place, unlike a command that is read but deliberately not sent). Checked: `SdkApi.java`'s `NOTIFICATION_EARPHONE_FOTA_ERROR`/`.._PROGRESS` and the `83a*` write-file constants exist, but no confirm dialog or settings screen calling them was opened this pass (CLAUDE.md's hard rule keeps both off PairFree's never-send list regardless).

## 7. Deferred (architecture gaps, not vendor-app gaps)

- PSAP (hearing-aid) mode and its own preset bands (section 4).
- The Airoha NV-key equalizer path (section 5).
- BLE-only transport for the `ble_only` catalogue models (section 2).
- The nine-band "Custom Plus" equalizer and the named-preset mapping (section 5).
- Battery-charge status (`GET_BATTERY_CHARGE_STATUS`, 0x80E0) is read by the app as a 3-bit flag but not surfaced as
  a PairFree row this pass (low priority, no dedicated UI for it elsewhere in the app either beyond an icon).

## 8. Differences from open-source projects

None found: no open-source Philips Headphones project was located to compare against (`docs/UPSTREAM.md` is
unchanged by this brand).

## 9. Open questions

- Whether `TAQ2000`/`TAQ5030`/`TAQ3000`/`TAQ2050`, `TAL9000`/`TAL8000`/`TAL7500` and `TAN7506`/`TAJT60` are earbuds
  or headphones was guessed from the catalogue's dominant naming pattern (`TA*T/A*` prefixes are earbuds in every
  unambiguous case read), not confirmed per model; a device report corrects any that are wrong.
- The custom/slide ANC level (mode 6)'s own intensity GET/SET was not traced to a specific id this pass; PairFree
  offers the mode as a plain choice without its slider for now.
