package io.github.omegadestroyer.pairfree.protocol.walkers

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab

/** One command of AudioWise's hearing protocol: its group (0 device, 1 DSP, 2 hearing) and id. */
public data class WalkersAudioWiseId(val group: Int, val id: Int) {
    public val key: Int get() = (group shl 8) or id
}

/** A frame from the earbuds: an answer or a notification, with the data after its header and, for the hearing group, its status. */
public class WalkersAudioWiseReply(public val id: WalkersAudioWiseId, public val notification: Boolean, public val status: Int, public val data: ByteArray)

/**
 * The Disrupter's frames over the standard serial service: requests `50 41 0B seq len op id n data`, replies `50 49 type ...(5) length(2, low byte first) body`
 * (docs/walkers/PROTOCOL.md section 6).
 */
public object WalkersAudioWiseFrame {
    private const val WRITE = 0x80
    private const val NOTIFY = 0x40
    public const val ACK_TYPE: Int = 0x01
    public const val DATA_TYPE: Int = 0x0B

    /** A request; the sequence number at byte 3 is filled in when it goes out. */
    public fun request(id: WalkersAudioWiseId, write: Boolean, data: ByteArray = ByteArray(0)): ByteArray {
        val frame = ByteArray(8 + data.size)
        frame[0] = 0x50
        frame[1] = 0x41
        frame[2] = DATA_TYPE.toByte()
        frame[4] = (3 + data.size).toByte()
        frame[5] = ((if (write) WRITE else 0) or id.group).toByte()
        frame[6] = id.id.toByte()
        frame[7] = data.size.toByte()
        data.copyInto(frame, 8)
        return frame
    }

    /** The id a request of [request] asks for, and whether it writes; null when [frame] is not one. */
    public fun idOf(frame: ByteArray): Pair<WalkersAudioWiseId, Boolean>? {
        if (frame.size < 8 || frame[0] != 0x50.toByte() || frame[1] != 0x41.toByte() || frame[2] != DATA_TYPE.toByte()) return null
        if ((frame[4].toInt() and 0xFF) != frame.size - 5 || (frame[7].toInt() and 0xFF) != frame.size - 8) return null
        val op = frame[5].toInt() and 0xFF
        return WalkersAudioWiseId(op and 0x3F, frame[6].toInt() and 0xFF) to (op and WRITE != 0)
    }

    /**
     * Takes one whole frame's [body] (after the 10-byte header). [asked] is the request last sent: the reply echoes its id, and the app takes the group from the
     * request. Null for a body too short to read.
     */
    public fun reply(body: ByteArray, asked: WalkersAudioWiseId?): WalkersAudioWiseReply? {
        if (body.size < 3) return null
        val op = body[0].toInt() and 0xFF
        val id = body[1].toInt() and 0xFF
        val notification = op and NOTIFY != 0
        val group = if (!notification && asked != null && asked.id == id) asked.group else op and 0x3F
        val hearing = !notification && group == 2
        val from = if (hearing) 4 else 3
        if (body.size < from) return null
        return WalkersAudioWiseReply(WalkersAudioWiseId(group, id), notification, if (hearing) body[3].toInt() and 0xFF else 0, body.copyOfRange(from, body.size))
    }
}

/** Splits the serial stream into AudioWise's frames by their length field. */
public class WalkersAudioWiseReader {
    private var buffer = ByteArray(0)

    /** The whole frames (header included) that [bytes] completes. */
    public fun feed(bytes: ByteArray): List<ByteArray> {
        buffer += bytes
        val out = ArrayList<ByteArray>()
        while (true) {
            var start = 0
            while (start < buffer.size && !(buffer[start] == 0x50.toByte() && (start + 1 >= buffer.size || buffer[start + 1] == 0x49.toByte()))) start++
            if (start > 0) buffer = buffer.copyOfRange(start, buffer.size)
            if (buffer.size < HEADER) break
            val length = (buffer[8].toInt() and 0xFF) or ((buffer[9].toInt() and 0xFF) shl 8)
            if (length > MAX_BODY) {
                buffer = buffer.copyOfRange(2, buffer.size)
                continue
            }
            if (buffer.size < HEADER + length) break
            out.add(buffer.copyOfRange(0, HEADER + length))
            buffer = buffer.copyOfRange(HEADER + length, buffer.size)
        }
        return out
    }

