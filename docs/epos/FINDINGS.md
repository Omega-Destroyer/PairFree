# EPOS — findings

EPOS Connect 2.5.0 (`com.eposaudio.eposconnect`, versionCode 216; XAPK SHA-256 `7eab0f28898005a65bbfbcb41977a22a58fb7f7adfe6193be8814edf0469a640`) is a native Android app for EPOS headsets, with the splits `base`, `config.armeabi_v7a` and `config.hdpi`.

The research started from pull request #295 by @YoannDev90, which gave the product list's existence, the command names of `Commands.java` and the shape of the app. PairFree then read the whole app and its native library; `docs/UPSTREAM.md` lists where the two differ. The package's JSON and documents here are the corrected version; its commits are in the history.

## What was read

- **Java/Kotlin** (jadx): the Bluetooth layer (`p053m3/e`, `p108y1`, `p100w1`), the command use case (`p104x2/f`), the product and feature tables (`A2/e`, `A2/g`, `A2/w`), every settings fragment, the value enums (`p112z2`, their names and numbers from the bytecode) and `assets/devices/supported_devices.json`.
- **The native library** (32-bit ARM): its symbols (GAIA, Nautilus, Elmar and upgrade channels, `CommandFactory`), and, run in an emulator with nothing connected, its command table, each command's parameter count, the bytes of each command the app names and what it decodes from made-up replies.
- **Assets:** `P0301_Bilbo_v1.1.131.bin` is a firmware image for one product; it was not opened and is not in the repository.

## Result

A Nautilus protocol over serial, 22 products, 91 commands with a wire number. Built in `android/protocol/.../epos`. Nothing tried on a headset.
