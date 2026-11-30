# Fairbuds virtual testing

PairFree Dev ran on an Android emulator with a synthetic QXW peripheral over Android Emulator Bluetooth and Bumble.
The peer advertised `Fairbuds` and replied with firmware 6.6, which selects hardware revision 1.1.
The peripheral used the GATT UUIDs and response formats derived from Fairbuds 5.3.0.

| Action | PairFree sent | Synthetic result |
|---|---|---|
| Open the peripheral | `8e42455354` on the version characteristic, then `515857270100`, `51585727010104`, `51585727010115` on QXW | Version 6.6, both batteries 77% and 83%, Main, five flat gains |
| Select Bass Boost | `51585710010102`, then `51585727010104` | Preset 2 read back and shown in the Sound tab |
| Create a custom curve | `51585710010101`, then `51585720010f007807017807027807037807047807` | Preset 1 and five zero gains |
| Increase the 100 Hz band by 1 dB | `51585720010f008207017807027807037807047807` after preset selection | Tag `15` echoed first gain byte `82`, with the other gains at `78` |

### Original Fairbuds, firmware 6.5

The synthetic peer returned `8f424553540000000605` and supplied battery and name TLVs only. PairFree displayed
both batteries, the four legacy presets and the eight-band curve. It showed unknown EQ before the first write.

| Action | Captured GATT value |
|---|---|
| Select Studio | `51585710010104` |
| Create custom curve | `515857200318007807017807027807037807047807057807067807077807` |
| Increase 60 Hz by 1 dB | `515857200318008207017807027807037807047807057807067807077807` |

The emulator test covers the host UI and transport. An acoustic check on firmware 6.5 is still pending.

The supplied XAPK has only an ARMv7 native split. Installing the original splits failed with
`INSTALL_FAILED_NO_MATCHING_ABIS` on the available x86_64/arm64 emulator. The table describes PairFree interacting
with the synthetic peripheral. Vendor-app and physical-device confirmation are pending.

## Fairbuds 2

PairFree opened the Airoha RFCOMM UUID on a synthetic Fairbuds 2. The peer supplied firmware 0.4.3, agent-right
battery 79%, partner-left battery 81%, case battery 67% and an active ANC mode at −11 dB. PairFree displayed those
batteries on the correct sides. Both wind and environment controls appeared after the device replies.

| Action | PairFree sent | Synthetic result |
|---|---|---|
| Read the case | `055a02001500` | `055b0300150043` displayed 67% |
| Set transparency | `055a0700060e000a050402`, then `055a0700060e000fb4fb02` | Filter 5, preserved gain, sync byte 2 and MMI readback |
| Play and stop the tone in both buds | `055a0500012c010002`, then `055a0500012c000002` | Both commands acknowledged |
| Select Balanced | `055a05000009000002` after reading the PEQ subset | The running-group readback selected group 2 and the app displayed Balanced |

### Fairbuds 2 BLE custom EQ

The synthetic peer offered the Fairbuds 2 GATT UUIDs with no RFCOMM service. PairFree took the GATT path and
opened the same Sound UI. Creating a new profile and then increasing 200 Hz by 1 dB each sent a complete
reply-driven transaction. The peer reassembled consecutive values by RACE length.

| Logical command | Total bytes | Captured GATT values |
|---|---:|---|
| `0e2b` UI sync | 195 | 195 |
| `0e03` realtime coefficients | 851 | 512 + 339 |
| `0d01` peer coefficient relay | 860 | 512 + 348 |
| `0a01` agent coefficient save | 852 | 512 + 340 |

The peer accepted the active custom group and returned the stored UI bytes with the 200 Hz gain at +1 dB.
The Sound tab displayed the updated gain. JVM tests cover the complete transaction and refused responses.

## Fairbuds XL

Retested on 2026-11-30 with the finished build against a synthetic XL of build 90 (Android API 37 emulator). PairFree listed it, opened RFCOMM on the GAIA service `00001107-d102-11e1-9b23-00025b00a5a5`, read build 90, battery, the preset and the band parameters, and showed the battery, the first generation's preset names and the active preset on the Sound tab. The stand-in did not answer the light and prompt reads, so those rows stayed hidden. An earlier run had exchanged no frames; stand-ins of earlier runs were then advertising under the same name. No EQ write was made in this run, and build 208 is covered by the protocol tests only.
