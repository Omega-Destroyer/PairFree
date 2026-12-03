# Open evidence, exclusions and recording questions

The static hand-off accounts for the supplied local control paths and identifiers. The remaining unknowns below concern prohibited server access, missing model/capture data, privacy exclusions or interpretations that the supplied app does not publish. Parser-only records explicitly lack send recipes. The native libraries were inspected and relevant encoders emulated; native code and complexity are not asserted as blockers.

## Missing evidence

- blocked: needs server data: app requests /api/v1/products/all and /api/v2/headphone-models/list; vendor servers must not be contacted. The supplied files do not include those responses, so the complete model catalogue, numeric product IDs, chip/backend assignment, model-specific band bounds/presets/languages and flags cannot be populated reliably; checked: actual request sites libapp.so @0xfe9ddc/@0xfe9e44 and @0x107b654; cachedHeadphoneModelList branch @0x107b418; product parser @0x5ebcb0 reads model/name/type, istws, isSpeaker, isGamingHeadphone, isDacAmp, eqBands, gainRange, qRange, languageType. All six split asset/resource inventories were examined. evidence: those app sites; input-hashes.json; status: read.
- blocked: needs server data: app request /api/v2/protocolv2/getNewest; the remote protocol/version table and its cached response are missing and cannot be fetched under the rules; checked: actual request @0x1051e98, cachedProtocolV2 @0x1051c88 and envelope parser @0x8526c0. These supplied inputs contain no corresponding response. evidence: those app sites; status: read.
- blocked: model/firmware applicability and actual hardware acceptance require owner-supplied evidence; checked: GAIA runtime feature/version enumeration in bw1/nf4, A5 capability/config reads in wz6 and descriptor-based USB routing. models.json contains20 local candidates/alias groups with explicit inference, not20 device-tested matches. No recording or physical device was supplied or contacted. evidence: models.json evidence pointers; bw1.z; nf4.f; wz6.d; pv5; status: read.
- blocked: app-silent semantic fields require a labelled recording or owner UI evidence rather than guessed values; checked: kz5.G only validates TWS1..3, e06 preserves a raw multipoint timeout without a unit, o06/x05 and wi4 accept six single-button actions without a stock Flutter gesture-label call site, and TouchV3's final DoubleTap/TripleTap labels do not distinguish physical triggers from its double/triple slots. Curation eu3 categories0/1/255 have no descriptive singleton names in the compiled app. Transport bytes are documented where present; their missing physical meanings are not invented. evidence: kz5; e06; o06; x05; zf1; wi4; libapp.so @0x965600; eu3/hu3; status: read.
- blocked: SDK declarations with no stock request builder cannot safely become writable support without another permitted input or recording; checked: all38 ff4 features, plugin dispatches and generic forwarders. Legacy ANC/voice/gesture/statistics paths include parser-only or failure-only IDs. fz5 names curation setters but oz0's generic path implements only mode4 and switch42. BASIC ignored slots6/8/11/16 have no operation semantics in kz5. Null payloads and ignored_dispatch_slots in commands.json distinguish these cases; this is an absence of app-provided request information, not a claim that the code was not read. evidence: fz5.E; oz0.w; bz5; sz5; bw1; yz5; kz5; commands.json coverage notes; status: read.
- blocked: bit-for-bit Android-libm equivalence and full app/device behaviour require real-app reference output or a recording; checked: actual ARM64 BytesUtils, Q8.8, SPV IIR, Airoha PEQ and Synopsys EQ core functions ran offline with host ordinary mathematical imports. Independent equations match15 SPV, 18 Airoha and30 Synopsys outputs exactly. This does not certify every numerical input, physical acceptance, persistence or acoustic output. Synopsys JNI inverse explicitly truncates coefficient ints to16bits; core inverse tests do not bypass that discrepancy in a real implementation. evidence: verification.json; native entry points in PROTOCOL.md; status: emulated.
- blocked: a complete privacy-safe radio-name/edition table is not supplied; checked: local name-list initialiser @0x8c5d1c and model predicates. Four character-edition names were neutralised under the no-personal-name rule; their neutral labels must never be used as discovery strings. Other model-only/normalised names are not fabricated as advertised names. evidence: models.json per-entry pointers; status: read.
- blocked: possible speaker linking, party/stereo groups, RGB effects and alarms need a named-model UI/capture or missing catalogue evidence; checked: r20/v20 source-BLE identifiers, k40/wz6 handlers, all ff4 plugins and USB controls. The local A5 route has volume/source/mic/EQ/power plus ordinary metadata; no named party/link/RGB/alarm message is defined there. White-noise playback has its own minute timer, not a proven speaker alarm. No unsupported-feature claim is made for unknown firmware. evidence: r20; v20; k40; wz6; vp; product parser; status: inferred.

## Never send

Nothing was transmitted during this research. These exclusions identify hazardous operation classes; omitted request bodies are deliberate. Normal EQ persistence is documented separately and must not be confused with firmware upload or reset.

