package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.Talk
import io.github.omegadestroyer.pairfree.protocol.Wire
import io.github.omegadestroyer.pairfree.protocol.fairbuds.Fairbuds2Talk
import io.github.omegadestroyer.pairfree.protocol.fairbuds.FairbudsModel
import io.github.omegadestroyer.pairfree.protocol.fairbuds.FairbudsTwsTalk
import io.github.omegadestroyer.pairfree.protocol.fairbuds.FairbudsXlTalk
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.IOException

object FairbudsSpec : BrandSpec(Brand.FAIRBUDS) {
    override val officialApp = "Fairbuds"

    override val rows get() = io.github.omegadestroyer.pairfree.rows.FairbudsRows.data
    override val offersRecording = false
    override val mayHaveNoise = true
    override val matchesWithoutAudioClass = true

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val product = FairbudsModel.fromName(name) ?: return null
        val service = when (product) {
            FairbudsModel.ORIGINAL -> FairbudsTwsTalk.SERVICE
            FairbudsModel.SECOND -> Fairbuds2Talk.SPP
            FairbudsModel.XL -> uuids.firstOrNull {
                it.equals(FairbudsXlTalk.SPP, true) || it.equals(Wire.SPP_UUID, true)
            } ?: FairbudsXlTalk.SPP
        }
        return Paired(address, name, brand, service = service, model = product.bluetoothName)
    }

    override fun model(device: Paired, state: EarbudState): Model? =
        product(device)?.model(state.firmware?.text)

    override fun driver(device: Paired, host: DriverHost): BrandDriver = FairbudsDriver(host, product(device))

    override fun mayHaveEq(device: Paired): Boolean = product(device) != null

    override fun noiseOffline(device: Paired): List<NoiseChoice> =
        if (product(device) == FairbudsModel.SECOND) three() else emptyList()

    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val transport = env.transport
        val product = product(device)
        if (product == FairbudsModel.XL && !Wire.SPP_UUID.equals(device.service, ignoreCase = true)) {
            try {
                return super.open(env, device, driver)
            } catch (failure: IOException) {
                if (transport.notPermitted(failure)) throw failure
                env.note("Fairbuds XL GAIA service failed, trying the serial port")
                return super.open(env, device.copy(service = Wire.SPP_UUID), driver)
            }
        }
        if (product == FairbudsModel.SECOND && !transport.isLeOnly(device.address)) {
            try {
                return super.open(env, device, driver)
            } catch (failure: IOException) {
                if (!transport.hasLe || transport.notPermitted(failure)) throw failure
                env.note("Fairbuds 2 serial connection failed, trying Bluetooth LE")
            }
        }
        val uuids = when (product) {
            FairbudsModel.ORIGINAL -> GattUuids(FairbudsTwsTalk.SERVICE, FairbudsTwsTalk.NOTIFY, FairbudsTwsTalk.WRITE, 512)
            FairbudsModel.SECOND -> GattUuids(GattUuids.AIROHA.service, GattUuids.AIROHA.notify, GattUuids.AIROHA.write, 512)
            FairbudsModel.XL, null -> return super.open(env, device, driver)
        }
        if (!transport.hasLe) throw IOException("Bluetooth LE unavailable")
        env.note("LE (GATT) service ${uuids.service}")
        val query = if (product == FairbudsModel.ORIGINAL) GattStartupQuery(
            FairbudsTwsTalk.VERSION_SERVICE, FairbudsTwsTalk.VERSION_CHARACTERISTIC, FairbudsTwsTalk.versionRequest(),
        ) else null
        val channel = transport.gatt(transport.at(device.address), GattSpec(uuids, startupQuery = query), env.linkLog)
        val link = if (product == FairbudsModel.SECOND) FairbudsRaceGatt(channel) else channel
        return env.hold(link).apply { connect() }
    }

    private fun product(device: Paired): FairbudsModel? = FairbudsModel.fromName(device.model ?: device.name)
}

/** Write one RACE packet as consecutive characteristic values, with only one RACE header. */
private class FairbudsRaceGatt(private val link: GattChannel) : GattChannel by link {
    private val writer = Mutex()

    override suspend fun send(frame: ByteArray) = writer.withLock {
        try {
            for (chunk in Fairbuds2Talk.gattWrites(frame, mtu)) link.send(chunk)
        } catch (failure: Exception) {
            // Reopen the byte stream after a partial command instead of appending any later packet.
            link.close()
            throw failure
        }
    }
}

private class FairbudsDriver(host: DriverHost, private val product: FairbudsModel?) : TalkDriver<ByteArray, Talk<ByteArray>>(host) {
    override val followsEqReports = true

    override fun talk(opened: ControlLink): Talk<ByteArray>? = when (product) {
        FairbudsModel.ORIGINAL -> FairbudsTwsTalk((opened as? GattChannel)?.mtu ?: 23)
        FairbudsModel.SECOND -> Fairbuds2Talk()
        FairbudsModel.XL -> FairbudsXlTalk()
        null -> null
    }

    override fun sendEq(frames: List<ByteArray>) {
        val active = talk ?: return
        if (send(active, frames)) publish(active)
    }

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val active = talk as? BandEq ?: return null
        if (active.eqPresetNames.isEmpty() || (active.eqReportsState && active.eqReport == null)) return null
        val target = BandEqTarget(active)
        return EqSource(active to active.eqPresetNames, target.layout, target) { current ->
            active.eqReport?.let { target.reportedAs(it, current) }
        }
    }

    override fun report(info: ReportInfo): String? {
        val active = talk ?: return null
        val model = product ?: return null
        return buildString {
            reportHead(info)
            appendLine("Brand:           Fairphone")
            appendLine("Model:           ${model.bluetoothName}")
            appendLine("Variant:         ${model.model(active.state.firmware?.text).code}")
            appendLine("Firmware:        ${active.state.firmware?.text ?: "unknown"}")
            appendLine("Battery:         ${active.state.batteryLeft ?: "-"}/${active.state.batteryRight ?: "-"}/${active.state.batteryCase ?: "-"}")
            appendLine("EQ:              ${(active as? BandEq)?.eqReport ?: "unknown"}")
            appendLine("Settings read:   ${active.groups.flatMap { it.settings }.joinToString { it.key }}")
            (active as? Fairbuds2Talk)?.detectionReplies?.takeIf { it.isNotEmpty() }?.let { appendLine("Wind/environment replies (type status data): ${it.joinToString("; ")}") }
            reportApp(info)
        }
    }
}
