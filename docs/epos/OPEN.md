# EPOS — open questions

Nothing about the bytes is left to guess from the app. What only a real headset can show:

## 1. Does the headset answer as the library expects?

- needs-report: whether replies carry the request's header, whether writes are acknowledged and whether an unsupported read gets no answer or an error; checked: the library decodes a reply by the request's module and command, `p104x2/f.java` waits 2000 ms per command and moves on, and no capture exists. A device report from any EPOS model (Device tab, Copy device report) after changing one setting in each tab settles it (registry `epos-device-check`).

## 2. Per-product differences

- needs-report: which settings each model really answers; checked: `A2/e.java` `b()` and `e()` and `A2/g.java` give each product's lists, which PairFree follows, and a row appears only when the headset answers. The same report shows it.

## 3. Not built

- blocked: button settings (`GetMMIActions`, `SetMMIActions`) are never shown by the app: its menu builder never adds the page and the page closes itself; checked: `S1/r.java`, `ButtonControlsFragment.onViewCreated`, `p002a2`.
- blocked: the app's voice prompt language downloads are the computer app's job; checked: `ToneAndVoicePromptFragment` and the `language_selection_failed` strings, which send the user to EPOS Connect for PC. PairFree sends only the choice of an installed language.
- blocked: firmware update, factory and production reset and the pairing list are never sent (hard rule).