| Exclusion | Identified scope | evidence | status |
|---|---|---|---|
|Immediate power off|A5 BLE04; GAIA feature18(hex) command01; SPV2F|r20; k40; sh1; j06; wi4|read|
|Timed power/standby changes|GAIA feature19 setters02/04; SPV2E setter|l06; oz0.w; q95; wi4|read|
|Codec switches with restart warning|GAIA feature10 setters04LDAC/06LHDC; conservatively03LC3 as well (independent LC3 restart warning not proven)|oz5; jx4.w; Flutter restart warning; commands.json exclusions|inferred|
|SPV factory reset, EQ reset and pairing clear|SPV17factory, 05EQreset, 36clear dongle/headset pairing|wi4; q95/y95|read|
|Generic gesture reset|GAIA feature0B command06|yz5.E|read|
|Bluetooth identity change|GAIA feature15 command02|mz5; oz0.w case3|read|
|Destructive audio-file operations|GAIA feature1D command20delete/21format|vp; gz5; oz0.w|read|
|Synopsys getter with default-setting side effect|Freeman3 getEQParam on first connection calls setDefaultAvailable and performs default live-EQ writes; do not use as a harmless read|FreemanCnxtUsbDevice.getEQParam/setDefaultAvailable|read|
|Entire GAIA upgrade family and automatic follow-ups|Feature06 commands/notifications; BASIC cross-update-required notification must not initiate an upgrade|x06; kz5.y; wj3|read|
|Airoha/Bluetrum/Jieli firmware routes|All prepare/start/apply/cancel/release FOTA or OTA, including version/info helpers that initialise the updater rather than a proven isolated read|ua; s60; c23; j23; firmware SDKs|read|
|USB update/bootloader/ISP routes|SPVFF enter update, startSpvUpgrade, Bluetrum HID upgrade, Jieli USB OTA, KTMicro enter/run ISP, native firmware/reset/update operations|uv5; uu5; j23; t63; native firmware symbols|read|
|Unknown runtime reboot/reset/power/update commands|Any such class selected by missing server metadata; no numerical guesses or payload recipes|remote-protocol request/consumer; updater/debug handlers|inferred|

The native SDK contains many firmware internals; this hand-off accounts for them by excluded operation family and bridge entry points, not by redistributing update encoders or instructions. No factory/default operation is proposed as a verification experiment. BLE commit0D has now been resolved as apply/save, volatile, discard-staging; it is no longer incorrectly classified as an unknown reset.

## Differences from other projects

PairFree is the only external implementation repository consulted. Its local clone is GPL-3.0; it was read for protocol-family and data conventions, and no code was copied. No outside project supplied missing MOONDROP bytes. Vendor bundled SDKs are source evidence only, not code for redistribution. evidence: local PairFree/LICENSE; README; docs/devices; 22protocol documents; data and protocol framing source; status: read.

- PairFree's Fairbuds/Airoha control path documents RACE. MOONDROP's ordinary Airoha custom EQ computes native coefficients but transports them through GAIA feature05 commands06/07/08. Shared chip/library names do not prove a shared retail control protocol; checked: PairFree/docs/fairbuds/PROTOCOL.md against ua.a/ix4.w/k1.w. evidence: named sources; status: read.
- Existing PairFree GAIA support does not establish MOONDROP's vendor namespace, model gates, byte-order/scaling conventions, feature semantics or optional LE wrapper; checked: PairFree sennheiser/fairbuds framing against pz5/m06/e94/n73/m73/c06/qy. The app is authoritative for the differences in PROTOCOL.md. evidence: named sources; status: read.
- The A5 source-control service is a separate family from both normal GAIA and RACE; checked: PairFree protocol headings against p40/wz6/qz6. No matching existing family was established. evidence: those sources; status: inferred.

## Questions for owner-supplied evidence

Only existing or independently supplied sanitised captures/reference output are requested. No agent action on Bluetooth, USB or vendor services is authorised. Remove addresses, private identity values, account details and personalised device names. Never request reset/reboot/power/update actions or an unknown command to fill a gap.

| Question | Exact evidence that would settle it | checked / evidence | status |
|---|---|---|---|
|Which stock model uses which route/features?|App version, firmware, stock model and an existing service-discovery/feature-enumeration log with UUIDs, packet direction and relative timestamps|checked: runtime GAIA/A5/USB selectors and no supplied recording|inferred|
|Complete catalogue/protocol gates?|An already-exported local cached response for the three requests above, stripped of personal/account data; no new agent fetch|checked: local request/cache consumers and absent response files|read|
|Ambiguous controls and units?|Screenshots plus an existing trace of one labelled reversible UI selection and its ordinary before/after reads: six single-button slots, TWS state, multipoint timeout, TouchV3 physical gestures, raw source labels|checked: source-side bounds known, physical labels absent or ambiguous in compiled consumer|read|
|Storage compatibility variant?|Existing LIST/INFO/status replies for one stock firmware, with file names replaced consistently by equal-byte-length neutral placeholders and no file/audio contents|checked: heuristic8-format LIST decoder, raw INFO forwarding and unlabelled upload-state code|read|
|Actual EQ encoder equivalence?|Local app encoder output for the numerical cases in verification.json, plus named backend/rate; no need to send coefficients to hardware|checked:15/18/30 mathematical comparisons with offline native functions|emulated|
|Persistence and unsolicited reports?|An existing ordinary save/volatile/discard EQ trace with revisions and a previously made battery/link notification capture; no reset or unlabelled action|checked: BLE commit enums resolved, hardware persistence and battery sentinel interpretation unrecorded|read|
|Speaker-only functions?|Named-model screens showing whether linking/party/stereo/lights/alarms are exposed, and an existing trace if available|checked: A5 enum has no such named controls; remote alternatives unknown|inferred|

## Static checks completed

Local work traced Java/DEX builders and consumers, Flutter AOT call paths/constants, native ELF exports and the reachable DSP functions. DEX resolved the legacy overlapping c06.H writer and SPV Q/gain naming issue. The unsafe legacy writer is excluded as a backend variant rather than silently repaired. Native inverse truncation, UI defaults, heuristics and the side-effecting Synopsys getter are preserved as discrepancies. All remaining unknown request/semantic fields above state which app paths were checked. Evidence: PROTOCOL.md sections4, 6, 8..15; commands.json coverage/evidence; verification.json. Status: read.
