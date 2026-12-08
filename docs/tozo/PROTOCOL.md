# TOZO BLE Protocol (`tozo-ble-v1`)

## 1. Transport

- **Primary Transport:** Bluetooth LE GATT (`com.tozo.ble.manage.BleManagerImpl`).
- **MTU & Pacing:** Requests `MTU = 512` (`BleConstants.REQUEST_MTU`), max sub-packet size `170` bytes, `300 ms` standard BLE wait timeout, `10,000 ms` command timeout, up to `3` reconnect attempts (`BleConstants`).
- **Characteristic Discovery (`onServicesDiscovered`):** Iterates all GATT services and characteristics and matches by lowercase UUID substring:
  - **Control Service (Recorded on `TOZO AeroSound6 Pro` `0D0E`):** `00004d45-0000-1000-8000-00805f9b34fb` (Charging Case `0D09` uses `000001ff-3c17-d293-8e48-14fe2e4da212`).
  - **Write (`b611`):** `writeCharacteristicUUID` (Write Without Response, `writeType = 1`). Recorded on `TOZO AeroSound6 Pro`: `0000b611-0000-1000-8000-00805f9b34fb`.
  - **Notify (`b612`):** `readCharacteristicUUID` (enables notification + writes `0x0001` to CCCD `00002902-0000-1000-8000-00805f9b34fb`). Recorded on `TOZO AeroSound6 Pro`: `0000b612-0000-1000-8000-00805f9b34fb`.
  - **OTA Service / Characteristics (Never send):** Service `00007033-0000-1000-8000-00805f9b34fb` (earbuds) or `000001ff-3c17-d293-8e48-14fe2e4da212` (case), characteristics `0000b511-0000-1000-8000-00805f9b34fb` (write) / `0000b512-0000-1000-8000-00805f9b34fb` (notify).
- **Legacy Chip Paths (`TOZOBleControlImpl.getOrCreateBleManager`):**
  - `protocol == 0` (or `is_uniform_accord == 2`): Unified TOZO BLE (`BleManagerImpl`).
  - `protocol == 1`: Airoha SDK (`AirohaBlemanager` / `HeadsetAirohaControl`).
  - `protocol == 2`: JuXin SDK (`JuXinBlemanager` / `HeadsetJuxinControl`).

## 2. Frame Format (`DataEncoderImpl`)

All unified TOZO BLE packets use the following frame layout:

| Offset | Size | Field | Description |
|---|---|---|---|
| `0` | 1 byte | `cmd0` | Direction/domain: `0x00` = Read (`GET_*`), `0x10` = Write (`SET_*`), `0x20` = Notification (`DEVICE_*` / `NOTIFY_*`). Charging-case commands use `0x01`, `0x11`, `0x21`. |
| `1` | 1 byte | `cmd1` | Command identifier (e.g., `0x02` = battery, `0x03` = button config, `0x04` = ANC, `0x0B` = 10-band EQ). |
| `2` | 1 byte | `length` | Payload length `N` in bytes (`0..255`). |
| `3` | `N` bytes | `payload` | Command-specific payload bytes. |
| `3 + N` | 1 byte | `checksum` | `sum(payload[0..N-1]) & 0xFF` (8-bit sum of payload bytes only; `0x00` when `N = 0`). |

## 3. Worked Examples

1. **Read Battery Level (`00 02`):**
   - `cmd0 = 0x00`, `cmd1 = 0x02`, `length = 0x00`, `payload = []`, `checksum = 0x00`
   - Frame: `00 02 00 00`
2. **Enable ANC (`10 04`):**
   - `cmd0 = 0x10`, `cmd1 = 0x04`, `length = 0x01`, `payload = [0x01]`, `checksum = 0x01`
   - Frame: `10 04 01 01 01`
3. **Set Custom ANC Level to 5 (`10 0F`):**
   - `AncConvertAdapter.setGain(TOZO, 5)` -> `5 * 2 = 10` (`0x0A`)
   - `cmd0 = 0x10`, `cmd1 = 0x0F`, `length = 0x01`, `payload = [0x0A]`, `checksum = 0x0A`
   - Frame: `10 0F 01 0A 0A`
