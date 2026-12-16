package io.github.omegadestroyer.pairfree.protocol.qcy

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EqBandTune
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.FitTest
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup

/**
 * One connection to QCY earbuds, whichever protocol they speak: QCY's own ([QcySession]) or JieLi's RCSP
 * carrying QCY's items ([QcyJieliSession]). Messages in and out are [io.github.omegadestroyer.pairfree.protocol.GattEnvelope]s.
 */
public interface QcyControl : FitTest {
    public val model: QcyModel?
    public override val state: EarbudState
    public val groups: List<SettingGroup>
    public val firmware: String?

    /** What the device report shows: the last value of each item and characteristic read. */
    public val replies: Map<String, ByteArray>

    /** The service the channel opens. */
    public val service: String

    /** What is sent on opening the channel. */
    public fun start(): List<ByteArray>

    /** The battery read, to send again now and then. */
    public fun batteryRequests(): List<ByteArray>

    /** The reads that confirm the last changes, for the connection to send a little later. */
    public fun takeReadBacks(): List<ByteArray>

    /** What the session wants sent next, such as answers to the earbuds' own commands. */
    public fun takeOutbox(): List<ByteArray> = emptyList()

    /** False for what PairFree never sends. */
    public fun allowed(envelope: ByteArray): Boolean

    /** Applies one message from the earbuds. Returns true when [state] or [groups] changed. */
    public fun receive(envelope: ByteArray): Boolean

    /** The messages for a shared setting from the screens, or null when the earbuds do not have it. */
    public fun set(command: Command, value: Int): List<ByteArray>?

    /** The messages for a change to one of the [groups], or null when the earbuds do not have the setting. */
    public fun change(change: SettingChange): List<ByteArray>?

    /** The EQ as the earbuds last reported it, or null while they have not reported one PairFree can set. */
    public val eq: QcyEq? get() = null

    /** The messages that put a curve of [gains] (whole dB, one per band of [eq]) on the earbuds, or null when PairFree cannot. */
    public fun eqCustom(gains: List<Int>): List<ByteArray>? = null

    /** [eqCustom] with the bands where [tune] puts them: the parametric equalizer only. */
    public fun eqCustom(gains: List<Int>, tune: List<EqBandTune>): List<ByteArray>? = null

    /** The messages that select one of the model's parametric presets (bands of their own), or null when this is not one or PairFree cannot yet. */
    public fun eqPreset(name: String): List<ByteArray>? = null

    /** The messages that start the ear tip fit test, on the models that have it ([QcyModel.fitTest]). */
    public override fun startFitTest(): List<ByteArray>? = null

    public companion object {
        /**
         * The session for [model]'s protocol; for a model PairFree does not know, the one QCY's app picks from the advert's vendor id ([QcyModels.protocolOf]):
         * JieLi's service for the 0x90xx and 0x80xx families, QCY's own for the rest.
         */
        public fun of(model: QcyModel?, advert: QcyAdvert?): QcyControl = when (model?.protocol ?: QcyModels.protocolOf(advert?.vendorId)) {
            QcyProtocol.JIELI -> QcyJieliSession(model, advert, customOnly = false)
            QcyProtocol.JIELI_CUSTOM -> QcyJieliSession(model, advert, customOnly = true)
            else -> QcySession(model, advert)
        }
    }
}
