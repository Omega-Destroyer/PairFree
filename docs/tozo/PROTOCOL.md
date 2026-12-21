# TOZO BLE Protocol (`tozo-ble-v1`)

## 1. Transport

- **Primary Transport:** Bluetooth LE GATT (`com.tozo.ble.manage.BleManagerImpl`).
- **MTU & Pacing:** Requests `MTU = 512` (`BleConstants.REQUEST_MTU`), max sub-packet size `170` bytes, `300 ms` standard BLE wait timeout, `10,000 ms` command timeout, up to `3` reconnect attempts (`BleConstants`).
- **Characteristic Discovery (`onServicesDiscovered`):** Iterates all GATT services and characteristics and matches by lowercase UUID substring:
  - **Control Service (Recorded on `TOZO AeroSound6 Pro` `0D0E`):** `00004d45-0000-1000-8000-00805f9b34fb` (Charging Case `0D09` uses `000001ff-3c17-d293-8e48-14fe2e4da212`).
  - **Write (`b611`):** `writeCharacteristicUUID` (Write Without Response **only**, `properties = 4`, `writeType = 1`). Recorded on `TOZO AeroSound6 Pro`: `0000b611-0000-1000-8000-00805f9b34fb`.
  - **Notify (`b612`):** `readCharacteristicUUID` (enables notification + writes `0x0001` to CCCD `00002902-0000-1000-8000-00805f9b34fb`). Recorded on `TOZO AeroSound6 Pro`: `0000b612-0000-1000-8000-00805f9b34fb`.
  - **Android 13 BLE GATT Handshake (`BleManagerImpl`):** Call `discoverServices()` immediately on `STATE_CONNECTED` (`discoverFirst`), wait **`500 ms`** inside `onServicesDiscovered` (`BleManagerImpl$gattCallback$1$onServicesDiscovered$2`) before calling `requestMtu(512)` so any peer-initiated MTU exchange settles first, and enable notifications / write CCCD (`0x2902`) inside `onMtuChanged` without multi-second pre-connect or pre-discovery sleeps. Retry transient status `133` disconnects.
  - **Smart Charging Case Relay & Latency (`0D09`):** The charging case does not store EQ curves. When case screen controls change earbud settings, the case notifies `21 01` (`CB_REQUEST_APP_FORWARD_DATA_TO_EARBUD`) so the app forwards them via `10 21` (`APP_FORWARD_CB_DATA_TO_EARBUDS`); reverse forwarding uses `20 18` -> `11 0A`. Live `0D09` recordings show read replies (`01 01`–`01 07`) take `1.5–2.9 s`, and `11 0B` sends no ACK.
  - **OTA Service / Characteristics (Never send):** Service `00007033-0000-1000-8000-00805f9b34fb` (earbuds) or `000001ff-3c17-d293-8e48-14fe2e4da212` (case), characteristics `0000b511-0000-1000-8000-00805f9b34fb` (write) / `0000b512-0000-1000-8000-00805f9b34fb` (notify).
