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

The original XAPK has only an ARMv7 native split. Installing the original splits failed with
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

JVM tests cover the full Fairbuds 2 custom EQ save, peer relay and readback, including failed responses.

## Fairbuds XL

The XL peer reached Bluetooth bonding. Its emulator RFCOMM connection did not reach GAIA frame exchange.
Both firmware generations have JVM tests for model selection, serial response fragmentation, preset labels and EQ packets.
