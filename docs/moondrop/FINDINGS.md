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

- [PROTOCOL.md](PROTOCOL.md) covers GATT, GAIA, the two verified PEQ wire formats, Classic GAIA framing and negotiation, wireless microphone GATT, Comture USB messages and the Android/Flutter storage upload path.
- [models.json](../../data/moondrop/research/models.json) contains all 89 public catalogue records, their chip labels and EQ metadata. It links 23 of the 27 previously documented names to catalogue UUIDs while retaining local APK and hardware evidence.
- [commands.json](../../data/moondrop/research/commands.json) inventories 131 command or notification records and 38 GAIA feature IDs. Null payload definitions identify rows where the enumeration was recovered and the serializer is still open.
- [settings.md](settings.md) follows the app controls with per-path behaviors, known model evidence and the limits of those mappings.
- [OPEN.md](OPEN.md) identifies unresolved model matches and the settings that still need APK tracing or hardware captures.

Methods were ZIP and manifest inspection across all five splits, JADX for the two DEX files, ELF exports and Capstone for the native entry points, and Blutter's single-snapshot support plus targeted ARM64 inspection for Flutter. The ARM64 binary's exact Dart version is `3.15.0-118.1.beta`. Blutter recovered the object pool and function index in metadata-only mode. Targeted disassembly tied relevant constants to their call sites. Hardware observations are attributed to their sources. This work did not open a Bluetooth session. [Blutter single-snapshot patch](https://github.com/worawit/blutter/pull/213)


## Public product catalogue

On 2026-12-03 the vendor returned HTTP 200 and API code 0 to both anonymous app catalogue requests. The Flutter catalogue sync supplies `BT` at `0xff2dcc` and `USB` at `0xff2df4`. Its worker at `0xff34f0` calls the list loader, which builds `ProductType` at `0xfe9d94` and passes the URL to the GET wrapper via `0xfe9e5c`.

| `ProductType` | Unique catalogue UUIDs | `chipType` counts |
| --- | ---: | --- |
| `BT` | 55 | `bluetrum` 43, `jieli` 5, `qualcomm` 4, `bluetrumusb` 2, `airoha` 1 |
| `USB` | 34 | `spv` 14, `synopsys` 6, `jiu` 5, `comture` 5, `jieliusb` 3, `jieli` 1 |

Each response uses `data` for the product rows. The 89 UUIDs are distinct. Case and locale variants remain separate, including Space Travel 2, Space Travel 2 Ultra, Pill and Robin's Earphones. The server's `model`, displayed `name` and `uuid` are separate fields. The data keeps the exact chip labels, EQ band counts, published gain and Q ranges, filter lists, locale and flags. The app's Dart product parser reads these fields, including `eqBands` at `0x88e41c` and `chipType` at `0x88e87c`.

Public product detail GETs without a SKU returned the same relevant fields for Space Travel 2, Pudding, MM3A and DHA15. The additional fields concerned catalogue display, manuals, resource directories and administrative metadata. The list and the four sampled detail records lack Bluetooth names distinguished from model labels, GAIA feature directories, gesture assignments, preset coefficients and firmware-specific command tables. The raw replies are local under the ignored `server_dump/moondrop/` directory. The list response hashes are in [models.json](../../data/moondrop/research/models.json).
