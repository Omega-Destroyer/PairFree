# Beyerdynamic virtual Bluetooth testing

PairFree Dev ran on an Android API 37 emulator. Bumble peers registered with the emulator's Bluetooth simulator and paired through Android Settings. Each peer advertised the model's app-derived service and supplied synthetic replies. The captured outbound frames below came from the running PairFree app. Physical firmware acceptance remains unverified; no Beyerdynamic model has been tried on any device yet.

| Model | Exercised in PairFree |
| --- | --- |
| AMIRON ZERO | Custom RFCOMM discovery, left/right/case battery, firmware, five-band preset and custom EQ, and four editable gesture slots. |
| AVENTHO 200 | Vendor GAIA RFCOMM discovery, battery, firmware, device setting reads and ANC-to-transparency write. |
| VERIO 200 | Standard RFCOMM GAIA fallback, battery, firmware, EQ reads and a packed V1 gesture write. |
| Free BYRD | MIY BHP version negotiation, both batteries, firmware, settings and metadata reads, and a gesture write. |
| Amiron wireless | MIY legacy RFCOMM property discovery, battery, firmware, property reads and an EQ preset write. |
| Aventho wireless | MIY legacy BLE fallback, battery and firmware, and a GATT preset write and readback. |

## AMIRON ZERO

- PairFree identified the model from reply `00 = 07`. The Home screen displayed firmware 1.0.5 and three battery values supplied by the fixture.
- Changing the left double press from Play/pause to None sent `FF 04 00 08 2E 50 22 5A 01 00 02 03 21 01 22 02`. The other three assignments kept their original bytes. PairFree followed with `59` for readback.
- Selecting Bass sent `45 06`. Editing the 150 Hz band subsequently sent `47 00 57 00 00 00 00 00 00 00 00`, selected User with `45 05`, then read the bank and curve with `44` and `46`. The signed gain `0x0057` is +1.45 dB. This exchange exposed one-decimal display rounding in PairFree. Both Android and Windows now display gains to two decimal places where needed.

## AVENTHO 200

PairFree opened the GAIA RFCOMM service and identified type `04`. Choosing Transparency sent `FF 03 00 01 2E 50 22 61 01`; the fixture retained the mode for readback. The Controls screen offered no remapping. The current vendor APK stopped at its Google Play launch prompt on this emulator, so this run supplied no vendor-app gesture traffic. A usable vendor APK session or a hardware capture is still needed to identify the AVENTHO 200 mapping.

## VERIO 200

The peer advertised only standard RFCOMM for controls. PairFree opened GAIA, identified type `01`, and decoded the four-byte V1 mapping into eight gesture rows. Setting the left single press to None sent `FF 03 00 04 2E 50 22 5A 10 00 00 00`. The high nibble changed and the other seven assignments kept their original values.

## Free BYRD

PairFree sent the CSR API version request, received a synthetic GAIA v3 version, then read BHP device version and the advertised feature mask. It displayed both earbud batteries, firmware 1.2.3, ANC, and two double-press slots for the fixture's incoming-call state. Changing the left slot to Answer call sent BHP command 24 (hex `18`) with both entries, offset 0, and the commit flag set. The edited action was 6 and the right slot was preserved. PairFree then sent command 23 to read back the mapping.

## Amiron wireless

PairFree discovered the synthetic RFCOMM property table and displayed 87% battery and firmware 1.3.15. Choosing Bass boost wrote `55 00 08 04 00 0D 09 AA` using the table's allocated write ID `04`. It then selected universal property 13 for reading and read it through the assigned read ID `03`. The returned value `09` restored Bass boost on the Sound screen.

## Aventho wireless

PairFree fell back to GATT when the peer offered no control RFCOMM service. It read 88% battery and firmware 1.3.15, then used the vendor's Universal property characteristics. Choosing Warm wrote `00 0D 0A`, followed by the query `00 00 00 0D` and a characteristic read. The peer returned `00 0D 0A` and PairFree showed Warm on the Sound screen.

## Vendor app comparison

MIY 2.10.0.1928 displayed both legacy models in its picker. Selecting Free BYRD sent `FF 01 00 00 00 0A 03 00` followed by the GAIA v3 feature discovery request `FF 03 00 00 00 1D 00 01`. MIY's `GaiaV3FeatureFramework` expects a leading zero for a complete feature list, followed by feature and version byte pairs. The initial fixture sent an empty reply, which stopped the vendor run before the BHP settings screen. This capture verifies MIY's outbound opening requests.
