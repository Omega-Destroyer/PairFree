package io.github.omegadestroyer.pairfree.protocol.kz

import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import kotlin.math.roundToInt

/** One band of a GAIA v3 user equalizer as the 7-byte BandInfo reports it: frequency in Hz, Q scaled by 4096, filter and gain scaled by 60. */
public data class KzGaiaBand(val freqHz: Int, val qRaw: Int, val filter: Int, val gainRaw: Int)

/**
 * A KZ earbud or headphone on Qualcomm's GAIA as KZ Audio 1.0.8's `qualcomm_re` plugin speaks it (docs/kz/PROTOCOL.md, Qualcomm GAIA): first vendor 10's
 * API version request (command 768), whose answer selects the family. A v1/v2 device (apiMajor 1 or 2) gets the model's firmware, game mode, noise mode,
 * prompt tone and volume, dual connection, playback state and actions, find action and reads; a v3 device (apiMajor 3) gets the BASIC feature list, the
 * application version and, when MUSIC (feature 5) is listed, its equalizer state, presets, selected preset, band configuration and custom gains. One
 * message is awaited at a time. Over Bluetooth LE the packet goes out as it is; over the serial channel it is wrapped in the RFCOMM envelope at the
 * version the 768 reply names (1 until then). [allowed] is a closed list: it leaves out the upgrade, factory reset and notification-registration
 * commands. Nothing here has been tried on a device.
 *
 * The integer tables of the v1/v2 language (850/851), audio info (814/815), audio effect (852/853), call control (849) and the raw key setting (778/779)
 * are not mapped by the app's Java layer; they are not offered (data/completeness.json, kz-gaia-v12-tables).
 */
public class KzGaiaTalk(model: KzModel?, public val classic: Boolean) : KzTalk(model) {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current

    override val pacing: Pacing = Pacing(replyMs = 2_000L, gapMs = 50L, startGapMs = 50L, pollMs = 30_000L, showAtStart = true)

    private val reader = KzGaiaReader(classic)
    private val replies = linkedMapOf<String, ByteArray>()
    override val answered: Map<String, ByteArray> get() = replies

    private var outbox = emptyList<ByteArray>()
    private var readBacks = emptyList<ByteArray>()

    /** The apiMajor the 768 reply named: 1 or 2 for the classic vendor-10 commands, 3 for the vendor-29 features; null before the reply. */
    public var family: Int? = null
        private set
    public var protocolVersion: Int? = null
        private set
    public var apiMinor: Int? = null
        private set
    private var rfcommVersion = 1

    // v1/v2
    private var firmware: String? = null
    private var gameMode: Boolean? = null
    private var voiceMode: Int? = null
    private var promptTone: Boolean? = null
    private var multipoint: Boolean? = null
    private var hintVolume: Int? = null
    private var musicPlaying: Boolean? = null
    private var playState: Boolean? = null
    private var findActive = false

    // v3
    private val featureVersions = linkedMapOf<Int, Int>()
    /** The GAIA v3 features and their versions the earbuds listed (feature to version), for the device report. */
    public val features: Map<Int, Int> get() = featureVersions
    private var featuresDone = false
    public var gaiaVersion: Int? = null
        private set
    public var appVersion: String? = null
        private set
    internal var eqPresent: Boolean? = null
        private set
    internal var eqPresetIds: List<Int> = emptyList()
        private set
    internal var eqSelected: Int? = null
        private set
    internal var eqBandCount: Int = 0
        private set
    internal var eqBands: List<KzGaiaBand> = emptyList()
        private set
    private var eqConfigRequested = false

    override val protocolName: String
        get() = "Qualcomm GAIA " + when (family) {
            1, 2 -> "v1/v2"
            3 -> "v3"
            else -> "(before the version reply)"
        }

    override val bandEq: KzEq by lazy { KzGaiaEq(this) }

