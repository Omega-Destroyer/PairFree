package io.github.omegadestroyer.pairfree.protocol.denon

import io.github.omegadestroyer.pairfree.protocol.Identify
import io.github.omegadestroyer.pairfree.protocol.Maker
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaNvJob
import io.github.omegadestroyer.pairfree.protocol.jbl.JblAirohaEq
import io.github.omegadestroyer.pairfree.protocol.jbl.JblEqBand
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket

/** NV replies do not echo their key. Keep just one request in flight, including on the relay. */
internal class DenonMemory(private val right: Boolean, private val paired: Boolean) {
    private val maps = mutableMapOf<Boolean, List<Setting>>()
    private var deviceName: String? = null
    private var curve: String? = null
    /** The custom curve the earbuds hold; null when unread, or when their table has no custom slot yet. */
    var held: List<JblEqBand>? = null
        private set
    /** True once the PEQ path and group table have been read and can be written. */
    var eqReady = false
        private set
    val idle: Boolean get() = !awaitingReply && job.pending == null

    /** Reads the curve again after a write. */
    fun rereadCurve() {
        held = null
        curve = null
        if (idle) job = Curve()
    }
    private var job: AirohaNvJob = Discovery()
    // After a timeout a late, keyless response could satisfy a different read. Keep the lock until reconnect.
    var awaitingReply = false
        private set
    var modern: Boolean? = null
        private set

    val pending: RacePacket? get() = job.pending?.let { RacePacket(it.id, it.payload.copyOf()) }
    fun allowed(packet: RacePacket): Boolean = !awaitingReply && job.pending == packet
    fun sent(packet: RacePacket) {
        if (!allowed(packet)) return
        awaitingReply = true
        job.sent(packet)
    }
    fun receive(packet: RacePacket): Boolean {
        if (!job.receive(packet)) return false
        awaitingReply = false
        return true
    }
    fun timeout(packet: RacePacket) {
        job.timeout(packet)
    }

    val groups: List<SettingGroup> get() = buildList {
        for (side in listOf(false, true)) {
            val rows = maps[side].orEmpty()
            if (rows.isNotEmpty()) add(SettingGroup("denon_${side.key()}", SettingTab.CONTROLS, rows))
        }
        curve?.let { add(SettingGroup("denon_curve", SettingTab.SOUND, listOf(Setting.Information("denon_gains", it)))) }
        deviceName?.takeIf { job.pending == null && !awaitingReply }?.let {
            add(SettingGroup("denon_name", SettingTab.DEVICE, listOf(Setting.Text("denon_rename", it, DenonWire.NAME_LIMIT))))
        }
    }

    fun rename(input: String): RacePacket? {
        val old = deviceName ?: return null
        val text = input.trim()
        // The service is shared. Keep the brand word so the renamed buds can still be found.
        if (job.pending != null || awaitingReply || !paired || old == text || !text.startsWith("Denon ", ignoreCase = true)) return null
        if (decodedName(text.encodeToByteArray()) != text || Identify.maker(text, emptyList()) != Maker.DENON) return null
        if (DenonCatalog.fromName(text)?.chip?.let { it != "Airoha" } == true) return null
        deviceName = null
        job = Rename(text)
        return pending
    }

    private abstract class Job : AirohaNvJob(true) {
        fun read(key: Int, accept: (ByteArray) -> Boolean) = readNv(key, false, accept)

        fun shortRead(key: Int, peer: Boolean, accept: (ByteArray) -> Boolean) {
            add(RacePacket.nvRead(key, DenonWire.NV_SHORT_READ), peer) { reply ->
                val data = reply.data
                reply.payload.size >= 2 && reply.payload.le16(0) == reply.payload.size - 2 &&
                    data.size <= DenonWire.NV_SHORT_READ && accept(data)
            }
        }
    }

    private inner class Discovery : Job() {
        init {
            readNv(JblRace.NV_CHIP_NAME) { data ->
                val chip = data.decodeToString().trimEnd('\u0000', ' ').uppercase()
                when {
                    listOf("AB158", "AB157", "AB159", "MT283", "MT2851").any { chip.startsWith(it) } -> plan(true)
                    "AB1565" in chip || "AB1568" in chip || chip.startsWith("MT") -> readNv(JblRace.NV_NVDM_VERSION) versionRead@{
                        val version = it.firstOrNull()?.toInt()?.and(255) ?: return@versionRead false
                        plan(version > 1)
                        true
                    }
                    else -> return@readNv false
                }
                true
            }
            begin()
        }

        private fun plan(newer: Boolean) {
            modern = newer
            val map = if (newer) DenonWire.KEY_MAP else DenonWire.LEGACY_KEY_MAP
            shortRead(map, false) { maps[right] = gestures(it, right); true }
            if (paired) {
                findPeer()
                shortRead(map, true) { maps[!right] = gestures(it, !right); true }
                var agent: String? = null
                shortRead(name.feature, false) { agent = decodedName(it); true }
                shortRead(name.feature, true) { deviceName = agent?.takeIf { value -> value == decodedName(it) }; true }
            }

            // Only category 101, even if the group table includes other custom curves.
            val path = if (newer) JblRace.PEQ_AUDIO_PATH_V3 else JblRace.PEQ_AUDIO_PATH
            val group = if (newer) JblRace.PEQ_GROUP_BASE_V3 else JblRace.PEQ_GROUP_BASE
            val coef = if (newer) JblRace.PEQ_COEF_BASE_V3 else JblRace.PEQ_COEF_BASE
            readNv(path) { data ->
                data.size >= 6 && data.size == 2 + 4 * data.le16(0) &&
                    (2 until data.size step 4).singleOrNull { data.le16(it) == 0 }?.let { data.le16(it + 2) } == group
            }
            readNv(group) { data ->
                val slot = slot(data, coef + JblRace.PEQ_CUSTOM_OFFSET) ?: return@readNv false
                eqReady = true
                if (slot) readCurve()
                true
            }
        }
    }

