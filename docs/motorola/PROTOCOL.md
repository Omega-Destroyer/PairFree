# Motorola — protocol

## 1. Transport

Moto Buds uses Bluetooth LE. The handshake runs on the characteristic `fc9d9ff0-4899-11ee-be56-0242ac120002`; after the session is ready, framed PDUs use the app's command and notification characteristics.

The model id comes from the advertisement. `ModelRegistry` accepts only `0x1A2901`, `0x1A2B01`, `0x1A2B02` and `0x1A2D01`; the anti-spoofing key for each is in the app and is not reproduced here.

## 2. MIPP handshake

| Step | Direction | Bytes |
|---|---|---|
| 1 | buds → app | `01 01 01` |
| 2 | app → buds | `02 40` + 64-byte uncompressed EC public key (X || Y) |
| 3 | buds → app | `03 01 00` |
| 4 | buds → app | `04 10` + 16-byte AES/ECB/NoPadding ciphertext |
| 5 | app → buds | `04 10` + 16-byte ciphertext |
| 6 | buds → app | `05 00` |
| 7 | app → buds | `05 00` |

Step 4 decrypts with the ECDH shared secret. The plaintext is the 6-byte buds MAC followed by ten zero bytes. The app checks the MAC, then sends the inverted MAC plus ten random bytes, encrypted with the same key. Step 6 confirms the session.

## 3. Frame

```
HEAD | length u16 LE | opcode u16 BE | type u8 | result u8 | payload length u16 LE | sequence u16 LE | payload | CRC32 u32 LE | TAIL
```

- `HEAD` is ASCII `HEAD`; `TAIL` is ASCII `TAIL`.
- `length` is the number of bytes after it and before the CRC: opcode 2 + type 1 + result 1 + payload length 2 + sequence 2 + payload.
- `opcode` is big-endian.
- `payload length` and `sequence` are little-endian.
- `CRC32` is the standard reflected CRC-32 (polynomial `EDB88320`, init `FFFFFFFF`, final xor `FFFFFFFF`) over `HEAD + length + body`, stored little-endian.

### 3.1 PDU types

| Value | Meaning |
|---|---|
| 0 | command, no ack |
| 32 | response, no ack |
| 64 | notification, no ack |
| 128 | command, ack |
| 160 | response, ack |
| 192 | notification, ack |

### 3.2 Result

`0` success; `1` feature not supported; `2` command not supported. The app's `PDU.toString` names these.

## 4. Opcodes

The full table is in `BudsPacket.PDU.g`. The groups are:

| Range | Group |
|---|---|
| 0–12 | identity, version, hardware, battery, name, colour |
| 256–262 | toggle configs and demo |
| 512–527 | ANC, adaptation, ear canal, danger detection, max volume, voice boost, conversation awareness |
| 768–800 | EQ, spatial audio, hi-res, game mode, volume boost, auto volume, case recording, bass enhancement, leakage |
| 1024–1040 | fit, in-ear, find, dual connection, LE Audio, in-case |
| 1280–1283 | time and checkpoint |
| 1536–1537 | FMD values |
| 1792–1794 | log collection |
| 2560–2562 | audio sharing |

Every get has a matching set and a change notification in the same group.

## 5. Config type to opcode

`PduParser.g` maps `BudsConfigType` to opcodes. The important ones:

| Config | Get | Set |
|---|---|---|
| ANC | 512 | 513 |
| EQ state | 768 | — |
| EQ set | 770 | 771 |
| In-ear detection | 1026 | 1027 |
| Dual connection | 1030 | 1031 |
| Spatial audio | 778 | 779 |
| Hi-res | 780 | 781 |
| Game mode | 782 | 783 |
| Volume boost | 787 | 788 |
| Auto volume | 790 | 791 |
| Bass enhancement | 796 | 797 |
| Conversation awareness | 529 | 530 |
| Danger detection | 520 | 521 |
| Max volume protection | 523 | 524 |
| Boost voice strongly | 526 | 527 |
| LE Audio | 1034 | 1035 |

## 6. Worked frames

### 6.1 Get battery

`HEAD`, length `0008`, opcode `0005`, type `80`, result `00`, payload length `0000`, sequence `0000`, then CRC and `TAIL`.

### 6.2 Get ANC

`HEAD`, length `0008`, opcode `0200`, type `80`, result `00`, payload length `0000`, sequence `0000`, then CRC and `TAIL`.

### 6.3 Set ANC to Noise Cancellation, type None

Payload `02 01`: mode 2, type 1. Length `000A`.

### 6.4 Set EQ to Bass boost

Payload `02`: EQ set 2. Length `0009`.

### 6.5 Battery response

Opcode `0005`, type `20` (response, no ack), result `00`, payload length `0003`, sequence `0000`, payload `64 64 32`.

The exact hex of every vector is in `vectors.json`.

## 7. Encryption

The session key is ECDH over the curve the app's `AndroidCryptoKit` uses, then `AES/ECB/NoPadding`. The app uses the key only for the handshake MAC exchange. The framed PDUs in this package are not encrypted by that layer; they are protected by the session and the CRC.
