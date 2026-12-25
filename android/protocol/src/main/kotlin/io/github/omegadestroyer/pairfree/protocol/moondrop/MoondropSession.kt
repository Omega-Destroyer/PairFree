package io.github.omegadestroyer.pairfree.protocol.moondrop

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.EqBandTune
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.PickedFiles
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value

/**
 * A Moondrop earbud or headphone spoken to the way the vendor's app speaks to it over GAIA v3 (docs/moondrop/PROTOCOL.md sections 3 and 8): first the v1/v2-style
 * negotiation (`000A:0300`), whose answer says which GAIA family the earbuds are (only family 3 gets the feature plugins); then the BASIC feature list, the
 * notification registration and the reads of every feature the earbuds list that PairFree has a control for. Nothing is assumed from the model: a row shows
 * once its read has been answered. One message is awaited at a time. On Bluetooth LE a message goes out as it is; on the serial channel it gets Moondrop's
 * envelope at transport version 1, which the app uses until the earbuds agree to 4 (that agreement is not sent yet: version 1 is valid).
 *
 * Tables that are a model's own (the Audio Curation modes and the DAC gain order of the Space Travel 2 and Golden Ages 2, from Mooncontroller's hardware
 * reports) come from [model]; the ANC V2 and V3 mode bytes are the Pudding's hardware reports. Never sent: anything that is not in the table, which leaves out
 * firmware, storage writes and every setter the app does not build; [allowed] is a closed list.
 */
