package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.protocol.ConnectionReport
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import io.github.omegadestroyer.pairfree.protocol.yandex.YandexModel
import io.github.omegadestroyer.pairfree.protocol.yandex.YandexModels
import io.github.omegadestroyer.pairfree.protocol.yandex.YandexSession
import io.github.omegadestroyer.pairfree.protocol.yandex.YandexWire
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.io.IOException

/**
 * Yandex's earbuds (Yandex Drops, and the "cherry" and "blueberry" families the Alice AI app names), controlled as the Alice AI app does: one GATT state service,
 * on the classic radio, carrying protobuf messages (docs/yandex/PROTOCOL.md). Recognised by the Bluetooth name of the app's strings and by the state service in the
 * paired device's service list. Not tried on any device.
 */
object YandexSpec : BrandSpec(Brand.YANDEX) {
    override val officialApp = "Alice AI"

    /** The words and confirmations of the brand's rows: data/yandex/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.YandexRows.data

    override val offersRecording: Boolean get() = false
    override val mayHaveNoise: Boolean get() = true

    /** The modes are the earbuds' own list (GetPropsInfo, then GetProp), so nothing is offered before they have said. */
    override fun noiseOffline(device: Paired): List<NoiseChoice>? = null

    private fun product(device: Paired): YandexModel? = YandexModels.fromName(device.model ?: device.name) ?: YandexModels.fromName(device.name)

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = YandexModels.fromName(name)
        if (known == null && uuids.none { it.equals(YandexWire.SERVICE, ignoreCase = true) }) return null
        return Paired(address, name, brand, service = YandexWire.SERVICE, model = known?.name)
    }

    override fun model(device: Paired, state: EarbudState): Model? =
        Model("YANDEX", listOfNotNull(product(device)?.names?.firstOrNull(), device.name).distinct(), "YANDEX", form = Form.EARBUDS)

    override fun driver(device: Paired, host: DriverHost): BrandDriver = YandexDriver(host, product(device))

    /**
     * The Alice AI app connects with `connectGatt` on the classic transport (BR/EDR) and opens the state service there (docs/yandex/PROTOCOL.md section 2), then asks for
     * an MTU of 517 and subscribes. PairFree does the same, and tries Bluetooth LE next where the system has it.
     */
    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val transport = env.transport
        val uuids = GattUuids(YandexWire.SERVICE, YandexWire.NOTIFY, YandexWire.WRITE, YandexWire.MTU)
        val driven = driver as? YandexDriver
        try {
            env.note("Yandex state service over GATT on the classic radio")
            val classic = env.hold(transport.gatt(transport.at(device.address), GattSpec(uuids, writeNoResponse = true, classic = true), env.linkLog))
            classic.connect()
            driven?.route = "GATT over the classic radio"
            return classic
        } catch (failure: IOException) {
            if (transport.notPermitted(failure) || !transport.hasLe) throw failure
            env.note("failed: ${ConnectionReport.describe(failure)}")
        }
        currentCoroutineContext().ensureActive()
        env.note("Yandex state service over Bluetooth LE")
        val link = env.hold(transport.gatt(transport.at(device.address), GattSpec(uuids, writeNoResponse = true), env.linkLog))
        link.connect()
        driven?.route = "GATT over Bluetooth LE"
        return link
    }
}

/** A Yandex product: [YandexSession] over the state service, the Sound tab's equalizer where the earbuds name their bands. */
private class YandexDriver(host: DriverHost, private val product: YandexModel?) : TalkDriver<ByteArray, YandexSession>(host) {
    /** The route of the channel now or last open, for the device report. */
    var route: String? = null

    override fun talk(opened: ControlLink): YandexSession = YandexSession(product, (opened as? GattChannel)?.mtu?.takeIf { it > 23 } ?: YandexWire.MTU)

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val eq = talk?.takeIf { it.eqBandsHz.isNotEmpty() && it.eqReport != null } ?: return null
        val target = BandEqTarget(eq)
        return EqSource(eq.eqBandsHz, target.layout, target) { existing -> eq.eqReport?.let { target.reportedAs(it, existing) } }
    }

    override fun sendEq(frames: List<ByteArray>) {
        val current = talk ?: return
        if (send(current, frames, replaces = EQ_WRITE)) publish(current)
    }

    override fun report(info: ReportInfo): String? {
        val current = talk ?: return null
        return buildString {
            reportHead(info)
            appendLine("Brand:           Yandex")
            appendLine("Model:           ${product?.name ?: "not in PairFree's table"}")
            appendLine("Channel:         ${route ?: "unknown"}")
            appendLine("Firmware:        ${current.state.firmware?.text ?: "unknown"}")
            appendLine("Battery:         ${current.state.number(Command.BATTERY_LEFT) ?: "-"}/${current.state.number(Command.BATTERY_RIGHT) ?: "-"}/${current.state.number(Command.BATTERY_CASE) ?: "-"}")
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            current.reportLines().forEach(::appendLine)
            reportApp(info)
        }
    }
}
