# EPOS — protocol

## 1. Transport

EPOS Connect uses Bluetooth Classic SPP. `supported_devices.json` marks every product `"bluetoothMode": "SPP"`, and `SystemBluetooth` opens an RFCOMM socket with `createRfcommSocketToServiceRecord`.

The app tries this service list in order:

1. `A2129FF3-081B-4C45-8AFE-469D9C4842EB`
2. `63331379-23C1-11E5-B696-FEFF819CDC9F`
3. `1ddce62a-ecb1-4455-8153-0743c87aec9f`
4. `63331339-23C1-11E5-B696-FEFF819CDC9F`
5. `63331337-23C1-11E5-B696-FEFF819CDC9F`
6. `633319E8-23C1-11E5-B696-FEFF819CDC9F`
7. `633319E8-23C1-11E5-B696-FEFF819CDC9E`
8. `9fec7ac8-4307-5381-5544-b1ec2ae6dc1d`
9. `63331358-23C1-11E5-B696-FEFF819CDC9F`
10. `2BEEA05B-1879-4BB4-8A2F-72641F82420B`

The first service that accepts the socket is used. The read thread passes every chunk to `CommunicationBridge.handledData`; the native `srcCore::SPPFramer` cuts frames.

## 2. Native channel

`libsrcp-lib.so` exposes `DeviceCommunication`:

- `openChannel(deviceId, "{\"protocolType\":1,\"useDelimiter\":false}", transport)`
- `registerCommandListener(deviceId, listener)`
- `sendCommand(json)` and `handleData(bytes, length)`

The native classes that do the work are `srcCore::SPPFramer`, `srcCore::GaiaChannel`, `srcCore::GaiaDatagram`, `srcCore::GaiaEventsChannel`, `srcCore::NautilusChannel`, `srcCore::ElmarChannel` and `GaiaConverter`. `GaiaChannel` is the GAIA path used by the products in this package.

## 3. GAIA frame

The frame shape is the GAIA v1 shape used by Sennheiser and Beyerdynamic:

```
FF | 01 | flags | length | vendor u16 | command u16 | payload
```

- `flags` is `00`; the native framer also knows `useDelimiter=false`.
- `length` counts the payload.
- `vendor` is `000A` in the worked frames. The value comes from the GAIA channel; confirm it from a capture.
- A response has bit 15 set in the command and its first payload byte is the status.

## 4. Command ids

The Java `Commands` class returns these ids to the native bridge. They are the command's low 16 bits in the GAIA header.

| Id | Name | Direction |
|---|---|---|
| 24 | get noise-cancellation state | read |
| 25 | set noise-cancellation state | write |
| 106 | get software version | read |
| 132 | set sound preset | write |
| 134 | get sound preset | read |
| 136 | set sidetone | write |
| 138 | get sidetone gain | read |
| 144 | set call enhancement | write |
| 146 | get call enhancement | read |
| 170 | proximity mode | read/write |
| 174 | get battery voltage | read |
| 176 | get charging status | read |
| 180 | enable battery events | write |
| 184 | set audio prompt mode | write |
| 186 | get audio prompt mode | read |
| 188 | set voice prompt language | write |
| 190 | get voice prompt language | read |
| 353 | set multipoint mode | write |
| 355 | get multipoint mode | read |
| 600 | set voice assistant mode | write |
| 602 | get voice assistant mode | read |
| 787 | old sidetone query | read |
| 814 | paired-device index | read |

The app's setting enum (`p112z2.EnumC0469m`) names the same features: SmartPause, CallEnhancement, SideTone, VoicePromptLanguages, AudioLimiter, ToneAndVoicePrompts, VoiceAssistant, Multipoint, NoiseCancellationValue, AutoPowerOff, BatteryPercentage, ChargingState, SoundPreset, NoiseCancellationState, ModeEx, AdjustableAncLevel, AdaptiveANCStatus, DisableHearThroughInCallStatus, BoomArmSide, Normalizer, MediaMode, BusyLight and FactoryReset.

## 5. Worked frames

### 5.1 Get ANC state

```
FF 01 00 04 00 0A 00 18
```

Command `0018` = 24, no payload.

### 5.2 Set ANC off

```
FF 01 00 05 00 0A 00 19 00
```

Command `0019` = 25, payload `00`.

### 5.3 Get firmware

```
FF 01 00 04 00 0A 00 6A
```

Command `006A` = 106.

### 5.4 Set sound preset Neutral

```
FF 01 00 05 00 0A 00 84 00
```

Command `0084` = 132, payload `00`.

### 5.5 Get battery voltage

```
FF 01 00 04 00 0A 00 AE
```

Command `00AE` = 174.

### 5.6 Get charging status

```
FF 01 00 04 00 0A 00 B0
```

Command `00B0` = 176.

### 5.7 Set sidetone 50

```
FF 01 00 05 00 0A 00 88 32
```

Command `0088` = 136, payload `32` = 50.

### 5.8 ANC state response

```
FF 01 00 06 00 0A 80 18 00 00
```

Command `8018` = response to 24; status `00`; state `00`.

## 6. Checksums

There is no checksum in the GAIA frame. The native `SPPFramer` uses the length byte and the `FF` start byte.
