# Technics virtual testing

These runs were made on 2026-12-01 with the first version of the Technics code, before it was brought up to PairFree's current main and reworked. The reworked code is covered by the JVM protocol tests (`TechnicsTest`), not by a new emulator run. Nothing here says a real product was tried.

PairFree's Android dev build ran on an Android 17 emulator with Bumble Bluetooth peers and scripted RACE fixtures. The virtual peers supply model IDs, capabilities and explicit responses. The qualified model, battery display and write packets below came from PairFree running normally through Android pairing and its own control link.

| Profile | Verified in the emulator |
| --- | --- |
| EAH-AZ80 | Classic pairing, model and firmware, left/right/case battery, custom EQ opened and an on-screen gain change sent a five-filter preview at four rates. |
| EAH-AZ100 | Classic pairing, model and firmware, left/right/case battery, ambient mode selected in PairFree, command `000B` sent `02 4B 32`, and command `000A` read those three values back. |
| EAH-A1000 | Classic pairing, model and firmware, eight-band preview assembled into a 771-byte RACE packet, BASS+ selected via the bank API, and the NC button double press remapped with the other assignments preserved on readback. |

The JVM protocol fixtures cover identification for all 32 IDs, mismatched and unknown model isolation, fragmentation, battery role routing, the AZ40's ambient-only layout, full key-table writes, allowed packets and EQ frame generation. The Windows executable and Android dev APK build from the same protocol sources.

The native numerical check ran the two Audio Connect ARM64 PEQ libraries with Android libc/libm in a CPU emulator. The five-band legacy and current checks agreed with PairFree's shared math at their supported sample rates. The eight-band check used flat, extreme and mixed-gain input and matched 36 of 36 comparisons across 44.1, 48, 88.2 and 96 kHz. The JVM test checks hashes from two vendor coefficient blocks and verifies the 771-byte frame can be split for GATT and reassembled unchanged.

The follow-up build ran the custom EQ save through the Android Sound tab on an A1000E peer. The trace verified the active UI record, sent the coefficient and UI writes, and read back both records before the app displayed `Saved to device`.

The AZ100G peer ran the Device tab fit test. The trace showed start, measurement and stop, and the app showed the two different fit results from the final indication. Find sound sent stop 60 seconds after start. Selecting −4.5 dB temporarily raised ANC to 100, sent `39 00 17 01` as the command and payload, then restored the original ANC level of 75 and read back the adjustment. Confirming LDAC sent command 17 with value 17 and read the preference back. The peer kept the connection open for that codec check.

JVM fixtures also exercise the missing-relay failure, ANC restoration after a timeout, prompt commits and registered-device addressing.

## GATT validation

The Android 17 emulator paired with two BLE-only peers through Android Settings. PairFree discovered the Airoha service, wrote commands, and received notifications over Android's Bluetooth GATT stack. Both profiles reported their model, firmware, battery, and LE Audio setting through that connection.

| Profile | Verified over GATT |
| --- | --- |
| EAH-AZ100P | The Transparency selection sent command `000B` with payload `02 4B 32` and read the mode back. The 771-byte eight-band EQ preview was sent as two ATT writes of 512 and 259 bytes at MTU 517. |
| EAH-A1000E | Saving custom EQ sent the 772-byte coefficient frame in two ATT writes of 512 and 260 bytes, bound the filter to the custom slot, and wrote the 175-byte UI record. PairFree read both records back across fragmented notifications and showed `Saved to device`. |

Android routing tests also cover GATT selection when a dual-mode device has an active LE Audio profile, and a retry using a matching scan result after a direct GATT connection fails.

The LE Audio mode control showed the appropriate pairing warning for each peer. Cancel sent no command. Apply on the AZ100P sent `005A 01` and a subsequent read showed On. Apply on the A1000E sent `005A 00`. The peer deliberately dropped GATT before acknowledging the write, and PairFree reconnected, read Off, and sent no second write. These peers retain their emulator bonds, so actual pairing changes and media handoff require hardware.

The first A1000E reconnect after replacing the dev APK on the running emulator hit a status notification foreground-service timeout. Relaunching PairFree restored the GATT session and settings reads. The same build then connected to the AZ100P peer.

The stock vendor app installed and reached its terms screen. No behavioral comparison was made past that screen. A synthetic fixture tests PairFree's own path and cannot establish whether a production firmware presents or accepts the same values. Physical Technics testing is pending.
