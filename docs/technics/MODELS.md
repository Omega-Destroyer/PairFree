# Technics models in Audio Connect 5.0.1

The APK maps 32 regional IDs to nine retail models. The table comes from `DeviceMmiConstants`, `Constants.getUnitVersion`, and the dispatch in `DeviceManager.createDeviceMmi`. PairFree generates its catalogue from [devices.json](../../data/technics/devices.json). IDs below are hex, expressed as numbers. They are sent low byte first.

| Model | IDs | Generation | Form | Noise | EQ slots and bands |
| --- | --- | --- | --- | --- | --- |
| EAH-AZ70W | 10, 13, 14 | 1 | Earbuds | ANC, ambient | 1 custom slot, 5 bands, ±12 dB |
| EAH-A800 | 41, 42 | 2 | Headphones | ANC, ambient | 1 custom slot, 5 bands, ±10 dB |
| EAH-AZ60 | 50–53 | 2 | Earbuds | ANC, ambient | 1 custom slot, 5 bands, ±10 dB |
| EAH-AZ40 | 60–63 | 2 | Earbuds | Ambient | 1 custom slot, 5 bands, ±10 dB |
| EAH-AZ80 | 70–73 | 3 | Earbuds | ANC, ambient | 1 custom slot, 5 bands, ±10 dB |
| EAH-AZ60M2 | 80–83 | 3 | Earbuds | ANC, ambient | 1 custom slot, 5 bands, ±10 dB |
| EAH-AZ40M2 | 90–93 | 3 | Earbuds | ANC, ambient | 1 custom slot, 5 bands, ±10 dB |
| EAH-AZ100 | A0–A3 | 4 | Earbuds | ANC, ambient, adaptive | 3 custom slots, 8 bands, ±10 dB |
| EAH-A1000 | C0–C2 | 5 | Headphones | ANC, ambient, adaptive | 3 custom slots, 8 bands, ±10 dB |

Generation 1 has the legacy Airoha Android SDK. Generation 2 switches to the newer SDK. Generation 3 adds triple multipoint, Direct mode and SUPER BASS+. Generation 4 adds spatial audio and head tracking, the expanded EQ, and LE Audio when the firmware advertises it. Generation 5 adds A1000-specific balance and connected-device management. Wear detection is advertised on A800, AZ80, AZ60M2, AZ100 and A1000. The fit test is for AZ80, AZ60M2 and AZ100.

The supported-product history through AZ100 is listed in the official help. The A1000 has its own product page. [Audio Connect product FAQ](https://jp.technics.com/support/downloads/TWS/oi/gb/en/5/pages/id_oi01_955.html) [EAH-A1000 product page](https://us.technics.com/products/noise-cancelling-headphones-a1000)

The table describes the vendor features. [PairFree coverage and model validation](../devices/technics.md) [Settings and outstanding work](SETTINGS.md)
