# Open evidence, exclusions and recording questions

The research establishes what the vendor's app serializes, parses and displays. A connected device supplies its advertised services, its feature directory and its firmware-specific replies; no recording from a Moondrop product was available to either reading. Parser-only records in [commands.json](../../data/moondrop/research/commands.json) have no send recipe. The native libraries were read and the relevant encoders run offline; native code and complexity are not given as blockers anywhere below.

## Settled by the merge

- The public catalogue is in [models.json](../../data/moondrop/research/models.json) (89 rows). The app requests it with no sign-in (`/api/v1/products/all`, `ProductType` `BT` and `USB`); the answer carries chip labels, EQ band counts, gain and Q ranges, filter lists, language codes and flags.
- `/api/v2/protocolv2/getNewest` is the privacy policy and user agreement (HTML, version 1.1.0), not a device protocol table. `/api/v2/headphone-models/list` is 31 rows of uuid and title for wired products. Neither holds device data. Checked: both fetched on 2026-12-03 and read in full (`other_public_requests` in models.json).
- The BLE EQ commit action values (0 applyAndSave, 1 applyVolatile, 2 discardStaging) are named in the app's enum objects.
- The Airoha custom EQ travels over GAIA feature 5, not RACE (PROTOCOL.md section 4).

## Missing evidence

