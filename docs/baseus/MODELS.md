# Baseus model catalogue

Baseus Android 2.18.0 handles audio devices as well as other Baseus products. The modern audio alias list in
`DeviceManager.DEVICE_MAP` contains 60 entries, including a Bowie Test entry. `H0` selects the classic
transport for those aliases. `Q0` selects a separate envelope for 27 of them. This comparison is a routing
inventory. PairFree currently opens the Bowie MH1 entry.

| Route | Aliases in `DEVICE_MAP` |
|---|---|
| Raw serial, 33 | Bowie Test, Bowie MA10s, Bass 1+, Bowie MC1, Bass BD1, Bowie MF1, Eli 15i Fit, Bass BP1 Pro, Bass BH1, Bass BH1 NC, Bowie MC1 Pro, Bass BC1, Bowie E3 2025, Bowie M3s, Bass EP10 Pro, Bass BS1 NC, Bass BS1 Lite, Bass BF1, Bass BS1, Eli Sport2, Bass BH1 Lite, Bass EH10 NC, Bass BH1 Air, **Bowie MH1**, Bowie MC2 Air, NoraClip Air, Bass BS2 Lite, Bass E19s, Bass TWS 1, AS01, Bowie MC2 S, Bowie MC2 S 先锋版, Sleep SK1. |
| Wrapped serial, 27 | Inspire XH1, Inspire XC1, Inspire XP1, Bass W04, Bass BP1 NC, Bowie MP1, Bass EP10 NC, BH1 NC Lite, EH10 NC Lite, Bowie MS1, Bowie MC2, Bass BC1 Lite, Bass BC1 星光版, Bass BF1 Lite, Bass WM01s, Bass WM02s, Bowie M4s, Flopods air, Bass BP1 Ultra, Bass EP10 Ultra, AS01 Air, Bass BC2, Bowie MC2 NC, Bass BS2 NC, Bass BC2s, FloClip, Bass GH03. |

`HeadPhoneDataResolveManager.Companion.f` builds the wrapped packets from the inner command. It adds
`78 9c`, a two-byte total length, framing bytes, and for the multiplexed variant a category and record length.
`HeadPhoneCrcUtil` appends the checksum. The inner command bytes stay visible in the frame.
`HeadPhoneDataResolveManager.c` handles the corresponding receive path.

Older entries also appear in `DeviceResVersion`, `DeviceResVersion1`, `DeviceConstant` and
`SupportDeviceUtils`, including Bowie H1/H2, M2/M2+, E2/E3/E8, W04 variants and Encok WM models.
`BluetoothDataWriteManager` can route to `Ble.a()` for devices outside the classic list. The SDK also
contains model and chip-specific branches for status, auxiliary controls and OTA. Expand coverage from
the model's settings screen and transport path, including that model's reply sizes and feature flags.