    private val neverSendV12: Set<Int> = setOf(
        KzCommands.GAIA_V1V2_CMD_773, KzCommands.GAIA_V1V2_CMD_4, KzCommands.GAIA_V1V2_CMD_1600,
        KzCommands.GAIA_V1V2_CMD_1601, KzCommands.GAIA_V1V2_CMD_1602, KzCommands.GAIA_V1V2_CMD_16385,
        KzCommands.GAIA_V1V2_CMD_16386, KzCommands.GAIA_V1V2_CMD_16513, KzCommands.GAIA_V1V2_EVENT18, KzWire.GAIA_EVENT_COMMAND,
    )
    private val neverSendV3Words: Set<Int> = setOf(
        (KzWire.GAIA_V3_FEATURE_BASIC shl 9) or KzCommands.GAIA_V3_BASIC_CMD_9,
        (KzWire.GAIA_V3_FEATURE_BASIC shl 9) or KzCommands.GAIA_V3_BASIC_CMD_10,
        (KzWire.GAIA_V3_FEATURE_CUSTOM shl 9) or KzCommands.GAIA_V3_CUSTOM_TASK_777,
        (KzWire.GAIA_V3_FEATURE_CUSTOM shl 9) or KzCommands.GAIA_V3_CUSTOM_TASK_787,
        (KzWire.GAIA_V3_FEATURE_ANC shl 9) or KzCommands.GAIA_V3_ANC_CMD_1,
        (KzWire.GAIA_V3_FEATURE_ANC shl 9) or KzCommands.GAIA_V3_ANC_CMD_2,
        (KzWire.GAIA_V3_FEATURE_ANC shl 9) or KzCommands.GAIA_V3_ANC_CMD_3,
        (KzWire.GAIA_V3_FEATURE_ANC shl 9) or KzCommands.GAIA_V3_ANC_CMD_4,
        (KzWire.GAIA_V3_FEATURE_ANC shl 9) or KzCommands.GAIA_V3_ANC_CMD_5,
        (KzWire.GAIA_V3_FEATURE_ANC shl 9) or KzCommands.GAIA_V3_ANC_CMD_6,
        (KzWire.GAIA_V3_FEATURE_ANC shl 9) or KzCommands.GAIA_V3_ANC_CMD_7,
    )

    override fun start(): List<ByteArray> = listOf(KzGaiaPacket.v1v2(KzCommands.GAIA_V1V2_CMD_768).raw())

    override fun poll(): List<ByteArray> = when (family) {
        1, 2 -> listOf(request(KzCommands.GAIA_V1V2_CMD_805), request(KzCommands.GAIA_V1V2_CMD_848))
        else -> emptyList()
    }

    private fun request(command: Int, payload: ByteArray = ByteArray(0)): ByteArray = KzGaiaPacket.v1v2(command, payload).raw()

    private fun v3(feature: Int, command: Int, payload: ByteArray = ByteArray(0)): ByteArray =
        KzGaiaPacket.v3(feature, command, KzWire.GAIA_V3_TYPE_COMMAND, payload).raw()

