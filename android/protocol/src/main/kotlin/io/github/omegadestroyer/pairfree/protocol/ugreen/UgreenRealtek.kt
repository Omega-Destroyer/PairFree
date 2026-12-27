package io.github.omegadestroyer.pairfree.protocol.ugreen

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.Value

/**
 * One Realtek BBPro transport-layer frame, read 2026-12-27 from UGREEN's own bundled copy of Realtek's SDK
 * (`com.realsil.sdk.bbpro.core.transportlayer.TransportLayerPacket`, `E:/Builds/ugreen-2026-12-25/jadx-out/sources/
 * com/realsil/sdk/bbpro/core/transportlayer/TransportLayerPacket.java`, `encode()`/`parse()`): a sync byte (`0xAA`),
 * a sequence number, the payload's length (two bytes, low first), then the payload itself — a two-byte
 * little-endian opcode (a command id on a write, an event id on a reply) followed by its parameters. No checksum.
 */
public class RealtekBbProFrame(
    public val seq: Int,
    public val opcode: Int,
    public val params: ByteArray = ByteArray(0),
) {
    public fun bytes(): ByteArray {
        val payload = byteArrayOf((opcode and 0xFF).toByte(), ((opcode shr 8) and 0xFF).toByte()) + params
        return byteArrayOf(SYNC, seq.toByte(), (payload.size and 0xFF).toByte(), ((payload.size shr 8) and 0xFF).toByte()) + payload
    }

    override fun equals(other: Any?): Boolean = other is RealtekBbProFrame && opcode == other.opcode && seq == other.seq && params.contentEquals(other.params)

    override fun hashCode(): Int = (opcode * 31 + seq) * 31 + params.contentHashCode()

    override fun toString(): String =
        "RealtekBbProFrame(seq=$seq, opcode=0x${opcode.toString(16)}, params=${params.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }})"

    public companion object {
        internal const val SYNC: Byte = -86 // 0xAA, TransportLayerPacket.SYNC_WORD
        internal const val HEADER = 4
    }
}

/** Splits what the earbuds send into [RealtekBbProFrame]s; a frame can span several notifications over the classic RFCOMM stream. */
public class RealtekBbProParser {
    private var buf = ByteArray(0)

    public val pending: Int get() = buf.size

    public fun feed(bytes: ByteArray): List<RealtekBbProFrame> {
        buf += bytes
        val out = mutableListOf<RealtekBbProFrame>()
        while (true) {
            val start = buf.indexOfFirst { it == RealtekBbProFrame.SYNC }
            if (start < 0) {
                buf = ByteArray(0)
                break
            }
            if (start > 0) buf = buf.copyOfRange(start, buf.size)
            if (buf.size < RealtekBbProFrame.HEADER) break
            val length = (buf[2].toInt() and 0xFF) or ((buf[3].toInt() and 0xFF) shl 8)
            val total = RealtekBbProFrame.HEADER + length
            if (length < 2 || buf.size < total) break
            val seq = buf[1].toInt() and 0xFF
            val payload = buf.copyOfRange(RealtekBbProFrame.HEADER, total)
            val opcode = (payload[0].toInt() and 0xFF) or ((payload[1].toInt() and 0xFF) shl 8)
            out.add(RealtekBbProFrame(seq, opcode, payload.copyOfRange(2, payload.size)))
            buf = buf.copyOfRange(total, buf.size)
        }
        return out
    }
}

