# Open points in the MOONDROP research

The APK establishes what the vendor client serializes, parses and displays. The connected hardware supplies its advertised services, feature directory and firmware-specific responses. [PROTOCOL.md](PROTOCOL.md) and [settings.md](settings.md) record the APK findings.

## Continue from the APK

- **Touch and ANC labels by product**. The Android bridge establishes the field order and byte layout for Touch V2, V3, V4 and single-button actions. The Flutter selectors still need tracing to associate action IDs with their display labels and determine which slots each screen enables. Trace the separate ANC V3 mode and strength selectors from the Flutter settings route to `ie`. The V3 command IDs, cycle choices and encoded ranges are documented.
- **Other panel details**. The Android codec, wear sensor, spatial audio, head tracking, timeout, find, dual-mic ENC and automatic-sleep operations are in [commands.json](../../data/moondrop/research/commands.json). Still trace the prompt language/index tables, head-tracking UI states, timeout display units and any overrides on the matching product screens.
- **Local model references**. Follow Pill 2 and Flash from the Flutter branches at `0x8314e8` and `0x8c5db8` into the connection and controls screens. Trace BOLERO at `0x992328` and MOONDROP X at `0xb361fc` and `0xb37fa4` to identify what those names select. The public BT/USB catalogue provided no established match for these four names. Nicole Reeyn now has a catalogue match with chip label `bluetrumusb`. See [models.json](../../data/moondrop/research/models.json).
- **Space Travel generations**. Trace the normalized Ultra condition at `0x85dbd8` and each model's EQ screen into the Bluetrum GAIA and 9ECA writers. The existence of both paths and the external Space Travel 2 service observation leave the vendor's exact page selection to be established.
- **MM3A panel behavior**. The APK supplies command IDs, startup order, PEQ payloads and the accepted commit action range. The PEQ debug panel groups the action under submit/discard (`0xaaccc4`). Trace the production editor to label the individual action values and check whether it queries the new revision after an edit.
- **Airoha and USB**. Comture DAC commands are documented at their USB message boundary. Trace `pv5` to the underlying endpoint for each Comture model, then correlate `ua` and the Airoha PEQ exports with The Garden's controls. The BT/USB catalogue chip labels provide the corresponding starting points for the remaining USB paths.
- **Wireless microphone commands and identity**. The APK supplies the GATT endpoint roles, handshake and fragment header. Trace the Flutter wireless microphone API and UI to identify product labels and map the gain, pairing, broadcast and output settings to their PDUs. The public catalogue has no dedicated microphone classification.
- **File storage**. The upload start, chunk and finish payloads are documented. Continue through the Flutter response decoders, file list parser and production playback page to capture the short start reply, full acknowledgement formats, media preparation, timer units and model gating.

## Validate on a connected device

- **Actual route and supported features**. Read advertised services, the BASIC feature directory and applicable read-only current/default settings on the exact model and firmware. This determines which of the APK's controls are available, including storage. For Classic, confirm the SDP record selected and how the firmware answers the app's version and size negotiation.
- **Model-specific limits and persistence**. Confirm the advertised source IDs and accepted EQ band counts. Hardware behavior such as persistence across reconnect, maximum accepted file size or duration, and support for a specific playback format remains hardware-dependent unless the firmware publishes it through a capability reply.

## Analysis tooling

The matching Dart VM loaded the APK snapshot. Blutter recovered object-pool metadata and a function index. The full annotated pass terminated early, so the remaining Flutter call paths can be examined with targeted ARM64 disassembly alongside DEX. This method resolved the storage upload start layout and supports further tracing.

## Never send

Firmware transfer, firmware apply, updater-specific writes, reboot, factory reset, immediate power-off, storage format, production and calibration operations with unknown effects. The documented power-off IDs are inventory only. Serial, peer lists and other private identity fields should stay out of final reports. Never send experimental traffic directly to a device from this research handoff.

## Differences from other projects

- The APK's 9ECA client requires write characteristic suffix `0001` and notification suffix `0003`. External protocol descriptions also list suffixes `0002`, `0004` and `0005`. Those may exist on particular firmware, but this app's `x30` discovery and `z30.k` receive path establish exactly which two it uses.
- External GAIA examples show more than one battery reply variant. This APK's `lz5.E` consumes a flat stream of role and level pairs. It does not strip a count there. For hardware that sends a prefixed count, confirm the variant before adding a parser branch.
- The Bluetrum GAIA and 9ECA PEQ encodings use different scales, endian order and segmentation. The vendor app has both. Its per-model product route establishes which one a specific settings screen uses.
- Mooncontroller, GPL-3.0, commit `681c2bb`, supplies the Space Travel 2 and Golden Ages 2 hardware observations and cites PuddingPods for Pudding. MiuixMoondrop, GPL-3.0, commit `7ef7b02`, supplies secondary notes and corroboration, including its reference to MegaSuite's EDGE device work. The handoff uses their protocol and hardware observations. [Mooncontroller](https://github.com/guwen777/Mooncontroller/tree/681c2bb) [MiuixMoondrop](https://github.com/huime180/MiuixMoondrop/tree/7ef7b02)
