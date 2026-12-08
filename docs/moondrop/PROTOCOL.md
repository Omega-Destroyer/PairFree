# MOONDROP transports and message formats

## 1. Scope and family boundaries

GAIA v3 is already a family in PairFree (see its sennheiser and fairbuds protocol documents and the sennheiser packet/parser classes). MOONDROP's confirmed namespace is vendor **0x001d**. Reuse only the shared framing concept; do not import another brand's feature map or model assumptions. Airoha coefficients are carried inside MOONDROP's GAIA commands on the normal EQ path; the bundled Airoha SDK's SPP/FOTA connection is separate. Evidence: nf4 constructor/b/c, m06 constructor, ua.a, ix4.w. Status: read.

The speaker/source-control service uses a separate **A5 version-1** format. Do not wrap those messages in GAIA, add a GAIA checksum, or exchange its little-endian scalar encoding with GAIA's big-endian helpers. Evidence: p40, wz6.a/b/c/d, qz6.a/b/c. Status: read.

## 2. Speaker/source BLE transport

| Purpose | UUID | evidence | status |
|---|---|---|---|
| Control service | 9eca0000-7f3a-4f32-9a38-a91b2c6e0100 | p40.a; x30.run | read |
| Write | 9eca0001-7f3a-4f32-9a38-a91b2c6e0100 | p40.b; x30.run; z30.m | read |
| Notify and command replies | 9eca0003-7f3a-4f32-9a38-a91b2c6e0100 | p40.c; x30.run; z30.k | read |
| CCCD | 00002902-0000-1000-8000-00805f9b34fb | p40.d; x30.run | read |

The app explicitly requests an LE GATT connection, discovers the service, enables local notifications and writes the CCCD notification value. It has a 12-second connection timeout. Commands are serialised in a FIFO with one outstanding command; a descriptor operation also holds that queue. The operation timeout is 3 seconds. Writes use Android write type 1 (without response); a matching protocol reply, not a characteristic-write callback, finishes the command. The app matches reply byte 2 against the outstanding command ID, checks/parses the frame, cancels its timer and advances the queue. No arbitrary fixed inter-message sleep is present in z30.m. Evidence: k40.a connection branch; x30.run; z30.e/f/k/m; Const.L_MAX_WAIT_WIFI. Status: read.

The Flutter session explicitly requests capability, current source and volume as initial state; individual calls are exposed as bleSourceGetCapability, bleSourceGetCurrentAudioSource and bleSourceGetDeviceVolume. Initial ordering should be confirmed in a recording before reproducing timing on hardware. Evidence: libapp.so constant pool 0x72678/0x72680/0x72688; native k40.a and z30 methods. Status: read for named calls; inferred for complete session timing.

### Frame layout

| Offset | Width | Meaning | evidence | status |
|---|---|---|---|---|
| 0 | 1 | Magic A5 | wz6.a/b | read |
| 1 | 1 | Version 01 | wz6.a/b | read |
| 2 | 1 | Command or notification ID | wz6.a/b; r20; v20 | read |
| 3 | 1 | Payload length, 0..255 | wz6.a/b | read |
| 4 | length | Payload | wz6.a/b | read |

There is no checksum or trailing terminator in this builder. Parser b requires at least four bytes, validates magic/version and rejects short payloads. It takes exactly the declared payload slice and tolerates bytes after that slice. No multi-notification reassembler is present in z30.k: it passes each characteristic callback value directly to wz6. A partial frame must therefore not be accepted as complete. Evidence: wz6.a/b; z30.k. Status: read.

Replies retain the command ID and prefix the payload with a status byte. Status values are enumerated in commands.json. OK=0; SAME_SOURCE=3 is also treated as a stable result for source switching. Notifications 0x86/0x87/0x88 also begin with status. Unknown notification IDs are retained as raw IDs, not discarded. Evidence: wz6.c/d, p30, k40.g, z30.k. Status: read.

PEQ frequency and revision are unsigned LE16; gain is signed LE16 in 0.01 dB; Q is unsigned LE16 in 0.001 units. Microphone gain fields are signed LE16 in 0.1 dB. The native bridge accepts at most 32 band indices, eight preset IDs and filter IDs 0..7, but the configuration reply must supply the actual point count/preset counts. These are software acceptance bounds, not recommended gain settings. Evidence: qz6, k40.a/j/k, b40.invoke, wz6.d. Status: read.

MM3A firmware 1.2.4 is special: for SET_PEQ_PREGAIN the app preserves the preset byte and sets all subsequent body bytes to zero. If the version cache is absent it obtains firmware first. There is a separate name/version-aware pre-gain override for the GAIA/USB path; do not broaden the BLE equality check to every firmware. Evidence: z30.f; p50.p; uu5 resolveSpvPreGain. Status: read.

BLE EQ commit action0 is applyAndSave, 1 is applyVolatile (current session), 2 is discardStaging. The request carries action:u8 then expectedRevision:LE16; the response carries status, revision:LE16, activePreset, dirty. Preserve revision conflict handling. These meanings are independently named in the Dart enum and explained in the EQ UI; they no longer require guessing or an unknown-action hardware test. Evidence: k40.a; wz6.d; libapp.so @0xaad270/@0xaad330, PP0x58358/0x583a0, Oxb enum objects @0xae36b1/0xae3691/0xae3671. Status: read.

## 3. GAIA framing and negotiation

Classic selection prefers advertised standard SPP 00001101-0000-1000-8000-00805f9b34fb, otherwise advertised GAIA serial 00001107-d102-11e1-9b23-00025b00a5a5, otherwise defaults to SPP. This is the algorithm, not a per-model assignment. Normal GAIA BLE uses service00001100-d102-11e1-9b23-00025b00a5a5, command write00001101, mandatory response/notify00001102 and optional RWCP00001103, all with the same suffix. Write mode is without response. The notification-registration Boolean means mandatory, not indication mode. Evidence: zo4; n15.n; fp4.g; cr0/dr0/er0/qv4; n62.J; n73; qu3.toString; m73; bb2.h. Status: read.

The canonical packet passed to the GAIA vendor parser is:

| Offset | Width | Meaning | evidence | status |
|---|---|---|---|---|
| 0 | 2 | Vendor, big-endian; 001D here | e94.u; nf4.b; u17; confidence detail: emulated for byte writer; read for frame | emulated |
| 2 | 2 | Packed command, big-endian | pz5 constructors; e94.u; nf4.b | read |
| 4 | remaining | Feature payload | e94.u; nf4.b | read |

Command word: bits 15..9 are the seven-bit feature ID, bits 8..7 are type, bits 6..0 are local command ID. Types: 0 command, 1 notification, 2 response, 3 error. A successful v3 response body does not have an implicit extra v2 success byte: feature parsers consume it directly. Errors have a status byte at payload offset zero. Evidence: pz5, h06, nf4.b, sq1 constructor, m06.p. Status: read.

