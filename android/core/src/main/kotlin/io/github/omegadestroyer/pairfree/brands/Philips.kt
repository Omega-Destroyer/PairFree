package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSetting
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.eq.EqTarget
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Conversation
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.EqBand
import io.github.omegadestroyer.pairfree.protocol.EqLayout
import io.github.omegadestroyer.pairfree.protocol.EqPreset
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.TalkWire
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.philips.PhilipsAirohaEqTalk
import io.github.omegadestroyer.pairfree.protocol.philips.PhilipsModel
import io.github.omegadestroyer.pairfree.protocol.philips.PhilipsModels
import io.github.omegadestroyer.pairfree.protocol.philips.PhilipsSession
import kotlinx.coroutines.flow.Flow
import kotlinx.io.IOException

/**
 * Philips Headphones (com.tpvison.headphone), written from the app's own code; no vendor research pull request for this one
 * (docs/philips/PROTOCOL.md). Recognised by one of the catalogue's model names, or, as a fallback, by
 * "Philips" in the Bluetooth name, so an unlisted product still gets what its features offer, as classic headphones or earbuds.
 * A handful of catalogue models speak Philips' same frame over Bluetooth LE instead of classic SPP (`transport: "ble"` in
 * data/philips/commands.json): PairFree opens that path too now ([open]), through the brand's own GATT service
 * (`GattUuids.PHILIPS`, `com.tpvison.headphone.tool.Define`). Not tried on any device.
 */
object PhilipsSpec : BrandSpec(Brand.PHILIPS) {
    override val officialApp = "Philips Headphones"

    /** The words and confirmations of the brand's rows: data/philips/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.PhilipsRows.data

    override val offersRecording: Boolean get() = false

    // The BLE-only models speak the same generic equalizer commands as the classic-SPP ones (PhilipsSession, now
    // that open() reaches them too), so this no longer excludes them.
    override fun mayHaveEq(device: Paired): Boolean = true

    private fun product(device: Paired): PhilipsModel? = PhilipsModels.ALL.firstOrNull { it.name == device.model } ?: PhilipsModels.fromName(device.name)

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = PhilipsModels.fromName(name)
        if (known == null && !name.contains("Philips", ignoreCase = true)) return null
        return Paired(address, name, brand, null, known?.name)
    }

    override fun model(device: Paired, state: EarbudState): Model {
        val found = product(device)
        val form = if (found?.kind == "headphones") Form.HEADPHONES else Form.EARBUDS
        return Model(found?.name ?: "Philips", listOf(device.name), "PHILIPS", form = form)
    }

    override fun driver(device: Paired, host: DriverHost): BrandDriver = PhilipsDriver(host, product(device), device.address)

    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        if (product(device)?.transport != "ble") return super.open(env, device, driver)
        env.note("Philips API Command over Bluetooth LE")
        val transport = env.transport
        val spec = GattSpec(GattUuids.PHILIPS)
        val link = transport.gatt(transport.at(device.address), spec, env.linkLog)
        return env.hold(link).apply { connect() }
    }
}

private class PhilipsDriver(host: DriverHost, private val product: PhilipsModel?, private val address: String) : TalkDriver<ByteArray, PhilipsSession>(host) {
    override fun talk(opened: ControlLink): PhilipsSession = PhilipsSession(product)

    /** Every Airoha-chip model (`chip == "Airoha"`) always reaches the chip's PEQ over a classic-SPP RACE channel of
     * its own, whatever the model's main channel is: `Airoha156xEQDevice`'s constructor only closes the main
     * connection first when `BaseApplication.isSupportSpp(deviceName)` is true, and that is
     * `!Utils.isIncludeIn(name, Utils.nameOnlyBleSupport)` — exactly false for the catalogue's `ble_only` models (the
     * six BLE-only Airoha models here among them), read in full in `Utils.java`/`BaseApplication.java`. On those six
     * the vendor's own app leaves its main BLE link open and simply opens the Airoha RACE channel alongside it
     * (`ConnectionUUID(UuidTable.AIROHA_SPP_UUID)`, `ConnectionProtocol.PROTOCOL_SPP` — always classic SPP, never
     * BLE, even for a BLE-only model), the same way a classic phone call and a Wi-Fi link share one phone's two
     * radios: BR/EDR and BLE are different Bluetooth connections to the same dual-mode chip. [eqSource]/[sendEq]
     * and [runAirohaPeq] below follow that exactly (registry items `philips-airoha-eq` and `philips-airoha-eq-ble`,
     * now one build; [closesMainFirst] is the only difference the two transports make). */
    private val airohaPeq: Boolean get() = product.let { it != null && it.chip == "Airoha" }

