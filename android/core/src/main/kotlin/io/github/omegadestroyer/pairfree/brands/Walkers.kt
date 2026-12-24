package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.eq.Stored
import io.github.omegadestroyer.pairfree.eq.Stored.objects
import io.github.omegadestroyer.pairfree.eq.Stored.optInt
import io.github.omegadestroyer.pairfree.eq.Stored.optString
import io.github.omegadestroyer.pairfree.eq.TextStore
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.walkers.WalkersAudioWiseTalk
import io.github.omegadestroyer.pairfree.protocol.walkers.WalkersBluetrumTalk
import io.github.omegadestroyer.pairfree.protocol.walkers.WalkersFamily
import io.github.omegadestroyer.pairfree.protocol.walkers.WalkersGaiaTalk
import io.github.omegadestroyer.pairfree.protocol.walkers.WalkersModel
import io.github.omegadestroyer.pairfree.protocol.walkers.WalkersModels
import io.github.omegadestroyer.pairfree.protocol.walkers.WalkersMuffTalk
import io.github.omegadestroyer.pairfree.protocol.walkers.WalkersPreset
import io.github.omegadestroyer.pairfree.protocol.walkers.WalkersPresetStore
import io.github.omegadestroyer.pairfree.protocol.walkers.WalkersTalk
import io.github.omegadestroyer.pairfree.protocol.walkers.WalkersWalkieTalk
import io.github.omegadestroyer.pairfree.protocol.walkers.WalkersWire
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.io.IOException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Walker's earmuffs and earbuds from the Walker's Link app 6.0.4 (docs/walkers/PROTOCOL.md): five protocol families, picked by the product's name. The muffs and
 * walkie-talkie muffs take their controls over Bluetooth LE on a name of their own ("... (BLE)"), the CSR earbuds GAIA over LE, the Disrupter AudioWise's
 * protocol over the serial service and the Suppressor Bluetrum's over LE. A name with the word "Walker's" that the table lacks is tried as GAIA, then as a muff.
 * The vendor's firmware-update commands are never built. Not tried on any device.
 */
object WalkersSpec : BrandSpec(Brand.WALKERS) {
    override val officialApp = "Walker's Link"

    /** The words and confirmations of the brand's rows: data/walkers/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.WalkersRows.data

    override val offersRecording: Boolean get() = false

    /** Only the Disrupter's control channel is the serial one; the others are LE devices found by their own name. */
    override fun needsScan(device: Paired): Boolean = product(device)?.family != WalkersFamily.AUDIOWISE

    override fun mayHaveEq(device: Paired): Boolean = product(device)?.family == WalkersFamily.AUDIOWISE

