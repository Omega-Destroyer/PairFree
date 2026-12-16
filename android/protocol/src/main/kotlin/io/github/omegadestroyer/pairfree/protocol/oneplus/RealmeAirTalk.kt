package io.github.omegadestroyer.pairfree.protocol.oneplus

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
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser

/**
 * realme Buds Air and Air Neo, the two Airoha models of realme Link (`headset/ld`, docs/oneplus/PROTOCOL.md, section 15). The app uses Airoha's own SDK: RACE
 * packets (`05 <type> <length> <id> <payload>`) over Airoha's serial service, with the other earbud reached by wrapping a packet in a relay (`0D01`). What it
 * reads and writes: which earbud the phone talks to (an NV key), whether the other one is there (`0D00`), battery (`0CD6`), the three key records of each earbud
 * (`0A0B` read, `0A0A` write: double press `05`, triple press `06`, hold `01`), game mode (`0901` read, `1101` write) and, on the Air Neo, the two sound switches
 * that are one PEQ index (`1611` read, `1511` write). Firmware (the SDK's FOTA commands) is never sent.
 */
public class RealmeAirTalk(private val model: OneplusModel) : SessionTalk<RacePacket>() {
    private val parser = RaceParser()
    private var agentRight: Boolean? = null
    private var partner: Pair<Int, Int>? = null
    private var partnerAsked = false
    private val functions = mutableMapOf<String, MutableMap<Int, String>>()
    private var gameMode: Boolean? = null
    private var peqIndex: Int? = null
    private val readBacks = mutableListOf<RacePacket>()
    private val outbox = mutableListOf<RacePacket>()

    override var state: EarbudState = EarbudState()
        private set

    override val pacing: Pacing = Pacing(replyMs = 1500, gapMs = 150)

    private val agentSide: String? get() = agentRight?.let { if (it) RIGHT else LEFT }

    private val dynamic: Boolean? get() = peqIndex?.let { it == 3 || it == 4 }
    private val volume: Boolean? get() = peqIndex?.let { it == 2 || it == 4 }

    override val groups: List<SettingGroup>
        get() = buildList {
            for (side in listOf(LEFT, RIGHT)) {
                val records = functions[side] ?: continue
                if (EVENTS.keys.any { it !in records }) continue
                val rows = EVENTS.values.map { gesture ->
                    val event = EVENTS.entries.first { it.value == gesture }.key
                    Setting.Choice("touch_${gesture}_$side", FUNCTIONS.entries.firstOrNull { it.value.hex == records[event] }?.value?.key, FUNCTIONS.values.map { it.key })
                }
                add(SettingGroup("touch_$side", SettingTab.CONTROLS, rows))
            }
            if (model.dynamicBass) dynamic?.let { add(SettingGroup("oneplus_bass", SettingTab.SOUND, listOf(Setting.Toggle(DYNAMIC_KEY, it)))) }
            if (model.volumeEnhancer) volume?.let { add(SettingGroup("oneplus_enhancer", SettingTab.SOUND, listOf(Setting.Toggle(ENHANCER_KEY, it)))) }
            if (model.gameMode) gameMode?.let { add(SettingGroup("oneplus_other", SettingTab.DEVICE, listOf(Setting.Toggle("game_mode", it)))) }
        }

    override fun start(): List<RacePacket> = buildList {
        add(AGENT_READ)
        add(DST_READ)
        if (model.gameMode) add(GAME_READ)
        if (model.dynamicBass || model.volumeEnhancer) add(PEQ_READ)
        add(BATTERY_READ)
        add(KEYS_READ)
    }

    override fun poll(): List<RacePacket> = buildList {
        add(BATTERY_READ)
        partner?.let { add(relay(it, BATTERY_READ)) }
    }

    override fun allowed(message: RacePacket): Boolean {
        if (message.type != JblRace.TYPE_COMMAND) return false
        if (message in start() || message in poll()) return true
        if (message.id == RELAY) {
            val dst = partner ?: return false
            val payload = message.payload
            if (payload.size < 8 || payload.u8(0) != dst.first || payload.u8(1) != dst.second) return false
            val inner = RaceParser().feed(payload.copyOfRange(2, payload.size)).singleOrNull() ?: return false
            return inner.id in setOf(KEYS_READ.id, BATTERY_READ.id, KEYS_WRITE) && allowed(inner)
        }
        return when (message.id) {
            KEYS_WRITE -> validKeys(message.payload)
            KEY_COMMAND -> model.gameMode && message.payload.size == 2 && message.payload.u8(0) in setOf(GAME_ON, GAME_OFF) && message.payload.u8(1) == 0
            PEQ_WRITE -> (model.dynamicBass || model.volumeEnhancer) && message.payload.size == 1 && message.payload.u8(0) in 1..4
            else -> false
        }
    }