    private inner class Curve : Job() {
        init {
            readCurve()
            begin()
        }
    }

    private fun Job.readCurve() {
        var bands: List<JblEqBand>? = null
        read(JblRace.PEQ_UI_DATA) { bands = bandsOf(it); bands != null }
        read(JblRace.PEQ_UI_EXT) { data ->
            if (data.size != 18 || data.le32(0) != DenonWire.EQ_CATEGORY || data.le16(12) != DenonWire.EQ_BANDS) return@read false
            held = bands
            curve = bands?.joinToString("\n") { "${number(it.hz)} Hz: ${number(it.gainDb)} dB" }
            true
        }
    }

    /** The only persistent write: the same validated UTF-8 name on both earbuds. Verify both before publishing. */
    private inner class Rename(text: String) : Job() {
        init {
            val bytes = text.encodeToByteArray()
            val key = byteArrayOf(name.feature.toByte(), (name.feature shr 8).toByte())
            val write = RacePacket(checkNotNull(name.set), key + bytes)
            findPeer()
            for (peer in listOf(false, true)) add(write, peer) { it.payload.size == 1 && it.status == 0 }
            shortRead(name.feature, false) { decodedName(it) == text }
            shortRead(name.feature, true) {
                if (decodedName(it) != text) return@shortRead false
                deviceName = text
                true
            }
            begin()
        }
    }

    private companion object {
        val name = denonCommand(DenonCommands.RACE_NAME)
        fun Boolean.key() = if (this) "right" else "left"
        fun ByteArray.le16(at: Int) = (this[at].toInt() and 255) or ((this[at + 1].toInt() and 255) shl 8)
        fun ByteArray.le32(at: Int) = le16(at) or (le16(at + 2) shl 16)

        fun decodedName(data: ByteArray): String? = data.decodeToString().trimEnd('\u0000').takeIf {
            it.none { c -> c.isISOControl() || c == '\uFFFD' } && it.encodeToByteArray().size <= DenonWire.NAME_LIMIT
        }

        fun gestures(data: ByteArray, right: Boolean): List<Setting> = buildList {
            if (data.size % 8 != 0) return@buildList
            val byType = data.indices.step(8).groupBy({ data[it].toInt() }, { data.le16(it + 2) })
            for ((type, label) in listOf(DenonWire.KEY_TAP to "tap", DenonWire.KEY_DOUBLE to "double",
                DenonWire.KEY_TRIPLE to "triple", DenonWire.KEY_HOLD to "hold")) {
                val events = byType[type]?.toSet() ?: continue
                val action = when (events) {
                    setOf(0) -> "none"
                    setOf(DenonWire.EVENT_PLAY, DenonWire.EVENT_PAUSE) -> "play_pause"
                    setOf(DenonWire.EVENT_NEXT) -> "next"
                    setOf(DenonWire.EVENT_PREVIOUS) -> "previous"
                    setOf(DenonWire.EVENT_VOLUME_UP) -> "up"
                    setOf(DenonWire.EVENT_VOLUME_DOWN) -> "down"
                    setOf(DenonWire.EVENT_ANC) -> "anc"
                    setOf(DenonWire.EVENT_PASSTHROUGH) -> "transparency"
                    setOf(DenonWire.EVENT_CYCLE) -> "cycle"
                    setOf(DenonWire.EVENT_ASSISTANT) -> "assistant"
                    else -> continue
                }
                add(Setting.Information("denon_${right.key()}_$label", action))
            }
        }

        /** Whether the group table holds [key]; null when it is not a whole table. */
        fun slot(data: ByteArray, key: Int): Boolean? {
            if (data.size < 2) return null
            var at = 2
            var found = false
            repeat(data.le16(0)) {
                if (at + 6 > data.size) return null
                val n = data.le16(at)
                if (n == 0) return null
                if (data.le16(at + 4) == key) found = true
                at += 2 + n * 4
            }
            return found.takeIf { at == data.size }
        }

        fun number(value: Float) = value.toString().removeSuffix(".0")

        fun bandsOf(data: ByteArray): List<JblEqBand>? {
            if (data.size < 5 || (data.size - 5) % 18 != 0) return null
            val bands = JblAirohaEq.uiBandsOf(data)
            val sound = bands.all {
                it.hz in 1f..24_000f && it.gainDb in -DenonWire.GAIN_LIMIT.toFloat()..DenonWire.GAIN_LIMIT.toFloat() && it.q > 0f && it.q <= 100f
            }
            return bands.takeIf { sound && it.size == DenonWire.EQ_BANDS }
        }
    }
}