For classic serial the builder prepends FF, negotiated protocol version, flags and payload length to that canonical packet. Length counts the feature payload only, excluding the four vendor/command bytes. Normal packets have a one-byte length; the extension flag (mask 2) switches to a two-byte BE length. Flag mask 1 denotes a checksum, but the app's e94.u sends checksum=false, so there is no checksum byte in its ordinary outgoing path. Version-dependent length caps apply; do not use the legacy boundary at 255 without parser testing. On ordinary LE the rf2 formatter sends canonical vendor/command/body without the classic prefix. The Airoha-selected LE backend is an explicit exception: n73.i adds FF 01 00 followed by canonical-length-minus-four, and m73 removes four incoming bytes. That wrapper is not RACE. Evidence: e94.u; ep5/fp5; gf2; rf2.c; ff2; n73.i; m73; fl7.a. Status: read.

The GAIA protocol is negotiated before installing v3 feature plugins. nf4 only starts its v3 vendor when notified of GAIA version 3. Its temporary BASIC plugin enumerates feature/version pairs, follows the has-more flag using GET_NEXT_FEATURES and registers each plugin's notifications with BASIC command 7. There is a 20 ms pause in plugin installation, not a universal packet pacing rule. Notification registration uses a 2-second timeout. Base v3 plugins have a 10-second default timeout. Basic protocol-parameter operations require BASIC plugin version >=2. Evidence: nf4.c/f; bw1.r/z; kz5.b/F/H; m06.m. Status: read.

Model applicability must be the intersection of a model's metadata and successful runtime feature enumeration. Do not assume ff4's 38 declarations are simultaneously available on any model. The declaration table has gaps at 28 and 37; this research assigns no command to either gap. Evidence: ff4; bw1.z; nf4.f. Status: read.

## 4. Equalizer differences and native verification

A normal GAIA UI band record is seven bytes: BE16 frequency in Hz, BE16 Q times 4096, one filter byte, signed BE16 gain times 60 dB. A configuration read has start/end indices then records; the parser also accepts a four-byte prefix including pre-gain when the received length allows it. The Bluetrum builder emits at most seven records per command-6 chunk with start/end and BE16 pre-gain. Evidence: c06.G/z; qy constructor. Status: read, independently checked builder/parser.

