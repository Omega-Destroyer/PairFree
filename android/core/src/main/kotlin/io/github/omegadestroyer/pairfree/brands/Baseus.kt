package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.Wire
import io.github.omegadestroyer.pairfree.protocol.baseus.BaseusMh1Talk
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice

object BaseusSpec : BrandSpec(Brand.BASEUS) {
    override val officialApp = "Baseus"
    override val offersRecording = false
    override val mayHaveNoise = true
    override fun eqNote(device: Paired): EqNote = EqNote.BASEUS

    override fun paired(address: String, name: String, uuids: List<String>): Paired? =
        if (BaseusMh1Talk.matches(name)) Paired(address, name, brand, service = Wire.SPP_UUID, model = BaseusMh1Talk.MODEL.names.first()) else null

    override fun model(device: Paired, state: EarbudState): Model = BaseusMh1Talk.MODEL
    override fun driver(device: Paired, host: DriverHost): BrandDriver = BaseusDriver(host)
    override fun mayHaveEq(device: Paired): Boolean = true
    override fun noiseOffline(device: Paired): List<NoiseChoice> = three()
}

private class BaseusDriver(host: DriverHost) : TalkDriver<ByteArray, BaseusMh1Talk>(host) {
    override val followsEqReports = true

    override fun talk(opened: ControlLink): BaseusMh1Talk = BaseusMh1Talk()

    override fun sendEq(frames: List<ByteArray>) {
        val active = talk ?: return
        if (send(active, frames)) publish(active)
    }

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val active = talk?.takeIf { it.eqAvailable } ?: return null
        val target = BandEqTarget(active)
        return EqSource(active, target.layout, target) { current ->
            active.eqReport?.let { target.reportedAs(it, current) }
        }
    }

    override fun report(info: ReportInfo): String? {
        val active = talk ?: return null
        return buildString {
            reportHead(info)
            appendLine("Brand:           Baseus")
            appendLine("Model:           Bowie MH1")
            appendLine("Firmware:        ${active.state.firmware?.text ?: "unknown"}")
            appendLine("Battery:         ${active.state.batteryLeft ?: "unknown"}")
            appendLine("EQ:              ${active.eqReport ?: "unknown"}")
            for (group in active.groups) for (setting in group.settings) appendLine(setting.toString())
            reportApp(info)
        }
    }
}
