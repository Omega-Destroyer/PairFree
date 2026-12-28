package io.github.omegadestroyer.pairfree.protocol.philips

import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaPeq
import io.github.omegadestroyer.pairfree.protocol.jbl.JblAirohaEq
import io.github.omegadestroyer.pairfree.protocol.jbl.JblEqBand
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceChip
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser

/**
 * The short-lived conversation PairFree runs on Philips' Airoha-chip models' own RACE channel (docs/philips/PROTOCOL.md
 * section 5, `philips-airoha-eq` in data/completeness.json): read the chip's name, then write [gainsDb] to custom index
 * 101 exactly as Philips' own app does (`Airoha156xEQDevice.setEqValue`/`createUiData`: six peaking bands, 100, 400,
 * 1000, 2500, 6300 and 12000 Hz, Q 2.0 fixed, left gain 0, all four sample rates always), using [JblAirohaEq]'s existing
 * write, which already covers the same Airoha NV keys for JBL, Dell and Skullcandy's own models.
 *
 * Philips' own app reaches this channel by disconnecting its main one first (`Airoha156xEQDevice`'s constructor): this
 * talk is run on a second, temporary channel the brand's driver opens and closes around it, never on the brand's main
 * Philips-protocol channel, which the driver lets go and the shared connection's own retry brings back once this one
 * closes ([io.github.omegadestroyer.pairfree.brands.DriverHost.transport]).
 *
 * There is no vendor app's own read of a "wrote OK" confirmation to wait beyond what [JblAirohaEq]'s own steps already
 * wait for: once its plan is done or failed, [closeRequested] ends the channel, same as the channel-swap classes that
 * drive it on JBL's and Dell's own (single) channel.
 */
public class PhilipsAirohaEqTalk(private val earbuds: Boolean, gainsDb: List<Double>) : SessionTalk<RacePacket>() {
    override val pacing: Pacing = Pacing(replyMs = 1_500, gapMs = 50, resends = 1, closeWhenUnanswered = true)
    override val state: EarbudState = EarbudState()
    override val groups: List<SettingGroup> = emptyList()

    private val bands: List<JblEqBand> = BAND_HZ.mapIndexed { i, hz -> JblEqBand(BAND_TYPE, hz.toFloat(), (gainsDb.getOrNull(i) ?: 0.0).toFloat(), DEFAULT_Q) }

    private val parser = RaceParser()
    private var chip: RaceChip? = null
    private var writer: JblAirohaEq? = null
    private val outbox = ArrayDeque<RacePacket>()

    /** True once the write finished, one way or another: [succeeded] says which. */
    public var finished: Boolean = false
        private set
    public var succeeded: Boolean = false
        private set

    override fun start(): List<RacePacket> = listOf(RacePacket.nvRead(JblRace.NV_CHIP_NAME, CHIP_NV_LENGTH))

    override fun bytes(message: RacePacket): ByteArray = message.bytes()

    /** PEQ_SYNC_UI is JblAirohaEq.start()'s "sync... no answer awaited" frame; every other step waits (Dell's own timing for the same ids). */
    override fun replyMs(message: RacePacket): Long = if (message.id == JblRace.PEQ_SYNC_UI) 0 else 3_000

    override fun answers(sent: RacePacket, got: Any): Boolean = got == Unit

    override fun closeRequested(): Boolean = finished

    override fun takeOutbox(): List<RacePacket> = outbox.toList().also { outbox.clear() }

    override fun feed(bytes: ByteArray): Fed {
        val answers = ArrayList<Any>()
        for (p in parser.feed(bytes)) {
            guarded { take(p) }
            answers.add(Unit)
        }
        return Fed(changed = false, answers = answers)
    }

    private fun take(p: RacePacket) {
        val current = writer
        if (current == null) {
            if (chip != null || p.id != JblRace.NV_READ) return
            val text = p.data.decodeToString().trimEnd('\u0000').trim()
            if (text.isEmpty()) {
                finished = true
                return
            }
            val c = RaceChip.of(text)
            chip = c
            // Index 101, the literal Airoha156xEQDevice.setEqValue sets (AirohaEQPayload.setIndex), not JblAirohaEq's
            // own JBL-numbered CUSTOM (103): for every chip but the AB155x this only changes the UI extra data's
            // stored category, since the write itself always goes to custom slot 0 either way.
            val write = JblAirohaEq.of(c, earbuds, null, CUSTOM_INDEX, bands, 0f, AirohaPeq.Library.PEQ, uiFields = JblAirohaEq.UiFields(ratesMask = ALL_RATES_MASK))
            if (write == null) {
                finished = true
            } else {
                writer = write
                outbox.addAll(write.start())
            }
            return
        }
        if (current.done || current.failed) return
        current.receive(p) { outbox.add(it) }
        if (current.done) {
            succeeded = true
            finished = true
        } else if (current.failed) {
            finished = true
        }
    }

    public companion object {
        /** Airoha156xEQDevice's mStringFreqs: the six bands the screen offers, fixed (Philips' own app takes no frequency or Q from the user). */
        public val BAND_HZ: List<Int> = listOf(100, 400, 1000, 2500, 6300, 12000)

        /** Airoha156xEQDevice's createUiData: every band is a peaking filter (AirohaEQPayload.EQIDParam.setBandType(2)). */
        private const val BAND_TYPE = 2

        /** Airoha156xEQDevice's mStringQs ("2" for every band): fixed, never asked from the user. */
        private const val DEFAULT_Q = 2f

        /** Airoha156xEQDevice's setEqValue: AirohaEQPayload.setIndex(101). */
        private const val CUSTOM_INDEX = 101

        /** Airoha156xEQDevice's setAllSampleRates({44100, 48000, 88200, 96000}): all four, on every chip (JblAirohaEq.rates() would otherwise drop to two on anything but the AB158X). */
        private const val ALL_RATES_MASK = (1 shl 1) or (1 shl 2) or (1 shl 5) or (1 shl 6)

        /** Dell's own chip-name read asks for the same length (DellEq.CHIP_READ): the name is a short, padded string. */
        private const val CHIP_NV_LENGTH = 1000
    }
}