/**
 * The 11 older UGREEN earbuds built on Realtek's BBPro SDK (`data/completeness.json`'s `ugreen-legacy-chip-models`,
 * docs/ugreen/PROTOCOL.md section 2): `com.ugreen.device.host.policy.ProtocolFamily.AB_MATE` ("abMate") in the app's
 * own `unsupported-devices.json`. Their classic-RFCOMM connection goes through the same `LegacyEarLink`/
 * `UGREENBluetoothStateCache` dispatch as the JieLi classic models: `UGREENBluetoothStateCache.n` (the UUID
 * `connectSpp` opens) is filled from `com.ugreen.common.BleUUIDs.c(modelName)`, whose "Earphone" map gives every one
 * of these eleven names `ISBLE=false` and `SERVICE_ID` `00001101-0000-1000-8000-00805F9B34FB` — the standard SPP
 * UUID, not Realtek's own `SppTransportConnParams.RTK_VENDOR_SPP_UUID` default (`6A24EEAB-4B65-4693-986B-
 * 3C26C352264F`), confirming the app never prefers that UUID for these particular products.
 */
public object UgreenRealtekModels {
    public val NAMES: List<String> = listOf(
        "UGREEN HiTune S7", "UGREEN HiTune S7 Air", "UGREEN FitBuds", "UGREEN HiTune T6 Magic", "UGREEN EchoBuds Magic",
        "UGREEN HiTune S6 Magic", "UGREEN HiTune S6 Pro", "UGREEN ClipBuds2", "UGREEN ClipBuds Magic", "UGREEN HiTune H5 Pro",
        "UGREEN LightBuds",
    )

    public fun fromName(name: String): String? = NAMES.firstOrNull { it.equals(name, ignoreCase = true) }
}

/**
 * One connection to a Realtek BBPro "abMate" legacy UGREEN earbud over classic RFCOMM SPP (`UgreenRealtekModels`,
 * docs/ugreen/PROTOCOL.md section 2): the SDK's own opening data-sync sequence
 * (`com.realsil.sdk.bbpro.internal.BaseConnectionManager`'s `run()`: `d()` sends `CMD_GET_PACKAGE_ID` (commandId
 * `783`), `e()` sends `CMD_INFO_REQ` (commandId `12`) declaring PairFree's own command-set and EQ-spec version as
 * `com.realsil.sdk.bbpro.j.e` ("SyncCmdSetVersionReq") encodes it (`262`/`0x0106`, `769`/`0x0301` "unspecified"),
 * `c()` sends the same `CMD_INFO_REQ` asking the earbuds to report their own info back (one parameter byte, `1`);
 * `b()`'s `GetCfgSettingsReq` is skipped, since it only runs for `BaseConnectionManager`'s USB channel type, not
 * classic RFCOMM), then `GetStatusReq` (`profile.GetStatusReq`, commandId `24`) with `params.StatusIndex.
 * STATUS_INDEX_BATTERY_STATUS` (`2`) for battery. Both decoded replies were traced to their exact byte layout in
 * `com.realsil.sdk.bbpro.vendor.a` (`E:/Builds/ugreen-2026-12-25/jadx-out/sources/com/realsil/sdk/bbpro/vendor/
 * a.java`), not the obfuscated `com.realsil.sdk.bbpro.j`/`.k` decoder packages (neither read's answer goes through
 * them): `case 2321` (`EVENT_REPORT_PACKAGE_ID`) is `parameters[0]`=chip id, `parameters[1]`=package id; `case 25`
 * dispatches to `processStatusReport`, whose `b == 2` branch is `bArr[1]`=primary battery, `bArr[2]`=secondary
 * battery, both raw 0-255 (`setBatteryStatus(b3 & 255, b7 & 255)`). Authentication (`BindKeyInfo`) only starts after
 * the data-sync sequence succeeds and only when `deviceInfo.isIcBindingSupported()`; neither read is behind it.
 * Package id is kept raw: the SDK's own table turning a package id into a human firmware string was not traced, so
 * no firmware string is published. The earbuds' own acknowledgement frames (opcode `0`) and any further spontaneous
 * status push are not acknowledged back: no caller in the app's own code answering one was found (unlike JieLi's
 * RCSP, where a device-sent command does need an app-sent reply), so none is sent. Not tried on any device.
 */
