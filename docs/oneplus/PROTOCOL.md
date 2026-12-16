# OnePlus / OPPO protocol (HeyMelody)

Virtual follow-up, 2026-11-06: [model-specific scope and interventions](VIRTUAL_TESTING.md).
No physical hardware was tested.

Research notes, 2026-11-06. A local protocol-core draft is described in [IMPLEMENTATION.md](IMPLEMENTATION.md).
No OnePlus or OPPO model is enabled in the app, and no physical device was connected.
The bundled catalog contains 85 records (53 OPPO, 32 OnePlus), including hidden entries and duplicate
marketing names. [MODELS.md](MODELS.md) preserves their selected feature and control facts. These are
research leads, not supported-device claims. Realme and DIZO earbuds are in section 14, read from realme Link.

## 1. Sources and reproducibility

Primary source: HeyMelody 117.6.6 (`com.heytap.headset`, version code 117006006), the APKM in the reference
folder's `One Plus` directory. Bundle SHA-256:
`c646b6f6bf86947a5c637af4eae52861dc324b974e55075e118bd158fb0427b1`.
All splits were inventoried, including both ABI splits. Their native libraries are `libglide-webp.so`
and `libsqlcipher.so`; the Bluetooth protocol is in Java, not those libraries.

Decompiled source remains in `E:\Builds\research\decompiled\oneplus`. New split extraction and decoded
catalog remain in `E:\Builds\research\vendor-audit-2026-11-06\oneplus`. Important source locators:

- `F8/b` (TLVDataProcessor), `G8/b` (OPOv1Wrapper), `p224p8/a` (Packet), `p224p8/b` (packet factory).
- `com/oplus/melody/btsdk/protocol/commands/l` (PollCommandManager), `j` (notifications), `y` (set response
  handling), `z` (upgrade processing); actual writes are largely in `multidevice/HeadsetCoreService`.
- `p026b8/a` (Protocol), its 69 capability-bit entries and always-allowed command set.
- `api/data/KeyFunctionInfo`, `CurrentNoiseModeInfo`, `NoiseReductionInfo`, `EqInfo`, and the named feature
  data classes. Android Intent/message numbers in BluetoothService are not wire command numbers.
- `WhitelistConfigDTO.Function`, whitelist repository, and `common/util/U` (RepackagingDetector).

The old external findings dated 2026-11-03 misidentified the bundled-table encryption as the local cache
and mislabeled parts of the opening exchange. The source checks below supersede those statements.

