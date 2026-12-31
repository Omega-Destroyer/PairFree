package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.eq.EqTarget
import io.github.omegadestroyer.pairfree.eq.JblBandEq
import io.github.omegadestroyer.pairfree.protocol.ConnectionReport
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.EqLayout
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.Wire
import io.github.omegadestroyer.pairfree.protocol.jbl.AvneraModels
import io.github.omegadestroyer.pairfree.protocol.jbl.AvneraPacket
import io.github.omegadestroyer.pairfree.protocol.jbl.AvneraTalk
import io.github.omegadestroyer.pairfree.protocol.jbl.JblAdvert
import io.github.omegadestroyer.pairfree.protocol.jbl.JblEqSpec
import io.github.omegadestroyer.pairfree.protocol.jbl.JblFrame
import io.github.omegadestroyer.pairfree.protocol.jbl.JblModel
import io.github.omegadestroyer.pairfree.protocol.jbl.JblModels
import io.github.omegadestroyer.pairfree.protocol.jbl.JblP4
import io.github.omegadestroyer.pairfree.protocol.jbl.JblP4Packet
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.JblSession
import io.github.omegadestroyer.pairfree.protocol.jbl.JblTalk
import io.github.omegadestroyer.pairfree.protocol.jbl.JblWallClock
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import io.github.omegadestroyer.pairfree.protocol.jbl.JblAdvertRule
import kotlinx.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** JBL (docs/jbl/PROTOCOL.md). */
object JblSpec : BrandSpec(Brand.JBL) {
    override val officialApp = "JBL Headphones"
    override val offersRecording: Boolean get() = false



    override val rows get() = io.github.omegadestroyer.pairfree.rows.JblRows.data

    /** JBL's LE models may need a scan to be found (docs/jbl/PROTOCOL.md section 3). */
    override val needsScan: Boolean get() = true

    /** A renamed pair is placed by the advert that carries its address (docs/DESIGN.md, Finding the earbuds). */
    override val placeByAdvert get() = JblAdvertRule

    override fun eqNote(device: Paired): EqNote = EqNote.JBL

    /** PersoniFi's test, on the models whose dashboard has it and whose EQ PairFree can write its curve to. */
    override fun ownHearingTest(device: Paired): OwnHearingTest? =
        modelOf(device)?.takeIf { "personifi" in it.extras && it.eq?.path.let { p -> p == JblEqSpec.Path.A2 || p == JblEqSpec.Path.A2_Q10 || p == JblEqSpec.Path.P4 || p == JblEqSpec.Path.CLUB } }
            ?.let { OwnHearingTest.Jbl("personifi_open" in it.extras) }

    override fun paired(address: String, name: String, uuids: List<String>): Paired? =
        JblModels.fromName(name)?.let { Paired(address, name, Brand.JBL, model = it.name) }
            // The Everest Elite range and the Reflect Aware: Avnera's LightX over the standard serial port (docs/jbl/PROTOCOL.md section 12).
            ?: AvneraModels.fromName(name)?.let { Paired(address, name, Brand.JBL, model = it.name) }

    /** By the model its product id names, which the firmware line carries; before then, its name. */
    override fun model(device: Paired, state: EarbudState): Model? =
        JblModels.model(state.firmware?.code ?: device.model ?: device.name) ?: AvneraModels.model(device.model ?: device.name)

    override fun driver(device: Paired, host: DriverHost): BrandDriver =
        if (JblModels.fromName(device.name) == null && AvneraModels.fromName(device.name) != null) AvneraDriver(host, device) else JblDriver(host, device)

    internal fun modelOf(device: Paired): JblModel? = JblModels.fromName(device.name) ?: JblModels.ALL.firstOrNull { it.name == device.model }