    override fun allowed(message: ByteArray): Boolean {
        val p = KzGaiaPacket.parse(message) ?: return false
        if (p.isV3) {
            if (p.type != KzWire.GAIA_V3_TYPE_COMMAND) return false
            if (p.word in neverSendV3Words || p.feature == KzWire.GAIA_V3_FEATURE_CUSTOM || p.feature == KzWire.GAIA_V3_FEATURE_ANC) return false
            return when (p.feature) {
                KzWire.GAIA_V3_FEATURE_BASIC -> when (p.command) {
                    KzCommands.GAIA_V3_BASIC_CMD_0, KzCommands.GAIA_V3_BASIC_CMD_1, KzCommands.GAIA_V3_BASIC_CMD_2,
                    KzCommands.GAIA_V3_BASIC_CMD_5 -> p.payload.isEmpty()
                    KzCommands.GAIA_V3_BASIC_CMD_7 -> p.payload.size == 1 && (p.payload[0].toInt() and 0xFF) == KzWire.GAIA_V3_FEATURE_MUSIC
                    KzCommands.GAIA_V3_BASIC_CMD_13 -> p.payload.contentEquals(byteArrayOf(KzWire.GAIA_V3_PROTOCOL_INFO_PARAM.toByte(), 0, 0, 0, KzWire.GAIA_V3_PROTOCOL_VERSION.toByte()))
                    else -> false
                }
                KzWire.GAIA_V3_FEATURE_MUSIC -> when (p.command) {
                    KzCommands.GAIA_V3_MUSIC_CMD_0, KzCommands.GAIA_V3_MUSIC_CMD_1, KzCommands.GAIA_V3_MUSIC_CMD_2,
                    KzCommands.GAIA_V3_MUSIC_CMD_4 -> p.payload.isEmpty()
                    KzCommands.GAIA_V3_MUSIC_CMD_3 -> p.payload.size == 1
                    KzCommands.GAIA_V3_MUSIC_CMD_5 -> p.payload.size == 2
                    KzCommands.GAIA_V3_MUSIC_CMD_6 -> {
                        if (p.payload.size < 2 || (p.payload.size - 2) % 2 != 0) return false
                        val start = p.payload[0].toInt() and 0xFF
                        val end = p.payload[1].toInt() and 0xFF
                        start <= end && end - start + 1 == (p.payload.size - 2) / 2
                    }
                    else -> false
                }
                else -> false
            }
        }
        if (p.vendor != KzWire.GAIA_VENDOR) return false
        if (p.word and KzWire.GAIA_ACK != 0) return false
        val cmd = p.word and 0x7FFF
        if (cmd in neverSendV12) return false
        return when (cmd) {
            KzCommands.GAIA_V1V2_CMD_768, KzCommands.GAIA_V1V2_CMD_777, KzCommands.GAIA_V1V2_CMD_787, KzCommands.GAIA_V1V2_CMD_789,
            KzCommands.GAIA_V1V2_CMD_801, KzCommands.GAIA_V1V2_CMD_802, KzCommands.GAIA_V1V2_CMD_803, KzCommands.GAIA_V1V2_CMD_804,
            KzCommands.GAIA_V1V2_CMD_805, KzCommands.GAIA_V1V2_CMD_806, KzCommands.GAIA_V1V2_CMD_819, KzCommands.GAIA_V1V2_CMD_825,
            KzCommands.GAIA_V1V2_CMD_848 -> p.payload.isEmpty()
            KzCommands.GAIA_V1V2_CMD_786, KzCommands.GAIA_V1V2_CMD_800, KzCommands.GAIA_V1V2_CMD_807, KzCommands.GAIA_V1V2_CMD_818 ->
                p.payload.size == 1 && (p.payload[0].toInt() and 0xFF) in 0..1
            KzCommands.GAIA_V1V2_CMD_788 -> p.payload.size == 1 && (p.payload[0].toInt() and 0xFF) in 0..4
            KzCommands.GAIA_V1V2_CMD_824 -> p.payload.size == 1
            else -> false
        }
    }

    override fun bytes(message: ByteArray): ByteArray {
        noteSent(message)
        if (!classic) return message
        val p = KzGaiaPacket.parse(message) ?: return message
        return p.classic(rfcommVersion)
    }

    override fun replyMs(message: ByteArray): Long = pacing.replyMs

    override fun answers(sent: ByteArray, got: Any): Boolean {
        val p = KzGaiaPacket.parse(sent) ?: return false
        val key = when {
            p.isV3 -> "v3:${p.feature}:${p.command}"
            else -> "v12:${p.word and 0x7FFF}"
        }
        return key == got
    }

    override fun unanswered(sent: ByteArray): Boolean {
        val p = KzGaiaPacket.parse(sent) ?: return false
        if (!p.isV3 && (p.word and 0x7FFF) == KzCommands.GAIA_V1V2_CMD_768 && family == null) {
            if (received == 0L) {
                silent = true
                log?.invoke("nothing received on this channel")
            } else {
                log?.invoke("no API version reply")
            }
        }
        return false
    }

    private fun queue(vararg messages: ByteArray) {
        outbox = outbox + messages.toList()
    }

    override fun takeOutbox(): List<ByteArray> = outbox.also { outbox = emptyList() }

    override fun takeReadBacks(): List<ByteArray> = readBacks.also { readBacks = emptyList() }

