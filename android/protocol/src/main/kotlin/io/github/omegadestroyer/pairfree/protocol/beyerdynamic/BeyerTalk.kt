package io.github.omegadestroyer.pairfree.protocol.beyerdynamic

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.Value

public abstract class BeyerTalk : SessionTalk<ByteArray>(), BandEq {
    public abstract val product: BeyerProduct?
    final override var state: EarbudState = EarbudState()
        protected set
    override val groups: List<SettingGroup> get() = emptyList()
    override val pacing: Pacing = Pacing(replyMs = 600, gapMs = 28)
    final override val eq: Any?
        get() = if (eqReport == null && eqBandsHz.isEmpty() && eqPresetNames.isEmpty()) null
        else listOf(eqReport, eqBandsHz, eqPresetNames, eqPresetGains, eqGainStepDb, eqRangeDb)
    final override val eqRestoresOnConnect: Boolean get() = false
    final override val eqConfirmed: Boolean get() = false
    final override fun bytes(message: ByteArray): ByteArray = message

    protected val outbox: MutableList<ByteArray> = mutableListOf()
    protected val reads: MutableList<ByteArray> = mutableListOf()

    final override fun takeOutbox(): List<ByteArray> = outbox.toList().also { outbox.clear() }
    final override fun takeReadBacks(): List<ByteArray> = reads.toList().also { reads.clear() }
    final override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = eqCustomFramesDb(gains.map(Int::toDouble), 0)
    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? = null

    protected fun setValue(command: Command, value: Value) {
        state = state.copy(values = state.values + (command to value))
    }

    protected fun battery(command: Command, level: Int) {
        if (level in 0..100) setValue(command, Value.Number(level))
    }

    protected fun noise(value: Int, modes: List<Int> = listOf(0, 1, 2)) {
        val shared = ANC_VALUES.getOrNull(value) ?: return
        if (value in modes) state = state.copy(
            values = state.values + (Command.ANC_MODE to Value.Number(shared)),
            noiseModeValues = modes.mapNotNull { ANC_VALUES.getOrNull(it) },
        )
    }

    protected fun wireNoise(value: Int): Int? = ANC_VALUES.indexOf(value).takeIf { it >= 0 }

    private companion object {
        val ANC_VALUES = listOf("off", "transparency", "anc").map { label ->
            Command.ANC_MODE.labels.entries.first { it.value == label }.key
        }
    }
}