    /**
     * The classic serial channel, or for JBL's LE models GATT, first on the classic address, where the Tune Flex 2's LE
     * side answers (JblTray), else on the LE device a scan finds (docs/jbl/PROTOCOL.md section 3).
     *
     * The Airoha models with an LE Audio control class (the Tune 670NC and 770NC, the Tour Pro 3) are opened as JBL's app opens them
     * (`gi.a.w`, `hh.g.n`): over Airoha's LE service when the pairing is LE Audio, which is what the app finds in the LE Audio profile's
     * connected devices (`AirohaConnector` with `GattLinkParam`'s defaults: discover, connection priority high, MTU 517, subscribe), else over the
     * serial link (docs/jbl/PROTOCOL.md section 10).
     */
    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val model = modelOf(device)
        val transport = env.transport
        // JBL's Airoha models have Airoha's own serial channel and LE service (docs/jbl/PROTOCOL.md section 10).
        val airoha = model?.family == JblModel.Family.AIROHA
        // Airoha earbuds paired over LE Audio are an LE device: JBL's app reaches them over Airoha's LE service at that
        // address, whatever the model's usual connection (docs/jbl/PROTOCOL.md section 10).
        if (airoha && transport.hasLe) {
            val leOnly = transport.isLeOnly(device.address)
            if (leOnly || (model?.leAudio == true && transport.leAudioConnected(device.address) == true)) {
                env.note(if (leOnly) "Airoha's LE service on the LE address" else "Airoha's LE service, the LE Audio profile has the earbuds connected")
                try {
                    return env.hold(transport.gatt(transport.at(device.address), GattSpec(GattUuids.AIROHA, discoverFirst = true), env.linkLog)).apply { connect() }
                } catch (e: IOException) {
                    if (leOnly) throw e
                    env.log?.invoke("Airoha's LE service: ${e.message}")
                    env.note("failed: ${ConnectionReport.describe(e)}")
                    currentCoroutineContext().ensureActive()
                }
            }
        }
        if (model?.gatt != true || !transport.hasLe) {
            if (airoha) return openAirohaSerial(env, device, model)
            val uuid = device.service ?: Wire.SPP_UUID
            env.note("serial channel $uuid")
            return env.hold(transport.serial(device.address, uuid, env.linkLog)).apply { connect() }
        }
        // JBL's protocol 4 security modes add connection steps (docs/jbl/PROTOCOL.md section 7); modes 1 and 3 use
        // the raw characteristic, and mode 3 writes the phone's name checksum to it first.
        val rawNotify = model.security == 1 || model.security == 3
        val preamble = if (model.security == 3) hostNameCrc(transport.hostName()) else null
        val spec = GattSpec(if (airoha) GattUuids.AIROHA else GattUuids.HARMAN, rawNotify = rawNotify, rawPreamble = preamble, discoverFirst = true)
        fun gatt(target: LeTarget) = env.hold(transport.gatt(target, spec, env.linkLog))
        val open: suspend (LeTarget) -> ControlLink = { target -> gatt(target).apply { connect() } }
        val modelKey = model.name
        transport.leMemory(device.brand, device.address, modelKey)?.let { env.log?.invoke(it) }
        var scanned = false
        // A scan's address stays good for a while; connecting straight to it skips both the scan and its hand-over to connect.
        transport.rememberedLe(device.brand, device.address, modelKey)?.let { remembered ->
            env.note("LE (GATT) on the remembered address, security mode ${model.security}")
            scanned = transport.mayScan
            rememberedOrScan(env, device, modelKey, remembered, { transport.findJbl(model, device.address, env.linkLog) }, open)?.let { return it }
            env.log?.invoke("remembered LE address or scan did not connect; using the classic address")
        }
        // JBL's app finds these models' LE side by scanning and connects to the address the advert came from (qi.n, LiveManager.onFound):
        // the classic address answers only where the earbuds' LE side shares it (the Tune Flex 2, JblTray). Trying the classic address
        // first spent 10 s failing on the others before scanning (issues #327, #325), so scan first where allowed; the classic channel
        // is prepared as the fallback where scanning is refused or finds nothing.
        val classic = transport.gatt(transport.at(device.address), spec, env.linkLog)
        // A scan the remembered address already raced against is not repeated.
        if (transport.mayScan && !scanned) {
            currentCoroutineContext().ensureActive()   // not after a disconnect closed the first try
            val found = transport.findJbl(model, device.address, env.linkLog)
            if (found != null) {
                transport.rememberLe(device.brand, device.address, modelKey, found)
                env.log?.invoke("scanned LE address type: ${found.addressTypeName ?: "unknown"}")
                env.note("LE (GATT) on the address the scan found, security mode ${model.security}")
                try {
                    return open(found)
                } catch (e: IOException) {
                    transport.forgetLe(device.brand, device.address, modelKey)
                    env.log?.invoke("LE on the scanned address: ${e.message}")
                    currentCoroutineContext().ensureActive()
                }
            }
        }
        try {
            env.note("LE (GATT) on the classic address, security mode ${model.security}")
            return env.hold(classic).apply { connect() }
        } catch (e: IOException) {
            env.log?.invoke("LE on the classic address: ${e.message}")
            env.note("failed: ${ConnectionReport.describe(e)}")
            currentCoroutineContext().ensureActive()
            if (!transport.mayScan) throw ScanNotAllowed()
            throw e
        }
    }

    /**
     * Airoha's serial link: the service JBL's app builds it on (`UuidTable.AIROHA_SPP_UUID`), and for a pair that lists JieLi's serial service
     * ([JIELI_SERIAL], the Tune 770NC's pair of issue #247) and not that one, that one first, with the other as the next try. The LE Audio models whose serial link does not open are tried over Airoha's LE service on the paired address
     * last, as the app does for an LE Audio pairing.
     */
    private suspend fun openAirohaSerial(env: OpenEnv, device: Paired, model: JblModel?): ControlLink {
        val transport = env.transport
        val listed = transport.serviceUuids(device.address)?.map { it.lowercase() }
        val standard = JblRace.SPP_UUID
        val uuids = serialCandidates(listed, standard)
        var failure: IOException? = null
        for (uuid in uuids) {
            env.note("serial channel $uuid")
            try {
                return env.hold(transport.serial(device.address, uuid, env.linkLog)).apply { connect() }
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                failure = e
                env.log?.invoke("serial channel $uuid: ${e.message}")
                env.note("failed: ${ConnectionReport.describe(e)}")
            }
        }
        if (model?.leAudio == true && transport.hasLe) {
            env.note("Airoha's LE service on the paired address")
            try {
                return env.hold(transport.gatt(transport.at(device.address), GattSpec(GattUuids.AIROHA, discoverFirst = true), env.linkLog)).apply { connect() }
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                env.note("failed: ${ConnectionReport.describe(e)}")
                failure = failure ?: e
            }
        }
        throw failure ?: IOException("no serial channel")
    }

    /** The serial services to try, in order, given the services the pair lists (lower case; null when the system does not say). */
    internal fun serialCandidates(listed: List<String>?, standard: String): List<String> {
        val std = standard.lowercase()
        if (listed == null) return listOf(standard)
        val hasStd = std in listed
        val hasAlt = JIELI_SERIAL in listed
        return when {
            hasStd && hasAlt -> listOf(standard, JIELI_SERIAL)
            hasAlt -> listOf(JIELI_SERIAL, standard)
            else -> listOf(standard)
        }
    }

    /**
     * JieLi's default custom serial service (`SppManager.UUID_DEFAULT_CUSTOM` of JieLi's firmware-update SDK, bundled by QCY's, 1MORE's,
     * Baseus' and SOUNDPEATS' apps; JBL's app does not name it). The Tune 770NC pair of issue #247 lists it and not `0099-AABBCCDDEEFF`, which
     * suggests that unit is not the Airoha hardware JBL's app expects; that RACE would be answered on it is a guess.
     */
    private const val JIELI_SERIAL = "fe010000-1234-5678-abcd-00805f9b34fb"

    /** The checksum of this phone's Bluetooth name, as JBL's security mode 3 writes it (JblAdvert's CRC-16/ARC, low byte first). */
    private fun hostNameCrc(name: String?): ByteArray? {
        if (name == null) return null
        val crc = JblAdvert.crc16(name.encodeToByteArray())
        return JblP4Packet.set(JblP4.FEATURE_HOST_NAME_CRC to byteArrayOf(crc.toByte(), (crc shr 8).toByte())).bytes()
    }

    override fun noiseOffline(device: Paired): List<NoiseChoice>? =
        JblModels.fromName(device.name)?.let { if (JblSession(it).sharedNoise) three() else emptyList() }

    override fun eqOffline(device: Paired): Pair<EqLayout, EqTarget>? =
        JblModels.fromName(device.name)?.takeIf { it.eq?.written == true }?.let { BandEqTarget(JblBandEq(JblSession(it))) }?.let { it.layout to it }
}

