# MOONDROP static interoperability research

Vendor: **MOONDROP**. App: **MOONDROP**, Android package `com.moondroplab.moondrop.moondrop_app`. Supplied version **2.28.0c-261203ai**, version code **100041**. Research date: **2026-12-03**. This identifies the supplied files, not the newest public release. Evidence: base AndroidManifest.xml read with apkanalyzer. Status: read.

This hand-off covers the app's local Bluetooth and USB control paths, including its speaker/source route, and provides independent mathematical specifications for the reachable SPV, Airoha and Synopsys EQ encoders. **It is not complete retail-model support:** catalogue/protocol responses are missing, per-firmware applicability remains unrecorded and parser-only SDK IDs are not send recipes. Unknowns and unsafe operations are explicit in OPEN.md and each record. Evidence: supplied split inventories; Java/DEX/Flutter/native paths cited in the following files. Status: read.

The Bluetooth families are Qualcomm-style **GAIA v3, vendor001D**, already known to PairFree, and a separate **A5 version1 source/speaker BLE** protocol. The normal Airoha EQ control path carries its generated coefficients over GAIA, not an assumed RACE setting command. USB/SPV, Synopsys GOLEM, Comture and Jiu have separate formats. Evidence: nf4/pz5/e94; p40/wz6; ua/ix4; k45/wi4; CafCmdHelper; q51. Status: read.

## Coverage at a glance

- **20 local model/candidate/alias entries**, including MM3A speaker; 20 is not a count of confirmed supported retail products. Four edition aliases are neutral labels under the privacy rule. No numeric vendor catalogue IDs were fabricated. EDGE2's one descriptor pair is explicitly USB-scoped. Evidence: models.json per-entry pointers. Status: read for source inventory, inferred for the stated candidate classifications.
- **383 message/operation records**: 175 read, 121 write, 64 notification, 23 unresolved. Write count includes exclusions; it is not a set of permitted transmissions. All records include evidence/status. **38 GAIA feature declarations** and **23 storage identifiers** are accounted for separately and are not added to that count. Evidence: commands.json; ff4; vp; plugin/build/parse paths. Status: read.
- **114 settings/surface rows**, including separate backend encodings and SDK-only interfaces; this is not 114 distinct switches on one product. Battery, ANC, EQ, touch/buttons, in-ear, multipoint, voice, codecs, spatial, source, volume, mic, timers, find and file playback are covered or explicitly marked app-silent. Speaker linking/lights/alarms have no identified local A5 commands and remain a model/capture question. Evidence: settings.md per-row pointers. Status: read.
- **11 verification groups** document actual offline ARM64 helper/core execution, mathematical comparisons and byte observations. Tests overlap; do not sum groups as independent cases. Independent equations matched **15 SPV, 18 Airoha, 30 Synopsys outputs exactly**. Evidence: verification.json; native entry points in PROTOCOL.md. Status: emulated.

Not checked on hardware: acceptance of writes, acoustic behaviour, persistence, real notification timing, current retail coverage or actual Android-libm last-bit output. No device recording was supplied. No vendor service was contacted, so missing remote tables are not replaced with guesses. Evidence: permitted input/workflow inventory; OPEN.md missing-evidence list. Status: read.

## Files in this hand-off

| File | Contents | evidence | status |
|---|---|---|---|
| PROTOCOL.md | Transport setup, framing, receive/queue rules, three hand-worked read examples, backend EQ packaging, three coefficient specifications, storage and SDK/phone-side boundaries | Named builders/parsers and native offsets in each section; confidence detail: read; emulated where marked | read |
| models.json | Names, kind, radio-name evidence, typed IDs, chip/features and cautious applicability | Per-entry source pointers; confidence detail: inferred except individual facts marked read | inferred |
|commands.json|Namespaced IDs, direction, exact layouts where present, values, reply, screen, model/version gates, coverage and exclusions|Per-record evidence|read|
| settings.md | Screen/function map and backend representations, including speaker/source controls and all identified USB settings | Per-row evidence; confidence detail: read or inferred per row | read |
| OPEN.md | Missing evidence with checked paths, Never send, differences from PairFree and exact recording questions | Checked source paths supplied for each item; confidence detail: read or inferred per item | read |
|verification.json|Own factual numerical inputs, generated outputs and comparisons; no vendor function bodies|Offline helper/core entry points and harness observations|emulated|
|input-hashes.json|Six APK fingerprints and all 39 analysed/inventoried arm64 ELF fingerprints|File bytes from supplied APKs|read|

