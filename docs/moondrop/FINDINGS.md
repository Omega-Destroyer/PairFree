# MOONDROP research: findings

Vendor: **MOONDROP**. App: **MOONDROP**, Android package `com.moondroplab.moondrop.moondrop_app`, version **2.28.0c-261203ai**, version code **100041**. Research date: **2026-12-03**. This identifies the files read, not the newest public release.

This folder holds two readings of the same app version, put together on 2026-12-03:

- a static hand-off from **@Drifty1803** (pull request #183): every local Bluetooth and USB control path, with independent mathematical specifications of the SPV, Airoha and Synopsys EQ encoders checked against the app's own ARM64 code;
- a second reading made for PairFree: the 9ECA, GAIA and storage tables, the wireless microphone transport, the vendor's public product catalogue, and the hardware reports of two open-source projects.

The two agree wherever they overlap (the shared record tables, the framing, the EQ layouts and the base APK hash are the same). They differ in what each covered, and the differences were settled against the app's code as listed under "What the merge changed".

Nothing here is a capture from a PairFree-tested device. No Bluetooth or USB session was opened. Whether a write is accepted, what it sounds like, and whether it persists are all unrecorded.

## Coverage at a glance

- **384 message and operation records** in [commands.json](../../data/moondrop/research/commands.json): 175 read, 122 write, 64 notification, 23 unresolved. The write count includes exclusions (the Never send list in [OPEN.md](OPEN.md)); it is not a set of permitted transmissions. **38 GAIA feature declarations** and **23 storage identifiers** are listed separately. Records marked `corroboration` are also documented by an outside project, and `external_observations` holds what such a project reports from hardware, attributed.
- **114 settings rows** in [settings.md](settings.md), plus the catalogue's EQ metadata, the outside observations and the MM3A inputs. 114 counts separate backend encodings and SDK-only surfaces; it is not 114 switches on one product.
- **89 public catalogue rows** (55 `BT`, 34 `USB`) and **20 names the app's own code recognises**, in [models.json](../../data/moondrop/research/models.json). 12 of the 20 names match a catalogue row by name; a name match is not proof that two rows are one product.
- **Transports**: Qualcomm-style **GAIA v3, vendor `001D`** over BLE and Classic; the separate **A5 version 1 source and speaker BLE protocol (9ECA)**; USB/SPV, Synopsys GOLEM, Comture and Jiu; the wireless microphone receiver's own GATT service. The normal Airoha EQ carries its generated coefficients over GAIA feature 5, not an assumed RACE message.
- **Verification**: independent equations match 15 SPV, 18 Airoha and 30 Synopsys native outputs exactly (the PR's own run). On 2026-12-03 the Airoha equations were also run against the PR's published one-band vector and reproduce all five coefficient words and the master gain.

## What the merge changed

| Item | Before | After, and the evidence |
| --- | --- | --- |
| BLE EQ commit action (`ble:0x0d`) | Open: "accepted action range" | 0 applyAndSave, 1 applyVolatile, 2 discardStaging. The enum objects in `libapp.so` carry exactly these names and indexes (checked in the Flutter object dump). |
| Airoha custom EQ | Open: "tying The Garden's controls to RACE payloads" | Carried over GAIA feature 5, commands 8, 6 and 7, from `ua.a`, `ix4.w` and `hq5.s` (PR section 4). Not RACE. |
| Public catalogue | The PR could not fetch it: "blocked: needs server data" | 89 rows fetched on 2026-12-03 from the two requests the app makes with no sign-in, by a script outside the repo. |
| `/api/v2/protocolv2/getNewest` | "blocked: needs server data" | Fetched: it is the app's privacy policy and user agreement (HTML, version 1.1.0). No device protocol data. |
| `/api/v2/headphone-models/list` | "blocked: needs server data" | Fetched: 31 rows of uuid and title, wired products. No chip, EQ or feature fields. |
| Disconnect a multipoint peer (`gaia3:001d:14:07`) | Missing from the PR; the second reading had it with a selector byte and a name | Added. The app sends only the peer's 6-byte Bluetooth address: `zf1` strips the colons and converts the hex pairs, `oz0` calls `e06.C(7, address)` and `yt7.a` builds the packet with that payload unchanged. The earlier selector-and-name layout was wrong and is dropped. |
| BASIC `00:08` (unregister) | In the second reading as a request | Dropped. `kz5` sends only command 7 (register); slot 8 is one of the PR's ignored dispatch slots. |
| Wireless microphone receiver GATT | Missing from the PR | Added to PROTOCOL.md section 18 and to `transport_inventory`. |
| Noise-mode and gain value tables | Missing from the PR | Added as attributed `external_observations`; they disagree with the app's own reading of the curation modes, which is left open in OPEN.md. |

## Files

| File | Contents |
| --- | --- |
| [PROTOCOL.md](PROTOCOL.md) | Transport setup, framing, receive and queue rules, hand-worked examples, EQ packaging and the three coefficient specifications, storage, the SDK boundaries, product routing and the catalogue, the microphone receiver, and other projects' observations |
| [models.json](../../data/moondrop/research/models.json) | The catalogue rows with chip labels and EQ metadata, the names the app recognises, the two other public requests |
| [commands.json](../../data/moondrop/research/commands.json) | Namespaced records with direction, layout, values, reply, screen, gates and exclusions; the feature and storage inventories; the transport inventory |
| [settings.md](settings.md) | Screen and function map with the byte-level representation of each backend |
| [OPEN.md](OPEN.md) | What is still missing and what was checked, the Never send list, differences from other projects, questions for recordings |

The hand-off's `verification.json` (11 groups, 48 emulated vectors, all passing, offline ARM64 emulation only) and `input-hashes.json` (6 APK splits and the arm64 libraries, 45 rows) arrived in a second commit on pull request #183 on 2026-12-04 and are merged under `data/moondrop/research/`. The split and base hashes equal the second reading's; the numbers above that depend on them are the contributor's; the 2026-12-03 check of the Airoha vector was repeated independently here.

## Inputs and SHA-256

The base APK and the arm64 split are byte-identical in both readings. Only the language and density splits differ.

| Input file | SHA-256 |
| --- | --- |
| `base.apk` (`com.moondroplab.moondrop.moondrop_app.apk`) | `0d83431be40daa3734e33e3f22856e3792f2862b9d047f60b7498d2a5e5217c6` |
| `split_config.arm64_v8a.apk` | `93a9b645eca09bbc787a2280f0466f2ae6b82c3d5a6e718f5036280c4f880fd2` |
| `split_config.ar.apk` | `04bdcf9b99bf30213255d8241d27db9a2168d82398e7717b6fa2094a68128926` |
| `split_config.ru.apk` | `2501278b4f7094128dc4f6edccc2ef719a723eb219c192e30c9bd316a95f810d` |
| `split_config.tr.apk` | `6858977a9127f91fa9041830699d45b0461e445f6395b561fdc63819384d2fd2` |
| `split_config.xxhdpi.apk` | `ff7490eba5021374640e25a582049d50b1b07f1c71626836b3ecdff787e7f265` |
| `config.en.apk` | `6e3269a07704796c7b3719f0eabb4f4aa747cd3d1b36e67fdaa76a98596fe370` |
| `config.fr.apk` | `b790b5ac8cb2dec39c3a57a7b4c86c999cdf666bf5c149a66d6ef4cc58fc1ad1` |
| `config.mdpi.apk` | `6748e0fa99cc0e1c808f253d6c3ff3af60c717b725365e8aa63ae3955d3afaf4` |
| `MOONDROP_2.28.0c-261203ai_APKPure.xapk` | `a9e5c44adea985a4d9c92c44855d294e4586d632ec27e6fb5fb2c9106048fa81` |
| XAPK `manifest.json` | `8d9c343875e037881e5f20e50b441db997e7ec41cf23c685cbcdf4091586e0ca` |

| Native input | SHA-256 |
| --- | --- |
| `libapp.so` | `742010244a1f630a20228e7eb5152c7689f7952b6f7ebf81032049107a493cd8` |
| `libcxaudiodsplib_embca_jni.so` | `c502a148d3a002c1835447a864e6b61d73fa50354f743a764f5265ce2f7b5e5a` |
| `libCxAudioHidLib.so` | `e3b58275c7421029be587218c35d8b997a9616a98c8e9795fc4c7db88d6e22cd` |
| `libmoondrop_rust_test.so` | `ffe132e0bb917d036009e9b7b51437d32dd47d331d60c33a568b9a77a83427a2` |
| `libnative-anc-1568.so` | `0a099d44d7a5483e5639f034ab8c8afc08c885646271c083faad8309f1a0e778` |
| `libnative-anc-158x.so` | `79b036f4feb70c17c183a6d2ff7e4003d54a4aa69bc76aa51bb15dfe2b58ab02` |
| `libnative-anc.so` | `5462ffe1efb5047483e5a39229629df74ea52b268415d73b317b77fb07041c98` |
| `libnative-ha.so` | `2ffa977d3800d58827051fc684f63b657161d906d132e009d5809289f678d568` |
| `libnative-peq.so` | `ffa603fecd3e496a12c5b1f541b56b2c83566801f19200db9ed92cc27bb0ee68` |
| `libutils-lib.so` | `de120a6eaaa63ea0c56455fd4548ac660d155a88972eb0e8ffe2d0a190998628` |

The APKs, native libraries, decompiled code and the raw server replies stay outside the repository. The server replies are in the ignored `server_dump/moondrop/` folder.

## Verification and methods

The PR's reading used JADX 1.5.7 for the Java and Kotlin DEX output, Android apkanalyzer to check problem methods (the overlapping `c06.H` band offsets, the SPV field order, a button lambda JADX could not render), LLVM ELF tools over the 39 arm64 libraries, and Blutter's no-analysis loader for the Dart 3.15.0-118.1.beta snapshot. Unicorn 2.1.4 ran the ARM64 integer writer, the Q8.8 codec, the SPV IIR, the Airoha PEQ and the Synopsys EQ core offline, with local stand-ins for allocation and mathematical imports; no device transport or app process was opened.

The second reading used JADX 1.5.6, `aapt2`, `readelf`, Capstone for native entry points and Blutter's single-snapshot support with targeted ARM64 disassembly for the Flutter call sites. It also read the two open-source projects named below.

| Verification | Cases and result | Status |
| --- | --- | --- |
| Big-endian integer writer | 5 BE16 and BE32 outputs match (`BytesUtils::putIntToByteArray` at `0x6b7f8`) | emulated |
| Q8.8 scalar codec | 10 positive, negative and half-step vectors (`SpvCodecNative` at `0x79484` and `0x79544`) | emulated |
| Airoha PEQ output | 4 single-band, 8 multi-band and 6 stress native cases; 18 complete outputs match the equations | emulated |
| SPV IIR | 15 coefficient vectors exact, including saturation (`computeIIRFilter` at `0x6ad94`) | emulated |
| Synopsys EQ | 30 native cases match the equations, the neighbour choice and the exponent | emulated |
| Airoha one-band vector, repeated for the merge | The PR's equations give the published five words and the master gain exactly | computed |

The Synopsys core inverse test is kept apart from its JNI inverse adapter, which truncates coefficient inputs to 16 bits. Receive defaults are kept apart from device data. The unsafe overlapping GAIA legacy writer (`c06.H`) and the first-connection Synopsys getter, which writes default EQs as a side effect, are excluded rather than repaired. These are the app's discrepancies, not advice to copy a defect.

## Outside projects and handling

PairFree's own documents and data layouts were read first. Two outside projects supply hardware observations; both are GPL-3.0, so only their facts are used and no code is copied:

- **Mooncontroller**, commit `681c2bb` ([guwen777/Mooncontroller](https://github.com/guwen777/Mooncontroller/tree/681c2bb)): Space Travel 2 and Golden Ages 2 observations; it cites PuddingPods for the Pudding.
- **MiuixMoondrop**, commit `7ef7b02` ([huime180/MiuixMoondrop](https://github.com/huime180/MiuixMoondrop/tree/7ef7b02)): secondary notes and corroboration, and its reference to MegaSuite's EDGE work.

Where the app and either project differ, the difference is in [docs/UPSTREAM.md](../UPSTREAM.md) and PROTOCOL.md section 19.

The vendor's server was contacted only for the public catalogue and the two other parameterless requests the app makes without signing in, through scripts outside the repository (one GET at a time, 3 seconds apart, no account, key or identifier, replies saved under `server_dump/moondrop/`). The catalogue and product-detail requests ran on 2026-12-03 for the second reading; the two other tables on the same day for the merge. No request needed authentication, and none was attempted.
