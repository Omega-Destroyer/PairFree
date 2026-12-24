# Walker's settings by screen

Command ids are those of `data/walkers/research/commands.json`. Labels are the app's own English words.

## Muffs (Razor, Razor version 2, Firemax BT, Recon BT, XCel)

| Setting | Read | Write | Values |
|---|---|---|---|
| Battery | muff:AA, muff:C7 | | percent |
| Ambient Volume | muff:AA | muff:BB | 0 to 10, or 0 to 14 when the muff answers muff:AF |
| Listening Mode | muff:AA | muff:BB | Universal, Clear Voice, HF Boost, Power Boost |
| Auto Off | muff:AA | muff:BB | Off, 2Hrs, 4Hrs, 6Hrs |

## Walkie-talkie muffs (Razor WT, Recon WT)

| Setting | Read | Write | Values |
|---|---|---|---|
| Battery | walkie:AA | | 0, 25, 50, 75, 100 percent |
| Active Preset | walkie:AA | walkie:BB | saved on the phone; Custom |
| Main Channel | walkie:AA | walkie:BB | 1 to 22 |
| Sub Channel | walkie:AA | walkie:BB | Off, 1 to 99 |
| Priority Channel | walkie:AA | walkie:BB | Off, 1 to 22 |
| Vox | walkie:AA | walkie:BB | Disable, Low, High |

## GAIA earbuds (Silencer BT, Silencer BT 2.0, Razor XV 3.0, ATACS, Raptor, Restrictor BT)

| Setting | Read | Write | Values |
|---|---|---|---|
| Battery | gaia:0302 | | percent |
| Ambient Volume | gaia:0287, gaia:0296 | gaia:0207, gaia:0216 | 0 to 14; 0 to 7 on the Silencer BT 2.0 |
| Ear Balance (Silencer BT and BT 2.0) | gaia:0287, gaia:0296 | gaia:0207, gaia:0216 | one value per ear |
| Listening Mode (no card on the Raptor) | gaia:02A0 | gaia:0220 | Universal, Clear Voice, HF Boost, Power Boost |
| Auto Off | gaia:0295 | gaia:0215 | Off, 2Hrs, 4Hrs, 6Hrs |

## Disrupter

| Setting | Read | Write | Values |
|---|---|---|---|
| Battery, both or one earbud | awdev:04, awdev:05 | | left, case, right |
| Ambient Volume and Ear Balance | awha:1D, awha:15 | awha:1D, awha:15 | 0 to 15 |
| Listening Focus | awha:05 | awha:05 | Front Focus, 360 Sound |
| Listening Mode | awha:05 | awha:05 | Universal, Clear Voice, HF Boost, Power Boost |
| Mode | awha:0B | awha:0B | Max Protection, Life Style |
| Noise Cancelling (Life Style) | awha:09 | awha:09 | On, Off |
| Equalizer | awdsp:09, awdsp:07, awdsp:08 | awdsp:09, awdsp:07, awdsp:08 | on or off, ten bands -12 to +12 dB, preamp -6 to +6 dB, presets Default, Rock, Dance |

## Suppressor

| Setting | Read | Write | Values |
|---|---|---|---|
| Battery | bt:03 | | left, case, right |
| Ambient Volume and Ear Balance | bt:06, bt:07, bt:09 | bt:06, bt:07, bt:09 | 0 to 14 |
| Listening Mode | bt:08 | bt:08 | Universal, Clear Voice, HF Boost, Power Boost |
| Auto Off | bt:02 | bt:02 | 2Hrs, 4Hrs (the app also lists Off and 6Hrs, which its one-byte write cannot hold) |
