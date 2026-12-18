package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import io.github.omegadestroyer.pairfree.protocol.xiaomi.XiaomiModel
import io.github.omegadestroyer.pairfree.protocol.xiaomi.XiaomiModels
import io.github.omegadestroyer.pairfree.protocol.xiaomi.XiaomiSession
import io.github.omegadestroyer.pairfree.protocol.xiaomi.XiaomiWire
import kotlinx.io.IOException

/**
 * Xiaomi, Redmi and POCO earbuds, as the Xiaomi Earbuds app (com.mi.earphone) controls them over a Jieli RCSP channel (docs/xiaomi/PROTOCOL.md). Recognised by the names
 * of the research package's model list and, as a fallback, by the brand words in `data/identify.json`. Not tried on any device by PairFree itself; the research package
 * carries captures from a Redmi Buds 6 Play and 6 Lite.
 */
object XiaomiSpec : BrandSpec(Brand.XIAOMI) {
    override val officialApp = "Xiaomi Earbuds"

    /** The words and confirmations of the brand's rows: data/xiaomi/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.XiaomiRows.data

    override val offersRecording: Boolean get() = false
    override val mayHaveNoise: Boolean get() = true

    /** Which earbuds have noise control is in the earbuds' answer (the app's own list is on Xiaomi's server). */
    override fun noiseOffline(device: Paired): List<NoiseChoice>? = null

    private fun product(device: Paired): XiaomiModel? = XiaomiModels.fromName(device.model ?: "") ?: XiaomiModels.fromName(device.name)

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = XiaomiModels.fromName(name)
        if (known == null && listOf("Redmi Buds", "Xiaomi Buds", "POCO Buds", "POCO Pods", "Xiaomi OpenWear").none { name.contains(it, ignoreCase = true) }) return null
        return Paired(address, name, brand, null, known?.name)
    }

    override fun model(device: Paired, state: EarbudState): Model? {
        val known = product(device)
        return Model(known?.name ?: device.name, listOf(known?.name ?: device.name), "Xiaomi")
    }

    override fun driver(device: Paired, host: DriverHost): BrandDriver = XiaomiDriver(host, product(device))

    /** The app tries its own service first, then the second one, then the standard serial port (ua/i.java); the channel is whichever of them the earbuds accept. */
    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        var failure: IOException? = null
        for (uuid in listOf(XiaomiWire.RFCOMM_UUID, XiaomiWire.RFCOMM_UUID_OLD, XiaomiWire.SPP_UUID)) {
            env.note("Xiaomi serial channel $uuid")
            val link = env.hold(env.transport.serial(device.address, uuid, env.linkLog))
            try {
                link.connect()
                return link
            } catch (e: IOException) {
                link.close()
                failure = e
            }
        }
        throw failure ?: IOException("no serial channel")
    }
}

private class XiaomiDriver(host: DriverHost, private val product: XiaomiModel?) : TalkDriver<ByteArray, XiaomiSession>(host) {
    override fun talk(opened: ControlLink): XiaomiSession = XiaomiSession(product)

    override fun report(info: ReportInfo): String? {
        val current = talk ?: return null
        return buildString {
            reportHead(info, bluetoothName = false)
            appendLine("Brand:           Xiaomi Earbuds")
            appendLine("Model:           ${product?.name ?: "not matched"}")
            appendLine("Name reported:   ${current.name ?: "unknown"}")
            appendLine("Product id:      ${current.product ?: "unknown"}")
            appendLine("Firmware:        ${current.state.firmware?.version ?: "unknown"}")
            appendLine("Handshake:       ${when (current.authenticated) { true -> "answered correctly"; false -> "answered differently"; null -> "not answered" }}")
            appendLine("Shared values:   ${current.state.values.keys.joinToString()}")
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            reportApp(info)
        }
    }
}