    private companion object {
        const val HEADER = 10
        const val MAX_BODY = 512
    }
}

/**
 * The Disrupter: battery, ambient volume with Ear Balance, Listening Focus and Listening Mode (one mode number on the wire), Max Protection or Life Style,
 * Noise Cancelling in Life Style, and the ten-band equalizer with its preamp. PairFree sends only the group, id and data shapes of [allowed]; the firmware
 * update, reboot and reset frames of AudioWise's SDK are not among them.
 */
public class WalkersAudioWiseTalk(public val model: WalkersModel?) : WalkersTalk(), BandEq {
    private val reader = WalkersAudioWiseReader()
    private var sequence = 0
    private var lastSent: WalkersAudioWiseId? = null
    private var lastWrite = false

    private var status: Int? = null
    private var batteryRaw: ByteArray? = null
    private var modeIndex: Int? = null
    private var volume: Pair<Int, Int>? = null
    private var ambientOn: Boolean? = null
    private var ambientMode: Int? = null
    private var noiseCancelling: Boolean? = null
    private var eqOn: Boolean? = null
    private var bands: List<Int>? = null
    private var preamp: Int? = null

    /** Ids the earbuds answered with a failure status. */
    public val refused: MutableSet<Int> = LinkedHashSet()

    override val pacing: Pacing = Pacing(replyMs = 2_000L, gapMs = 30L, pollMs = 0L)

    private val volumeMax: Int get() = model?.volumeMax ?: DEFAULT_MAX

    override val groups: List<SettingGroup>
        get() {
            val sound = ArrayList<Setting>()
            val v = shownVolume()
            if (v != null) sound.add(WalkersVolume.rows(v.first, v.second, volumeMax))
            modeIndex?.let {
                sound.add(Setting.Choice(FOCUS, FOCUSES.getOrNull(it / LISTENING_MODES.size), FOCUSES))
                sound.add(Setting.Choice(LISTENING, LISTENING_MODES.getOrNull(it % LISTENING_MODES.size), LISTENING_MODES))
            }
            val mode = ambientMode
            val protection = ArrayList<Setting>()
            var protectionGroup = MODE_GROUP
            if (mode != null) {
                protection.add(Setting.Choice(AMBIENT_MODE, modeName(mode), AMBIENT_MODES))
                if (mode == LIFE_STYLE) {
                    protectionGroup = MODE_GROUP_LIFE
                    noiseCancelling?.let { protection.add(Setting.Toggle(NOISE_CANCELLING, it)) }
                } else if (mode == MAX_PROTECTION) {
                    protectionGroup = MODE_GROUP_MAX
                }
            }
            val sides = v?.let { WalkersVolume.balanceRows(it.first, it.second, volumeMax) }.orEmpty()
            val eqRows = ArrayList<Setting>()
            eqOn?.let { eqRows.add(Setting.Toggle(EQ_ON, it)) }
            preamp?.let { eqRows.add(Setting.Level(PREAMP, it.coerceIn(WalkersEqTable.PREAMP_MIN_DB, WalkersEqTable.PREAMP_MAX_DB), WalkersEqTable.PREAMP_MIN_DB, WalkersEqTable.PREAMP_MAX_DB)) }
            return listOfNotNull(
                group(SOUND_GROUP, SettingTab.HOME, sound),
                group(protectionGroup, SettingTab.HOME, protection),
                if (model?.balance != false) group(BALANCE_GROUP, SettingTab.HOME, sides) else null,
                group(EQ_GROUP, SettingTab.SOUND, eqRows),
            )
        }

