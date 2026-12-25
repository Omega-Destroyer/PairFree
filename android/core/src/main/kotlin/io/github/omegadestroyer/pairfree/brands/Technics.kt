package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.Wire
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser
import io.github.omegadestroyer.pairfree.protocol.technics.TechnicsModels
import io.github.omegadestroyer.pairfree.protocol.technics.TechnicsProduct
import io.github.omegadestroyer.pairfree.protocol.technics.TechnicsTalk
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.io.IOException

/**
 * Technics (Technics Audio Connect 5.0.1, docs/technics/PROTOCOL.md): Airoha RACE with Panasonic's own commands. Recognised by the catalogue names, and for a
 * later product by the headphone code "EAH-" or the brand word; command 0 then says which product it is. Not tried on any device.
 */
object TechnicsSpec : BrandSpec(Brand.TECHNICS) {
    override val officialApp = "Technics Audio Connect"

    /** The words and confirmations of the brand's rows: data/technics/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.TechnicsRows.data
    override val offersRecording = false
    override val mayHaveNoise = true

    private fun product(device: Paired): TechnicsProduct? = TechnicsModels.fromName(device.model ?: device.name)

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val model = TechnicsModels.fromName(name)
        if (model == null && !TechnicsModels.looksLikeHeadphone(name) && !name.contains("Technics", ignoreCase = true)) return null
        val service = listOf(TechnicsModels.SPP, Wire.SPP_UUID).firstOrNull { id -> uuids.any { it.equals(id, true) } }
        return Paired(address, name, brand, service = service ?: TechnicsModels.SPP, model = model?.name)
    }

    override fun model(device: Paired, state: EarbudState): Model? = product(device)?.model
    override fun mayHaveEq(device: Paired): Boolean = product(device) != null
    override fun noiseOffline(device: Paired): List<NoiseChoice>? = null
    override fun driver(device: Paired, host: DriverHost): BrandDriver = TechnicsDriver(host, product(device))

    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val transport = env.transport
        var serialFailure: IOException? = null
        if (!transport.isLeOnly(device.address) && transport.leAudioConnected(device.address) != true) {
            val serials = listOfNotNull(device.service, TechnicsModels.SPP, Wire.SPP_UUID).distinct()
            for (service in serials) {
                try {
                    return super.open(env, device.copy(service = service), driver)
                } catch (failure: IOException) {
                    if (transport.notPermitted(failure)) throw failure
                    serialFailure = failure
                }
            }
        }
        if (!transport.hasLe) throw serialFailure ?: IOException("Technics control channel unavailable")
        val uuids = GattUuids.AIROHA
        val spec = GattSpec(uuids)
        env.note("Technics RACE over GATT")
        try {
            return env.hold(RaceGattChannel(transport.gatt(transport.at(device.address), spec, env.linkLog))).apply { connect() }
        } catch (failure: IOException) {
            if (!transport.mayScan || transport.notPermitted(failure)) throw failure
            val names = (product(device)?.model?.names.orEmpty() + device.name).flatMap {
                if (it.startsWith("LE-", ignoreCase = true)) listOf(it) else listOf(it, "LE-$it")
            }.distinct()
            val target = transport.findNamedLe(names, device.address, env.linkLog) ?: throw failure
            return env.hold(RaceGattChannel(transport.gatt(target, spec, env.linkLog))).apply { connect() }
        }
    }
}

private class TechnicsDriver(host: DriverHost, private val product: TechnicsProduct?) : TalkDriver<RacePacket, TechnicsTalk>(host) {
    private var findTimer: Job? = null
    override val followsEqReports = true
    override fun talk(opened: ControlLink): TechnicsTalk = TechnicsTalk(product, stopFindingOnConnect = talk?.findMayBeRinging == true)

    override fun startFitTest(keepAnc: Boolean) {
        val active = talk ?: return
        val start = active.startWearingTest() ?: return
        if (send(active, start)) publish(active)
    }

    override fun changeSetting(change: SettingChange) {
        if (change !is SettingChange.Press || change.key != "tech_find") {
            super.changeSetting(change)
            return
        }
        val active = talk ?: return
        if (!host.connected) return
        super.changeSetting(change)
        findTimer?.cancel()
        findTimer = if (!active.finding) null else host.launch {
            delay(60_000)
            if (talk === active) active.stopFinding()?.let { if (send(active, it)) publish(active) }
        }
    }

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val active = talk ?: return null
        if (active.eqPresetNames.isEmpty()) return null
        val target = BandEqTarget(active)
        return EqSource(Triple(active, active.eqPresetNames, active.eqBandsHz), target.layout, target) { current ->
            active.eqReport?.let { target.reportedAs(it, current) }
        }
    }

    override fun sendEq(frames: List<ByteArray>) {
        val active = talk ?: return
        val packets = frames.mapNotNull { RaceParser().feed(it).singleOrNull() }
        if (packets.size == frames.size && packets.isNotEmpty()) send(active, packets, replaces = EQ_WRITE)
    }

    override fun report(info: ReportInfo): String? {
        val active = talk ?: return null
        return buildString {
            reportHead(info)
            appendLine("Brand:           Technics")
            appendLine("Model:           ${active.product?.name ?: product?.name ?: "unknown"}")
            appendLine("Model ID:        ${active.modelId?.toString(16) ?: "unknown"}")
            appendLine("Unit generation: ${active.product?.generation ?: "-"}")
            appendLine("Unlisted model:  ${if (active.product?.name == "Technics") "yes" else "no"}")
            appendLine("Capability bytes: ${active.capabilityBytes.joinToString(" ") { it.toString(16).padStart(2, '0') }}")
            appendLine("Firmware:        ${active.state.firmware?.text ?: "unknown"}")
            appendLine("Settings read:   ${active.groups.flatMap { it.settings }.joinToString { it.key }}")
            reportApp(info)
        }
    }
}
