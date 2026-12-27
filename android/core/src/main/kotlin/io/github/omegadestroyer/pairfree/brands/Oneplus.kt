package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.oneplus.OneplusModels
import io.github.omegadestroyer.pairfree.protocol.oneplus.OneplusSession
import io.github.omegadestroyer.pairfree.protocol.oneplus.OneplusTalk
import io.github.omegadestroyer.pairfree.protocol.oneplus.OneplusWire
import io.github.omegadestroyer.pairfree.protocol.oneplus.RealmeAirTalk
import io.github.omegadestroyer.pairfree.protocol.oneplus.RealmeWmTalk
import io.github.omegadestroyer.pairfree.protocol.oneplus.WmFrame
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice

/** OnePlus and OPPO, over HeyMelody's protocol (docs/oneplus/PROTOCOL.md). */
object OneplusSpec : BrandSpec(Brand.ONEPLUS) {
    override val officialApp = "HeyMelody or realme Link"
    override val offersRecording: Boolean get() = false

    override val rows get() = io.github.omegadestroyer.pairfree.rows.OneplusRows.data

    override fun eqNote(device: Paired): EqNote = EqNote.ONEPLUS

    override val mayHaveNoise: Boolean get() = true

    /**
     * The noise choices from the model's own table (issue #416: the notification's, the widget's and the tile's noise button did nothing on a Nord Buds 4 Pro,
     * because this brand gave none and the default is "the model has none"). Models on realme's Airoha or serial stacks, whose modes only the earbuds report, say null
     * and are left to the choices cached from the last connection.
     */
    override fun noiseOffline(device: Paired): List<NoiseChoice>? {
        val model = OneplusModels.byId(device.model ?: "") ?: OneplusModels.fromName(device.name) ?: return null
        if (model.airoha || model.wm.isNotEmpty()) return null
        val kinds = model.noise.map { it.type }.toSet()
        val cancelling = "noise_cancelling" in kinds
        val transparency = "transparency" in kinds
        return when {
            cancelling && transparency -> three()
            cancelling -> listOf(OFF, NoiseChoice("anc"))
            transparency -> listOf(OFF, NoiseChoice("transparency"))
            else -> emptyList()
        }
    }

    /**
     * HeyMelody's app allows two services (`WhitelistRepositoryServerImpl`): the protocol's `079A`, else `00001107`, which is all some earbuds list (the Enco Buds2 Pro,
     * issue #78).
     */
    override fun paired(address: String, name: String, uuids: List<String>): Paired? = OneplusModels.fromName(name)?.let { model ->
        val listed = uuids.map { it.uppercase() }
        // realme Link opens the standard serial port for most of its models and the protocol's own service for the rest (BRClientDevice.f0: sppUUIDType).
        if (model.airoha) return Paired(address, name, Brand.ONEPLUS, AIROHA_SERVICE, model.id)
        // The serial models (`headset/wm`) open the standard serial port (`SppConnector`: 00001101).
        if (model.wm.isNotEmpty()) return Paired(address, name, Brand.ONEPLUS, STANDARD_SERVICE, model.id)
        val standard = model.realme && !model.selfService && (STANDARD_SERVICE in listed || OneplusWire.SPP_UUID.uppercase() !in listed)
        val service = when {
            standard -> STANDARD_SERVICE
            OneplusWire.SPP_UUID.uppercase() !in listed && SECOND_SERVICE in listed -> SECOND_SERVICE
            else -> OneplusWire.SPP_UUID
        }
        Paired(address, name, Brand.ONEPLUS, service, model.id)
    }

    /** Airoha's serial service, which realme Link opens for the Buds Air and Air Neo (`AirohaLink.UUID_AIROHA_SPP`). */
    private const val AIROHA_SERVICE = "00000000-0000-0000-0099-AABBCCDDEEFF"
    private const val STANDARD_SERVICE = "00001101-0000-1000-8000-00805F9B34FB"
    private const val SECOND_SERVICE = "00001107-D102-11E1-9B23-00025B00A5A5"

    override fun model(device: Paired, state: EarbudState): Model? = OneplusModels.model(device.name)

    override fun driver(device: Paired, host: DriverHost): BrandDriver =
        OneplusModels.byId(device.model ?: "")?.let { m ->
            when {
                m.airoha -> RealmeAirDriver(host, m)
                m.wm.isNotEmpty() -> RealmeWmDriver(host, m)
                else -> null
            }
        } ?: OneplusDriver(host, device)
}

