# TOZO App Settings by Screen

| Screen | Label | Read / Write | Values / Range | Models |
|---|---|---|---|---|
| Home | Battery | `0002` / — (notify `200E`) | 1 byte single % or 2 bytes `[left %, right %]` (0–100) | all |
| Home | Connection Status | `0031` / — (notify `200D`) | 1 or 2 bytes per-earbud connection state | all |
| Noise Control | Noise Cancellation / Mode | `0030` / `1004`, `1005`, `1007`, `1008`, `100E`, `1011` (notify `2030`) | `0` Normal Mode, `1` Noise Cancellation, `2` Transparency Mode, `3` Reduce Wind Noise, `4` Leisure Mode, `5` Custom pattern, `6` Adaptive Mode | anc |
| Noise Control | Custom pattern | `000F` / `100F` (notify `2019`) | UI `1..10` step (`raw = level * 2` -> `2..20`) | anc_v1 |
| Noise Control | Remember my settings | `0012` / `1012` (notify `2023`) | `0..6` (same mode table as active ANC mode) | remember_anc |
| Sound / EQ | Sound Effect | `0013` / `1013` (notify `2017`) | `0..31` (0 Standard, 1 Bass +, ..., 31 R&B) | all |
| Sound / EQ | Custom EQ (10-band) | `000B` / `100B` (reset `100C`, notify `2012`) | 10 bands `[20, 50, 100, 200, 400, 800, 1600, 3200, 6400, 12800]` Hz; gain in `0.1 dB` signed byte, Q in `0.1` byte, + `isSave` byte | all |
| Touch Control | Touch Control | `0003` / `1003` | 10 bytes: left `[single, double, triple, long, 0]` + right `[single, double, triple, long, 0]`; actions `0..12` | all |
| Device Settings | Game Mode | `0006` / `1006` (notify `200F`) | `0` Off, `1` On | game_mode |
| Device Settings | In-ear Detection | `0016` / `1016` (notify `201E`) | `0` Off, `1` On | wear_detection |
| Device Settings | Dual-Device Connection | `0025` / `1025` (notify `201C`) | `0` Off, `1` On (disabled when LDAC is on) | multipoint |
| Device Settings | LDAC | `0029` / `1029` (notify `2020`) | `0` Off, `1` On (disables Dual-Device & Head Tracking; restarts earbuds) | ldac |
| Device Settings | Volume Balance | `0026` / `1026` | `0..11` integer steps | lr_balance |
| Device Settings | Firmware Version | `0001` / — | 3 bytes (`x.y.z`) or 6 bytes (`left`, `right`) | all |
| Ear Fit Test | Ear Fit Test | — / `102D`, `102E` (notify `2027`) | Pre-start, start, and 1 or 2 byte fit result | eartune |
