package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import kotlin.time.Clock
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.eq.TextStore
import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.Talk
import io.github.omegadestroyer.pairfree.protocol.Wire
import io.github.omegadestroyer.pairfree.protocol.baseus.BaseusMh1Talk
import io.github.omegadestroyer.pairfree.protocol.baseus.BaseusGatt
import io.github.omegadestroyer.pairfree.protocol.baseus.BaseusModels
import io.github.omegadestroyer.pairfree.protocol.baseus.BaseusProduct
import io.github.omegadestroyer.pairfree.protocol.baseus.BaseusSleepTalk
import io.github.omegadestroyer.pairfree.protocol.baseus.BaseusTalk
import io.github.omegadestroyer.pairfree.protocol.baseus.BaseusTransport
import io.github.omegadestroyer.pairfree.protocol.baseus.Bc1Store
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import kotlinx.io.IOException
import kotlin.time.Instant

object BaseusSpec : BrandSpec(Brand.BASEUS) {
    var store: TextStore? = null
    override val officialApp = "Baseus"

    override val rows get() = io.github.omegadestroyer.pairfree.rows.BaseusRows.data

    override val rowFormat get() = BaseusRowFormat
    override val offersRecording = false
    override val mayHaveNoise = true

    private fun product(device: Paired): BaseusProduct? = BaseusModels.fromName(device.model ?: device.name)
    override fun needsScan(device: Paired): Boolean = product(device)?.transport == BaseusTransport.GATT

    override fun eqNote(device: Paired): EqNote = if (BaseusMh1Talk.matches(device.name)) EqNote.BASEUS else super.eqNote(device)

    override fun paired(address: String, name: String, uuids: List<String>): Paired? =
        BaseusModels.fromName(name)?.takeIf { it.supported }?.let { product ->
            val service = if (product.transport == BaseusTransport.GATT) product.gatt?.service else Wire.SPP_UUID
            Paired(address, name, brand, service = service, model = product.name)
        }

    override fun model(device: Paired, state: EarbudState): Model? =
        if (BaseusMh1Talk.matches(device.name)) BaseusMh1Talk.MODEL else product(device)?.model

    override fun driver(device: Paired, host: DriverHost): BrandDriver = BaseusDriver(host, product(device), device.address)
    override fun mayHaveEq(device: Paired): Boolean = product(device)?.hasEq == true
    override fun noiseOffline(device: Paired): List<NoiseChoice>? =
        if (BaseusMh1Talk.matches(device.name)) three() else if (product(device)?.hasNoise == true) null else emptyList()

    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val product = product(device) ?: throw IOException("unknown Baseus model")
        if (product.transport != BaseusTransport.GATT) return super.open(env, device, driver)
        val transport = env.transport
        val registered = product.gatt
        val known = BaseusModels.all.mapNotNull { it.gatt?.takeUnless { uuids -> uuids.discover } }.distinct()
        val candidates = when {
            registered == null -> known
            !registered.discover -> listOf(registered)
            // The app's own rule for its discovery list first, then the layouts it names for other models.
            else -> listOf(BaseusGatt(GattUuids.FIRST_SERVICE, GattUuids.FIRST_SERVICE, GattUuids.FIRST_SERVICE, false)) + known
        }
        var failure: IOException? = null
        suspend fun openGatt(target: LeTarget): ControlLink? {
            for (uuids in candidates) {
                val spec = GattSpec(GattUuids(uuids.service, uuids.notify, uuids.write, 251))
                try {
                    env.note("Baseus GATT service ${uuids.service}")
                    return env.hold(transport.gatt(target, spec, env.linkLog)).apply { connect() }
                } catch (e: IOException) {
                    env.note("Baseus GATT service unavailable: ${e.message}")
                    failure = e
                }
            }
            return null
        }
        openGatt(transport.at(device.address))?.let { return it }
        val modelKey = product.name
        val leNames = product.model.names.flatMap { listOf(it, "Baseus $it", it.removePrefix("Baseus ").trim()) }.distinct()
        val open: suspend (LeTarget) -> ControlLink = { target ->
            openGatt(target) ?: throw failure ?: IOException("No Baseus control service was found for ${product.name}")
        }
        transport.rememberedLe(device.brand, device.address, modelKey)?.let { remembered ->
            env.note("Baseus GATT on the remembered address")
            rememberedOrScan(env, device, modelKey, remembered, { transport.findNamedLe(leNames, device.address, env.linkLog) }, open)?.let { return it }
            throw failure ?: IOException("No Baseus control service was found for ${product.name}")
        }
        if (transport.mayScan) {
            val found = transport.findNamedLe(leNames, device.address, env.linkLog)
            if (found != null) {
                openGatt(found)?.let {
                    transport.rememberLe(device.brand, device.address, modelKey, found)
                    return it
                }
            }
        }
        throw failure ?: IOException("No Baseus control service was found for ${product.name}")
    }
}