- blocked: the catalogue does not say which control route and feature set a given product uses, nor its Bluetooth name, preset coefficients, gesture assignments or per-firmware command table; checked: the 89 list rows and four sampled product-detail replies (Space Travel 2, Pudding, MM3A, DHA15) hold catalogue display fields, manuals, resource folders and administrative metadata, and the parser at `0x5ebcb0` reads model, name, type, `istws`, `isSpeaker`, `isGamingHeadphone`, `isDacAmp`, `eqBands`, `gainRange`, `qRange` and `languageType`. The route is chosen at run time by the GAIA feature directory (`bw1.z`, `nf4.f`), the A5 capability and configuration reads (`wz6.d`) and the USB descriptors (`pv5`), so only a connected device or a recording of one settles it. evidence: models.json; status: read.
- blocked: model and firmware applicability and real hardware acceptance need an owner-supplied recording or a tested device; checked: the GAIA feature and version enumeration (`bw1`, `nf4`), the A5 capability reads and the descriptor-based USB routing. `models.json` lists 20 local names and 89 catalogue rows with explicit inference, not tested matches. No recording or device was supplied or contacted. evidence: models.json evidence pointers; status: read.
- blocked: fields the app keeps without a meaning need a labelled recording or the owner's screenshots; checked: `kz5.G` validates only TWS 1 to 3; `e06` keeps the multipoint timeout as a raw byte with no unit; `o06`, `x05` and `wi4` accept six single-button actions with no stock Flutter gesture-label call site; TouchV3's last two labels (DoubleTap, TripleTap) do not say whether they are physical triggers or the double and triple slots; curation categories 0, 1 and 255 (`eu3`) have no descriptive names in the compiled app. The transport bytes are documented where they exist and the missing meanings are not invented. evidence: kz5; e06; o06; x05; zf1; wi4; `libapp.so` at `0x965600`; status: read.
- blocked: SDK declarations with no stock request builder cannot become writable support without another permitted input or a recording; checked: all 38 `ff4` features, plugin dispatches and generic forwarders. The legacy ANC, voice, gesture and statistics paths hold parser-only or failure-only identifiers; `fz5` names curation setters but `oz0`'s generic path implements only mode 4 and switch 42; BASIC slots 6, 8, 11 and 16 have no operation in `kz5`. Null payloads and `ignored_dispatch_slots` in commands.json mark them. evidence: fz5.E; oz0.w; bz5; sz5; bw1; yz5; kz5; status: read.
- blocked: bit-for-bit equivalence with Android's libm and full device behaviour need real-app reference output or a recording; checked: the ARM64 `BytesUtils`, Q8.8, SPV IIR, Airoha PEQ and Synopsys EQ core functions ran offline with host mathematical imports, and the independent equations match 15 SPV, 18 Airoha and 30 Synopsys outputs exactly. The Synopsys JNI inverse truncates coefficient ints to 16 bits, and the core inverse tests do not bypass that. evidence: the contributor's `verification.json` (added to pull request #183 on 2026-12-04, in `data/moondrop/research/`) and the native entry points in PROTOCOL.md; status: emulated.
- blocked: a complete privacy-safe radio-name table for every product is not in the app; checked: the local name-list initialiser at `0x8c5d1c` and the model predicates. Four character-edition names are kept as neutral alias slots in `apk_local_entries` and must never be used as discovery strings; the catalogue holds those four editions under their own names. Other model-only or normalised names are not turned into advertised names. evidence: models.json; status: read.
- blocked: speaker linking, party and stereo groups, RGB effects and alarms need a named-model screen or capture; checked: `r20` and `v20` source-BLE identifiers, the `k40` and `wz6` handlers, all `ff4` plugins and the USB controls. The local A5 route has volume, source, microphone, EQ and power plus metadata and no named link, party, light or alarm message; white-noise playback has its own minute timer, which is not a proven speaker alarm. evidence: r20; v20; k40; wz6; vp; product parser; status: inferred.

## Differences between the readings that the app does not settle

- **Audio Curation mode values.** The app's parser names the mode types 1 static ANC, 2 leakthrough ANC, 3 adaptive ANC, 4 adaptive leakthrough ANC (`fz5`). Mooncontroller reports from Space Travel 2 and Golden Ages 2 hardware that writes use 1 off, 2 ANC, 4 transparency, 3 anti-wind, with reads indexing the same four as 0, 1, 2, 3; MiuixMoondrop reports only off, ANC and transparency for EDGE. A recording of the official app on one of these models, switching modes with reads before and after, settles which table a model uses. The `critical` note on the `08:03` record keeps one more app discrepancy in this feature as the app has it.
- **ANC V2 on Pudding.** MiuixMoondrop gives 0 off, 4 ANC, 2 transparency, 3 anti-wind, 1 adaptive for Pudding on Classic SPP. The app reads and writes the V2 mode as one byte (`cz5`, `od`) and the records give no names for its values.
- **DAC gain index.** Mooncontroller reports 0 high, 1 medium, 2 low on Space Travel 2; the app keeps the value as a raw index (`xz5`).

## Still to read in the app

Each item is something the app's code can settle; none is blocked.

- Settled 2026-12-04 for Touch V2 (the app's string pool holds the English labels Single Tap, Double Tap, Triple Tap, Press and hold for 1 s and 3 s; No function assigned, Play/Pause, Previous Song, Next Song, Start Voice Assistant, Noise Reduction Switching; PairFree builds it). Still open: which Flutter selectors label the Touch V3 and V4 action IDs and which slots each screen enables, and the separate ANC V3 mode and strength selectors from the settings route to `ie`.
- Prompt languages: blocked: the code gives the languages no index, and the voice index looks like the index of a prompt-tone package of the vendor's server; checked: the Voice Settings page's strings are `promptToneLanguageZh`, `En`, `Ja`, `Ko` (localisation getters at `0x8bf510` to `0x8bf5c0`, reached only through the locale lookup at `0x8bf420`, never as a table), the page loads `GET /api/v1/ota-config-voices/all` (`0x103a4d0`, cached as `cachedVoiceList_`) and `related-product-ota/search`, `OTAPage _getDefaultPromptToneOtaFile` takes `promptToneIndex=0` as the default package, and a fetch of `ota-config-voices/all` without the page's parameters answered HTTP 400 on 2026-12-11 (the parameter names are not in the code read). That points to a package delivered by the OTA route (never sent), but the page's own call was not traced to the end.
- Settled 2026-12-20 from the Flutter localisation getters (each loads its English text and key, then calls the lookup at `0x608a18`; 1,855 pairs extracted): head tracking has three states, `head_tracking_0` Fixed, `head_tracking_1` 30° Tracking, `head_tracking_2` Full Angle Tracking (getters `0xaa4f14`, `0xaa4ec0`, `0xaa4e6c`), written as the integer on spatial command 4 (zf1.I, jx4 case 7); PairFree's row is now that three-way choice. The multipoint timeout's choices are `double_device_timeout_0..4` Off, 5, 10, 30, 60 min (title "Multipoint Connection Timeout"); the power timers are `timeout_power_off1..5` 10, 20, 30, 60 min, Off (shutdown) and `timeout_power_sleep1..5` 5, 10, 15, 30 min, Off (standby), each with a custom entry. Where they live: the shutdown and standby timers are built by the function at `0xa9e138`, a page whose entries are keyed `lrChannelReverse`, `autoSleep`, `voice`, `digitalGain`, `promptTone`, `sensor`, `dualMicEnc`, `led`, `inputSource`, `powerSleep`, `powerOff` with routes such as `/dualmicenc`; the Java side shows what it sends (zf1 `setPowerOffTimeout` and `setStandbyTimeout`, `oz0` case 4/default, class `l06`): GAIA feature 25 (POWER_TIMEOUT), read 1 and write 2 for shutdown, read 3 and write 4 for standby, two bytes (enabled, minutes clamped 1 to 255). Built 2026-12-20 as `power_off_timer` and `standby_timer` (Off keeps the last minutes the earbuds reported). The multipoint timeout is the same ONEBRINGTWO feature as the dual-device switch (feature 20; `zf1.K` -> `oz0` -> `e06.B(4, n)`, read command 3, one byte); built as `multipoint_timeout` with the byte taken as the index of the five labels (Off, 5, 10, 30, 60 minutes; the index is inferred from the label keys, not seen on the wire). Earlier docs listed these as never sent; that was the earlier agent's choice, not a rule, and a timer setting is not a power-off action.
- (open) Where Pill 2 and Flash lead from the Flutter branches at `0x8314e8` and `0x8c5db8`, and what BOLERO at `0x992328` and MOONDROP X at `0xb361fc` and `0xb37fa4` select. The catalogue has no row for these four names.
- Settled 2026-12-11: the Space Travel 2 Ultra's extra EQ entry is the preset tag group "game" (see PROTOCOL.md section 15), not a device route. The EQ path per model still follows the GAIA feature directory (the Space Travel 2 lists feature 5), and the 9ECA writer is the MM3A speaker's, which the owner deferred.
- The production MM3A editor: how it labels the commit action values and whether it queries the new revision after an edit (the debug panel groups the action under submit and discard at `0xaaccc4`).
- The wireless microphone: the Flutter API and screen that map gain, pairing, broadcast and output to PDUs inside the transport described in PROTOCOL.md section 18, and the product labels (the catalogue has no microphone class).
- Storage replies: the response decoders, the file list parser, media preparation, timer units and model gating beyond what PROTOCOL.md section 14 records.

## Settled 2026-12-11 (issues #104 and #108)

- **Legacy touch, "nothing".** An action without a gesture is the byte 0: the app reads ear 0 as UNKNOWN and gesture 0 as UNDIFINED (`gg1.a`, `nm1`), the write of its page (`hx4`, default branch) sends the whole
  eleven-byte array with `0xFF` for each slot to keep, so "nothing" cannot be `0xFF`, and the Space Travel 2's owner sees "nothing" in the app. PairFree offers it and writes 0. Not tried on earbuds.
- **Legacy touch, volume.** The Space Travel 2's owner finds no volume control in the app and PairFree's two volume actions did nothing, so `tables.legacy.unavailable` hides them for that product.
  The page's own rule is a flag the Dart side sets from an event (the item builder at `0x96f6f0` hides `volumeUp` and `volumeDown` when it is set, `0x837934` stores it); which products set it is not traced
  (checked: `libapp.so` at `0x96f3b0` to `0x971200` and `0x836ba0` to `0x838100`, the page's three late fields, the Java side's `zf1` and `hx4`; no table of products found), so no other product is listed.
- **The Pill's Sound tab.** The session reported its equalizer to the screen through no key (`Talk.eq` stayed null), so the Sound tab never opened for any Moondrop session although the Pill's
  feature-5 replies parse (five bands, six presets, a pre-gain of -186/60 dB). `eq` now is the bands and presets once they are there, in the GAIA, SPV and Jiu sessions.

## Never send

Nothing was transmitted during this research. The exclusions name hazardous operation classes; their request bodies are deliberately left out. Normal EQ persistence is documented separately and is not firmware upload or reset.

| Exclusion | Identified scope | Evidence | Status |
| --- | --- | --- | --- |
| Immediate power off | A5 BLE `04`; GAIA feature `18` command `01`; SPV `2F` | r20; k40; sh1; j06; wi4 | read |
| Timed power and standby changes | GAIA feature `19` setters `02` and `04`; SPV `2E` setter | l06; oz0.w; q95; wi4 | read |
| Codec switches with a restart warning | GAIA feature `10` setters `04` LDAC and `06` LHDC; `03` LC3 conservatively (an LC3 restart warning is not proven) | oz5; jx4.w; Flutter restart warning | inferred |
| SPV factory reset, EQ reset and pairing clear | SPV `17` factory, `05` EQ reset, `36` clear dongle and headset pairing | wi4; q95; y95 | read |
| Generic gesture reset | GAIA feature `0B` command `06` | yz5.E | read |
| Bluetooth identity change | GAIA feature `15` command `02` | mz5; oz0.w | read |
| Destructive audio-file operations | GAIA feature `1D` commands `20` delete and `21` format | vp; gz5; oz0.w | read |
| Synopsys getter with a default-setting side effect | Freeman3 `getEQParam` on first connection calls `setDefaultAvailable` and writes default live EQs; not a harmless read | FreemanCnxtUsbDevice | read |
| The GAIA upgrade family and its automatic follow-ups | Feature `06` commands and notifications; the BASIC cross-update-required notification must not start an upgrade | x06; kz5.y; wj3 | read |
| Airoha, Bluetrum and JieLi firmware routes | All prepare, start, apply, cancel and release FOTA or OTA calls, including version helpers that initialise the updater | ua; s60; c23; j23 | read |
| USB update, bootloader and ISP routes | SPV `FF` enter update, `startSpvUpgrade`, Bluetrum HID upgrade, JieLi USB OTA, KTMicro ISP, native firmware symbols | uv5; uu5; j23; t63 | read |
| Unknown runtime reboot, reset, power or update commands | Any class selected by metadata the app does not carry; no numerical guesses | updater and debug handlers | inferred |

The SDKs carry many firmware internals; they are accounted for by operation family and bridge entry point, and no update encoder is described.

## Differences from other projects

Recorded in [docs/UPSTREAM.md](../UPSTREAM.md) with the evidence. In short:

- The app's 9ECA client needs write characteristic `0001` and notification characteristic `0003` (`x30`, `z30.k`); outside descriptions also list `0002`, `0004` and `0005`.
- The app's battery parser (`lz5.E`) reads a flat run of role and level pairs and strips no count; an outside example shows a count prefix. Confirm the variant on the device before adding a parser branch.
- Shared chip or library names (Airoha, Qualcomm, JieLi) do not mean a shared PairFree protocol: Moondrop's Airoha EQ is GAIA, its GAIA namespace is vendor `001D` with its own byte order and scales, and its A5 source-control service is a family of its own.

## Questions for a recording

Only existing or independently supplied captures are asked for. Remove addresses, serial-like values, account details and personalised names. Never ask for a reset, reboot, power or update action.

| Question | Evidence that would settle it |
| --- | --- |
| Which product uses which route and features? | App version, firmware, the product and a service-discovery or feature-enumeration log with UUIDs, directions and timestamps |
| What do the curation mode values mean on each model? | The official app switching modes, with the read before and after each change |
| Ambiguous controls and units: the six single-button slots, TWS state, multipoint timeout, TouchV3 physical gestures, raw source labels | Screenshots and one labelled, reversible selection with its before and after reads |
| Which storage reply variant does a firmware use? | LIST, INFO and status replies with file names replaced by neutral placeholders of equal length, and no audio |
| Does the EQ persist, and what do unsolicited reports look like? | An ordinary save, volatile and discard sequence with revisions, and a battery or link notification capture |
| Speaker-only functions | Screens of a named model showing whether linking, party, stereo, lights or alarms are offered, and a trace if one exists |
