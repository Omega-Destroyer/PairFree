package io.github.omegadestroyer.pairfree.protocol.ugreen

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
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
 * On a Studio Max2 (HP205), hardware probes also confirmed JieLi's public EQ attribute 4 and key-settings attribute 2, so
 * the equalizer (six presets on ten fixed bands, plus mode 6 as the custom curve) and the reported physical-button rows
 * are built here (docs/ugreen/PROTOCOL.md section 2). Factory reset, OTA and JieLi's reboot are never sent. Battery,
 * firmware, equalizer and keys were probed on a Studio Max2 only; the other models remain untried.
 */
public class UgreenLegacyJieliSession(public val model: String?) : SessionTalk<ByteArray>(), BandEq {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = 1_500L, gapMs = 30L, pollMs = 30_000L)

    private val parser = RcspParser()
    private var sn = 0

    /** The last reply to each command this session asked for, for the device report. */
    public val replies: Map<String, ByteArray> get() = kept
    private val kept = linkedMapOf<String, ByteArray>()

    private val outbox = mutableListOf<ByteArray>()
    private val readBacks = mutableListOf<ByteArray>()
    private val rows = linkedMapOf<String, Setting>()
    private var keys: List<Triple<Int, Int, Int>> = emptyList()

    private var eqMode: Int? = null
    private var eqGains: List<Int>? = null

    /** True once the earbuds have reported their equalizer. */
    public val eqKnown: Boolean get() = eqMode != null && eqGains?.size == EQ_BANDS

    private fun frame(opcode: Int, payload: ByteArray): ByteArray =
        RcspFrame(command = true, wantsAnswer = true, opcode = opcode, sn = sn.also { sn = (sn + 1) and 0xFF }, payload = payload).bytes()

    private fun u32(mask: Long): ByteArray = byteArrayOf((mask shr 24).toByte(), (mask shr 16).toByte(), (mask shr 8).toByte(), mask.toByte())

    /** `CMD_GET_TARGET_INFO` (`0x03`) with the firmware attribute's bit set, as every JieLi RCSP session here already reads it. */
    private fun targetInfo(): ByteArray = frame(GET_TARGET_INFO, u32(1L shl TARGET_FIRMWARE) + byteArrayOf(0))

    /** `ADV_GET` (`0xC1`) with the battery attribute's bit set (left, right, case; top bit of each byte is charging). */
    private fun advGetBattery(): ByteArray = frame(ADV_GET, u32(1L shl ADV_BATTERY))

    /** `ADV_GET` (`0xC1`) with the key-settings attribute's bit set (channel, gesture, function triples). */
    private fun advGetKeys(): ByteArray = frame(ADV_GET, u32(1L shl ADV_KEYS))

    /** `GET_SYS_INFO` (`0x07`) for the public equalizer attribute (`0x10`). */
    private fun sysGetEq(): ByteArray = frame(GET_SYS, byteArrayOf(PUBLIC.toByte()) + u32(MASK_EQ.toLong()))

    private fun sysSetEq(mode: Int, gains: List<Int>): ByteArray =
        frame(SET_SYS, byteArrayOf(PUBLIC.toByte()) + RcspFrame.ltv(SYS_EQ, byteArrayOf(mode.toByte()) + ByteArray(EQ_BANDS) { gains[it].coerceIn(-128, 127).toByte() }))

    private fun advSetKey(side: Int, press: Int, function: Int): ByteArray =
        frame(ADV_SET, RcspFrame.ltv(ADV_KEYS, byteArrayOf(side.toByte(), press.toByte(), function.toByte())))

    override fun start(): List<ByteArray> = listOf(targetInfo(), sysGetEq(), advGetBattery(), advGetKeys())

    override fun poll(): List<ByteArray> = listOf(advGetBattery())

    override fun bytes(message: ByteArray): ByteArray = message

    override fun feed(bytes: ByteArray): Fed {
        val before = state
        var changed = false
        val answers = mutableListOf<Any>()
        for (f in parser.feed(bytes)) guarded {
            if (f.command) {
                if (f.wantsAnswer) outbox.add(RcspFrame.answer(f).bytes())
                when (f.opcode) {
                    SYS_UPDATE -> changed = takeSys(f.payload) || changed
                    ADV_REQUEST -> outbox.add(advGetKeys())
                }
                continue
            }
            answers.add(f.opcode)
            if (f.status != 0) continue
            when (f.opcode) {
                GET_TARGET_INFO -> takeTarget(f.payload)
                GET_SYS -> changed = takeSys(f.payload) || changed
                ADV_GET -> changed = takeAdv(f.payload) || changed
            }
        }
        return Fed(changed || state != before, answers)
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

    /** The public system information: one `FF` marker, then length-type-value records; only the equalizer is read. */
    private fun takeSys(data: ByteArray): Boolean {
        if (data.size < 2 || u8(data, 0) != PUBLIC) return false
        kept["sys"] = data.copyOf()
        var changed = false
        for ((type, v) in ltvs(data.copyOfRange(1, data.size))) {
            if (type == SYS_EQ) changed = takeEq(v) || changed
        }
        return changed
    }

    /** `mode, ten signed gains`: mode 0..6; only mode 6 keeps the gains as a custom curve. */
    private fun takeEq(v: ByteArray): Boolean {
        if (v.size != 1 + EQ_BANDS) return false
        val b0 = u8(v, 0)
        if (b0 and 0x80 != 0) return false
        val mode = b0 and 0x7F
        if (mode !in 0..EQ_CUSTOM) return false
        val gains = (1..EQ_BANDS).map { v[it].toInt() }
        val changed = eqMode != mode || eqGains != gains
        eqMode = mode
        eqGains = gains
        return changed
    }

    /** Battery attribute 0 and key-settings attribute 2 from an `ADV_GET` answer (or `ADV_ALL`). */
    private fun takeAdv(payload: ByteArray): Boolean {
        kept["adv"] = payload.copyOf()
        val attrs = RcspFrame.attributes(payload)
        // Left, right, case: the top bit is set while charging; 0 and over 100 are unknown.
        attrs[ADV_BATTERY]?.let { v ->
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
        var changed = false
        attrs[ADV_KEYS]?.let { v ->
            if (v.isNotEmpty() && v.size % 3 == 0) {
                keys = (0 until v.size / 3).map { i -> Triple(u8(v, i * 3), u8(v, i * 3 + 1), u8(v, i * 3 + 2)) }
                changed = keyRows() || changed
            }
        }
        return changed
    }

    private fun keyRows(): Boolean {
        var changed = false
        for ((side, press, function) in keys) {
            val pressName = KEY_PRESSES.getOrNull(press - 1) ?: continue
            if (side !in 1..2) continue
            val key = keyName(side, pressName)
            val token = KEY_FUNCTIONS.entries.firstOrNull { it.value == function }?.key ?: "function_$function"
            val options = KEY_FUNCTIONS.keys.toList().let { if (token in it) it else it + token }
            changed = choice(key, token, options) || changed
        }
        return changed
    }

    private fun choice(key: String, value: String?, options: List<String>): Boolean {
        val row = Setting.Choice(key, value, options)
        val changed = rows[key] != row
        rows[key] = row
        return changed
    }

    override val groups: List<SettingGroup> get() {
        val held = ALL_KEY_ROWS.mapNotNull { rows[it] }
        return if (held.isEmpty()) emptyList() else listOf(SettingGroup("ugreen_physical_keys", SettingTab.CONTROLS, held))
    }

    private fun publish(command: Command, value: Value) {
        current = current.copy(values = current.values + (command to value))
    }

    override fun takeOutbox(): List<ByteArray> = outbox.toList().also { outbox.clear() }

    override fun takeReadBacks(): List<ByteArray> = readBacks.toList().also { readBacks.clear() }

    override fun change(change: SettingChange): List<ByteArray>? {
        if (change !is SettingChange.Choice) return null
        val key = change.key
        if (key !in rows) return null
        for (side in 1..2) for ((index, pressName) in KEY_PRESSES.withIndex()) {
            if (key != keyName(side, pressName)) continue
            val function = KEY_FUNCTIONS[change.option] ?: return null
            val press = index + 1
            keys = keys.filterNot { it.first == side && it.second == press } + Triple(side, press, function)
            keyRows()
            readBacks.add(advGetKeys())
            return listOf(advSetKey(side, press, function))
        }
        return null
    }

    // The equalizer: six named presets (modes 0..5) on JieLi's ten fixed bands, and mode 6 as the custom curve.

    override val eq: Any? get() = eqReport

    override val eqBandsHz: List<Int> get() = BANDS_HZ

    override val eqRangeDb: Int get() = EQ_RANGE_DB

    override val eqPresetNames: List<String> get() = PRESET_NAMES

    override val eqPresetGains: Map<String, List<Double>>
        get() = PRESET_NAMES.indices.associate { i -> PRESET_NAMES[i] to PRESET_GAINS[i].map(Int::toDouble) }

    override val eqReport: BandEqReport?
        get() {
            if (!eqKnown) return null
            val mode = eqMode ?: return null
            val gains = eqGains ?: return null
            return BandEqReport(if (mode == EQ_CUSTOM) null else PRESET_NAMES.getOrNull(mode), gains)
        }

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        val index = PRESET_NAMES.indexOf(name)
        if (index < 0) return null
        val gains = PRESET_GAINS[index]
        eqMode = index
        eqGains = gains
        readBacks.add(sysGetEq())
        return listOf(sysSetEq(index, gains))
    }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? {
        if (!eqKnown || gains.size != EQ_BANDS) return null
        val clipped = gains.map { it.coerceIn(-128, 127) }
        eqMode = EQ_CUSTOM
        eqGains = clipped
        readBacks.add(sysGetEq())
        return listOf(sysSetEq(EQ_CUSTOM, clipped))
    }

    override val eqConfirmed: Boolean get() = model.equals("UGREEN Studio Max2", ignoreCase = true)

    override val eqRestoresOnConnect: Boolean get() = false

    override val eqReportsCustom: Boolean get() = true

    override val eqReportsState: Boolean get() = true

    /** Only the reads and writes listed here, and the answer this session gives back to the earbuds' own commands. */
    override fun allowed(message: ByteArray): Boolean {
        val f = RcspParser().feed(message).singleOrNull() ?: return false
        if (!f.command) return !f.wantsAnswer && f.status == 0 && f.payload.isEmpty()
        val d = f.payload.map { it.toInt() and 0xFF }
        return when (f.opcode) {
            GET_TARGET_INFO -> d.size == 5 && u32(d, 0) == (1L shl TARGET_FIRMWARE) && d[4] == 0
            GET_SYS -> d.size == 5 && d[0] == PUBLIC && u32(d, 1) == MASK_EQ.toLong()
            SET_SYS -> d.size >= 3 && d[0] == PUBLIC && sysAllowed(f.payload.copyOfRange(1, f.payload.size))
            ADV_GET -> d.size == 4 && (u32(d, 0) == 1L shl ADV_BATTERY || u32(d, 0) == 1L shl ADV_KEYS)
            ADV_SET -> advAllowed(f.payload)
            else -> false
        }
    }

    private fun sysAllowed(data: ByteArray): Boolean {
        val entries = ltvs(data)
        if (entries.size != 1) return false
        val (type, v) = entries[0]
        return type == SYS_EQ && v.size == 1 + EQ_BANDS && u8(v, 0) in 0..EQ_CUSTOM
    }

    private fun advAllowed(data: ByteArray): Boolean {
        val entries = ltvs(data)
        if (entries.size != 1) return false
        val (type, v) = entries[0]
        return type == ADV_KEYS && v.size == 3 && u8(v, 0) in 1..2 && u8(v, 1) in 1..KEY_PRESSES.size && u8(v, 2) in KEY_FUNCTIONS.values
    }

    /** Length-type-value records; the length counts the type byte. Stops at the first that does not fit. */
    private fun ltvs(data: ByteArray): List<Pair<Int, ByteArray>> {
        val out = ArrayList<Pair<Int, ByteArray>>()
        var at = 0
        while (at + 2 <= data.size) {
            val length = u8(data, at)
            if (length < 1 || at + 1 + length > data.size) break
            out.add(u8(data, at + 1) to data.copyOfRange(at + 2, at + 1 + length))
            at += 1 + length
        }
        return out
    }

    private fun u8(data: ByteArray, at: Int): Int = data[at].toInt() and 0xFF

    private fun u32(data: List<Int>, at: Int): Long =
        ((data[at].toLong() shl 24) or (data[at + 1].toLong() shl 16) or (data[at + 2].toLong() shl 8) or data[at + 3].toLong())

    private companion object {
        const val GET_TARGET_INFO = 0x03
        const val GET_SYS = 0x07
        const val SET_SYS = 0x08
        const val SYS_UPDATE = 0x09
        const val ADV_SET = 0xC0
        const val ADV_GET = 0xC1
        const val ADV_REQUEST = 0xC4
        const val PUBLIC = 0xFF
        const val TARGET_FIRMWARE = 5
        const val ADV_BATTERY = 0
        const val ADV_KEYS = 2
        const val SYS_EQ = 4
        const val MASK_EQ = 0x10
        const val EQ_BANDS = 10
        const val EQ_CUSTOM = 6
        const val EQ_RANGE_DB = 12

        val BANDS_HZ: List<Int> = listOf(31, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
        val PRESET_NAMES: List<String> = listOf("Natural", "Rock", "Pop", "Classical", "Jazz", "Country")
        val PRESET_GAINS: List<List<Int>> = listOf(
            listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
            listOf(-2, 0, 2, 4, -2, -2, 0, 0, 4, 4),
            listOf(3, 1, 0, -2, -4, -4, -2, 0, 1, 2),
            listOf(0, 8, 8, 4, 0, 0, 0, 0, 2, 2),
            listOf(0, 0, 0, 4, 4, 4, 0, 2, 3, 4),
            listOf(-2, 0, 0, 2, 2, 0, 0, 0, 4, 4),
        )
        val KEY_PRESSES: List<String> = listOf("single", "double", "triple", "long")
        val KEY_FUNCTIONS: Map<String, Int> = linkedMapOf(
            "none" to 0, "previous" to 3, "next" to 4, "play_pause" to 5, "answer" to 6,
            "hang_up" to 7, "call_back" to 8, "volume_up" to 9, "volume_down" to 10, "take_photo" to 11,
        )
        val ALL_KEY_ROWS: List<String> = (1..2).flatMap { side -> KEY_PRESSES.map { keyName(side, it) } }

        fun keyName(side: Int, press: String): String = "ugreen_jieli_key_${side}_$press"
    }
}
