---
layout: page
title: "Open-source SOUNDPEATS app (a PeatsAudio alternative)"
description: "PairFree is a free, open-source Android, Windows and Linux app for SOUNDPEATS earbuds. It does what PeatsAudio, the official app, does, without an account or internet access."
permalink: /open-source-soundpeats-app/
---

PairFree is a free, open-source Android, Windows and Linux app for SOUNDPEATS earbuds. It does what PeatsAudio, the official app, does, without an account or internet access.

PairFree does not need PeatsAudio (the SOUNDPEATS app) to run, but only one app can hold the control connection to the earbuds at a time, so close PeatsAudio (the SOUNDPEATS app) first.

## What you can control

Each model shows only the settings it has:

- Battery for each earbud and the case.
- Noise control: off, noise cancelling and transparency, with their scenes and levels where the model has them.
- The equalizer: the model's own presets and your own saved curves, and a hearing test that builds a curve for you.
- Game mode, LDAC and LE Audio, two devices at once, the ear tip fit test, find my earbuds and water drain.
- Touch controls and the settings only some models have, such as spatial audio, Dolby and dynamic bass.

## On Windows and Linux too

Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program (no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings. SOUNDPEATS is covered.

PairFree for Linux is the same program, drawn with GTK 4 and a system-tray icon. It needs GTK 4 and BlueZ, with the earbuds paired in the system's Bluetooth settings. The few models it cannot open yet are listed in [docs/LINUX.md](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/LINUX.md).

<p><img src="https://omega-destroyer.github.io/PairFree/screenshots/android-home.png" width="250" alt="PairFree on Android: Home"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/android-sound.png" width="250" alt="PairFree on Android: Sound"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/windows-home.png" width="420" alt="PairFree on Windows: Home"></p>

## SOUNDPEATS models

PairFree knows 88 SOUNDPEATS models. Models that have been tried on real earbuds: Air4 Pro, Air5 Pro+, Aura Nebula, C30, Clip1, H3, POP Clip2, T3 Pro, TRUEFREE Clip C10.

SOUNDPEATS earbuds are the project's origin: the owner's H3 and Air5 Pro+ are tested in every feature, and users' reports cover the C30 and the TRUEFREE Clip C10.

If your model is not marked as tried, a device report from you adds it: see [how to help](https://github.com/Omega-Destroyer/PairFree#help-add-your-model).

## What works on each SOUNDPEATS model

<div style="overflow-x:auto">
88 models in SOUNDPEATS' model list, 9 with a device report and 78 with their equalizer (untested on the models without a report). Some models have more than one firmware code: PairFree tells them apart by the code the earbuds report.

✅ works with PairFree on this model. — the model does not have it, or PairFree does not offer it there. A model without a device report can still be used: PairFree shows whatever the earbuds answer, but nobody has reported what that is yet.

<table>
<tr><th>Model</th><th>Firmware code</th><th>Chip</th><th>Battery</th><th>Noise control</th><th>Transparency levels</th><th>Game mode</th><th>Two devices</th><th>LDAC</th><th>LE Audio</th><th>Gestures</th><th>Touch off</th><th>In-ear detection</th><th>Voice prompts</th><th>Auto power-off</th><th>Find earbuds</th><th>Water drain</th><th>Fit test</th><th>Equalizer</th></tr>
<tr><td>A8, ECHO</td><td>ECHO7018</td><td>Jieli</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#record-from-the-official-app">Needs a recording</a></td></tr>
<tr><td>Air3 Deluxe HS</td><td>AIR3DELUXEHSW53D</td><td>WUQI</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Air3 Deluxe HS</td><td>BS519W2D</td><td>WUQI</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Air3 Pro, Air3Pro</td><td>Air3Pro</td><td>Qualcomm</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Air3, Air3-Deluxe</td><td>BS390RB</td><td>Qualcomm</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Air4</td><td>AIR4-BS590R2E</td><td>Qualcomm</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Air4 Lite</td><td>WUQIAIRLITE</td><td>WUQI</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Air4 Pro</td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/soundpeats/reports/AIR4PRO-BS588R2E_0.1.4.txt">AIR4PRO-BS588R2E</a></td><td>Qualcomm</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td></tr>
<tr><td>Air5</td><td>QCC3091AIR5</td><td>Qualcomm</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Air5 Lite</td><td>ZKLXAIR5LITE</td><td>Bluetrum</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Air5 Pro</td><td>S1</td><td>Qualcomm</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Air5 Pro+</td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/soundpeats/reports/S2_1.2.txt">S2</a></td><td>Qualcomm</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td></tr>
<tr><td>Air6 HS</td><td>S14</td><td>Bluetrum</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Air6 Lite</td><td>S36</td><td>Bluetrum</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Air6 Pro</td><td>S27</td><td>Qualcomm</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Air6 Pro</td><td>S32</td><td>Qualcomm</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#record-from-the-official-app">Needs a recording</a></td></tr>
<tr><td>AirClip</td><td>S11</td><td>Bluetrum</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Arc</td><td>S9</td><td>Bluetrum</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Aura Nebula</td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/soundpeats/reports/S30_0.4.3.txt">S30</a></td><td>Qualcomm</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td><td>—</td><td>✅</td></tr>
<tr><td>Breezy</td><td>ZKLXBREEZY</td><td>Bluetrum</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>C30</td><td>S15</td><td>Bluetrum</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>C30</td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/soundpeats/reports/S22_0.7.5.txt">S22</a></td><td>Bluetrum</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>—</td><td>✅</td></tr>
<tr><td>Capsule3 Pro</td><td>QCYTS04</td><td>QCY</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Capsule3 Pro</td><td>SPTS04</td><td>QCY</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Capsule3 Pro+</td><td>SPTS04PRO</td><td>QCY</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>CC3 Pro</td><td>S25</td><td>Bluetrum</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Chasers</td><td>ZKLXCHASERS</td><td>Bluetrum</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>ChatFree</td><td>JLChatFree</td><td>Jieli</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Clear</td><td>JL6973Clear</td><td>Jieli</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Clear Dot</td><td>JEILIClearDot</td><td>Jieli</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Clear-Pods</td><td>JL6973D8ClearPods</td><td>Jieli</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Clip1</td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/soundpeats/reports/S7_0.0.26.txt">S7</a></td><td>BES</td><td>✅</td><td>—</td><td>—</td><td>✅</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>—</td><td>✅</td></tr>
<tr><td>Cove Pro</td><td>S21</td><td>Jieli</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>CyberGear</td><td>ATS3019DK12</td><td>Actions</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Engine 4</td><td>WuQiEngine4</td><td>WUQI</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Force Pro</td><td>QCC3046FORCEPRO</td><td>Qualcomm</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>GoFree</td><td>3007AGOFREE</td><td>WUQI</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>GoFree</td><td>7034MXGOFREE</td><td>WUQI</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>GoFree 2</td><td>7034MXGoFree2S</td><td>WUQI</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>GoFree 2</td><td>NEW-WQ7034MXGoFree2</td><td>WUQI</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>GoFree 2</td><td>WQ7034MXGoFree2</td><td>WUQI</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>GoFree 2+</td><td>WUQIGoFree2J</td><td>WUQI</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>H1</td><td>BT5107</td><td>Qualcomm</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>H3</td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/soundpeats/reports/S5_0.4.9.txt">S5</a></td><td>Qualcomm</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>—</td><td>✅</td><td>—</td><td>✅</td><td>✅</td></tr>
<tr><td>HearFit</td><td>JULIATS3025HearFit</td><td>Actions</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Hi Listening</td><td>HILISTENING</td><td>Qualcomm</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#record-from-the-official-app">Needs a recording</a></td></tr>
<tr><td>Life</td><td>T57</td><td>Smartlink</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Life3</td><td>JIELILIFE3</td><td>Jieli</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#record-from-the-official-app">Needs a recording</a></td></tr>
<tr><td>LinkFree</td><td>JLLinkFree</td><td>Jieli</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Mini HS</td><td>WUQIMINIHS</td><td>WUQI</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Mini Pro</td><td>QCC3040</td><td>Qualcomm</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Mini Pro HS</td><td>WQT7033</td><td>WUQI</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Opera03</td><td>OPERA03</td><td>WUQI</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Opera05</td><td>OPERA05</td><td>WUQI</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>PearlClip</td><td>BT893X</td><td>Bluetrum</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>PearlClip Pro</td><td>BT893XPro</td><td>Bluetrum</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>PearlClip Pro</td><td>S13</td><td>Bluetrum</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>POP Clip</td><td>S24</td><td>Bluetrum</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>POP Clip</td><td>S6</td><td>Bluetrum</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>POP Clip2</td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/soundpeats/reports/S19_0.2.9.txt">S19</a></td><td>Bluetrum</td><td>✅</td><td>—</td><td>—</td><td>✅</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td><td>—</td><td>✅</td></tr>
<tr><td>POP Clip2</td><td>S33</td><td>Bluetrum</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Q3 Pro</td><td>S12</td><td>Bluetrum</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Q30 HD+</td><td>QCC3040Q30HD</td><td>Qualcomm</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Q30 HD+</td><td>QCC3046Q30HD</td><td>Qualcomm</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Q35 HD+</td><td>Q35HD</td><td>Qualcomm</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Q40 HD</td><td>S23</td><td>WUQI</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Q40 HD</td><td>S8</td><td>WUQI</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>RunFree</td><td>JULIRUNFREE</td><td>Actions</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>RunFree HS</td><td>RUNFREEHS</td><td>WUQI</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#record-from-the-official-app">Needs a recording</a></td></tr>
<tr><td>RunFree Lite</td><td>FREELITE</td><td>WUQI</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>RunFree Lite2</td><td>JULI3025Lite2</td><td>Actions</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#record-from-the-official-app">Needs a recording</a></td></tr>
<tr><td>RunFree Lite2</td><td>WUQIRFLite2</td><td>WUQI</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Sonic</td><td>T28</td><td>Qualcomm</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#record-from-the-official-app">Needs a recording</a></td></tr>
<tr><td>Sonic Pro</td><td>T28Pro</td><td>Qualcomm</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#record-from-the-official-app">Needs a recording</a></td></tr>
<tr><td>Sonic Pro</td><td>T28_Pro</td><td>Qualcomm</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>SOUNDOEATS Q35 HD+</td><td>QCC3046Q35HD</td><td>Qualcomm</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>SOUNDPEAT GoFree 2s</td><td>S29</td><td>Bluetrum</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Space</td><td>R1292A7018F</td><td>Jieli</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Space Lite</td><td>JLSPACELITE</td><td>Jieli</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Space Pro</td><td>ZKLXSPACEPRO</td><td>Bluetrum</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>T3 Pro</td><td>S28</td><td>Bluetrum</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>T3 Pro</td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/soundpeats/reports/ZKLXT3PRO_0.0.31.txt">ZKLXT3PRO</a></td><td>Bluetrum</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>—</td><td>—</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td></tr>
<tr><td>TrueAir2</td><td>BS343RB</td><td>Qualcomm</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>TRUEFREE C1, TRUEFREE soft</td><td>JL6973D8C1</td><td>Jieli</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#record-from-the-official-app">Needs a recording</a></td></tr>
<tr><td>TRUEFREE Clip C10</td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/soundpeats/reports/T2_0.5.5.txt">T2</a></td><td>UNKNOWN</td><td>✅</td><td>—</td><td>—</td><td>✅</td><td>✅</td><td>—</td><td>—</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>—</td><td>✅</td></tr>
<tr><td>TRUEFREE F2</td><td>WuQi7034MXF2</td><td>WUQI</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#record-from-the-official-app">Needs a recording</a></td></tr>
<tr><td>Truengine 3 SE, Truengine 3SE</td><td>BT5106-3040</td><td>Qualcomm</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
<tr><td>Wings2</td><td>TS03WINGS2</td><td>Jieli</td><td colspan="15"><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Needs a device report</a></td><td>✅</td></tr>
</table>
</div>

The same list is on [GitHub](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/devices/soundpeats.md).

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
- [Edifier](https://omega-destroyer.github.io/PairFree/open-source-edifier-app/)
- [Vivo](https://omega-destroyer.github.io/PairFree/open-source-vivo-app/)
- [Denon](https://omega-destroyer.github.io/PairFree/open-source-denon-app/)

---

PairFree is an independent project. It is not affiliated with or endorsed by SOUNDPEATS, Anker, Samsung, Sony, Bose, Harman (JBL), Apple, Nothing, Google, QCY, 1MORE, EarFun, Cambridge Audio, Sennheiser, Jabra, Skullcandy, Huawei, Honor, OnePlus or OPPO; the names are used to say which earbuds it works with.