- **Live Code Secondary Transports (`TOZOBleControlImpl.getOrCreateBleManager`):**
  All three managers below are **live code** instantiated at runtime by `TOZOBleControlImpl.getOrCreateBleManager(device)` based on `device.getProtocol()`:
  - `protocol == 0` (or `is_uniform_accord == 2`): Unified TOZO BLE (`BleManagerImpl`, documented above).
  - `unknown` in `routing.json`: Models whose runtime protocol (`0=tozo-ble-v1`, `1=airoha`, `2=juxin`) comes from `TozoHttp.getDeviceListV4` and has not yet been recorded on hardware.
  - `protocol == 1`: **Airoha SDK (`AirohaBlemanager` / `HeadsetAirohaControl`)** — uses Classic Bluetooth SPP (`ConnectionProtocol.PROTOCOL_SPP`) with UUID `00000000-0000-0000-0099-AABBCCDDEEFF` (`UuidTable.AIROHA_SPP_UUID`). `HeadsetAirohaControl` translates TOZO UI entities (`HeadsetDataEncoder`) into `com.airoha.sdk` RACE/API calls (ANC, EQ, touch, game mode, battery, firmware version).
  - `protocol == 2`: **JuXin SDK (`JuXinBlemanager` / `HeadsetJuxinControl`)** — uses BLE GATT (`com.ble.BleController`) with Service `0000faa0-0000-1000-8000-00805f9b34fb`, Write `0000faa1-0000-1000-8000-00805f9b34fb`, and Notify `0000faa2-0000-1000-8000-00805f9b34fb` (CCCD `00002902-...`). `HeadsetJuxinControl` delegates wire framing to `com.chuangyi.lib.bo.BleInterface`:
    - **JuXin Frame Format:** Requests start with `0xAA` and responses start with `0xA5`: `[0xAA/0xA5, cmd, len, payload..., checksum]` where `checksum = sum(all preceding bytes) & 0xFF` (`HexString.makeChecksum`). Notifications may bundle multiple consecutive frames in one BLE packet.
    - **JuXin Opcodes (`BleInterface`):** `0x12` gameSet, `0x14`/`0x15` battery, `0x16` connectStatus notify, `0x17` deviceInfo, `0x18` connectStatus, `0x19` gameGet, `0x38` buttonSetting, `0x39` buttonGet, `0x41` eqSet (80-byte payload: 10 bands × 4 LE16 `[freqHz, round(gainDb*10)+120, round(q*10), filterType=1]`), `0x42` eqGet, `0x66` hardwareVersion, `0x70`/`0x71` ancModelSet/Get, `0x72`/`0x73` ancDenoiseLevelSet/Get, `0x74`/`0x75` ancDenoiseDepthSet/Get. **Never send** JuXin OTA opcodes `0x67`, `0x68`, `0x69`.

## 2. Frame Format (`DataEncoderImpl`)

All unified TOZO BLE packets use the following frame layout:

| Offset | Size | Field | Description |
|---|---|---|---|
| `0` | 1 byte | `cmd0` | Direction/domain: `0x00` = Read (`GET_*`), `0x10` = Write (`SET_*`), `0x20` = Notification (`DEVICE_*` / `NOTIFY_*`). Charging-case commands use `0x01`, `0x11`, `0x21`. |
| `1` | 1 byte | `cmd1` | Command identifier (e.g., `0x02` = battery, `0x03` = button config, `0x04` = ANC, `0x0B` = 10-band EQ). |
| `2` | 1 byte | `length` | Payload length `N` in bytes (`0..255`). |
| `3` | `N` bytes | `payload` | Command-specific payload bytes. |
| `3 + N` | 1 byte | `checksum` | `sum(payload[0..N-1]) & 0xFF` (8-bit sum of payload bytes only; `0x00` when `N = 0`). |

> **Implementation note (`DataEncoderImpl.decode`):** The Android app reads `byte b3 = rawData[2];` as a signed byte (`-128..127`) without masking. PairFree implementations should mask `rawData[2] & 0xFF` to handle payloads of `128..255` bytes safely.

## 3. Worked Examples

1. **Read Battery Level (`00 02`):**
   - `cmd0 = 0x00`, `cmd1 = 0x02`, `length = 0x00`, `payload = []`, `checksum = 0x00`
   - Frame: `00 02 00 00`
2. **Enable ANC (`10 04`) / Normal Mode (`10 04 00`):**
   - `cmd0 = 0x10`, `cmd1 = 0x04`, `length = 0x01`, `payload = [0x01]` (ANC On) or `[0x00]` (Normal Mode / ANC Off)
   - Frame: `10 04 01 01 01` (ANC On), `10 04 01 00 00` (Normal Mode)
3. **Set Custom ANC Level to 5 (`10 0F`):**
   - `AncConvertAdapter.setGain(TOZO, 5)` -> `5 * 2 = 10` (`0x0A`) (note: `X1` uses `|level * 2 - 22|` and `AIROHA` uses `level * 2 - 22`)
   - `cmd0 = 0x10`, `cmd1 = 0x0F`, `length = 0x01`, `payload = [0x0A]`, `checksum = 0x0A`
   - Frame: `10 0F 01 0A 0A`
