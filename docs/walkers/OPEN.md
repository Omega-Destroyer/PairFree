# Walker's: open questions and what is never sent

## Settled only by a device or a recording

- blocked: needs hardware; checked: `Devices`, `WalkersDeviceValidator` and the tutorial strings, which hold nothing more. The exact Bluetooth names per product, especially Silencer BT or Isolator, Silencer BT 2.0 or Restrictor, Restrictor BT and XCel. Ask for: the names the phone's Bluetooth settings show, and a connection report.
- blocked: needs hardware; checked: `MuffViewModel`, `MuffDataPacket` and `MuffVolume`. Which muffs answer the scale read with `AF`, the real raw volume range of the 10-step muffs, the command byte of their replies and whether button presses push `C7` frames. Ask for: a device report from a muff with the volume moved by hand and read back.
- blocked: needs hardware; checked: `GaiaViewModel`, `GAIAGATTBLEService`. Whether the GAIA earbuds require the LE bond, and whether their classic GAIA service also answers (the app never tries it).
- blocked: needs hardware; checked: `DevObj.fetchNext`, `DevObjOTA.send_HA_command`. The five header bytes of a Disrupter reply that no code reads.
- blocked: needs hardware; checked: `ABSleepMode`, `ABViewModel.setSleepMode`, `ABDataPacket`, the tutorial strings and the recorded frames of pull request #345. What the Suppressor's firmware expects for 6 hours and Off (the app writes one byte and the recording shows 0x0C68 held afterwards). No app sends two bytes, so PairFree does not either. Ask for: a recording of any app version that sets 6 hours and reads it back as 6 hours.
- blocked: needs hardware; checked: the battery push of pull request #345 and `ABBattery`. What the first byte of a Suppressor battery push means.
- blocked: needs hardware; checked: the classes above. Nothing at all has been tried with PairFree on a Walker's product.

## Left out on purpose

- The Shotsync wristband, the Bullseye cameras and the walkie-talkie radio are outside the scope (owner, 2026-12-24).
- Firmware update: the app has a firmware card for the Suppressor and Disrupter in developer mode. PairFree builds none of it.
- blocked: a server's authentication; checked: `FeatureFlags`, `FlagConfigurationManagerKt` and `RemoteConfigurationManager`. The remote feature flags and equalizer preset list (see `PROTOCOL.md` section 8).

## Never send

- GAIA: `0640`, `0641`, `0642`, `0643` (firmware upgrade; the app itself sends `0640`, `0642` and `0641` when it connects), `0630` to `0634` and `0121` (DFU), `0104` (factory reset), `0202` (device reset), `0204` (power state), `0203` (PIO), `0750` (delete paired list), `0100` to `010E` (configuration writes), any write to the data characteristic `1103`.
- AudioWise: frame type `06` (OTA: reboot, factory reset, delete pairings, update, erase, storage write), type `07` (MMI: power off, handover), type `02` (CLI), type `04` (DSP table writes), type `03` (debug), hearing group `13` (restore settings), `1F` (restore), `0F`, `11`, `12` (tone generator and test modes), device `C1`.
- Bluetrum: command `05` (restore default); the services `ff12`, `ff14`, `ff15`.
- Everything: the firmware images inside the app; the Shotsync service `f000ffc0`.

Muffs and walkie-talkie muffs have no destructive command in the app.

## Differences from other projects

None found: no open-source project for any of these protocols.

## Inside the app

- The Restrictor's connect check compares its classic name with its LE name.
- The Raptor has no Listening Mode card although its tutorial says there is one.
- The muffs' 10-step volume slider has two places that send the same value.
- The Suppressor's Auto Off is encoded in one byte.
- The marketing names in the tutorials differ from the names the code matches.
- The sensitivity wording of VOX High and Low contradicts between the sheet and the Recon WT tutorial.
- A walkie-talkie channel preset is never recognised as the active one after a reconnect (presets are compared by a random id); PairFree compares the channels.
- The walkie-talkie app does not stop a priority channel equal to the main channel, although its tutorial says it may not be.
