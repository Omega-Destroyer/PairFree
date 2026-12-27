# HONOR earbuds and headphones

Read 2026-12-24 from HONOR AI Space 10.63.11.300 (`com.hihonor.magichome`, every split of the `.apkm`), decompiled outside the repo
(`E:/Builds/research/honor-2026-12-24`), and from the product files the app's content network serves it (section 7). No HONOR product has been tried with PairFree.
A recording of the app with an Earbuds 3 Pro (issue #443, docs/huawei/PROTOCOL.md section 16) agrees with what the code does.

HONOR is its own brand in PairFree, not Huawei's: HONOR has been a separate company since 2020, with its own app, its own catalogue (90 products here against the
52 Huawei's apps list) and its own meanings for commands Huawei uses (`2B 4A` is HONOR's "user guide" flag and Huawei's equalizer read; HONOR's sounds are `2B 6D`/`6E`).
The frames are the same Huawei MBB frames, so the framing code is shared.

## 1. Where the code is

The outer app downloads nothing for audio: three plugins are in `base.apk`'s `assets/plugins`: `audioassistantplugin.jar` (the Honor-made L-series earbuds),
`audioassistantplugincommoneco.jar` and `audioassistantpluginthird.jar` (the other products: "eco" plugin). All three use one `com.hihonor.mbbconnect` library over one
RFCOMM socket on the standard serial service `00001101-0000-1000-8000-00805F9B34FB` (`capability/spp/sppimpl/BluetoothSppImpl`). There is no handshake and no
encryption (`SendDataCallback.encryptData` returns an empty array and the channel does not call it). `split_config.arm64_v8a.apk` holds no audio code (its libraries are
maps, React Native, databases and media). The only native code of the headphone screens is JieLi's picture converter in the eco plugin (section 5).

## 2. Frames

`5A`, length (2 bytes, big endian; control byte, service, command and body), control `00`, service, command, body, CRC-16/XMODEM of everything before it. A body is
TLVs (tag, length, value); a length of 128 or more takes two bytes of seven bits each (`0x80 | high`, `low`), and the tag's high bit is not part of the tag
(`ProtocolUtils.parseTLV`). The data blocks of a file upload are not TLVs (section 5).

## 3. Commands

`data/honor/commands.json` holds the numbers. A command is `service << 8 | command`.

