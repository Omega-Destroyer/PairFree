# MOONDROP research handoff

MOONDROP Android 2.28.0c-261203ai (100041), package `com.moondroplab.moondrop.moondrop_app`. PairFree's current branch lists Space Travel 2 as a request in its wishlist. This handoff covers the source evidence for adding Moondrop.

The app uses **GAIA business commands** and a separate **9ECA BLE source-control protocol**. The two coexist on Space Travel 2 according to an external hardware report. The MM3A speaker uses 9ECA for input selection, volume and parametric EQ. The app also includes Airoha, JieLi, and several USB integrations. A chip name alone cannot identify the control path.

| Input | SHA-256 |
| --- | --- |
| `MOONDROP_2.28.0c-261203ai_APKPure.xapk` | `a9e5c44adea985a4d9c92c44855d294e4586d632ec27e6fb5fb2c9106048fa81` |
| `com.moondroplab.moondrop.moondrop_app.apk` | `0d83431be40daa3734e33e3f22856e3792f2862b9d047f60b7498d2a5e5217c6` |
| `config.arm64_v8a.apk` | `93a9b645eca09bbc787a2280f0466f2ae6b82c3d5a6e718f5036280c4f880fd2` |
| `config.en.apk` | `6e3269a07704796c7b3719f0eabb4f4aa747cd3d1b36e67fdaa76a98596fe370` |
| `config.fr.apk` | `b790b5ac8cb2dec39c3a57a7b4c86c999cdf666bf5c149a66d6ef4cc58fc1ad1` |
| `config.mdpi.apk` | `6748e0fa99cc0e1c808f253d6c3ff3af60c717b725365e8aa63ae3955d3afaf4` |
| XAPK `manifest.json` | `8d9c343875e037881e5f20e50b441db997e7ec41cf23c685cbcdf4091586e0ca` |

- [PROTOCOL.md](PROTOCOL.md) covers GATT, GAIA, the two verified PEQ wire formats, worked frames and attachment paths found in the APK.
- [models.json](../../data/moondrop/research/models.json) records 19 named models, including the MM3A speaker, and eight additional local names whose classification or route needs confirmation. Each entry identifies app or external evidence.
- [commands.json](../../data/moondrop/research/commands.json) inventories 84 command or notification IDs and 38 GAIA feature IDs. Null payload definitions identify rows where the enumeration was recovered and the serializer is still open.
- [settings.md](settings.md) follows the app controls with per-path behaviors, known model evidence and the limits of those mappings.
- [OPEN.md](OPEN.md) identifies the catalogue request, unresolved settings and the hardware captures that would settle specific questions.

Methods were ZIP and manifest inspection across all five splits, JADX for the two DEX files, ELF exports and Capstone for the native entry points, and Blutter's single-snapshot support plus targeted ARM64 inspection for Flutter. The ARM64 binary's exact Dart version is `3.15.0-118.1.beta`. Blutter recovered the object pool and function index in metadata-only mode. Targeted disassembly tied relevant constants to their call sites. The APK's product catalogue is fetched at runtime, so this is an initial model inventory. Hardware observations are attributed to their sources. No Bluetooth session or vendor-server request was made. [Blutter single-snapshot patch](https://github.com/worawit/blutter/pull/213)
