package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.goboult.GoboultTalk
import io.github.omegadestroyer.pairfree.protocol.goboult.GoboultWire
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.io.IOException

/**
 * GOBOULT's earbuds as Goboult Amp drives them (docs/goboult/PROTOCOL.md): Bluetrum and JieLi chips on the standard serial service, told apart by which of two read-only probes they
 * answer. The app's product list is on its maker's server, which answers only with the app's own key, so PairFree matches the brand word and shows what the earbuds answer. Factory
 * reset, clearing the pairing list, the power-off timer and firmware update are never built. Not tried on any device.
 */
object GoboultSpec : BrandSpec(Brand.GOBOULT) {
    override val officialApp = "Goboult Amp"

    /** The words and confirmations of the brand's rows: data/goboult/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.GoboultRows.data

    override val offersRecording: Boolean get() = false

    override fun mayHaveEq(device: Paired): Boolean = true

    override fun paired(address: String, name: String, uuids: List<String>): Paired? =
        if (WORDS.any { word -> name.contains(word, ignoreCase = true) }) Paired(address, name, brand, GoboultWire.SPP_UUID, null) else null

    override fun model(device: Paired, state: EarbudState): Model = Model("GOBOULT", listOf(device.name), "GOBOULT", form = Form.EARBUDS)

    override fun driver(device: Paired, host: DriverHost): BrandDriver = GoboultDriver(host)

    /** The serial service, which the app uses for both chip families; a JieLi product that keeps none is tried on JieLi's GATT service. */
    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val transport = env.transport
        try {
            env.note("GOBOULT serial service ${GoboultWire.SPP_UUID}")
            val link = env.hold(transport.serial(device.address, GoboultWire.SPP_UUID, env.linkLog))
            link.connect()
            return link
        } catch (e: IOException) {
            if (transport.notPermitted(e) || !transport.hasLe) throw e
            env.note("the serial service did not open; trying JieLi's LE service")
            currentCoroutineContext().ensureActive()
            val spec = GattSpec(GattUuids(GoboultWire.JIELI_SERVICE, GoboultWire.JIELI_NOTIFY, GoboultWire.JIELI_WRITE, JIELI_MTU))
            val link = env.hold(transport.gatt(transport.at(device.address), spec, env.linkLog))
            link.connect()
            return link
        }
    }

    private val WORDS = listOf("GOBOULT", "BOULT")
    private const val JIELI_MTU = 512
}

private class GoboultDriver(host: DriverHost) : TalkDriver<ByteArray, GoboultTalk>(host) {
    override fun talk(opened: ControlLink): GoboultTalk = GoboultTalk()

    /** The equalizer, once the earbuds have said what they hold. */
    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val eq = talk?.takeIf { it.eqKnown } ?: return null
        val target = BandEqTarget(eq)
        return EqSource(eq.eqPresetNames to eq.eqBandsHz, target.layout, target) { existing -> eq.eqReport?.let { target.reportedAs(it, existing) } }
    }

    override fun sendEq(frames: List<ByteArray>) {
        val current = talk ?: return
        if (!host.connected) return
        if (send(current, frames, replaces = EQ_WRITE)) publish(current)
    }

    override fun report(info: ReportInfo): String? {
        val current = talk ?: return null
        fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        val stack = current.stack
        return buildString {
            reportHead(info)
            appendLine("Brand:           GOBOULT")
            appendLine("Protocol family: ${stack?.name ?: "neither probe was answered"}")
            appendLine("Firmware:        ${current.state.firmware?.text ?: "unknown"}")
            appendLine(
                "Battery:         ${current.state.battery(Command.BATTERY_LEFT)?.percent ?: "-"}/${current.state.battery(Command.BATTERY_RIGHT)?.percent ?: "-"}/" +
                    "${current.state.battery(Command.BATTERY_CASE)?.percent ?: "-"}",
            )
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            appendLine("Bytes received:  ${current.received}")
            reportTraffic()
            appendLine()
            appendLine("The last answer to each read PairFree made (tag or attribute: bytes as hex):")
            for ((id, bytes) in stack?.answered.orEmpty()) appendLine("  $id: ${hex(bytes)}")
            reportApp(info)
        }
    }
}
