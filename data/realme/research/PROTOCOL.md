# realme OPOv1 and legacy transport

## Live transports

The app has a live classic Bluetooth RFCOMM/SPP path. The primary OPOv1 service UUID is `0000079A-D102-11E1-9B23-00025B00A5A5`. The app also declares a standard SPP UUID `00001101-0000-1000-8000-00805F9B34FB` for a legacy branch and a GATT implementation with the OPOv1 service UUID plus write `0100079A-D102-11E1-9B23-00025B00A5A5` and notify `0200079A-D102-11E1-9B23-00025B00A5A5`. The exact model/firmware predicate that chooses each path was not fully recovered.

The legacy branch is instantiated in `LDHeadsetManagerImpl` and uses Airoha-side helpers and settings managers. Its exact RACE/command layout is not complete in this pass and is separate from OPOv1.

## OPOv1 inner packet

```text
command id u16 little-endian | sequence u8 | payload length u16 little-endian | payload
```

A request with command `0100`, sequence 0 and no payload is:

```text
00 01 00 00 00
```

The response command is the request command with bit 15 set. Packet matching combines the masked command and sequence.

## OPOv1 outer wrapper

```text
AA | remaining length (7-bit little-endian varint) | control | reserved | inner packet
```

Low control bits `0` mean an unfragmented packet. Fragmented data uses extra framing; `3` ends a logical packet. The app reassembles MTU chunks and logical fragments and does not append a wrapper checksum.

## Pacing and opening

`PollCommandManager` sends capabilities, MTU, vendor id, product id, protocol version, firmware/version list and battery reads. The app reads capability and product id data before enabling settings. The MTU request uses 512 (wire `00 02`) and the vendor id exchange uses 1946 (`09 79` little-endian) on this branch.

## Worked examples

1. Capability read: inner `00 01 00 00 00`; outer `AA 07 00 00 00 01 00 00 00` (analytical, not recorded).
2. Battery read: inner `06 01 00 00 00` if sequence 0 (analytical; `0106` is a read command).
3. Noise write: inner `04 04 00 03 01 01 01` means command 0404, sequence 0, three-byte payload; first ear/type byte, second type and third mode/level come from `SetCommandManager.m45452a`. It is model-dependent and is not a universal ANC byte vector.

## Replies and notifications

The normal reply masks command bit 15 and starts status in its payload; parsers also check exact payload lengths. Notification command 0204 carries pushes registered with 0205 or 0201. The app receives battery, in-ear, noise, feature and status events through these notification paths.
