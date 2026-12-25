package io.github.omegadestroyer.pairfree.protocol.qcy

import io.github.omegadestroyer.pairfree.protocol.sortedByKey
import io.github.omegadestroyer.pairfree.protocol.EqBandTune

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.GattEnvelope
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab

/**
 * One connection to QCY earbuds on a JieLi chip (docs/qcy/PROTOCOL.md section 6). QCY's app talks to them
 * through JieLi's RCSP, and most of what it sends is QCY's own items inside RCSP's custom command: noise
 * control and the switches. The older JieLi models keep the battery, game mode, in-ear detection, sleep mode
 * and balance among JieLi's own settings attributes (ADV) instead, and give their firmware in JieLi's target
 * info; the newer ones (QcyProtocol.JIELI_CUSTOM) keep only in-ear detection and balance there, and give the
 * battery and firmware as QCY's items.
 *
 * So the settings logic is [QcySession]'s, and this turns its messages into RCSP frames and RCSP answers back
 * into QCY items. No authentication is involved: JieLi's (RcspAuth) is in its firmware-update and watch SDKs
 * only, which QCY's app uses for nothing else.
 */
public class QcyJieliSession(
    override val model: QcyModel?,
    advert: QcyAdvert? = null,
    /** The newer JieLi models, whose settings all travel in the custom command: the model's protocol, or for a model PairFree does not know the app's rule ([QcyModels.protocolOf]). */
    private val customOnly: Boolean = model?.protocol == QcyProtocol.JIELI_CUSTOM,
) : QcyControl {
    private val inner = QcySession(model, advert, audioApp = model == null && customOnly)
    private val jieliNoise = model?.jieliNoise == true
    private var keyTable: Map<Int, Int> = emptyMap()   // the touch controls as last read or written, key to QCY's action number
    private var noiseMode: Int? = null                  // the mode byte of the last noise mode attribute
    private var noiseRange: List<Int>? = null            // the last noise mode attribute after its mode byte: length, then the minimum, maximum and current gain
    private val parser = RcspParser()
    private var sn = 0
    private val writes = mutableSetOf<Int>()   // the sequence numbers of custom commands that write, whose answers are not read
    private val outbox = mutableListOf<ByteArray>()
    private var tracked = 0   // the attributes read on opening, read again when the earbuds ask
    private val _replies = linkedMapOf<String, ByteArray>()

    override val state: EarbudState get() = inner.state
    override val groups: List<SettingGroup>
        get() {
            val groups = inner.groups
            val strength = strengthRows()
            if (strength.isEmpty()) return groups
            // The noise group is missing while the shared control has no row of its own to show.
            return if (groups.any { it.key == NOISE_GROUP }) groups.map { g -> if (g.key == NOISE_GROUP) g.copy(settings = g.settings + strength) else g }
            else listOf(SettingGroup(NOISE_GROUP, SettingTab.HOME, strength)) + groups
        }
    override val firmware: String? get() = inner.firmware
    override val replies: Map<String, ByteArray> get() = _replies + inner.replies
    override val service: String get() = JieliWire.SERVICE

    private fun nextSn(): Int = sn.also { sn = (sn + 1) and 0xFF }

    private fun frame(opcode: Int, payload: ByteArray): ByteArray =
        GattEnvelope.write(JieliWire.WRITE_SHORT, RcspFrame(command = true, wantsAnswer = true, opcode = opcode, sn = nextSn(), payload = payload).bytes())

    private fun bit(type: Int): Int = 1 shl type

    /** The read of JieLi's EQ setting: the public system information with the mask for attribute 4 (`CommandBuilder.buildGetEqValueCmd`). */
    private fun sysGetEq(): ByteArray {
        val mask = bit(JieliWire.SYS_EQ)
        return frame(JieliWire.GET_SYS_INFO, byteArrayOf(JieliWire.SYS_PUBLIC.toByte(), (mask shr 24).toByte(), (mask shr 16).toByte(), (mask shr 8).toByte(), mask.toByte()))
    }

    /**
     * The write of JieLi's EQ setting (`CommandBuilder.buildSetEqValueCmd`): attribute 4 with eleven bytes, the EQ type and a gain per band in signed whole dB,
     * padded with zeros to ten bands. [characteristic] is what QCY's EQ characteristic would carry: the type, then the gains.
     */
    private fun sysSetEq(characteristic: ByteArray): ByteArray {
        val data = ByteArray(11)
        characteristic.copyInto(data, 0, 0, minOf(characteristic.size, 11))
        return frame(JieliWire.SET_SYS_INFO, byteArrayOf(JieliWire.SYS_PUBLIC.toByte()) + RcspFrame.ltv(JieliWire.SYS_EQ, data))
    }

    private fun advGet(mask: Int): ByteArray = frame(JieliWire.ADV_GET, byteArrayOf((mask shr 24).toByte(), (mask shr 16).toByte(), (mask shr 8).toByte(), mask.toByte()))

    /** On opening: what QCY's session asks for, its reads of the attributes in one. */
    override fun start(): List<ByteArray> = translate(inner.start(), opening = true)

    /**
     * The battery read, to send again now and then; on the older models, while no EQ has been reported, the EQ read goes with it: QCY's app reads it again when its EQ screen opens, and
     * the first read at opening, among the others, may have been dropped (issue #75: a T13 ANC2 never showed an equalizer).
     */
    override fun batteryRequests(): List<ByteArray> = translate(inner.batteryRequests()) + if (!customOnly && inner.eq == null && model?.eq != null) listOf(sysGetEq()) else emptyList()

    override fun takeReadBacks(): List<ByteArray> = translate(inner.takeReadBacks())

    override fun takeOutbox(): List<ByteArray> = outbox.toList().also { outbox.clear() } + translate(inner.takeOutbox())

    override fun startFitTest(): List<ByteArray>? = inner.startFitTest()?.let(::translate)

    override fun set(command: Command, value: Int): List<ByteArray>? = inner.set(command, value)?.let(::translate)

    override fun change(change: SettingChange): List<ByteArray>? {
        // The JieLi noise mode's own strength slider only on the models whose panel gives their mode one (`strength`); every other
        // `anc_scene_level` and `transparency_strength` is QCY's item 17, which QcySession writes.
        if (change is SettingChange.Level && change.key in STRENGTH_KEYS && strengthMode() != null) return strengthWrite(change.value)
        return inner.change(change)?.let(::translate)
    }

    /**
     * The strength of the noise mode in use, on the models whose panel gives that mode a slider (`strength`, the panel's `progress` 100): JieLi's current gain as a
     * percent of the range the earbuds reported, as QCY's app sets it (`QCYConnectManager.setNoiseLevelPercent`: minimum + (maximum - minimum) * percent / 100).
     */
    private fun strengthRows(): List<Setting> {
        val mode = strengthMode() ?: return emptyList()
        val range = noiseRange ?: return emptyList()
        val span = range[2] - range[1]
        if (span <= 0) return emptyList()
        return listOf(Setting.Level(if (mode.mode == "transparency") "transparency_strength" else "anc_scene_level", ((range[3] - range[1]) * 100 / span).coerceIn(0, 100), 0, 100))
    }

    private fun strengthMode(): QcyNoiseMode? = noiseMode?.let { m -> model?.anc?.firstOrNull { (m shl 16) in it.from..it.to }?.takeIf { it.strength } }

    private fun strengthWrite(percent: Int): List<ByteArray>? {
        if (!jieliNoise || strengthMode() == null) return null
        val range = noiseRange ?: return null
        val gain = range[1] + (range[2] - range[1]) * percent.coerceIn(0, 100) / 100
        noiseRange = listOf(range[0], range[1], range[2], gain)
        return listOf(noiseWrite(noiseMode ?: return null) ?: return null)
    }

    /**
     * The parametric EQ, which travels as QCY's items in the custom command, and on the older models JieLi's own EQ setting (system information
     * attribute 4, [sysGetEq] and [sysSetEq]), which carries what QCY's EQ characteristic does. The newer models keep only the parametric one.
     */
    override val eq: QcyEq? get() = inner.eq?.takeIf { inner.parametricOnly || !customOnly }

    override fun eqCustom(gains: List<Int>): List<ByteArray>? = inner.eqCustom(gains)?.takeIf { inner.parametricOnly || !customOnly }?.let(::translate)
    override fun eqCustom(gains: List<Int>, tune: List<EqBandTune>): List<ByteArray>? = inner.eqCustom(gains, tune)?.takeIf { inner.parametricOnly }?.let(::translate)

    /**
     * A parametric preset goes as the parametric EQ. One that is a curve on the model's own bands goes as QCY's app sends it on an older JieLi model
     * (`QCYConnectManager.setEQData`, `JLDeviceImpl.setEQ`): JieLi's EQ setting with the preset's id as the type and every gain `7F`, which the earbuds
     * take as "the preset of that type". The id is the panel's own where it has one, else the preset's place in its list from 1 (`ControlpanelJSONManager.analyseEQJSON`); no JieLi model's graphic presets carry an `id`, so the place is it.
     */
    override fun eqPreset(name: String): List<ByteArray>? {
        inner.eqPreset(name)?.takeIf { inner.parametricOnly }?.let { return translate(it) }
        if (customOnly || model?.eq?.paramPresets.orEmpty().any { it.name == name }) return null
        val id = (model?.eq?.presets?.indexOf(name)?.takeIf { it >= 0 } ?: return null) + 1
        inner.presetTypeSent(id)
        return listOf(sysSetEq(byteArrayOf(id.toByte()) + ByteArray(PRESET_BANDS) { PRESET_GAIN }))
    }

    /** The JieLi settings attribute that holds a QCY item on this model, or null when it goes in the custom command. */
    private fun attribute(item: Int): Int? = when (item) {
        QcyItem.IN_EAR, QcyItem.WEARING -> JieliWire.ADV_IN_EAR
        QcyItem.GAME_MODE -> JieliWire.ADV_WORK_MODE.takeUnless { customOnly }
        QcyItem.SLEEP_MODE -> JieliWire.ADV_SLEEP_MODE.takeUnless { customOnly }
        QcyItem.BALANCE -> JieliWire.ADV_BALANCE   // on every JieLi model (BtRcspOpImpl.setVolumeBalance)
        QcyItem.ANC_SETTING -> JieliWire.ADV_NOISE_MODE.takeIf { jieliNoise }   // the control panel's older noise screen: JieLi's own noise mode
        else -> null
    }

    /** A QCY item's value as its JieLi attribute takes it: game mode is JieLi's work mode, 2 for game and 1 for normal. */
    private fun attributeValue(e: QcyEntry): ByteArray = when (e.item) {
        QcyItem.GAME_MODE -> byteArrayOf(if (e.u8(0) == 1) WORK_GAME else WORK_NORMAL)
        else -> byteArrayOf(e.value[0])
    }

    /**
     * QCY's session's messages as RCSP frames: items in the custom command, or JieLi's attributes, all reads of
     * attributes in one. Its read of QCY's version characteristic becomes JieLi's target info, which JieLi's SDK
     * reads on every connection, and on the newer models QCY's version item as well; its battery read becomes
     * JieLi's battery attribute on the older models and QCY's battery item on the newer ones, as QCY's app asks.
     */
    private fun translate(envelopes: List<ByteArray>, opening: Boolean = false): List<ByteArray> {
        var mask = 0
        val out = mutableListOf<ByteArray>()
        for (e in envelopes) {
            val o = GattEnvelope.out(e) ?: continue
            if (o.operation == GattEnvelope.READ) {
                when (o.short) {
                    QcyWire.VERSION_SHORT -> {
                        out += targetInfo()
                        if (customOnly) out += request(QcyItem.VERSION)
                    }
                    QcyWire.BATTERY_SHORT -> if (customOnly) out += request(QcyItem.BATTERY) else mask = mask or bit(JieliWire.ADV_BATTERY)
                    QcyWire.KEYS_SHORT -> if (customOnly) out += request(QcyItem.KEY_FUNCTION) else mask = mask or bit(JieliWire.ADV_KEY_SETTINGS)
                    QcyWire.EQ_SHORT -> if (!customOnly) out += sysGetEq()
                }
                continue
            }
            if (o.short == QcyWire.KEYS_SHORT) {
                out += keyWrites(o.value)
                continue
            }
            if (o.short == QcyWire.EQ_SHORT) {
                if (!customOnly) out += sysSetEq(o.value)
                continue
            }
            if (o.short != QcyWire.COMMAND_SHORT) continue
            for (entry in QcyPacket.parse(o.value)) {
                if (jieliNoise && entry.item == QcyItem.ANC_SETTING && entry.value.size >= 3) {
                    noiseWrite(entry.u8(0))?.let { out += it }
                    continue
                }
                if (entry.item == QcyItem.REQUEST && entry.value.isNotEmpty()) {
                    val type = attribute(entry.u8(0))
                    if (type != null) mask = mask or bit(type) else out += custom(entry)
                    continue
                }
                if (entry.value.isEmpty()) continue
                val type = attribute(entry.item)
                out += if (type != null) frame(JieliWire.ADV_SET, RcspFrame.ltv(type, attributeValue(entry))) else custom(entry)
            }
        }
        if (opening) tracked = mask
        if (mask != 0) out += advGet(mask)
        return out
    }

    /**
     * The touch controls QCY's session wrote as a whole table, as the keys that changed: a new JieLi device takes one key and action in
     * the custom command (item 2B), an older one the JieLi key settings attribute with the earbud, the gesture and the action
     * (QCY's action 0 is 127 there), as QCY's app writes (JLDeviceImpl.setBtnClickFunction).
     */
    private fun keyWrites(table: ByteArray): List<ByteArray> {
        val next = (0 until table.size / 2).associate { (table[it * 2].toInt() and 0xFF) to (table[it * 2 + 1].toInt() and 0xFF) }
        val out = next.filter { (k, a) -> keyTable[k] != a }.map { (k, a) ->
            if (customOnly) {
                custom(QcyEntry(QcyItem.KEY_FUNCTION, byteArrayOf(k.toByte(), a.toByte())))
            } else {
                val side = if (k % 2 == 1) 1 else 2
                frame(JieliWire.ADV_SET, RcspFrame.ltv(JieliWire.ADV_KEY_SETTINGS, byteArrayOf(side.toByte(), ((k + 1) / 2).toByte(), (if (a == 0) KEY_NONE else a).toByte())))
            }
        }
        keyTable = keyTable + next
        return out
    }

    /** A noise mode (the panel's number: 1 on, 2 off, 3 transparency) as JieLi's noise mode attribute, with the gains the earbuds last reported (NoiseMode.toData). */
    private fun noiseWrite(mode: Int): ByteArray? {
        val range = noiseRange ?: return null
        fun two(v: Int) = byteArrayOf((v shr 8).toByte(), v.toByte())
        return frame(JieliWire.ADV_SET, RcspFrame.ltv(JieliWire.ADV_NOISE_MODE, byteArrayOf(mode.toByte(), range[0].toByte()) + two(range[1]) + two(range[2]) + two(range[3])))
    }

    /** The firmware version from JieLi's target info: only that attribute, so not the earbuds' address. */
    private fun targetInfo(): ByteArray {
        val mask = bit(JieliWire.TARGET_FIRMWARE)
        return frame(JieliWire.GET_TARGET_INFO, byteArrayOf((mask shr 24).toByte(), (mask shr 16).toByte(), (mask shr 8).toByte(), mask.toByte(), 0))
    }

    private fun request(item: Int): ByteArray = custom(QcyEntry(QcyItem.REQUEST, byteArrayOf(item.toByte())))

    /** One QCY item in RCSP's custom command, without QCY's own header (JLDeviceImpl.sendCustomCMD). */
    private fun custom(e: QcyEntry): ByteArray {
        // A sequence number comes round again after 256 frames: a write's that was never answered must not hide a later request's answer.
        if (e.item != QcyItem.REQUEST) writes += sn else writes -= sn
        return customFrame(e)
    }

    private fun customFrame(e: QcyEntry): ByteArray = frame(JieliWire.CUSTOM, byteArrayOf(e.item.toByte(), e.value.size.toByte()) + e.value)

    /** False for what PairFree never sends: JieLi's reboot, function and system writes, and QCY's forbidden items in the custom command. */
    override fun allowed(envelope: ByteArray): Boolean {
        val o = GattEnvelope.out(envelope) ?: return false
        if (o.operation != GattEnvelope.WRITE || o.short != JieliWire.WRITE_SHORT) return false
        val f = RcspParser().feed(o.value).singleOrNull() ?: return false
        if (!f.command) return true
        return when (f.opcode) {
            in JieliWire.NEVER_SEND -> false
            JieliWire.CUSTOM -> QcyPacket.parse(f.payload).none { it.item in QcyItem.NEVER_SEND }
            JieliWire.ADV_SET -> RcspFrame.attributes(f.payload).keys.all { it in WRITABLE }
            // The only system information PairFree reads or writes is the EQ attribute of the public function, as QCY's app does.
            JieliWire.GET_SYS_INFO -> f.payload.size == 5 && (f.payload[0].toInt() and 0xFF) == JieliWire.SYS_PUBLIC && f.payload.copyOfRange(1, 5).contentEquals(byteArrayOf(0, 0, 0, bit(JieliWire.SYS_EQ).toByte()))
            JieliWire.SET_SYS_INFO -> f.payload.size == 14 && (f.payload[0].toInt() and 0xFF) == JieliWire.SYS_PUBLIC && RcspFrame.attributes(f.payload.copyOfRange(1, f.payload.size)).keys == setOf(JieliWire.SYS_EQ)
            else -> f.opcode in SENT
        }
    }

    override fun receive(envelope: ByteArray): Boolean {
        val message = GattEnvelope.parse(envelope) ?: return false
        if (message.short != JieliWire.NOTIFY_SHORT) return false
        var changed = false
        for (f in parser.feed(message.value)) {
            if (f.command) {
                // The earbuds' own commands: answer those that want it, read QCY's items in a custom one, and
                // on the older models read the attributes again when the earbuds ask for it (C4), as QCY's app does.
                if (f.wantsAnswer) outbox += GattEnvelope.write(JieliWire.WRITE_SHORT, RcspFrame.answer(f).bytes())
                if (f.opcode == JieliWire.CUSTOM) changed = items(f.payload) || changed
                if (f.opcode == JieliWire.SYS_INFO_AUTO_UPDATE) changed = systemInfo(f.payload) || changed
                if (f.opcode == JieliWire.ADV_REQUEST_OPERATION && !customOnly && tracked != 0) outbox += advGet(tracked)
                continue
            }
            // What the earbuds said to the read or write of the EQ setting, kept for the device report whatever it was: older QCY models' EQ has not been seen answering yet (issue #75).
            if (f.opcode == JieliWire.GET_SYS_INFO || f.opcode == JieliWire.SET_SYS_INFO) {
                _replies["sys ${if (f.opcode == JieliWire.GET_SYS_INFO) "read" else "write"} status ${f.status}"] = f.payload.copyOf(minOf(f.payload.size, 16))
            }
            if (f.status != 0) continue
            when (f.opcode) {
                // The newer models' firmware is QCY's version item, as QCY's app shows it; the target info's is kept for the report.
                JieliWire.GET_TARGET_INFO -> RcspFrame.attributes(f.payload)[JieliWire.TARGET_FIRMWARE]?.takeIf { it.size >= 2 }?.let { v ->
                    _replies["target ${JieliWire.TARGET_FIRMWARE}"] = v.copyOf()
                    if (customOnly) return@let
                    val code = ((v[0].toInt() and 0xFF) shl 8) or (v[1].toInt() and 0xFF)
                    val version = "${code shr 12 and 0xF}.${code shr 8 and 0xF}.${code shr 4 and 0xF}.${code and 0xF}"
                    changed = inner.receive(GattEnvelope.received(QcyWire.VERSION_SHORT, version.encodeToByteArray())) || changed
                }
                JieliWire.ADV_GET -> changed = attributes(RcspFrame.attributes(f.payload)) || changed
                JieliWire.GET_SYS_INFO -> changed = systemInfo(f.payload) || changed
                // An answer to a write is not read: QCY's app ignores it (JLDeviceImpl.sendCustomCMD's callback is empty) and reads only the answers to its
                // requests (getCustomCMDInfo) and the earbuds' own custom commands. A MeloBuds N65 showed the same fit result after every start (issue #190).
                JieliWire.CUSTOM -> if (!writes.remove(f.sn)) changed = items(f.payload) || changed
            }
        }
        return changed
    }

    /**
     * QCY's items as the earbuds sent them in a custom command or answer. The battery and version items carry
     * what QCY's own characteristics do (QCY's app reads them alike, BatteryDataBean and VersionDataBean).
     */
    private fun items(raw: ByteArray): Boolean {
        if (raw.isEmpty() || raw.size > 0xFF) return false
        var changed = false
        val rest = mutableListOf<QcyEntry>()
        for (e in QcyPacket.parse(raw)) {
            when (e.item) {
                QcyItem.BATTERY -> changed = inner.receive(GattEnvelope.received(QcyWire.BATTERY_SHORT, e.value)) || changed
                QcyItem.VERSION -> changed = inner.receive(GattEnvelope.received(QcyWire.VERSION_SHORT, e.value)) || changed
                QcyItem.KEY_FUNCTION -> {
                    keyTable = keyTable + (0 until e.value.size / 2).associate { e.u8(it * 2) to e.u8(it * 2 + 1) }
                    rest += e
                }
                else -> rest += e
            }
        }
        if (rest.isNotEmpty()) changed = inner.receive(GattEnvelope.received(QcyWire.SETTINGS_SHORT, QcyPacket.build(*rest.toTypedArray()))) || changed
        return changed
    }

    /**
     * System information as the earbuds sent it, after a read or on their own: the function, then attributes. Only the EQ (attribute 4: the type and ten gains)
     * is used; it is the content of QCY's EQ characteristic (`ParseHelper.convertToEqInfo`, then `EQDataBean`).
     */
    private fun systemInfo(payload: ByteArray): Boolean {
        if (payload.size < 2 || (payload[0].toInt() and 0xFF) != JieliWire.SYS_PUBLIC) return false
        val eq = RcspFrame.attributes(payload.copyOfRange(1, payload.size))[JieliWire.SYS_EQ]?.takeIf { it.isNotEmpty() } ?: return false
        _replies["sys ${JieliWire.SYS_EQ}"] = eq.copyOf()
        // A short value (no gains) is the type alone: QCY's app fills the gains with zeros.
        val value = if (eq.size >= 11) eq else eq.copyOf(11)
        return inner.receive(GattEnvelope.received(QcyWire.EQ_SHORT, value))
    }

    /** JieLi's settings attributes as the QCY items QCY's session reads. */
    private fun attributes(attrs: Map<Int, ByteArray>): Boolean {
        var changed = false
        val entries = mutableListOf<QcyEntry>()
        for ((type, v) in attrs) {
            if (type == JieliWire.ADV_DEVICE_NAME || type == JieliWire.ADV_PRODUCT || v.isEmpty()) continue
            _replies["adv $type"] = v.copyOf()
            when (type) {
                JieliWire.ADV_BATTERY -> changed = inner.receive(GattEnvelope.received(QcyWire.BATTERY_SHORT, v.copyOf(3))) || changed
                JieliWire.ADV_WORK_MODE -> entries += QcyEntry(QcyItem.GAME_MODE, byteArrayOf(if (v[0] == WORK_GAME) 1 else 2))
                JieliWire.ADV_NOISE_MODE -> if (jieliNoise) {
                    // Mode, the length of what follows, then the minimum, maximum and current gain in two bytes each (NoiseMode.parseData).
                    fun two(at: Int) = if (at + 1 < v.size) ((v[at].toInt() and 0xFF) shl 8) or (v[at + 1].toInt() and 0xFF) else 0
                    val length = if (v.size > 1) v[1].toInt() and 0xFF else 0
                    noiseMode = v[0].toInt() and 0xFF
                    noiseRange = listOf(length, two(2), two(4), two(6))
                    entries += QcyEntry(QcyItem.ANC_SETTING, byteArrayOf(v[0], 0, 0))
                }
                JieliWire.ADV_KEY_SETTINGS -> {
                    // Triples of earbud (1 left, 2 right), gesture (1 tap, 2 double, 3 triple, 4, 5 hold) and action (127 is none), as QCY's key numbers.
                    val unsorted = mutableMapOf<Int, Int>()
                    for (at in 0 until v.size / 3) {
                        val side = v[at * 3].toInt() and 0xFF
                        val gesture = v[at * 3 + 1].toInt() and 0xFF
                        val action = v[at * 3 + 2].toInt() and 0xFF
                        if (side in 1..2 && gesture in 1..5) unsorted[gesture * 2 - 2 + side] = if (action == KEY_NONE) 0 else action
                    }
                    val table = unsorted.sortedByKey()
                    keyTable = keyTable + table
                    entries += QcyEntry(QcyItem.KEY_FUNCTION, table.flatMap { (k, a) -> listOf(k.toByte(), a.toByte()) }.toByteArray())
                }
                JieliWire.ADV_IN_EAR -> entries += QcyEntry(QcyItem.IN_EAR, byteArrayOf(v[0]))
                JieliWire.ADV_SLEEP_MODE -> entries += QcyEntry(QcyItem.SLEEP_MODE, byteArrayOf(v[0]))
                JieliWire.ADV_BALANCE -> entries += QcyEntry(QcyItem.BALANCE, byteArrayOf(v[0]))
            }
        }
        if (entries.isNotEmpty()) changed = inner.receive(GattEnvelope.received(QcyWire.SETTINGS_SHORT, QcyPacket.build(*entries.toTypedArray()))) || changed
        return changed
    }

    private companion object {
        const val WORK_NORMAL: Byte = 1
        const val WORK_GAME: Byte = 2
        const val KEY_NONE = 127
        const val PRESET_GAIN: Byte = 0x7F   // the gain QCY's app sends with a preset's type: the earbuds apply their own preset
        const val PRESET_BANDS = 10          // JieLi's EQ setting holds ten gains
        const val NOISE_GROUP = "noise"
        val STRENGTH_KEYS = setOf("anc_scene_level", "transparency_strength")

        /** The settings attributes PairFree writes. */
        val WRITABLE = setOf(JieliWire.ADV_IN_EAR, JieliWire.ADV_WORK_MODE, JieliWire.ADV_SLEEP_MODE, JieliWire.ADV_BALANCE, JieliWire.ADV_KEY_SETTINGS, JieliWire.ADV_NOISE_MODE)

        /** The other commands PairFree sends. */
        val SENT = setOf(JieliWire.GET_TARGET_INFO, JieliWire.ADV_GET)
    }
}