Public checks: [Gadgetbridge's OPPO documentation](https://gadgetbridge.org/gadgets/headphones/oppo/)
and [TouchLock](https://github.com/sarvesh-official/TouchLock) describe OPOv1 and real device use.
Gadgetbridge is AGPL-3.0: use protocol facts only. No code from either project was incorporated.
TouchLock's fixed RFCOMM channel is a report about its devices/platform; do not replace SDP with that
number for every model. No vendor-app-versus-public-project disagreement was established in this pass.

## 2. Transport and opening

**A second service (issue #78, 2026-11-27).** The app's server whitelist code (`WhitelistRepositoryServerImpl`) lists `00001107-D102-11E1-9B23-00025B00A5A5` beside `079A`, and a user's Enco Buds2 Pro lists only `00001107`, so PairFree opens that one on earbuds that do not list `079A`. Whether they answer the same frames there is not confirmed.

The bundled entries all set `supportSpp` true and specify RFCOMM service
`0000079A-D102-11E1-9B23-00025B00A5A5`. The SDK also has a GATT path using that service, write
`0100079A-D102-11E1-9B23-00025B00A5A5` and notify `0200079A-D102-11E1-9B23-00025B00A5A5`, plus an extended
079C path. Keep transport selection separate from model identification. BLE scanning is a future
permission decision; this research does not grant PairFree a scan permission for this brand.

PollCommandManager sends these negotiation operations; the exact scheduling is in HeadsetCoreService:

| Command | Meaning | Request payload |
|---|---|---|
| `0100` | Remote capabilities | empty |
| `0101` | Remote MTU exchange | `00 02` (512, little endian) |
| `0102` | Vendor id exchange | `9A 07` (1946); the official app uses `FF FF` on its OPPO path |
| `0103` | Product id | empty |
| `0104` | Remote protocol version | empty |
| `0105` | Remote firmware/version list | empty |
| `0106` | Battery | empty |
| `0107` | Upgrade capabilities (excluded from initial probe) | empty |

There is no key/challenge in this negotiation. Do not confuse the vendor id exchange with server
credentials or Fast Pair account keys. The product-id parser takes three little-endian bytes after
a success byte and applies specific legacy-id remappings before matching the catalog.

## 3. Frames, replies, and capabilities

The inner packet is:

```text
command u16 LE | sequence u8 | payload length u16 LE | payload
```

The response-command comparison masks bit 15; the request key combines masked command and sequence.
A normal response begins its payload with a status byte (zero success); individual parsers then check
lengths and unpack the result. Preserve sequence matching rather than treating every notification as
the answer to the currently pending request.

OPOv1 wraps it as:

```text
AA | remaining length (7-bit little-endian varint) | control | reserved | inner packet
```

For an unfragmented packet the control's low two bits are zero; the parser skips both control and
reserved bytes. A fragmented packet has an extra fragment byte; low control bits distinguish fragments
and `3` ends the logical packet. The SDK separately reassembles MTU chunks and logical fragments. Do not
assume one RFCOMM read or GATT notification is a packet. No checksum is appended by this wrapper.

Analytical example only, not a hardware capture: a capability read with sequence zero and empty payload
has inner `00 01 00 00 00`, outer `AA 07 00 00 00 01 00 00 00`.

[CAPABILITIES.md](CAPABILITIES.md) preserves all 69 bit-to-command expansions as protocol facts.
The capability response has a success byte followed by least-significant-bit-first feature bits; at most
69 are decoded in this build. A set bit expands into the commands in `p026b8/a.f14745a`; one bit can permit
several reads and writes. The unconditional set is `0100 0101 0102 0103 0104 0106 010B 010D 0F00 0F03 0F04`.
**Unconditional means SDK dispatch permits it, not that it is safe to send**: the `0Fxx` commands are debug.
The catalog determines which features the UI offers; the remote capability set determines which commands
the SDK permits. A future implementation needs both, plus a successful read of state before changing it.

The battery response is status, count, then count two-byte records: device type and packed level.
Level is the low seven bits; bit 7 means charging (`BatteryInfo`, `CommandUtil.d`). The app applies
optional per-model rounding (`batteryRadix`), distinct from the raw wire value; do not apply that
rounding to case/sentinel values without following its conditions.

## 4. Controls and feature payloads

| Feature | Read / write evidence | Encoding notes |
|---|---|---|
| Key assignments | read `0108`, write `0401` or model-selected alternate | count, then four-byte records: device/ear type, button, gesture, function; write is followed by `0108` |
| Typed noise queries | `010C` | request pairs include `01 01`, `02 01`, `02 03`, `02 04`, `03 01`, `04 01`; retain their parser distinctions |
| Noise configuration | `0404` | action/type/value or CurrentNoiseModeInfo layout, not one universal ANC byte |
| Shared switches | read `010D`, write `0403` | read: count then requested feature ids; write: feature id then 0/1 |
| EQ preset | write `0406` | one model-specific preset/mode byte |
| Custom EQ | capability bit 34: read `0122`, write `0418` | structured EQ record described below |
| Personalized ANC | `011A` / `0412` | write one action byte; do not apply it to a model with no feature |
| Spatial type | `012A` / `0422` | write one type byte; model lists allowed spatial types |
| LE Audio action | `0424` | two bytes; `0433` is a separate LE/BR switch, one boolean byte |
| Head motion | `0134` / `0431` | type enum; do not assume it is a boolean |
| Find | `0400` | one boolean byte; audible operation, never part of an automatic probe |

`CurrentNoiseModeInfo` uses type 1 or 5 for a variable-width mode bitmap, type 2 for a level. Its write
begins with action `01`, then type and either bitmap bytes or the level. `NoiseReductionInfo` is action,
type, then a minimally sized 1..4-byte little-endian value. Preserve model-specific nested
`noiseReductionMode.protocolIndex` and `childrenMode` values: newer Enco and Buds Pro models have a
hierarchy; older Free2/Air2 families have different indices. A label such as off or adaptive is not a
brand-wide number.

Noise changes made on the earbuds arrive only as a push, and only once events are registered (`NotificationCommandManager`, `j`): when the
capability list is in, HeyMelody reads the offered events with `0200` (reply `status, count, codes`) and registers them with `0205 count codes`
(capability bit 22) or else `0201 code` per code. Push `0204` event `03` carries `01, type, bitmap` (CurrentNoiseModeInfo, the current mode), `02, type,
value` (the long press's cycle) or `04, ...` (IntelligentNoiseModeInfo). PairFree registers the offered events it reads (`03` noise, `04` fit) on models
with noise control and takes the `03` push as it takes the `010C` reply (issue #199: up to 0.24.1 nothing was registered and a mode chosen on the
earbuds never showed). QuickBuds' docs say the same; no difference to record.

For shared switches, PollCommandManager selects feature ids from catalog flags, including hearing
enhancement, personalized noise, game/zen-related features, multipoint, recording, high sound quality and
sleep detection. Do not poll every numerical id merely because `010D` permits a list.

Touch `control` and `callControl` entries in MODELS.md retain ear, action, show-ear choice and support
mask. These masks enumerate possible functions; they are not bytes that can be written directly.
KeyFunctionInfo supplies the wire record; UI enum/mask translation must also be followed.

## 5. Sound and remaining app features

Custom EQ `0418` is operation, signed minimum, signed maximum, EQ id, UTF-8 name-byte count and name,
band count, then each frequency as u16 LE and signed gain byte. HeadsetCoreService rejects missing bands
or unequal frequency/gain counts. Follow `EqInfo` and the UI's gain scaling before implementing; a byte
should not be assumed to mean one whole dB. Preset selection is a separate operation. Some newer model
entries explicitly list ten frequencies `[31,62,125,250,500,1000,2000,4000,8000,16000]`; other entries do
not, so do not copy that curve to every model.

The app also contains bass engine, gaming sound, voice prompt volume, automatic volume, pinch/tap
sensitivity, wear detection, fit testing, hearing enhancement/ear scan, multi-device control, zen/white
noise, spatial audio, head motion, AI/assistant controls, and model-specific codec choices. The selected
catalog facts are in MODELS.md; wire entry points are in HeadsetCoreService and their `api/data` classes.
Features involving host camera actions, assistants, health analytics or downloads need phone-side work
as well as an earbud setting; their existence does not justify contacting a vendor server.

## 6. Bundled catalog, native code, and servers

The bundled whitelist is AES-GCM (12-byte nonce, 128-bit tag) around gzip-compressed JSON. Its AES key is
derived by the app from its signing certificate hash (`common/util/U`), whereas `whitelistSecretKey` is
randomly generated for a separate on-phone cache. The bundled file was authenticated and decoded locally;
no account or server was needed. The decoded file and all decryption material remain outside this repo.
Its `compatWhiteList` holds 85 records; `whiteList` starts empty and the app's compatibility conversion
fills the current representation. Preserve parent/child variants and firmware predicates when later
making runtime data; the selected documentation does not replace that conversion.

The native splits contain image/database dependencies, not a hidden Bluetooth encoder. Server/cloud
code exists, but the model/settings evidence used here is local. No vendor endpoint was requested.

## 7. Exclusions, validation, and work remaining

Never include debug/diagnostic `0Fxx` operations, upgrade/file-transfer flows, resets, account-key writes,
serial-number reads, or control of other paired phones in the initial setting allowlist. In particular,
HeadsetCoreService has `setAccountKey`; it is not required by the negotiation above. Identity and paired
phone replies must not enter public reports. Find, hearing tests and sound playback require deliberate
user actions. No operation was sent during this research.

Checked: every split's library inventory; bundled model data with authenticated decryption; both frame
layers; capability table; noise, touch and EQ data classes and write builders; public protocol checks.
The original jadx output skips PollCommandManager's large response dispatcher. Simple mode still
reported inference errors, so it was recovered successfully in fallback instruction mode at
`oneplus/PollCommandManager-fallback.txt/l.java` under the external audit folder (1659 dispatcher lines).
The recovered switch pins replies `8100` capabilities, `8101` MTU, `8102` vendor id, `8103` product id,
`8104` protocol version, `8105` versions, `8106` battery, `8107` upgrade capability, `8108` keys, `8109`
in-ear status, `810B` color id, `810C` typed noise, and `810D` shared switches. This avoids guessing from
method names. The complete remaining feature branches still need semantic review.

Before implementing, finish reviewing each response branch and offered feature's enum/predicate mapping,
review the preserved 69-bit table against each feature parser, derive analytical vectors from the actual builders, and then
confirm behavior with recordings/hardware. The catalog's hidden entries are not release promises. No
PairFree hardware validation, runtime model entries, scan authorization, or supported-device pages were
added by this research.

## 12. Hearing enhancement test (Golden Sound), read and built 2026-11-11

From HeyMelody (`model/repository/hearingenhance`, `p189mc/k0.java` the detecting screen, `p189mc/J.java` the result screen, `HeadsetCoreService`). Models with
feature 11 (`hearingEnhancement`) among their switches offer it on the Sound tab (`OneplusSession.hearingTest`, `OneplusHearingTest`). **The earbuds play the tones.**

| Command | Payload |
|---|---|
| `040D` (1037) | `2, 1` detection on; `2, 0` detection off; `4, 1, id` and `4, 0, id` start and stop the ear scan (id an int, big-endian) |
| `040E` (1038) | a tone: `3, 1, device, type, dB` (device 1 left or 2 right, type 1 to 6 low to high, dB a signed byte); pause: `4`; audition on: `1, count, points, id (int, big-endian), name`; audition off: `2`; save: `3, count, points (3 bytes each), id, name` |
| `0403` | `11, 1` the enhancement switch (HeyMelody's generic switch) |
| `0411` (1041) | restore data: a count, then `type, length (2 bytes), data`; type 1 holds a byte for which of 20 wordings the app showed; PairFree does not send it |
| `0415` (1045) | the ear scan's data: mode (1 audition on, 2 audition off, 3 save), then for modes 1 and 3 a little-endian length, the data and an int (0 for the audition, the test's id for the save) |
| `0204` event 14 | the ear scan's result: `14, action, length (2 bytes, low first), data, id` |
| `0116` (278) | request of the filter data: count, points, id; the reply is the curves the app draws; not built |

The test: 12 points, the left earbud's six types then the right one's. The slider has 12 positions, `-55, -49, -41, -35, -25, -19, -11, -5, 3, 7, 13, 17` dB, starting at position 5
(-19 dB); each move sends that point's tone; Next pauses (`040E 4`) and goes on; after the last point detection is turned off. The result screen offers the audition (`040E 1, count,
points, 0` on, `040E 2` off) and the save (`040E 3, count, points, id, name`, then the switch), with a random id and the date as the name. The earbuds work out the
enhancement from the points. The curves the app asks for with `0116` only draw the chart on its result screen; PairFree's result step is the audition and the save.

**Ear scan** (models with `earScan` in the catalog, read 2026-12-16 in HeyMelody: `HeadsetCoreService`, `CommandUtil.parseEarScanResult`): before the points the app registers
for event 14, starts the scan (`040D 4, 1, id`), and when the earbuds send their data stops it (`040D 4, 0, id`) and starts the test. It does not process the data: it sends it
back with the audition (`0415 1, length, data, 0`, off `0415 2`) and with the save (`0415 3, length, data, id`). PairFree does the same and offers to go on without the scan.
Unit tests (`OneplusHearingTestTest`) and invented replies only, with no OnePlus earbuds; of the earbuds' replies during the test PairFree acts on event 14 alone.

## 13. Codec choice (HeyMelody's high-quality audio screen), read and built 2026-12-05

Read in HeyMelody 117.6.6 (`HighAudioItem`, `HighAudioPreferenceFragment`, `HighAudioViewModel`, `p283tb/g`, `p283tb/c`, `EarphoneRepository.setHighAudioCodecType`, `HeadsetCoreService.V0`, `PollCommandManager` replies):

- The screen is listed for a model whose catalog entry has `highAudio` (Enco X2, Enco Air3 Pro, Enco Free3 in the bundled catalog) and when the earbuds list command `0123` (capability bit 37). Otherwise a model with `highToneQuality` 1 or 2 gets the plain high-quality switch (feature 24), which PairFree already has.
- `0114` (capability bit 17): reply `status, codec`. `0123`: reply `status, mask` with a two-byte mask, low byte first, bit n set for codec n + 1 on offer; when both 7 and 8 (the two LHDC kinds) are offered, 7 is dropped. Codec numbers: 1 SBC, 2 AAC, 3 LDAC, 4 aptX, 5 aptX HD, 6 aptX Adaptive, 7 and 8 LHDC. The screen lists them in the order 8, 7, 3, 6, 5, 4, 2, 1.
- `041A` writes `codec, hires, 0`: the third byte is the "all capability" value the screen always sends as 0, and the high-resolution byte is the switch's state only for codec 3 and 8, else 0. The reply `841A` carries a status byte; HeyMelody follows it with no further read, and the earbuds restart and reconnect (its dialog says so).
- PairFree reads `0114` and `0123` once, as soon as the capability list shows them, for the models above, and offers the choice on the Sound tab behind a confirmation. The high-resolution byte is taken from the switch row PairFree already has (feature 24).

Not tried on earbuds; the replies in the tests are invented from the parsers above.


## 14. realme and DIZO (realme Link 5.8.811.2814), read and built 2026-12-15

Source: realme Link 5.8.811.2814 (the `.apkm` bundle in the Reference APKs folder, RealMe), decompiled outside the repo; `realme_Store` is another app and holds nothing of the earbuds.
Its "TL" stack is HeyMelody's OPOv1 protocol (class `OPPOv1Wrapper`): the same frame (`AA`, length, control, reserved, then command, sequence, length, payload), the same replies with bit 15 and a status byte, the same capability list.
The realme earbuds are therefore models of PairFree's OnePlus brand (`data/oneplus/realme.json`, written by `tools/import_realme_link.py` from a decoding done outside the repo; the app's configs and the key that decodes their names stay out of the repo).

**Per model.** 34 plain JSON configs sit in `assets/headsetRusConfig/` (their file names are the device names, encoded with a constant `ConstantEncrypt` key). Each has `androidConfig` (model id, vendor, transport), `productAttr` (neck or true wireless, `noiseControlProtocol`, `customEqFreq`) and `viewItems`, the tree of screens with the key function lists.
Twenty-four older TL models have no file: `HeadsetLocalRusConfigManager` builds their item lists in code, one list for each family (Cheetah, Titan, WildGoose, Lambo, Storm, Cater, Rock, KFC, Golden, Paris, ParisPro, Python, PythonPlus), picked by name. The Buds Air and Air Neo use Airoha's RACE (vendor LD) and the Buds Q family and Wireless Pro a serial protocol of their own (vendor WM): other protocols, read and described in section 15 (registry: `realme-ld-buds-air` built, `realme-wm-serial-families` blocked). Product ids collide in the app (065052 is the T200 Lite and the T02, 066452 the T500 Pro and the T300 Pro), so the Bluetooth name picks the model, not the id.

**Transport.** `BRClientDevice.f0` opens the standard serial port `00001101-0000-1000-8000-00805F9B34FB` when the config's `sppUUIDType` is TYPE_DEFAULT (31 of the 34 files and the older families Cheetah, Titan, WildGoose, Golden, ParisPro, KFC) and the protocol's own `0000079A-D102-11E1-9B23-00025B00A5A5` otherwise (T110, T01, DIZO Buds Z Power, and the other older families). PairFree does the same (`OneplusSpec.paired`; `OneplusModel.selfService`). The opening reads are HeyMelody's, with the vendor id 1946 (`9A 07`) instead of FFFF, and `0108` asks for the buttons 1, 3, 4, 5, 6, 11, 12, 8, 13, 17, 31, 26, 27 and 0 (`PollCommandManager.u`).

| Part | Command | Bytes (from the app's code) |
| --- | --- | --- |
| Noise mode | `0404` | `01 type bitmap`: type 1 (STANDARD) or 2 (FREE_STYLE: the Air 3S and the DIZO Buds Z Power); bitmap `1 << index`: off 0, transparency 1, light 2, noise cancelling (deep) 3, medium 4, smart 5 (`O5`: the app's values 2, 4, 8, 1, 16, 32 become 0x01, 0x02, 0x04, 0x08, 0x10, 0x20) |
| Noise cycle | `0404` | `02 type mask`, the mask a bit for each mode in the cycle (`P5`) |
| Equalizer preset | `0406` | one byte: 0 Nature Balance, 1 Bass Boost, 2 Clear Vocals, 3 Clear Bass (`T5`); older models: 0 Balanced, 1 Bass Boost+, 2 Bright |
| Custom equalizer | `0418`, read `0122` | as HeyMelody's section 4; three slots, 62 / 250 / 1000 / 4000 / 8000 / 16000 Hz (100 / 170 / 400 / 4300 / 9500 / 12000 on the Air 5 Pro and Air6 Pro) |
| Keys | `0401`, read `0108` | `count, (device type, button, action, function)`; left 1, right 2, both 4; button 1 (stem or the single key) or 4 (the neckband's noise button); actions single 1, double 2, triple 3, hold 4; functions as `docs/UPSTREAM.md` lists |
| Switches | `0403`, read `010D` | `feature id, 0 or 1`: 4 wear detection, 5 power saving, 6 game mode, 7 stereo, 8 auto answer, 9 enhance voices, 11 hearing, 12 personalised noise cancellation, 17 two devices, 24 high quality, 26 wind noise, 27 spatial audio, 29 bass, 38 find my phone, 54 virtual bass |
| Volume enhancer | `0407`, read `0110` | one byte, 0 or 1 |
| Bass | `041B`, read `0124` or `012C` | write `min max value` (and the band type 1 to 3 on the three-band screen); `0124` replies `status min max value`, `012C` `status count (min max value type)` |
| Spatial audio | `041E` | the phone's preferred type, sent as 0 on connecting (1 only on realme phones); not a setting of the earbuds |

What PairFree shows for a model is what its config lists: noise control with its levels, the preset list and the custom equalizers, the touch controls of each earbud (and both, the neckband's key and noise button), the switches, the bass levels, the volume enhancer, the game mode, find my earbuds, the two-device list and the ear tip fit test.
The Buds Air 7 Pro and later models also have Ask AI and translation key functions, which PairFree writes as the function bytes (31, 26, 27); the AI screens themselves are the phone's (`realme-phone-side-items` in `data/completeness.json`).
Firmware-dependent items (the app hides some by firmware version) are offered when the earbuds answer the read. Which of the two preset lists the Python family (the Wireless 2 Neo and 2S) takes depends on its firmware; PairFree offers the newer four-preset one.

No realme model has been tried with PairFree. Vendor 1946, the transports and the byte values come from the app's code, not from a recording; the first device report of each family will say whether the earbuds answer as the code says.

## 15. realme Buds Air and Air Neo (Airoha RACE), the Buds Q family (serial), and the personalised noise test, read 2026-12-15

**Buds Air and Air Neo (vendor LD, built).** realme Link's `headset/ld` package sits on Airoha's RACE SDK: frames `05 <type> <len LE16> <id LE16> <payload>` (len = payload + 2; 5A command, 5B response, 5C command without response, 5D indication) over the serial service `00000000-0000-0000-0099-AABBCCDDEEFF`. The phone talks to one earbud; the other is reached with a relay (`0D01`, payload destination type and id, then the whole inner packet; the reply carries two address bytes and an inner packet). `0A00` with `B5 F2 E8 03` reads the NV key F2B5 (reply `00 02`: the agent is the right earbud); `0D00` lists the partner (type 5). Battery `0CD6` payload `00` (level is byte 2 of the reply). Keys: `0A0B` reads the records (8 bytes each), `0A0A` writes three records (events 05 double, 06 triple, 01 hold); functions play/pause `00530008000000`, next `005A0008000000`, previous `005B0008000000`, assistant `00330008000001`, none `000000FFFFFFFF`. Game mode: read `0901` payload `06 00`, write `1101` payload `A4 00` (on) or `A5 00` (off). The Air Neo's dynamic bass and volume enhancer are one PEQ index: write `1511` index 1 (neither), 2 (enhancer), 3 (dynamic bass), 4 (both), read `1611`. PairFree's `RealmeAirTalk` (test vectors in `RealmeAirTalkTest`) never sends the SDK's firmware commands or the app's own default key write.

**Buds Q, Qs, Q2, Q2 Neo, DIZO GoPods D and Wireless Pro (vendor WM, built; the user supplies the official app's HMAC key).** The `wm` package's `SimpleSpp` runs over the standard serial port (`00001101`). Frames are `52 4D 56`, command, sequence, length (2 bytes), payload, CRC16 over every byte before it (the app's own shift-and-xor routine, `WmParser.crc`); the phone sends the sequence it last received plus one. Commands: 1 and 2 the handshake, 3 device information and battery, 4 settings, 5 notifications, 0x81 to 0x86 firmware (never sent). The handshake is mutual: the phone sends 16 random bytes (command 1); the earbuds answer `00`, the HMAC-SHA256 of those bytes, and 16 bytes of their own; the phone checks the HMAC and answers `0A` plus the HMAC of theirs (command 2); the earbuds confirm with `0A` and the phone asks for everything with `03 FF FF FF FF`. The HMAC key is the official app's credential and is not in this repository, in its docs or in any report: the user types it in once (a text row on the Home tab while it is missing or refused, on the Device tab once it works), PairFree keeps it in the app's own settings store, uses it for every earbud of the family, and sends nothing without it. When the earbuds' proof does not match, or they refuse ours, the row says the key looks wrong and the user can enter it again or remove it. The information reply is `00` then records `length, attribute, value...` (the same records arrive as notifications, command 5): 0 firmware version (four bytes), 3 battery (left, right, case; `FF` absent, bit 7 charging), 5 ANC status (1 noise reduction, 2 default, 3 transparency), 6 game mode, 7 to 9 left double, triple and long, 10 to 12 the right earbud's, 13 to 16 the multifunction key's single, double, triple and long, 18 to 20 the ANC key's double, triple and long (17, its single press, is fixed), 21 the ANC cycle (bit 0 noise reduction, bit 1 default, bit 2 transparency), 24 both-earbuds long press (7 game mode, 0 none), 25 the low-sound switch or, on the Q2 family and the Wireless Pro from firmware 2.1.0.33, the sound effect (1 Bass Boost+, 2 Balanced, 4 Bright), 26 sound enhance. A setting is command 4 with `02 <attribute> <value>`; key values are 1 play/pause, 2 next, 3 previous, 4 assistant, 0 none (6 switch device and 7 game mode on the ANC key). Items per family: Q has keys, both-press and game mode; Qs adds the two switches; Q2, Q2 Neo and GoPods D add the sound effect instead; the Wireless Pro has noise control with its cycle, the two key sets, sound effect (or switch), sound enhance and game mode.

**realme Buds Air 3 noise levels (built).** The app's strong (1) and weak (8) levels are written as the wire values 0x08 and 0x04 (`TLHeadsetConnectionImp.O5`), the bits of indices 3 and 2, so the model's noise-cancelling mode has two levels.

**Personalised noise cancellation test (TL models with feature 12, built).** `0412` with one byte: 1 starts the test, 2 uses the saved profile, 3 cancels; `011A` asks whether a profile exists (reply `status, exists`). The result is notification event 11 (`11, result`): 0 success, 1 too noisy, 2 earbuds not snug, 3 wind, 5 audio playing, others movement. Rows on the Home tab (`op_personal_noise_*`).

**The two hearing tests (built 2026-12-16).** Both use feature 11 and the commands of section 12.
- *Golden Sound* (`ITEM_GOLDEN_HEARING`: Buds Air 5 Pro, Air6 Pro, Air7 Pro, Air8 Pro; `GoldenHearIdDetectingViewModel`): the ear scan first, then a slider over 25 values
  (`DETECT_VALUE`: -120, -88, -55, -52, -49, -45, -41, -38, -35, -30, -25, -22, -19, -15, -11, -8, -5, -1, 3, 5, 7, 10, 13, 15, 17 dB, starting at -25); the value played is sent with each
  tone and the nearest of HeyMelody's 12 is saved (`getDetectResultValue`, the lower of two as near).
- *Hear ID* (`ITEM_PERSONALIZATION_HEARING`: Buds Air 3; `HearIdDetectingViewModel`): no scan. Each point starts at 0 dB and the user answers heard or not heard; the range is -60 to 20 dB
  and each step is half the last, rounded towards zero, until two levels are within 2 dB at or above 0 and 4 dB below it. The levels found are saved as they are.
  The app's own audition plays a bundled song; PairFree leaves the music to the user.
