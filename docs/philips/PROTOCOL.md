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

A handful of catalogue models (`transport: "ble"` in `data/philips/commands.json`, about 17 of the 93) speak the
same frame over Bluetooth LE GATT instead (`tool/Define.java`: service `80727376-7380-8372-6965-688072797869`,
characteristic `80727376-7380-8365-8665-667669658073` used for both notify and write, MTU 256 from
`service/BleService.java`'s `requestMtu`). `PhilipsSpec.open` (`android/core/.../brands/Philips.kt`) now opens that
service (`GattUuids.PHILIPS`) when the paired device's catalogue entry says `transport == "ble"`, falling through to
`BrandSpec`'s default classic serial otherwise; it is the same frame format on either transport, so `PhilipsSession`
and `PhilipsFrameReader` needed no change.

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
`getChipsetVersion`/`getChipsetVendor` do (`Tool.bytesToString`, trimmed). `GET_BATTERY_CHARGE_STATUS` (0x80E0) is a
separate 3-bit flag (`SdkApi.Get_Battery_Charge_Status`'s `bArr[7] & 7`): bit 0 is the left earbud charging, bit 1
or bit 2 the right one (`MyHome.java`'s `updateBatteryLevel`, `(i5 & 2) == 2 || (i5 & 4) == 4`). PairFree polls it
alongside the battery percentages and shows two per-earbud Information rows, only while that earbud is actually
charging (`philips_charging_left`/`philips_charging_right`, `data/philips/rows.json`), the same convention HOCO and
GOBOULT use for their case-charging rows.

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

`GET_ANC_SUPPORT_LIST` (`GET_8020`) gates which of 0-6 a model offers. Value 7 (PSAP, a hearing-aid preset mode) is
its own row (`philips_psap_preset`), not folded into this choice, matching `choice/AwarenessDlgT6908.java`'s own
separate bottom-sheet screen. PSAP turns out to be two different command families, not one, both read in full.
`AwarenessDlgT6908.java`'s `onClick` is now built exactly as it sends: `SET_PSAP_ENTER_HA_MODE` (`0x81ef`, one byte,
0 for Natural and 1 for every other preset) then `SET_PSAP_PRESET_VALUE` (`0x81e4`, one byte: 0 Natural, 1 Balance,
2 Vocals, 3 Brightness), read back with `GET_PSAP_PRESET_VALUE` (`0x81e3`), gating the row the same GET-answered way
as every other Philips setting (`PhilipsSession.psapPreset`/`psapFrames`). The fifth preset, "My Hearing" (byte 4),
is left out of the four offered: it needs a completed on-phone hearing test and the fine-tuning blobs below, which
stay out of this release for the reason the next paragraph gives.

A second, unrelated screen (`activity/PsapPresetActivity.java`, `PSAP_EQ_BAND` Bass/Mid/Treble/Ultra x
`PSAP_EQ_CHANNEL` Left/Right/Both) builds large opaque parameter blocks through Realtek's
`com.realsil.sdk.audioconnect.hearingaid.HearingAidParamGenerator` (`generateEqVolumeBalanceParam`,
`generateGraphicEqValueParam`, `generateHaBalanceAdjustParam`, `generateHaVolumeAdjustParam`,
`generateHearingCompensationParam`) sent via `SET_PSAP_HA_EQ_BAND_VALUE` (`0x81e9`), `SET_PSAP_HA_VOLUME_VALUE`
(`0x81e7`), `SET_PSAP_HA_NOISE_REDUCTION_VALUE` (`0x81ea`) and `SET_PSAP_HA_BEAM_FORMING_VALUE` (`0x81ec`). Its
`g()`/`h()` byte-building methods (`HearingAidParamGenerator.java`, read in full) are not private and not obfuscated
— they are plain, short Java that hands off to native code: `H2dParamGenerator.native_generate_ha_data_params`/
`native_generate_ha_effect_params` (both exported, unstripped, in `lib/arm64-v8a/librtk-hearing-aid.so`, extracted
from `config.arm64_v8a.apk` inside the reference `.xapk`), plus one `native_generate_typeN_payload` per effect
(N = 3,4,5,6,8,9,11,12,13,14,16) and `WdrcPayloadGenerator.native_generate_wdrc_payload`. No public documentation or
open-source project describes Realtek's own "H2D" hearing-aid format (checked: two web searches for Realtek's
`audioconnect`/hearing-aid SDK and for OpenSCQ30 or another open-source earbuds project reading it, neither found
anything). Disassembling `native_generate_ha_data_params` (ARM64, 612 bytes, capstone) got as far as a 2-byte
`01 02` header followed by the three input arrays' lengths and a length-prefixed copy of their concatenation, before
the trail led into further undissassembled helper calls; the other ten functions were not started. This is real,
tractable native reverse-engineering (CLAUDE.md's "before saying something cannot be done"), not a dead end, but
finishing all eleven functions correctly for a hearing-aid feature is more work than this pass could safely verify;
left open as `philips-psap-fine-tuning` in `data/completeness.json` with the exact library, symbols and partial
disassembly findings above.
"Enhance nearby voices" (`GET_8025`/`SET_8026`) is a separate toggle layered on top of Awareness, not a mode of its
own.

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

Named presets (`GET_EQUALIZER_STATUS`/`SET_EQUALIZER_STATUS_VALUE`, 0x8091/0x8092) are now built: re-reading
`MyHome.java`'s `setEQEffectOn`/`setCustomPlusEQEffect`/`setEQEffectOff` (shared by both `SoundEffectFragment.java`
and `NewSoundEffectFragment.java`) found the wire byte is one fixed table on every screen, not a per-model index:
1 Bass, 2 Voice, 3 Powerful, 4 Treble, `0x3F` Custom, `0x4F` Custom Plus, 0 off. `EqualizerSupport.java`'s 20
named-preset booleans play no part in this (confirmed by grep: unused outside that class itself). What varies per
model is only which of the four named presets `GET_CUSTOMIZATION_EQ_SUPPORT_LIST` (0x80A0) byte 0 bits 0-3 say
exist; `PhilipsSession.eqPresetNames`/`eqPresetFrames` read that. A nine-band "Custom Plus" curve
(`CustomizationEqSupport.CustomEqPlusSupport`, byte 1 bit 0 of the same reply) is built the same way:
`GET_CUSTOMIZATION_PLUS_EQ_BAND_VALUE`/`SET_..._BAND_VALUE` (0x80A7/0x80A8) carry nine sign-magnitude gain bytes,
no frequency, same as the six-band curve (`NewSoundEffectFragment.java`'s `custom_plus_seek_bar1`..`9`); PairFree
shows it instead of the six-band curve whenever a model reports `CustomEqPlusSupport`, which is a superset of
adjustability, not a loss of one. Checked: `ui/home/MyHome.java`'s and `ui/home/NewSoundEffectFragment.java`'s
preset and Custom Plus send call sites, and `model/support/CustomizationEqSupport.java`'s `CustomEqPlusSupport`/
`CustomEqPlusBandNumberSupport` fields.

### Airoha-chip models

Philips Fidelio L4, Fidelio L4 SE, Fidelio T1, Fidelio T2 and the `name155x`/`name156x`-listed TAT/TAH/TAA codes
(`Utils.java`) run their equalizer through the Airoha chip's own path instead of the generic commands above
(`blesdk/EQDeviceFactory.getEQDevice` returns `EQDevice/Airoha156xEQDevice`, 462 lines). PairFree checks the
model's catalogue `chip` field and the runtime `GET_CHIPSET_VENDOR` string and does not send the generic
customisation-EQ commands to these models. Checked: `blesdk/EQDeviceFactory.java` in full, `Airoha156xEQDevice.java`
in full and `AirohaPEQControl.java`'s flow-building methods, as far as the detail below goes.

Reading the class in full past its size found it does not write RACE NV-key frames by hand the way JBL's and
Dell's PEQ do: it disconnects the generic Philips SPP service first (`BaseApplication.isSupportSpp`/`SppDisConnect`)
and reconnects over a dedicated classic SPP link to `UuidTable.AIROHA_SPP_UUID`
(`com.airoha.liblinker.constant.UuidTable`), then drives the official Airoha SDK (`com.airoha.sdk.AirohaSDK`/
`AirohaPEQControl`, 873 lines): `getAllEQSettings`/`setEQSetting`/`resetEQSetting`/`replaceEQSetting` all call
`AirohaSDK.getInst().addFlow(FlowObj(..., AirohaMessageID.PEQ_INFO, ...))`, handled by one of three bundled
`AirohaPeqMgr` implementations (`com.airoha155x.android.lib.peq`, for the `name155x` list; `com.airoha.libpeq`, for
`name156x`; a third, `com.airoha.android.lib.peq`, not opened).

Pushing the trace past `AirohaPeqMgr` into its own source (both read in full for the two chip generations Philips
actually lists) settles this completely, not partially: it is the exact protocol PairFree already has. `com.airoha.
libpeq.AirohaPeqMgr`'s NV key constants (`NVKEY_AUDIO_PATH` 0xF233, `NVKEY_AUDIO_GROUP_BASE` 0xF234,
`NVKEY_AUDIO_COEF_BASE` 0xF260, `AUDIO_CUSTOM_COEF_OFFSET` 28) are byte-for-byte `data/jbl/commands.json`'s
`airoha.peq` map (`audio_path`/`group_base`/`coef_base`/`custom_offset`, generated into `JblRace.PEQ_*` and already
consumed by `JblAirohaEq.kt`). `com.airoha155x.android.lib.peq.AirohaPeqMgr`'s own formulas (`savePeqCoef`'s
`i + 62075` for `i` 1..4, `savePeqUiData`'s `i + 61183`) resolve to 0xF27C-0xF27F and 0xEF00-0xEF03 — exactly
`JblRace.PEQ_COEF_BASE + PEQ_CUSTOM_OFFSET + offset` and `JblRace.PEQ_UI_DATA + offset` for custom slots 0-3, the
same formula `JblAirohaEq.kt` already computes for the AB155X. The struct layouts match too: `PeqBandInfo.getRaw()`
(enable, type, then freq/gain/bw/Q as four int32-hundredths, 18 bytes) is what `JblAirohaEq.planRead`/`uiData`
already decode and build; `PeqUiDataStru.getRaw()` (a rescale flag and value, then the 18-byte bands) and
`CoefParamStruct.getRaw()` (a 2-byte rate id, a 2-byte count, then the coefficients) match `JblAirohaEq.uiData`/
`coefBlocks` the same way. The RACE command ids match too (`com.airoha155x...RaceCommand.constant.RaceId`:
`RACE_NVKEY_READFULLKEY`/`WRITEFULLKEY` 2560/2561 = `JblRace.NV_READ`/`NV_WRITE`'s 0x0A00/0x0A01,
`RACE_HOSTAUDIO_MMI_SET_ENUM`/`GET_ENUM` 2304/2305), and so does the transport: `Airoha156xEQDevice`'s
`ConnectionUUID(UuidTable.AIROHA_SPP_UUID)` resolves (`AirohaLink.UUID_AIROHA_SPP_STR`) to
`00000000-0000-0000-0099-AABBCCDDEEFF`, the same classic SPP UUID already in `data/jbl/commands.json`'s
`airoha.spp_uuid` and `GattUuids.AIROHA`'s fallback. This is Dell's and Skullcandy's exact situation (both already
reuse `JblAirohaEq`/`JblRace`/`RaceChip` directly from the `jbl` package rather than each having its own copy), not
a new protocol to research (registry item `philips-airoha-eq`).

