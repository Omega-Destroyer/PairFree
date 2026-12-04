# Settings rows: where the words live

Owner, 2026-12-04. A brand's settings rows (the groups, rows, options, levels and buttons its session builds) get their words, confirmations and behaviours from **data**, not from a screen file: `data/<brand>/rows.json`. One lookup, `RowWords` (`android/core`, package `rows`), serves the Android screens, Windows and Linux, so adding a vendor edits no shared UI file.

## How it fits together

```
sessions (android/protocol)      emit Setting rows keyed by strings ("dell_auto_off")
data/<brand>/rows.json           which string names each row, option, group, button; what is confirmed; levels; links; tones
tools/gen_brand_rows.py          writes rows/<Class>Rows.kt per brand (names only) and the generated "Brand rows" section of values/strings.xml
BrandSpec.rows / .rowFormat      the brand's own file hands its data (and, for keys built from numbers or reported text, its formatter) to the app
Rows.words (RowWords)            the one lookup: title, note, group, option, level, action text, confirmations, links, text entry, behaviours
ui/RowText.kt (Android)          turns a chosen Word into text in the app's language (getIdentifier; res/raw/keep.xml keeps the strings)
desktop SettingWords (shell)     the same, through the desktop's string table
```

The **words stay in `values/strings.xml`** (translators work from it, `values-<code>/strings.xml`). `rows.json` holds only names of entries and the rules that pick them. A string a brand needs that does not exist yet goes in its `strings` map (English only); the generator writes it into the generated "Brand rows" section of `values/strings.xml`, which translators edit like any other text.

Android's screens and the desktop apps agree because there is one lookup: what Android shows, Windows and Linux show (the desktop's own wording for a computer is still `desktop/strings/<language>.xml`, by string name). The only Android-only step is `signed()` (the left-to-right mark before a sign), applied to `Signed` arguments.

## rows.json

See the header of `tools/gen_brand_rows.py` for the full list. In short:

| Section | What it says |
|---|---|
| `titles`, `notes`, `groups`, `group_notes`, `action_start`, `action_stop` | key to a **spec** |
| `title_prefixes`, `action_start_prefixes`, `action_stop_prefixes` | the same for every key that starts with the prefix (the longest wins) |
| `options`, `option_keys`, `option_prefixes`, `option_any` | option tables: a row's key (or prefix) names a table; the table maps each option to specs; `*` is the words of any other option, `#` of any other number, `@any` says the words every row shares come first. `option_any` (in `data/shared`) holds those shared words |
| `levels`, `level_prefixes` | how a slider's value is written: `scaled`, `balance`, `format`, `half_db`, `tenths`, `signed`, `tone5`; `origin` starts the slider from its middle |
| `confirm` | `choices` (the question and button when an option is picked; the body can name the option with `{o}`), `actions` and `action_prefixes` (the question; `only_when_inactive` asks to start, not to stop), `harmless` (a confirmed action that loses nothing) |
| `information_words`, `information_word_prefixes` | Information rows whose value is an option name shown in words |
| `links`, `text_dialogs`, `behaviours` | actions that open a page; a text entry's hint, button and starting value; `fit_tone` / `find_tone` (the phone plays a sound while the action runs) and `information_pair` |

A **spec** is the name of a string, `name(args)`, `=text` (a text that is not translated, such as a codec name), `{o}`, `{H}`, `{hz}`, `{last}`, `{title}` or `{last:0=a;*=b}`. Arguments: `{o}`, `{n}`, `{n+1}`, `{tail}`, `{tail+1}`, `{last}`, `@name` (another string's words), numbers. `RowData.kt` documents each.

A row whose key is built from numbers or from text the earbuds report in a way no table can say (Baseus' gesture rows, Sony's titles from the device, Jabra's hashed keys) gets a `RowFormatter` in the brand's own file (`brands/RowFormats.kt`), handed over by the brand spec's `rowFormat`. It is the brand's code, not a shared file.

## Adding a brand

`python tools/new_brand.py ...` makes `data/<brand>/rows.json`, the brand's `override val rows` line and the generated `rows/<Class>Rows.kt`. Fill in `rows.json`, run `python tools/gen_brand_rows.py`. `tools/test_brand_rows.py` fails when a generated file is stale, when a shared screen file names a brand's keys, when a brand's rows.json is not registered by its spec, or when a title is a text of its own instead of a string.

## The golden snapshot

`android/core/src/test/resources/rows/rows_golden.tsv` is what the lookups said for every candidate key and option (`keys.txt`, `options.txt`) when the tables still lived in `SettingRows.kt`. `RowWordsGoldenTest` checks the lookup against it and `RowBehavioursTest` checks the confirmations, links, tones and levels. Lines: `T` title, `N` note, `G`/`GN` group title and note, `AS`/`AP` action labels, `L` level (`value/max`), `O` option label, `OB` the option labels no key is needed for, `OD` the template one key gives to most options (`{o}` the option itself, `{H}` humanised). A new brand is not in the snapshot: its rows are born in `rows.json`. Rewrite the file only for a reviewed change: `gradlew :core:test -PgoldenWrite=1`.

## History

Before 2026-12-04 `ui/SettingRows.kt` held about 2,000 lines of per-brand tables, and the desktop copied the file by `tools/gen_setting_words.py` (and had drifted: the confirmations of JBL's smart case, Soundcore's neck and Hear ID, the Baseus alarm and tip reset bodies, the Information rows in words, Tile's link were missing or different). Moving the tables into data fixed the desktop to Android's behaviour: those confirmations now exist on Windows and Linux, and Baseus' alarm delete asks its own question on Android too (it asked the restart question by mistake). `tools/migrate_rows.py`, `derive_option_tables.py`, `strip_option_arms.py` and `finish_rows.py` did the move once (see the git history).
