package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.lenovo.LenovoAuroraTalk
import io.github.omegadestroyer.pairfree.protocol.lenovo.LenovoBenioTalk
import io.github.omegadestroyer.pairfree.protocol.lenovo.LenovoModel
import io.github.omegadestroyer.pairfree.protocol.lenovo.LenovoModels
import io.github.omegadestroyer.pairfree.protocol.lenovo.LenovoWire
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Lenovo's two unrelated earbud protocols (docs/lenovo/PROTOCOL.md). "Smart Wearable" drives one product, the Lenovo PS-1551B ("Aurora"), with ASCII
 * commands over classic serial on a placeholder-style UUID. "Smart Wearable+" is the wider app: Lenovo G40, LEGION GH500, S40, S20 and QD700 by their exact
 * Bluetooth name, plus the ODM's (Benio/Bird) server-listed names (O40, T08, T21, T24, CS-A100W, A60, GUDE X20S, COUPANG B20S, AL-SoundPro, BENIO O50, not
 * all of them Lenovo-badged) over a binary "BN" protocol on BLE, JieLi's AE00 service (also used by KZ and GOBOULT, so PairFree matches by name, never by
 * the service alone). A third app, Smart Connect, has no earbud protocol of its own: it only shows Motorola's Moto Buds, already in `brands/Motorola.kt`.
 * thinkplus models (the GM2 Pro and XT62 requests) are in none of Lenovo's three apps; PairFree does not guess which maker's app covers them. Never sent:
 * the PS-1551B's factory reset (`FACIN`); Smart Wearable+'s cancel bond (3), close headset (29) and disconnect host (32); all firmware-update traffic on
 * either. Not tried on any device.
 */
object LenovoSpec : BrandSpec(Brand.LENOVO) {
    override val officialApp = "Smart Wearable+ or Smart Wearable"

    /** The words and confirmations of the brand's rows: data/lenovo/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.LenovoRows.data

    override val offersRecording: Boolean get() = false

    override fun mayHaveEq(device: Paired): Boolean = true

    /**
     * Neither app scans to find its earbuds' control channel: Smart Wearable+ opens GATT straight on the classic-bonded address (section 5.2 of the
     * findings), and Smart Wearable's PS-1551B is plain classic SPP. [BrandSpec.needsScan] stays false.
     */
    private fun product(device: Paired): LenovoModel? = LenovoModels.ALL.firstOrNull { it.name == device.model } ?: LenovoModels.fromName(device.name)

    /**
     * A product of either app's tables by its exact Bluetooth name, or, for a name this table does not list, one that holds the word "Lenovo": tried over
     * Smart Wearable+'s BN protocol, the wider of the two apps, and shown by what its earbuds answer (an unmatched name never guesses the Smart Wearable
     * serial protocol, since nothing about an unknown name says which of the two it needs).
     */
    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = LenovoModels.fromName(name)
        if (known != null) {
            val service = if (known.family == "aurora") LenovoWire.AURORA_SPP_UUID else LenovoWire.BENIO_SERVICE_UUID
            return Paired(address, name, brand, service, known.name)
        }
        if (!name.contains("Lenovo", ignoreCase = true)) return null
        return Paired(address, name, brand, LenovoWire.BENIO_SERVICE_UUID, null)
    }

    override fun model(device: Paired, state: EarbudState): Model {
        val p = product(device)
        val kind = p?.kind ?: "earbuds"
        val form = if (kind == "headphone" || kind == "headset") Form.HEADPHONES else Form.EARBUDS
        return if (p != null) Model(code = p.name, names = p.names, family = "Lenovo", form = form)
        else Model(code = device.name, names = listOf(device.name), family = "Lenovo", form = Form.EARBUDS)
    }

    override fun driver(device: Paired, host: DriverHost): BrandDriver {
        val p = product(device)
        return if (p?.family == "aurora") LenovoAuroraDriver(host) else LenovoBenioDriver(host, p)
    }

    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        if (driver is LenovoAuroraDriver) {
            env.note("Lenovo Aurora over serial ${LenovoWire.AURORA_SPP_UUID}")
            val link = env.hold(env.transport.serial(device.address, LenovoWire.AURORA_SPP_UUID, env.linkLog))
            link.connect()
            return link
        }
        if (!env.transport.hasLe) throw kotlinx.io.IOException("Bluetooth LE is unavailable on this system")
        env.note("Lenovo Smart Wearable+ \"BN\" over LE GATT on the classic address (${LenovoWire.BENIO_SERVICE_UUID})")
        val spec = GattSpec(GattUuids(LenovoWire.BENIO_SERVICE_UUID, LenovoWire.BENIO_NOTIFY_UUID, LenovoWire.BENIO_WRITE_UUID, LenovoWire.BENIO_MTU), writeNoResponse = true)
        val gatt = env.hold(LenovoBnGattChannel(env.transport.gatt(env.transport.at(device.address), spec, env.linkLog)))
        gatt.connect()
        return gatt
    }
}

