# Bose

PairFree is growing into one app for earbuds of several brands, with the same screens for
each. The QC Ultra Headphones (2nd Gen) were tested with PairFree over USB-C on Windows.
Device reports from people who own Bose devices help confirm Bluetooth and other model support.

### QuietComfort Earbuds (2024)

Use this entry for the earbuds managed by the separate **Bose QC Earbuds** app.
Close that app before connecting. Open PairFree once to learn the controls, then
add the PairFree widget. A single button cycles Quiet → Aware → Off. At 3×1 the
widget shows separate buttons for the three modes. At 4×1 or 2×2 it shows both.
The earbuds report the left and right battery levels separately.

**Sound** offers Flat, Bass Boost, Bass Reducer, Treble Boost, Treble
Reducer and your custom curve, with a slider for each of the custom curve's
bands. You can also change spatial audio (Off, Motion or Still; both earbuds
in your ears), sidetone and its volume for calls, and switch low latency on
for the current session. **Device** has two devices at once. The custom curve,
spatial audio and two devices at once have not been tried on real earbuds yet:
a report from you would help.

The Bose QC Earbuds app also covers a QC Earbuds II and an NC 700 that run its
firmware. PairFree treats them the same way (no spatial audio on the NC 700);
neither has been tried.

**Device** also has the voice prompt language (those the earbuds already hold)
and, on the 2024 earbuds and the QC Earbuds II, a switch that keeps low latency
on. The same two models have a spatial audio calibration under **Sound**. The QC
Earbuds II also gets event sounds only, the battery level at power on, and
Auracast. None of these have been tried on real earbuds.

**Controls** shows each earbud's tap, double tap, triple tap and press and
hold. Choosing an action saves a user assignment. To change it back, choose
the original action. PairFree keeps a paired call or app action in place.

### Other Bose models

PairFree lists Bose headphones and earbuds among your paired devices when the phone shows one
of Bose's services for them, or when "Bose" is in the name. Each one reports its product when
PairFree connects and answers only for the settings it has, so a Bose model missing from the
table works the same way.

## Over USB-C

On Windows only, the QC Ultra Headphones (2nd Gen) can be controlled over a USB-C **data**
cable, with Bluetooth off and without pairing them. Turn the headphones on, connect the cable,
and choose the **(USB)** entry in PairFree's sidebar. PairFree finds the headphones through
Windows' built-in HID driver (USB `05a7:4082`), not through Bluetooth; a charge-only cable does
not show the entry. The settings are the same BMAP ones as over Bluetooth. On Android and
Linux, control is over Bluetooth only for now.

