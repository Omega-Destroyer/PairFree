package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.eq.TextStore
import io.github.omegadestroyer.pairfree.protocol.ReportPrivacy
import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Identify
import io.github.omegadestroyer.pairfree.protocol.Maker
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.Talk
import io.github.omegadestroyer.pairfree.protocol.denon.DenonCatalog
import io.github.omegadestroyer.pairfree.protocol.denon.DenonModel
import io.github.omegadestroyer.pairfree.protocol.denon.DenonRaceSession
import io.github.omegadestroyer.pairfree.protocol.denon.DenonSession
import io.github.omegadestroyer.pairfree.protocol.denon.DenonWire
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import kotlinx.io.IOException

/** Denon Headphones 2.3.4. Only the PerL Pro has been tried on hardware (Windows SPP). */
object DenonSpec : BrandSpec(Brand.DENON) {
    override val officialApp = "Denon Headphones"
    override val rows get() = io.github.omegadestroyer.pairfree.rows.DenonRows.data
    override val offersRecording: Boolean get() = false
    override fun mayHaveEq(device: Paired): Boolean = product(device)?.chip == "NuraPro" || airoha(device)
    override val mayHaveNoise: Boolean get() = true
    override fun noiseOffline(device: Paired): List<NoiseChoice>? = if (airoha(device)) null else emptyList()

    private fun product(device: Paired): DenonModel? = DenonCatalog.fromName(device.model ?: device.name)
    private val reversedSerial = DenonWire.RACE_SPP.replace("-", "").chunked(2).reversed().joinToString("")

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = DenonCatalog.fromName(name)
        if (known == null && Identify.maker(name, emptyList()) != Maker.DENON) return null
        val airoha = known?.chip == "Airoha" || (known == null && uuids.any {
            it.equals(DenonWire.RACE_SPP, true) || it.equals(GattUuids.AIROHA.service, true) ||
                it.replace("-", "").equals(reversedSerial, true)
        })
        val service = if (airoha) DenonWire.RACE_SPP else DenonWire.SPP
        return Paired(address, name, brand, service, known?.name)
    }

    override fun model(device: Paired, state: EarbudState): Model? {
        val model = state.modelName?.let(DenonCatalog::fromName) ?: product(device) ?: return null
        return Model(model.name, model.names, "DENON", form = Form.EARBUDS)
    }

    private fun airoha(device: Paired): Boolean =
        device.service.equals(DenonWire.RACE_SPP, true) || product(device)?.chip == "Airoha"

    override fun driver(device: Paired, host: DriverHost): BrandDriver =
        if (airoha(device)) DenonRaceDriver(host) else PerLDriver(host, device.address)

    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val transport = env.transport
        // The platform links can log the full frame (including each fragment of a name write).
        val log: (String) -> Unit = { line ->
            val kind = line.substringBefore(' ')
            env.linkLog(when (kind) {
                "send", "recv", "read", "reply", "write" -> "$kind (Denon data omitted)"
                else -> line
            })
        }
        if (!airoha(device)) {
            env.note("Denon GAIA over SPP")
            return env.hold(transport.serial(device.address, DenonWire.SPP, log)).apply { connect() }
        }
        if (!transport.hasLe || (!transport.isLeOnly(device.address) && transport.leAudioConnected(device.address) != true)) {
            env.note("Denon RACE over serial")
            val serial = env.hold(transport.serial(device.address, DenonWire.RACE_SPP, log))
            try {
                serial.connect()
                return serial
            } catch (e: IOException) {
                serial.close()
                if (!transport.hasLe) throw e
            }
        }
        env.note("Denon RACE over Airoha GATT")
        val spec = GattSpec(GattUuids.AIROHA, discoverFirst = true, writeByProperty = true)
        val link = transport.gatt(transport.at(device.address), spec, log)
        return env.hold(RaceGattChannel(link)).apply { connect() }
    }
}

private abstract class DenonDriver<M, T : Talk<M>>(host: DriverHost) : TalkDriver<M, T>(host) {
    override fun report(info: ReportInfo): String? {
        val session = talk ?: return null
        val state = session.state
        return buildString {
            reportHead(info, bluetoothName = false)
            appendLine("Brand:           Denon")
            appendLine("Model:           ${state.modelName ?: info.device?.model?.let(DenonCatalog::fromName)?.name ?: "unknown"}")
            appendLine("Transport:       ${if (link is GattChannel) "Bluetooth LE" else "serial"}")
            appendLine("Firmware:        ${state.firmware?.version ?: "unknown"}")
            appendLine("Battery L/R/C:   ${state.batteryLeft ?: "-"}/${state.batteryRight ?: "-"}/${state.batteryCase ?: "-"}")
            appendLine("Settings read:   ${session.groups.flatMap { it.settings }.joinToString { it.key }}")
            if (session is DenonSession) {
                appendLine("GAIA features:   ${session.featureVersions.entries.joinToString { "${it.key.hexText(2)}:${it.value}" }}")
                appendLine("Bytes received:  ${session.received}")
            }
            reportTraffic()
            reportApp(info)
        }
    }
}

/**
 * The PerL device keys the user typed, one per pair of earbuds. PairFree ships none and fetches none: the user finds their own. Kept on this device only
 * and never put in a report, as realme's key is ([WmKeys]).
 */
object DenonKeys {
    private const val NAME = "denon_perl_key_"

    /** Set by the app at start; without it no key is kept. */
    var store: TextStore? = null

    fun get(address: String): String = store?.get(NAME + address).orEmpty().also { if (it.isNotEmpty()) ReportPrivacy.addSecret(it) }

    /** Keeps [key], or forgets it when it is empty. */
    fun put(address: String, key: String) {
        if (key.isNotEmpty()) ReportPrivacy.addSecret(key)
        store?.put(NAME + address, key)
    }
}

private class PerLDriver(host: DriverHost, private val address: String) : DenonDriver<String, DenonSession>(host) {
    override fun talk(opened: ControlLink): DenonSession = DenonSession({ DenonKeys.put(address, it) }, DenonKeys.get(address))
    override val followsEqReports: Boolean get() = true

    override fun ended(talk: DenonSession) {
        talk.end()
        if (host.link === link) publish(talk)
    }

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val eq = talk?.bandEq ?: return null
        val target = BandEqTarget(eq)
        return EqSource(eq, target.layout, target) { current -> eq.eqReport?.let { target.reportedAs(it, current) } }
    }

    override fun sendEq(frames: List<ByteArray>) {
        val session = talk ?: return
        if (!host.connected) return
        val messages = session.eqMessages(frames) ?: return
        // The session merges edits with the switch, including those made during a read-back.
        if (send(session, messages)) publish(session)
    }
}

private class DenonRaceDriver(host: DriverHost) : DenonDriver<RacePacket, DenonRaceSession>(host) {
    override fun talk(opened: ControlLink): DenonRaceSession = DenonRaceSession(gatt = opened is GattChannel)
    override val followsEqReports: Boolean get() = true

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val eq = talk?.bandEq ?: return null
        val target = BandEqTarget(eq)
        return EqSource(eq, target.layout, target) { current -> eq.eqReport?.let { target.reportedAs(it, current) } }
    }

    override fun sendEq(frames: List<ByteArray>) {
        val session = talk ?: return
        if (!host.connected) return
        // The frames only say a curve is staged; the write is the session's own conversation.
        if (send(session, session.takeWrite())) publish(session)
    }
}
