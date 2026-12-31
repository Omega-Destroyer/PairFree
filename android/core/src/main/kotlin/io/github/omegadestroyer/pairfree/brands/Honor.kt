package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.eq.TextStore
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.Wire
import io.github.omegadestroyer.pairfree.protocol.honor.HonorMessage
import io.github.omegadestroyer.pairfree.protocol.honor.HonorModels
import io.github.omegadestroyer.pairfree.protocol.honor.HonorProduct
import io.github.omegadestroyer.pairfree.protocol.honor.HonorTalk
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice

/** HONOR's earbuds and headphones, from HONOR AI Space. Recognised by the names in the app's product lists, else as an unknown product that is only read. */
object HonorSpec : BrandSpec(Brand.HONOR) {
    override val officialApp = "HONOR AI Space"
    override val offersRecording: Boolean get() = false

    override val rows get() = io.github.omegadestroyer.pairfree.rows.HonorRows.data

    override fun paired(address: String, name: String, uuids: List<String>): Paired? =
        (HonorModels.fromName(name) ?: HonorModels.unknown(name))?.let { Paired(address, name, brand, Wire.SPP_UUID, it.id) }

    override fun model(device: Paired, state: EarbudState): Model? = product(device)?.model

    override fun driver(device: Paired, host: DriverHost): BrandDriver = HonorDriver(host, checkNotNull(product(device)), device.address)

    override val mayHaveNoise = true

    override fun noiseOffline(device: Paired): List<NoiseChoice>? =
        product(device)?.noiseModes?.takeIf { it.isNotEmpty() }?.map { NoiseChoice(listOf("off", "anc", "transparency")[it]) }

    override fun mayHaveEq(device: Paired): Boolean = product(device)?.mayHaveEq == true

    private fun product(device: Paired): HonorProduct? = HonorModels.of(device.model) ?: HonorModels.fromName(device.name) ?: HonorModels.unknown(device.name)
}

/** The noise cancelling strength each pair of HONOR earbuds last had: the Earbuds 3 Pro don't report it while noise cancelling is off. */
object HonorStrengths {
    private const val KEY = "honor_strength_"

    /** Set by the app at start; without it no strength is kept. */
    var store: TextStore? = null

    fun get(address: String): Int? = store?.get(KEY + address)?.toIntOrNull()

    fun put(address: String, strength: Int) {
        if (get(address) != strength) store?.put(KEY + address, strength.toString())
    }
}

private class HonorDriver(host: DriverHost, private val product: HonorProduct, private val address: String) : TalkDriver<HonorMessage, HonorTalk>(host) {
    override fun talk(opened: ControlLink): HonorTalk = HonorTalk(product, HonorStrengths.get(address))

    override fun publish(talk: HonorTalk) {
        super.publish(talk)
        talk.strength?.let { HonorStrengths.put(address, it) }
    }

    override val followsEqReports: Boolean get() = true

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val current = talk ?: return null
        if (current.eqPresetNames.isEmpty()) return null
        val target = BandEqTarget(current)
        return EqSource(listOf(current.eqPresetNames), target.layout, target) { existing -> current.eqReport?.let { target.reportedAs(it, existing) } }
    }

    override fun sendEq(frames: List<ByteArray>) {
        val current = talk ?: return
        val messages = frames.mapNotNull(current::eqWrite)
        if (messages.isNotEmpty()) send(current, messages, current.eqReadBack(), EQ_WRITE)
    }

    override fun startFitTest(keepAnc: Boolean) {
        val current = talk ?: return
        val messages = current.beginFitTest() ?: return
        send(current, messages, emptyList())
        host.state.value = current.state
    }

    override fun report(info: ReportInfo): String? {
        val current = talk ?: return null
        return buildString {
            reportHead(info, bluetoothName = false)
            appendLine("Brand:           HONOR AI Space")
            appendLine("Model:           ${product.name}")
            appendLine("Firmware:        ${current.state.firmware?.version ?: "unknown"}")
            reportApp(info)
            appendLine()
            appendLine("The last answer to each of PairFree's reads (service and command, then tag=bytes in hex):")
            current.reportLines.forEach { appendLine("  $it") }
        }
    }
}
