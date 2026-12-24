# EPOS — protocol

Read from **EPOS Connect 2.5.0** (`com.eposaudio.eposconnect`, versionCode 216): its classes and its native library `libsrcp-lib.so` (32-bit ARM, from the `armeabi-v7a` split). The library was also run in an Android emulator behind stand-in classes of the app's names, with nothing connected: its command table and each command's parameter count were read (`getSupportedCommands`, `getCommand`), every command was sent to record the bytes it makes, and made-up replies were fed back to record what it decodes. Nothing here has been tried on a headset.

## 1. Transport

Bluetooth Classic serial (RFCOMM). The app's product list (`assets/devices/supported_devices.json`) marks every product `SPP`. A paired headset that lists the service `A2129FF3-081B-4C45-8AFE-469D9C4842EB`, `1ddce62a-ecb1-4455-8153-0743c87aec9f` (either byte order) or `63331358-23C1-11E5-B696-FEFF819CDC9F` is connected on **`1ddce62a-ecb1-4455-8153-0743c87aec9f`** (`p053m3/e.java`).

The library is opened with `{"protocolType":1,"useDelimiter":false}`: protocol type 1 is EPOS' Nautilus channel. The GAIA, Elmar and upgrade channels in the library are not used by the app for these products.

## 2. Framing

Each packet the library builds goes out as: the packet with every `2A` byte written `3F 2F` and every `3F` written `3F 3F`, then one `2A` (`p100w1/b.java`, `onSendBytes`). Unlike Sennheiser's Smart Control there is no `2A` before the packet. On reading, the app drops every `2A`, unescapes `3F 2F` and `3F 3F`, and hands the bytes to the library (`p100w1/d.java`), which cuts packets by their length. PairFree's parser does the same and also takes a packet that ends without a delimiter.

## 3. Packet

| Bytes | Meaning |
|---|---|
| `EB FE 01 00 01 00 00 00` | fixed prefix |
| 2 | length of what follows the checksum, little-endian |
| 2 | CRC-8 (polynomial `07`, initial `FF`) of what follows, little-endian |
| 2 | module, little-endian |
| 2 | submodule, only on the Director preset's commands (`00FF`) and the MMI switches (`00EF`) |
| 2 | command, little-endian |
| 2 each | the parameters, little-endian |

A reply carries the same module, submodule and command as the request, then its own numbers. This is the layout `docs/sennheiser/PROTOCOL.md` section 4.10 describes for Smart Control's Nautilus headphones, and PairFree uses the same prefix and CRC code.

Worked packets (before escaping), from the library:

| Command | Bytes |
|---|---|
| get battery percent | `ebfe0100010000000400a50012000300` |
| get software version | `ebfe0100010000000400f80001000300` |
| set sound preset 4 | `ebfe010001000000060084000a0007000400` |
| set ANC mode 3 (the app sends 0 to 2) | `ebfe0100010000000600640017001f000300` |
| set the wear switch kind 2 to on | `ebfe0100010000000a00ac000800ef000a0002000100` |
| set Director boost | `ebfe0100010000000a00c2000a00ff00070004000200` |

## 4. Commands

The full table, with module and command numbers, is generated from `data/epos/commands.json`; the research copy with meanings is `data/epos/research/commands.json`, and `settings.md` lists what each screen sends. By module: `0001` system (software version, auto power off, serial number), `0005` call audio (out of range warning, speech clarity), `0006` device (multipoint, voice assistant, pairing list, state), `0007` tones and prompts, `0008` buttons and MMI, `000A` sound (preset, sidetone, call enhancement, limiter, normalizer, Director settings), `0010` boom arm, `0012` battery, `0014` busylight, `0017` noise cancelling, `0019` and `0023` firmware update, `0027` media mode.

Notes:

- **Values** are two-byte numbers. The volume limiter's read answers two; the second is the mode. The sidetone is 0 to 255 (percent × 256 / 100, 255 at 100) and reads 32768 where it cannot be changed. The call and wear switches are asked by writing the value `2` and answer 0 or 1.
- **Battery:** the ADAPT E1 and IMPACT 400 answer `GetLevelAndState` (17 numbers: a count, then four batteries of type, state, level and one more); the others answer a percentage and a charging state.
- **The app's own checks** (packets glued together split on `EB` for the 1ddce62a service, reads of 12 bytes or fewer ignored) are not needed by PairFree's length-based parser.

## 5. Which product has which setting

The app decides by the product name (`A2/e.java` `b()` and `e()` choose the reads; `A2/g.java` the screens). `data/epos/commands.json` holds the result per product under `features`. In words: the ADAPT 660 family and MB 660 have sound presets, call enhancement, multipoint, the voice assistant and the noise switch state; the ADAPT 360, 460, 560 and C50 have a noise cancelling switch; the ADAPT 230, 260 and C20 only prompts, limiter and auto power off; the IMPACT 1000 group (1030, 1060, their T and ANC forms) the call, wear and boom arm settings; the IMPACT 1060 ANC, 1060T ANC and 1000 stereo add ANC and TalkThrough with levels; the IMPACT 500 and 400 a part of that; the ADAPT E1 its own presets, ANC levels and prompts.

Three settings (call volume normalizer, incoming speech clarity, out of range warning) and the call and wear switches sit behind a switch the app's server sends (`EnableOsbourneSR1Features`). PairFree asks them of the models the app's code lists and shows them when the headset answers.

## 6. Identification

The product list gives each product's Bluetooth names (`data/epos/commands.json`). A name holding "EPOS" the list lacks is asked everything. Since EPOS' headsets open the same serial service as Sennheiser's Nautilus headphones, an EPOS name decides over that service. "C20" and "C50" alone say nothing of the maker and are taken for EPOS only with the service.

## 7. Never sent

Factory reset (`0001:0013`), production reset (`0001:001A`), the pairing list's commands (clear, delete one, connect, disconnect), the firmware update commands (`0019`, `0023`), the debug and partition writes, the pairing mode, the serial number and the display name. `data/epos/commands.json` marks them `never_send`, the session's `allowed` list holds only the reads and writes the app uses, and a test checks both.

## 8. Not used

See `data/unused_ids.json`: the two "maximum level" reads (the app offers three fixed steps), battery events (PairFree polls), the product GUID, the link policy write and the button settings (the app never shows that page).

## 9. Open questions

Only a headset can say: whether it acknowledges writes (PairFree reads back after each), whether it answers reads it does not support, and whether any reply header differs from the request's. All are on the registry item `epos-device-check`.