    private fun validKeys(payload: ByteArray): Boolean {
        if (payload.size != EVENTS.size * RECORD) return false
        return EVENTS.keys.indices.all { i ->
            val at = i * RECORD
            payload.u8(at) == EVENTS.keys.elementAt(i) && FUNCTIONS.values.any { f -> f.bytes.indices.all { payload.u8(at + 1 + it) == f.bytes[it] } }
        }
    }

    override fun bytes(message: RacePacket): ByteArray = message.bytes()

    override fun takeOutbox(): List<RacePacket> = outbox.toList().also { outbox.clear() }

    override fun takeReadBacks(): List<RacePacket> = readBacks.distinct().also { readBacks.clear() }

    override fun answers(sent: RacePacket, got: Any): Boolean {
        val reply = got as? RacePacket ?: return false
        if (reply.id != sent.id) return false
        if (sent.id != RELAY) return true
        // A relayed answer holds the other earbud's whole packet after the two address bytes; it answers the relayed command that has the same id.
        val inner = innerOf(reply) ?: return false
        val wanted = RaceParser().feed(sent.payload.copyOfRange(2, sent.payload.size)).singleOrNull() ?: return false
        return inner.id == wanted.id
    }

    override fun feed(bytes: ByteArray): Fed {
        val frames = parser.feed(bytes).filter { it.type == JblRace.TYPE_RESPONSE || it.type == JblRace.TYPE_INDICATION }
        var changed = false
        for (packet in frames) guarded { changed = receive(packet, relayed = false) || changed }
        return Fed(changed, frames)
    }

    private fun innerOf(packet: RacePacket): RacePacket? {
        if (packet.payload.size < 8) return null
        return RaceParser().feed(packet.payload.copyOfRange(2, packet.payload.size)).firstOrNull()
    }

    private fun receive(packet: RacePacket, relayed: Boolean): Boolean {
        val p = packet.payload
        when (packet.id) {
            RELAY -> return innerOf(packet)?.let { receive(it, relayed = true) } ?: false
            NV_READ -> {
                // data: 00 then 02 when the phone talks to the right earbud (MmiStageCheckAgentChannel)
                val data = packet.data
                if (data.size < 2 || data.u8(0) != 0) return false
                val right = data.u8(1) == 2
                if (agentRight == right) return false
                agentRight = right
                return true
            }
            DST -> {
                var found: Pair<Int, Int>? = null
                var i = 0
                while (i < p.size - 1) {
                    if (p.u8(i) == PARTNER_TYPE) {
                        found = p.u8(i) to p.u8(i + 1)
                        break
                    }
                    i += 2
                }
                if (found == partner) return false
                partner = found
                if (found != null && !partnerAsked) {
                    partnerAsked = true
                    outbox += relay(found, KEYS_READ)
                    outbox += relay(found, BATTERY_READ)
                }
                return true
            }
            BATTERY -> {
                if (p.size < 3) return false
                val level = p.u8(2)
                if (level !in 0..100) return false
                val side = agentSide?.let { if (relayed) other(it) else it } ?: return false
                val command = if (side == LEFT) Command.BATTERY_LEFT else Command.BATTERY_RIGHT
                return put(command, Value.Number(level))
            }
            KEYS_READ.id -> {
                if (p.size < RECORD || p.size % RECORD != 0) return false
                val side = agentSide?.let { if (relayed) other(it) else it } ?: return false
                val records = functions.getOrPut(side) { mutableMapOf() }
                var changed = false
                for (at in p.indices step RECORD) {
                    val event = p.u8(at)
                    if (event !in EVENTS) continue
                    val hex = p.copyOfRange(at + 1, at + RECORD).hex()
                    if (records[event] != hex) {
                        records[event] = hex
                        changed = true
                    }
                }
                return changed
            }
            MMI_GET -> {
                if (packet.module != GAME_MODULE || packet.status != 0) return false
                val on = packet.data.u8(0) == 1
                if (gameMode == on) return false
                gameMode = on
                return true
            }
            PEQ_READ.id -> {
                if (p.size != 1 || p.u8(0) !in 1..4) return false
                if (peqIndex == p.u8(0)) return false
                peqIndex = p.u8(0)
                return true
            }
        }
        return false
    }

    private fun put(command: Command, value: Value): Boolean {
        if (state.values[command] == value) return false
        state = state.copy(values = state.values + (command to value))
        return true
    }

    override fun change(change: SettingChange): List<RacePacket>? {
        when (change) {
            is SettingChange.Choice -> return keyChange(change)
            is SettingChange.Toggle -> when (change.key) {
                "game_mode" -> {
                    if (!model.gameMode || gameMode == null) return null
                    readBacks += GAME_READ
                    return listOf(RacePacket.of(KEY_COMMAND, if (change.on) GAME_ON else GAME_OFF, 0))
                }
                DYNAMIC_KEY, ENHANCER_KEY -> {
                    val dyn = dynamic ?: return null
                    val vol = volume ?: return null
                    val newDyn = if (change.key == DYNAMIC_KEY) change.on else dyn
                    val newVol = if (change.key == ENHANCER_KEY) change.on else vol
                    readBacks += PEQ_READ
                    return listOf(RacePacket.of(PEQ_WRITE, peqIndexFor(newDyn, newVol)))
                }
            }
            else -> {}
        }
        return null
    }

