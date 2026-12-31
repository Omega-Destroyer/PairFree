package io.github.omegadestroyer.pairfree.protocol.ugreen

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.qcy.RcspFrame
import io.github.omegadestroyer.pairfree.protocol.qcy.RcspParser

/**
 * The ~22 older UGREEN earbuds that speak JieLi's own RCSP over classic RFCOMM SPP instead of the current-generation
 * schema (docs/ugreen/PROTOCOL.md section 2, data/completeness.json's `ugreen-legacy-jieli-classic`): read 2026-12-26
 * from `com.ugreen.common.BleUUIDs`'s own per-model table (`E:/Builds/ugreen-2026-12-25/jadx-out/sources/com/ugreen/
 * common/BleUUIDs.java`), the static map com.ugreen's own `UGREENBluetoothStateCache`/`LegacyEarLink` chain reads to
 * decide BLE vs. classic SPP for every "legacy" (non-schema) model by its exact Bluetooth name: `ISBLE` is false for
 * every one of these, giving classic RFCOMM, the standard SPP UUID `00001101-0000-1000-8000-00805F9B34FB` (the table's
 * `"default"` entry, and every explicitly-listed one that is not a placeholder, give this same UUID; a model is not
 * known to use a different one). Two names in the same `BleUUIDs` table (HiTune Max6, HiTune S8) are `ISBLE=true`
 * (BLE GATT) and two more (H6 Magic, LightBuds Magic) run through a separate, bespoke BLE module
 * (`com.ugreen.unisdk.h6magic`) for a case e-ink dial and file transfer well beyond battery and firmware; none of
 * those four is handled by this class (`UgreenLegacyJieliModels.REMAINING`, still open).
 */
public object UgreenLegacyJieliModels {
    /** The classic-RFCOMM JieLi models, exactly as `com.ugreen.common.BleUUIDs`'s "Earphone" map and the app's own `unsupported-devices.json` name them. */
    public val CLASSIC: List<String> = listOf(
        "UGREEN HiTune T6", "UGREEN HiTune T6s", "UGREEN HiTune H5", "UGREEN HiTune P3", "UGREEN HiTune T3 Pro",
        "UGREEN HiTune S5", "UGREEN HiTune S3 Pro", "UGREEN G3 Air", "UGREEN ClipBuds", "UGREEN HiTune A3",
        "UGREEN Dots", "UGREEN HiTune Max2", "UGREEN HiTune Max5", "UGREEN HiTune Max5c", "UGREEN Studio Pro",
        "UGREEN Studio Max2", "UGREEN Retro3", "UGREEN Studio Plus", "UGREEN HiTune H6 Pro", "UGREEN HiTune H6 Pro+",
        "UGREEN LightBuds Pro", "UGREEN ClipBuds Pro",
    )

    /** `ISBLE=true` in the same table (2), and the bespoke `h6magic` BLE module (2): not classic RFCOMM, not built here. */
    public val REMAINING_BLE: List<String> = listOf("UGREEN HiTune Max6", "UGREEN HiTune S8", "UGREEN HiTune H6 Magic", "UGREEN LightBuds Magic")

    /** The classic-RFCOMM JieLi models that are over-ear headphones: one battery, not separate left/right/case cells. */
    public val HEADPHONES: Set<String> = setOf(
        "UGREEN HiTune Max2", "UGREEN HiTune Max5", "UGREEN HiTune Max5c",
        "UGREEN Studio Pro", "UGREEN Studio Max2", "UGREEN Studio Plus",
    )

    /** An exact match of the Bluetooth name the app's own tables give each model; PairFree does not guess a legacy model from a partial name. */
    public fun fromName(name: String): String? = CLASSIC.firstOrNull { it.equals(name, ignoreCase = true) }

    public fun isHeadphones(name: String): Boolean = HEADPHONES.any { it.equals(name, ignoreCase = true) }
}

/**
 * One connection to a classic-RFCOMM legacy UGREEN earbud on a JieLi chip: JieLi's own RCSP (docs/qcy/PROTOCOL.md
 * section 6, `RcspFrame`/`RcspParser`, the same frames QCY, HOCO, Goboult, KZ and boAt's JieLi models already use).
 * Only the target information's firmware attribute and the advertised settings' battery attribute are read: no code
 * in com.ugreen's own app (beyond the generic JieLi SDK's connect dispatch already read) was found that sends any
 * further UGREEN-specific command to these particular models (no touch-control, noise-mode or equalizer write was
 * traced to them; docs/ugreen/PROTOCOL.md section 2), so nothing else is sent. Factory reset, OTA and JieLi's reboot
 * are never sent. Battery and firmware reads were checked on a Studio Max2 (firmware 0.1.4); the other models remain untried.
 */