The legacy c06.H builder has DEX-confirmed overlapping offsets. It allocates7*n+2 bytes but writes each frequency at2+2*i, Q at4+2*i, a two-byte filter at6+i, and gain at7+2*i. px4.w calls this builder. These writes overlap rather than following the seven-byte parser stride. Do not silently repair it by guessing, and do not enable that write branch from this research. Evidence: c06.H(II[I[D[I[D)V in the base DEX; px4.w; c06.G; qy. Status: read, cross-checked JADX against apkanalyzer DEX instructions.

Airoha PEQ has an extra coefficient upload path. ua.handleAirohaSetPeq calculates four sets at 44100, 48000, 96000 and 192000 Hz; their element IDs are 1, 2, 6, 9. It sets every band with NativePeq.setPeqPoint, generates coefficients, applies zero rescale, reads short words and destroys the native instance. The supplied filter-type array is forwarded into UI data, but native coefficient calculation in this handler uses setPeqPoint for all bands. Do not assume low/high shelf types change its native math. Evidence: ua.a Airoha PEQ branch; ah4; NativePeq signatures. Status: read.

The packed coefficient container begins with LE16 element count (4), two zero bytes, then for each element: LE16 element ID, LE16 short-word count and that many LE16 words. The app sends preparation command 8 (payload 2C E4), then feature-5 command-6 bodies of exactly 64 bytes: one sequence byte plus up to 63 container bytes, zero-padding the final body. It then sends feature-5 command 7 with UI band data and pre-gain. The command-6 variant must be selected by backend; it is not interchangeable with Bluetrum's band-list body. Evidence: hq5.s; ua.a; ix4.w; k1.w case8. Status: read.

ARM64 emulation verified a one-band 1000 Hz, +3 dB, Q=1 native calculation at all four sample rates with zero return status and 13 short words. The 48 kHz words, serialized in LE order, were:

`01 00 90 6B 00 22 08 9D 00 97 13 5C 00 EC B3 87 00 70 AC 72 00 9C 71 03 00 33`

This is an encoder observation, not a captured device message, preset or firmware block. It is not a complete upload example. Host mathematical hooks may cause least-significant-bit differences from Android libm. Evidence: libnative-peq.so setParam @0x1c364, set_peq_point @0x1de3c, generate_cofe @0x1ed94, change_rescale_cofe @0x21010, get_cofe_count @0x223f8, get_cofe_param @0x22774; ua.a/hq5.s; work/native-peq-verification.json. Status: emulated.

## 5. Three hand-worked read examples

These examples are hand-built from the app's builders, not recordings. They illustrate framing, not hardware instructions; no traffic was sent. Each assumes that the corresponding service and feature have already been established.

1. BLE firmware query: `A5 01 00 00`. Magic A5, version 1, firmware command 0, no request body. A hypothetical version-1.2.3 success reply is `A5 01 00 04 00 01 02 03`: the four-byte body is status=0 then 1, 2, 3. Evidence: wz6.a/d; r20.GET_FW_VERSION; m40. Status: inferred example, verified against builder and parser.
2. BLE PEQ configuration query: `A5 01 09 00`. A hypothetical clean custom preset with two points, revision 0x1234 and pre-gain -1.00 dB replies `A5 01 09 08 00 07 02 34 12 9C FF 00`. The body has status, preset, point count, LE revision, signed LE pre-gain -100 and dirty=0. No interpretation of commit actions is required. Evidence: wz6.a/d; qz6.c; f20; jd callback. Status: inferred example, verified against builder and parser.
3. GAIA v3 battery-level query, for a device advertising component 1: canonical `00 1D 1A 01 01`; classic version-3 envelope `FF 03 00 01 00 1D 1A 01 01`. Feature13 shifted nine bits gives 1A00; command1 makes 1A01; payload is one component ID, so length is 1. A canonical successful reply `00 1D 1B 01 01 64` has RESPONSE type (adds 0100), then component1, raw level100. This raw value is not proof of a firmware's special battery sentinel handling. Evidence: oj2.w battery case2; lz5.E/z; pz5; e94.u; nf4.b. Status: inferred example with emulated BE integer writer.

## 6. USB/SPV transport and EQ

SPV has its own four-byte report header. It is not a GAIA envelope. All offsets in commands.json are relative to the body unless explicitly called absolute. Evidence: k45.a/b; fr7.a. Status: read.

| Offset | Width | Meaning | evidence | status |
|---|---|---|---|---|
| 0 | 1 | Report ID4B | k45.a/b; fr7.a | read |
| 1 | 1 | Request type80 for normal query, 01 for write. Some app routes select01 for queries too | k45.b/e/f; wi4.i0; fr7.a | read |
| 2 | 1 | Command ID | k45.b; fr7.a | read |
| 3 | 1 | Body length0..60 | k45.a; fr7.a | read |
| 4 | declared length | Body | k45.a/c; fr7.a | read |

The logical builder returns the used length, with minimum4 and maximum64. The normal USB interrupt path zero-pads to64; ARIA3 product-name detection uses32 and rejects a larger report. Endpoints and HID interface are selected from descriptors, not hard-coded universal addresses. The reader normalises a report ID at offset0 or1, or restores a missing4B when the first byte is01/80; incomplete declared bodies are rejected or completed by the transmitter. A strict response must match command, report ID and accepted type; type80 replies are accepted for either query type, type01 replies only for an01 query. k45.f also has a legacy zero-length fallback, except strict commands37/38/39(hex). No checksum is added. Evidence: pv5.l/p/u/x/A; yu5.a/j/o; k45.a/c/f; fr7.a. Status: read.

HID control fallback sends a64-byte SET_REPORT with bmRequestType21(hex), bRequest09, wValue024B, wIndex=selected interface; reads use A1/01/014B, same interface, timeout1000ms. It polls after30ms while awaiting the matching report. The separate MD-QT-072 VID35D8/PID012F route uses vendor endpoint0 without claiming an interface: OUT40/51 and IN C0/52, wValue/wIndex zero, 64 bytes, 1000ms per transfer; response polling waits10ms, bounded by50ms in au7.a. These are documented transport facts, not a test plan. Evidence: og7.b/d; kv5.call; kf2.B/C/h; v21.c; au7.a; yu5.o. Status: read.

k45 serialises exchanges with a reentrant lock. Ordinary setters sleep30ms after successful transport writes. pv5.u retries up to3 times with50ms gaps and2500ms future waits on the interrupt path. Query candidate timeouts are150/300/500ms in pv5.u constant table (fieldu), and the query code also filters unsolicited link/ANC reports. Do not impose a single universal delay across BLE, GAIA and SPV. Evidence: k45.d/f/g/h/i; pv5.p/u/r; kv5.call. Status: read.

SPV scalar EQ encoding is signed LE16 Q8.8. The native writer rounds by floor(value*256+0.5), retains16 bits and does not supply a general saturation guarantee. Read divides a signed16-bit value by256. Ten positive/negative/half-step vectors were executed in both native helpers; five native IIR filter types at1000Hz, +3dB, Q1 each returned20 coefficient bytes. Those are factual local encoder observations in verification.json, with host-math caveats, not captured hardware messages. Evidence: SpvCodecNative.writeQ88 @0x79484/readQ88 @0x79544; wi4.d0; IIRFilterCalculator::computeIIRFilter @0x6ad94; IIRFilterCalculatorNative; wi4.e0. Status: emulated for helpers, read for callers.

For command09, the short write places frequency/Q/gain/filter at absolute8/10/12/14; the full write places20 coefficient bytes at8, then frequency/Q/gain/filter at28/30/32/34 and marker07 at36. The reply reader tries a record at28 first and8 second. DEX confirms the apparent gain/Q swap is only an intermediate-object naming issue: the UI ultimately receives Q then gain in the same order as the writer. App validity checks use20..20000Hz, positive finite Q and filter1..5; disabled0 is declared but rejected by that read validation. Full decoding wins when both formats look plausible. Failed reads have readComplete=false and substitute defaults; never treat those defaults as a device reply. Evidence: wi4.A/a0/m0/Q/e0; aa5; y95.a getSpvPeq/setSpvPeq; DEX wi4.e0(IIDDIZZZ)V and m0(I[B)Laa5; . Status: read, independently cross-checked against DEX.

Normal EQ persistence is command01; ADC/DAC/pre-gain persistence is command04; web-write completion is command60(hex). Echo-BP writes bands25ms apart, finishes web write, writes pre-gain, saves EQ and then pre-gain with additional50/200ms waits. These are setting operations; update, factory-reset and power traffic remain excluded. SPV mic-gain setter maps to ADC command02 and ignores the supplied mic index; the corresponding getSpvMicGain bridge returns null. EQ post-gain is0..150 in0.1dB with a separate enable byte, both checked by readback. Evidence: wi4.b0/g0/D/t0; y95.a; u6.invoke case22 in DEX; wi4.K/L; p95. Status: read.

Routes also include Synopsys, Bluetrum USB and Jieli USB. Their firmware transports must not be inferred from ordinary SPV controls. Airoha RACE SDK/native ANC and hearing-assistance libraries are bundled; presence alone is not an app control command or a supported model. Evidence: libapp.so @0xa59c94; native/Java bridge inventories; ua; uu5. Status: read for route/declaration existence; their ordinary controls are specified in sections9/10 and commands.json; firmware operations are excluded in OPEN.md.

## 7. Phone-side hearing test

The hearing-test tone itself is phone-generated audio: the playSineWave native bridge passes requested frequency to a PCM16 generator at 48000 Hz for144000 frames, then uses Android AudioTrack with stereo PCM16. There is no earbud control packet in that branch. This establishes test-tone transport only; it does not establish how the completed hearing profile is converted or applied to device EQ. No test audio was played during this research. Evidence: libapp.so hearing callback @0x10b1c2c; py5.a playSineWave; AudioGenerationNative.generateSineWavePcm16Native. Status: read.

## 8. Initial GAIA negotiation and receive safety

After connection, az5 sends a v1/v2-style vendor000A command0300 with empty body, before using vendor001D features. The response command has acknowledgement bit8000 and a v2 status byte. On success the remaining bytes are protocol version, API major and API minor; the app uses API major as its GAIA family version. Only family3 installs the MOONDROP v3 plugins; 1/2 use the limited older vendor and other values do not start v3. Sender protocol version initially1 and resets on disconnect. Evidence: a01.b case1/2; jf2; az5.r/z; wy5; zy5; nf4.c; kf4.c; rf2.b. Status: read.

Classic receive retains a state machine across arbitrary InputStream chunks, searches for FF only while idle, reads version/flags/length and collects vendor+command+body before dispatch. Extended length requires version>=4 and the extension flag. If the checksum flag is set it consumes the trailing checksum byte, but this app reader does not validate its value. It handles several complete frames in one input and resets frame counters after each. DEX confirms in-range byte copies, correcting misleading JADX conditions. It has a65539-byte canonical buffer and no mid-frame scan for a new FF or validation timeout in nf2.a; robust malformed-frame behaviour must be chosen deliberately. BLE mf2 forwards each delivered value directly, after m73's Airoha wrapper handling; it does not implement a new application-level fragment assembler. Evidence: ii4.b; ep4.a; nf2.a/reset DEX; gp5; mf2.a; e50.run; m73. Status: read.

The plugin sender requests an acknowledgement by default, tracks by packet identity, and discards callbacks belonging to an old reader generation after reset. Hold queues are per plugin; not a single global speaker-style FIFO. A completed transport write registers the response timeout, and receipt removes the matching outstanding item before feature parsing. Evidence: e94.q/t/u; d94.c; jz3.toString; n62.W/l; e50.run; of2.reset; pz5/f06 packet identities. Status: read.

## 9. Synopsys/Conexant USB EQ

This is a separate USB control path reached from bi5's sy methods through SvcModClient/IEqualizer. The embedded devicelist XML identifies the SDK name Freeman3 for VID35D8 and PIDs1496..149C. That name is not a MOONDROP retail model or Bluetooth name. The XML does not identify a speaker or headset category for these USB products. Only the IDs and route are asserted. Evidence: res/xml/devicelist.xml; bi5; FreemanController/FreemanSession/FreemanCnxtUsbDevice. Status: read.

| Absolute offset | Width | GOLEM field | evidence | status |
|---|---|---|---|---|
|0|2|Report ID, LE16; these calls use1|CnxtUsbCommand.getUSBMessage/fromUSBMessage|read|
|2|2|Number of32-bit data words; builder masks to8bits, parser readsLE16|CnxtUsbCommand.getUSBMessage/fromUSBMessage|read|
|4|2|Command in low15bits, reply flag in high bit; LE16|CnxtUsbCommand.getUSBMessage/fromUSBMessage|read|
|6|4|Module ID, LE32; these calls use CTRL|CafCmdHelper.getCafId; CnxtUsbCommand|read|
|10|4 per word|LE32 data; 13words means62byte report|CnxtUsbCommand; CommonUtil.formatByteToInt|read|

There is no appended checksum. CTRL encodes four six-bit character values, each character minus32, shifted8/14/20/26; this is a module identifier, not encryption. GOLEM SET_REPORT uses21/09/0201/interface3, GET_REPORT A1/01/0101/interface3, normally1000ms per transfer. Reply polling sleeps5ms with a1000ms window. Interface-release timer is100ms after activity. The app's success helper checks only the reply bit and a nonnegative unsigned word count; it does not establish matching command/module or validated body. writeGolemCmdToDevice even returns true after a caught exception, and its unchecked form skips full reply waiting. Implementations must not interpret those Booleans as proof of device persistence. Evidence: CafCmdHelper.getMsgByCmd/readDataFromDevice/sendCmd/writeGolemCmdToDevice/isExecuteSuccess/startTimer; UsbHelper. Status: read.

Live Freeman3 EQ first enables EQ with command00BC and bypasses the configuration stage with00BB; band command00BE carries13 LE32 words:0, band+5, Gain, B0, B1, B2, A0, A1, then five zeros. Current rate is read with015A parameter62; rates indexed4..8 use44100/48000/96000/192000/384000Hz. A different configuration table labels index4 as44000; preserve this discrepancy rather than silently correcting it. Only backend-specific call paths determine which table is used. Persisted parameters use00DC with word0=0; coefficient sets use00DC with rate index4..8; commit is00DC with word0=255. The9-band flash reader uses01DD. bi5's immediate setter always requests peaking type0 at48000Hz. The SDK's Freeman3 live-band bounds and9-band persisted list differ; do not extend the live setter's accepted range by assuming they are the same index space. Evidence: bi5.c/d/e/f; FreemanCnxtUsbDevice.setEQParam/setFreeman3EQ/getCurSampleRate/getFreeman3EQConfig/saveEQParamsToFlash/getEQParamList; CnxtUsbConstants. Status: read.

The native parameter structure has four16-bit fields: flags, frequencyHz, Q*256, gainDb*256. Filter types0peaking, 1low shelf, 2high shelf, 3low pass, 4high pass. Conversion uses libcxaudiodsplib_embca_jni.so; output is five signed coefficient words B0/B1/B2/A0/A1 and an8-bit Gain exponent. These are not standard unscaled RBJ coefficients. Ten offline core-function vectors, all types at16/24-bit precision, returned0 and were decoded by the core inverse; vectors are in verification.json. For48000Hz, 1000Hz, +3dB, Q1, type0, 24bit: B0=4284636, B1=-7882656, B2=3666039, A0=7882656, A1=-3756371, Gain=3. Native JNI field-name initialisation and output stores independently confirm the field order. This is a generated local observation, not a captured frame. Evidence: EQBandParam; Eq2Coeff; native CxAudioConvertEqParams2Coeffs @0x2abc, inverse @0x2ea0, convertEQParamFromJni @0x2194, init_coeffs_res @0x2064, convertCoeffsToJni @0x255c. Status: emulated for core vectors, read for adapters.

Important inverse-adapter discrepancy: convertCoeffsFromJni @0x2468 explicitly sign-extends the low16bits of each coefficient int before the core inverse. Thus a24bit core roundtrip does not prove the real JNI inverse preserves24bit data. The verification calls the core directly and does not hide this truncation. Freeman3 reader interpretation needs a real-app reference output before reuse. Evidence: native @0x24a8/0x24c8/0x24e8/0x2508/0x2528; Eq2Coeff.CxAudioConvertCoeffs2EqParams; FreemanCnxtUsbDevice.getFreeman3EQParam. Status: read.

The older Freeman/Freeman2 path writes a16byte report04 40 0B, addressBE16, five LE16 coefficients, Gain:u8 via21/09/0204/interface3. Address=rateBase+11*band, with bases8000:4120, 16000:4175, 32000:4230, 44100:4285, 48000:4340, 96000:4554. It checks busy with GET_REPORT0105 and sleeps50ms between up to3 attempts. EQ enable uses a distinct6byte report04 40 01 11 C8 followed by03 or01. These are SDK fallback paths; supplied XML identifies only Freeman3, so no retail model assignment is inferred. Evidence: FreemanCnxtUsbDevice.canUpdate/setFreemanEQ/setEQEnabled/getEQEnabled; HeaderConfig.PRODUCT_RAVELLER_SDK=11. Status: read.

## 10. Auxiliary Comture and Jiu USB controls

Comture control uses exactly7bytes: C0 A5, opcode, value then padding to7. Queries A3(state) and A2(volume) have zero tail. A3 response byte3 is filter, 4gainLevel, 5LED; A2 byte4 is attenuation, FF maps to UIvolume0, otherwise100-byte4. Setters01filter, 02gainLevel, 04volume, 06LED put a raw byte at3; volume0 encodesFF, otherwise100-volume. The Java setter does not bound inputs before byte conversion. Request control transfer43/A0/wValue0/wIndex09A0, 7bytes, 100ms; receiveC3/A1 with same value/index/length/timeout. Query code waits100ms between sending and receiving. No checksum or per-setting reply validation is implemented. Evidence: pk6; q51.a/d..k; pv5.m/t; ti4.run case21; kv5.call case0; fx0.a. Status: read.

Jiu uses11bytes:4B, register, three zeros, opcode, zero, four data bytes. Opcodes52 read, 57 write, 53 save. For band0..4, register26+2*band(hex) contains signed gain*10 at7 and frequencyLE16 at9; register27+2*band contains Q*1000 LE16 at7. Writer sign-extends gain into byte8; reader uses only signed byte7 for gain. Saving uses register0, opcode53, zero data. Writes pause100ms between each register. Reads retry mismatched opcode up to20 attempts per item and pause50ms; transmitter uses interrupt endpoints from descriptors, 300ms transfers and up to3 attempts with50ms gaps. A failed read can become zero defaults in UI arrays; those zeros are not confirmed device values. Evidence: q51.c; uu5.g/x; fx0.a; pv5.o/s; pe1.call; lv5.call. Status: read.

These auxiliary DAC routes are included to account for app controls. They do not justify adding DAC/amplifier products as earbuds/headphones/speakers in models.json. Model kind must come from product evidence. Evidence: app product parser isDacAmp versus istws/isSpeaker/isGamingHeadphone fields; fx0/bi5 routes. Status: read.

## 11. SPV IIR coefficient mathematics

This section specifies the full command09 coefficient block independently of the vendor library. It applies to the app's full SPV IIR write, not GAIA band records. The native calculation fixes sample rate to **96000 Hz**, regardless of the phone audio rate. Define w=2*pi*f/96000, c=cos(w), s=sin(w), A=10^(gainDb/40). The coefficients below are unnormalised numerator b0, b1, b2 and denominator a0, a1, a2. Divide all five non-a0 values by a0 before fixed-point conversion. Evidence: libutils-lib.so IIRFilterCalculator::computeIIRFilter @0x6ad94..0x6b480; double constant @0x2fbc8; wi4.e0/d0. Status: read and emulated.

| Filter ID | Numerator b0, b1, b2 | Denominator a0, a1, a2 | evidence | status |
|---|---|---|---|---|
|2 peaking|1+alpha*A, -2*c, 1-alpha*A|1+alpha/A, -2*c, 1-alpha/A; alpha=s/(2*Q)|native @0x6ad94..0x6b294|emulated|
|4 low pass|(1-c)/2, 1-c, (1-c)/2|1+alpha, -2*c, 1-alpha; alpha=s/(2*Q)|same native function|emulated|
|5 high pass|(1+c)/2, -(1+c), (1+c)/2|1+alpha, -2*c, 1-alpha; alpha=s/(2*Q)|same native function|emulated|

For shelves only, the argument called Q is used as slope S: alpha=(s/2)*sqrt((A+1/A)*(1/Q-1)+2), beta=2*sqrt(A)*alpha. Thus it must not be substituted with the peaking alpha. Low shelf ID1 uses b0=A*((A+1)-(A-1)*c+beta), b1=2*A*((A-1)-(A+1)*c), b2=A*((A+1)-(A-1)*c-beta); a0=(A+1)+(A-1)*c+beta, a1=-2*((A-1)+(A+1)*c), a2=(A+1)+(A-1)*c-beta. High shelf ID3 uses b0=A*((A+1)+(A-1)*c+beta), b1=-2*A*((A-1)+(A+1)*c), b2=A*((A+1)+(A-1)*c-beta); a0=(A+1)-(A-1)*c+beta, a1=2*((A-1)-(A+1)*c), a2=(A+1)-(A-1)*c-beta. Evidence: same native function and independent15-case equation comparison in verification.json. Status: emulated.

Quantise each normalised coefficient by multiplying by2^30, rounding half away from zero, then saturating to signed32-bit. Output five signed32-bit words in **b0, b1, b2, -a1, -a2** order, each little-endian. Denominator negation follows quantisation; use32-bit two's complement for the exceptional minimum integer. High-shelf test data actually exercises saturation, so omitting it changes bytes. Type0/unknown returns20 zero bytes, not an identity/bypass filter; the app's SPV read validation rejects type0. Fifteen cases across all five types, positive and negative gains, several Q/slope values and frequencies exactly matched all five native words. Invalid square-root domains, out-of-range gain and unrecorded firmware acceptance are not established by these tests. Evidence: native quantisation @0x6b294..0x6b2bc and stores @0x6b368..0x6b440; verification spv-equation-verification.json. Status: emulated.

## 12. Airoha app-mode0 coefficient mathematics

This is the native path actually called by ua's custom PEQ bridge: mode0, peaking bands, zero requested rescale, and sample rates44100/48000/96000/192000. It is not a specification of unused native modes or shelf APIs. For each band use the peaking equation in section11 with the actual sample rate replacing96000, then normalise a0. Sort bands by descending original gain; equal-gain bands keep ascending original index. The coefficient container's band count is LE16. Evidence: ua.a; libnative-peq.so setParam @0x1c364, set_peq_point @0x1de3c, peaking @0x1dfac; native comparator functions @0x1e6c8/@0x1e6e0. Status: read and emulated.

The headroom calculation uses the unquantised filters. At every integer frequency k from0 through Fs/2-1, set z=exp(-j*2*pi*k/Fs) and multiply successive sorted filters H=(b0+b1*z+b2*z^2)/(1+a1*z+a2*z^2). Let P[j] be the greatest magnitude of sorted prefix0..j over that grid, G=P[last], and D=max(1, G/4). This cumulative response and the gain/4 factor matter when several boosts overlap; per-band peak gain alone is insufficient. Evidence: generate_cofe @0x1f7d0..0x1fb4c, global headroom @0x1f99c..0x1f9b4. Status: emulated.

For each stage define M=max(abs(b0), abs(b1)/2, abs(b2)). The first stage normaliser F=M*1.19*D; later stages F=M. Start previousScale=1 and product=1. If P[j]*previousScale/F exceeds4, use max(1, M) in place of M for that stage and recompute F, retaining1.19*D only for the first stage. Then product is multiplied by F and previousScale divided by F. Evidence: first-stage adjustment @0x1ff68 and later-stage adjustment @0x20938; generate_cofe. Status: read and emulated.

Define q(x, n)=clamp(floor(x*2^n+0.5), -2^23, 2^23-1)/2^n. Quantise b0/F and b2/F with n=23; b1/F with n=22; a1 with n=22; a2 with n=23. Store five signed32-bit values in b0, b1, b2, a1, a2 order by scaling those quantised values by2^31, 2^30, 2^31, 2^30, 2^31 respectively. Denominator signs are retained here. For the app's zero-rescale path the master gain is product*min(1, 1/G), rounded to a2^-18 grid, with the native signed23-bit quantiser bound before division by2^18; its stored word is that value times2^26. These equations describe the tested valid-band domain; they do not authorise zero-band or invalid-Q inputs. Evidence: generate_cofe first stage @0x1fb4c..0x20334, later stage @0x20334..0x20c84; change_rescale_cofe @0x21010. Status: emulated.

After the LE16 band count, each stage contributes five32-bit coefficient words; the final32-bit word is master gain. **For each32-bit value put its upper16 bits first and lower16 bits second, but encode each16-bit word little-endian.** This is not ordinary LE32. The count returned to Java is3+10*n short words. For the48kHz one-band example in section4, the signed fixed words are1804608000, -1660381440, 1544809472, -2018283520, 1923914752, followed by master57750272. These explain the byte vector without redistributing the encoder. Evidence: packing @0x20c84..0x20dbc; get_cofe_count @0x223f8; get_cofe_param @0x22774. Status: emulated.

The independent equations match **18 complete native outputs** exactly: the four single-band sample rates, two- and ten-band cases at all four rates, and six high-boost/low-frequency stress cases. The stress cases include repeated+12dB boosts and a compensating cut; they exercised the extra global headroom branch. Neither the native runs nor the mathematical comparison used a Bluetooth connection, device or app process. Host libm imports remain the only external execution dependency. Evidence: verification.json groups native-peq-verification, native-peq-multiband-verification, native-peq-stress-verification and airoha-equation-verification-final. Status: emulated.

## 13. Synopsys coefficient design and rounding

The Synopsys core first designs double-precision coefficients, stores the five normalised values as Float32, then searches neighbouring fixed-point representations. Its peaking bandwidth conversion differs from a direct sin(w)/(2*Q) design. Q and gain have already been quantised by the caller to Qraw/256 and signedGainRaw/256. For peaking, BW=Float32((2/ln(2))*asinh(0.5/Q)); alpha=sin(w)*sinh((ln(2)/2)*BW*w/sin(w)). For all other supported filter types alpha=sin(w)/(2*Q). A uses the native constant1.0592537251772889 raised to gainDb. The sample-rate integer is first represented as Float32 in the denominator of w=2*pi*f/Fs. Evidence: EqDesign @0x30ec/0x31b0, constants @0x1578/@0x1580/@0x15a8/@0x15c0. Status: read and emulated.

Peaking type0 uses the peaking numerator/denominator equations of section11 with this alpha. Shelves type1/2 use its low/high shelf equations with beta=2*sqrt(A)*alpha, **without** the slope-dependent SPV alpha. Low pass type3 and high pass type4 use section11's pass-filter equations, but multiply all numerator coefficients by A^2. Divide by a0 and round a1, a2, b0, b1, b2 to Float32. Q=0, f=0 or f>=Fs/2 takes an identity-design branch; zero-gain peaking/shelves also use identity. This does not mean an out-of-range request is safe or accepted at the full-device layer. Evidence: EqDesign @0x31b0..0x34f4; EqDesignFx @0x3510; 30-case comparison. Status: emulated.

For bit precision B (16 or24 in examined callers), M is the maximum absolute value of the five Float32 coefficients. Let e=floor(log2(M))+1, scale=2^(B-1-e), and limit=2^(B-1)-1. Compute Float32 coefficient*scale and take its floor. Enumerate masks0..31: bit0 chooses floor/floor+1 for a1, bit1 for a2, bit2 b0, bit3 b1, bit4 b2. Clamp candidates to [-limit, limit]. Reconstruct Float32 coefficients by multiplying candidate integers by Float32(1/scale); reject candidates whose two denominator poles are not strictly inside the unit circle. Evidence: EqDesignFx @0x35f0..0x3740 and search @0x63ac..0x67f4. Status: read and emulated.

Score candidates by the largest absolute dB-response error at three angular frequencies: normally w/2, w, 1.2*w; replace the first with0 for low shelf/low pass and the third with Float32(pi) for high shelf/high pass. Response is10*log10(numerator magnitude squared / denominator magnitude squared), using Float32 trigonometric results and fused multiply-add evaluation. A zero numerator maps to-1000dB and zero denominator to+1000dB for this score. Enumerate in increasing mask order and replace the best only on a strictly smaller error, so ties retain the first mask. A preliminary limit30000 is used; the examined valid cases have stable candidates. Evidence: search @0x6488..0x6a84, native sincosf/log10f imports. Status: read and emulated.

Export B0, B1, B2 from the selected numerator integers, A0=-selected(a1), A1=-selected(a2), Gain=e+2. The native converter additionally checks stability and compares the recovered filter/frequency/Q/gain against the requested values; callers must respect its result instead of sending rejected coefficients. Thirty native/core cases now match the independent equations and search exactly: all five filters at16/24bits for48kHz1kHz+3dB/Q1, 48kHz2kHz-4dB/Q0.75, and96kHz18kHz+6dB/Q1.25. This checks multiple rounding and scaling cases, not Android libm equivalence or every possible band. Evidence: CxAudioConvertEqParams2Coeffs @0x2abc..0x2cb8; EqDesignFx; verification.json synopsys-equation-verification and native-synopsys-additional-verification. Status: emulated.

The public Freeman3 getEQParam wrapper has a setting side effect on first connection: it calls setDefaultAvailable and sends a batch of default live-EQ writes before returning a read. Treat that wrapper as a reset/default operation, excluded from harmless-read capture requests; the pure packet readers documented in commands.json are separate. Evidence: FreemanCnxtUsbDevice.getEQParam/setDefaultAvailable; mFirstConnect. Status: read.

## 14. GAIA audio-file storage and playback

Feature29(hex1D) carries ordinary user audio storage, distinct from feature6 firmware update. Its raw Java forwarder gz5 returns the actual v3 body without inserting a status byte. All23 vp identifiers have a separate commands.json record. Do not derive state bytes from Dart enum ordinals. Names below describe app functions and schemas, not a supplied device's filenames. Evidence: vp; gz5.y/z; oz0.w case1; libapp.so raw bridge @0x1055edc. Status: read.

Upload START01 has fileIndex:LE16@0, size:LE32@2, nameLength:u8@6, UTF8name@7. Size must be1..FFFFFFFF and name1..240UTF8bytes. The normal11+byte reply uses sessionLE16@2 and suggestedChunkLE16@4; other guarded fields are unused by this consumer. For short replies the app falls back to session at0 or2 based on length and whether the first word echoes the file index. That heuristic is not a universal status-byte rule. Chunk02 has **fileIndexLE16@0, sessionLE16@2, sequenceLE16@4, offsetLE32@6, lengthLE16@10, data@12**. Closure capture and builder independently establish that order. END03 carries file index, session, whole-fileCRC32LE; CRC uses reflected polynomialEDB88320, initialFFFFFFFF, final XORFFFFFFFF. State04 repeats file/session; reply/notification code is byte0, with unmapped remainder. ABORT05 is best effort, not awaited. Evidence: builders @0xa62c34/@0xa61204/@0xa61168/@0xa62a4c/@0xa84ee0/@0xa60d74; closure capture @0x10d09c8..0x10d0a08; CRC @0xa61e54..0xa62014. Status: read.

The uploader waits for one command response at a time, defaults chunk length44, accepts a suggestion from START, and attempts a chunk up to3times. Its examined success waiter matches command, not a proven echoed sequence field. The state code's semantic mapping is not inferred from an idle/upload enum. There is no claim that a malformed/delayed response is safe. Evidence: libapp.so @0x10d0334/@0xa617b4/@0xa6180c/@0xa619c0/@0xa6252c. Status: read.

LIST10 takes area:u8. Its app decoder tries eight candidates: header area+count, area only, count only, or neither, each with indexed records(indexLE16, nameLength:u8, UTF8name) or name-only records. It rejects invalid/incomplete names and scores parsed entries, consumed bytes, exact exhaustion and count consistency; a higher-scoring candidate wins. This is compatibility guessing inside the app, not evidence of eight canonical formats supported by every firmware. INFO11 and other operations whose stock consumers keep raw bytes remain explicitly opaque in commands.json. Evidence: libapp.so @0x108fd60/@0x8d0ee8/@0x8d137c/@0x8d050c. Status: read.

PLAY30 takes area, name length, name, mode. STOP31 and PAUSE35 are empty. STATUS32 returns area, name, positionLE16 seconds, play state, with an optional ignored mode byte. NEXT33/PREV34 are empty. SET_POSITION36 uses area/name then LE16 seconds; area255 permits empty name for current file. SWITCH37 uses0/1 and returns switch/state. Volume38 clamps0..100; order40 is a raw index; timer42/43 is minutes:u8. UI state0=stopped, 1=playing, 2=paused; an empty STOP/PAUSE response becoming2 is a UI fallback, not a measured device state. The shared filename helper enforces248 minus reserved trailing bytes in UTF8. Delete20/format21 are excluded under Never send. Evidence: libapp.so @0x914a14/@0x10993cc/@0x8ef57c/@0x109027c/@0x8d0a5c/@0xa83b54/@0x8f0738/@0x9b5704/@0xa81ef0/@0x8f06a4; vp. Status: read.

## 15. SDK-only controls and app-side functions

commands.json distinguishes a proven builder from a parser-only or failure-dispatch-only identifier. In particular, most advanced curation setters have error labels but the stock generic setter only implements mode4 and switch configuration42. Null payloads are intentionally not send recipes. Gesture/statistics/legacy ANC/voice-processing SDK declarations do not prove that a MOONDROP retail model exposes the corresponding screen or command. BASIC user/system-info chunks and the legacy action assignment format are recorded separately. Evidence: fz5.E; oz0.w case2; yz5; bz5; sz5; bw1; kz5; lf1.invoke DEX; zf1. Status: read.

The app's AutoEQ operates on local frequency-response/target data through libautoeq:768points over20..20000Hz, normalisation near500Hz and a48000Hz fit with supplied frequency/gain/Q bounds. Its calculatePeqPreGain and generated parameter arrays are phone-side computations; they ultimately enter an ordinary backend EQ writer only if the UI requests that. The hearing tone described in section7 is phone audio. The supplied app contains no established mapping from a completed hearing test to a universal earbud command; it must not be replaced with an invented personal-sound opcode. Evidence: py5.a generateAutoEq/calculatePeqPreGain; libautoeq exports; Flutter @0x10b1c2c. Status: read.

The game/music/movie list at pool0x60258 groups content/profile objects by tags in @0x7fc5d8; it is not a latency-mode value table. The tips_setting_game getter @0x8c7698 is used in a tips-card list @0x8c70c4; its neighbouring description does not create a wire setter. Low-latency words in DAC filter labels similarly do not prove a Bluetooth game-mode command. No stock bridge method identified a separate game-mode write. Physical firmware support remains unknown rather than false. Evidence: actual libapp.so @0x7fc5d8/@0x85e214/@0x8c70c4/@0x8c7698; native bridge handlers zf1/od/ie/q95. Status: read; absence of a universal mapping is a bounded inference.

## 16. Product routing and the public catalogue

The app learns its product list from the vendor's public catalogue: `GET /api/v1/products/all?ProductType=BT` and `=USB`, which answered HTTP 200 and API code 0 with no sign-in. The Flutter catalogue sync supplies `BT` at `0xff2dcc` and `USB` at `0xff2df4`; its worker at `0xff34f0` calls the list loader, which builds `ProductType` at `0xfe9d94` and passes the URL to the GET wrapper at `0xfe9e5c`. The 89 rows (55 `BT`, 34 `USB`) are in [models.json](../../data/moondrop/research/models.json) with their chip labels, EQ band counts, published gain and Q ranges, filter lists, language codes and flags. The Dart product parser at `0x5ebcb0` reads these fields (`eqBands` at `0x88e41c`, `chipType` at `0x88e87c`). Evidence: the replies, libapp.so at the addresses above. Status: read.

| `ProductType` | Unique rows | `chipType` counts |
| --- | ---: | --- |
| `BT` | 55 | `bluetrum` 43, `jieli` 5, `qualcomm` 4, `bluetrumusb` 2, `airoha` 1 |
| `USB` | 34 | `spv` 14, `synopsys` 6, `jiu` 5, `comture` 5, `jieliusb` 3, `jieli` 1 |

The `uuid`, `model` and displayed `name` are separate fields, and case and locale variants stay separate rows (Space Travel 2, Space Travel 2 Ultra, Pill and Robin's Earphones each appear more than once). Four sampled product-detail replies (Space Travel 2, Pudding, MM3A and DHA15, fetched without a SKU) held the same relevant fields plus display, manual and administrative data. Neither the list nor the samples give Bluetooth names, GAIA feature directories, gesture assignments, preset coefficients or firmware command tables. Evidence: the two list replies and four detail replies, all kept under the ignored `server_dump/moondrop/`. Status: read.

`chipType` and the product type are independent labels and are not a protocol choice. MM3A and Nicole Reeyn are `BT` with chip label `bluetrumusb`; MOONDROP Nicebuds DSP is `USB` with chip label `jieli`. Flutter has distinct panel routes: `/bluetrumusb`, `/jieliusb`, `/airoha`, `/jieli`, `/synopsys`, `/spv`, `/bluetrum` and `/qualcomm` at `0x74ff20` to `0x750244`, plus `/jiu` and `/comture` in the object pool and `/bluetrum10`, while the retrieved rows use `bluetrum` for both five- and ten-band EQ. These are screen routes and catalogue labels. The operations are chosen from the product's control path and the runtime feature directory, and a chip name or BLE service UUID alone does not tell Moondrop products apart. Evidence: libapp.so `0x74ff20` to `0x750244`; models.json. Status: read.

Other routes in the APK, kept apart from the ones above:

- **Airoha.** `ua` uses the Airoha SDK for SPP (standard UUID), PEQ and firmware administration. `NativePeq` exposes point setup and coefficient retrieval in `libnative-peq.so` at `0x1bcc8` and `0x1c2a4`, distinct from AutoEQ's `normalizeSPLValues` in `libautoeq-lib.so`. The Garden is the catalogue's single `airoha` row, and its custom EQ takes the GAIA route of section 4.
- **JieLi.** `fy3`, `w50`, `h45` and `r50` hold the updater transport (AE00, AE01 and AE02 over LE, and standard SPP); it is a firmware path and stays in the Never send list. The Pudding hardware reports instead point to GAIA business packets on Classic SPP (section 19). The two are different paths.
- **SPV, Synaptics and Conexant, and other USB.** `y95`, `uu5`, `nu5` and `q51` are a separate USB control layer (DAC gain, digital filters, EQ and flash persistence), with Conexant HID and DSP routines through FFI and JNI. Sections 6, 9 and 10 describe it.
- **On-device playback** is GAIA feature `1D` (section 14).
- **Wireless microphone** has its own GATT service (section 18).

## 17. Classic socket attempts

For a Classic connection `t01` tries an insecure RFCOMM socket first and allows a secure attempt when the device is already bonded. Each bonded attempt has a 6-second deadline and the unbonded attempt 12 seconds. The candidate UUIDs are the standard SPP `00001101-0000-1000-8000-00805f9b34fb` and the GAIA serial `00001107-d102-11e1-9b23-00025b00a5a5`, chosen as section 3 describes. The Android sender queues application traffic through `e94`, `ty1.h` and `mu4`. The BASIC plugin asks for transport version 4 (`kz5.r/H` sends `00:0D` with parameter `07` and the value 4) when its reported feature version is at least 2; the returned capabilities and timings depend on the model. A constructed Classic two-role battery read at transport version 4 is `FF 04 00 02 00 1D 1A 01 01 02`. Evidence: t01; zo4; fp4; kz5.r/H/z; qf2.e; e94.u. Status: read.

### Which channel the app opens (issues #104 and #239)

The transport is chosen by how Android lists the device, not by the model. `BluetoothConnectionHandler` (p50) builds its connected list from the A2DP and headset profiles as `CLASSIC` and from LE audio (profile 22) and its LE scan as `LOW_ENERGY`, and never replaces a `CLASSIC` entry with `LOW_ENERGY` (p50.m and p50.j; gb case 2); `connectDeviceBT` then opens `fp4` (serial) for `CLASSIC` and `n73` (GATT) only for `LOW_ENERGY` (bb2; p50.h). Earbuds connected for music are therefore spoken to over the serial channel. On GATT the app asks for an MTU of 512 (zg2), reads `00001103` to induce pairing only when the device is not bonded (gg2.e), asks for high connection priority, subscribes `00001102` (mandatory) and `00001103` (optional, RWCP only) and writes `00001101` without response (bb2.h). Status: read.

PairFree 0.24.0 opened the Space Travel 2 over GATT only and it answered nothing, not even the negotiation, on two phones. PairFree now tries the serial channel first, then GATT on the classic address, then a scan; a channel on which nothing at all arrives within the negotiation's 3 s is closed and that route is skipped on the next try. When bytes arrive but the negotiation is not answered, PairFree asks for the feature list anyway, as Mooncontroller does on its Space Travel 2 (it sends no negotiation and reads BASIC directly). The device report names the channel, the bytes received and the last messages sent. Which of these the Space Travel 2 needs is for a user's report to settle.

## 18. Wireless microphone receiver GATT

The receiver has its own GATT service, separate from GAIA and from 9ECA. The suffix is the last four hex digits of `8af0b4d0-8d24-4b6b-8c14-47c81a40xxxx`:

| Suffix | Role |
| --- | --- |
| `0000` | Service |
| `0001` | Request characteristic, write with response |
| `0002` | Response characteristic, indications |
| `0003` | Event characteristic, notifications |
| `0004` | Transport information, read |

`oe0` discovers all four characteristics. `ob6.d` requires the transport information bytes `4D 57 02 00 FF 00` before the descriptor setup, `cp1` completes the response CCCD before subscribing to events, and `ob6.e` requests an ATT MTU of 247. `vb6.a` accepts PDUs of 2 to 255 bytes. A PDU that fits MTU minus 3 is sent whole. A larger one is split with a five-byte prefix `F0 <total PDU length:u8> 00 <zero-based index:u8> <fragment count:u8>` and up to MTU minus 8 data bytes per fragment. `ob6.f` reassembles each incoming characteristic on its own and starts a 2-second expiry on the first fragment. These fields describe the transport. The setting PDUs inside it (gain, pairing, broadcast, output) are in the Flutter wireless microphone API, which is listed in OPEN.md as a read still to do. Evidence: oe0; ob6.d/e/f; cp1; vb6.a. Status: read.

## 19. What other projects observed on hardware

Two GPL-3.0 projects report what real Moondrop devices did; only their facts are used here, none of their code, and each fact is attributed. They are not PairFree captures and carry no runtime verification.

- **Mooncontroller**, commit `681c2bb` ([source](https://github.com/guwen777/Mooncontroller/tree/681c2bb)). Space Travel 2 (tested on hardware by that project on 2026-09-01) offers both the GAIA service `00001100-d102-11e1-9b23-00025b00a5a5` and the 9ECA service, and the two are separate adapters. Audio Curation writes use 1 off, 2 ANC, 4 transparency, 3 anti-wind, and its reads index those four as 0, 1, 2, 3 (Space Travel 2 and Golden Ages 2). The DAC gain index on Space Travel 2 is reversed: 0 high, 1 medium, 2 low (corrected on hardware; an earlier version of that project assumed the identity order). The Pudding (MD-TWS-056) is on Classic RFCOMM with GAIA, taken from the PuddingPods protocol notes ([lingbai-rong/PuddingPods](https://github.com/lingbai-rong/PuddingPods)); its gain is the identity order: 0 low, 1 medium, 2 high.
- **MiuixMoondrop**, commit `7ef7b02` ([source](https://github.com/huime180/MiuixMoondrop/tree/7ef7b02)). Secondary notes and corroboration for many GAIA records (the commands.json `corroboration` field names them), and a reference to MegaSuite's EDGE work. For the Pudding it lists ANC V2 with five levels, device codes 0 off, 4 ANC, 2 transparency, 3 anti-wind, 1 adaptive. EDGE covers only off, ANC and transparency, in that order, with an identity gain order that its author marks as an inference. The Space Travel 2 Ultra is listed with the Space Travel 2's tables as an inference with no hardware test.
- **MM3A manual.** The product manual (a mirror: [manuals.plus](https://manuals.plus/m/37b56cf4777ca04a4260272fe25c095249d03d591c7fe64f549796c3114c75bd)) lists Bluetooth, USB, AUX, optical and coaxial inputs. The app's separate SPV input screen has same-named inputs whose numbers belong to that screen; the 9ECA source IDs come from the capability reply.

Where the app and these projects differ, the app's code decides and the difference is listed in [docs/UPSTREAM.md](../UPSTREAM.md): the 9ECA characteristics (the app uses `0001` and `0003`; the projects also list `0002`, `0004` and `0005`, which may exist on particular firmware) and the battery reply (the app's `lz5.E` reads a flat run of role and level pairs and strips no count; an outside example has a count prefix). The curation mode tables above also differ from the app's own naming of the mode types (settings.md and OPEN.md); neither is settled. Evidence: the two projects' notes at the commits named; x30 and z30.k; lz5.E; fz5. Status: read for the app side, reported for the hardware side.
