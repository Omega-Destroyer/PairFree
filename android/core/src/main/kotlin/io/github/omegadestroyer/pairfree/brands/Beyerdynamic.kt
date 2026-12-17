package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.beyerdynamic.BeyerBhpTalk
import io.github.omegadestroyer.pairfree.protocol.beyerdynamic.BeyerLegacyTalk
import io.github.omegadestroyer.pairfree.protocol.beyerdynamic.BeyerModels
import io.github.omegadestroyer.pairfree.protocol.beyerdynamic.BeyerModernTalk
import io.github.omegadestroyer.pairfree.protocol.beyerdynamic.BeyerProduct
import io.github.omegadestroyer.pairfree.protocol.beyerdynamic.BeyerProperties
import io.github.omegadestroyer.pairfree.protocol.beyerdynamic.BeyerRoute
import io.github.omegadestroyer.pairfree.protocol.beyerdynamic.BeyerTalk
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import kotlinx.io.IOException

object BeyerdynamicSpec : BrandSpec(Brand.BEYERDYNAMIC) {
    override val officialApp = "beyerdynamic / MIY"

    /** The words and confirmations of the brand's rows: data/beyerdynamic/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.BeyerdynamicRows.data
    override val rowFormat get() = BeyerRowFormat

    override val offersRecording = false
    override val mayHaveNoise = true
    override fun mayHaveEq(device: Paired): Boolean = true

    private fun product(device: Paired): BeyerProduct? = BeyerModels.fromName(device.model ?: device.name)

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val product = BeyerModels.fromName(name)
        val own = BeyerModels.ownService(uuids)
        val service = product?.service?.takeIf { uuid -> uuids.any { it.equals(uuid, true) } }
            ?: own ?: product?.service ?: return null
        return Paired(address, name, brand, service = service, model = product?.name)
    }

    override fun model(device: Paired, state: EarbudState): Model? =
        state.modelName?.let(BeyerModels::fromName)?.model ?: product(device)?.model

    override fun noiseOffline(device: Paired): List<NoiseChoice>? = null

    override fun driver(device: Paired, host: DriverHost): BrandDriver {
        val model = product(device)
        val route = device.service?.let(BeyerModels::ownRoute) ?: model?.route
        return BeyerDriver(host, model, route)
    }

    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val model = product(device)
        if (model?.route != BeyerRoute.LEGACY || device.service?.let(BeyerModels::ownRoute) != null) return super.open(env, device, driver)
        val transport = env.transport
        val preferLe = (driver as? BeyerDriver)?.legacyDiscoveryFailed == true || transport.isLeOnly(device.address)
        var failure: IOException? = null
        if (!preferLe || !transport.hasLe) {
            try {
                return super.open(env, device, driver)
            } catch (e: IOException) {
                failure = e
                if (!transport.hasLe) throw e
            }
        }
        env.note("MIY compatibility mode over GATT")
        return try {
            env.hold(transport.propertyGatt(transport.at(device.address), BeyerProperties.uuids, env.linkLog)).apply { connect() }
        } catch (e: IOException) {
            if (!transport.mayScan) throw failure ?: e
            val found = transport.findNamedLe(model.model.names, device.address, env.linkLog) ?: throw failure ?: e
            if (found.address == device.address) throw failure ?: e
            env.hold(transport.propertyGatt(found, BeyerProperties.uuids, env.linkLog)).apply { connect() }
        }
    }
}

private class BeyerDriver(
    host: DriverHost,
    private val product: BeyerProduct?,
    private val route: BeyerRoute?,
) : TalkDriver<ByteArray, BeyerTalk>(host) {
    var legacyDiscoveryFailed = false
        private set

    override val followsEqReports = true

    override fun talk(opened: ControlLink): BeyerTalk? = when (route) {
        BeyerRoute.SPP, BeyerRoute.SDK, BeyerRoute.SDK_STANDARD -> BeyerModernTalk(route)
        BeyerRoute.BHP -> BeyerBhpTalk(product)
        BeyerRoute.LEGACY -> product?.let {
            val propertyLink = opened as? PropertyGattChannel
            BeyerLegacyTalk(it, propertyLink?.readable, propertyLink?.writable.orEmpty()) {
                legacyDiscoveryFailed = true
                opened.close()
            }
        }
        null -> null
    }

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val session = talk ?: return null
        if (session.eqBandsHz.isEmpty() && session.eqPresetNames.isEmpty()) return null
        val target = BandEqTarget(session)
        val key = Triple(session, session.eqBandsHz, session.eqPresetGains)
        return EqSource(key, target.layout, target) { current -> session.eqReport?.let { target.reportedAs(it, current) } }
    }

    override fun sendEq(frames: List<ByteArray>) {
        val active = talk ?: return
        if (frames.isNotEmpty()) send(active, frames, replaces = EQ_WRITE)
    }

    override fun report(info: ReportInfo): String? {
        val active = talk ?: return null
        return buildString {
            reportHead(info)
            appendLine("Brand:           beyerdynamic")
            appendLine("Model:           ${active.product?.name ?: product?.name ?: "unknown"}")
            appendLine("Route:           ${route?.name ?: "unknown"}")
            appendLine("Firmware:        ${active.state.firmware?.text ?: "unknown"}")
            when (active) {
                is BeyerModernTalk -> {
                    appendLine("Wire model:      ${active.wireModel ?: "unknown"}")
                    appendLine("Feature version: ${active.featureVersion ?: "unknown"}")
                }
                is BeyerBhpTalk -> appendLine("GAIA version:    ${active.gaiaVersion ?: "unknown"}")
            }
            reportApp(info)
            appendLine()
            appendLine("Reported values: ${active.state.values.keys.joinToString()}")
            appendLine("Settings keys:   ${active.groups.flatMap { g -> g.settings.map { it.key } }.joinToString()}")
            appendLine("EQ bands:        ${active.eqBandsHz.joinToString()}")
        }
    }
}