private class Bc1Samples(private val store: TextStore, address: String) : Bc1Store {
    private val prefix = "bc1_" + address.filter(Char::isLetterOrDigit)
    private fun key(firmware: String, sample: String) = "${prefix}_${firmware.replace('.', '_')}_$sample"
    override fun load(firmware: String, sample: String): String? = store.get(key(firmware, sample))
    override fun save(firmware: String, sample: String, value: String) = store.put(key(firmware, sample), value)
}

private class BaseusDriver(host: DriverHost, private val product: BaseusProduct?, private val address: String) : TalkDriver<ByteArray, Talk<ByteArray>>(host) {
    override val followsEqReports = true

    override fun talk(opened: ControlLink): Talk<ByteArray>? = product?.let {
        when {
            BaseusMh1Talk.matches(it.name) -> BaseusMh1Talk()
            it.sleepSpeaker -> BaseusSleepTalk(localClock = {
                host.localTime()?.let { local ->
                    val date = listOf(local.year, local.month, local.day).joinToString("-") { it.toString().padStart(2, '0') }
                    val time = listOf(local.hour, local.minute, local.second).joinToString(":") { it.toString().padStart(2, '0') }
                    Instant.parse("${date}T${time}Z").epochSeconds
                }
            })
            else -> BaseusTalk(it, if (opened is GattChannel) opened.mtu - 3 else Int.MAX_VALUE,
                if (it.name == "Baseus Bass BC1") BaseusSpec.store?.let { store -> Bc1Samples(store, address) } else null,
            ) { Clock.System.now().epochSeconds }
        }
    }

    override fun changeSetting(change: SettingChange) {
        if (product?.name != "Baseus Bass BC1" || change.key !in setOf("sh_low_latency", "baseus_bc1_spatial", "bass_boost")) {
            return super.changeSetting(change)
        }
        val active = talk ?: return
        val frames = active.change(change) ?: return
        // Replace only queued writes. Once a write leaves, the session waits for its own readback.
        send(active, frames, replaces = change.key)
    }

    override fun sendEq(frames: List<ByteArray>) {
        val active = talk?.takeIf { it is BandEq } ?: return
        if (send(active, frames)) publish(active)
    }

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val currentTalk = talk
        val eq = when (currentTalk) {
            is BaseusMh1Talk -> currentTalk.takeIf { it.eqAvailable }
            is BaseusTalk -> currentTalk.takeIf { it.eqAvailable }
            is BaseusSleepTalk -> currentTalk.takeIf { it.eqAvailable }
            else -> null
        } ?: return null
        val target = BandEqTarget(eq)
        return EqSource(eq to eq.eqPresetNames, target.layout, target) { current ->
            eq.eqReport?.let { target.reportedAs(it, current) }
        }
    }

    override fun report(info: ReportInfo): String? {
        val active = talk ?: return null
        return buildString {
            reportHead(info)
            appendLine("Brand:           Baseus")
            appendLine("Model:           ${product?.name ?: "unknown"}")
            appendLine("Transport:       ${product?.transport ?: "unknown"}")
            appendLine("Firmware:        ${active.state.firmware?.text ?: "unknown"}")
            appendLine("Battery:         ${active.state.batteryLeft ?: "unknown"}")
            appendLine("EQ:              ${active.eq ?: "unknown"}")
            (active as? BaseusTalk)?.bc1Report?.let { appendLine(it) }
            for (group in active.groups.filterNot { it.key in setOf("baseus_alarms", "baseus_alarm_editor", "baseus_peers") }) for (setting in group.settings) appendLine(setting.toString())
            val replies = when (active) {
                is BaseusTalk -> active.replies
                is BaseusMh1Talk -> active.replies
                is BaseusSleepTalk -> active.replies
                else -> emptyMap()
            }
            if (replies.isNotEmpty()) {
                appendLine()
                appendLine("The last answer to each read PairFree made (command: payload as hex); the paired devices' list is left out:")
                reportReplies(replies)
            }
            reportApp(info)
        }
    }
}
