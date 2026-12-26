package io.github.omegadestroyer.pairfree.protocol.denon

import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace

/** The SDK's capability vector selects the optional sync byte. Denon uses hybrid transparency. */
internal class DenonNoise {
    private val noise = denonCommand(DenonCommands.RACE_NOISE)
    val features get() = RacePacket.of(denonCommand(DenonCommands.RACE_FEATURES).get, 0, DenonWire.DSP_QUERY_VERSION, 0, 0, 0, 0)
    val read get() = RacePacket.of(noise.get, noise.feature, 0)
    val writeId = checkNotNull(noise.set)
    var modes = emptyList<Int>()
        private set
    val supported get() = modes.isNotEmpty()
    private var sync = false
    private var awaitingOn = false
    private var allowGain = false

    fun capabilities(payload: ByteArray) {
        // The vector starts at frame offset 8, two bytes into the payload.
        modes = when {
            payload.size < 8 || payload[2].toInt() < 1 -> emptyList()
            payload[3].toInt() >= DenonWire.HYBRID_MIN -> listOf(0, 1, 2)
            else -> listOf(0, 1)
        }
        sync = payload.getOrNull(9)?.toInt() == DenonWire.ANC_SYNC
        reset()
    }

    fun decode(filter: Int): Int? = when (filter) {
        0 -> 0
        in DenonWire.ANC_FILTER..DenonWire.ANC_FILTER_LAST -> 1
        in DenonWire.HYBRID_FILTER..DenonWire.HYBRID_FILTER_LAST, in DenonWire.VIVID_FILTER..DenonWire.VIVID_FILTER_LAST -> 2
        else -> null
    }

    private fun packet(vararg fields: Int): RacePacket {
        val values = if (sync) fields + DenonWire.ANC_SYNC else fields
        return RacePacket.of(writeId, 0, *values)
    }

    private fun reset() {
        awaitingOn = false
        allowGain = false
    }

    fun allowed(message: RacePacket): Boolean =
        modes.any { message == write(it).first() } || (allowGain && message == packet(DenonWire.ANC_GAIN, 0, 0))

    fun sending(message: RacePacket) {
        reset()
        awaitingOn = message.payload[1].toInt() == DenonWire.ANC_ON
    }

    fun answered(packet: RacePacket) {
        if (!awaitingOn || packet.type != JblRace.TYPE_RESPONSE || packet.payload.getOrNull(1)?.toInt() != DenonWire.ANC_ON) return
        awaitingOn = false
        allowGain = packet.status == 0
    }

    fun timeout() = reset()

    /** Denon's SDK call has save=false and gain 0 dB. The queued gain is skipped unless the mode succeeded. */
    fun write(mode: Int): List<RacePacket> {
        val on = when (mode) {
            0 -> return listOf(packet(DenonWire.ANC_OFF))
            1 -> packet(DenonWire.ANC_ON, DenonWire.ANC_FILTER, DenonWire.MODE_HYBRID)
            2 -> packet(DenonWire.ANC_ON, DenonWire.HYBRID_FILTER, DenonWire.MODE_PASSTHROUGH)
            else -> return emptyList()
        }
        return listOf(on, packet(DenonWire.ANC_GAIN, 0, 0))
    }
}