/** JBL headphones and earbuds ([JblTalk]). */
class JblDriver(host: DriverHost, private val device: Paired) : TalkDriver<JblFrame, JblTalk>(host) {
    /** The session of the channel now or last open; for the device report and the EQ. */
    val session: JblSession? get() = talk?.session

    private fun clock(): JblWallClock? = host.localTime()?.let { JblWallClock(it.year, it.month, it.day, it.weekday, it.hour, it.minute, it.second) }

    override fun talk(opened: ControlLink): JblTalk? =
        JblSpec.modelOf(device)?.let { JblTalk(it, notifications = opened is GattChannel, mtu = (opened as? GattChannel)?.mtu, clock = ::clock) }

    /**
     * JBL's EQ target has its session build the write; its frames go through the talk's queue as the session built
     * them (the 41 transfer's header and parts are not frames the reader could rebuild from the bytes).
     */
    override fun sendEq(frames: List<ByteArray>) {
        val talk = talk ?: return
        if (!host.connected) return
        if (send(talk, talk.session.takeEqWrite())) publish(talk)
    }

    /** The hearing test's hold on the channel: each call has the session build its messages, which go out through the talk's queue. */
    fun personifi(): PersonifiHost? {
        val talk = talk ?: return null
        val session = talk.session
        if (!session.personifiTest) return null
        fun go() {
            if (host.connected && send(talk, session.takeEqWrite())) publish(talk)
        }
        return object : PersonifiHost {
            override val openFit get() = session.personifiOpenFit
            override val extraTones get() = session.personifiExtraTones
            override val version1 get() = session.personifiVersion1
            override fun volume(left: Boolean, value: Float) { session.personifiVolume(left, value); go() }
            override fun begin() { session.personifiBegin(); go() }
            override fun tone(left: Boolean, hz: Int) { session.personifiTone(left, hz); go() }
            override val readyHz get() = session.personifiReadyHz
            override val status get() = session.personifiStatus
            override fun apply(curve: io.github.omegadestroyer.pairfree.protocol.jbl.JblPersonifi.Curve): Boolean = session.personifiApply(curve).also { if (it) go() }
            override fun end() { session.personifiEnd(); go() }
        }
    }