    internal fun product(device: Paired): WalkersModel? = WalkersModels.ALL.firstOrNull { it.id == device.model } ?: WalkersModels.fromName(device.name)

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = WalkersModels.fromName(name)
        if (known == null && !name.contains("walker", ignoreCase = true)) return null
        val service = if (known?.family == WalkersFamily.AUDIOWISE) WalkersWire.AUDIOWISE_UUID else null
        return Paired(address, name, brand, service, known?.id)
    }

    override fun model(device: Paired, state: EarbudState): Model {
        val p = product(device)
        val form = when (p?.family) {
            null, WalkersFamily.MUFF, WalkersFamily.WALKIE -> Form.HEADPHONES
            else -> Form.EARBUDS
        }
        // The GAIA earbuds answer one battery level for the pair.
        return Model("WALKERS", p?.classicNames ?: listOf(device.name), "WALKERS", form = form, wholeBattery = p?.family == WalkersFamily.GAIA)
    }

    override fun driver(device: Paired, host: DriverHost): BrandDriver = WalkersDriver(host, product(device), device.name)

    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val transport = env.transport
        val product = product(device)
        val walkers = driver as? WalkersDriver
        fun used(family: WalkersFamily, link: ControlLink): ControlLink = link.also { walkers?.opened = family }
        if (product?.family == WalkersFamily.AUDIOWISE) {
            env.note("Walker's AudioWise serial channel ${WalkersWire.AUDIOWISE_UUID}")
            val link = env.hold(transport.serial(device.address, WalkersWire.AUDIOWISE_UUID, env.linkLog))
            link.connect()
            return used(WalkersFamily.AUDIOWISE, link)
        }
        if (!transport.hasLe) throw IOException("Bluetooth LE is unavailable on this system")
        return when (product?.family) {
            WalkersFamily.GAIA -> used(WalkersFamily.GAIA, openOnAddress(env, device, gaiaSpec, (product.leNames + device.name).distinct(), "Walker's GAIA"))
            WalkersFamily.BLUETRUM -> used(WalkersFamily.BLUETRUM, openByName(env, device, bluetrumSpec, product.leNames, "Walker's Bluetrum"))
            WalkersFamily.MUFF, WalkersFamily.WALKIE -> used(product.family, openByName(env, device, muffSpec, product.leNames, "Walker's muff"))
            else -> {
                // A product the table does not hold: GAIA on the classic address, else the muffs' service on a name with their suffix.
                val name = device.name.trim()
                try {
                    env.note("Walker's GAIA over LE on the classic address")
                    val link = env.hold(transport.gatt(transport.at(device.address), gaiaSpec, env.linkLog))
                    link.connect()
                    used(WalkersFamily.GAIA, link)
                } catch (e: IOException) {
                    if (transport.notPermitted(e)) throw e
                    env.note("GAIA did not open; trying the muffs' service")
                    currentCoroutineContext().ensureActive()
                    val family = if (isWalkie(name)) WalkersFamily.WALKIE else WalkersFamily.MUFF
                    used(family, openByName(env, device, muffSpec, listOf("$name(BLE)", "${name}_BLE", name).distinct(), "Walker's muff"))
                }
            }
        }
    }

    private fun isWalkie(name: String): Boolean = name.split(' ').any { it.equals("WT", ignoreCase = true) }

    /** The GAIA earbuds: the app opens GATT on the classic address; where nothing answers there, the device a scan finds by name. */
    private suspend fun openOnAddress(env: OpenEnv, device: Paired, spec: GattSpec, names: List<String>, what: String): ControlLink {
        val transport = env.transport
        try {
            env.note("$what over LE on the classic address")
            val link = env.hold(transport.gatt(transport.at(device.address), spec, env.linkLog))
            link.connect()
            return link
        } catch (e: IOException) {
            if (transport.notPermitted(e)) throw e
            env.log?.invoke("LE on the classic address: ${e.message}")
            env.note("failed; looking for it by name")
        }
        currentCoroutineContext().ensureActive()
        return openByName(env, device, spec, names, what)
    }

    /** The LE side by its own name, as the app scans for it; the address found is kept for the next time. */
    private suspend fun openByName(env: OpenEnv, device: Paired, spec: GattSpec, names: List<String>, what: String): ControlLink {
        val transport = env.transport
        val open: suspend (LeTarget) -> ControlLink = { target ->
            val link = env.hold(transport.gatt(target, spec, env.linkLog))
            link.connect()
            link
        }
        // The paired device is the LE side itself where the phone listed it under that name.
        val paired = device.name.trim()
        val isLeSide = names.any { it.equals(paired, ignoreCase = true) } && product(device)?.classicNames?.none { it.equals(paired, ignoreCase = true) } == true
        if (isLeSide) {
            env.note("$what over LE on the paired address")
            return open(transport.at(device.address))
        }
        val key = product(device)?.id ?: device.name
        transport.rememberedLe(device.brand, device.address, key)?.let { remembered ->
            env.note("$what over LE on the remembered address")
            rememberedOrScan(env, device, key, remembered, { transport.findNamedLe(names, device.address, env.linkLog) }, open)?.let { return it }
            throw NotFound()
        }
        if (!transport.mayScan) throw ScanNotAllowed()
        val found = transport.findNamedLe(names, device.address, env.linkLog) ?: throw NotFound()
        transport.rememberLe(device.brand, device.address, key, found)
        env.note("$what over LE on the address the scan found")
        return open(found)
    }

    // The app writes with the characteristic's own write type on the muffs' service, with a response on GAIA, and without one on the Suppressor's (a recording
    // of the app with real earbuds shows write commands).
    private val muffSpec = GattSpec(GattUuids(WalkersWire.MUFF_SERVICE, WalkersWire.MUFF_NOTIFY, WalkersWire.MUFF_WRITE, WalkersWire.MUFF_MTU), writeByProperty = true)
    private val gaiaSpec = GattSpec(GattUuids(WalkersWire.GAIA_SERVICE, WalkersWire.GAIA_NOTIFY, WalkersWire.GAIA_WRITE, WalkersWire.GAIA_MTU))
    private val bluetrumSpec = GattSpec(GattUuids(WalkersWire.BLUETRUM_SERVICE, WalkersWire.BLUETRUM_NOTIFY, WalkersWire.BLUETRUM_WRITE, WalkersWire.BLUETRUM_MTU), writeNoResponse = true)
}

