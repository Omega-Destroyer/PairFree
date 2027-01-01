package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.bang_olufsen.BangOlufsenModel
import io.github.omegadestroyer.pairfree.protocol.bang_olufsen.BangOlufsenModels
import io.github.omegadestroyer.pairfree.protocol.bang_olufsen.BangOlufsenProperties
import io.github.omegadestroyer.pairfree.protocol.bang_olufsen.BangOlufsenSession
import io.github.omegadestroyer.pairfree.protocol.bang_olufsen.BangOlufsenWire
import kotlinx.io.IOException

/** Bang & Olufsen, currently the Play/PortableAudio stack and Beoplay EX (DE10). */
object BangOlufsenSpec : BrandSpec(Brand.BANG_OLUFSEN) {
    override val officialApp = "Bang & Olufsen"

    override val rows get() = io.github.omegadestroyer.pairfree.rows.BangOlufsenRows.data

    override val offersRecording: Boolean get() = false
    override val needsScan: Boolean get() = true
    override val mayHaveNoise: Boolean get() = true

    private fun product(device: Paired): BangOlufsenModel? =
        BangOlufsenModels.ALL.firstOrNull { it.name == device.model } ?: BangOlufsenModels.fromName(device.name)

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = BangOlufsenModels.fromName(name)
        if (known == null && !name.contains("Beoplay", ignoreCase = true)) return null
        return Paired(address, name, brand, null, known?.name)
    }

    override fun model(device: Paired, state: EarbudState): Model? =
        product(device)?.let { Model(it.chip, it.names, it.chip) }

    override fun driver(device: Paired, host: DriverHost): BrandDriver = BangOlufsenDriver(host, product(device))

    override fun noiseOffline(device: Paired): List<io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice> =
        if (product(device) != null) three() else emptyList()

    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val transport = env.transport
        if (!transport.hasLe) throw IOException("Bluetooth LE unavailable")
        env.note("LE (GATT) service ${BangOlufsenWire.SERVICE}")
        suspend fun openAt(target: io.github.omegadestroyer.pairfree.brands.LeTarget): ControlLink =
            env.hold(transport.propertyGatt(target, BangOlufsenProperties.aliasesFor(product(device)), env.linkLog)).apply { connect() }

        var failure: IOException? = null
        val remembered = transport.rememberedLe(brand, device.address, device.model)
        if (remembered != null) {
            try {
                return openAt(remembered)
            } catch (e: IOException) {
                transport.forgetLe(brand, device.address, device.model)
                failure = e
            }
        }
        if (transport.mayScan) {
            val found = transport.findNamedLe(NAMES, device.address, env.linkLog)
            if (found != null) {
                try {
                    val link = openAt(found)
                    transport.rememberLe(brand, device.address, device.model, found)
                    return link
                } catch (e: IOException) {
                    failure = e
                }
            }
        }
        try {
            return openAt(transport.at(device.address))
        } catch (e: IOException) {
            failure = e
        }
        throw failure ?: IOException("Beoplay EX not found")
    }

    private val NAMES = listOf("LE-Beoplay EX", "Beoplay EX")
}

private class BangOlufsenDriver(
    host: DriverHost,
    private val product: BangOlufsenModel?,
) : TalkDriver<ByteArray, BangOlufsenSession>(host) {
    override fun talk(opened: ControlLink): BangOlufsenSession = BangOlufsenSession(product)
}
