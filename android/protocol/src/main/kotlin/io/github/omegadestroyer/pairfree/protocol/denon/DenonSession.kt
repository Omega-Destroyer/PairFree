package io.github.omegadestroyer.pairfree.protocol.denon

import io.github.omegadestroyer.pairfree.protocol.BandEq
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
import io.github.omegadestroyer.pairfree.protocol.sennheiser.Gaia3Packet
import io.github.omegadestroyer.pairfree.protocol.sennheiser.Gaia3Parser
import io.github.omegadestroyer.pairfree.protocol.u16

/**
 * PerL and PerL Pro. The same SPP stream carries two distinct conventions: Nura's information
 * replies have the high bit and a status, Qualcomm's feature replies have a type and no status.
 * Both add an optional keyed session on this same stream. See docs/denon/PROTOCOL.md.
 */
public class DenonSession internal constructor(
    /** The device key the user typed for these earbuds, or ""; [keepKey] stores or forgets it. */
    private val storedKey: String,
    private val keepKey: (String) -> Unit,
    private val newNonce: () -> ByteArray) : SessionTalk<String>() {
    public constructor(storedKey: String = "", keepKey: (String) -> Unit = {}) : this(storedKey, keepKey, { DenonPerlSession.freshNonce() })

    internal constructor(newNonce: () -> ByteArray) : this("", {}, newNonce)

    private val reader = Gaia3Parser(setOf(DenonWire.NURA, DenonWire.QCC), acceptV1 = true)
    private var product: DenonModel? = null
    private var perl: DenonPerlSession? = null
    private var current = EarbudState()
    private var connection = emptyList<SettingGroup>()
    private val outbox = linkedSetOf<String>()
    private val features = linkedMapOf<Int, Int>()
    private var more = false
    private var components = byteArrayOf()

    public val featureVersions: Map<Int, Int> get() = features.toMap()
    public var received: Long = 0
        private set

    override val state: EarbudState
        get() {
            val mode = perl?.noiseMode ?: return current
            return current.copy(values = current.values + (Command.ANC_MODE to Value.Number(mode)), noiseModeValues = listOf(0, 1, 2))
        }
    override val groups: List<SettingGroup> get() = connection + perl?.groups.orEmpty()
    public val bandEq: BandEq? get() = perl?.eq
    override val eq: Any? get() = bandEq?.let { it to it.eqReport }
    public fun eqMessages(frames: List<ByteArray>): List<String>? = perl?.eqMessages(frames)
    override fun change(change: SettingChange): List<String>? = perl?.change(change)
    override fun set(command: Command, value: Int): List<String>? =
        if (command == Command.ANC_MODE) perl?.setNoise(value) else null
    override fun unanswered(sent: String): Boolean = perl?.unanswered(sent) == true
    public fun end() {
        perl?.clear()
        perl = null
    }

    override val pacing: Pacing = Pacing(replyMs = 10_000L)
    override fun start(): List<String> = listOf(DenonCommands.DEVICE_INFO)
    override fun takeOutbox(): List<String> = outbox.toList().also { outbox.clear() } + perl?.takeOutbox().orEmpty()
    override fun poll(): List<String> = buildList {
        if (connection.isNotEmpty()) add(DenonCommands.EXTENDED_INFO)
        if (components.isNotEmpty()) add(DenonCommands.BATTERY_LEVELS)
    }

    override fun allowed(message: String): Boolean = when (message) {
        DenonCommands.DEVICE_INFO -> true
        DenonCommands.EXTENDED_INFO, DenonCommands.FEATURES -> product != null
        DenonCommands.NEXT_FEATURES -> more
        DenonCommands.BATTERY_COMPONENTS -> DenonWire.FEATURE_BATTERY in features
        DenonCommands.BATTERY_LEVELS -> components.isNotEmpty()
        else -> perl?.allowed(message) == true
    }

    override fun describe(message: String): String = message
    override fun delayBeforeMs(message: String): Long = perl?.delayBeforeMs(message) ?: 0
    override fun answers(sent: String, got: Any): Boolean = got == sent

    override fun bytes(message: String): ByteArray {
        require(allowed(message))
        val packet = perl?.takeIf { it.allowed(message) }?.packet(message)
        if (packet != null) return frame(packet.vendor, packet.word, packet.payload)
        val cmd = denonCommand(message)
        val info = message == DenonCommands.DEVICE_INFO || message == DenonCommands.EXTENDED_INFO
        val vendor = if (info) DenonWire.NURA else DenonWire.QCC
        val word = if (info) cmd.get else (cmd.feature shl 9) or cmd.get
        val body = if (message == DenonCommands.BATTERY_LEVELS) components else byteArrayOf()
        return frame(vendor, word, body)
    }

    private fun frame(vendor: Int, word: Int, body: ByteArray): ByteArray {
        val info = vendor == DenonWire.NURA
        val version = if (info) DenonWire.INFO_VERSION else DenonWire.QCC_VERSION
        // NuraBluetoothPlugin.command.raw uses a two-byte length on the Pro, even for an empty body.
        val extended = !info && product?.chip == "NuraPro"
        val flags = if (extended) DenonWire.EXTENDED_LENGTH else 0
        val header = byteArrayOf(DenonWire.SOF.toByte(), version.toByte(), flags.toByte())
        val length = if (extended) byteArrayOf(0, body.size.toByte()) else byteArrayOf(body.size.toByte())
        return header + length + byteArrayOf((vendor shr 8).toByte(), vendor.toByte(), (word shr 8).toByte(), word.toByte()) + body
    }

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        val before = state
        val rows = groups
        val beforeEq = eq
        val answers = mutableListOf<String>()
        for (packet in reader.feed(bytes)) {
            val answer = when (packet.vendor) {
                DenonWire.NURA -> nura(packet.word, packet.payload)
                DenonWire.QCC -> qualcomm(packet)
                else -> null
            }
            if (answer != null) answers += answer
        }
        return Fed(before != state || rows != groups || beforeEq != eq, answers)
    }

    private fun nura(word: Int, p: ByteArray): String? {
        if (word == denonCommand(DenonCommands.HEADSET_INDICATION).get) {
            if (product != null && p.size == 3 && p[0].toInt() == 0) {
                when (p[1].toInt()) {
                    DenonWire.PEER_STATUS -> outbox += DenonCommands.EXTENDED_INFO
                    DenonWire.MODE_CHANGED, DenonWire.PROFILE_CHANGED -> perl?.profileChanged()
                    else -> perl?.settingChanged(p[1].toInt())
                }
            }
            return null
        }
        val id = when (word) {
            DenonWire.ACK or denonCommand(DenonCommands.DEVICE_INFO).get -> DenonCommands.DEVICE_INFO
            DenonWire.ACK or denonCommand(DenonCommands.EXTENDED_INFO).get -> DenonCommands.EXTENDED_INFO
            else -> return perl?.reply(word, p)
        }
        if (p.isEmpty()) return null
        if (p[0].toInt() != 0) return id
        val basic = id == DenonCommands.DEVICE_INFO
        if (p.size != (if (basic) 9 else 21)) return null
        // The two serials are compared here and never retained, logged or included in reports.
        val serial = p.intAt(1)
        val firmware = p.intAt(5)
        val model = DenonCatalog.fromInfo(serial, firmware) ?: return id
        if (basic) {
            if (product == null) {
                product = model
                val pro = model.chip == "NuraPro"
                perl = DenonPerlSession(pro, pro && firmware >= DenonWire.PRO_EQ_SINCE, newNonce)
                perl?.keep = keepKey
                perl?.restore(storedKey)
                // The shared artwork lookup uses firmware.code when the Bluetooth name includes a pairing number.
                val version = Value.Text("${model.name}_$firmware")
                current = current.copy(modelName = model.name, values = mapOf(Command.FIRMWARE_VERSION to version))
                outbox += DenonCommands.EXTENDED_INFO
                outbox += DenonCommands.FEATURES
            }
        } else if (model == product) {
            val right = serial == p.intAt(9)
            val signal = p.u16(19).toShort().toInt()
            val peer = signal != DenonWire.NO_PEER
            val settings = buildList {
                add(Setting.Information("denon_primary", if (right) "right" else "left"))
                add(Setting.Information("denon_peer", if (peer) "connected" else "disconnected"))
                if (peer) add(Setting.Information("denon_signal", signal.toString()))
            }
            connection = listOf(SettingGroup("denon_connection", SettingTab.DEVICE, settings))
        }
        return id
    }

    private fun ByteArray.intAt(i: Int): Int = (u16(i) shl 16) or u16(i + 2)

    private fun qualcomm(packet: Gaia3Packet): String? {
        if (product == null || packet.type == Gaia3Packet.TYPE_COMMAND) return null
        val cmd = qcc.firstOrNull {
            it.feature == packet.feature && (if (packet.isNotification) it.notification else it.get) == packet.command
        } ?: return null
        if (!allowed(cmd.id)) return null
        if (packet.isError) return cmd.id
        val p = packet.payload
        when (cmd.id) {
            DenonCommands.FEATURES, DenonCommands.NEXT_FEATURES -> {
                if (p.size % 2 != 1 || p[0].toInt() !in 0..1) return null
                val count = features.size
                for (i in 1 until p.size step 2) features[p[i].toInt() and 255] = p[i + 1].toInt() and 255
                more = p[0].toInt() == 1 && features.size > count
                if (more) outbox += DenonCommands.NEXT_FEATURES
                else if (DenonWire.FEATURE_BATTERY in features) outbox += DenonCommands.BATTERY_COMPONENTS
            }
            DenonCommands.BATTERY_COMPONENTS -> {
                components = p.filter { it.toInt() in batteries }.distinct().toByteArray()
                val missing = batteries.filterKeys { it.toByte() !in components }.values
                current = current.copy(values = current.values - missing)
                if (components.isNotEmpty()) outbox += DenonCommands.BATTERY_LEVELS
            }
            DenonCommands.BATTERY_LEVELS -> {
                if (p.isEmpty() || p.size % 2 != 0) return null
                val values = current.values.toMutableMap()
                for (i in p.indices step 2) {
                    if (p[i] !in components) continue
                    val battery = batteries.getValue(p[i].toInt())
                    val percent = p[i + 1].toInt() and 255
                    if (percent <= 100) values[battery] = Value.Number(percent) else values.remove(battery)
                }
                current = current.copy(values = values)
            }
        }
        return cmd.id.takeIf { packet.isReply }
    }

    private companion object {
        val qcc = listOf(DenonCommands.FEATURES, DenonCommands.NEXT_FEATURES, DenonCommands.BATTERY_COMPONENTS, DenonCommands.BATTERY_LEVELS).map(::denonCommand)
        val batteries = mapOf(DenonWire.LEFT to Command.BATTERY_LEFT, DenonWire.RIGHT to Command.BATTERY_RIGHT, DenonWire.CASE to Command.BATTERY_CASE)
    }
}