    override fun feed(bytes: ByteArray): Fed {
        var changed = false
        val got = mutableListOf<Any>()
        noteReceived(bytes)
        val packets = reader.feed(bytes)
        framesRead += packets.size
        for (p in packets) guarded {
            log?.invoke("recv $p")
            if (p.isV3) {
                if (p.isReply || p.isError) {
                    val key = "v3:${p.feature}:${p.command}"
                    got += key
                    replies[key] = p.payload
                    if (p.isError) return@guarded
                    if (onV3Reply(p)) changed = true
                } else if (p.isNotification) {
                    if (onV3Notification(p)) changed = true
                }
                return@guarded
            }
            if (p.vendor != KzWire.GAIA_VENDOR || !p.isV1V2Response) return@guarded
            val cmd = p.baseCommand
            val key = "v12:$cmd"
            got += key
            replies[key] = p.payload
            if (p.payload.isEmpty()) return@guarded
            val status = p.payload[0].toInt() and 0xFF
            if (status != 0) return@guarded
            val data = p.payload.copyOfRange(1, p.payload.size)
            if (onV12Reply(cmd, data)) changed = true
        }
        return Fed(changed, got)
    }

    private fun cleanText(bytes: ByteArray): String {
        val end = bytes.indexOf(0)
        val slice = if (end >= 0) bytes.copyOfRange(0, end) else bytes
        return slice.decodeToString().trim()
    }

    private fun onV12Reply(cmd: Int, data: ByteArray): Boolean {
        when (cmd) {
            KzCommands.GAIA_V1V2_CMD_768 -> {
                if (data.isNotEmpty()) protocolVersion = data[0].toInt() and 0xFF
                val major = data.getOrNull(1)?.toInt()?.and(0xFF) ?: return false
                apiMinor = data.getOrNull(2)?.toInt()?.and(0xFF)
                family = major
                if (classic) protocolVersion?.let { if (it in 1..4) rfcommVersion = it }
                if (major >= 3) {
                    queue(v3(KzWire.GAIA_V3_FEATURE_BASIC, KzCommands.GAIA_V3_BASIC_CMD_1))
                } else {
                    queue(
                        request(KzCommands.GAIA_V1V2_CMD_777),
                        request(KzCommands.GAIA_V1V2_CMD_787),
                        request(KzCommands.GAIA_V1V2_CMD_789),
                        request(KzCommands.GAIA_V1V2_CMD_801),
                        request(KzCommands.GAIA_V1V2_CMD_805),
                        request(KzCommands.GAIA_V1V2_CMD_806),
                        request(KzCommands.GAIA_V1V2_CMD_825),
                        request(KzCommands.GAIA_V1V2_CMD_848),
                        request(KzCommands.GAIA_V1V2_CMD_819),
                    )
                }
                rebuild()
                return true
            }
            KzCommands.GAIA_V1V2_CMD_777 -> {
                val text = cleanText(data)
                if (text.isEmpty()) return false
                firmware = text
                rebuild()
                return true
            }
            KzCommands.GAIA_V1V2_CMD_787 -> {
                if (data.isEmpty()) return false
                gameMode = (data[0].toInt() and 0xFF) != 0
                rebuild()
                return true
            }
            KzCommands.GAIA_V1V2_CMD_789 -> {
                if (data.isEmpty()) return false
                val m = data[0].toInt() and 0xFF
                if (m !in 0..4) return false
                voiceMode = m
                rebuild()
                return true
            }
            KzCommands.GAIA_V1V2_CMD_801 -> {
                if (data.isEmpty()) return false
                promptTone = (data[0].toInt() and 0xFF) != 0
                return true
            }
            KzCommands.GAIA_V1V2_CMD_806 -> {
                if (data.isEmpty()) return false
                multipoint = (data[0].toInt() and 0xFF) != 0
                rebuild()
                return true
            }
            KzCommands.GAIA_V1V2_CMD_825 -> {
                if (data.isEmpty()) return false
                hintVolume = data[0].toInt() and 0xFF
                return true
            }
            KzCommands.GAIA_V1V2_CMD_805 -> {
                if (data.isEmpty()) return false
                musicPlaying = (data[0].toInt() and 0xFF) != 0
                rebuild()
                return true
            }
            KzCommands.GAIA_V1V2_CMD_848 -> {
                if (data.isEmpty()) return false
                playState = (data[0].toInt() and 0xFF) != 0
                rebuild()
                return true
            }
            KzCommands.GAIA_V1V2_CMD_819 -> {
                if (data.isEmpty()) return false
                findActive = (data[0].toInt() and 0xFF) != 0
                return true
            }
        }
        return false
    }