public class UgreenLegacyJieliSession(public val model: String?) : SessionTalk<ByteArray>() {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val groups: List<SettingGroup> = emptyList()
    override val pacing: Pacing = Pacing(replyMs = 1_500L, gapMs = 30L, pollMs = 30_000L)

    private val parser = RcspParser()
    private var sn = 0

    /** The last reply to each command this session asked for, for the device report. */
    public val replies: Map<String, ByteArray> get() = kept
    private val kept = linkedMapOf<String, ByteArray>()

    private val outbox = mutableListOf<ByteArray>()

    private fun frame(opcode: Int, payload: ByteArray): ByteArray =
        RcspFrame(command = true, wantsAnswer = true, opcode = opcode, sn = sn.also { sn = (sn + 1) and 0xFF }, payload = payload).bytes()

    private fun u32(mask: Long): ByteArray = byteArrayOf((mask shr 24).toByte(), (mask shr 16).toByte(), (mask shr 8).toByte(), mask.toByte())

    /** `CMD_GET_TARGET_INFO` (`0x03`) with the firmware attribute's bit set, as every JieLi RCSP session here already reads it. */
    private fun targetInfo(): ByteArray = frame(GET_TARGET_INFO, u32(1L shl TARGET_FIRMWARE) + byteArrayOf(0))

    /** `ADV_GET` (`0xC1`) with the battery attribute's bit set (left, right, case; top bit of each byte is charging). */
    private fun advGetBattery(): ByteArray = frame(ADV_GET, u32(1L shl ADV_BATTERY))

    override fun start(): List<ByteArray> = listOf(targetInfo(), advGetBattery())

    override fun poll(): List<ByteArray> = listOf(advGetBattery())

    override fun bytes(message: ByteArray): ByteArray = message

    override fun feed(bytes: ByteArray): Fed {
        val before = state
        val answers = mutableListOf<Any>()
        for (f in parser.feed(bytes)) guarded {
            if (f.command) {
                if (f.wantsAnswer) outbox.add(RcspFrame.answer(f).bytes())
                continue
            }
            answers.add(f.opcode)
            if (f.status != 0) continue
            when (f.opcode) {
                GET_TARGET_INFO -> takeTarget(f.payload)
                ADV_GET -> takeAdv(f.payload)
            }
        }
        return Fed(state != before, answers)
    }

    /** The firmware code of the target information's attribute 5, as every RCSP session here decodes it (`QcyJieliSession.targetInfo`): four nibbles, high first. */
    private fun takeTarget(payload: ByteArray) {
        kept["target"] = payload.copyOf()
        val v = RcspFrame.attributes(payload)[TARGET_FIRMWARE] ?: return
        if (v.size < 2) return
        val code = ((v[0].toInt() and 0xFF) shl 8) or (v[1].toInt() and 0xFF)
        val version = "${(code shr 12) and 0xF}.${(code shr 8) and 0xF}.${(code shr 4) and 0xF}.${code and 0xF}"
        publish(Command.FIRMWARE_VERSION, Value.Text(version))
    }

    /** Left, right, case: a level with the top bit set while charging (`HocoJieli.takeAdvBattery`'s same layout; 0 and over 100 are unknown). */
    private fun takeAdv(payload: ByteArray) {
        kept["adv"] = payload.copyOf()
        val v = RcspFrame.attributes(payload)[ADV_BATTERY] ?: return
        fun level(i: Int): Int? = v.getOrNull(i)?.let { (it.toInt() and 0x7F).takeIf { p -> p in 1..100 } }
        if (model?.let(UgreenLegacyJieliModels::isHeadphones) == true) {
            // A headphone has one battery; JieLi may put it in either of the first two bytes.
            (level(0) ?: level(1))?.let { publish(Command.BATTERY_LEFT, Value.Number(it)) }
        } else {
            for ((i, command) in listOf(Command.BATTERY_LEFT, Command.BATTERY_RIGHT, Command.BATTERY_CASE).withIndex()) {
                level(i)?.let { publish(command, Value.Number(it)) }
            }
        }
    }

    private fun publish(command: Command, value: Value) {
        current = current.copy(values = current.values + (command to value))
    }

    override fun takeOutbox(): List<ByteArray> = outbox.toList().also { outbox.clear() }

    /** Only the two reads this session ever sends, and the answer it gives back to the earbuds' own command. */
    override fun allowed(message: ByteArray): Boolean {
        val f = RcspParser().feed(message).singleOrNull() ?: return false
        if (!f.command) return f.status == 0 && f.payload.isEmpty()
        return f.opcode == GET_TARGET_INFO || f.opcode == ADV_GET
    }

    private companion object {
        const val GET_TARGET_INFO = 0x03
        const val ADV_GET = 0xC1
        const val TARGET_FIRMWARE = 5
        const val ADV_BATTERY = 0
    }
}
