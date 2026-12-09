# Motorola — open questions

## 1. Model names

- blocked: the APK does not name the four model ids; checked: `ModelRegistry` has `0x1A2901`, `0x1A2B01`, `0x1A2B02` and `0x1A2D01`, and every string says only "Moto Buds".
- blocked: the advertisement field that carries the model id is not decoded; checked: `CommonBluetoothDevice.modelId` and `MippHandshakeHandler` look it up before the handshake.

## 2. Crypto

- blocked: the EC curve and the public-key format are not named in the decompiled code; checked: `AndroidCryptoKit`, `BudsSecurity` and `MippHandshakeHandler` compute the shared secret and use `AES/ECB/NoPadding`.
- blocked: the anti-spoofing keys are model-specific and are not reproduced; checked: `ModelRegistry` stores one key per model id.

## 3. Values

- blocked: the ANC mode and type numbers are inlined by R8; checked: `NoiseConfig` companion names and the `BudsProxy` setter use two bytes.
- blocked: the EQ preset numbers are inlined by R8; checked: `EqualiserConfig` companion names and `PduParser.g` map EQ set to 770/771.
- blocked: the fit-test payload is multi-field; checked: `FitConfig` and opcode 1024.

## 4. Unimplemented groups

- blocked: Moto AI, CrystalTalk, Case Recording, Audio Sharing, LE Audio and Checkpoint have config types but no capture; checked: `BudsConfigType`, `PduParser.g` and `BudsProxy`.
- blocked: firmware update opcodes are not in the PDU table; checked: the OTA path is separate from `BudsProxy` and no OTA opcode is exposed in `BudsPacket`.

## 5. Next capture

- Record the advertisement and the model id.
- Complete the handshake with a known model id and record the exact `02 40` key and the `04 10` exchange.
- Send `HEAD 08 00 00 05 80 00 00 00 00 00` plus CRC and `TAIL`; record the battery reply.
- Change ANC and EQ in the app and record the exact opcodes and payloads.
