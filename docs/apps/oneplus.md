---
layout: page
title: "HeyMelody and realme Link alternative for earbuds"
description: "PairFree is a free, open-source Android, Windows and Linux app that controls OnePlus, OPPO, realme and DIZO earbuds without HeyMelody or realme Link: no account, no internet access."
permalink: /open-source-oneplus-app/
---

PairFree is a free, open-source Android, Windows and Linux app that controls OnePlus, OPPO, realme and DIZO earbuds without HeyMelody or realme Link: no account, no internet access.

PairFree does not need HeyMelody and realme Link to run, but only one app can hold the control connection to the earbuds at a time, so close HeyMelody and realme Link first.

## What you can control

Each model shows only the settings it has:

- Battery for each earbud and the case.
- Noise control: off, noise cancelling with its levels and transparency, on the models that have them.
- The equalizer presets each model offers, custom equalizers, touch controls, game mode, dynamic bass and the other switches each model has.

## On Windows and Linux too

Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program (no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings. OnePlus, OPPO and realme is covered.

PairFree for Linux is the same program, drawn with GTK 4 and a system-tray icon. It needs GTK 4 and BlueZ, with the earbuds paired in the system's Bluetooth settings. The few models it cannot open yet are listed in [docs/LINUX.md](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/LINUX.md).

<p><img src="https://omega-destroyer.github.io/PairFree/screenshots/android-home.png" width="250" alt="PairFree on Android: Home"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/android-sound.png" width="250" alt="PairFree on Android: Sound"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/windows-home.png" width="420" alt="PairFree on Windows: Home"></p>

## OnePlus, OPPO and realme models

PairFree knows 119 OnePlus, OPPO and realme models. Models that have been tried on real earbuds: OPPO Enco Buds2 Pro, OnePlus Buds 4, OnePlus Nord Buds 3 Pro, realme Buds Air7, realme Buds T200 Lite, realme Buds T300, realme Buds T310.

OnePlus and OPPO support is read from HeyMelody (117.6.6) and realme and DIZO support from realme Link (5.8.811.2814), which are the same protocol; both were checked against the official apps, and the OnePlus side against PairFree run on virtual earbuds. None of the realme and DIZO models has been tried on real earbuds yet.

If your model is not marked as tried, a device report from you adds it: see [how to help](https://github.com/Omega-Destroyer/PairFree#help-add-your-model).

## What works on each OnePlus, OPPO and realme model

<div style="overflow-x:auto">
<table>
<tr><th>Model</th><th>Product id</th><th>Implemented</th><th>Status</th></tr>
<tr><td>OPPO Enco M31</td><td><code>050410</code></td><td>battery</td><td>Not tested</td></tr>
<tr><td>OnePlus BulletsWireless Z2 ANC</td><td><code>050C14</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets</td><td>Not tested</td></tr>
<tr><td>OnePlus Bullets Wireless Z3</td><td><code>051014</code></td><td>battery; 4 equalizer presets</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Free</td><td><code>060410</code></td><td>battery</td><td>Not tested</td></tr>
<tr><td>OnePlus Buds</td><td><code>060414</code></td><td>battery</td><td>Not tested</td></tr>
<tr><td>OPPO Enco W31</td><td><code>060810</code></td><td>battery</td><td>Not tested</td></tr>
<tr><td>OnePlus Buds Z</td><td><code>060814</code></td><td>battery</td><td>Not tested</td></tr>
<tr><td>OPPO Enco W51</td><td><code>060C10</code></td><td>battery</td><td>Not tested</td></tr>
<tr><td>OnePlus Buds Pro</td><td><code>060C14</code></td><td>battery; noise control: off, transparency; 4 equalizer presets</td><td>Not tested</td></tr>
<tr><td>OnePlus Buds Z2</td><td><code>061014</code></td><td>battery; noise control: off, transparency; 4 equalizer presets</td><td>Not tested</td></tr>
<tr><td>OPPO Enco X</td><td><code>061410</code></td><td>battery; noise control: off, transparency; 3 equalizer presets</td><td>Not tested</td></tr>
<tr><td>OnePlus Nord Buds</td><td><code>061414</code></td><td>battery; 4 equalizer presets</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Air</td><td><code>061810</code></td><td>battery</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Play</td><td><code>061C10</code></td><td>battery</td><td>Not tested</td></tr>
<tr><td>OnePlus Nord Buds CE</td><td><code>061C14</code></td><td>battery; 4 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Free2</td><td><code>062010</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OnePlus Buds Pro 2</td><td><code>062014</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode</td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/oneplus/emulator_vectors.json">Vendor app and PairFree tested virtually</a>; no hardware test</td></tr>
<tr><td>OPPO Enco Buds</td><td><code>062410</code></td><td>battery; game mode</td><td>Not tested</td></tr>
<tr><td>OnePlus Nord Buds 2</td><td><code>062414</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Air Lite</td><td><code>062810</code></td><td>battery; game mode</td><td>Not tested</td></tr>
<tr><td>OnePlus Nord Buds 2r</td><td><code>062C14</code></td><td>battery; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco R</td><td><code>063010</code></td><td>battery; 4 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Air2</td><td><code>063410</code></td><td>battery; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OnePlus Buds Pro 2R</td><td><code>063414</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Air2 Pro</td><td><code>063810</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco X2</td><td><code>063C10</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OnePlus Buds 3</td><td><code>063C14</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Free2i</td><td><code>064010</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OnePlus Buds Pro 3</td><td><code>064014</code></td><td>battery; noise control: off, noise cancelling, transparency; 5 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OnePlus Nord Buds 3 Pro</td><td><code>064414</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode</td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/oneplus/reports/OnePlusNordBuds3Pro_064414_0.30.0.txt">Tested</a> by a user report</td></tr>
<tr><td>OPPO Enco Buds2</td><td><code>064810</code></td><td>battery; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Air3</td><td><code>064C10</code></td><td>battery; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco R Pro</td><td><code>065010</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OnePlus Nord Buds 3</td><td><code>065014</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OnePlus Buds 4</td><td><code>065414</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode</td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/oneplus/reports/OnePlusBuds4_065414_0.11.1.txt">Tested</a> by a user report</td></tr>
<tr><td>OnePlus Nord Buds 3r</td><td><code>065854</code></td><td>battery; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Air3 Pro</td><td><code>065C10</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco X3i</td><td><code>066810</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Air3i</td><td><code>067010</code></td><td>battery; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco X3</td><td><code>067410</code></td><td>battery; noise control: off, noise cancelling, transparency; 5 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Air3s</td><td><code>067810</code></td><td>battery; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Air4 Pro</td><td><code>067C10</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Buds2 Pro</td><td><code>068010</code></td><td>battery; 3 equalizer presets; game mode</td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/oneplus/reports/OPPOEncoBuds2Pro_068010_0.18.1.txt">Tested</a> by a user report</td></tr>
<tr><td>OnePlus Buds</td><td><code>068414</code></td><td>battery</td><td>Not tested</td></tr>
<tr><td>OnePlus Buds Z</td><td><code>068814</code></td><td>battery</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Air4</td><td><code>069010</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Buds3</td><td><code>06A450</code></td><td>battery; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Buds3 Pro</td><td><code>06A850</code></td><td>battery; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Clip</td><td><code>06B810</code></td><td>battery; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco X3s</td><td><code>06BC10</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Air5s</td><td><code>06C810</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Air5</td><td><code>06D810</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Clip2</td><td><code>06E010</code></td><td>battery; 4 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>realme TechLife Wireless Z3</td><td><code>051C52</code></td><td>battery; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; 4 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme TechLife Wireless Z3ANC</td><td><code>052052</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 6 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme TechLife Buds</td><td><code>066012</code></td><td>battery; 4 equalizer presets; game mode; touch controls; custom equalizer; 3 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme TechLife Buds T200 Lite</td><td><code>067C52</code></td><td>battery; 4 equalizer presets; game mode; touch controls; custom equalizer; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme TechLife Buds T500</td><td><code>067052</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; 3 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme TechLife Buds T500 Pro</td><td><code>067852</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 8 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Air 5</td><td><code>062012</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 5 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Air 5 Pro</td><td><code>061C12</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 9 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Air 3S</td><td><code>061012</code></td><td>battery; 4 equalizer presets; game mode; touch controls; custom equalizer; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Air6</td><td><code>063412</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 6 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Air6 Pro</td><td><code>063012</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 9 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Air7</td><td><code>064812</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 8 more switches</td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/oneplus/reports/realmeBudsAir7_064812_0.30.0.txt">Tested</a> by a user report</td></tr>
<tr><td>realme Buds Air7 Pro</td><td><code>064C12</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 9 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Air8</td><td><code>066812</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 8 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Air8 Pro</td><td><code>066C12</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 9 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Clip</td><td><code>065C12</code></td><td>battery; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; 3 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds T200x</td><td><code>065852</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; custom equalizer; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds T200</td><td><code>065452</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; 4 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds T200 Lite</td><td><code>065052</code></td><td>battery; 4 equalizer presets; game mode; touch controls; custom equalizer; 1 more switches</td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/oneplus/reports/realmeBudsT200Lite_065052_0.30.0.txt">Tested</a> by a user report</td></tr>
<tr><td>realme Buds T500 Pro</td><td><code>066452</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 8 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds T500 Pro HP Ed</td><td><code>067452</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 8 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds T110</td><td><code>062812</code></td><td>battery; 3 equalizer presets; game mode; touch controls</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds T02</td><td><code>065052</code></td><td>battery; 4 equalizer presets; game mode; touch controls; custom equalizer; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds T01</td><td><code>064412</code></td><td>battery; 3 equalizer presets; game mode; touch controls</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds T300</td><td><code>062412</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; custom equalizer; 2 more switches</td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/oneplus/reports/realmeBudsT300_issue466.txt">Tested</a> by a user report</td></tr>
<tr><td>realme Buds T300 Pro</td><td><code>066452</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 8 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds T310</td><td><code>063C12</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 5 more switches</td><td><a href="https://github.com/Omega-Destroyer/PairFree/blob/main/data/oneplus/reports/realmeBudsT310_063C12_0.30.0.txt">Tested</a> by a user report</td></tr>
<tr><td>realme Buds Wireless 3 Neo</td><td><code>050C12</code></td><td>battery; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; 3 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Wireless 3</td><td><code>050812</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; dynamic bass; custom equalizer; 4 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Wireless 5 ANC</td><td><code>051412</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 6 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Wireless 6 Neo</td><td><code>051812</code></td><td>battery; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; 4 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds N1</td><td><code>064012</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 5 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds N1 Pro</td><td><code>063812</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 6 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>DIZO Buds Z Power</td><td><code>dizo-z-power</code></td><td>battery; 3 equalizer presets; game mode; touch controls; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Air 2</td><td><code>legacy-realme-buds-air-2</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode; touch controls; 2 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>DIZO GoPods</td><td><code>legacy-dizo-gopods</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode; touch controls; 2 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Air 2 Neo</td><td><code>legacy-realme-buds-air-2-neo</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode; touch controls; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Q2 TWS</td><td><code>legacy-realme-buds-q2-tws</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode; touch controls; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>DIZO GoPods Neo</td><td><code>legacy-dizo-gopods-neo</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode; touch controls; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Air Pro</td><td><code>legacy-realme-buds-air-pro</code></td><td>battery; noise control: off, noise cancelling, transparency; 2 equalizer presets; game mode; touch controls; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Air 3</td><td><code>060812</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode; touch controls; ear tip fit test; 5 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Air 3 Neo</td><td><code>061812</code></td><td>battery; 3 equalizer presets; game mode; touch controls</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Air 3 Lite</td><td><code>legacy-realme-buds-air-3-lite</code></td><td>battery; 3 equalizer presets; game mode; touch controls</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Q2s</td><td><code>060C12</code></td><td>battery; 3 equalizer presets; game mode; touch controls</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds T100</td><td><code>061412</code></td><td>battery; 3 equalizer presets; game mode; touch controls</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme TechLife Buds T100</td><td><code>legacy-realme-techlife-buds-t100</code></td><td>battery; 3 equalizer presets; game mode; touch controls</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Q3</td><td><code>legacy-realme-buds-q3</code></td><td>battery; 4 equalizer presets; game mode; touch controls; custom equalizer; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Wireless 2</td><td><code>legacy-realme-buds-wireless-2</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode; touch controls; 2 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>DIZO Buds Z</td><td><code>legacy-dizo-buds-z</code></td><td>battery; 3 equalizer presets; game mode; touch controls; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>DIZO Buds P</td><td><code>legacy-dizo-buds-p</code></td><td>battery; 3 equalizer presets; game mode; touch controls; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>DIZO Buds Z Pro</td><td><code>legacy-dizo-buds-z-pro</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode; touch controls; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Wireless 2 Neo</td><td><code>C70A6D</code></td><td>battery; 4 equalizer presets; game mode; touch controls; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>DIZO Wireless</td><td><code>legacy-dizo-wireless</code></td><td>battery; 4 equalizer presets; game mode; touch controls; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>DIZO Wireless Power</td><td><code>legacy-dizo-wireless-power</code></td><td>battery; 4 equalizer presets; game mode; touch controls; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>DIZO Wireless Active</td><td><code>legacy-dizo-wireless-active</code></td><td>battery; 4 equalizer presets; game mode; touch controls; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>DIZO Wireless Pro</td><td><code>legacy-dizo-wireless-pro</code></td><td>battery; 4 equalizer presets; game mode; touch controls; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>DIZO Wireless Dash</td><td><code>legacy-dizo-wireless-dash</code></td><td>battery; 4 equalizer presets; game mode; touch controls; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Wireless 2S</td><td><code>050412</code></td><td>battery; 4 equalizer presets; game mode; touch controls; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Air</td><td><code>ld-realme-buds-air</code></td><td>battery; touch controls</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Air Neo</td><td><code>ld-realme-buds-air-neo</code></td><td>battery; game mode; touch controls</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Q</td><td><code>wm-realme-buds-q</code></td><td>battery; game mode; touch controls</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Qs</td><td><code>wm-realme-buds-qs</code></td><td>battery; game mode; touch controls</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Q2</td><td><code>wm-realme-buds-q2</code></td><td>battery; 3 equalizer presets; game mode; touch controls</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Q2 Neo</td><td><code>wm-realme-buds-q2-neo</code></td><td>battery; 3 equalizer presets; game mode; touch controls</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>DIZO GoPods D</td><td><code>wm-dizo-gopods-d</code></td><td>battery; 3 equalizer presets; game mode; touch controls</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Wireless Pro</td><td><code>wm-realme-buds-wireless-pro</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode; touch controls</td><td>Read from realme Link 5.8.811; not tested</td></tr>
</table>
</div>

The same list is on [GitHub](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/devices/oneplus.md).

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
