# Soundcore (Anker) earbuds

PairFree is growing into one app for earbuds of several brands, with the same screens for
each. Soundcore support is in progress. PairFree lists every model below among your paired
earbuds and shows its battery, noise control, game mode, LDAC, two devices at once, touch
controls and touch tone, where the model has them, and the Sleep A20's sleep timer. It also sets
the equalizer, presets and custom curves, on every model with an EQ; the table says how far each
model's writes are confirmed. The Space A40 has been tried with PairFree by the project's owner,
the AeroClip and the Sleep A20 by users, the Sleep A20 with a recording of the Soundcore app; the
other settings come next.

On the models with Soundcore's newer parametric equalizer (the Liberty 5 Pro, AeroClip 2 and the like) each band's frequency and Q (width) can
also be changed on the earbuds (not on the Space 2 Pro, whose headphones ignore them: issue #276). A Liberty 5 Pro's owner reports it working; no tone test has confirmed it on a model other than the Space 2 Pro, where it does not work.

On the Space A40, Liberty Air 2 Pro, Liberty 2 Pro+, Liberty 2 Pro, Liberty 2, Liberty Air 2, Liberty 3 Pro, Liberty 4, Liberty 4 NC, Space One, Space Q45,
Space One Pro, Space 2, P40i and Sport X20 the Sound tab also runs Soundcore's HearID hearing test and puts the result on the
earbuds, with a switch for it and a way to delete it. It has not been tried on earbuds.

On the AeroFit 2 Pro, Liberty 5 Pro, Liberty 5 Pro Max, AeroClip 2, P42i, Liberty Buds 2, Q31i and Space 2 Pro the Sound tab also runs HearID 5, the sound test of seven
rounds in which you compare two sound profiles over your own music; it settles on a profile, keeps it on the earbuds, and a second test starts from the first. It has not been tried
on earbuds.

The charging cases of the Liberty 5 Pro, Liberty 5 Pro Max and Sleep Earbuds 4 Pro are reached over their own Bluetooth link: PairFree sets their clock, and
on the Sleep Earbuds 4 Pro's shows its notification and sleep switches and pauses its sound, and on the Liberty 5 Pro and Pro Max's offers "Find my case" (the case beeps). It has not been tried on a case. The Liberty 5 Pro and Pro Max also offer the touch sensitivity (low, medium, high) where the earbuds report it, and the tap and hold choice "ambient sound" (cycle the ambient modes).

The noise-control button's cycle (which of noise cancelling, transparency, normal and, on the Liberty 5 Pro pair, Liberty Buds 2 and P42i, adaptive it goes through; two at least, as in the Soundcore app) is on the Controls tab of the Liberty 5 Pro and Pro Max, the P42i, the P31i and R60i NC, the Liberty 4 and 4 NC and the Life Dot 3i, Note 3i, A3i and P3i, besides the models that had it. The P42i shows Adaptive as its own switch, noise cancelling as Manual or Transportation mode, touch tone, touch lock, the single tap prompt tone, spatial audio, the hearing protection limit and hearing health monitoring, and touch sensitivity on every firmware. None of this has been tried on earbuds.

The Sleep A20 (A6611), from the Soundcore app's own code, also shows its listening mode and the one it starts in, touch tone, the low battery, auto power-off and mode switch prompts, alarms (up to five: time, days and wake-up tune), the sounds it holds, and the reset of its touch controls (the app's Reset footer, which PairFree now offers on every model whose controls screen has it); none of it has been seen changing in a recording. The noise-control cycle of the A3930, A3931, A3935 and A3951 is read and written as the app does, with its own three-byte message. The Sleep A30 also has alarms (time, days, tune, volume and snooze), the switch to its sleep sounds once asleep and what it does then, and shows the sounds on the earbuds; the upload screen forgets what it sent to a slot the earbuds hold another sound in. The Sleep A30 (D1301) shows noise cancelling, the listening mode (Bluetooth or the audio held on the earbuds), the mode it starts in, its voice prompts and "calls ring in Bluetooth mode" besides its touch controls; these are single-byte writes from OpenSCQ30, not yet checked on real earbuds. Uploading your own sounds to the A30 (issue #23) is built from the Soundcore app's code and offered on the Device tab behind an opt-in and a confirmation, but **it has never been tried on a Sleep A30**: PairFree picks the sound's ID itself, which the Soundcore app takes from its server, and the earbuds may refuse it (`docs/soundcore/PROTOCOL.md` section 14). If you try it, please report what happened; a recording of the Soundcore app's own upload (Record from the official app; `docs/soundcore/SLEEP_A30_CAPTURE_GUIDE.md`) would settle the rest. The Life Q30, Life Q35, Life Tune, Life Tune Pro, Life Dot 2 NC, Life A2 NC and Liberty Air 2 Pro offer the noise cancelling scenes (transport, outdoor, indoor), the Life Dot 2 NC, Life A2 NC and Liberty Air 2 Pro also fully transparent or vocal mode, and the Liberty Air 2 Pro custom noise cancelling with its level, as the Soundcore app does (issue #219; read from the app, not yet tried on the headphones). The fit test is offered on the A3951 family (A3931, A3935, A3951), the P30i, the Liberty Buds 2 and the Liberty 5 Pro and Pro Max. Where the Soundcore app has them, PairFree also offers the voice prompt switches, the high volume limit, the paired devices (connect, disconnect, forget, pairing mode), the AeroClip 2's left and right balance, the Space 2 Pro's buttons, the Frames' settings, the VR P10's light and Find Earbuds. Most of these are read from the app and have not been tried on real earbuds.

Settings added from the Soundcore app's code on 2026-12-12 (none has been seen changing on earbuds): the Sleep A20 and A30 play and stop the sounds they hold and set their volume, and the A20 picks the sound it switches to once asleep; the A30's auto stop timer; alarms on the Sleep Earbuds 4 and 4 Pro (up to seven, one per sleep cycle); colourful lights on the V20i (switch, mode, brightness, time and colour); the P40i and P41i's immersive experience and personalised noise cancelling switch; wind noise detection on the Sport X10; Dolby Audio on the Space One Pro; auto play and pause on the Space One and Liberty 4 NC; spatial audio and press sensitivity on the Liberty 5; press sensitivity and 3D sound on the Liberty Buds; and the Motion+'s auto power-off duration. The R50i now opens its own service when the phone lists none (issue #189).

Soundcore support is built on [OpenSCQ30](https://github.com/Oppzippy/OpenSCQ30) by Kyle
Scheuing, the open-source Soundcore app, licensed GPL-3.0-or-later like PairFree. The model
list, each model's features, the packet format, where each model puts each setting in its
replies, and the EQ correction come from OpenSCQ30's source, and its tests supply the replies
the layouts are checked against. Recordings from a real Space A40 (`data/soundcore/reports/`)
confirmed them, and showed that its case reports its battery in percent. The parsers of the
Soundcore app's last readable version (2.9.9) confirmed 15 of the layouts and gave 8 models
OpenSCQ30 lacks.
The Soundcore app 5.0.35 (read outside the repo: its business code is packed, and the project's owner restored it) gave the layouts of
about forty more models, among them the Liberty Buds 2, the Liberty 5 Pro and Pro Max, the AeroClip 2 and 2 Pro, the P42i, the Space 2 and Space 2 Pro
(Soundcore's newest models answer in tag, length and value records, which PairFree now reads) and the C40i, V40i, A30i, K20i and the AeroFit
family. Each is the twin of a model PairFree already reads, or has its own layout from the app's parser; none has been tried on real earbuds, and
their notes in the table say what each offers. The battery of a model whose scale only a report can give is not shown. The Life NC speaks an older
protocol (one request returns its state) and shows its battery, vibration and volume limit. The Liberty 4 Pro's settings are from pull request 42 by Onlineraider, corrected against the app.
`docs/soundcore/PROTOCOL.md` describes the protocol (section 14 for the 5.0.35 models).

## All models

<!-- soundcore-table:start (generated by tools/gen_soundcore_table.py; do not edit) -->
83 models. What each model has, and where each setting sits in its replies, comes from <a href="https://github.com/Oppzippy/OpenSCQ30">OpenSCQ30</a> (commit <code>bc77a29</code>, 2026-09-26), the open-source Soundcore app by Kyle Scheuing, checked against the Soundcore app's own code (version 2.9.9, 3.3.0, the last one that can be read) where it has the model, plus what PairFree confirmed on the earbuds.

<b>Tested</b> (11): tried on the earbuds with PairFree. <b>Checked</b> (39): PairFree reads every reply from the model that OpenSCQ30's tests hold, most of them from its users' bug reports, or reads the reply as the Soundcore app's own code does. <b>Not tested</b>: read from OpenSCQ30's code alone. <b>Report only</b>: the Soundcore app lists it, but nothing gives its layout yet; PairFree finds it and offers a device report, and shows no settings. A device report from any of these helps (<a href="../../README.md#help-add-your-model">Help add your model</a>).

✅ the model has it. — it does not, as far as OpenSCQ30 knows. PairFree shows battery, noise control, two devices, LDAC, game mode, touch controls and touch tone on every model that has them, and the equalizer: its column says Tested (recorded from the Soundcore app on the owner's earbuds), Recorded (recorded from the Soundcore app on a user's earbuds), Checked (OpenSCQ30's tests hold the exact packet) or Not tested (OpenSCQ30's code alone). Touch controls say the same of their writes. The other columns are not in PairFree yet.

<table>
<tr><th>Model</th><th>Number</th><th>Status</th><th>Battery</th><th>Noise control</th><th>Equalizer</th><th>HearID</th><th>Touch controls</th><th>Two devices</th><th>LDAC</th><th>Game mode</th><th>3D / spatial</th><th>Wear detection</th><th>Touch tone</th><th>Auto power-off</th></tr>
<tr><td>Anker AeroClip 2</td><td>D1105</td><td>Not tested</td><td>Each earbud, case</td><td>—</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
<tr><td>Anker Sleep Earbuds 4</td><td>D1303</td><td>Not tested</td><td>Each earbud, case</td><td>—</td><td>—</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>—</td></tr>
<tr><td>Anker Sleep Earbuds 4 Pro</td><td>D1302</td><td>Not tested</td><td>Each earbud, case</td><td>—</td><td>—</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>—</td></tr>
<tr><td>Anker soundcore Q31i, soundcore Q31i</td><td>D1404</td><td>Not tested</td><td>One</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
<tr><td>Anker Space 2 Pro</td><td>D1406</td><td>Not tested</td><td>One</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
<tr><td>Anker Space 2 Pro Max</td><td>D1407</td><td>Not tested</td><td>One</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
<tr><td>Liberty Buds</td><td>D1200</td><td>Not tested</td><td>Each earbud, case</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>✅</td></tr>
<tr><td>Liberty Buds 2</td><td>D1206</td><td>Not tested</td><td>Each earbud, case</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>—</td></tr>
<tr><td>A20i, soundcore A25i</td><td>A3948</td><td>Checked</td><td>Each earbud</td><td>—</td><td>✅ Not tested</td><td>—</td><td>✅ Checked</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>—</td></tr>
<tr><td>soundcore A30i</td><td>A3958</td><td>Not tested</td><td>Each earbud</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>✅</td></tr>
<tr><td>AeroClip</td><td><a href="../../data/soundcore/reports/A3388_02.49.txt">A3388</a></td><td>Tested</td><td>Each earbud, case</td><td>—</td><td>✅ Checked</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>—</td></tr>
<tr><td>soundcore AeroClip 2 Pro</td><td>D1102</td><td>Not tested</td><td>Each earbud, case</td><td>—</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>—</td></tr>
<tr><td>soundcore AeroFit</td><td>A3872</td><td>Not tested</td><td>Each earbud, case</td><td>—</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>✅</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>✅</td></tr>
<tr><td>soundcore AeroFit 2, AeroFit 2 AI Assistant</td><td>A3874</td><td>Not tested</td><td>Each earbud, case</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>—</td></tr>
<tr><td>soundcore AeroFit 2 Pro</td><td>A3875</td><td>Not tested</td><td>Each earbud, case</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
<tr><td>soundcore AeroFit Pro</td><td>A3871</td><td>Not tested</td><td>Each earbud, case</td><td>—</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>✅</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>✅</td></tr>
<tr><td>C30i</td><td>A3330</td><td>Checked</td><td>Each earbud, case</td><td>—</td><td>✅ Not tested</td><td>—</td><td>✅ Checked</td><td>✅</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>—</td></tr>
<tr><td>soundcore C40i</td><td>A3331</td><td>Not tested</td><td>Each earbud, case</td><td>—</td><td>✅ Not tested</td><td>—</td><td>✅ Checked</td><td>✅</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>—</td></tr>
<tr><td>C50i</td><td>D1101</td><td>Checked</td><td>Each earbud</td><td>—</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>✅</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td></tr>
<tr><td>Frames</td><td>A3600</td><td>Not tested</td><td>One</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
<tr><td>soundcore H30i</td><td><a href="../../data/soundcore/reports/A3012_01.24_recording.txt">A3012</a></td><td>Tested</td><td>One</td><td>—</td><td>✅ Recorded</td><td>—</td><td>—</td><td>✅</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
<tr><td>soundcore K20i</td><td>A3994</td><td>Not tested</td><td>Each earbud</td><td>—</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>✅</td><td>—</td><td>—</td><td>✅</td><td>✅</td></tr>
<tr><td>Liberty 2</td><td>A3913</td><td>Checked</td><td>Each earbud</td><td>—</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
<tr><td>Liberty 2 Pro</td><td>A3909</td><td>Checked</td><td>Each earbud</td><td>—</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
<tr><td>Liberty 2 Pro+</td><td>A3930</td><td>Checked</td><td>Each earbud</td><td>✅</td><td>✅ Not tested</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
<tr><td>Liberty 3 Pro</td><td>A3952</td><td>Checked</td><td>Each earbud, case</td><td>✅</td><td>✅ Not tested</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅</td><td>—</td><td>—</td><td>✅</td><td>✅</td><td>✅</td></tr>
<tr><td>Liberty 4</td><td>A3953</td><td>Checked</td><td>Each earbud, case</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>—</td><td>✅</td></tr>
<tr><td>Liberty 4 NC</td><td><a href="../../data/soundcore/reports/A3947_04.88.txt">A3947</a></td><td>Tested</td><td>Each earbud, case</td><td>✅</td><td>✅ Checked</td><td>—</td><td>✅ Not tested</td><td>—</td><td>✅</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>✅</td></tr>
<tr><td>Liberty 4 Pro</td><td>A3954</td><td>Checked</td><td>Each earbud, case</td><td>✅</td><td>✅ Checked</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>—</td><td>✅</td></tr>
<tr><td>Liberty 5</td><td>A3957</td><td>Checked</td><td>Each earbud, case</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>✅</td></tr>
<tr><td>soundcore Liberty 5 Pro</td><td>D1203</td><td>Not tested</td><td>Each earbud, case</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>—</td></tr>
<tr><td>soundcore Liberty 5 Pro Max</td><td>D1204</td><td>Not tested</td><td>Each earbud, case</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>—</td></tr>
<tr><td>Liberty Air 2 Pro</td><td>A3951</td><td>Checked</td><td>Each earbud</td><td>✅</td><td>✅ Not tested</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅</td><td>—</td><td>—</td><td>✅</td><td>✅</td><td>—</td></tr>
<tr><td>Liberty Air2, Liberty Air 2</td><td>A3910</td><td>Checked</td><td>Each earbud</td><td>—</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
<tr><td>Life 2 Neo, Q10i</td><td>A3033</td><td>Checked</td><td>One</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>—</td><td>—</td></tr>
<tr><td>Life A1, A1</td><td>A3927</td><td>Checked</td><td>Each earbud</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
<tr><td>Life A2 NC, Life A2 NC+</td><td>A3935</td><td>Checked</td><td>Each earbud</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>✅</td></tr>
<tr><td>Life A3i, A3i</td><td>A3992</td><td>Checked</td><td>Each earbud, case</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>—</td></tr>
<tr><td>Life Dot 2 NC, Life Dot 2 XR</td><td>A3931</td><td>Checked</td><td>Each earbud</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>✅</td></tr>
<tr><td>Life Dot 2S, Liberty Neo 2</td><td>A3926</td><td>Checked</td><td>Each earbud</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>✅ Checked</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
<tr><td>Life Dot 3i, Dot 3i</td><td>A3982</td><td>Checked</td><td>Each earbud, case</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>—</td></tr>
<tr><td>Life NC</td><td>A3201</td><td>Not tested</td><td>One</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
<tr><td>Life Note 3</td><td>A3933</td><td>Checked</td><td>Each earbud, case</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>—</td></tr>
<tr><td>Life Note 3i, Note 3i</td><td><a href="../../data/soundcore/reports/A3983_30.17.txt">A3983</a></td><td>Tested</td><td>Each earbud, case</td><td>✅</td><td>✅ Tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>—</td></tr>
<tr><td>Life Note 3S</td><td>A3945</td><td>Checked</td><td>Each earbud, case</td><td>—</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>—</td></tr>
<tr><td>soundcore Life Note C</td><td>A3943</td><td>Not tested</td><td>Each earbud</td><td>—</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>—</td></tr>
<tr><td>Life P2 Mini, soundcore P2 Mini</td><td>A3944</td><td>Not tested</td><td>Each earbud</td><td>—</td><td>✅ Checked</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>—</td></tr>
<tr><td>Life P3, P3</td><td>A3939</td><td>Checked</td><td>Each earbud, case</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>—</td></tr>
<tr><td>Life P3i, P3i</td><td>A3993</td><td>Checked</td><td>Each earbud, case</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>—</td></tr>
<tr><td>soundcore Life Q20, soundcore Q20</td><td>A3025</td><td>Checked</td><td>One</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td></tr>
<tr><td>Life Q20+, soundcore Life Q20+ SE</td><td>A3045</td><td>Not tested</td><td>One</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td></tr>
<tr><td>Life Q35, Q35</td><td>A3027</td><td>Checked</td><td>One</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>—</td><td>—</td></tr>
<tr><td>Life Tune, Tune, Life Tune XR</td><td><a href="../../data/soundcore/reports/A3029_03.50.txt">A3029</a></td><td>Tested</td><td>One</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td></tr>
<tr><td>Life Tune Pro</td><td>A3030</td><td>Checked</td><td>One</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>—</td><td>—</td></tr>
<tr><td>Motion+</td><td><a href="../../data/soundcore/reports/A3116_37.38.txt">A3116</a></td><td>Tested</td><td>One</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td></tr>
<tr><td>P20i, P25i, R50i</td><td>A3949</td><td>Checked</td><td>Each earbud</td><td>—</td><td>✅ Checked</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>✅</td><td>—</td><td>—</td><td>✅</td><td>—</td></tr>
<tr><td>P30i, R50i NC</td><td><a href="../../data/soundcore/reports/A3959_01.65.txt">A3959</a></td><td>Tested</td><td>Each earbud</td><td>✅</td><td>✅ Checked</td><td>—</td><td>✅ Checked</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>✅</td></tr>
<tr><td>P31i</td><td>D1202</td><td>Not tested</td><td>Each earbud, case</td><td>✅</td><td>✅ Checked</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>—</td><td>✅</td><td>✅</td></tr>
<tr><td>P40i</td><td>A3955</td><td>Checked</td><td>Each earbud, case</td><td>✅</td><td>✅ Checked</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>—</td><td>—</td><td>✅</td><td>—</td><td>✅</td><td>✅</td></tr>
<tr><td>soundcore P41i</td><td>A3937</td><td>Not tested</td><td>Each earbud, case</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>—</td><td>—</td><td>✅</td><td>—</td><td>✅</td><td>✅</td></tr>
<tr><td>soundcore P42i</td><td><a href="../../data/soundcore/reports/D1205_05.72.txt">D1205</a></td><td>Tested</td><td>Each earbud, case</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>—</td></tr>
<tr><td>Q11i</td><td>A3005</td><td>Checked</td><td>One</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>✅</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td></tr>
<tr><td>Q20I</td><td><a href="../../data/soundcore/reports/A3004_05.08.txt">A3004</a></td><td>Tested</td><td>One</td><td>✅</td><td>✅ Recorded</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
<tr><td>soundcore Q20i Plus</td><td>A3004C</td><td>Not tested</td><td>One</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
<tr><td>soundcore Q21i NC</td><td>A300B</td><td>Not tested</td><td>One</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
<tr><td>Q30, Life Q30</td><td>A3028</td><td>Checked</td><td>One</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td></tr>
<tr><td>soundcore R50i VI</td><td>A3969</td><td>Not tested</td><td>Each earbud</td><td>—</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>✅</td><td>—</td><td>—</td><td>✅</td><td>—</td></tr>
<tr><td>R60i NC</td><td>D1202C</td><td>Checked</td><td>Each earbud, case</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>—</td><td>✅</td><td>✅</td></tr>
<tr><td>Sleep A10</td><td>A6610</td><td>Checked</td><td>Each earbud</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
<tr><td>Sleep A20</td><td><a href="../../data/soundcore/reports/A6611_03.22.txt">A6611</a></td><td>Tested</td><td>Each earbud, case</td><td>—</td><td>✅ Recorded</td><td>—</td><td>✅ Recorded</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>—</td></tr>
<tr><td>Sleep A30, Sleep A30 Special</td><td>D1301</td><td>Checked</td><td>Each earbud</td><td>✅</td><td>—</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
<tr><td>Space A40</td><td><a href="../../data/soundcore/reports/A3936_06.43.txt">A3936</a></td><td>Tested</td><td>Each earbud, case</td><td>✅</td><td>✅ Tested</td><td>✅</td><td>✅ Tested</td><td>✅</td><td>✅</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>✅</td></tr>
<tr><td>Space One, soundcore CS 30Q</td><td>A3035</td><td>Checked</td><td>One</td><td>✅</td><td>✅ Checked</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>✅</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td></tr>
<tr><td>Space One Pro</td><td>A3062</td><td>Checked</td><td>One</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>✅</td><td>—</td><td>✅</td><td>—</td><td>—</td><td>✅</td></tr>
<tr><td>Space Q45</td><td>A3040</td><td>Checked</td><td>One</td><td>✅</td><td>✅ Checked</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>✅</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td></tr>
<tr><td>Sport X10</td><td>A3961</td><td>Not tested</td><td>Each earbud, case</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>✅</td><td>—</td><td>✅</td><td>✅</td><td>—</td></tr>
<tr><td>Sport X20</td><td>A3968</td><td>Checked</td><td>Each earbud, case</td><td>✅</td><td>✅ Not tested</td><td>✅</td><td>✅ Not tested</td><td>✅</td><td>—</td><td>—</td><td>✅</td><td>—</td><td>✅</td><td>✅</td></tr>
<tr><td>V20i</td><td>A3876</td><td>Checked</td><td>Each earbud</td><td>—</td><td>✅ Checked</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>—</td><td>✅</td><td>—</td><td>—</td><td>—</td><td>✅</td></tr>
<tr><td>soundcore V30i</td><td>A3873</td><td>Not tested</td><td>Each earbud, case</td><td>—</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>✅</td></tr>
<tr><td>soundcore V40i</td><td>A3878</td><td>Not tested</td><td>Each earbud</td><td>—</td><td>✅ Not tested</td><td>—</td><td>✅ Not tested</td><td>✅</td><td>—</td><td>✅</td><td>—</td><td>—</td><td>—</td><td>✅</td></tr>
<tr><td>Vortex</td><td>A3031</td><td>Not tested</td><td>Each earbud</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td><td>✅</td></tr>
<tr><td>VR P10</td><td>A3850</td><td>Checked</td><td>Each earbud</td><td>—</td><td>✅ Not tested</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
<tr><td>Space 2</td><td>D1402</td><td>Not tested</td><td>One</td><td>✅</td><td>✅ Not tested</td><td>—</td><td>—</td><td>✅</td><td>✅</td><td>—</td><td>—</td><td>—</td><td>—</td><td>✅</td></tr>
</table>
<!-- soundcore-table:end -->