    /** The volume the app shows: 0 on both sides while the ambient switch is off. */
    private fun shownVolume(): Pair<Int, Int>? {
        val v = volume ?: return null
        return if (ambientOn == false) 0 to 0 else v
    }

    private fun modeName(value: Int): String? = when (value) {
        MAX_PROTECTION -> "max_protection"
        LIFE_STYLE -> "life_style"
        else -> null
    }

    private fun read(group: Int, id: Int, vararg data: Int): ByteArray = WalkersAudioWiseFrame.request(WalkersAudioWiseId(group, id), false, data.map { it.toByte() }.toByteArray())

    private fun write(group: Int, id: Int, vararg data: Int): ByteArray = WalkersAudioWiseFrame.request(WalkersAudioWiseId(group, id), true, data.map { it.toByte() }.toByteArray())

    private fun statusRead() = read(DEVICE, WalkersCommands.AWDEV_04)
    private fun batteryRead() = read(DEVICE, WalkersCommands.AWDEV_05)
    private fun firmwareRead() = read(DEVICE, WalkersCommands.AWDEV_0D)
    private fun modeRead() = read(HEARING, WalkersCommands.AWHA_05)
    private fun volumeRead() = read(HEARING, WalkersCommands.AWHA_1D)
    private fun ambientModeRead() = read(HEARING, WalkersCommands.AWHA_0B)
    private fun switchRead() = read(HEARING, WalkersCommands.AWHA_15)
    private fun tableRead(index: Int) = read(HEARING, WalkersCommands.AWHA_09, index)
    private fun eqSwitchRead() = read(DSP, WalkersCommands.AWDSP_09)
    private fun bandsRead() = read(DSP, WalkersCommands.AWDSP_07)
    private fun preampRead() = read(DSP, WalkersCommands.AWDSP_08)

    /** The app's reads after it connects, in its order, with the connection status the SDK asks for first. */
    override fun start(): List<ByteArray> = listOf(
        statusRead(), batteryRead(), modeRead(), volumeRead(), ambientModeRead(), switchRead(), firmwareRead(), eqSwitchRead(), bandsRead(), preampRead(),
    )

    override fun allowed(message: ByteArray): Boolean {
        val (id, write) = WalkersAudioWiseFrame.idOf(message) ?: return false
        val data = message.copyOfRange(8, message.size).map { it.toInt() and 0xFF }
        if (!write) {
            return when (id.group) {
                DEVICE -> id.id in listOf(WalkersCommands.AWDEV_04, WalkersCommands.AWDEV_05, WalkersCommands.AWDEV_0D) && data.isEmpty()
                HEARING -> when (id.id) {
                    WalkersCommands.AWHA_05, WalkersCommands.AWHA_0B, WalkersCommands.AWHA_15, WalkersCommands.AWHA_1D -> data.isEmpty()
                    WalkersCommands.AWHA_09 -> data.size == 1 && data[0] < MODES
                    else -> false
                }
                DSP -> id.id in listOf(WalkersCommands.AWDSP_07, WalkersCommands.AWDSP_08, WalkersCommands.AWDSP_09) && data.isEmpty()
                else -> false
            }
        }
        return when {
            id.group == HEARING && id.id == WalkersCommands.AWHA_05 -> data.size == 1 && data[0] < MODES
            id.group == HEARING && id.id == WalkersCommands.AWHA_1D -> data.size == 2 && data.all { it <= volumeMax }
            id.group == HEARING && id.id == WalkersCommands.AWHA_15 -> data.size == 1 && data[0] <= 1
            id.group == HEARING && id.id == WalkersCommands.AWHA_0B ->
                data.size == 4 && data[0] == data[2] && data[0] in listOf(MAX_PROTECTION, LIFE_STYLE) && data[1] == 3 && data[3] == 3
            id.group == HEARING && id.id == WalkersCommands.AWHA_09 -> data.size == 4 && data[0] < MODES && data[1] in listOf(NC_ON, NC_OFF) && data[2] <= 1 && data[3] == 0
            id.group == DSP && id.id == WalkersCommands.AWDSP_09 -> data.size == 1 && data[0] <= 1
            id.group == DSP && id.id == WalkersCommands.AWDSP_07 -> data.size == 2 * BANDS && data.all { signed(it) in -eqRangeDb..eqRangeDb } && data.subList(0, BANDS) == data.subList(BANDS, 2 * BANDS)
            id.group == DSP && id.id == WalkersCommands.AWDSP_08 -> data.size == 2 && data[0] == data[1] && signed(data[0]) in WalkersEqTable.PREAMP_MIN_DB..WalkersEqTable.PREAMP_MAX_DB
            else -> false
        }
    }

