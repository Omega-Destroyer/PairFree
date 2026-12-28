---
layout: page
title: "Open-source QCY app alternative"
description: "PairFree is a free, open-source Android and Windows app that controls QCY earbuds and headphones without the QCY app: no account, no internet access."
permalink: /open-source-qcy-app/
---

PairFree is a free, open-source Android and Windows app that controls QCY earbuds and headphones without the QCY app: no account, no internet access.

PairFree does not need the QCY app to run, but only one app can hold the control connection to the earbuds at a time, so close the QCY app first.

## What you can control

Each model shows only the settings it has:

- Battery for each earbud and the case, and noise control with its scenes and strength.
- The equalizer, as a curve of your own over the bands the earbuds report.
- What each tap, double tap, triple tap and hold does, game mode and its sound effects, in-ear detection, LDAC, two devices at once, the timed power-off and turning off after a disconnect, where the model has them.
- The newer rows, on the models whose panel lists them: head control (a nod answers a call, a shake rejects it), AI noise cancelling with what to do for each activity and noise level, spatial audio with head tracking, find my earbuds with the phone's sound, and pairing a new phone.
- Both of QCY's protocols: QCY's own, and the one used on JieLi chips.

## On Windows and Linux too

Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program (no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings. QCY is covered.

PairFree for Linux is the same program, drawn with GTK 4 and a system-tray icon. It needs GTK 4 and BlueZ, with the earbuds paired in the system's Bluetooth settings. The few models it cannot open yet are listed in [docs/LINUX.md](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/LINUX.md). QCY earbuds cannot be opened on Linux yet: their protocol needs a Bluetooth LE scan that the Linux build does not do.

<p><img src="https://omega-destroyer.github.io/PairFree/screenshots/android-home.png" width="250" alt="PairFree on Android: Home"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/android-sound.png" width="250" alt="PairFree on Android: Sound"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/windows-home.png" width="420" alt="PairFree on Windows: Home"></p>

## QCY models

PairFree knows 194 QCY models. Models that have been tried on real earbuds: QCY H3 Pro, QCY MeloBuds N30, QCY MeloBuds N65, QCY MeloBuds Pro, QCY T13 ANC2, QCY T18.

QCY support is read from QCY's own app. It has not been tried with PairFree yet.

If your model is not marked as tried, a device report from you adds it: see [how to help](https://github.com/Omega-Destroyer/PairFree#help-add-your-model).

## What works on each QCY model

<div style="overflow-x:auto">
194 models by the vendor id they advertise: 99 on QCY's own protocol, and 95 on JieLi's chips, whose protocol carries the same settings. From QCY's product list as <a href="https://github.com/hui1601/Quicky">Quicky</a> (commit <code>d13c68f</code>) recorded it.

<b>Tested</b>: tried with PairFree. <b>Not tested</b>: from QCY's app and product list alone. A device report from any model helps (<a href="https://github.com/Omega-Destroyer/PairFree/blob/main/README.md#help-add-your-model">Help add your model</a>).

<table>
<tr><th>Model</th><th>Vendor id</th><th>Chip</th><th>Type</th><th>Noise control</th><th>Also</th><th>Status</th></tr>
<tr><td>QCY AilyBuds Clear</td><td><code>5A75</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY AilyBuds E10</td><td><code>4778</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>LDAC, two devices, game mode, sleep mode, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY AilyBuds E20</td><td><code>4779</code></td><td>JieLi</td><td>Earbuds</td><td>ANC</td><td>wind detection, sleep mode, game mode, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY AilyBuds E50</td><td><code>5D41</code></td><td>WUQI</td><td>Earbuds</td><td>ANC, transparency (7 levels)</td><td>game mode, wind detection, sleep mode, spatial audio, LDAC, two devices, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY AilyBuds E50</td><td><code>5D46</code></td><td>WUQI</td><td>Earbuds</td><td>ANC, transparency (7 levels)</td><td>game mode, wind detection, sleep mode, spatial audio, LDAC, two devices, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY AilyBuds Lite</td><td><code>1972</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY AilyBuds Pro</td><td><code>4D48</code></td><td>WUQI</td><td>Earbuds</td><td>ANC</td><td>wind detection, game mode, sleep mode, balance, timed power off, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY AilyBuds Pro+</td><td><code>4D4B</code></td><td>WUQI</td><td>Earbuds</td><td>ANC</td><td>wind detection, LDAC, two devices, game mode, sleep mode, balance, timed power off, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY AilyPods</td><td><code>4976</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Ailypods Neo</td><td><code>497C</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>—</td><td>Not tested</td></tr>
<tr><td>QCY Ailypods Neo</td><td><code>497E</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>—</td><td>Not tested</td></tr>
<tr><td>QCY AilyPodsBuds Lite</td><td><code>19B1</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>—</td><td>Not tested</td></tr>
<tr><td>QCY Air</td><td><code>4A7F</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY ArcBuds</td><td><code>4D43</code></td><td>WUQI</td><td>Earbuds</td><td>ANC (4 scenes), transparency (7 levels)</td><td>game mode, sleep mode, balance, timed power off, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY ArcBuds Lite</td><td><code>1971</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY AT02</td><td><code>4B71</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>in-ear detection, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY BARAM</td><td><code>41B8</code></td><td>Other</td><td>Headphones</td><td>—</td><td>game mode, two devices, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Buds</td><td><code>1976</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Buds ANC</td><td><code>8072</code></td><td>JieLi</td><td>Earbuds</td><td>ANC (5 scenes), transparency</td><td>sleep mode, game mode, two devices, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY C1</td><td><code>11E1</code></td><td>Other</td><td>Headphones</td><td>—</td><td>game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY C1 CANAL</td><td><code>11E5</code></td><td>Other</td><td>Headphones</td><td>—</td><td>game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY C1 OPEN</td><td><code>11E4</code></td><td>Other</td><td>Headphones</td><td>—</td><td>game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY C2</td><td><code>11E2</code></td><td>Other</td><td>Headphones</td><td>—</td><td>game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Crossky C10</td><td><code>477B</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>game mode, sleep mode, two devices, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Crossky C30</td><td><code>4D52</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>game mode, spatial audio, sleep mode, touch sensitivity, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Crossky C30S</td><td><code>4D54</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>game mode, spatial audio, LDAC, sleep mode, touch sensitivity, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Crossky C50</td><td><code>4D55</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>adaptive volume, game mode, dynamic EQ, sleep mode, two devices, touch sensitivity, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Crossky C50</td><td><code>4D57</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>adaptive volume, game mode, dynamic EQ, sleep mode, two devices, touch sensitivity, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Crossky C50i</td><td><code>807A</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>two devices, adaptive volume, LDAC, game mode, bass boost, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Crossky C50S</td><td><code>4D5B</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>LDAC, adaptive volume, game mode, dynamic EQ, sleep mode, two devices, touch sensitivity, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Crossky C50S</td><td><code>4D5C</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>LDAC, adaptive volume, game mode, dynamic EQ, sleep mode, two devices, touch sensitivity, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Crossky GTR</td><td><code>4775</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Crossky GTR2</td><td><code>5A72</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>game mode, sleep mode, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Crossky Link</td><td><code>4161</code></td><td>Other</td><td>Headphones</td><td>—</td><td>game mode, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Crossky Link2</td><td><code>11E3</code></td><td>Other</td><td>Headphones</td><td>—</td><td>game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Crossky Link2</td><td><code>4D44</code></td><td>WUQI</td><td>Earbuds</td><td>—</td><td>game mode, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Crossky R50</td><td><code>4D56</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>adaptive volume, game mode, sleep mode, two devices, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Crossky R70</td><td><code>4D4F</code></td><td>WUQI</td><td>Earbuds</td><td>—</td><td>game mode, sleep mode, LDAC, two devices, balance, timed power off, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY CT01 APP</td><td><code>477D</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>game mode, sleep mode, two devices, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY CT03</td><td><code>5D43</code></td><td>WUQI</td><td>Earbuds</td><td>—</td><td>—</td><td>Not tested</td></tr>
<tr><td>QCY CT06 BlueTooth 6.0</td><td><code>4D59</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>adaptive volume, game mode, dynamic EQ, sleep mode, two devices, touch sensitivity, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY DT06</td><td><code>4B15</code></td><td>Qualcomm</td><td>Earbuds</td><td>—</td><td>game mode, touch controls</td><td>Not tested</td></tr>
<tr><td>QCY DT08</td><td><code>4978</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY DT08</td><td><code>497A</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY DT08</td><td><code>497B</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY DT10</td><td><code>4771</code></td><td>JieLi</td><td>Earbuds</td><td>ANC, transparency</td><td>sleep mode, game mode, balance, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Era 5</td><td><code>11E7</code></td><td>Other</td><td>Headphones</td><td>transparency</td><td>game mode, spatial audio, two devices, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Era 7</td><td><code>4179</code></td><td>JieLi</td><td>Headphones</td><td>—</td><td>game mode, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY FairyBuds</td><td><code>4979</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY G1</td><td><code>4C21</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>game mode, sleep mode, status light, touch controls</td><td>Not tested</td></tr>
<tr><td>QCY H2</td><td><code>4171</code></td><td>JieLi</td><td>Headphones</td><td>—</td><td>game mode, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY H2 Pro</td><td><code>4172</code></td><td>JieLi</td><td>Headphones</td><td>—</td><td>game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY H2APP PRO HEADSET</td><td><code>4174</code></td><td>JieLi</td><td>Headphones</td><td>—</td><td>game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY H2S Lite</td><td><code>41B6</code></td><td>Other</td><td>Headphones</td><td>—</td><td>game mode, two devices, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY H3</td><td><code>4173</code></td><td>JieLi</td><td>Headphones</td><td>ANC (5 scenes), transparency</td><td>game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY H3</td><td><code>4178</code></td><td>JieLi</td><td>Headphones</td><td>ANC (5 scenes), transparency</td><td>game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY H3 ANC HEADSET</td><td><code>4175</code></td><td>JieLi</td><td>Headphones</td><td>ANC (5 scenes), transparency</td><td>game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY H3 ANC HEADSET</td><td><code>417F</code></td><td>JieLi</td><td>Headphones</td><td>ANC (5 scenes), transparency</td><td>game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY H3 Lite</td><td><code>4176</code></td><td>JieLi</td><td>Headphones</td><td>ANC, transparency</td><td>game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY H3 Lite ANC APP</td><td><code>417A</code></td><td>JieLi</td><td>Headphones</td><td>ANC, transparency</td><td>game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/qcy/reports/H3Pro_4177_0.5.3.3.txt">QCY H3 Pro</a></td><td><code>4177</code></td><td>JieLi</td><td>Headphones</td><td>ANC (5 scenes), transparency</td><td>game mode, LDAC, two devices, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Tested</td></tr>
<tr><td>QCY H3 PRO ANC</td><td><code>417B</code></td><td>JieLi</td><td>Headphones</td><td>ANC (5 scenes), transparency</td><td>game mode, LDAC, two devices, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY H3S</td><td><code>417C</code></td><td>JieLi</td><td>Headphones</td><td>ANC (5 scenes), transparency</td><td>LDAC, two devices, sound mode (music, gaming, movie), balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY H3S EXTREME ANC</td><td><code>417D</code></td><td>JieLi</td><td>Headphones</td><td>ANC (5 scenes), transparency</td><td>LDAC, two devices, sound mode (music, gaming, movie), balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY H4</td><td><code>41D1</code></td><td>BES</td><td>Headphones</td><td>ANC (4 scenes), transparency</td><td>game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY H4 ANC HEADSET</td><td><code>41D2</code></td><td>BES</td><td>Headphones</td><td>ANC (4 scenes), transparency</td><td>game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY HEROAD GT2</td><td><code>41B7</code></td><td>Other</td><td>Headphones</td><td>—</td><td>—</td><td>Not tested</td></tr>
<tr><td>QCY Heroad V200</td><td><code>41B2</code></td><td>Other</td><td>Headphones</td><td>—</td><td>sound mode (music, gaming, movie), timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Heroad VT200</td><td><code>41B5</code></td><td>Other</td><td>Headphones</td><td>—</td><td>sound mode (music, gaming, movie), timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY HT01</td><td><code>4DA1</code></td><td>RD</td><td>Earbuds</td><td>—</td><td>in-ear detection, game mode, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY HT01C</td><td><code>4CC1</code></td><td>Realtek</td><td>Earbuds</td><td>—</td><td>in-ear detection, game mode, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY HT02</td><td><code>4BC2</code></td><td>Realtek</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY HT02</td><td><code>4BC5</code></td><td>Realtek</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY HT03</td><td><code>4BC1</code></td><td>Realtek</td><td>Earbuds</td><td>—</td><td>game mode, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY HT03</td><td><code>4BC4</code></td><td>Realtek</td><td>Earbuds</td><td>—</td><td>game mode, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY HT03S</td><td><code>4DD1</code></td><td>BES</td><td>Earbuds</td><td>—</td><td>game mode, sleep mode, balance, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY HT07 ANC APP</td><td><code>4D47</code></td><td>WUQI</td><td>Earbuds</td><td>ANC (4 scenes), transparency (7 levels)</td><td>game mode, sleep mode, balance, timed power off, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY HT08</td><td><code>4D49</code></td><td>WUQI</td><td>Earbuds</td><td>ANC (5 scenes), transparency (7 levels)</td><td>game mode, in-ear detection, sleep mode, LDAC, two devices, balance, timed power off, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY HT08 MeloBuds Pro Plus</td><td><code>4D4E</code></td><td>WUQI</td><td>Earbuds</td><td>ANC (5 scenes), transparency (7 levels)</td><td>game mode, sleep mode, LDAC, two devices, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY HT10 Hires ANC APP</td><td><code>4D4D</code></td><td>WUQI</td><td>Earbuds</td><td>ANC</td><td>wind detection, LDAC, two devices, game mode, sleep mode, balance, timed power off, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY HT10ANC APP</td><td><code>4D4C</code></td><td>WUQI</td><td>Earbuds</td><td>ANC</td><td>wind detection, game mode, sleep mode, balance, timed power off, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY HT12 MeloBuds N50</td><td><code>477C</code></td><td>JieLi</td><td>Earbuds</td><td>ANC (5 scenes), transparency</td><td>sleep mode, game mode, two devices, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY HT16 MeloBuds</td><td><code>8073</code></td><td>JieLi</td><td>Earbuds</td><td>ANC (5 scenes), transparency</td><td>sleep mode, game mode, two devices, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY HT19 MeloBuds DUAL BT6</td><td><code>5D4B</code></td><td>WUQI</td><td>Earbuds</td><td>ANC (5 scenes), transparency (7 levels)</td><td>game mode, wind detection, sleep mode, LDAC, two devices, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY HT20 MeloBuds NEO BT6</td><td><code>807C</code></td><td>JieLi</td><td>Earbuds</td><td>ANC (5 scenes), transparency</td><td>sleep mode, two devices, balance, timed power off, game mode and sound effects, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY HT27</td><td><code>5D4D</code></td><td>WUQI</td><td>Earbuds</td><td>—</td><td>—</td><td>Not tested</td></tr>
<tr><td>QCY M10</td><td><code>4D95</code></td><td>ZR</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY M18</td><td><code>4A79</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode</td><td>Not tested</td></tr>
<tr><td>QCY M18</td><td><code>4C74</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>in-ear detection, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY M18</td><td><code>4C77</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>in-ear detection, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY MeloBuds A30</td><td><code>4D5D</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>—</td><td>Not tested</td></tr>
<tr><td>QCY MeloBuds A30</td><td><code>8076</code></td><td>JieLi</td><td>Earbuds</td><td>ANC (5 scenes), transparency (7 levels)</td><td>wind detection, sleep mode, two devices, LDAC, dynamic EQ, Eco Mode, balance, timed power off, AI noise cancelling, game mode and sound effects, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY MeloBuds A30</td><td><code>807D</code></td><td>JieLi</td><td>Earbuds</td><td>ANC (5 scenes), transparency (7 levels)</td><td>wind detection, sleep mode, two devices, LDAC, dynamic EQ, Eco Mode, noise button cycle, balance, timed power off, AI noise cancelling, game mode and sound effects, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY Melobuds ANC</td><td><code>4D41</code></td><td>WUQI</td><td>Earbuds</td><td>ANC (3 scenes), transparency (7 levels)</td><td>game mode, sleep mode, balance, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY MeloBuds HT18 Lite</td><td><code>5D4C</code></td><td>WUQI</td><td>Earbuds</td><td>ANC (5 scenes), transparency (7 levels)</td><td>game mode, wind detection, sleep mode, LDAC, two devices, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY MeloBuds N20</td><td><code>8074</code></td><td>JieLi</td><td>Earbuds</td><td>ANC (5 scenes), transparency</td><td>sleep mode, game mode, two devices, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY MeloBuds N20 Pro</td><td><code>8079</code></td><td>JieLi</td><td>Earbuds</td><td>ANC (5 scenes), transparency</td><td>sleep mode, LDAC, two devices, balance, timed power off, game mode and sound effects, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/qcy/reports/MeloBudsN30_8071_2.0.3_windows.txt">QCY MeloBuds N30</a></td><td><code>8071</code></td><td>JieLi</td><td>Earbuds</td><td>ANC (5 scenes), transparency</td><td>sleep mode, game mode, two devices, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Tested</td></tr>
<tr><td>QCY MeloBuds N50</td><td><code>477A</code></td><td>JieLi</td><td>Earbuds</td><td>ANC (5 scenes), transparency</td><td>sleep mode, game mode, two devices, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY MeloBuds N60</td><td><code>5D42</code></td><td>WUQI</td><td>Earbuds</td><td>ANC (5 scenes), transparency (7 levels)</td><td>game mode, wind detection, sleep mode, LDAC, two devices, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY MeloBuds N60</td><td><code>5D47</code></td><td>WUQI</td><td>Earbuds</td><td>ANC (5 scenes), transparency (7 levels)</td><td>game mode, wind detection, sleep mode, LDAC, two devices, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/qcy/reports/N65_807B_2.0.11.txt">QCY MeloBuds N65</a></td><td><code>807B</code></td><td>JieLi</td><td>Earbuds</td><td>ANC (5 scenes), transparency (4 levels)</td><td>sleep mode, two devices, LDAC, dynamic EQ, balance, timed power off, head control, AI noise cancelling, spatial audio, game mode and sound effects, turn off after disconnecting, find my earbuds, paired phones and pairing a new one</td><td>Tested</td></tr>
<tr><td>QCY MeloBuds N65</td><td><code>807E</code></td><td>JieLi</td><td>Earbuds</td><td>ANC (5 scenes), transparency (7 levels)</td><td>sleep mode, two devices, LDAC, dynamic EQ, balance, timed power off, head control, AI noise cancelling, spatial audio, game mode and sound effects, turn off after disconnecting, find my earbuds, paired phones and pairing a new one</td><td>Not tested</td></tr>
<tr><td>QCY MeloBuds N70</td><td><code>5D40</code></td><td>WUQI</td><td>Earbuds</td><td>ANC (5 scenes), transparency (7 levels)</td><td>game mode, wind detection, sleep mode, LDAC, two devices, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY MeloBuds N70</td><td><code>5D45</code></td><td>WUQI</td><td>Earbuds</td><td>ANC (5 scenes), transparency (7 levels)</td><td>game mode, wind detection, sleep mode, LDAC, two devices, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY MeloBuds N70i</td><td><code>5D48</code></td><td>WUQI</td><td>Earbuds</td><td>ANC (5 scenes), transparency (7 levels)</td><td>game mode, wind detection, sleep mode, LDAC, two devices, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY MeloBuds N70i</td><td><code>5D49</code></td><td>WUQI</td><td>Earbuds</td><td>ANC (5 scenes), transparency (7 levels)</td><td>game mode, wind detection, sleep mode, LDAC, two devices, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY MeloBuds Neo</td><td><code>5A73</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/qcy/reports/MeloBudsPro_4D4A_2.0.6.txt">QCY MeloBuds Pro</a></td><td><code>4D4A</code></td><td>WUQI</td><td>Earbuds</td><td>ANC (5 scenes), transparency (7 levels)</td><td>game mode, sleep mode, LDAC, two devices, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Tested</td></tr>
<tr><td>QCY QT10</td><td><code>4DC1</code></td><td>Realtek</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY QT10 Pro</td><td><code>4DC5</code></td><td>Realtek</td><td>Earbuds</td><td>—</td><td>game mode, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY QT10S</td><td><code>4D14</code></td><td>Qualcomm</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY QT11</td><td><code>4DC2</code></td><td>Realtek</td><td>Earbuds</td><td>—</td><td>game mode, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY QT12</td><td><code>4A72</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY QT12</td><td><code>4C72</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY QT12</td><td><code>4D86</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY QT12S</td><td><code>4D99</code></td><td>ZR</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY QT12S</td><td><code>4DC4</code></td><td>Realtek</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY QT16</td><td><code>4B12</code></td><td>Qualcomm</td><td>Earbuds</td><td>—</td><td>game mode, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY RACE</td><td><code>4D5A</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>game mode, sleep mode, two devices, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T11S</td><td><code>4D17</code></td><td>Qualcomm</td><td>Earbuds</td><td>—</td><td>in-ear detection, game mode, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T13</td><td><code>4A73</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T13</td><td><code>4A7D</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T13</td><td><code>4D9A</code></td><td>ZR</td><td>Earbuds</td><td>—</td><td>sleep mode, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T13 ANC</td><td><code>4772</code></td><td>JieLi</td><td>Earbuds</td><td>ANC, transparency</td><td>sleep mode, game mode, balance, find my earbuds</td><td>Not tested</td></tr>
<tr><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/qcy/reports/T13ANC2_4776_0.1.0.2.txt">QCY T13 ANC2</a></td><td><code>4776</code></td><td>JieLi</td><td>Earbuds</td><td>ANC, transparency</td><td>sleep mode, game mode, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Tested</td></tr>
<tr><td>QCY T13 ANC2 APP</td><td><code>4777</code></td><td>JieLi</td><td>Earbuds</td><td>ANC, transparency</td><td>sleep mode, game mode, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T13 Plus</td><td><code>8075</code></td><td>JieLi</td><td>Earbuds</td><td>ANC (5 scenes), transparency</td><td>sleep mode, game mode, two devices, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T13 Pro</td><td><code>4A7C</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T13 Pro</td><td><code>8077</code></td><td>JieLi</td><td>Earbuds</td><td>ANC (5 scenes), transparency</td><td>sleep mode, two devices, balance, timed power off, game mode and sound effects, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T13 PRO ANC BT6</td><td><code>9071</code></td><td>JieLi</td><td>Earbuds</td><td>ANC (5 scenes), transparency</td><td>sleep mode, two devices, balance, timed power off, game mode and sound effects, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T13X</td><td><code>497F</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T13X</td><td><code>5A71</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T13X APP</td><td><code>5971</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T13X APP</td><td><code>5A76</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T17</td><td><code>4971</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T17</td><td><code>4972</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T17S</td><td><code>4B13</code></td><td>Qualcomm</td><td>Earbuds</td><td>—</td><td>game mode, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/qcy/reports/T18_4A11_1.0.98.txt">QCY T18</a></td><td><code>4A11</code></td><td>Qualcomm</td><td>Earbuds</td><td>—</td><td>game mode, touch controls, find my earbuds</td><td>Tested</td></tr>
<tr><td>QCY T18</td><td><code>4B14</code></td><td>Qualcomm</td><td>Earbuds</td><td>—</td><td>—</td><td>Not tested</td></tr>
<tr><td>QCY T19</td><td><code>4974</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode</td><td>Not tested</td></tr>
<tr><td>QCY T1C</td><td><code>4973</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode</td><td>Not tested</td></tr>
<tr><td>QCY T1C</td><td><code>4D32</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T1C</td><td><code>4D94</code></td><td>ZR</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T1C Pro</td><td><code>497D</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T1S</td><td><code>4D33</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T1S</td><td><code>4D96</code></td><td>ZR</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T1X</td><td><code>4D12</code></td><td>Qualcomm</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T29 APP</td><td><code>1975</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T2C</td><td><code>4975</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode</td><td>Not tested</td></tr>
<tr><td>QCY T2C</td><td><code>49AF</code></td><td>RD</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T2C</td><td><code>4D97</code></td><td>ZR</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T3</td><td><code>4D24</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T30 AIR</td><td><code>5A77</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>game mode, sleep mode, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T31 MeloBuds Neo</td><td><code>5A78</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T33 APP</td><td><code>4D53</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>game mode, spatial audio, sleep mode, touch sensitivity, balance, timed power off, touch controls, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T4</td><td><code>4D27</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T4</td><td><code>4D31</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T41 Motif</td><td><code>1978</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T43 Buds</td><td><code>1977</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T4S</td><td><code>4D15</code></td><td>Qualcomm</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T5</td><td><code>4A71</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T5</td><td><code>4A77</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T5</td><td><code>4C73</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T5</td><td><code>4D21</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T5 Pro</td><td><code>4D25</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T5S</td><td><code>4D22</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>in-ear detection, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T6</td><td><code>4D23</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T6</td><td><code>4D35</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T7</td><td><code>4A74</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>in-ear detection, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T7</td><td><code>4C75</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>in-ear detection, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T7</td><td><code>4D71</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>in-ear detection, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T7</td><td><code>4D92</code></td><td>ZR</td><td>Earbuds</td><td>—</td><td>in-ear detection, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T7S</td><td><code>4D81</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>in-ear detection, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T8</td><td><code>4A75</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>in-ear detection, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T8</td><td><code>4A78</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>in-ear detection, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T8</td><td><code>4C71</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>in-ear detection, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T8</td><td><code>4C76</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>in-ear detection, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T8</td><td><code>4C78</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>in-ear detection, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T8</td><td><code>4D72</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>in-ear detection, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T8</td><td><code>4D93</code></td><td>ZR</td><td>Earbuds</td><td>—</td><td>in-ear detection, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T8</td><td><code>4DB1</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>in-ear detection, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T8S</td><td><code>4A7B</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>in-ear detection, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T8S</td><td><code>4D82</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>in-ear detection, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T9</td><td><code>4D91</code></td><td>ZR</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY T9S</td><td><code>4D34</code></td><td>Other</td><td>Earbuds</td><td>—</td><td>touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY TWS HT05</td><td><code>4D42</code></td><td>WUQI</td><td>Earbuds</td><td>ANC (3 scenes), transparency (7 levels)</td><td>game mode, sleep mode, balance, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY TWS HT07</td><td><code>4D46</code></td><td>WUQI</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, balance, timed power off, touch controls, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY TWS QT26</td><td><code>5A74</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY TWS QT27</td><td><code>1974</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, balance, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY TWS QT29</td><td><code>1973</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>sleep mode, game mode, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY-T22APP</td><td><code>4162</code></td><td>Other</td><td>Headphones</td><td>—</td><td>game mode, timed power off, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY-T35 AilyBuds</td><td><code>477F</code></td><td>JieLi</td><td>Earbuds</td><td>—</td><td>LDAC, two devices, game mode, sleep mode, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
<tr><td>QCY-T37 ANC AilyBuds</td><td><code>477E</code></td><td>JieLi</td><td>Earbuds</td><td>ANC</td><td>wind detection, sleep mode, game mode, balance, timed power off, turn off after disconnecting, find my earbuds</td><td>Not tested</td></tr>
</table>
</div>

The same list is on [GitHub](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/devices/qcy.md).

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