    private fun onV3Reply(p: KzGaiaPacket): Boolean {
        when (p.feature) {
            KzWire.GAIA_V3_FEATURE_BASIC -> when (p.command) {
                KzCommands.GAIA_V3_BASIC_CMD_0 -> {
                    gaiaVersion = p.payload.firstOrNull()?.toInt()?.and(0xFF)
                    return true
                }
                KzCommands.GAIA_V3_BASIC_CMD_1, KzCommands.GAIA_V3_BASIC_CMD_2 -> return onSupportedFeatures(p.payload)
                KzCommands.GAIA_V3_BASIC_CMD_5 -> {
                    val text = cleanText(p.payload)
                    if (text.isEmpty()) return false
                    appVersion = text
                    rebuild()
                    return true
                }
            }
            KzWire.GAIA_V3_FEATURE_MUSIC -> return onMusic(p.command, p.payload)
        }
        return false
    }

    private fun onSupportedFeatures(payload: ByteArray): Boolean {
        if (payload.isEmpty()) return false
        val more = (payload[0].toInt() and 0xFF) == 1
        var at = 1
        while (at + 1 < payload.size) {
            featureVersions[payload[at].toInt() and 0xFF] = payload[at + 1].toInt() and 0xFF
            at += 2
        }
        if (more) {
            queue(v3(KzWire.GAIA_V3_FEATURE_BASIC, KzCommands.GAIA_V3_BASIC_CMD_2))
        } else if (!featuresDone) {
            featuresDone = true
            val basicVersion = featureVersions[KzWire.GAIA_V3_FEATURE_BASIC] ?: 1
            if (basicVersion >= 2) {
                queue(v3(KzWire.GAIA_V3_FEATURE_BASIC, KzCommands.GAIA_V3_BASIC_CMD_13,
                    byteArrayOf(KzWire.GAIA_V3_PROTOCOL_INFO_PARAM.toByte(), 0, 0, 0, KzWire.GAIA_V3_PROTOCOL_VERSION.toByte())))
            }
            if (KzWire.GAIA_V3_FEATURE_MUSIC in featureVersions) {
                queue(
                    v3(KzWire.GAIA_V3_FEATURE_BASIC, KzCommands.GAIA_V3_BASIC_CMD_7, byteArrayOf(KzWire.GAIA_V3_FEATURE_MUSIC.toByte())),
                    v3(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_0),
                    v3(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_1),
                    v3(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_2),
                    v3(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_4),
                )
            }
            queue(v3(KzWire.GAIA_V3_FEATURE_BASIC, KzCommands.GAIA_V3_BASIC_CMD_0), v3(KzWire.GAIA_V3_FEATURE_BASIC, KzCommands.GAIA_V3_BASIC_CMD_5))
        }
        rebuild()
        return true
    }

    private fun maybeFetchEq() {
        if (eqConfigRequested) return
        if (eqPresent != true || eqBandCount <= 0) return
        if (KzWire.GAIA_V3_PRESET_USER !in eqPresetIds) return
        eqConfigRequested = true
        queue(v3(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_5, byteArrayOf(0, (eqBandCount - 1).toByte())))
    }

    private fun onMusic(cmd: Int, payload: ByteArray): Boolean {
        when (cmd) {
            KzCommands.GAIA_V3_MUSIC_CMD_0 -> {
                if (payload.isEmpty()) return false
                eqPresent = (payload[0].toInt() and 0xFF) == KzWire.GAIA_V3_EQ_STATE_PRESENT
                maybeFetchEq()
                return true
            }
            KzCommands.GAIA_V3_MUSIC_CMD_1 -> {
                if (payload.isEmpty()) return false
                val n = payload[0].toInt() and 0xFF
                eqPresetIds = (0 until n).mapNotNull { payload.getOrNull(1 + it)?.toInt()?.and(0xFF) }
                maybeFetchEq()
                return true
            }
            KzCommands.GAIA_V3_MUSIC_CMD_2 -> {
                if (payload.isEmpty()) return false
                eqSelected = payload[0].toInt() and 0xFF
                return true
            }
            KzCommands.GAIA_V3_MUSIC_CMD_4 -> {
                if (payload.isEmpty()) return false
                eqBandCount = payload[0].toInt() and 0xFF
                maybeFetchEq()
                return true
            }
            KzCommands.GAIA_V3_MUSIC_CMD_5 -> {
                if (payload.size < 2) return false
                val start = payload[0].toInt() and 0xFF
                val end = payload[1].toInt() and 0xFF
                if (start > end) return false
                val bands = eqBands.toMutableList()
                while (bands.size < maxOf(eqBandCount, end + 1)) bands += KzGaiaBand(0, 0, 0, 0)
                var at = 2
                var index = start
                while (index <= end && at + 7 <= payload.size) {
                    val freq = u16(payload, at)
                    val q = u16(payload, at + 2)
                    val filter = payload[at + 4].toInt() and 0xFF
                    val gain = s16(payload, at + 5)
                    bands[index] = KzGaiaBand(freq, q, filter, gain)
                    index++
                    at += 7
                }
                eqBands = bands
                return true
            }
        }
        return false
    }

