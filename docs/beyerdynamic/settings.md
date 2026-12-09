# Beyerdynamic — settings

The labels are the English strings in MIY 2.10.0.1928 and the names in the BHP protobuf.

| Screen | Control | Kind | Values / range | Wire |
|---|---|---|---|---|
| Home | Battery | info | percentage and charging state | BHP status 21 |
| About | Firmware version | info | string | BHP version 0; GAIA v1 `0300` |
| Sound | ANC | choice | Off, Transparent, On | BHP settings field 13 (BHP models only; the legacy models have no ANC property) |
| Sound | Equalizer | choice | Original, Bass boost, Warm, Smooth treble, V shape, Speech, HiFi | BHP settings field 10; legacy property 13 |
| Sound | Configuration | eq | custom curve | BHP EQ 26/27 |
| Settings | Multipoint | choice | Singlepoint, Multipoint, Barge-in | BHP settings field 21 |
| Settings | Sidetone | toggle | Off, On | BHP settings field 9 |
| Settings | Enhancement mode | toggle | Off, On | BHP settings field 12 |
| Settings | Gaming mode | toggle | Off, On | BHP settings field 14 |
| Settings | Auto pause | toggle | Auto-pause on, Auto-pause off | BHP settings field 22 |
| Settings | LED brightness | level | 0–9 | BHP settings field 3 |
| Settings | Voice prompts | toggle | Off, On | BHP settings field 4 |
| Settings | Voice prompt language | choice | slot 0, slot 1 | BHP settings field 2 |
| Touch | Touch patterns | gesture map | app's touch table | BHP 22–24 |
| Sound personalization | Mimi | toggle | Off, On | BHP settings field 7 |
| Sound personalization | Intensity | level | 0–100 | BHP settings field 6 |

## Value tables

### ANC mode

| Raw | Label |
|---|---|
| 0 | Off |
| 1 | Transparent |
| 2 | On |

The protobuf enum is `MODE_OFF`, `MODE_TRANSPARENCY`, `MODE_ANC`.

### Equalizer bank

| Raw | Label |
|---|---|
| 0 | Original |
| 1 | Bass boost |
| 2 | Warm |
| 3 | Smooth treble |
| 4 | V shape |
| 5 | Speech |
| 6 | HiFi |

The app's string table calls bank 6 "Brilliance" and its detail line "HiFi enhancement".

### Multipoint

| Raw | Label |
|---|---|
| 0 | Singlepoint |
| 1 | Multipoint |
| 2 | Barge-in |

### LED dimming

`LEVEL_0` to `LEVEL_9`; the UI presents ten brightness steps.

## What each screen sends

- **Sound** reads BHP settings (command 2), changes field 13 or 10, and writes the changed fields (command 3).
- **Configuration** reads the custom EQ (command 26) and writes it back (command 27).
- **Settings** reads BHP settings and writes only the field the user changed.
- **Touch** reads the input-pattern metadata (22), then the pattern table (23), and writes one chunk (24).
- **About** reads BHP version info (0); legacy products answer GAIA v1 `0300`.

## Legacy products

Amiron wireless, Aventho wireless and Lagoon ANC use the legacy property protocol over plain RFCOMM `00001101-0000-1000-8000-00805F9B34FB`. Their capabilities come from `assets/capabilities.json`.

The legacy equalizer is property 13, a 3-byte payload whose third byte holds `enabled << 3 | preset`:

| Raw | Label |
|---|---|
| 0 | Original |
| 1 | Bass boost |
| 2 | Warm |
| 3 | Smooth treble |
| 4 | V shape |
| 5 | Speech |

`assets/capabilities.json` has no `AncMode` entry for Amiron, Aventho or Lagoon ANC, and `LegacyProperty.Companion.invoke` throws for `BdProperty.AncMode`; the app has no legacy ANC write for these three.

Blue BYRD (2nd generation), Blue BYRD ANC (2nd generation), Xelento wireless (2nd generation) and Free BYRD use the BHP route, not the legacy property route.