/**
 * The walkie-talkie muffs' channel presets, kept on the phone or computer as the app keeps them (the muffs store none): one JSON text in the settings store
 * ([store]: the app's private settings file on Android, `PairFree.toml` on the desktop).
 */
object WalkersPresets : WalkersPresetStore {
    private const val KEY = "walkers_channel_presets"

    /** Set by the app at start; without it nothing is kept and no preset row shows. */
    var store: TextStore? = null

    override fun list(): List<WalkersPreset> = try {
        store?.get(KEY)?.let { text ->
            Stored.arrayOf(text).objects().map { WalkersPreset(it.optString("name"), it.optInt("main", 1), it.optInt("sub"), it.optInt("priority")) }
        }.orEmpty().filter { it.name.isNotEmpty() }
    } catch (_: IllegalArgumentException) {
        emptyList()
    }

    override fun save(preset: WalkersPreset) = write(list().filter { it.name != preset.name } + preset)

    override fun remove(name: String) = write(list().filter { it.name != name })

    private fun write(presets: List<WalkersPreset>) {
        val array = JsonArray(
            presets.map {
                JsonObject(mapOf("name" to JsonPrimitive(it.name), "main" to JsonPrimitive(it.main), "sub" to JsonPrimitive(it.sub), "priority" to JsonPrimitive(it.priority)))
            },
        )
        store?.put(KEY, array.toString())
    }
}

/** One Walker's product: the [WalkersTalk] of its family over the channel [WalkersSpec.open] opened. */
private class WalkersDriver(host: DriverHost, private val product: WalkersModel?, private val name: String) : TalkDriver<ByteArray, WalkersTalk>(host) {
    /** The family of the channel now or last open. */
    var opened: WalkersFamily? = null

    override fun talk(opened: ControlLink): WalkersTalk? = when (product?.family ?: this.opened) {
        WalkersFamily.MUFF -> WalkersMuffTalk(product)
        WalkersFamily.WALKIE -> WalkersWalkieTalk(product, WalkersPresets.takeIf { it.store != null })
        WalkersFamily.GAIA -> WalkersGaiaTalk(product)
        WalkersFamily.AUDIOWISE -> WalkersAudioWiseTalk(product)
        WalkersFamily.BLUETRUM -> WalkersBluetrumTalk(product)
        null -> null
    }

    /** The Disrupter's equalizer, once the earbuds have said what they hold. */
    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val eq = (talk as? WalkersAudioWiseTalk)?.takeIf { it.eqReport != null } ?: return null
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
        return buildString {
            reportHead(info)
            appendLine("Brand:           Walker's")
            appendLine("Model:           ${product?.name ?: "not in PairFree's table ($name is matched by the brand word)"}")
            appendLine("Protocol family: ${(product?.family ?: opened)?.name?.lowercase() ?: "unknown"}")
            appendLine("Firmware:        ${current.state.firmware?.text ?: "unknown"}")
            appendLine(
                "Battery:         ${current.state.battery(Command.BATTERY_LEFT)?.percent ?: "-"}/${current.state.battery(Command.BATTERY_RIGHT)?.percent ?: "-"}/" +
                    "${current.state.battery(Command.BATTERY_CASE)?.percent ?: "-"}",
            )
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            appendLine("Bytes received:  ${current.received}")
            reportTraffic()
            appendLine()
            appendLine("The last answer to each read PairFree made (family and command: bytes as hex):")
            for ((id, bytes) in current.answered) appendLine("  $id: ${hex(bytes)}")
            reportApp(info)
        }
    }
}