    private fun signed(byte: Int): Int = if (byte > 127) byte - 256 else byte

    override fun bytes(message: ByteArray): ByteArray {
        sequence = (sequence + 1) % 128
        val request = WalkersAudioWiseFrame.idOf(message)
        lastSent = request?.first
        lastWrite = request?.second == true
        return message.copyOf().also { it[3] = sequence.toByte() }
    }

    override fun answers(sent: ByteArray, got: Any): Boolean = got == WalkersAudioWiseFrame.idOf(sent)?.first?.key

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        var changed = false
        val answers = ArrayList<Any>()
        for (frame in reader.feed(bytes)) {
            guarded {
                // An acknowledgement (type 01) only says the request arrived; the answer follows as type 0B.
                if ((frame[2].toInt() and 0xFF) != WalkersAudioWiseFrame.DATA_TYPE) return@guarded
                val reply = WalkersAudioWiseFrame.reply(frame.copyOfRange(10, frame.size), lastSent) ?: return@guarded
                if (!reply.notification) answers.add(reply.id.key)
                if (reply.status != 0) {
                    refused.add(reply.id.key)
                    return@guarded
                }
                // The answer to a write says only how it went: the reads that follow say what the earbuds hold.
                if (!reply.notification && lastWrite && lastSent == reply.id) return@guarded
                if (take(reply)) {
                    changed = true
                    if (!reply.notification) answered["aw ${reply.id.group}:${reply.id.id.toString(16)}"] = reply.data
                }
            }
        }
        return Fed(changed, answers)
    }

    private fun take(reply: WalkersAudioWiseReply): Boolean {
        val d = reply.data.map { it.toInt() and 0xFF }
        val group = reply.id.group
        val id = reply.id.id
        if (reply.notification) {
            return when (id) {
                WalkersCommands.AWDEV_05 -> battery(reply.data)
                WalkersCommands.AWDEV_04 -> if (d.isEmpty()) false else connection(d[0])
                WalkersCommands.AWHA_15 -> if (d.isEmpty()) false else {
                    ambientOn = d[0] != 0
                    // Turned on again: the volume is read anew, as the app does.
                    if (d[0] != 0) outbox.add(volumeRead())
                    true
                }
                else -> false
            }
        }
        if (d.isEmpty()) return false
        when {
            group == DEVICE && id == WalkersCommands.AWDEV_04 -> return connection(d[0])
            group == DEVICE && id == WalkersCommands.AWDEV_05 -> return battery(reply.data)
            group == DEVICE && id == WalkersCommands.AWDEV_0D -> {
                if (d.size < 3) return false
                firmware("${d[0]}.${d[1]}.${d[2]}")
            }
            group == HEARING && id == WalkersCommands.AWHA_05 -> {
                if (d[0] >= MODES) return false
                if (modeIndex != d[0]) noiseCancelling = null
                modeIndex = d[0]
                // Noise Cancelling is kept per mode number, so it is read for the one in use.
                outbox.add(tableRead(d[0]))
            }
            group == HEARING && id == WalkersCommands.AWHA_1D -> {
                if (d.size < 2) return false
                volume = d[0] to d[1]
            }
            group == HEARING && id == WalkersCommands.AWHA_15 -> ambientOn = d[0] != 0
            group == HEARING && id == WalkersCommands.AWHA_0B -> ambientMode = d[0]
            group == HEARING && id == WalkersCommands.AWHA_09 -> noiseCancelling = (d[0] shr 5) and 7 > 0
            group == DSP && id == WalkersCommands.AWDSP_09 -> eqOn = d[0] == 1
            group == DSP && id == WalkersCommands.AWDSP_07 -> {
                if (d.size < BANDS) return false
                bands = d.take(BANDS).map { signed(it) }
            }
            group == DSP && id == WalkersCommands.AWDSP_08 -> preamp = signed(d[0])
            else -> return false
        }
        return true
    }

    /** Bit 6: both earbuds are there; else bit 0 says the right one is. */
    private fun connection(value: Int): Boolean {
        status = value
        showBattery()
        return true
    }

    private fun battery(data: ByteArray): Boolean {
        if (data.size < 3) return false
        batteryRaw = data.copyOfRange(0, 3)
        showBattery()
        return true
    }

    private fun showBattery() {
        val levels = batteryRaw ?: return
        val s = status
        val both = s == null || (s shr 6) and 1 > 0
        val rightOnly = !both && s!! and 1 > 0
        val left = levels[0].toInt() and 0xFF
        val right = levels[1].toInt() and 0xFF
        if (!both && rightOnly) forget(Command.BATTERY_LEFT) else number(Command.BATTERY_LEFT, left.coerceIn(0, 100))
        if (!both && !rightOnly) forget(Command.BATTERY_RIGHT) else number(Command.BATTERY_RIGHT, right.coerceIn(0, 100))
        number(Command.BATTERY_CASE, (levels[2].toInt() and 0xFF).coerceIn(0, 100))
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        val v = shownVolume()
        if (v != null) {
            WalkersVolume.changed(change, v.first, v.second, volumeMax, model?.balance != false)?.let { (l, r) ->
                volume = l to r
                val on = l > 0 || r > 0
                ambientOn = on
                readBack(volumeRead(), switchRead())
                return listOf(write(HEARING, WalkersCommands.AWHA_15, if (on) 1 else 0), write(HEARING, WalkersCommands.AWHA_1D, l, r))
            }
        }
        val mode = modeIndex
        change.option(FOCUS)?.let { name ->
            val focus = FOCUSES.indexOf(name)
            if (focus < 0 || mode == null) return null
            return setMode(focus * LISTENING_MODES.size + mode % LISTENING_MODES.size)
        }
        change.option(LISTENING)?.let { name ->
            val listening = LISTENING_MODES.indexOf(name)
            if (listening < 0 || mode == null) return null
            return setMode(mode / LISTENING_MODES.size * LISTENING_MODES.size + listening)
        }
        change.option(AMBIENT_MODE)?.let { name ->
            val value = when (name) {
                "max_protection" -> MAX_PROTECTION
                "life_style" -> LIFE_STYLE
                else -> return null
            }
            if (ambientMode == null) return null
            ambientMode = value
            readBack(ambientModeRead())
            return listOf(write(HEARING, WalkersCommands.AWHA_0B, value, 3, value, 3))
        }
        if (change is SettingChange.Toggle) {
            when (change.key) {
                NOISE_CANCELLING -> {
                    if (ambientMode != LIFE_STYLE || mode == null) return null
                    noiseCancelling = change.on
                    readBack(tableRead(mode))
                    // Front Focus is 1 on the wire, 360 Sound 0.
                    val focus = if (mode / LISTENING_MODES.size == 0) 1 else 0
                    return listOf(write(HEARING, WalkersCommands.AWHA_09, mode, if (change.on) NC_ON else NC_OFF, focus, 0))
                }
                EQ_ON -> {
                    if (eqOn == null) return null
                    eqOn = change.on
                    readBack(eqSwitchRead())
                    return listOf(write(DSP, WalkersCommands.AWDSP_09, if (change.on) 1 else 0))
                }
            }
        }
        change.level(PREAMP)?.let { value ->
            if (preamp == null) return null
            val db = value.coerceIn(WalkersEqTable.PREAMP_MIN_DB, WalkersEqTable.PREAMP_MAX_DB)
            preamp = db
            readBack(preampRead())
            return listOf(write(DSP, WalkersCommands.AWDSP_08, db, db))
        }
        return null
    }

    private fun setMode(index: Int): List<ByteArray> {
        modeIndex = index
        noiseCancelling = null
        readBack(modeRead())
        return listOf(write(HEARING, WalkersCommands.AWHA_05, index))
    }

    // The equalizer: ten fixed bands of whole decibels, with the app's Default, Rock and Dance presets.
    override val eqBandsHz: List<Int> get() = WalkersEqTable.BANDS_HZ
    override val eqRangeDb: Int get() = WalkersEqTable.RANGE_DB
    override val eqPresetNames: List<String> get() = WalkersEqTable.PRESETS.keys.toList()
    override val eqPresetGains: Map<String, List<Double>> get() = WalkersEqTable.PRESETS.mapValues { e -> e.value.map { it.toDouble() } }
    override val eqRestoresOnConnect: Boolean get() = false
    override val eqConfirmed: Boolean get() = false
    override val eq: Any? get() = bands?.let { it to eqOn }

    override val eqReport: BandEqReport?
        get() = bands?.let { gains -> BandEqReport(WalkersEqTable.PRESETS.entries.firstOrNull { it.value == gains }?.key, gains) }

    /**
     * Picking a preset writes its preamp (0) and then its bands, as the app does; the equalizer is turned on first when it is off, as the app does when a band is
     * touched. The frames change nothing here: the reads that follow them say what the earbuds hold.
     */
    override fun eqPresetFrames(name: String): List<ByteArray>? {
        val gains = WalkersEqTable.PRESETS[name] ?: return null
        return curve(gains, preamp = true)
    }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = curve(gains, preamp = false)

    private fun curve(gains: List<Int>, preamp: Boolean): List<ByteArray>? {
        if (gains.size != BANDS) return null
        val g = gains.map { it.coerceIn(-eqRangeDb, eqRangeDb) }
        val data = (g + g).toIntArray()
        val out = ArrayList<ByteArray>()
        if (eqOn == false) out.add(write(DSP, WalkersCommands.AWDSP_09, 1))
        if (preamp) out.add(write(DSP, WalkersCommands.AWDSP_08, 0, 0))
        out.add(write(DSP, WalkersCommands.AWDSP_07, *data))
        readBack(eqSwitchRead(), bandsRead(), preampRead())
        return out
    }

    public companion object {
        private const val DEVICE = 0
        private const val DSP = 1
        private const val HEARING = 2
        private const val MODES = 8
        private const val BANDS = 10
        private const val DEFAULT_MAX = 15
        public const val MAX_PROTECTION: Int = 0x13
        public const val LIFE_STYLE: Int = 0x12
        private const val NC_ON = 0xDC
        private const val NC_OFF = 0x1C

        public const val FOCUS: String = "walkers_focus"
        public const val AMBIENT_MODE: String = "walkers_ambient_mode"
        public const val NOISE_CANCELLING: String = "walkers_noise_cancelling"
        public const val EQ_ON: String = "walkers_eq_on"
        public const val PREAMP: String = "walkers_preamp"
        public const val MODE_GROUP: String = "walkers_mode"
        public const val MODE_GROUP_MAX: String = "walkers_mode_max"
        public const val MODE_GROUP_LIFE: String = "walkers_mode_life"
        public const val EQ_GROUP: String = "walkers_eq"
        public val FOCUSES: List<String> = listOf("front_focus", "sound_360")
        public val AMBIENT_MODES: List<String> = listOf("max_protection", "life_style")
    }
}