public class UgreenRealtekSession(public val model: String?) : SessionTalk<ByteArray>() {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val groups: List<SettingGroup> = emptyList()
    override val pacing: Pacing = Pacing(replyMs = 1_500L, gapMs = 30L, pollMs = 30_000L)

    private val parser = RealtekBbProParser()
    private var seq = 0

    /** The last reply kept of each kind, for the device report. */
    public val replies: Map<String, ByteArray> get() = kept
    private val kept = linkedMapOf<String, ByteArray>()

    private fun frame(opcode: Int, params: ByteArray = ByteArray(0)): ByteArray =
        RealtekBbProFrame(seq = seq.also { seq = (seq + 1) and 0xFF }, opcode = opcode, params = params).bytes()

    private fun getPackageId(): ByteArray = frame(CMD_GET_PACKAGE_ID)

    private fun infoDeclare(): ByteArray = frame(CMD_INFO_REQ, byteArrayOf(0, 0x01, 0x06, 0x03, 0x01))

    private fun infoQuery(): ByteArray = frame(CMD_INFO_REQ, byteArrayOf(1))

    private fun getBattery(): ByteArray = frame(CMD_GET_STATUS, byteArrayOf(STATUS_INDEX_BATTERY.toByte()))

    override fun start(): List<ByteArray> = listOf(getPackageId(), infoDeclare(), infoQuery(), getBattery())

    override fun poll(): List<ByteArray> = listOf(getBattery())

    override fun bytes(message: ByteArray): ByteArray = message

    override fun feed(bytes: ByteArray): Fed {
        val before = state
        val answers = mutableListOf<Any>()
        for (f in parser.feed(bytes)) guarded {
            answers.add(f.opcode)
            when (f.opcode) {
                EVENT_REPORT_PACKAGE_ID -> takePackageId(f.params)
                EVENT_STATUS_REPORT -> takeStatus(f.params)
            }
        }
        return Fed(state != before, answers)
    }

    /** `parameters[0]`=chip id, `parameters[1]`=package id (`vendor/a.java`'s `case 2321`). Kept raw; no firmware string. */
    private fun takePackageId(params: ByteArray) {
        if (params.isEmpty()) return
        kept["packageId"] = params.copyOf()
    }

    /** `bArr[0]`=status index, then (for index 2, battery) `bArr[1]`/`bArr[2]` raw 0-255 (`vendor/a.java`'s `processStatusReport`). */
    private fun takeStatus(params: ByteArray) {
        if (params.isEmpty()) return
        kept["status_${params[0].toInt() and 0xFF}"] = params.copyOf()
        if ((params[0].toInt() and 0xFF) != STATUS_INDEX_BATTERY) return
        val primary = params.getOrNull(1)?.toInt()?.and(0xFF) ?: return
        if (primary in 0..100) publish(Command.BATTERY_LEFT, Value.Number(primary))
        val secondary = params.getOrNull(2)?.toInt()?.and(0xFF) ?: return
        if (secondary in 0..100) publish(Command.BATTERY_RIGHT, Value.Number(secondary))
    }

    private fun publish(command: Command, value: Value) {
        current = current.copy(values = current.values + (command to value))
    }

    override fun takeOutbox(): List<ByteArray> = emptyList()

    /** Only the reads this session ever sends. */
    override fun allowed(message: ByteArray): Boolean {
        val f = RealtekBbProParser().feed(message).singleOrNull() ?: return false
        return f.opcode == CMD_GET_PACKAGE_ID || f.opcode == CMD_INFO_REQ || f.opcode == CMD_GET_STATUS
    }

    private companion object {
        const val CMD_GET_PACKAGE_ID = 783
        const val CMD_INFO_REQ = 12
        const val CMD_GET_STATUS = 24
        const val EVENT_REPORT_PACKAGE_ID = 2321
        const val EVENT_STATUS_REPORT = 25
        const val STATUS_INDEX_BATTERY = 2
    }
}