    private fun onV3Notification(p: KzGaiaPacket): Boolean {
        if (p.feature != KzWire.GAIA_V3_FEATURE_MUSIC) return false
        when (p.command) {
            KzCommands.GAIA_V3_MUSIC_NTF_0 -> {
                if (p.payload.isEmpty()) return false
                eqPresent = (p.payload[0].toInt() and 0xFF) == KzWire.GAIA_V3_EQ_STATE_PRESENT
                if (eqPresent == true) maybeFetchEq()
                return true
            }
            KzCommands.GAIA_V3_MUSIC_NTF_1 -> {
                p.payload.firstOrNull()?.let { eqSelected = it.toInt() and 0xFF }
                eqConfigRequested = false
                queue(v3(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_2))
                maybeFetchEq()
                return true
            }
            KzCommands.GAIA_V3_MUSIC_NTF_2 -> {
                if (p.payload.isEmpty()) return false
                val n = p.payload[0].toInt() and 0xFF
                if (n == 0) return false
                val ids = p.payload.drop(1).take(n).map { it.toInt() and 0xFF }
                if (ids.isEmpty()) return false
                val lo = ids.min()
                val hi = ids.max()
                if (eqBandCount <= 0 || hi >= eqBandCount) return false
                queue(v3(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_5, byteArrayOf(lo.toByte(), hi.toByte())))
                return true
            }
        }
        return false
    }

    private fun u16(data: ByteArray, at: Int): Int = ((data[at].toInt() and 0xFF) shl 8) or (data[at + 1].toInt() and 0xFF)

    private fun s16(data: ByteArray, at: Int): Int {
        val v = u16(data, at)
        return if (v >= 0x8000) v - 0x10000 else v
    }

    private fun rebuild() {
        val values = mutableMapOf<Command, Value>()
        val fw = if (family == 3) appVersion else firmware
        fw?.let { values[Command.FIRMWARE_VERSION] = Value.Text(it) }
        if (family != 3) {
            gameMode?.let { values[Command.GAME_MODE] = Value.Switch(it) }
            multipoint?.let { values[Command.MULTIPOINT] = Value.Switch(it) }
            voiceMode?.let { m -> if (m in 0..2) values[Command.ANC_MODE] = Value.Number(m) }
        }
        val noise = if (family == 3) null else if (voiceMode != null) listOf(0, 1, 2) else null
        current = current.copy(
            values = values,
            gaiaFeatures = if (featuresDone) featureVersions.keys else current.gaiaFeatures,
            noiseModeValues = noise,
        )
    }

    private fun tokenForVoice(mode: Int): String = KzTables.VOICE_MODES[mode] ?: "mode_$mode"

