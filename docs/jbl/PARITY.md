# JBL feature parity with JBL Headphones 5.37.10

Read on 2026-12-12 from `data/jbl/devices.json`, `data/jbl/commands.json`,
`data/jbl/rows.json`, `data/completeness.json`, `docs/jbl/PROTOCOL.md`,
`docs/devices/jbl.md` and the device reports in `data/jbl/reports/`.

## Verdict

PairFree covers most of what JBL's app lets a user change, model by model: the catalogue is
complete (112 models, including the four JBL's app does not control), and the settings pages
follow JBL's own dashboard cards. The weak points are not missing screens but evidence and a
few transport steps: only four models have been tried with PairFree, and the protocol 4 and
Airoha families have almost no recorded frames. A model can therefore look complete in the
table and still fail on the wire.

- 112 models: 90 Bluetooth LE, 22 classic serial; 43 `direct`, 35 protocol 4, 19 Airoha and
  15 `feature` models.
- 41 setting keys and 124 row titles in `data/jbl/rows.json`.
- 19 JBL registry items `built`, 2 `blocked`, 2 `needs-report`, 3 `not-applicable`
  (`data/completeness.json`).
- 4 models tested with PairFree (Tune Buds, Endurance Peak 4, Live Buds 3, Tour Pro 3), 2 more
  through JblTray or FajkPes, 106 not tested (`docs/devices/jbl.md`).
- 1,156 unit tests pass in this branch (`protocol` 1,100, `core` 20, `app` 36); none of them
  substitutes for a report from the earbuds.

## Feature matrix

| Area | JBL Headphones 5.37.10 | PairFree | Parity |
|------|------------------------|----------|--------|
| Discovery and transport | LE on the paired address, LE scan, classic serial, LE Audio; Airoha LE Audio asks the role and moves to the leader | LE on the paired address, scan, remembered scanned address, classic serial, LE Audio on an LE-only pairing | Broad; Airoha leader role is missing |
| Device info | Product id, firmware, battery per earbud and case, model name | Same | Built |
| Noise control | ANC, Ambient Aware, TalkThru; eight-step ANC and Ambient levels; adaptive ANC and auto compensation on the models with those cards | Same on the Harman, protocol 4 and Airoha models; levels and leakage/ear-canal compensation built; adaptive ANC and auto compensation built for the Live Buds 3 and Tour Pro 3 | Broad; other Airoha adaptive cards unverified |
| Fit and hearing | Noise check, seal check, ear tips, ear canal test, PersoniFi hearing test and switch | Noise check, seal check and ear tips built; PersoniFi test, curve and switch built; PairFree has its own fit flow rather than JBL's wizard pages; ear canal test not built | Partial by decision |
| Sound | 10-band EQ, JBL presets and a custom curve, band frequency/Q, Smart Audio & Video, 3D spatial sound, balance, SafeSound, Hi-Res, low-volume EQ, PSAP, sound effect, audio limiter, speak to chat, voice prompts, VoiceAware | Same, with per-model presets and the firmware-specific EQ writes | Built |
| Controls | Touch panel, function button, newer per-gesture page, touch sensitivity, Quantum dials, Avnera smart button | Same; JBL's app itself refuses the Quantum 910 dial writes, and PairFree leaves them alone | Built |
| Smart case | Screen and pages, brightness, notifications, screen saver, language, quick wake-up, version, clock, find my case, unlock indicator | Same; built-in screen savers, removal of a custom picture, find my case and unlock indicator | Broad; custom picture upload blocked |
| Updates | Firmware and case firmware updates | Never sent | Deliberately not built |
| Account and cloud | Account-linked Alexa/Google, analytics, voice prompt language packs from JBL's servers | None | Deliberately not built |
| Diagnostics | No user-facing connection report | Device report with the last answer to each read, link lines, pairing status and the features asked for | PairFree advantage |

## What is built, by model family

- **Direct Harman models** (43): battery, firmware, noise modes and levels, auto power-off,
  auto play/pause, the other settings, touch panel/function button, EQ, PSAP, smart case and
  clock, fit checks and ear tips where the dashboard has them, PersoniFi, LE Audio switch and
  Auracast where the model supports them.
- **Protocol 4 models** (35): the same pages through features, plus the security modes, the
  newer gesture page, the smart case pages, the clock and the fit checks. The Endurance Peak 4
  is the only one with a recorded feature read (`data/jbl/reports/2151_*.txt`).
- **Airoha models** (19): RACE commands for battery, firmware, noise, levels, adaptive ANC and
  auto compensation on the Live Buds 3 and Tour Pro 3, PSAP, smart case, clock, fit checks,
  PersoniFi, LE Audio switch, EQ, touch controls and Find My Buds.
- **Feature-family models** (15): the older Bes models, with the settings their control classes
  expose and rows that appear only when the earbuds answer.
- **Avnera models** (6): Everest Elite 100, 150NC, 300, 700, 750NC and Reflect Aware over
  LightX; battery, noise cancelling, ambient level, EQ presets and bands, auto power-off, voice
  prompts and the smart button.

## Deliberate exclusions

These are not accidental gaps; each has a reason in the repository.

- **Firmware updates**: PairFree never sends firmware or flash traffic
  (`docs/jbl/PROTOCOL.md` section 8; `docs/ADDING_A_VENDOR.md`).
- **Custom smart-case picture**: JBL's app builds `image_ota.bin` and sends it through the
  case's firmware updater; PairFree only removes an existing custom picture
  (`jbl-case-custom-screen-saver-upload`, blocked).
- **Ear canal test**: it rewrites the earbuds' ANC filter coefficients from JBL's per-model
  tuning tables, which the owner decided not to carry (`jbl-airoha-ear-canal-test`, blocked).
- **Voice prompt language**: the language pack is a firmware-class transfer downloaded from
  JBL's servers.
- **Analytics and account-linked voice assistants**: PairFree sends no analytics and does not
  contact JBL's servers.
- **Counterfeit check**: JBL's app runs an RSA challenge whose key is in a native library; it
  only shows a popup and is not part of control, so PairFree leaves it out.
- **PersoniFi wizard pages**: PairFree has its own noise check, seal check and fit flow; the
  traffic behind JBL's pages is built, but the page sequence is not replicated.

## Reliability gaps that make it feel "average"

1. **Endurance Peak 4 opening read.** The opening read grew from 24 to about 32 features. A
   report settled at MTU 23 while the 26-byte core read went out as one write, and the earbuds
   answered only its last feature (`p4.0018`). Security mode 2 also expects PairingStatus
   (feature 46) = 1 before it takes commands; PairFree used to send everything immediately.
   This branch asks PairingStatus first, reads the features in pages of at most ten, splits
   every protocol 4 packet to the link MTU less 15 bytes, scans first for the Peak 4 and keeps
   the scanned LE address. It needs a new report from the user to confirm.
2. **Airoha LE Audio role.** JBL's app asks the role (`0CC4`) and moves to the leader earbud;
   PairFree opens the LE service on the paired device and does not ask. On a pair where the
   non-leader answers, this can look like a silent channel.
3. **Security mode 3.** JBL's app waits up to 1 s for the earbuds to echo the host-name CRC;
   PairFree writes it and carries on. This is less likely to break reads than mode 2, but it is
   not the same behaviour.
4. **Random LE addresses.** The remembered address is kept 10 minutes when it is random and 30
   days when it is public. A resolvable private address that rotates sooner forces another
   scan; this is expected, not a bug.
5. **No hardware evidence for most models.** 106 of 112 models are untested, and protocol 4
   and Airoha commands are read from JBL's app rather than recorded from the earbuds. A device
   report is the only way to turn a table row into a verified feature.

## Open items in the registry

- `jbl-peak4-no-answer-over-le` (`needs-report`): the branch above is the fix to try; a report
  from the Peak 4 settles it.
- `jbl-tour-pro-3-screens` (`needs-report`): a Tour Pro 3 once showed only Speak to chat; the
  chip-name read was made repeatable, but the cause is not confirmed.
- `jbl-tune-670nc-770nc-serial-route` (`built` but with a correction in its note): the product
  list mapping between the `u3.airoha` and `u3.lea` control classes was not found; the four
  product ids (20B5 to 20B8) should not be switched to serial until it is read.
- `jbl-airoha-adaptive-anc`: adaptive ANC and auto compensation are built for the Live Buds 3
  and Tour Pro 3; the other Airoha models with the card still need a report.
- `jbl-case-custom-screen-saver-upload` and `jbl-airoha-ear-canal-test`: blocked by the
  project's firmware and vendor-tuning rules.

## Recommendation

Treat feature parity as high for the settings JBL's app exposes, and treat verification as the
main risk. The next useful steps are, in order: a Peak 4 report with the new page/MTU/pairing
logic, the Airoha `0CC4` role hand-over, the mode 3 echo wait, and a report from a Tune 670NC or
770NC to settle their route. Firmware, custom case pictures and the ear canal test should stay
out unless the owner changes those standing decisions.
