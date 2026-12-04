# Settings rows without brands in shared files

Owner, 2026-12-04. The words, confirmations and behaviours of a brand's settings rows move out of `android/app/.../ui/SettingRows.kt` into `data/<brand>/rows.json`, read by one lookup (`RowWords`, `android/core`) that Android, Windows and Linux share. Every word stays in `values/strings.xml` (rows.json only names the entries). The aim: adding a vendor edits no shared file.

## Phases and status

| Phase | What | Status |
|---|---|---|
| 0 | Golden snapshot of today's words (`android/core/src/test/resources/rows/rows_golden.tsv`, written by the legacy lookups, checked by `LegacyWordsGoldenTest`) | done |
| 1 | `RowWords`, schema v2 in `tools/gen_brand_rows.py`, `BrandSpec.rows`, resolvers, `keep.xml`, desktop on the same lookup | |
| 2 | Brands moved into `data/<brand>/rows.json` in batches (`"complete": true` per brand) | |
| 3 | Legacy tables, `gen_setting_words.py`, `SettingWords.kt` and the desktop copies deleted | |
| 4 | The other shared lists generated from `data/brands.json` | |

## The golden snapshot

`tools/harvest_row_keys.py` writes the candidate keys and option values (`keys.txt`, `options.txt`) from the protocol sources, the data files and the tables of `SettingRows.kt`; any quoted identifier is a candidate, since only results that differ from "no words known" are kept. `LegacyWordsGoldenTest` runs the desktop's generated copy of the lookups (`SettingWords.kt`, copied by the `legacyWords` Gradle task, with a double of `DesktopStrings` that says the name of the string chosen) and keeps one line per result: `T` title, `N` note, `G` and `GN` group title and note, `AS` and `AP` action labels, `L` level (`value/max`), `O` option label, `OB` the option labels no key is needed for, `OD` the template one key gives to most options (`{o}` is the option itself, `{H}` the option humanised). Jabra's option words are left out: they come from `data/jabra/settings.json`. Rewrite the file only for a reviewed change, with `gradlew :core:test -PgoldenWrite=1`.

Not in the snapshot (checked by unit tests of the new lookup instead): the confirmations, harmless set, links, Information whitelist and level origin, which `SettingGroups` (Compose) holds.
