package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Conversation
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.TalkWire
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.bang_olufsen.BangOlufsenCapabilities
import io.github.omegadestroyer.pairfree.protocol.bang_olufsen.BangOlufsenCaseTalk
import io.github.omegadestroyer.pairfree.protocol.bang_olufsen.BangOlufsenModel
import io.github.omegadestroyer.pairfree.protocol.bang_olufsen.BangOlufsenModels
import io.github.omegadestroyer.pairfree.protocol.bang_olufsen.BangOlufsenProperties
import io.github.omegadestroyer.pairfree.protocol.bang_olufsen.BangOlufsenSession
import io.github.omegadestroyer.pairfree.protocol.bang_olufsen.BangOlufsenWire
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.io.IOException

/** Bang & Olufsen Play/PortableAudio stack (30 models; Beoplay EX hardware-tested). */
object BangOlufsenSpec : BrandSpec(Brand.BANG_OLUFSEN) {
    override val officialApp = "Bang & Olufsen"

    override val rows get() = io.github.omegadestroyer.pairfree.rows.BangOlufsenRows.data

    override val offersRecording: Boolean get() = false
    override val needsScan: Boolean get() = true
    override val mayHaveNoise: Boolean get() = true

    private fun product(device: Paired): BangOlufsenModel? =
        device.model?.let { code -> BangOlufsenModels.ALL.firstOrNull { it.chip == code } }
            ?: BangOlufsenModels.fromName(device.name)
            ?: device.model?.let { name -> BangOlufsenModels.ALL.firstOrNull { it.name == name } }

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = BangOlufsenModels.fromName(name) ?: return null
        return Paired(address, name, brand, null, known.chip)
    }

    override fun model(device: Paired, state: EarbudState): Model? {
        val p = product(device) ?: return null
        val head = p.kind == "headphones"
        return Model(p.chip, p.names, p.chip, form = if (head) Form.HEADPHONES else Form.EARBUDS, wholeBattery = head)
    }

    override fun driver(device: Paired, host: DriverHost): BrandDriver = BangOlufsenDriver(host, product(device))

    override fun noiseOffline(device: Paired): List<NoiseChoice> {
        val p = product(device) ?: return emptyList()
        val caps = BangOlufsenCapabilities.of(p.chip)
        if (!caps.anc && !caps.transparency) return emptyList()
        return buildList {
            add(NoiseChoice("off"))
            if (caps.anc) add(NoiseChoice("anc"))
            if (caps.transparency) add(NoiseChoice("transparency"))
        }
    }

    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val transport = env.transport
        if (!transport.hasLe) throw IOException("Bluetooth LE unavailable")
        val model = product(device)
        env.note("LE (GATT) service ${BangOlufsenWire.SERVICE}")
        val caps = model?.let { BangOlufsenCapabilities.of(it.chip) }
        (driver as? BangOlufsenDriver)?.let { d ->
            val caseNames = BangOlufsenCapabilities.caseNames(model?.chip)
            d.caseOpener = if (caps?.cleverCase == true && caseNames.isNotEmpty()) ({
                try {
                    openCase(env, caseNames) { d.caseError = it }
                } catch (e: Exception) {
                    d.caseError = "open: ${e.message}"
                    null
                }
            }) else null
        }
        suspend fun openAt(target: LeTarget): ControlLink =
            env.hold(transport.propertyGatt(target, BangOlufsenProperties.aliasesFor(model), env.linkLog)).apply { connect() }

        var failure: IOException? = null
        val remembered = transport.rememberedLe(brand, device.address, device.model)
        if (remembered != null) {
            try {
                return openAt(remembered)
            } catch (e: IOException) {
                transport.forgetLe(brand, device.address, device.model)
                failure = e
            }
        }
        if (transport.mayScan) {
            val scanNames = buildList {
                add(device.name)
                model?.names?.let(::addAll)
                addAll(NAMES)
            }.filter { it.isNotBlank() }.distinct()
            val found = transport.findNamedLe(scanNames, device.address, env.linkLog)
            if (found != null) {
                try {
                    val link = openAt(found)
                    transport.rememberLe(brand, device.address, device.model, found)
                    return link
                } catch (e: IOException) {
                    failure = e
                }
            }
        }
        try {
            return openAt(transport.at(device.address))
        } catch (e: IOException) {
            failure = e
        }
        throw failure ?: IOException("Bang & Olufsen Play device not found")
    }

    private suspend fun openCase(env: OpenEnv, names: List<String>, note: (String) -> Unit): CaseHandle? {
        val transport = env.transport
        if (!transport.hasLe) { note("no LE"); return null }
        suspend fun tryTarget(target: LeTarget): CaseHandle? {
            try { transport.disconnectLe(target) } catch (_: Exception) {}
            val link = transport.propertyGatt(target, BangOlufsenProperties.caseAliases, env.linkLog, notify = false)
            return try {
                note("connecting ${target.address}")
                link.connect()
                note("connected ${target.address}")
                CaseHandle(link, target)
            } catch (e: IOException) {
                link.close()
                try { transport.disconnectLe(target) } catch (_: Exception) {}
                note("connect ${target.address}: ${e.message}")
                env.log?.invoke("the charging case's link did not open: ${e.message}")
                null
            }
        }
        val known = transport.findKnownLe(names, env.linkLog)
        note("known=${known != null}")
        if (known != null) tryTarget(known)?.let { return it }
        if (!transport.mayScan) { note("no scan"); return null }
        val found = transport.findNamedLe(names, "", env.linkLog)
        note("scan=${found != null}")
        found ?: return null
        return tryTarget(found)
    }

    private val NAMES = listOf("LE-Beoplay EX", "Beoplay EX")
}