    /** Only the classic-SPP Airoha models share their one connection between the generic frame and the chip's RACE
     * one, so only they need [DriverHost.link] let go of first, same as `Airoha156xEQDevice`'s own `isSupportSpp`
     * check (see [airohaPeq]'s doc comment); the BLE-only models' main link and the RACE channel are two different
     * connections and neither the app nor PairFree disconnects the first to open the second. */
    private val closesMainFirst: Boolean get() = product?.transport == "classic"

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        if (airohaPeq) return EqSource("airoha-peq", PHILIPS_AIROHA_LAYOUT, PhilipsAirohaEqTarget)
        val eq = talk?.takeIf { it.eqBandsHz.isNotEmpty() } ?: return null
        val target = BandEqTarget(eq)
        return EqSource(eq.eqPresetNames to eq.eqBandsHz, target.layout, target) { existing -> eq.eqReport?.let { target.reportedAs(it, existing) } }
    }

    override fun sendEq(frames: List<ByteArray>) {
        if (airohaPeq) {
            val gains = PhilipsAirohaEqTarget.decodeGains(frames.firstOrNull() ?: return)
            host.launch { runAirohaPeq(gains) }
            return
        }
        val current = talk ?: return
        if (!host.connected) return
        if (send(current, frames, replaces = EQ_WRITE)) publish(current)
    }

    /**
     * Philips' own Airoha-chip equalizer screen reaches the chip's RACE channel on a classic-SPP connection of its
     * own (docs/philips/PROTOCOL.md section 5); this does the same. On the classic-SPP models it first closes
     * [DriverHost.link] (the main channel; [ControlLink.close] is documented safe to call at any time), the same
     * way `Airoha156xEQDevice`'s constructor does, and the shared connection's own retry
     * ([io.github.omegadestroyer.pairfree.bluetooth.EarbudsConnection], unchanged) reopens the main channel once
     * this one closes. On the BLE-only models the main channel is left open throughout, exactly as the vendor's own
     * app leaves it ([closesMainFirst] is false there): nothing here changes how any other brand's channel opens or
     * reconnects, or how a non-Airoha Philips model's does either.
     */
    private suspend fun runAirohaPeq(gains: List<Double>) {
        val transport = host.transport ?: return
        if (!host.connected) return
        if (closesMainFirst) host.link?.close()
        val secondary = transport.serial(address, JblRace.SPP_UUID, host.log ?: {})
        try {
            secondary.connect()
        } catch (e: IOException) {
            secondary.close()
            return
        }
        val wire = object : TalkWire {
            override suspend fun send(frame: ByteArray) = secondary.send(frame)
            override fun reads(): Flow<ByteArray> = secondary.reads()
            override fun close() = secondary.close()
        }
        try {
            Conversation(PhilipsAirohaEqTalk(product?.kind == "earbuds", gains), wire, host.log).run()
        } finally {
            secondary.close()
        }
    }

    override fun report(info: ReportInfo): String? {
        val current = talk ?: return null
        return buildString {
            reportHead(info)
            appendLine("Brand:           Philips (${product?.name ?: "unlisted"})")
            appendLine("Firmware:        ${current.state.firmware?.text ?: "unknown"}")
            appendLine(
                "Battery:         ${current.state.battery(Command.BATTERY_LEFT)?.percent ?: "-"}/${current.state.battery(Command.BATTERY_RIGHT)?.percent ?: "-"}/" +
                    "${current.state.battery(Command.BATTERY_CASE)?.percent ?: "-"}",
            )
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            current.replies.forEach { (command, reply) -> appendLine("Reply ${command.toString(16)}:      $reply") }
            reportTraffic()
            reportApp(info)
        }
    }
}

/** [PhilipsAirohaEqTalk.BAND_HZ], Q 2.0 fixed (Airoha156xEQDevice.mStringQs), no master gain and the generic dB range
 * Philips' own wire gives no number for (PhilipsSession.eqRangeDb's own default, reused here for the same brand). */
private val PHILIPS_AIROHA_LAYOUT = EqLayout(0, 0.0, 12, PhilipsAirohaEqTalk.BAND_HZ.map { EqBand(it, 2.0, 0.0) })

/**
 * The write-only Airoha-chip equalizer: [PhilipsDriver.sendEq] does the real work (a temporary channel of its own), so
 * [frames] only carries the gains across, as eight-byte doubles even PairFree's own code never puts on a wire.
 */
private object PhilipsAirohaEqTarget : EqTarget {
    override val reportsEq = false
    override val hasPreamp = false
    override val hasStock = true
    override val presetCurves = false
    override val restoresOnConnect = false
    override val confirmed = false

    override fun frames(layout: EqLayout, setting: EqSetting, preset: EqPreset?): List<ByteArray> = listOf(encodeGains(setting.gains))

    fun encodeGains(gains: List<Double>): ByteArray {
        val out = ByteArray(gains.size * 8)
        gains.forEachIndexed { i, g ->
            var bits = g.toRawBits()
            for (b in 0 until 8) {
                out[i * 8 + b] = (bits and 0xFF).toByte()
                bits = bits ushr 8
            }
        }
        return out
    }

    fun decodeGains(bytes: ByteArray): List<Double> = (0 until bytes.size / 8).map { i ->
        var bits = 0L
        for (b in 7 downTo 0) bits = (bits shl 8) or (bytes[i * 8 + b].toLong() and 0xFF)
        Double.fromBits(bits)
    }
}