What was left was not a research gap but a scoped engineering one, now built: `Airoha156xEQDevice`'s constructor
shows the vendor's own app treats its two connections as exclusive, tearing down the main Philips channel
(`BaseApplication.getBleService().SppDisConnect()`) before opening the Airoha one, and reconnecting it afterward
(`DisconnectDeviceSpp`). `DriverHost` gained a `transport: Transport?` property (null by default, so every other
brand's `DriverHost` is unchanged), and `PhilipsDriver.runAirohaSwap` (`android/core/.../brands/Philips.kt`) uses
it: it closes `DriverHost.link` (the main channel; `ControlLink.close()` is documented safe to call at any time),
opens a second classic-SPP channel to `JblRace.SPP_UUID`, and runs a new `Talk` for it,
`PhilipsAirohaEqTalk` (`protocol/philips`), which reads the chip's name from NV key 1002 and then writes the curve
with `JblAirohaEq` exactly as JBL's and Dell's own models do. Closing the temporary channel lets
`EarbudsConnection`'s existing reconnect (unchanged) bring the main channel back, the same way it already recovers
from any other drop; no other brand's channel-opening or reconnect behaviour changed; `android/protocol/src/test/
.../philips/PhilipsAirohaEqTalkTest.kt` and `android/core/src/test/.../brands/PhilipsAirohaSwapTest.kt` check the
write and the swap. The six bands PairFree offers (100, 400, 1000, 2500, 6300, 12000 Hz, Q 2.0, index 101, all
four sample rates) are read from `Airoha156xEQDevice.java`'s own `mStringFreqs`/`mStringQs`/`createUiData`/
`setEqValue`, which take no frequency or Q from the user either, so PairFree's screen does not offer tuning here.
Scoped to the six classic-SPP Airoha models above: the six Airoha models whose main channel is Bluetooth LE
(`transport: "ble"`) reach the chip's RACE service a different way this pass did not read, so they keep the empty
EQ `PhilipsSession.isAirohaEq` already gives them, unregressed (registry item `philips-airoha-eq-ble`, section 7).
Checked: `DriverHost` in full and `PhilipsSession`'s BLE open path for these six models; `Airoha156xEQDevice`'s own
BLE connection code (as opposed to the classic-SPP path read above) was not opened this pass.

## 6. Never sent

Firmware update (feature bit `FotaSupport`, the `830x`/`83ax` write-file family) and factory reset were not read as
exposed by any screen this pass turned up; none of PairFree's code references their ids, so there is nothing to
list in `data/unused_ids.json` for them (they were never enumerated into `data/philips/commands.json` in the first
place, unlike a command that is read but deliberately not sent). Checked: `SdkApi.java`'s `NOTIFICATION_EARPHONE_FOTA_ERROR`/`.._PROGRESS` and the `83a*` write-file constants exist, but no confirm dialog or settings screen calling them was opened this pass (CLAUDE.md's hard rule keeps both off PairFree's never-send list regardless).

## 7. Deferred (architecture gaps, not vendor-app gaps)

- The Airoha-chip models' equalizer on the six Bluetooth LE models (`transport: "ble"`; registry item
  `philips-airoha-eq-ble`, split from `philips-airoha-eq` once the six classic-SPP models were built, below):
  `Airoha156xEQDevice` reaches the chip's RACE service a different way on these six than the classic-SPP
  channel swap below uses, and this pass did not read whether that is the already-open `AIROHA_SERVICE` BLE
  channel `PhilipsSession` opens for them or a second BLE channel of its own, so wiring the same swap through it
  would be guessing. They keep the empty EQ `PhilipsSession.isAirohaEq` already gives them, unregressed by the
  classic-SPP build. Checked: `DriverHost` in full, `PhilipsSession`'s BLE open path for these six models;
  `Airoha156xEQDevice`'s own BLE connection code was not opened this pass.
- PSAP's fine-tuning screen (section 4, registry item `philips-psap-fine-tuning`): the simple on/off-plus-preset
  path (`AwarenessDlgT6908`) is built; the per-band/volume/noise/beam-forming path is Realtek native code
  (`librtk-hearing-aid.so`) with eleven functions to disassemble, one started. Checked: `HearingAidParamGenerator`
  in full, the library's exported symbols, and two web searches for public documentation, as section 4 says.

Built since the 2026-12-25 integration: BLE-only transport for the `transport: "ble"` catalogue models (section 2,
`PhilipsSpec.open`); the named-preset mapping and the nine-band "Custom Plus" equalizer, once re-reading
`MyHome.java` found the wire byte is one fixed table, not a per-model index (section 5); battery-charge status
(`GET_BATTERY_CHARGE_STATUS`, 0x80E0) as two per-earbud Information rows shown only while charging (section 3); the
PSAP preset switch, Natural/Balance/Vocals/Brightness, built from `AwarenessDlgT6908`'s own two-command sequence
(section 4); the Airoha-chip equalizer on the six classic-SPP Airoha models, by giving `DriverHost` a `transport`
property any driver can use to open a second, temporary channel and letting `EarbudsConnection`'s existing
reconnect bring the main one back afterward (section 5, registry item `philips-airoha-eq`).

## 8. Differences from open-source projects

None found: no open-source Philips Headphones project was located to compare against (`docs/UPSTREAM.md` is
unchanged by this brand).

## 9. Open questions

- Whether `TAQ2000`/`TAQ5030`/`TAQ3000`/`TAQ2050`, `TAL9000`/`TAL8000`/`TAL7500` and `TAN7506`/`TAJT60` are earbuds
  or headphones was guessed from the catalogue's dominant naming pattern (`TA*T/A*` prefixes are earbuds in every
  unambiguous case read), not confirmed per model; a device report corrects any that are wrong.
- The custom/slide ANC level (mode 6)'s own intensity GET/SET was not traced to a specific id this pass; PairFree
  offers the mode as a plain choice without its slider for now.