/**
 * The app issues no MTU request on Smart Wearable+'s channel, so it splits any write over the negotiated MTU into MTU-3 (20-byte, by default) raw chunks,
 * one GATT write after another, and the firmware reassembles them the way it reassembles a serial stream (`h0.g`): [LenovoBnFrame.feed] cuts frames by
 * their own length field the same way on the way back. [RacePacket.gattWrites] is the same split by MTU PairFree's Airoha brands use; nothing here is RACE
 * framing, only the chunk sizes.
 */
private class LenovoBnGattChannel(private val link: GattChannel) : GattChannel by link {
    private val writer = Mutex()

    override suspend fun send(frame: ByteArray): Unit = writer.withLock {
        try {
            for (chunk in RacePacket.gattWrites(frame, mtu)) link.send(chunk)
        } catch (failure: Exception) {
            link.close()
            throw failure
        }
    }
}

private class LenovoAuroraDriver(host: DriverHost) : TalkDriver<ByteArray, LenovoAuroraTalk>(host) {
    override fun talk(opened: ControlLink): LenovoAuroraTalk = LenovoAuroraTalk()

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val eq = talk?.bandEq?.takeIf { it.available } ?: return null
        val target = BandEqTarget(eq)
        return EqSource(eq.eqPresetNames to eq.eqBandsHz, target.layout, target) { existing -> eq.eqReport?.let { target.reportedAs(it, existing) } }
    }

    override fun sendEq(frames: List<ByteArray>) {
        val t = talk ?: return
        if (!host.connected) return
        if (send(t, frames, replaces = EQ_WRITE)) publish(t)
    }

    override fun report(info: ReportInfo): String? {
        val t = talk ?: return null
        return buildString {
            reportHead(info)
            appendLine("Brand:           Lenovo (Smart Wearable, Aurora)")
            appendLine("Model:           Lenovo PS-1551B")
            appendLine("Firmware:        ${t.state.firmware?.text ?: "unknown"}")
            appendLine("Settings read:   ${t.groups.flatMap { it.settings }.joinToString { it.key }}")
            reportApp(info)
            appendLine("Serial numbers:  withheld (private)")
            reportTraffic()
            appendLine()
            appendLine("The last answer to each read PairFree made (name=value):")
            for ((name, value) in t.lastAnswers) if (name != "SNGet") appendLine("  $name=$value")
        }
    }
}

private class LenovoBenioDriver(host: DriverHost, private val product: LenovoModel?) : TalkDriver<ByteArray, LenovoBenioTalk>(host) {
    override fun talk(opened: ControlLink): LenovoBenioTalk = LenovoBenioTalk(product)

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val eq = talk?.bandEq?.takeIf { it.available } ?: return null
        val target = BandEqTarget(eq)
        return EqSource(eq.eqPresetNames to eq.eqBandsHz, target.layout, target) { existing -> eq.eqReport?.let { target.reportedAs(it, existing) } }
    }

    override fun sendEq(frames: List<ByteArray>) {
        val t = talk ?: return
        if (!host.connected) return
        if (send(t, frames, replaces = EQ_WRITE)) publish(t)
    }

    override fun report(info: ReportInfo): String? {
        val t = talk ?: return null
        fun hex(bytes: ByteArray) = bytes.joinToString(" ") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        return buildString {
            reportHead(info)
            appendLine("Brand:           Lenovo (Smart Wearable+, \"BN\")")
            appendLine("Model:           ${product?.name ?: "not in PairFree's table (matched by the word \"Lenovo\")"}")
            appendLine("On server list only: ${if (product?.onServer == true) "yes, not confirmed to answer BN frames" else "no"}")
            appendLine("Firmware:        ${t.state.firmware?.text ?: "unknown"}")
            appendLine("Settings read:   ${t.groups.flatMap { it.settings }.joinToString { it.key }}")
            reportApp(info)
            appendLine("Bytes received:  ${t.receivedBytes}")
            reportTraffic()
            appendLine()
            appendLine("The last answer to each command PairFree asked (cmd: bytes as hex):")
            for ((cmd, bytes) in t.lastAnswers) appendLine("  $cmd: ${hex(bytes)}")
        }
    }
}