    private fun keyChange(change: SettingChange.Choice): List<RacePacket>? {
        val parts = change.key.removePrefix("touch_").split("_")
        if (parts.size != 2) return null
        val event = EVENTS.entries.firstOrNull { it.value == parts[0] }?.key ?: return null
        val side = parts[1].takeIf { it == LEFT || it == RIGHT } ?: return null
        val function = FUNCTIONS[change.option] ?: return null
        val records = functions[side]?.toMutableMap() ?: return null
        if (EVENTS.keys.any { it !in records }) return null
        records[event] = function.hex
        val payload = EVENTS.keys.flatMap { e -> listOf(e.toByte()) + records.getValue(e).chunked(2).map { it.toInt(16).toByte() } }.toByteArray()
        val write = RacePacket(KEYS_WRITE, payload)
        val viaAgent = side == agentSide ?: return null
        if (viaAgent) {
            readBacks += KEYS_READ
            return listOf(write)
        }
        val dst = partner ?: return null
        readBacks += relay(dst, KEYS_READ)
        return listOf(relay(dst, write))
    }

    override fun describe(message: RacePacket): String = "realme Airoha RACE ${message.id.toString(16).padStart(4, '0')}"

    public companion object {
        public const val DYNAMIC_KEY: String = "op_dynamic_bass"
        public const val ENHANCER_KEY: String = "op_volume_enhancer"

        internal const val LEFT = "left"
        internal const val RIGHT = "right"
        private const val RECORD = 8
        private const val PARTNER_TYPE = 5
        private const val GAME_MODULE = 6
        private const val GAME_ON = 0xA4
        private const val GAME_OFF = 0xA5

        internal const val NV_READ = 0x0A00
        internal const val KEYS_WRITE = 0x0A0A
        internal const val RELAY = 0x0D01
        private const val BATTERY = 0x0CD6
        private const val MMI_GET = 0x0901
        internal const val KEY_COMMAND = 0x1101
        internal const val PEQ_WRITE = 0x1511

        internal val AGENT_READ = RacePacket.of(NV_READ, 0xB5, 0xF2, 0xE8, 0x03)
        private const val DST = 0x0D00
        internal val DST_READ = RacePacket.of(DST)
        internal val BATTERY_READ = RacePacket.of(BATTERY, 0)
        internal val KEYS_READ = RacePacket.of(0x0A0B)
        internal val GAME_READ = RacePacket.mmiGet(GAME_MODULE)
        internal val PEQ_READ = RacePacket.of(0x1611)

        /** The key events the app writes: 05 a double press, 06 a triple press, 01 a hold, in the order the app writes them. */
        internal val EVENTS: Map<Int, String> = linkedMapOf(0x05 to "double", 0x06 to "triple", 0x01 to "hold")

        internal class Function(val key: String, val bytes: List<Int>) {
            val hex: String = bytes.joinToString("") { it.toString(16).padStart(2, '0').uppercase() }
        }

        /** The function strings of `SettingsConverter.d`, by the screens' keys: the seven bytes behind a key event. */
        internal val FUNCTIONS: Map<String, Function> = linkedMapOf(
            "play_pause" to Function("play_pause", listOf(0x00, 0x53, 0x00, 0x08, 0x00, 0x00, 0x00)),
            "next" to Function("next", listOf(0x00, 0x5A, 0x00, 0x08, 0x00, 0x00, 0x00)),
            "previous" to Function("previous", listOf(0x00, 0x5B, 0x00, 0x08, 0x00, 0x00, 0x00)),
            "voice_assistant" to Function("voice_assistant", listOf(0x00, 0x33, 0x00, 0x08, 0x00, 0x00, 0x01)),
            "none" to Function("none", listOf(0x00, 0x00, 0x00, 0xFF, 0xFF, 0xFF, 0xFF)),
        )

        /** The PEQ index realme Link sets for the dynamic bass and volume enhancer switches (`LDHeadSetManager.B`). */
        internal fun peqIndexFor(dynamic: Boolean, volume: Boolean): Int = if (dynamic) (if (volume) 4 else 3) else (if (volume) 2 else 1)

        /** [packet] sent to the other earbud: the relay command with its address, then the whole packet (`RaceCmdRelayPass`). */
        internal fun relay(dst: Pair<Int, Int>, packet: RacePacket): RacePacket =
            RacePacket(RELAY, byteArrayOf(dst.first.toByte(), dst.second.toByte()) + packet.bytes())

        private fun other(side: String): String = if (side == LEFT) RIGHT else LEFT
    }
}

private fun ByteArray.u8(at: Int): Int = getOrNull(at)?.toInt()?.and(255) ?: -1

private fun ByteArray.hex(): String = joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0').uppercase() }