    /** JBL models whose EQ PairFree writes, once the ones that report their EQ have reported it. */
    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val session = session ?: return null
        val spec = session.model.eq
        // The Airoha PEQ is read some time after connecting (a battery poll starts it); until then the screen shows the EQ as not known.
        if (spec?.written != true || (spec.reports && spec.path != JblEqSpec.Path.AIROHA && session.eq == null)) return null
        val band = JblBandEq(session)
        val target = BandEqTarget(band)
        return EqSource(session, target.layout, target) { current -> this.session?.eq?.let { band.report(it) }?.let { target.reportedAs(it, current) } }
    }

    override fun report(info: ReportInfo): String? {
        val session = session ?: return null
        return buildString {
            reportHead(info)
            appendLine("Brand:           JBL")
            val id = session.productId?.let { it.hexText(4, upper = true) } ?: "unknown"
            appendLine("Model:           ${session.model.name} (product $id, ${if (session.model.gatt) "Bluetooth LE" else "serial channel"})")
            appendLine("Firmware:        ${session.firmware ?: "unknown"}")
            if (session.model.family == JblModel.Family.P4) {
                appendLine("Pairing status:  ${session.pairingStatus?.toString() ?: "unknown"} (JBL's feature 46; 1 when the earbuds take commands)")
                if (session.askedFeatures.isNotEmpty()) appendLine("Asked for:       ${session.askedFeatures.joinToString(" ")}")
            }
            if (session.model.family == JblModel.Family.AIROHA) {
                appendLine("Airoha chip:     ${session.chipName ?: "unknown"}")
                appendLine("Model name:      ${session.modelName ?: "unknown"}")
            }
            reportApp(info)
            appendLine()
            appendLine("The last answer to each of PairFree's reads (command, with the status type or feature id:")
            appendLine("payload as hex; the device info's name and address are blanked):")
            reportReplies(session.replies)
        }
    }
}

/** The Everest Elite range and the Reflect Aware ([AvneraTalk]): one conversation of Avnera's own packets, every setting a row. */
class AvneraDriver(host: DriverHost, private val device: Paired) : TalkDriver<AvneraPacket, AvneraTalk>(host) {
    override fun talk(opened: ControlLink): AvneraTalk? = AvneraModels.fromName(device.name)?.let { AvneraTalk(it) }

    override fun report(info: ReportInfo): String? {
        val talk = talk ?: return null
        return buildString {
            reportHead(info)
            appendLine("Brand:           JBL (Avnera platform)")
            appendLine("Model:           ${talk.model.name}")
            reportApp(info)
            appendLine()
            appendLine("The last answer to each of PairFree's reads (the key, then the buffer as hex):")
            reportReplies(talk.replies.mapKeys { it.key.toString() })
        }
    }
}
