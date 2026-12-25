# OnePlus, OPPO, realme and DIZO

PairFree is growing into one app for earbuds of several brands, with the same screens for each. OnePlus and OPPO support is new and
has been tried on a few pairs: a user's OnePlus Buds 4 (issue #4), an OPPO Enco Buds2 Pro (issue #78, on 0.18.1) and a OnePlus Nord Buds 4 Pro, all reported as
working, and a OnePlus Nord Buds 3 Pro on Windows (issue #452, 0.30.0: every setting tried worked; its case battery read 0% with both earbuds out, fixed since). No frames were recorded. Nobody on the project owns a pair, so every other model relies on reports from people who do.
It is written from OnePlus's HeyMelody app (117.6.6, which also controls OPPO's earbuds), whose protocol and model catalog were read from the
app (`docs/oneplus/PROTOCOL.md`). Two kinds of virtual checks exist, both separate from real earbuds: the official app was run against a
virtual OnePlus Buds Pro 2 to record what it sends, and PairFree was run against a virtual one that answered as HeyMelody's parsers expect.

PairFree lists the earbuds among your paired devices by their Bluetooth name and talks to them over the serial service HeyMelody uses. Close
HeyMelody first: only one app can hold the connection.

What it shows, on the models whose catalog entry has each (Apple-style "show only what is reported" applies: a setting appears once the
earbuds answer its read):
- **Home:** the battery (left, right and case), noise control (off, noise cancelling, transparency) and, where the model has them, the level of the mode that is on (smart, strong, moderate, light; or the auto mode's range) and which modes a long press cycles through (at least two).
- **Sound:** the equalizer preset the model offers (the preset names are HeyMelody's English ones), and on the models with one the custom equalizers the earbuds keep: choose one, change its bands (-6 to +6 dB) and add a new one while there is room. Deleting and renaming one are left to HeyMelody.
- **Controls:** what a single, double and triple tap, a hold, a slide or a long press does on each earbud, and the call controls, among the functions the model allows (play or pause, previous, next, voice assistant, volume, switch device, game mode, nothing and the like). The slide, long press and call rows are written from the app's layouts and not yet checked against any reply.
- **Sound** also has spatial audio (off, fixed, head tracking) on the models that list it.
- **Sound** also has the audio codec choice (SBC, AAC, LDAC, aptX and LHDC, among the ones the earbuds list) on the three models whose catalog gives them HeyMelody's high-quality audio screen (OPPO Enco X2, Enco Air3 Pro, Enco Free3); the earbuds restart when it is changed, so PairFree asks first. It sets what the earbuds offer; the phone still has to support the codec.
- **Sound** also has the hearing enhancement test (with the earbuds' ear scan where the model has one) and its switch, the switches for high-quality audio, automatic volume and the bass engine, on the models whose catalog lists them.
- **Controls** also has tap sensitivity (1 to 5) and, where the model has head gestures, a switch and which gesture answers a call (the other declines).
- **Device:** game mode, in-ear detection, dual connection (the switch, and a choice to connect or disconnect each other device the earbuds know; this phone is never offered), voice prompt volume, Swift Pair, sleep detection and the other switches the catalog gives the model, the ear tip fit test (the shared fit test screen), and a button that makes the earbuds play a sound so they can be found.

All of these are written from HeyMelody's code; apart from the two pairs above they have only been exercised against invented replies.

Not yet: the bass engine's level, per-ear long-press cycles, personalized noise and zen mode
(`docs/oneplus/CATALOG_MAPPING.md` says what was checked for each). LE audio is switched by the phone's own Bluetooth stack, not by a setting.
Debug, firmware, find-my and account commands are never sent.

**realme and DIZO** (58 models of realme Link 5.8.811.2814's TL stack, and the Buds Air and Air Neo over Airoha's RACE, listed in the table below) are read from the app itself (`docs/oneplus/PROTOCOL.md`, section 14): the same protocol with its own tables for noise control, the equalizer presets and custom equalizers, touch controls, switches, dynamic bass and the volume enhancer. Three realme models have been tried by users on 0.30.0 and work: the Buds T310 (issue #289), the Buds Air7 (issue #405) and the Buds T200 Lite (issue #170); no other realme or DIZO model has been tried yet. The Buds Q family and Wireless Pro (a serial protocol of their own, section 15) need the official app's HMAC key before they answer: PairFree asks for it once (a text row on the Home tab), keeps it on the device only and cannot ship it. The personalised noise cancellation test is offered on the models that have it, and the Buds Air 3 has its strong and weak noise levels. Golden Sound (with its ear scan) and Hear ID are on the Sound tab of the models that have them. Close realme Link first.

## Help wanted

A device report from any model helps:
1. Connect the earbuds in PairFree.
2. Tap **Copy device report** on the Device tab.
3. Paste it into a new issue.

It lists the product id, the capability bits the earbuds reported and the answers PairFree asked for, with no name, serial number or address.
Say which phone and Android version you used and which settings worked.

## All models

<!-- oneplus-table:start (generated by tools/gen_oneplus_table.py; do not edit) -->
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
<tr><td>OnePlus Buds Pro 2</td><td><code>062014</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode</td><td><a href="../../data/oneplus/emulator_vectors.json">Vendor app and PairFree tested virtually</a>; no hardware test</td></tr>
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
<tr><td>OnePlus Nord Buds 3 Pro</td><td><code>064414</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode</td><td><a href="../../data/oneplus/reports/OnePlusNordBuds3Pro_064414_0.30.0.txt">Tested</a> by a user report</td></tr>
<tr><td>OPPO Enco Buds2</td><td><code>064810</code></td><td>battery; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Air3</td><td><code>064C10</code></td><td>battery; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco R Pro</td><td><code>065010</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OnePlus Nord Buds 3</td><td><code>065014</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OnePlus Buds 4</td><td><code>065414</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode</td><td><a href="../../data/oneplus/reports/OnePlusBuds4_065414_0.11.1.txt">Tested</a> by a user report</td></tr>
<tr><td>OnePlus Nord Buds 3r</td><td><code>065854</code></td><td>battery; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Air3 Pro</td><td><code>065C10</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco X3i</td><td><code>066810</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Air3i</td><td><code>067010</code></td><td>battery; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco X3</td><td><code>067410</code></td><td>battery; noise control: off, noise cancelling, transparency; 5 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Air3s</td><td><code>067810</code></td><td>battery; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Air4 Pro</td><td><code>067C10</code></td><td>battery; noise control: off, noise cancelling, transparency; 3 equalizer presets; game mode</td><td>Not tested</td></tr>
<tr><td>OPPO Enco Buds2 Pro</td><td><code>068010</code></td><td>battery; 3 equalizer presets; game mode</td><td><a href="../../data/oneplus/reports/OPPOEncoBuds2Pro_068010_0.18.1.txt">Tested</a> by a user report</td></tr>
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
<tr><td>realme Buds Air7</td><td><code>064812</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 8 more switches</td><td><a href="../../data/oneplus/reports/realmeBudsAir7_064812_0.30.0.txt">Tested</a> by a user report</td></tr>
<tr><td>realme Buds Air7 Pro</td><td><code>064C12</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 9 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Air8</td><td><code>066812</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 8 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Air8 Pro</td><td><code>066C12</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 9 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds Clip</td><td><code>065C12</code></td><td>battery; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; 3 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds T200x</td><td><code>065852</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; custom equalizer; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds T200</td><td><code>065452</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; 4 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds T200 Lite</td><td><code>065052</code></td><td>battery; 4 equalizer presets; game mode; touch controls; custom equalizer; 1 more switches</td><td><a href="../../data/oneplus/reports/realmeBudsT200Lite_065052_0.30.0.txt">Tested</a> by a user report</td></tr>
<tr><td>realme Buds T500 Pro</td><td><code>066452</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 8 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds T500 Pro HP Ed</td><td><code>067452</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 8 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds T110</td><td><code>062812</code></td><td>battery; 3 equalizer presets; game mode; touch controls</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds T02</td><td><code>065052</code></td><td>battery; 4 equalizer presets; game mode; touch controls; custom equalizer; 1 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds T01</td><td><code>064412</code></td><td>battery; 3 equalizer presets; game mode; touch controls</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds T300</td><td><code>062412</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; custom equalizer; 2 more switches</td><td><a href="../../data/oneplus/reports/realmeBudsT300_issue466.txt">Tested</a> by a user report</td></tr>
<tr><td>realme Buds T300 Pro</td><td><code>066452</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 8 more switches</td><td>Read from realme Link 5.8.811; not tested</td></tr>
<tr><td>realme Buds T310</td><td><code>063C12</code></td><td>battery; noise control: off, noise cancelling, transparency; 4 equalizer presets; game mode; touch controls; dynamic bass; custom equalizer; ear tip fit test; 5 more switches</td><td><a href="../../data/oneplus/reports/realmeBudsT310_063C12_0.30.0.txt">Tested</a> by a user report</td></tr>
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
<!-- oneplus-table:end -->