| Setting | Read / write | Body |
|---|---|---|
| Battery | `01 08`, notice `01 27` | tags 1, 2, 3; tag 2 three bytes left, right, case |
| Firmware | `01 07` | tag 7 only is asked for |
| Noise control | `2B 2A` / `2B 04` | read tag 1 = level, mode; write tag 1 = mode, level (the level in use goes with every mode). An owner's Earbuds 3 Pro (issue #513) report level 0 while noise control is off or on transparency, so the app has to keep the last one. `FF` doesn't mean "unchanged" to them as it does on Huawei's: they store it and report 255 |
| Strength "intelligent" chose (Earbuds 3 Pro) | `2B 2C` | tag 1, a strength |
| Sounds | `2B 6D` / `2B 6E`, notice `2B 6F` | tag 1 the number; the read's tag 2 lists the numbers the older plugin's earbuds take |
| Tap twice / three times | `01 20`/`1F`, `01 26`/`25` | tags 1 and 2 the sides, tag 3 the values the earbuds offer (`0` assistant, `1` play or pause, `2`/`4` next, `7` previous, `3`/`10` noise control, `11`/`12` volume, `FF` none) |
| Press and hold | `2B 17` / `2B 16` | the choice with `FF` for the other side; X5 sets each side; walrus products write tag 2 |
| Noise modes a hold goes through | `2B 19` / `2B 18` | the same value in tags 1 and 2: 1 cancelling and off, 2 all, 3 cancelling and awareness, 4 off and awareness |
| Pinches (Earbuds X3) | service `C2`, `01` read, `02` write | tag 7 the triple pinch (1 assistant, 0 none), tag 8 the long pinch's noise modes (16 to 19, the same order) |
| Wear detection, voice wake-up, ear health, game mode | `2B 11`/`10`, `2B 66`/`65`, `2B 61`/`60`, `2B 70`/`71` | tag 1, 0 or 1 |
| AI awareness (the music turns down while you speak) | `2B 68`/`69`; its time `2B 63`/`64` | tag 1; the time is 5, 10 or 30 seconds |
| Two devices | `2B 2E` / `2B 2F` | tag 1 |
| Paired devices | `2B 33`; act `2B 34`; automatic connection `2B 36` | a tag 1 holding a tag 2 for each (name 3, kind 4, identifier 5, connected 6, automatic 7); write the identifier in tag 1 and 1 or 0 in tag 2. Action 2 (unpair) is never sent |
| Preferred device | `2B 30` / `2B 31` | read tag 1 = automatic, 2 = identifier; write `01 01 01`, or `01 01 00` and the identifier in tag 2 |
| Switch between HONOR devices | `2B 6B` / `2B 6C` | tag 1 |
| Find the earbuds | `2B 73`; state `2B 76`, pushed `2B 77` | write tag 1 the side (1 left, 2 right), tag 2 ring or stop; the reply has a tag for each |
| Fit test | `2B 26` start `01 00` and end `03 00`; results `2B 27` | 0 and 1 left good or not, 2 and 3 right, 4 too noisy. The Earbuds 3 Pro also answer 4 while the phone plays a sound (issue #513) |
| Properties | `01 3A` read, `01 39` write, `01 3B` notice | section 4 |

Left out on purpose: the app's clock sync (`01 05`), its first-use guide flag (`2B 4A`), the case firmware update, and the
energy-saving, smart call volume and greeting commands its library builds but no screen calls.

Never sent: factory reset `01 0D`, connection legality `01 13`, the update service `09`, the log service `0A`, the temperature service `C0`, and unpairing.

## 4. The eco products' properties

The other products' screens are drawn from a `uiconfig.json` and their settings are **properties**, addressed by the service and property index of the product's
`profile.json` (or, for the China-only products that have none, of its `service_text.json`, which carries the same indexes). A read is `01 3A`, tag 1 holding a tag 2 for
each property: tag 3 the service (4 bytes), tag 4 the property (4 bytes), tag 5 empty. The reply holds the same with the value in tag 5. A write is `01 39`: tag 1 the
service, tag 2 the property, tag 3 the value, 4 bytes each. Gestures, switches (game mode, spatial audio, dynamic bass, LDAC, wear detection, two devices and others),
the awareness kind and the "double connect" toggle of some products are properties; noise control, sounds, the paired devices and finding are the commands above.
The uiconfig's `mutex_list` says which switches the app greys out while another is on. Values are named in Chinese in `profile.json`; the English `service_text.json`
mistranslates some, so `tools/import_honor_app.py` reads the Chinese names.

## 5. The CuBuds case

Music: storage `25 04` (tags 1 number of pages, 2 free space, 3 format, 4 the most songs), list `25 05` with tag 1 the page (2 bytes), answered by tag 2 entries holding
tag 3 (4 index, 5 name, 6 singer, 7 file). Delete `25 08`: tag 1 `00 04`, tag 2 `00 00`, tag 4 the index. Upload (service `28`, type 2 music): the phone sends `28 02`
(tag 1 name, 2 size in 4 bytes, 3 type) and the case answers with the file number (tag 4) and result (tag 127, 100000 ok); the case sends `28 04` (timeout, block size in
tag 5) and the phone replies `28 04` with 100000; the case asks for ranges with `28 05` (tag 2 offset, 3 length, 4 a bitmap of the blocks it has); the phone sends
`28 06`, file, block, offset (4 bytes) and the bytes; `28 03` asks the file's SHA-256 (verify type 3, answered in tag 3); `28 07` with tag 2 = 1 confirms and is
answered with 100000; `28 09` cancels.

Wallpaper: `2B 7B` the case's screen (tags 2 width, 3 height, 4 free memory), `2B 7C` the list (tag 1 how many it keeps, tag 2 the one shown, tag 3 entries:
tag 5 index, tag 6 name), `2B 7D` writes the list to keep (tag 1 how many, tag 2 the one shown, tag `84` holding an `85` for each with 6 index and 7 name; tag
`04` empty for none), so choosing and removing send the list again. A new one is put first in the list with index 0, and once the case has answered (tag 127 =
100000) its file is sent over service `28`: type 23 for a still picture, 24 for an animated one. PairFree takes the list back if the file does not arrive.