    private fun modeForToken(token: String): Int? =
        KzTables.VOICE_MODES.entries.firstOrNull { it.value == token }?.key
            ?: token.removePrefix("mode_").takeIf { token.startsWith("mode_") }?.toIntOrNull()?.takeIf { it in 0..4 }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (family == 3 || family == null) return null
        return when (command) {
            Command.GAME_MODE -> {
                val on = value != 0
                gameMode = on
                rebuild()
                readBacks = listOf(request(KzCommands.GAIA_V1V2_CMD_787))
                listOf(request(KzCommands.GAIA_V1V2_CMD_786, byteArrayOf(if (on) 1 else 0)))
            }
            Command.MULTIPOINT -> {
                val on = value != 0
                multipoint = on
                rebuild()
                readBacks = listOf(request(KzCommands.GAIA_V1V2_CMD_806))
                listOf(request(KzCommands.GAIA_V1V2_CMD_807, byteArrayOf(if (on) 1 else 0)))
            }
            Command.ANC_MODE -> {
                if (value !in 0..2) return null
                voiceMode = value
                rebuild()
                readBacks = listOf(request(KzCommands.GAIA_V1V2_CMD_789))
                listOf(request(KzCommands.GAIA_V1V2_CMD_788, byteArrayOf(value.toByte())))
            }
            else -> null
        }
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        if (family == 3 || family == null) return null
        val key = change.key
        if (change is SettingChange.Choice && key == KEY_NOISE_MODE) {
            val mode = modeForToken(change.option) ?: return null
            voiceMode = mode
            rebuild()
            readBacks = listOf(request(KzCommands.GAIA_V1V2_CMD_789))
            return listOf(request(KzCommands.GAIA_V1V2_CMD_788, byteArrayOf(mode.toByte())))
        }
        if (change is SettingChange.Toggle && key == KEY_PROMPT_TONE) {
            val on = change.on
            promptTone = on
            readBacks = listOf(request(KzCommands.GAIA_V1V2_CMD_801))
            return listOf(request(KzCommands.GAIA_V1V2_CMD_800, byteArrayOf(if (on) 1 else 0)))
        }
        if (change is SettingChange.Level && key == KEY_HINT_VOLUME) {
            val v = change.value.coerceIn(0, KzWire.GAIA_HINT_VOLUME_MAX)
            hintVolume = v
            readBacks = listOf(request(KzCommands.GAIA_V1V2_CMD_825))
            return listOf(request(KzCommands.GAIA_V1V2_CMD_824, byteArrayOf(v.toByte())))
        }
        if (change is SettingChange.Press) {
            when (key) {
                KEY_PREVIOUS, KEY_NEXT, KEY_PLAY_PAUSE -> {
                    val cmd = when (key) {
                        KEY_PREVIOUS -> KzCommands.GAIA_V1V2_CMD_802
                        KEY_NEXT -> KzCommands.GAIA_V1V2_CMD_803
                        else -> KzCommands.GAIA_V1V2_CMD_804
                    }
                    readBacks = listOf(request(KzCommands.GAIA_V1V2_CMD_805), request(KzCommands.GAIA_V1V2_CMD_848))
                    return listOf(request(cmd))
                }
                KEY_FIND -> {
                    findActive = !findActive
                    readBacks = listOf(request(KzCommands.GAIA_V1V2_CMD_819))
                    return listOf(request(KzCommands.GAIA_V1V2_CMD_818, byteArrayOf(if (findActive) 1 else 0)))
                }
            }
        }
        return null
    }

    override val groups: List<SettingGroup>
        get() = buildList {
            if (family == 3) return@buildList
            val noise = buildList<Setting> {
                voiceMode?.let { m ->
                    val token = tokenForVoice(m)
                    val options = KzTables.VOICE_MODES.entries.sortedBy { it.key }.map { it.value }.let { if (token in it) it else it + token }
                    add(Setting.Choice(KEY_NOISE_MODE, token, options))
                }
            }
            if (noise.isNotEmpty()) add(SettingGroup("kz_noise", SettingTab.HOME, noise))
            val device = buildList<Setting> {
                promptTone?.let { add(Setting.Toggle(KEY_PROMPT_TONE, it)) }
                hintVolume?.let { add(Setting.Level(KEY_HINT_VOLUME, it.coerceIn(0, KzWire.GAIA_HINT_VOLUME_MAX), 0, KzWire.GAIA_HINT_VOLUME_MAX)) }
                (playState ?: musicPlaying)?.let { add(Setting.Information(KEY_PLAYBACK_STATE, if (it) "playing" else "paused")) }
                if (family == 1 || family == 2) add(Setting.Action(KEY_FIND, findActive))
            }
            if (device.isNotEmpty()) add(SettingGroup("kz_device", SettingTab.DEVICE, device))
            if (family == 1 || family == 2) {
                add(SettingGroup("kz_playback", SettingTab.CONTROLS, listOf(
                    Setting.Action(KEY_PREVIOUS, false),
                    Setting.Action(KEY_NEXT, false),
                    Setting.Action(KEY_PLAY_PAUSE, false),
                )))
            }
        }

    internal fun eqWrite(gainsDb: List<Double>): List<ByteArray>? {
        val count = eqBandCount
        if (count <= 0 || eqBands.size < count) return null
        val payload = ByteArray(2 + count * 2)
        payload[0] = 0
        payload[1] = (count - 1).toByte()
        val bands = eqBands.toMutableList()
        for (i in 0 until count) {
            val raw = (gainsDb.getOrElse(i) { 0.0 } * KzWire.GAIA_V3_GAIN_SCALE).toInt().coerceIn(-32768, 32767)
            payload[2 + i * 2] = ((raw shr 8) and 0xFF).toByte()
            payload[3 + i * 2] = (raw and 0xFF).toByte()
            bands[i] = bands[i].copy(gainRaw = raw)
        }
        eqBands = bands
        return listOf(
            v3(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_6, payload),
            v3(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_5, byteArrayOf(0, (count - 1).toByte())),
        )
    }

    internal fun eqSelectPreset(id: Int): List<ByteArray>? {
        if (eqPresent != true) return null
        eqSelected = id
        return listOf(
            v3(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_3, byteArrayOf((id and 0xFF).toByte())),
            v3(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_2),
            v3(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_0),
        )
    }

    public companion object {
        public const val KEY_NOISE_MODE: String = "kz_noise_mode"
        public const val KEY_PROMPT_TONE: String = "kz_prompt_tone"
        public const val KEY_HINT_VOLUME: String = "kz_hint_volume"
        public const val KEY_PLAYBACK_STATE: String = "kz_playback_state"
        public const val KEY_FIND: String = "kz_find"
        public const val KEY_PREVIOUS: String = "kz_previous"
        public const val KEY_NEXT: String = "kz_next"
        public const val KEY_PLAY_PAUSE: String = "kz_play_pause"
    }
}

