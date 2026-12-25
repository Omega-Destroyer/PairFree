# Walker's: findings

PairFree's own reading of the Walker's Link app, 2026-12-24. Nothing was tried with PairFree on hardware and no server was contacted. @Speedy-Cuber's research (pull request #345) holds frames recorded between the app and a real Suppressor, which confirm the Bluetrum family (see `PROTOCOL.md` section 7); everything else here comes from the app's code.

## The app

- **Walker's Link 6.0.4**, `com.gsm.walkers2`, versionCode 282, as an APKPure bundle (`Walker's+Link_6.0.4_APKPure.xapk`, SHA-256 `9035147ee7346a56516c77d3ec6f9fd37841f38d5744ab9750be9aa7303cd2a2`): the base APK and the splits for arm64, English and hdpi.
- Read with jadx 1.5.6 and apktool 3.0.3. jadx mangles several `when` and `if` branches in this app, so every branch that decides a byte or a difference between models was checked in smali.
- Native libraries are camera, image and AndroidX libraries (the Bullseye camera and the interface). No protocol code is native. The assets hold two Disrupter firmware images and one Suppressor image (encrypted), which are not read for their code; no model table.
- English only.

## What the app holds

Five protocol families, all covered:

| Family | Products | Link |
|---|---|---|
| Muff, 8-byte `5A` frames | Razor, Razor (version 2), Firemax BT, Recon BT, XCel | Bluetooth LE, service `ffc0` |
| Walkie-talkie muff, 9-byte `5A` frames | Razor WT, Recon WT | the same service |
| GAIA v1, vendor `000A` | Silencer BT, Silencer BT 2.0, Razor XV 3.0, ATACS, Raptor, Restrictor BT | Bluetooth LE to the classic address |
| AudioWise (`50 41` frames) | Disrupter | classic serial port service |
| Bluetrum (`FF` frames) | Suppressor (hidden in the app behind a remote flag) | Bluetooth LE |

No open-source project for any of these protocols was found (web searches on 2026-12-24), so there is nothing to compare with.

## Outside the scope

The Shotsync wristband shot counter, the Bullseye Wi-Fi target cameras and the walkie-talkie radio itself (the channel and VOX bytes are the only interface the app has to it).

## The files

- `PROTOCOL.md`: links, frames, the conversations and worked examples.
- `settings.md`: every setting by screen.
- `OPEN.md`: what is left, what only a device can settle, and what is never sent.
- `data/walkers/research/`: models, commands, controls, routing and vectors.
- `data/walkers/commands.json`: the table PairFree's code is generated from.