/**
 * OnePlus and OPPO earbuds ([OneplusTalk]). The session is itself the brand-neutral graphic equalizer
 * ([io.github.omegadestroyer.pairfree.protocol.BandEq]), so the Sound tab needs no adapter for it.
 */
class OneplusDriver(host: DriverHost, private val device: Paired) : TalkDriver<ByteArray, OneplusTalk>(host) {
    /** The session of the channel now or last open; for the device report, the EQ and the hearing test. */
    val session: OneplusSession? get() = talk?.session

    override fun talk(opened: ControlLink): OneplusTalk = OneplusTalk(OneplusModels.byId(device.model ?: "") ?: OneplusModels.fromName(device.name))

    override fun sendEq(frames: List<ByteArray>) {
        val talk = talk ?: return
        if (send(talk, frames, emptyList())) publish(talk)
    }

    /** The session's own bands and presets, once it has any; before the channel opens, the model's table. */
    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val band = session ?: return super.eqSource(device, model)
        if (band.eqBandsHz.isEmpty() && band.eqPresetNames.isEmpty()) return null
        val target = BandEqTarget(band)
        return EqSource(band, target.layout, target) { current -> this.session?.eqReport?.let { target.reportedAs(it, current) } }
    }

    override fun report(info: ReportInfo): String? {
        val session = session ?: return null
        return buildString {
            reportHead(info, bluetoothName = false)
            appendLine("Brand:           OnePlus / OPPO (HeyMelody protocol)")
            appendLine("Model:           ${session.model?.name ?: "not in PairFree's table"}")
            appendLine("Product id:      ${session.productId ?: "unknown"}")
            appendLine("Capability bits: ${session.capabilities?.sorted()?.joinToString(" ") ?: "none yet"}")
            reportApp(info, phone = true)
        }
    }
}

/** realme Buds Air and Air Neo, over Airoha's RACE ([RealmeAirTalk]): key records, game mode and, on the Air Neo, the two sound switches. */
class RealmeAirDriver(host: DriverHost, private val model: io.github.omegadestroyer.pairfree.protocol.oneplus.OneplusModel) : TalkDriver<RacePacket, RealmeAirTalk>(host) {
    override fun talk(opened: ControlLink): RealmeAirTalk = RealmeAirTalk(model)

    override fun report(info: ReportInfo): String? {
        val current = talk ?: return null
        return buildString {
            reportHead(info, bluetoothName = false)
            appendLine("Brand:           realme (Airoha RACE, realme Link)")
            appendLine("Model:           ${model.name}")
            appendLine("Shared values:   ${current.state.values.keys.joinToString()}")
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            reportApp(info, phone = true)
        }
    }
}

/** realme Buds Q, Qs, Q2, Q2 Neo, GoPods D and Wireless Pro, over realme Link's serial protocol ([RealmeWmTalk]); silent until the user has entered the official app's HMAC key ([WmKeys]). */
class RealmeWmDriver(host: DriverHost, private val model: io.github.omegadestroyer.pairfree.protocol.oneplus.OneplusModel) : TalkDriver<WmFrame, RealmeWmTalk>(host) {
    override fun talk(opened: ControlLink): RealmeWmTalk = RealmeWmTalk(model, WmKeys.get(), WmKeys::put)

    override fun report(info: ReportInfo): String? {
        val current = talk ?: return null
        return buildString {
            reportHead(info, bluetoothName = false)
            appendLine("Brand:           realme (serial protocol, realme Link)")
            appendLine("Model:           ${model.name}")
            appendLine("Shared values:   ${current.state.values.keys.joinToString()}")
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            reportApp(info, phone = true)
        }
    }
}

/**
 * The key of realme Link's serial handshake, which the user types in once and every earbud of the family then uses. It is the official app's credential and is not in the
 * repository; it lives only in the settings store of the phone or the computer ([store]: the app's private settings file on Android, `PairFree.toml` on the desktop), is
 * never logged, and never goes into a report ([io.github.omegadestroyer.pairfree.protocol.ReportPrivacy]).
 */
object WmKeys {
    private const val NAME = "realme_serial_key"

    /** Set by the app at start; without it no key is kept. */
    var store: io.github.omegadestroyer.pairfree.eq.TextStore? = null

    /** The stored key as bytes; empty when there is none. */
    fun get(): ByteArray = store?.get(NAME)?.takeIf { it.isNotEmpty() }?.also { io.github.omegadestroyer.pairfree.protocol.ReportPrivacy.addSecret(it) }?.encodeToByteArray() ?: ByteArray(0)

    /** Keeps [key], or forgets it when it is empty. */
    fun put(key: ByteArray) {
        store?.put(NAME, key.decodeToString())
    }
}