private data class CaseHandle(val link: ControlLink, val target: LeTarget)

private class BangOlufsenDriver(
    host: DriverHost,
    private val product: BangOlufsenModel?,
) : TalkDriver<ByteArray, BangOlufsenSession>(host) {
    var caseOpener: (suspend () -> CaseHandle?)? = null
    private var caseTalk: BangOlufsenCaseTalk? = null
    private var caseConversation: Conversation<ByteArray>? = null
    private var caseJob: Job? = null
    private var lastCaseLevel: Int? = null
    private val caseLog = MutableStateFlow<List<String>>(emptyList())
    var caseError: String? = null

    override fun talk(opened: ControlLink): BangOlufsenSession {
        caseJob?.cancel()
        caseJob = caseOpener?.let { open -> host.launch { keepCase(open) } }
        return BangOlufsenSession(product)
    }

    private suspend fun keepCase(open: suspend () -> CaseHandle?) {
        while (true) {
            val handle = try {
                open()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                host.log?.invoke("the charging case: ${e.message}")
                null
            }
            val link = handle?.link
            if (link != null) {
                val talk = BangOlufsenCaseTalk()
                val wire = object : TalkWire {
                    override suspend fun send(frame: ByteArray) = link.send(frame)
                    override fun reads(): Flow<ByteArray> = link.reads()
                    override fun close() = link.close()
                }
                val running = Conversation(talk, wire, { line ->
                    caseLog.value = (caseLog.value + line).takeLast(8)
                    host.log?.invoke(line)
                }, changed = { showCase() })
                caseTalk = talk
                caseConversation = running
                try {
                    running.run()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    host.log?.invoke("the charging case's link ended: ${e.message}")
                } finally {
                    link.close()
                    handle?.let { h -> host.transport?.let { t -> try { t.disconnectLe(h.target) } catch (_: Exception) {} } }
                    caseConversation = null
                    caseTalk = null
                    showCase()
                }
            }
            delay(60_000L)
        }
    }

    private fun showCase() {
        val current = talk?.state ?: return
        caseTalk?.state?.number(Command.BATTERY_CASE)?.let { lastCaseLevel = it; caseError = null }
        val values = lastCaseLevel?.let { current.values + (Command.BATTERY_CASE to Value.Number(it)) } ?: current.values
        host.state.value = current.copy(values = values)
    }

    override fun publish(talk: BangOlufsenSession) {
        super.publish(talk)
        showCase()
    }

    override fun report(info: ReportInfo): String? {
        val current = talk ?: return null
        return buildString {
            reportHead(info)
            appendLine("Brand:           Bang & Olufsen")
            appendLine("Model:           ${product?.chip ?: "unknown"}")
            appendLine("Battery:         ${current.state.number(Command.BATTERY_LEFT) ?: "-"}/${current.state.number(Command.BATTERY_RIGHT) ?: "-"}/${current.state.number(Command.BATTERY_CASE) ?: "-"}")
            appendLine("State keys:      ${current.state.values.keys.joinToString()}")
            appendLine("Case opener:     ${caseOpener != null}")
            appendLine("Case job active: ${caseJob?.isActive == true}")
            appendLine("Case link:       ${caseTalk != null}")
            appendLine("Case last level: ${lastCaseLevel ?: "-"}")
            appendLine("Case last error: ${caseError ?: "-"}")
            appendLine("Case log:        ${caseLog.value.joinToString(" | ").ifEmpty { "-" }}")
            appendLine("Case state:      ${caseTalk?.state?.values ?: "none"}")
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            reportApp(info)
        }
    }
}