## Inputs and SHA-256

All six splits were unpacked and inspected. The arm64 split contains the Flutter snapshot/native libraries; language/density splits contain manifest/resources rather than an alternate local device catalogue. APKs, assets, native binaries, firmware, credentials and decompiled/disassembled code remain local and are absent from this folder. Evidence: zip central directories, split manifests, resource/asset inventory and ELF symbol inventories. Status: read.

| Input file | SHA-256 | evidence | status |
|---|---|---|---|
|base.apk|0d83431be40daa3734e33e3f22856e3792f2862b9d047f60b7498d2a5e5217c6|Supplied APK bytes|read|
|split_config.ar.apk|04bdcf9b99bf30213255d8241d27db9a2168d82398e7717b6fa2094a68128926|Supplied APK bytes|read|
|split_config.arm64_v8a.apk|93a9b645eca09bbc787a2280f0466f2ae6b82c3d5a6e718f5036280c4f880fd2|Supplied APK bytes|read|
|split_config.ru.apk|2501278b4f7094128dc4f6edccc2ef719a723eb219c192e30c9bd316a95f810d|Supplied APK bytes|read|
|split_config.tr.apk|6858977a9127f91fa9041830699d45b0461e445f6395b561fdc63819384d2fd2|Supplied APK bytes|read|
|split_config.xxhdpi.apk|ff7490eba5021374640e25a582049d50b1b07f1c71626836b3ecdff787e7f265|Supplied APK bytes|read|

All39 arm64 ELF hashes are in input-hashes.json; hashes of the principal protocol/DSP native inputs are repeated below for convenient verification. The other libraries were inventoried and inspected according to reachability; bundled SDK/media code is not itself proof of an app control feature. Evidence: ELF symbol inventory, bridge call graph and named files. Status: read.

| Native input | SHA-256 | evidence | status |
|---|---|---|---|
|libapp.so|742010244a1f630a20228e7eb5152c7689f7952b6f7ebf81032049107a493cd8|ELF extracted from the hashed arm64 APK|read|
|libcxaudiodsplib_embca_jni.so|c502a148d3a002c1835447a864e6b61d73fa50354f743a764f5265ce2f7b5e5a|ELF extracted from the hashed arm64 APK|read|
|libCxAudioHidLib.so|e3b58275c7421029be587218c35d8b997a9616a98c8e9795fc4c7db88d6e22cd|ELF extracted from the hashed arm64 APK|read|
|libmoondrop_rust_test.so|ffe132e0bb917d036009e9b7b51437d32dd47d331d60c33a568b9a77a83427a2|ELF extracted from the hashed arm64 APK|read|
|libnative-anc-1568.so|0a099d44d7a5483e5639f034ab8c8afc08c885646271c083faad8309f1a0e778|ELF extracted from the hashed arm64 APK|read|
|libnative-anc-158x.so|79b036f4feb70c17c183a6d2ff7e4003d54a4aa69bc76aa51bb15dfe2b58ab02|ELF extracted from the hashed arm64 APK|read|
|libnative-anc.so|5462ffe1efb5047483e5a39229629df74ea52b268415d73b317b77fb07041c98|ELF extracted from the hashed arm64 APK|read|
|libnative-ha.so|2ffa977d3800d58827051fc684f63b657161d906d132e009d5809289f678d568|ELF extracted from the hashed arm64 APK|read|
|libnative-peq.so|ffa603fecd3e496a12c5b1f541b56b2c83566801f19200db9ed92cc27bb0ee68|ELF extracted from the hashed arm64 APK|read|
|libutils-lib.so|de120a6eaaa63ea0c56455fd4548ac660d155a88972eb0e8ffe2d0a190998628|ELF extracted from the hashed arm64 APK|read|

