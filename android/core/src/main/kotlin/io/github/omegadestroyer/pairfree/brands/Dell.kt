package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.dell.DellProduct
import io.github.omegadestroyer.pairfree.protocol.dell.DellTalk
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.JblWallClock
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import kotlinx.io.IOException

object DellSpec : BrandSpec(Brand.DELL) {
    override val officialApp = "Dell Audio"

    override val rows get() = io.github.omegadestroyer.pairfree.rows.DellRows.data
    override val offersRecording: Boolean get() = false
    override val mayHaveNoise: Boolean get() = true

    override fun noiseOffline(device: Paired): List<NoiseChoice>? =
        if (product(device)?.hasNoise == true) null else emptyList()

    override fun mayHaveEq(device: Paired): Boolean = product(device) != null

    override fun paired(address: String, name: String, uuids: List<String>): Paired? =
        DellProduct.fromName(name)?.let { Paired(address, name, brand, JblRace.SPP_UUID, it.productId) }

    private fun product(device: Paired): DellProduct? = DellProduct.fromId(device.model) ?: DellProduct.fromName(device.name)

    override fun model(device: Paired, state: EarbudState): Model? = product(device)?.model

    override fun driver(device: Paired, host: DriverHost): BrandDriver = DellDriver(host, checkNotNull(product(device)))

    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val transport = env.transport
        if (!transport.hasLe || !transport.isLeOnly(device.address)) {
            env.note("Dell serial channel ${JblRace.SPP_UUID}")
            val classic = env.hold(transport.serial(device.address, JblRace.SPP_UUID, env.linkLog))
            try {
                classic.connect()
                return classic
            } catch (failure: IOException) {
                classic.close()
                if (!transport.hasLe) throw failure
                env.note("Dell serial channel unavailable, trying Airoha GATT")
            }
        }
        env.note("Dell Airoha GATT channel")
        return env.hold(transport.gatt(transport.at(device.address), GattSpec(GattUuids.AIROHA), env.linkLog)).apply { connect() }
    }
}

private class DellDriver(host: DriverHost, private val product: DellProduct) : TalkDriver<RacePacket, DellTalk>(host) {
    override fun talk(opened: ControlLink): DellTalk =
        DellTalk(product) { host.localTime()?.let { JblWallClock(it.year, it.month, it.day, it.weekday, it.hour, it.minute, it.second) } }

    override val followsEqReports: Boolean get() = true

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val eq = talk?.bandEq ?: return null
        if (eq.eqPresetNames.isEmpty()) return null
        val target = BandEqTarget(eq)
        return EqSource(eq.eqPresetNames, target.layout, target) { existing ->
            eq.eqReport?.let { target.reportedAs(it, existing) }
        }
    }

    override fun sendEq(frames: List<ByteArray>) {
        val current = talk ?: return
        val parser = RaceParser()
        val writes = frames.flatMap(parser::feed).filter(current::isEqWrite)
        if (writes.isNotEmpty()) send(current, writes, current.eqReadBack(writes), EQ_WRITE)
    }

    override fun report(info: ReportInfo): String? {
        val current = talk ?: return null
        return buildString {
            reportHead(info, bluetoothName = false)
            appendLine("Brand:           Dell Audio")
            appendLine("Model:           ${product.bluetoothName}")
            appendLine("Product ID:      ${product.productId}")
            appendLine("Firmware:        ${current.state.firmware?.version ?: "unknown"}")
            appendLine("EQ presets:      ${current.bandEq.eqPresetNames.joinToString()}")
            appendLine("Shared values:   ${current.state.values.keys.joinToString()}")
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            current.noiseReport.forEach { appendLine(it) }
            reportApp(info)
        }
    }
}