A still picture is a JPEG of the screen's size (`f2/b`: `Bitmap.compress` JPEG, quality 100). The app lets the user move and zoom the crop; PairFree takes the
middle. A GIF is cropped the same way and turned by JieLi's `jl701n_gif_to_bin` (`libst_gif.so`, called through `jni_gif_convert_bin` in `libjl_gif.so` with
its lowest size and the header on) into:

- a `0x458` byte header: `RU41`, fixed numbers, the CRC-16/XMODEM of the header's last 18 bytes and of the data, the size and the data's length
  (`jl701n_gif_packet`);
- the data: `1.00`, width, height, number of frames, first delay (2 bytes each, low byte first); 28 bytes for each frame (left, top, width, height, its number,
  the number it builds on, delay in ms, flags, offset, length, pixels); then each frame's 1,024 byte palette (`FF R G B`), a table of its rows (offset in 21
  bits, length in 11) and the rows run-length coded (`Rle_Encode`: `80 + n`, value for three or more alike; `n`, values otherwise);
- flags: bit 0 a whole frame, bit 1 with a transparent number (in the high byte), bit 2 a difference, bit 3 run-length coded.

PairFree writes every frame whole and opaque (flags 9), at most 60 of them; the app's converter also marks unchanged pixels of later frames transparent. The
writer was checked byte for byte against the app's own library, run in an emulator on a picture of our own (`HonorWallpaperTest`).

## 6. Left out

- **Temperature** (service `C0`) is left out. blocked: keys or credentials, the earbuds bind an identity that is the SHA-256 of the HONOR account id; checked:
  `temperature/e/a` and `f/e0.bindingIdentityByCertificate`.
- **Spatial sound card** (`space_sound`): not a setting of the earbuds, it is the HONOR phone's own effect; checked: `o5/e`, which asks the phone over IPC.
- **Hearing check and noise meter** (`assets/Hear.zip`) play and record on the phone and send the earbuds nothing; checked: the decompiled bundle and `MhAudioTurboModule`.
- **Speakers** are held (owner's standing decision); TE6I ("Sound 2 Pro", with a microphone and Auracast keys), BOX M1, Speaker Pro and Speaker mini are left out.

## 7. The server files

The app reads its product lists and per-product files with a plain `GET` from `https://contentplatform-drcn.hihonorcdn.com/`, under `magichomeoversea`,
`HCEPBusiness` and `HCEP` (`grs_sdk_*_route_config.json`, `l1/d.java`): `<base>/product_list/product_list.json`, `<base>/<id>/uiconfig/uiconfig.json`,
`<base>/<id>/profile.json`, `<base>/<id>/<language>/service_text.json`. No account, key, header or identifier is sent. A research script outside the repo fetched them on
2026-12-24, at least 3 seconds apart, into `server_dump/honor/` (not committed). A file that is missing answers 404 `NoSuchKey`; nothing asked for sign-in.

## 8. Names

The products' Bluetooth names are the alternatives of the app's `nameRegex` that name a HONOR product; its engineering codenames (Iron, Milan, Otter, Scott, Loki and
others) are not used, so earbuds under a codename are not found by name. Whether a HONOR earbud's Bluetooth name is exactly the store name is not checked on
hardware.