What it shows, where the model has it:
- **Home:** the battery (each earbud and the case, or one for headphones), the listening mode
  (Quiet, Aware and the modes you set up in Bose's app), the noise cancelling level, and on the
  QC35 noise cancelling off, low, high or wind. The QC Ultra Headphones (2nd Gen) also
  have switches for noise cancellation and Wind Block.
- **Sound:** the tone control: bass, mid and treble, from -10 to +10; and immersive audio (off,
  still or motion).
- **Controls:** what the shortcut or action button does, from the actions the model lists. One
  set to Spotify Tap or Alexa in Bose's app shows it and keeps it.
- **Device:** the auto-off timer, two devices at once, pause when taken off, answering calls
  automatically, voice prompts, and how much of your own voice you hear during calls. Added in 0.12.0 from
  Bose's app, where the model has them (none tried on real headphones): conversation mode, auto aware, head
  gestures, flip to off, motion auto-off, disabling the touch surface, auto volume, keeping the noise cancelling
  level, alerts, on-head detection, LE Audio, the volume control way, the Teams button, the headphones' own volume,
  the audio delay, the mode they start in and whether they keep the last mode, finding them with a chirp, and on the
  QC Earbuds II and QC Ultra Earbuds the ear tip fit test. Added in 0.18.0 (issue #71, not tried on real headphones): the devices the
  headphones have paired, to connect, disconnect or forget one, and a button that lets another device pair.

Added after 0.24.1 from Bose's mode screens (not tried on real headphones): on a model with user modes, adding a mode (one of Bose's ten names in an empty place), giving a mode you made another name, clearing a mode you made (asked to confirm), and each mode's automatic noise cancelling, immersive audio and noise cancellation switches where the headphones list them. Quiet and Aware cannot be changed.

Not yet: hearing assistance (a fitted
hearing-aid block), and anything
Bose's app does through Bose's cloud. PairFree never contacts Bose's servers, so whatever needs
Bose's sign-in stays out of reach: a model that refuses a change keeps its setting, and PairFree
shows what it holds.

Bose support is written from Bose's own app (Bose 13.3.4), read for its messages, and from
[bosectl](https://github.com/aaronsb/bosectl) by aaronsb (MIT), which controls Bose headphones
from a computer and has been tried on the models marked below. None of Bose's code is in
PairFree. `docs/bose/PROTOCOL.md` describes the protocol.

## Help wanted

A device report from any Bose model helps:
1. Connect the headphones or earbuds in PairFree.
2. Tap **Copy device report** on the Device tab.
3. Paste it into a new issue.

It lists the product and firmware and the last answer to each read PairFree sends, with no
serial number, address or name. Say which settings worked and which the device refused. A
recording of Bose's app does not help yet: PairFree cannot pick Bose's messages out of a
Bluetooth log, which has nothing to mark where one starts.

## All models

<!-- bose-table:start (generated by tools/gen_bose_table.py; do not edit) -->
22 models, by the names and product ids Bose's own app gives them. Each device reports its available settings when PairFree connects. The 2024 QuietComfort Earbuds use a separate Bluetooth protocol and are identified by their services and model name.

<b>Tested</b> (3): tried with PairFree. <b>bosectl</b> (6): <a href="https://github.com/aaronsb/bosectl">bosectl</a> (commit <code>70570b2</code>) was tried on it, with the messages PairFree sends; its notes do not say which QC35 it was, so both are marked. <b>Not tested</b>: from Bose's app alone. A device report from any model helps (<a href="../../README.md#help-add-your-model">Help add your model</a>).

<table>
<tr><th>Model</th><th>Product</th><th>Type</th><th>Status</th></tr>
<tr><td>QuietComfort 35</td><td><code>400C</code></td><td>Headphones</td><td>bosectl</td></tr>
<tr><td>QuietComfort 35 Series 2</td><td><code>4020</code></td><td>Headphones</td><td>bosectl</td></tr>
<tr><td>NC 700 Headphones</td><td><code>4024</code></td><td>Headphones</td><td>Not tested</td></tr>
<tr><td>QC 45</td><td><code>4039</code></td><td>Headphones</td><td>bosectl</td></tr>
<tr><td><a href="../../data/bose/reports/4075_1.0.6.txt">QuietComfort Headphones</a></td><td><code>4075</code></td><td>Headphones</td><td>Tested</td></tr>
<tr><td>QC Ultra Headphones</td><td><code>4066</code></td><td>Headphones</td><td>Not tested</td></tr>
<tr><td><a href="../../data/bose/reports/4082_10.12.14_usb.txt">QC Ultra 2 HP</a></td><td><code>4082</code></td><td>Headphones</td><td>Tested</td></tr>
<tr><td>QC 2 HP</td><td><code>4083</code></td><td>Headphones</td><td>Not tested</td></tr>
<tr><td>SoundSport Free</td><td><code>4018</code></td><td>Earbuds</td><td>Not tested</td></tr>
<tr><td>Sport Earbuds</td><td><code>402D</code></td><td>Earbuds</td><td>Not tested</td></tr>
<tr><td>QuietComfort Earbuds</td><td><code>402F</code></td><td>Earbuds</td><td>bosectl</td></tr>
<tr><td>Sport Open Earbuds</td><td><code>403A</code></td><td>Earbuds</td><td>Not tested</td></tr>
<tr><td>QC Earbuds II</td><td><code>4064</code></td><td>Earbuds</td><td>Not tested</td></tr>
<tr><td>Ultra Open Earbuds</td><td><code>4068</code></td><td>Earbuds</td><td>bosectl</td></tr>
<tr><td>QC Ultra Earbuds</td><td><code>4072</code></td><td>Earbuds</td><td>Not tested</td></tr>
<tr><td>QC Ultra 2 Earbuds</td><td><code>4062</code></td><td>Earbuds</td><td>bosectl</td></tr>
<tr><td>Ultra Open 2 Earbuds</td><td><code>4089</code></td><td>Earbuds</td><td>Not tested</td></tr>
<tr><td>Sport Open Earbuds</td><td><code>4097</code></td><td>Earbuds</td><td>Not tested</td></tr>
<tr><td><a href="../../data/bose/reports/0023_1.3.3.txt">QuietComfort Earbuds (2024)</a></td><td><code>0023</code></td><td>Earbuds</td><td>Tested</td></tr>
<tr><td>SoundSport</td><td><code>4012</code></td><td>Neckband</td><td>Not tested</td></tr>
<tr><td>SoundSport Pulse</td><td><code>4013</code></td><td>Neckband</td><td>Not tested</td></tr>
<tr><td>QuietControl 30</td><td><code>4014</code></td><td>Neckband</td><td>Not tested</td></tr>
</table>
<!-- bose-table:end -->