/** The Qualcomm GAIA v3 user equalizer (feature 5): presets the earbuds apply and a custom curve on the bands the earbuds report (7-byte BandInfo). */
public class KzGaiaEq internal constructor(private val session: KzGaiaTalk) : KzEq {
    override val eqBandsHz: List<Int> get() = session.eqBands.map { it.freqHz }

    override val eqRangeDb: Int get() = KzWire.RCSP_HIGH_BASS_LIMIT

    override val eqGainStepDb: Double get() = 0.5

    override val eqPresetNames: List<String> get() = session.eqPresetIds.map { nameOf(it) }

    override val eqPresetGains: Map<String, List<Double>> get() = emptyMap()

    private fun nameOf(id: Int): String = when (id) {
        KzWire.GAIA_V3_PRESET_OFF -> "Off"
        KzWire.GAIA_V3_PRESET_USER -> "Custom"
        else -> "Preset $id"
    }

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        val id = session.eqPresetIds.firstOrNull { nameOf(it) == name } ?: return null
        return session.eqSelectPreset(id)
    }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = eqCustomFramesDb(gains.map { it.toDouble() }, 0)

    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? {
        if (!available) return null
        return session.eqWrite(gains)
    }

    override val eqReport: BandEqReport?
        get() {
            val bands = session.eqBands
            val count = session.eqBandCount
            if (bands.isEmpty() || count <= 0) return null
            val used = bands.take(count)
            val gainsDb = used.map { it.gainRaw / KzWire.GAIA_V3_GAIN_SCALE.toDouble() }
            val gains = gainsDb.map { it.roundToInt() }
            val preset = session.eqSelected?.let { id -> session.eqPresetIds.firstOrNull { it == id }?.let { nameOf(it) } }
            return BandEqReport(preset, gains, gainsDb)
        }

    override val eqConfirmed: Boolean get() = false

    override val eqRestoresOnConnect: Boolean get() = false

    override val eqReportsCustom: Boolean get() = true

    override val eqReportsState: Boolean get() = true

    override val available: Boolean get() = session.eqPresent == true && session.eqBandCount > 0 && session.eqBands.isNotEmpty()
}