public class MoondropSession(public val model: MoondropModel?, private val ble: Boolean = true) : SessionTalk<ByteArray>() {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = REPLY_MS, gapMs = GAP_MS, pollMs = Pacing.POLL_MS)

    private val reader = MoondropReader(classic = !ble)
    private val features = mutableMapOf<Int, Int>()
    private val replies = mutableMapOf<String, ByteArray>()
    private var outbox = emptyList<ByteArray>()
    private var readBacks = emptyList<ByteArray>()
    private var batteryComponents: List<Int> = emptyList()
    private var curationMode: String? = null
    private var gainIndex: Int? = null
    private var touchNow: ByteArray? = null
    private var touchDefault: ByteArray? = null
    private var legacyNow: ByteArray? = null
    private var voice: ByteArray? = null
    private var legacyDefault: ByteArray? = null
    private var ancMode: String? = null
    private var ancCycle: ByteArray? = null
    private var playing: Boolean? = null
    private val sounds = linkedMapOf<String, Int>()   // each sound's name and the storage area it is in
    private var upload: MoondropUpload? = null

    /** How the last upload ended or where it is: `uploading`, `done`, `storage_full`, `name_too_long`, `file_limit`, `name_taken`, `not_ready`, `failed`; null before any. */
    public var uploadStatus: String? = null
        private set

    private val soundIndexes = mutableSetOf<Int>()    // the file indexes the lists named
    private val soundIndexByName = mutableMapOf<String, Int>()   // each listed file's index, to write over it

    /** The listed sound the user chose to write over, or null. */
    public var replaceTarget: String? = null
        private set
    private var listedWithoutIndex = false
    private var listed = false
    private val listAreas = ArrayDeque<Int>()          // the areas whose file list was asked for, oldest first, to tell which one a reply is of
    private var playingName: String? = null
    private var volume: Int? = null
    private var minutes: Int? = null
    private val raw = mutableMapOf<String, Int>()
    private val timerMinutes = mutableMapOf<String, Int>()

    /** The phones the earbuds are connected to (feature 20, commands 5 and 6): address and name, by slot 1 and 2; null when the slot is empty. */
    private val sources = arrayOfNulls<Pair<ByteArray, String>>(2)

    /** One equalizer band as the earbuds hold it: frequency in Hz, Q times 4096, the filter byte and the gain times 60 dB (docs/moondrop/PROTOCOL.md section 4). */
    internal class RawBand(val freq: Int, val q: Int, val filter: Int, val gain: Int)

    internal var eqBands: List<RawBand> = emptyList()

    /** The bands as the earbuds first reported them: the frequencies and Qs an unmoved band is written with, whatever the user chose since. */
    internal var eqBase: List<RawBand> = emptyList()
        private set
    internal var eqPresetIds: List<Int> = emptyList()
        private set
    internal var eqSelected: Int? = null
        private set
    internal var eqPreGain: Int = 0
        private set
    internal var eqPresent: Boolean? = null
        private set

    /** The equalizer the earbuds report, once they have said it is there ([MoondropEq.available]). */
    public val bandEq: MoondropEq by lazy { MoondropEq(this) }

    /** What the Sound tab opens over: the bands and presets once the equalizer is there, so the screen opens when the replies arrive (the Pill's report, issue #108, showed no equalizer because this stayed null). */
    override val eq: Any? get() = if (bandEq.available) bandEq.eqBandsHz to bandEq.eqPresetNames else null

    /** The GAIA family the negotiation reported, or null before the answer; 3 is the one that has the plugins. */
    public var family: Int? = null
        private set

    /** What the earbuds last answered to each command, by feature and command, for the device report. */
    public val answered: Map<String, ByteArray> get() = replies

    /** The GAIA features the earbuds listed, with their versions. */
    public val featureVersions: Map<Int, Int> get() = features

    private fun command(id: String): MoondropCommand = MoondropCommands.ALL.first { it.id == id }

    private fun request(id: String, vararg payload: Int, set: Boolean = false): ByteArray {
        val c = command(id)
        val number = if (set) c.set!! else c.get
        return MoondropPacket.request(c.feature, number, ByteArray(payload.size) { payload[it].toByte() }).raw()
    }

    private fun feature(feature: Int, command: Int, vararg payload: Int): ByteArray = MoondropPacket.request(feature, command, ByteArray(payload.size) { payload[it].toByte() }).raw()

    private fun negotiation(): ByteArray = MoondropPacket(MoondropWire.NEGOTIATION_VENDOR, MoondropWire.NEGOTIATION_WORD).raw()

    override fun start(): List<ByteArray> = listOf(negotiation())

    override fun poll(): List<ByteArray> = if (batteryComponents.isEmpty()) emptyList() else listOf(batteryRead())

    private fun batteryRead(): ByteArray = request(MoondropCommands.BATTERY_LEVELS, *batteryComponents.toIntArray())

    /** Only the commands of data/moondrop/commands.json go out: the negotiation, the reads and the writes of its commands and settings, and the notification registration. */
    override fun allowed(message: ByteArray): Boolean {
        val packet = single(message) ?: return false
        if (packet.vendor == MoondropWire.NEGOTIATION_VENDOR) return packet.word == MoondropWire.NEGOTIATION_WORD && packet.payload.isEmpty()
        if (packet.vendor != MoondropWire.VENDOR || packet.type != MoondropPacket.TYPE_COMMAND) return false
        // The upload's messages go out only while an upload of the user's own file is going (its abort goes after it failed), never otherwise.
        if (packet.feature == MoondropWire.FEATURE_AUDIO_STORAGE && packet.command in MoondropUpload.COMMAND_START..MoondropUpload.COMMAND_ABORT) return upload != null || packet.command == MoondropUpload.COMMAND_ABORT
        return MoondropCommands.ALL.any { it.feature == packet.feature && (it.get == packet.command || it.set == packet.command) } ||
            MoondropSettings.ALL.any { it.feature == packet.feature && (it.get == packet.command || it.set == packet.command) }
    }

    private fun single(message: ByteArray): MoondropPacket? = MoondropReader(classic = false).feed(message).singleOrNull()

    override fun bytes(message: ByteArray): ByteArray {
        val out = if (ble) message else single(message)?.classic() ?: message
        // The last messages that went out, for the device report: PairFree's own requests, never anything the earbuds said.
        sentFrames = (sentFrames + out.hexLine()).takeLast(SENT_KEPT)
        return out
    }

    /** Every byte that arrived on the channel, for the device report: it tells silent earbuds from replies PairFree could not read (issues #104, #239). */
    public var received: Long = 0L
        private set

    /** The first bytes that arrived (at most four, the reports' rule for a message PairFree does not know). */
    public var firstBytes: ByteArray = ByteArray(0)
        private set

    /** The messages read from what arrived. */
    public var framesRead: Int = 0
        private set

    /** The last messages PairFree sent, as hex, oldest first. */
    public var sentFrames: List<String> = emptyList()
        private set

    private var silent = false

    /**
     * The negotiation went unanswered. With nothing at all received the channel is dead to these earbuds: it is closed, so the connection opens the next
     * route (the Space Travel 2 answered nothing on the first route PairFree 0.24.0 opened, issues #104 and #239). With bytes received but no answer to the
     * negotiation, the feature list is asked for anyway, as Mooncontroller does on its Space Travel 2 (it sends no negotiation and reads BASIC directly).
     */
    override fun unanswered(sent: ByteArray): Boolean {
        val packet = single(sent) ?: return false
        if (packet.feature == MoondropWire.FEATURE_AUDIO_STORAGE && packet.command in MoondropUpload.COMMAND_START..MoondropUpload.COMMAND_END && upload != null) return uploadUnanswered()
        if (packet.vendor != MoondropWire.NEGOTIATION_VENDOR || family != null) return false
        if (received == 0L) {
            silent = true
            log?.invoke("nothing received on this channel")
            return false
        }
        log?.invoke("no answer to the negotiation; asking for the feature list")
        outbox = outbox + request(MoondropCommands.FEATURES)
        return false
    }

    /** True once the channel stayed silent through the negotiation; the conversation then closes it. */
    override fun closeRequested(): Boolean = silent

    /** The negotiation is answered by its own word with the acknowledgement bit; every other command by a reply or an error with the same feature and command. */
    override fun answers(sent: ByteArray, got: Any): Boolean = single(sent)?.let { keyOf(it.vendor, it.word) } == got

    override fun takeOutbox(): List<ByteArray> = outbox.also { outbox = emptyList() }

    override fun takeReadBacks(): List<ByteArray> = readBacks.also { readBacks = emptyList() }

    override fun feed(bytes: ByteArray): Fed {
        var changed = false
        val keys = mutableListOf<Any>()
        received += bytes.size
        if (firstBytes.size < 4) firstBytes += bytes.copyOfRange(0, minOf(bytes.size, 4 - firstBytes.size))
        val packets = reader.feed(bytes)
        framesRead += packets.size
        for (packet in packets) guarded {
            log?.invoke("recv $packet")
            if (packet.vendor == MoondropWire.NEGOTIATION_VENDOR) {
                if (packet.word == (MoondropWire.NEGOTIATION_WORD or ACK)) {
                    keys += keyOf(packet.vendor, packet.word)
                    onNegotiation(packet.payload)
                    changed = true
                }
                return@guarded
            }
            if (packet.vendor != MoondropWire.VENDOR) return@guarded
            if (packet.isReply || packet.isError) keys += keyOf(packet.vendor, packet.word)
            if (packet.isError) {
                if (packet.feature == MoondropWire.FEATURE_AUDIO_STORAGE && packet.command in MoondropUpload.COMMAND_START..MoondropUpload.COMMAND_END && upload != null) {
                    uploadFailed(packet.payload.firstOrNull()?.toInt()?.and(0xFF))
                    changed = true
                }
                return@guarded
            }
            if (packet.isReply || packet.isNotification) changed = onPacket(packet) || changed
        }
        return Fed(changed, keys)
    }

    /** The answer carries a status byte, then the protocol version, the API's major and its minor; the major is the GAIA family (section 8). */
    private fun onNegotiation(p: ByteArray) {
        replies["000a:8300"] = p
        // The app's reader (zy5) takes a missing byte for 0, so the minor version may be left out; the major (the family) is at offset 2.
        if (p.size < 3 || p[0].toInt() != 0) return
        family = p[2].toInt() and 0xFF
        if (family == FAMILY_V3) outbox = outbox + request(MoondropCommands.FEATURES)
    }

    private fun onPacket(packet: MoondropPacket): Boolean {
        val p = packet.payload
        if (packet.isReply) replies["${packet.feature}:${packet.command}"] = p
        // A setting any product with the feature has, by its read or its change notification.
        MoondropSettings.ALL.firstOrNull { it.feature == packet.feature && ((packet.isReply && it.get == packet.command) || (packet.isNotification && it.notification == packet.command)) }?.let { s ->
            if (p.isEmpty()) return false
            if (s.kind == "timer") {
                // Two bytes: enabled, then the minutes (kept when the timer is off, to write them back).
                if (p.size < 2) return false
                val minutes = p[1].toInt() and 0xFF
                if (minutes > 0) timerMinutes[s.id] = minutes
                raw[s.id] = if (p[0].toInt() == 1) minutes else 0
                return true
            }
            raw[s.id] = p[0].toInt() and 0xFF
            return true
        }
        if (packet.feature == MoondropWire.FEATURE_MULTIPOINT && (packet.isReply || packet.isNotification)) {
            val slot = when (packet.command) {
                command(MoondropCommands.MULTIPOINT_DEVICE_1).get -> 0
                command(MoondropCommands.MULTIPOINT_DEVICE_2).get -> 1
                else -> -1
            }
            if (slot >= 0) {
                // The count, the six address bytes, then the name; a count of 0 or no address means nobody is there.
                sources[slot] = if (p.size >= SOURCE_HEAD && p[0].toInt() > 0 && p.copyOfRange(1, SOURCE_HEAD).any { it.toInt() != 0 }) p.copyOfRange(1, SOURCE_HEAD) to p.copyOfRange(SOURCE_HEAD, p.size).decodeToString().trim('\u0000') else null
                return true
            }
        }
        return when {
            packet.isReply && packet.feature == MoondropWire.FEATURE_BASIC -> onBasic(packet.command, p)
            packet.feature == MoondropWire.FEATURE_BATTERY -> onBattery(packet, p)
            packet.feature == MoondropWire.FEATURE_AUDIO_CURATION -> onCuration(packet, p)
            packet.isReply && packet.feature == MoondropWire.FEATURE_DAC_GAIN && packet.command == command(MoondropCommands.DAC_GAIN).get -> p.firstOrNull()?.let { gainIndex = it.toInt() and 0xFF; true } ?: false
            packet.feature == MoondropWire.FEATURE_ANC_V2 || packet.feature == MoondropWire.FEATURE_ANC_V3 -> onAnc(packet, p)
            packet.feature == MoondropWire.FEATURE_EQ -> onEq(packet, p)
            packet.isReply && packet.feature == MoondropWire.FEATURE_AUDIO_STORAGE -> onStorage(packet.command, p)
            packet.isReply && packet.feature == touch?.feature -> onTouch(packet.command, p)
            packet.isReply && packet.feature == MoondropWire.FEATURE_EARBUD && touch == null -> onLegacy(packet.command, p)
            packet.isReply && packet.feature == MoondropWire.FEATURE_VOICE && packet.command == command(MoondropCommands.PROMPT_VOICE).get -> if (p.size >= VOICE_BYTES) { voice = p.copyOf(VOICE_BYTES); true } else false
            else -> false
        }
    }

    private fun uploadFrame(body: MoondropUpload.MoondropBody): ByteArray = feature(MoondropWire.FEATURE_AUDIO_STORAGE, body.command, *IntArray(body.payload.size) { body.payload[it].toInt() and 0xFF })

    /** An answer to START, a chunk or END: the next message, or the end of the transfer and a fresh read of the lists. */
    private fun onUpload(number: Int, p: ByteArray): Boolean {
        val u = upload ?: return false
        val expected = when (u.phase) {
            0 -> MoondropUpload.COMMAND_START
            1 -> MoondropUpload.COMMAND_CHUNK
            else -> MoondropUpload.COMMAND_END
        }
        if (number != command(MoondropCommands.UPLOAD_START).get + expected - 1) return false
        val next = u.next(p)
        if (next != null) {
            outbox = outbox + uploadFrame(next)
        } else {
            upload = null
            uploadStatus = "done"
            sounds.clear()
            soundIndexes.clear()
            soundIndexByName.clear()
            replaceTarget = null
            listedWithoutIndex = false
            outbox = outbox + listReads()
        }
        return true
    }

    private fun abortFrame(u: MoondropUpload): ByteArray {
        val body = u.abort().payload
        return request(MoondropCommands.UPLOAD_ABORT, *IntArray(body.size) { body[it].toInt() and 0xFF })
    }

    private fun uploadFailed(status: Int?) {
        val u = upload ?: return
        upload = null
        uploadStatus = when (status) {
            STATUS_STORAGE_FULL -> "storage_full"
            STATUS_NAME_TOO_LONG -> "name_too_long"
            STATUS_FILE_LIMIT -> "file_limit"
            else -> "failed"
        }
        outbox = outbox + abortFrame(u)
    }

    /**
     * A message of the transfer went unanswered: it is sent again, up to three times as the app does, then the transfer is given up and aborted. True when the
     * screens' state changed.
     */
    private fun uploadUnanswered(): Boolean {
        val u = upload ?: return false
        if (u.attempts >= UPLOAD_ATTEMPTS) {
            upload = null
            uploadStatus = "failed"
            outbox = outbox + abortFrame(u)
            return true
        }
        u.attempts++
        outbox = outbox + uploadFrame(u.again() ?: return false)
        return false
    }

    /**
     * Sends the picked file to the earbuds' storage as a new file: its name must end in `.mp3` (the app's uploads are MP3) and fit 240 UTF-8 bytes, and the file index
     * is the lowest one the lists did not name. Nothing is sent before the lists are read, with every file's index, or while another transfer goes, so no file is
     * overwritten and the app's file count limit is the earbuds' to report.
     */
    private fun startUpload(fileName: String, bytes: ByteArray, replace: Boolean = false): List<ByteArray>? {
        if (MoondropWire.FEATURE_AUDIO_STORAGE !in features) return null
        if (upload != null) return null
        val name = fileName.substringAfterLast('/').substringAfterLast('\\')
        val size = bytes.size
        val nameBytes = name.encodeToByteArray().size
        val fail = when {
            !listed || listedWithoutIndex -> "not_ready"
            !name.lowercase().endsWith(".mp3") || size == 0 -> "failed"
            nameBytes > MoondropUpload.MAX_NAME -> "name_too_long"
            replace && replaceTarget?.let { it in soundIndexByName } != true -> "not_ready"
            name in sounds && !(replace && name == replaceTarget) -> "name_taken"
            else -> null
        }
        if (fail != null) {
            uploadStatus = fail
            return emptyList()
        }
        // A new file takes the lowest index no list names; a replacement takes the chosen file's own, so its slot is written over.
        val index = if (replace) soundIndexByName.getValue(replaceTarget!!) else generateSequence(0) { it + 1 }.first { it !in soundIndexes && it <= MAX_FILE_INDEX }
        val u = MoondropUpload(index, name, bytes)
        upload = u
        uploadStatus = "uploading"
        return listOf(uploadFrame(u.start()))
    }

    /** The reads of both storage areas' lists, as at the start. */
    private fun listReads(): List<ByteArray> = listOf(0, 1).map { area ->
        listAreas.addLast(area)
        request(MoondropCommands.PLAYBACK_LIST, area)
    }

    /** The on-device white noise (feature 29): the play state, the volume and the timer. */
    private fun onStorage(number: Int, p: ByteArray): Boolean {
        fun id(name: String) = command(name)
        when (number) {
            id(MoondropCommands.PLAYBACK_STATUS).get -> {
                // area, name length, name, position (LE16 seconds), play state.
                if (p.size < 2) return false
                val at = 2 + (p[1].toInt() and 0xFF) + 2
                if (p.size <= at) return false
                playing = (p[at].toInt() and 0xFF) == 1
                playingName = p.copyOfRange(2, 2 + (p[1].toInt() and 0xFF)).decodeToString().takeIf { it.isNotBlank() && !it.contains('�') }
            }
            id(MoondropCommands.PLAYBACK_SWITCH).get -> {
                if (p.size < 2) return false
                playing = (p[1].toInt() and 0xFF) == 1
            }
            id(MoondropCommands.PLAYBACK_STOP).get -> playing = false
            id(MoondropCommands.UPLOAD_START).get, id(MoondropCommands.UPLOAD_CHUNK).get, id(MoondropCommands.UPLOAD_END).get -> return onUpload(number, p)
            id(MoondropCommands.PLAYBACK_LIST).get -> {
                val (list, header) = MoondropFileList.listing(p) ?: return false
                val asked = listAreas.removeFirstOrNull()
                val area = header ?: asked ?: 0
                var added = false
                listed = true
                for (entry in list) {
                    if (entry.index == null) listedWithoutIndex = true else { soundIndexes += entry.index; soundIndexByName[entry.name] = entry.index }
                    if (sounds.put(entry.name, area) != area) added = true
                }
                if (!added) return false
            }
            id(MoondropCommands.PLAYBACK_VOLUME).get -> if (p.size == 1) volume = (p[0].toInt() and 0xFF).coerceAtMost(100) else return false
            id(MoondropCommands.PLAYBACK_TIME).get -> if (p.isNotEmpty()) minutes = p[0].toInt() and 0xFF else return false
            else -> return false
        }
        return true
    }

    /** The GAIA equalizer (feature 5): present, the preset ids and the selected one, and the bands, whole or as notified. */
    private fun onEq(packet: MoondropPacket, p: ByteArray): Boolean {
        val n = packet.command
        fun id(name: String) = command(name)
        if (p.isEmpty() && n != id(MoondropCommands.EQ_PRESETS).get) return false
        if (packet.isNotification) {
            when (n) {
                id(MoondropCommands.EQ_PRESENT).notification -> eqPresent = p[0].toInt() == 1
                id(MoondropCommands.EQ_SELECTED).notification -> {
                    eqSelected = p[0].toInt() and 0xFF
                    if (eqBands.isNotEmpty()) outbox = outbox + request(MoondropCommands.EQ_BANDS, 0, eqBands.size - 1)
                }
                id(MoondropCommands.EQ_BANDS).notification -> {
                    val indices = p.drop(1).take(p[0].toInt() and 0xFF).map { it.toInt() and 0xFF }
                    if (indices.isNotEmpty()) outbox = outbox + request(MoondropCommands.EQ_BANDS, indices.min(), indices.max())
                    return false
                }
                else -> return false
            }
            return true
        }
        when (n) {
            id(MoondropCommands.EQ_PRESENT).get -> eqPresent = p[0].toInt() == 1
            id(MoondropCommands.EQ_PRESETS).get -> eqPresetIds = p.drop(1).take(p[0].toInt() and 0xFF).map { it.toInt() and 0xFF }
            id(MoondropCommands.EQ_SELECTED).get -> eqSelected = p[0].toInt() and 0xFF
            id(MoondropCommands.EQ_BAND_COUNT).get -> {
                val count = p[0].toInt() and 0xFF
                if (count > 0) outbox = outbox + request(MoondropCommands.EQ_BANDS, 0, count - 1)
                return false
            }
            id(MoondropCommands.EQ_BANDS).get -> return eqBandsFrom(p)
            else -> return false
        }
        return true
    }

    /** A band reply: start and end, then an optional BE16 pre-gain (when the length says so), then seven-byte records. */
    private fun eqBandsFrom(p: ByteArray): Boolean {
        if (p.size < 2) return false
        val start = p[0].toInt() and 0xFF
        val end = p[1].toInt() and 0xFF
        val count = end - start + 1
        if (count <= 0) return false
        val head = when (p.size) {
            2 + 7 * count -> 2
            4 + 7 * count -> 4
            else -> return false
        }
        if (head == 4) eqPreGain = (((p[2].toInt() shl 8) or (p[3].toInt() and 0xFF)).toShort()).toInt()
        val bands = eqBands.toMutableList()
        while (bands.size < end + 1) bands += RawBand(0, 0, 0, 0)
        for (i in 0 until count) {
            val o = head + 7 * i
            fun u16(at: Int) = ((p[at].toInt() and 0xFF) shl 8) or (p[at + 1].toInt() and 0xFF)
            bands[start + i] = RawBand(u16(o), u16(o + 2), p[o + 4].toInt() and 0xFF, ((p[o + 5].toInt() shl 8) or (p[o + 6].toInt() and 0xFF)).toShort().toInt())
        }
        eqBands = bands
        if (eqBase.size != bands.size && bands.none { it.freq == 0 }) eqBase = bands
        return true
    }

    /**
     * The frames of a custom curve of [gains] (whole dB, one per band): the bands as the earbuds reported them with only their gains changed, in chunks of seven records
     * (the Bluetrum builder's limit), each with the start and end indices and the pre-gain the earbuds reported; then the reads that confirm them.
     */
    internal fun eqWrite(gains: List<Double>, tune: List<EqBandTune>? = null): List<ByteArray>? {
        if (eqBands.isEmpty() || gains.size != eqBands.size || tune != null && tune.size != gains.size) return null
        // Each band's frequency and Q go as the user chose them (the write carries both, 16 bits each; Q times 4096); the filter byte stays as reported.
        val bands = eqBands.mapIndexed { i, b ->
            val t = tune?.get(i)
            RawBand(t?.hz?.coerceIn(0, 0xFFFF) ?: b.freq, t?.let { kotlin.math.round(it.q * EQ_Q_SCALE).toInt().coerceIn(0, 0xFFFF) } ?: b.q, b.filter, Math_round60(gains[i]))
        }
        val frames = mutableListOf<ByteArray>()
        if (model?.eqBackend == "airoha") {
            // The Airoha products take a container of coefficients for four sample rates, then the bands for their screen (MoondropAiroha).
            val airoha = bands.map { MoondropAiroha.Band(it.freq.toDouble(), it.q / EQ_Q_SCALE, it.gain / EQ_GAIN_SCALE, it.filter) }
            frames += request(MoondropCommands.EQ_AIROHA_PREPARE, AIROHA_PREPARE_0, AIROHA_PREPARE_1)
            for (chunk in MoondropAiroha.chunks(MoondropAiroha.container(airoha))) frames += MoondropPacket.request(MoondropWire.FEATURE_EQ, command(MoondropCommands.EQ_BANDS).set!!, chunk).raw()
            frames += MoondropPacket.request(MoondropWire.FEATURE_EQ, command(MoondropCommands.EQ_AIROHA_UI).get, MoondropAiroha.uiData(airoha, eqPreGain / EQ_GAIN_SCALE)).raw()
            frames += request(MoondropCommands.EQ_SELECTED)
            frames += request(MoondropCommands.EQ_BANDS, 0, bands.size - 1)
            eqBands = bands
            return frames
        }
        for (start in bands.indices step EQ_CHUNK) {
            val end = minOf(start + EQ_CHUNK, bands.size) - 1
            val body = mutableListOf(start, end, (eqPreGain shr 8) and 0xFF, eqPreGain and 0xFF)
            for (i in start..end) {
                val b = bands[i]
                body += listOf((b.freq shr 8) and 0xFF, b.freq and 0xFF, (b.q shr 8) and 0xFF, b.q and 0xFF, b.filter, (b.gain shr 8) and 0xFF, b.gain and 0xFF)
            }
            frames += request(MoondropCommands.EQ_BANDS, *body.toIntArray(), set = true)
        }
        frames += request(MoondropCommands.EQ_SELECTED)
        frames += request(MoondropCommands.EQ_BANDS, 0, bands.size - 1)
        eqBands = bands
        return frames
    }

    /** The frames that select preset [id], and the reads of what it holds. */
    internal fun eqSelect(id: Int): List<ByteArray> = listOf(request(MoondropCommands.EQ_SELECTED, id, set = true), request(MoondropCommands.EQ_SELECTED), request(MoondropCommands.EQ_BANDS, 0, maxOf(eqBands.size, 1) - 1))

    private fun Math_round60(db: Double): Int = kotlin.math.round(db * EQ_GAIN_SCALE).toInt().coerceIn(-32768, 32767)

    /** ANC V2 and V3: the mode (read, or a change notification) and the five bytes of the button's cycle. */
    private fun onAnc(packet: MoondropPacket, p: ByteArray): Boolean {
        val mode = command(ancModeId() ?: return false)
        val cycle = command(ancCycleId() ?: return false)
        if (packet.command == mode.get || (packet.isNotification && packet.command == mode.notification)) {
            if (p.isEmpty()) return false
            val name = MoondropTables.ANC_MODES[p[0].toInt() and 0xFF] ?: return false
            ancMode = name
            val value = Command.ANC_MODE.labels.entries.firstOrNull { it.value == name }?.key ?: return false
            current = current.copy(
                values = current.values + (Command.ANC_MODE to Value.Number(value)),
                noiseModeValues = MoondropTables.ANC_MODES.values.mapNotNull { n -> Command.ANC_MODE.labels.entries.firstOrNull { it.value == n }?.key }.sorted(),
            )
            return true
        }
        if (packet.feature == MoondropWire.FEATURE_ANC_V3 && (packet.command == cycle.get || (packet.isNotification && packet.command == cycle.notification)) && p.size == CYCLE_BYTES) {
            ancCycle = p
            return true
        }
        return false
    }

    private fun ancFeature(): Int? = listOf(MoondropWire.FEATURE_ANC_V3, MoondropWire.FEATURE_ANC_V2).firstOrNull { it in features }

    private fun ancModeId(): String? = when (ancFeature()) {
        MoondropWire.FEATURE_ANC_V3 -> MoondropCommands.ANC_V3_MODE
        MoondropWire.FEATURE_ANC_V2 -> MoondropCommands.ANC_V2_MODE
        else -> null
    }

    private fun ancCycleId(): String? = when (ancFeature()) {
        MoondropWire.FEATURE_ANC_V3 -> MoondropCommands.ANC_V3_CYCLE
        MoondropWire.FEATURE_ANC_V2 -> MoondropCommands.ANC_V2_CYCLE
        else -> null
    }

    /** The touch layout the earbuds list: the newest of V3, V4 and V2 (a product has one). */
    private class Touch(val feature: Int, val defaultId: String, val currentId: String, val gestures: List<String>)

    private val touch: Touch?
        get() = listOf(
            Touch(MoondropWire.FEATURE_TOUCH_V3, MoondropCommands.TOUCH_V3_DEFAULT, MoondropCommands.TOUCH_V3, MoondropTables.TOUCH_V3_GESTURES),
            Touch(MoondropWire.FEATURE_TOUCH_V4, MoondropCommands.TOUCH_V4_DEFAULT, MoondropCommands.TOUCH_V4, MoondropTables.TOUCH_V4_GESTURES),
            Touch(MoondropWire.FEATURE_TOUCH_V2, MoondropCommands.TOUCH_DEFAULT, MoondropCommands.TOUCH, MoondropTables.TOUCH_V2_GESTURES),
        ).firstOrNull { it.feature in features }

    /** Touch: one byte per gesture; the high nibble is the left earbud's action and the low nibble the right's. */
    private fun onTouch(number: Int, p: ByteArray): Boolean {
        val t = touch ?: return false
        if (p.size != t.gestures.size) return false
        when (number) {
            command(t.defaultId).get -> touchDefault = p
            command(t.currentId).get -> touchNow = p
            else -> return false
        }
        return true
    }

    /** The legacy touch (feature 1): eleven bytes, one per action, with the current read's one leading byte (docs: tables.legacy in data/moondrop/commands.json). */
    private fun onLegacy(number: Int, p: ByteArray): Boolean {
        if (p.size != LEGACY_ACTIONS_SIZE && p.size != LEGACY_ACTIONS_SIZE + 1) return false
        when (number) {
            command(MoondropCommands.LEGACY_DEFAULT).get -> legacyDefault = p
            command(MoondropCommands.LEGACY).get -> legacyNow = p
            else -> return false
        }
        return true
    }

    /** The actions the app shows no row for on this product (data/moondrop/commands.json, tables.legacy.unavailable). */
    private fun legacyUnavailable(): List<String> = MoondropTables.LEGACY_UNAVAILABLE[model?.name].orEmpty()

    private fun legacySlot(array: ByteArray, action: Int): Int = array[action + array.size - LEGACY_ACTIONS_SIZE].toInt() and 0xFF

    /** "left_single", "both_hold3"... for a slot's byte, or "none" when it names no ear and gesture. */
    private fun legacyAssignment(byte: Int): String {
        val ear = MoondropTables.LEGACY_EARS[byte and 0xF0] ?: return "none"
        val gesture = MoondropTables.LEGACY_GESTURES[byte and 0x0F] ?: return "none"
        return "${ear}_$gesture"
    }

    private fun legacyByte(option: String): Int? {
        // An action with no gesture is the byte the table names (the app's own "nothing", issue #104).
        if (option == LEGACY_NONE_OPTION) return MoondropTables.LEGACY_NONE
        val (ear, gesture) = option.split("_").takeIf { it.size == 2 } ?: return null
        val e = MoondropTables.LEGACY_EARS.entries.firstOrNull { it.value == ear }?.key ?: return null
        val g = MoondropTables.LEGACY_GESTURES.entries.firstOrNull { it.value == gesture }?.key ?: return null
        return e or g
    }

    private fun changeLegacy(change: SettingChange.Choice): List<ByteArray>? {
        val now = legacyNow ?: return null
        val name = change.key.removePrefix(LEGACY_PREFIX)
        if (name in legacyUnavailable()) return null
        val action = MoondropTables.LEGACY_ACTIONS.indexOf(name).takeIf { it >= 0 } ?: return null
        val byte = legacyByte(change.option) ?: return null
        val next = now.copyOf()
        next[action + now.size - LEGACY_ACTIONS_SIZE] = byte.toByte()
        return writeLegacy(next)
    }

    private fun writeLegacy(bytes: ByteArray): List<ByteArray> {
        legacyNow = bytes
        readBacks = listOf(request(MoondropCommands.LEGACY))
        return listOf(request(MoondropCommands.LEGACY, *IntArray(bytes.size) { bytes[it].toInt() and 0xFF }, set = true))
    }

    private fun legacyGroups(): List<SettingGroup> {
        val now = legacyNow ?: return emptyList()
        if (touch != null) return emptyList()
        val options = listOf(LEGACY_NONE_OPTION) + listOf("left", "right", "both").flatMap { ear -> listOf("single", "double", "triple", "hold1", "hold3").map { "${ear}_$it" } }
        val off = legacyUnavailable()
        val rows = MoondropTables.LEGACY_ACTIONS.mapIndexedNotNull { i, name ->
            if (name in off) null else Setting.Choice(LEGACY_PREFIX + name, legacyAssignment(legacySlot(now, i)), options)
        }
        return buildList {
            add(SettingGroup("legacy_touch", SettingTab.CONTROLS, rows))
            val default = legacyDefault
            if (default != null && !default.contentEquals(now)) add(SettingGroup("touch_default", SettingTab.CONTROLS, listOf(Setting.Action(KEY_TOUCH_DEFAULT))))
        }
    }

    private fun onBasic(number: Int, p: ByteArray): Boolean {
        val c = MoondropCommands.ALL.firstOrNull { it.feature == MoondropWire.FEATURE_BASIC && it.get == number } ?: return false
        when (c.id) {
            MoondropCommands.FEATURES, MoondropCommands.NEXT_FEATURES -> {
                if (p.isEmpty()) return false
                var i = 1
                while (i + 1 < p.size) {
                    features[p[i].toInt() and 0xFF] = p[i + 1].toInt() and 0xFF
                    i += 2
                }
                outbox = outbox + if (p[0].toInt() == 1) listOf(request(MoondropCommands.NEXT_FEATURES)) else afterFeatures()
                return false
            }
            MoondropCommands.APPLICATION_VERSION -> {
                val text = p.filter { it.toInt() in 0x20..0x7E }.toByteArray().decodeToString().trim()
                if (text.isEmpty()) return false
                current = current.copy(values = current.values + (Command.FIRMWARE_VERSION to Value.Text(text)))
                return true
            }
        }
        return false
    }

    /** With the list complete: register the notifications of the features PairFree uses, then read every control the earbuds have. */
    private fun afterFeatures(): List<ByteArray> = buildList {
        val registered = listOf(MoondropWire.FEATURE_BATTERY, MoondropWire.FEATURE_AUDIO_CURATION, MoondropWire.FEATURE_ANC_V2, MoondropWire.FEATURE_ANC_V3, MoondropWire.FEATURE_MULTIPOINT, MoondropWire.FEATURE_DYNAMIC_BASS, MoondropWire.FEATURE_EQ)
        for (feature in registered) if (feature in features) add(request(MoondropCommands.REGISTER_NOTIFICATIONS, feature))
        add(request(MoondropCommands.GAIA_VERSION))
        add(request(MoondropCommands.VARIANT_NAME))
        add(request(MoondropCommands.APPLICATION_VERSION))
        if (MoondropWire.FEATURE_BATTERY in features) add(request(MoondropCommands.BATTERY_COMPONENTS))
        if (MoondropWire.FEATURE_AUDIO_CURATION in features) {
            add(request(MoondropCommands.CURATION_FEATURE_STATE))
            add(request(MoondropCommands.CURATION_MODE_COUNT))
            add(request(MoondropCommands.CURATION_MODE))
        }
        if (MoondropWire.FEATURE_DAC_GAIN in features) add(request(MoondropCommands.DAC_GAIN))
        ancModeId()?.let { add(request(it)) }
        ancCycleId()?.let { add(request(it)) }
        touch?.let {
            add(request(it.defaultId))
            add(request(it.currentId))
        }
        if (MoondropWire.FEATURE_VOICE in features) add(request(MoondropCommands.PROMPT_VOICE))
        if (touch == null && MoondropWire.FEATURE_EARBUD in features) {
            add(request(MoondropCommands.LEGACY_DEFAULT))
            add(request(MoondropCommands.LEGACY))
        }
        if (MoondropWire.FEATURE_AUDIO_STORAGE in features) {
            add(request(MoondropCommands.PLAYBACK_STATUS))
            add(request(MoondropCommands.PLAYBACK_VOLUME))
            add(request(MoondropCommands.PLAYBACK_TIME))
            for (area in 0..1) {
                listAreas.addLast(area)
                add(request(MoondropCommands.PLAYBACK_LIST, area))
            }
        }
        if (MoondropWire.FEATURE_EQ in features) {
            add(request(MoondropCommands.EQ_PRESENT))
            add(request(MoondropCommands.EQ_PRESETS))
            add(request(MoondropCommands.EQ_SELECTED))
            add(request(MoondropCommands.EQ_BAND_COUNT))
        }
        if (MoondropWire.FEATURE_MULTIPOINT in features) {
            add(request(MoondropCommands.MULTIPOINT_DEVICE_1))
            add(request(MoondropCommands.MULTIPOINT_DEVICE_2))
        }
        for (s in MoondropSettings.ALL) if (s.feature in features) add(feature(s.feature, s.get))
    }

    private fun onBattery(packet: MoondropPacket, p: ByteArray): Boolean {
        val levels = command(MoondropCommands.BATTERY_LEVELS)
        if (packet.isReply && packet.command == command(MoondropCommands.BATTERY_COMPONENTS).get) {
            batteryComponents = p.map { it.toInt() and 0xFF }.filter { it in 0..3 }
            if (batteryComponents.isNotEmpty()) outbox = outbox + batteryRead()
            return false
        }
        if (packet.command != levels.get && !(packet.isNotification && packet.command == levels.notification)) return false
        // Levels: (component, level) pairs, from the read's reply or the notification. A level outside 0..100 is not taken for a percentage.
        val next = current.values.toMutableMap()
        var i = 0
        while (i + 1 < p.size) {
            val level = p[i + 1].toInt() and 0xFF
            val key = when (p[i].toInt() and 0xFF) {
                0, 1 -> Command.BATTERY_LEFT
                2 -> Command.BATTERY_RIGHT
                3 -> Command.BATTERY_CASE
                else -> null
            }
            if (key != null && level in 0..100) next[key] = Value.Number(level)
            i += 2
        }
        current = current.copy(values = next)
        return true
    }

    private fun onCuration(packet: MoondropPacket, p: ByteArray): Boolean {
        val get = command(MoondropCommands.CURATION_MODE)
        if (packet.command != get.get && !(packet.isNotification && packet.command == get.notification)) return false
        if (p.isEmpty()) return false
        val name = MoondropTables.CURATION_READ[p[0].toInt() and 0xFF] ?: return false
        curationMode = name
        val value = Command.ANC_MODE.labels.entries.firstOrNull { it.value == name }?.key
        val offered = model?.curation?.mapNotNull { n -> Command.ANC_MODE.labels.entries.firstOrNull { it.value == n }?.key }
        current = current.copy(
            values = if (value != null) current.values + (Command.ANC_MODE to Value.Number(value)) else current.values,
            noiseModeValues = offered ?: current.noiseModeValues,
        )
        return true
    }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command != Command.ANC_MODE) return null
        val name = Command.ANC_MODE.labels[value] ?: return null
        if (model != null && name in model.curation && MoondropWire.FEATURE_AUDIO_CURATION in features) {
            val byte = MoondropTables.CURATION_WRITE[name] ?: return null
            curationMode = name
            current = current.copy(values = current.values + (Command.ANC_MODE to Value.Number(value)))
            readBacks = listOf(request(MoondropCommands.CURATION_MODE))
            return listOf(request(MoondropCommands.CURATION_MODE, byte, set = true))
        }
        val id = ancModeId() ?: return null
        val byte = MoondropTables.ANC_MODES.entries.firstOrNull { it.value == name }?.key ?: return null
        ancMode = name
        current = current.copy(values = current.values + (Command.ANC_MODE to Value.Number(value)))
        readBacks = listOf(request(id))
        return listOf(request(id, byte, set = true))
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        val key = change.key
        if (change is SettingChange.Press && key == KEY_TOUCH_DEFAULT) return if (touch == null) legacyDefault?.let { writeLegacy(it) } else touchDefault?.let { writeTouch(it) }
        if (change is SettingChange.Choice && key.startsWith(LEGACY_PREFIX)) return changeLegacy(change)
        if (change is SettingChange.Choice && key.startsWith(TOUCH_PREFIX)) return changeTouch(change)
        if (change is SettingChange.Choice && key == KEY_REPLACE_TARGET) {
            if (change.option !in soundIndexByName) return null
            replaceTarget = change.option
            return emptyList()
        }
        if (change is SettingChange.Choice && key == KEY_REPLACE_UPLOAD) return PickedFiles.take(change.option)?.let { (name, bytes) -> startUpload(name, bytes, replace = true) }
        if (change is SettingChange.Choice && key == KEY_UPLOAD) return PickedFiles.take(change.option)?.let { (name, bytes) -> startUpload(name, bytes) }
        if (key.startsWith(SLEEP_PREFIX)) return changeSleep(change)
        if (key == KEY_PROMPT || key == KEY_PROMPT_VOLUME) {
            val now = voice ?: return null
            val next = now.copyOf()
            when {
                key == KEY_PROMPT && change is SettingChange.Toggle -> next[0] = if (change.on) 1 else 0
                key == KEY_PROMPT_VOLUME && change is SettingChange.Level -> next[1] = change.value.coerceIn(0, 100).toByte()
                else -> return null
            }
            voice = next
            readBacks = listOf(request(MoondropCommands.PROMPT_VOICE))
            return listOf(request(MoondropCommands.PROMPT_VOICE, *IntArray(VOICE_BYTES) { next[it].toInt() and 0xFF }, set = true))
        }
        if (change is SettingChange.Press && key.startsWith(FIND_PREFIX)) return find(key.removePrefix(FIND_PREFIX))
        if (key.startsWith(CYCLE_PREFIX)) return changeCycle(change)
        if (change is SettingChange.Press && key.startsWith(SOURCE_PREFIX) && key.endsWith(SOURCE_DISCONNECT)) return disconnectSource(key.removePrefix(SOURCE_PREFIX).removeSuffix(SOURCE_DISCONNECT).toIntOrNull())
        MoondropSettings.ALL.firstOrNull { SETTING_PREFIX + it.id == key }?.let { return changeSetting(it, change) }
        if (change !is SettingChange.Choice || key != KEY_DAC_GAIN) return null
        val table = gainTable() ?: return null
        val index = table.entries.firstOrNull { it.value == change.option }?.key ?: return null
        gainIndex = index
        readBacks = listOf(request(MoondropCommands.DAC_GAIN))
        return listOf(request(MoondropCommands.DAC_GAIN, index, set = true))
    }

    private fun changeSetting(s: MoondropSetting, change: SettingChange): List<ByteArray>? {
        if (s.feature !in features) return null
        if (s.kind == "timer") {
            if (change !is SettingChange.Choice) return null
            val minutes = s.options.entries.firstOrNull { it.value == change.option }?.key ?: return null
            val keep = if (minutes == 0) timerMinutes[s.id] ?: s.options.keys.filter { it > 0 }.min() else minutes
            raw[s.id] = minutes
            timerMinutes[s.id] = keep
            readBacks = listOf(feature(s.feature, s.get))
            return listOf(feature(s.feature, s.set, if (minutes == 0) 0 else 1, keep.coerceIn(1, 255)))
        }
        val value = when {
            s.kind == "toggle" && change is SettingChange.Toggle -> if (change.on != s.invert) 1 else 0
            s.kind == "level" && change is SettingChange.Level -> change.value.coerceIn(s.min, s.max) * s.scale
            s.kind == "choice" && change is SettingChange.Choice -> s.options.entries.firstOrNull { it.value == change.option }?.key ?: return null
            else -> return null
        }
        raw[s.id] = value
        readBacks = listOf(feature(s.feature, s.get))
        return listOf(feature(s.feature, s.set, value))
    }

    /** White noise: the switch, the next and previous sound, stop, the volume (0 to 100) and the timer in minutes. */
    private fun changeSleep(change: SettingChange): List<ByteArray>? {
        if (MoondropWire.FEATURE_AUDIO_STORAGE !in features) return null
        return when {
            change is SettingChange.Toggle && change.key == KEY_SLEEP_PLAYING -> {
                playing = change.on
                readBacks = listOf(request(MoondropCommands.PLAYBACK_STATUS))
                listOf(request(MoondropCommands.PLAYBACK_SWITCH, if (change.on) 1 else 0))
            }
            // PLAY_FILE as the white noise library's item sends it (docs/moondrop/PROTOCOL.md section 14): the area, the name's length, the name, the mode 1.
            change is SettingChange.Choice && change.key == KEY_SLEEP_LIST -> {
                val area = sounds[change.option] ?: return null
                val name = change.option.encodeToByteArray()
                if (name.size > MAX_SOUND_NAME) return null
                playingName = change.option
                readBacks = listOf(request(MoondropCommands.PLAYBACK_STATUS))
                listOf(MoondropPacket.request(command(MoondropCommands.PLAYBACK_PLAY).feature, command(MoondropCommands.PLAYBACK_PLAY).get, byteArrayOf(area.toByte(), name.size.toByte()) + name + byteArrayOf(PLAY_MODE.toByte())).raw())
            }
            change is SettingChange.Press && change.key == KEY_SLEEP_NEXT -> listOf(request(MoondropCommands.PLAYBACK_NEXT))
            change is SettingChange.Press && change.key == KEY_SLEEP_PREVIOUS -> listOf(request(MoondropCommands.PLAYBACK_PREVIOUS))
            change is SettingChange.Press && change.key == KEY_SLEEP_STOP -> listOf(request(MoondropCommands.PLAYBACK_STOP))
            change is SettingChange.Level && change.key == KEY_SLEEP_VOLUME -> {
                volume = change.value.coerceIn(0, 100)
                listOf(request(MoondropCommands.PLAYBACK_VOLUME, volume!!, set = true))
            }
            change is SettingChange.Level && change.key == KEY_SLEEP_MINUTES -> {
                minutes = change.value.coerceIn(0, 255)
                listOf(request(MoondropCommands.PLAYBACK_TIME, minutes!!, set = true))
            }
            else -> null
        }
    }

    /** Disconnects one of the connected phones with its address, as the app's dialog does, and reads both slots again. */
    private fun disconnectSource(slot: Int?): List<ByteArray>? {
        if (MoondropWire.FEATURE_MULTIPOINT !in features) return null
        val address = sources.getOrNull((slot ?: return null) - 1)?.first ?: return null
        readBacks = listOf(request(MoondropCommands.MULTIPOINT_DEVICE_1), request(MoondropCommands.MULTIPOINT_DEVICE_2))
        return listOf(request(MoondropCommands.MULTIPOINT_DISCONNECT, *IntArray(address.size) { address[it].toInt() and 0xFF }))
    }

    private fun sourcesGroup(): SettingGroup? {
        if (MoondropWire.FEATURE_MULTIPOINT !in features) return null
        val rows = buildList<Setting> {
            for ((i, source) in sources.withIndex()) {
                val (_, name) = source ?: continue
                add(Setting.Information("${SOURCE_PREFIX}${i + 1}", name.ifEmpty { "?" }))
                add(Setting.Action("${SOURCE_PREFIX}${i + 1}$SOURCE_DISCONNECT"))
            }
        }
        return rows.takeIf { it.isNotEmpty() }?.let { SettingGroup("sources", SettingTab.DEVICE, it) }
    }

    private fun sleepGroup(): SettingGroup? {
        if (MoondropWire.FEATURE_AUDIO_STORAGE !in features) return null
        val rows = buildList<Setting> {
            playing?.let { add(Setting.Toggle(KEY_SLEEP_PLAYING, it)) }
            volume?.let { add(Setting.Level(KEY_SLEEP_VOLUME, it, 0, 100)) }
            minutes?.let { add(Setting.Level(KEY_SLEEP_MINUTES, it, 0, 255)) }
            if (listed && !listedWithoutIndex) add(Setting.Pick(KEY_UPLOAD, "mp3", enabled = upload == null))
            if (listed && soundIndexByName.isNotEmpty()) {
                add(Setting.Choice(KEY_REPLACE_TARGET, replaceTarget, soundIndexByName.keys.toList()))
                if (replaceTarget != null) add(Setting.Pick(KEY_REPLACE_UPLOAD, "mp3", enabled = upload == null))
            }
            uploadStatus?.let { add(Setting.Information(KEY_UPLOAD_STATUS, it)) }
            if (sounds.isNotEmpty()) add(Setting.Choice(KEY_SLEEP_LIST, playingName?.takeIf { it in sounds }, sounds.keys.toList()))
            playingName?.let { add(Setting.Information(KEY_SLEEP_NOW, it)) }
            if (playing != null) {
                add(Setting.Action(KEY_SLEEP_PREVIOUS))
                add(Setting.Action(KEY_SLEEP_NEXT))
                add(Setting.Action(KEY_SLEEP_STOP))
            }
        }
        return rows.takeIf { it.isNotEmpty() }?.let { SettingGroup("sleep_sounds", SettingTab.DEVICE, it) }
    }

    /** The audible find (feature 34): a target byte starts it, an empty body stops it. */
    private fun find(what: String): List<ByteArray>? {
        if (MoondropWire.FEATURE_FIND !in features) return null
        if (what == "stop") return listOf(request(MoondropCommands.FIND, set = true))
        val target = FIND_TARGETS.indexOf(what).takeIf { it >= 0 } ?: return null
        return listOf(request(MoondropCommands.FIND, target))
    }

    /** The button's cycle: five bytes (ENABLED, ACON, ACOFF, TP, ORDER) written whole. */
    private fun changeCycle(change: SettingChange): List<ByteArray>? {
        val now = ancCycle ?: return null
        val slot = CYCLE_SLOTS.indexOf(change.key.removePrefix(CYCLE_PREFIX)).takeIf { it >= 0 } ?: return null
        val next = now.copyOf()
        next[slot] = when {
            change is SettingChange.Toggle && slot < ORDER_SLOT -> if (change.on) 1 else 0
            change is SettingChange.Choice && slot == ORDER_SLOT -> MoondropTables.ANC_CYCLE_ORDERS.indexOf(change.option).takeIf { it >= 0 } ?: return null
            else -> return null
        }.toByte()
        ancCycle = next
        val id = ancCycleId() ?: return null
        readBacks = listOf(request(id))
        return listOf(request(id, *IntArray(next.size) { next[it].toInt() and 0xFF }, set = true))
    }

    private fun changeTouch(change: SettingChange.Choice): List<ByteArray>? {
        val t = touch ?: return null
        val now = touchNow ?: return null
        val (side, gesture) = change.key.removePrefix(TOUCH_PREFIX).split("_").takeIf { it.size == 2 } ?: return null
        val slot = t.gestures.indexOf(gesture).takeIf { it >= 0 } ?: return null
        val action = MoondropTables.TOUCH_V2_ACTIONS.entries.firstOrNull { it.value == change.option }?.key ?: return null
        val byte = now[slot].toInt() and 0xFF
        val next = now.copyOf()
        next[slot] = when (side) {
            "left" -> (action shl 4) or (byte and 0x0F)
            "right" -> (byte and 0xF0) or action
            else -> return null
        }.toByte()
        return writeTouch(next)
    }

    /** Writes every byte (the app always sends the whole set) and reads them back. */
    private fun writeTouch(bytes: ByteArray): List<ByteArray> {
        val t = touch ?: return emptyList()
        touchNow = bytes
        readBacks = listOf(request(t.currentId))
        return listOf(request(t.currentId, *IntArray(bytes.size) { bytes[it].toInt() and 0xFF }, set = true))
    }

    private fun touchGroups(): List<SettingGroup> {
        val t = touch ?: return emptyList()
        val now = touchNow ?: return emptyList()
        if (now.size != t.gestures.size) return emptyList()
        val options = MoondropTables.TOUCH_V2_ACTIONS.entries.sortedBy { it.key }.map { it.value }
        return buildList {
            for (side in listOf("left", "right")) {
                val rows = t.gestures.mapIndexed { slot, gesture ->
                    val byte = now[slot].toInt() and 0xFF
                    val action = if (side == "left") byte shr 4 else byte and 0x0F
                    Setting.Choice("$TOUCH_PREFIX${side}_$gesture", MoondropTables.TOUCH_V2_ACTIONS[action], options)
                }
                add(SettingGroup("touch_$side", SettingTab.CONTROLS, rows))
            }
            val default = touchDefault
            if (default != null && !default.contentEquals(now)) add(SettingGroup("touch_default", SettingTab.CONTROLS, listOf(Setting.Action(KEY_TOUCH_DEFAULT))))
        }
    }

    private fun gainTable(): Map<Int, String>? = model?.dacGain?.let { MoondropTables.DAC_GAIN[it] }

    /** One row of the table, from the last value the earbuds gave; null before they have answered. */
    private fun row(s: MoondropSetting): Setting? {
        val v = raw[s.id] ?: return null
        val key = SETTING_PREFIX + s.id
        return when (s.kind) {
            "toggle" -> Setting.Toggle(key, (v != 0) != s.invert)
            "level" -> Setting.Level(key, (v / s.scale).coerceIn(s.min, s.max), s.min, s.max, enabled = raw["post_gain_enable"]?.let { it != 0 } ?: true)
            "choice", "timer" -> Setting.Choice(key, s.options[v], s.options.values.toList())
            else -> null
        }
    }

    private fun cycleGroup(): SettingGroup? {
        val c = ancCycle ?: return null
        val rows = buildList<Setting> {
            for (slot in 0 until ORDER_SLOT) add(Setting.Toggle(CYCLE_PREFIX + CYCLE_SLOTS[slot], c[slot].toInt() != 0))
            add(Setting.Choice(CYCLE_PREFIX + CYCLE_SLOTS[ORDER_SLOT], MoondropTables.ANC_CYCLE_ORDERS.getOrNull(c[ORDER_SLOT].toInt() and 0xFF), MoondropTables.ANC_CYCLE_ORDERS))
        }
        return SettingGroup("noise_button", SettingTab.HOME, rows)
    }

    override val groups: List<SettingGroup>
        get() = buildList {
            val table = gainTable()
            val index = gainIndex
            val byGroup = linkedMapOf<Pair<String, String>, MutableList<Setting>>()
            if (table != null && index != null) byGroup.getOrPut(SettingTab.SOUND.name to "sound") { mutableListOf() }.add(Setting.Choice(KEY_DAC_GAIN, table[index], GAIN_ORDER.filter { it in table.values }))
            for (s in MoondropSettings.ALL) if (s.feature in features) row(s)?.let { byGroup.getOrPut(s.tab to s.group) { mutableListOf() }.add(it) }
            for ((where, rows) in byGroup) add(SettingGroup(where.second, SettingTab.valueOf(where.first), rows))
            cycleGroup()?.let { add(it) }
            sleepGroup()?.let { add(it) }
            sourcesGroup()?.let { add(it) }
            voice?.let { v ->
                add(SettingGroup("other", SettingTab.DEVICE, listOf(Setting.Toggle(KEY_PROMPT, (v[0].toInt() and 0xFF) == 1), Setting.Level(KEY_PROMPT_VOLUME, (v[1].toInt() and 0xFF).coerceAtMost(100), 0, 100))))
            }
            addAll(touchGroups())
            addAll(legacyGroups())
            if (MoondropWire.FEATURE_FIND in features) add(SettingGroup("find", SettingTab.DEVICE, FIND_TARGETS.map { Setting.Action(FIND_PREFIX + it) } + Setting.Action(FIND_PREFIX + "stop")))
        }

    public companion object {
        /** The settings' keys, for the screens' words (`setting_<key>` in strings.xml). */
        public const val KEY_DAC_GAIN: String = "moondrop_dac_gain"
        public const val KEY_TOUCH_DEFAULT: String = "moondrop_touch_default"
        public const val TOUCH_PREFIX: String = "moondrop_touch_"
        public const val LEGACY_PREFIX: String = "moondrop_legacy_"
        private const val LEGACY_NONE_OPTION = "none"
        public const val SETTING_PREFIX: String = "moondrop_"
        public const val FIND_PREFIX: String = "moondrop_find_"
        public const val CYCLE_PREFIX: String = "moondrop_anc_cycle_"
        public const val KEY_PROMPT: String = "moondrop_prompt_tone"
        public const val KEY_PROMPT_VOLUME: String = "moondrop_prompt_volume"
        public const val SLEEP_PREFIX: String = "moondrop_sleep_"
        private const val MAX_SOUND_NAME = 240
        private const val PLAY_MODE = 1
        public const val KEY_SLEEP_PLAYING: String = "moondrop_sleep_playing"
        public const val KEY_SLEEP_VOLUME: String = "moondrop_sleep_volume"
        public const val KEY_SLEEP_MINUTES: String = "moondrop_sleep_minutes"
        public const val KEY_SLEEP_NEXT: String = "moondrop_sleep_next"
        public const val KEY_SLEEP_PREVIOUS: String = "moondrop_sleep_previous"
        public const val KEY_SLEEP_STOP: String = "moondrop_sleep_stop"
        public const val KEY_SLEEP_LIST: String = "moondrop_sleep_list"
        public const val KEY_SLEEP_NOW: String = "moondrop_sleep_now"
        public const val KEY_UPLOAD: String = "moondrop_upload"
        public const val KEY_REPLACE_TARGET: String = "moondrop_replace_target"
        public const val KEY_REPLACE_UPLOAD: String = "moondrop_replace_upload"
        public const val KEY_UPLOAD_STATUS: String = "moondrop_upload_status"
        private const val UPLOAD_ATTEMPTS = 3
        private const val MAX_FILE_INDEX = 0xFFFF
        private const val STATUS_STORAGE_FULL = 130
        private const val STATUS_NAME_TOO_LONG = 131
        private const val STATUS_FILE_LIMIT = 138
        public const val SOURCE_PREFIX: String = "moondrop_source_"
        private const val SOURCE_DISCONNECT = "_disconnect"
        private const val SOURCE_HEAD = 7

        private const val CYCLE_BYTES = 5
        private const val VOICE_BYTES = 3
        private const val LEGACY_ACTIONS_SIZE = 11
        private const val EQ_CHUNK = 7
        private const val EQ_GAIN_SCALE = 60.0
        private const val EQ_Q_SCALE = 4096.0
        private const val AIROHA_PREPARE_0 = 0x2C
        private const val AIROHA_PREPARE_1 = 0xE4
        private const val ORDER_SLOT = 4
        private val CYCLE_SLOTS = listOf("enabled", "anc", "off", "transparency", "order")
        private val FIND_TARGETS = listOf("left", "right", "both")

        private const val REPLY_MS = 3_000L
        private const val GAP_MS = 20L
        private const val ACK = 0x8000
        private const val FAMILY_V3 = 3
        private const val SENT_KEPT = 5

        /** The gain levels from quietest to loudest, whichever index a model gives each. */
        private val GAIN_ORDER = listOf("low", "medium", "high")

        /** The key an answer carries: the vendor and the command word without its type (and, for the negotiation, without the acknowledgement bit). */
        public fun keyOf(vendor: Int, word: Int): Int =
            if (vendor == MoondropWire.NEGOTIATION_VENDOR) (vendor shl 16) or (word and ACK.inv() and 0xFFFF)
            else (vendor shl 16) or (word and (3 shl 7).inv() and 0xFFFF)
    }
}