## Verification and methodology

JADX 1.5.7 read Java/Kotlin DEX output. Android apkanalyzer independently checked problematic DEX methods, including overlapping c06.H band offsets, SPV field ordering and the legacy button lambda that JADX failed to render. LLVM ELF tools inventoried39 bundled arm64 native libraries and disassembled relevant code. Blutter's adapted no-analysis loader read Dart 3.15.0-118.1.beta snapshot 3d20a5ddcccc3190bf086bc37d678162. Its high-level analyser did not build and entry/payload labels were inconsistent on this snapshot, so cited Dart addresses were cross-checked against whole-section LLVM disassembly and the constant pool. Evidence: local tool logs, DEX checks, ELF inventories and libapp-all/annotated disassembly retained in work/. Status: read.

Unicorn 2.1.4 executed the actual ARM64 integer writer, Q8.8 writer/reader, SPV IIR, Airoha PEQ and Synopsys EQ core functions. Local harnesses supplied ordinary allocation, memory, sorting and mathematical imports; they never opened device transports or ran an app process. Airoha native comparators were checked before the host sort adapter was used. Mathematical specifications were independently implemented locally and compared with saved native outputs, including the difficult global Airoha headroom branch and Synopsys Float32/32-neighbour search. Evidence: verification.json groups and PROTOCOL.md sections11..13. Status: emulated.

| Verification | Cases / result | evidence | status |
|---|---|---|---|
|BE integer writer|5 BE16/BE32 outputs match|BytesUtils::putIntToByteArray @0x6b7f8|emulated|
|Q8.8 scalar codec|10 positive/negative/half-step vectors|SpvCodecNative @0x79484/@0x79544|emulated|
|Airoha PEQ output|4 single-band, 8 multi-band, 6 stress native cases; 18 complete byte outputs matched equations|libnative-peq setParam/set_peq_point/generate_cofe/change_rescale_cofe/get_cofe_count/get_cofe_param|emulated|
|SPV IIR|Five filters initially; 15 coefficient-vector comparisons all exact, including saturation|IIRFilterCalculator::computeIIRFilter @0x6ad94|emulated|
|Synopsys EQ|10 initial plus20 additional native cases; all 30 match equations, neighbour choice and exponent|CxAudioConvertEqParams2Coeffs @0x2abc; EqDesign/EqDesignFx/search|emulated|

The Synopsys core inverse test is deliberately distinguished from its JNI inverse adapter, which truncates coefficient inputs to 16 bits. Receive defaults are distinguished from device data. The unsafe overlapping GAIA legacy writer is excluded rather than silently repaired. The first-connection Synopsys getter's default-EQ writes are excluded as a side effect. These are app discrepancies, not implementation advice to reproduce a defect. Evidence: PROTOCOL.md sections4, 6, 9, 13; OPEN.md. Status: read.

## External baseline and handling

PairFree README, docs/devices, all 22 protocol-document headings, relevant Fairbuds/Airoha and Sennheiser GAIA descriptions, data layouts and framing/reply source were read before app analysis. MOONDROP was not already documented in those local supported-model files. The local clone is GPL-3.0; only facts/conventions were used and no code copied. No other outside implementation was used to fill a byte. Evidence: PairFree/LICENSE, README, docs/data/protocol source review recorded in work/notes.md. Status: read.

All research was static except offline execution of leaf/core numeric encoders. No Bluetooth or USB tools, device connections, vendor-server calls, app launch, posts, pushes or PairFree edits occurred. Secrets files were excluded. The submission contains only own prose, factual tables and generated factual vectors. The final audit checks JSON structure, identifier uniqueness, evidence/status coverage, excluded-write bodies, prohibited-file types, size, private identifiers and code/credential patterns. Evidence: local audit log retained in work/; per-file metadata. Status: read.
