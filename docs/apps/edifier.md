---
layout: page
title: "Open-source Edifier Connect alternative"
description: "PairFree is a free, open-source Android and Windows app that controls Edifier earbuds and headphones without the Edifier Connect app: no account, no internet access."
permalink: /open-source-edifier-app/
---

PairFree is a free, open-source Android and Windows app that controls Edifier earbuds and headphones without the Edifier Connect app: no account, no internet access.

PairFree does not need Edifier Connect to run, but only one app can hold the control connection to the earbuds at a time, so close Edifier Connect first.

## What you can control

Each model shows only the settings it has:

- Battery for a true wireless pair or a single headphone, the Bluetooth name and address, LDAC and LHDC, hearing protection and play/pause when worn.
- Voice prompts, wind noise reduction, two-device connection, powering off with no audio, the status light, and an auto power-off timer you can read and cancel, where the model has them.
- Powering off and disconnecting, each behind an on-screen confirmation.

## On Windows and Linux too

Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program (no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings. Edifier is covered.

PairFree for Linux is the same program, drawn with GTK 4 and a system-tray icon. It needs GTK 4 and BlueZ, with the earbuds paired in the system's Bluetooth settings. The few models it cannot open yet are listed in [docs/LINUX.md](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/LINUX.md).

<p><img src="https://omega-destroyer.github.io/PairFree/screenshots/android-home.png" width="250" alt="PairFree on Android: Home"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/android-sound.png" width="250" alt="PairFree on Android: Sound"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/windows-home.png" width="420" alt="PairFree on Windows: Home"></p>

## Edifier models

PairFree knows 231 Edifier models. No model of this brand has been tried on real earbuds with PairFree yet; support comes from the brand's own app and reports.

Edifier support is read from the Edifier Connect app. It has not been tried with PairFree on any product yet.

If your model is not marked as tried, a device report from you adds it: see [how to help](https://github.com/Omega-Destroyer/PairFree#help-add-your-model).

## What works on each Edifier model

<div style="overflow-x:auto">
<table>
<tr><th>Model</th><th>Control link</th><th>Status</th></tr>
<tr><td>K750W</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Zero Buds</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>TO-U3 Plus</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Lolli 3</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W220T</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>MT6</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>TWS5 Pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Lolli3 ANC</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>LolliPods 2022</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Lolli Pro 2</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Magic Air</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>NeoBuds Pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Minions的心情</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W820NB</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W200BT Plus</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Lambo Pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Retro pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Lolli Pods Pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W800BT Plus</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>FitPods</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>TWS NB</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>TWS NB3</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>FitPods DSP</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>FitPods 冇心版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>DreamPods 2</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>STAX SPIRIT S3</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>D-Pods</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>TWS NB2 Pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W280NB</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W800X</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>GX07</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>NB2 Genie</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>TWS NB2</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>DreamPods Pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>TWS300 NB</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>FunBuds 小黄人</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>BH10</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>TWS330 NB</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W200BT SE</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Uni-Buds</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>TWS NBQ</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>FunBuds</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Z3</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W300BT Plus</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>DreamPods</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>EdiCall TWS600</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W380NB</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Ejoy5</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W200BT</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W281BT</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W281BT颈挂版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W280X 19版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W300BT</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W280BT 19版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W200BT经典版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W200BT颈挂版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W800BT 19版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W800BT</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>X3 Air</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>NeoBuds S</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>X200BT</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>LolliClip</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>冇心 TO-U2</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>MiniBuds2</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>H180 Plus (Type C)</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W240TN</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Free Pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>WH500</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W200BT Free</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W820NB 双金标版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>TO-U7 Pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Air+</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>WH950NB</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W860NB Pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>我是Minions</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>V3</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Z1 Plus</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W820NB经典版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W820NB Plus</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Zero ACE</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Retro Pro 2</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>TWS1 ANC</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Z2 Plus</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>X1</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Zero Air</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>NeoBuds Pro 2</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Zero Pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>ATOMBUDS at03</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W320TN</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>TWS1 Pro 2</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>V2</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>XS1</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W210BT</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Atombuds AS02</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>BH 8</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>X2s</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>X3 Lite</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>TWS B8</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>AtomBuds</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>TWS B10</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Zero X</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Zero 喵系列</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>漫步者•花再 N2</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>STAX SPIRIT S5</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W110T</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>WH700NB</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>TWS1 Air</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>X5 Lite</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>ATOMBUDS A1</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Z1 Air</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W160T</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W820NB空间音频版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>X2 Plus</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>LS880NB Pro 龙吟版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>NeoBuds Pro 2</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Evo Pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Comfo Run</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Comfo Fit</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>XS3</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>X5 Pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>X Fit</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Comfo Solo</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>LS820NB PRO</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Z3 Pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Magic ANC</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Comfo Fit Ⅱ</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>EDIFIER &amp; SANY S2</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Zero Open</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>K710W</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W820NB臻品版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Evo Air</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Evo Open</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W830NB</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W800BT FREE降噪版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Halo Space</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>FitBuds Pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Lolli Pro 3</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>STAX SPIRIT S10</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>NeoBuds Evo</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Lolli Pro 2S</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Fit900NB</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>MT6 Pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Comfo Clip</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W800BT FREE</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Atom Max</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Lark Pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>MT2 Free</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Air X</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>FitFree</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>FIT CAT</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>AtomBuds Plus</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Lark Air</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Comfo CC</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Shiny 流光</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>NeoDots</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>K750W Air</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Evo Space</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>X3 Pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W280NB Pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Zero Clip</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>G2无线版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>NeoBuds Pro 3</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Zero Zoo</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>TWS B9</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>花再 LINE FRIENDS 联名款</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Lolli Pro 3i</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Comfo Clip Q</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>X1 Evo</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>NeoBuds Planar</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Lolli ANC</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Lolli Pro 5</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>NewSound Buds</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>NewSound Clip</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Atom Lace</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W820NB三金标版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Atom Dot</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>X5 Evo</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>G5无线版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Echo Air</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Doo Ace</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>拍拍耳机</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Z1 Air+</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>LolliClip AI</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Lolli Air</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>NewSound Pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Zero Air Pro</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Comfo SE</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>X2 Evo</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Halo Buds</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Lolli Pro SE</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>H230P Type-C</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>X Clip</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>FitClip Ultra</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Atom CC</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Auro Clip</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Halo Clip</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Atom ANC</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Atom Evo</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>AIR 3</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>悦影耳夹</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>G3无线版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W60</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>A6</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>TWS B3</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>G5 Max 无线版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>G3 MAX无线版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>HECATE CP2</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Lolli5 ANC</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>花再 Auro Ace</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>LolliClip SE</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>K750W NC</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>GX03 Ultra</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>FitBuds Turbo</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>FitFree Turbo</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Comfo Clip Q2</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>GX05 大师版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Atom Max 2.0</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W800NB</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Comfo Clip Ultra</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>NeoBuds Pro 5</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Fit900NB Turbo</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>G5 MAX底座版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>G4 MAX底座版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Sona Clip</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>W900NB</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>H1000 光年</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>WE-BASS</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>GT3</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>Lolli Spark</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>G2 MAX无线版</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
<tr><td>A8</td><td>Classic RFCOMM</td><td>Awaiting hardware test</td></tr>
</table>
</div>

The same list is on [GitHub](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/devices/edifier.md).

## Why use PairFree

- **No account and no internet.** The app has no internet permission, so it cannot go online.
- **One app for several brands.** The same screens for every brand, instead of one app per pair of earbuds.
- **Open source.** GPL-3.0; the protocol is documented in the repository with tests, so anyone can check what the app sends to the earbuds.
- **Small and quick:** about 8 MB on Android and 26 MB on Windows and Linux, and reproducible: the published APK can be rebuilt from the source.
- **On Windows and Linux as well as Android,** where most of these brands have no app at all.

## Get PairFree

On Android, PairFree is on [F-Droid](https://f-droid.org/packages/io.github.omegadestroyer.pairfree/) and on the [GitHub releases page](https://github.com/Omega-Destroyer/PairFree/releases/latest); it needs Android 12 or later. On Windows 10 or 11, download `PairFree.exe` from the same releases page and run it. On Linux, download `PairFree-<version>-linux-x86_64.tar.gz` from the releases page, unpack it and run `./install.sh` or `./PairFree`.

## Other brands

PairFree controls earbuds of other brands too:

- [SOUNDPEATS](https://omega-destroyer.github.io/PairFree/open-source-soundpeats-app/)
- [Soundcore](https://omega-destroyer.github.io/PairFree/open-source-soundcore-app/)
- [Bose](https://omega-destroyer.github.io/PairFree/open-source-bose-app/)
- [JBL](https://omega-destroyer.github.io/PairFree/open-source-jbl-app/)
- [Sony](https://omega-destroyer.github.io/PairFree/open-source-sony-app/)
- [Samsung Galaxy Buds](https://omega-destroyer.github.io/PairFree/open-source-galaxy-buds-app/)
- [AirPods and Beats](https://omega-destroyer.github.io/PairFree/open-source-airpods-beats-app/)
- [Nothing and CMF](https://omega-destroyer.github.io/PairFree/open-source-nothing-app/)
- [Google Pixel Buds](https://omega-destroyer.github.io/PairFree/open-source-pixel-buds-app/)
- [QCY](https://omega-destroyer.github.io/PairFree/open-source-qcy-app/)
- [1MORE](https://omega-destroyer.github.io/PairFree/open-source-1more-app/)
- [EarFun](https://omega-destroyer.github.io/PairFree/open-source-earfun-app/)
- [Cambridge Audio](https://omega-destroyer.github.io/PairFree/open-source-cambridge-app/)
- [Sennheiser](https://omega-destroyer.github.io/PairFree/open-source-sennheiser-app/)
- [Jabra](https://omega-destroyer.github.io/PairFree/open-source-jabra-app/)
- [Skullcandy](https://omega-destroyer.github.io/PairFree/open-source-skullcandy-app/)
- [Baseus](https://omega-destroyer.github.io/PairFree/open-source-baseus-app/)
- [Dell Audio](https://omega-destroyer.github.io/PairFree/open-source-dell-app/)
- [Fairphone](https://omega-destroyer.github.io/PairFree/open-source-fairbuds-app/)
- [Moondrop](https://omega-destroyer.github.io/PairFree/open-source-moondrop-app/)
- [Huawei](https://omega-destroyer.github.io/PairFree/open-source-huawei-app/)
- [OnePlus, OPPO and realme](https://omega-destroyer.github.io/PairFree/open-source-oneplus-app/)
- [Yandex](https://omega-destroyer.github.io/PairFree/open-source-yandex-app/)
- [Beyerdynamic](https://omega-destroyer.github.io/PairFree/open-source-beyerdynamic-app/)
- [Teufel](https://omega-destroyer.github.io/PairFree/open-source-teufel-app/)
- [Motorola](https://omega-destroyer.github.io/PairFree/open-source-motorola-app/)
- [KZ](https://omega-destroyer.github.io/PairFree/open-source-kz-app/)
- [Xiaomi](https://omega-destroyer.github.io/PairFree/open-source-xiaomi-app/)
- [TOZO](https://omega-destroyer.github.io/PairFree/open-source-tozo-app/)
- [Walker's](https://omega-destroyer.github.io/PairFree/open-source-walkers-app/)
- [EPOS](https://omega-destroyer.github.io/PairFree/open-source-epos-app/)
- [HONOR](https://omega-destroyer.github.io/PairFree/open-source-honor-app/)
- [boAt](https://omega-destroyer.github.io/PairFree/open-source-boat-app/)
- [GOBOULT](https://omega-destroyer.github.io/PairFree/open-source-goboult-app/)
- [Technics](https://omega-destroyer.github.io/PairFree/open-source-technics-app/)
- [HOCO](https://omega-destroyer.github.io/PairFree/open-source-hoco-app/)
- [Lenovo](https://omega-destroyer.github.io/PairFree/open-source-lenovo-app/)
- [Shokz](https://omega-destroyer.github.io/PairFree/open-source-shokz-app/)
- [Philips](https://omega-destroyer.github.io/PairFree/open-source-philips-app/)
- [UGREEN](https://omega-destroyer.github.io/PairFree/open-source-ugreen-app/)
- [Vivo](https://omega-destroyer.github.io/PairFree/open-source-vivo-app/)
- [Denon](https://omega-destroyer.github.io/PairFree/open-source-denon-app/)

---

PairFree is an independent project. It is not affiliated with or endorsed by SOUNDPEATS, Anker, Samsung, Sony, Bose, Harman (JBL), Apple, Nothing, Google, QCY, 1MORE, EarFun, Cambridge Audio, Sennheiser, Jabra, Skullcandy, Huawei, Honor, OnePlus or OPPO; the names are used to say which earbuds it works with.
