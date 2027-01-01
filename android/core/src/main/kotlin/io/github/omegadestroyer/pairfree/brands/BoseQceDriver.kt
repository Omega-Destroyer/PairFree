package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.bose.BoseQceBandEq
import io.github.omegadestroyer.pairfree.protocol.Conversation
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.TalkWire
import io.github.omegadestroyer.pairfree.protocol.bose.BoseQceEq
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.bose.BoseQceTalk
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiRpc
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.io.IOException

/** Keep the optional EQ socket under the same cancellation and close path as the RPC socket. */
internal class BoseQceLink(private val rpc: ControlLink, private val makeEq: () -> ControlLink) : ControlLink by rpc {
    private var side: ControlLink? = null
    private var closed = false

    fun equalizer(): ControlLink? {
        if (closed) return null
        return side ?: makeEq().also { side = it }
    }

    override fun close() {
        closed = true
        try {
            side?.close()
        } finally {
            rpc.close()
        }
    }
}

/** The dedicated Bose QC Earbuds app's Bragi service, without the legacy Bose BMAP startup sequence. */
internal class BoseQceDriver(host: DriverHost, private val allowWrites: Boolean) :
    TalkDriver<BragiRpc, BoseQceTalk>(host) {
    private var lastDiagnostic: String? = null
    private var discovering = false
    private var equalizer: BoseQceEq? = null
    private var eqConversation: Conversation<RacePacket>? = null

    override fun talk(opened: ControlLink): BoseQceTalk {
        discovering = false
        equalizer = null
        eqConversation = null
        val session = BoseQceTalk(allowWrites = allowWrites, allowSettings = allowWrites)
        // A widget must wait for a fresh, verified mode even when a previous connection just dropped.
        show(session.state, session.groups)
        lastDiagnostic = null
        host.log?.invoke("Bose QCE RPC opened, writes enabled in this build=$allowWrites")
        return session
    }

    override fun fed(talk: BoseQceTalk) {
        if (!discovering && talk.canWrite) {
            discovering = true
            host.launch {
                // Give a just-opened widget time to send its mode before optional feature reads.
                delay(650)
                if (this@BoseQceDriver.talk !== talk || !host.connected || host.link !== link) return@launch
                if (!talk.canWrite) {
                    discovering = false
                    return@launch
                }
                send(talk, talk.discoverSettings(), reads = emptyList())
                (link as? BoseQceLink)?.let { openEq(it, talk) }
            }
        }
        val current = talk.diagnostic
        if (lastDiagnostic == current) return
        lastDiagnostic = current
        host.log?.invoke("Bose QCE $current")
    }

    /** A missing optional EQ service must leave notification and mode controls working. */
    private suspend fun openEq(pair: BoseQceLink, rpc: BoseQceTalk) {
        // TalkDriver retains its last session for reports. The shared host may already serve a different pair.
        fun current() = talk === rpc && host.connected && host.link === pair
        val side = try {
            pair.equalizer() ?: return
        } catch (_: Exception) {
            return
        }
        try {
            side.connect()
            if (!current() || !rpc.canWrite) return
            val eq = BoseQceEq(allowWrites = allowWrites, model = rpc.qceModel ?: return)
            val wire = object : TalkWire {
                override suspend fun send(frame: ByteArray) = side.send(frame)
                override fun reads() = side.reads()
                override fun close() = side.close()
            }
            val running = Conversation(eq, wire, null, changed = {
                if (current()) publish(rpc)
            }, fed = { host.log?.invoke("Bose QCE EQ ${eq.diagnostic}") })
            equalizer = eq
            eqConversation = running
            running.run()
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            host.log?.invoke("Bose QCE EQ disconnected")
        } catch (_: RuntimeException) {
            host.log?.invoke("Bose QCE EQ unavailable")
        } finally {
            if (talk === rpc) {
                eqConversation = null
                equalizer = null
                if (current()) publish(rpc)
            }
            side.close()
        }
    }

    override fun publish(talk: BoseQceTalk) {
        val presets = equalizer?.takeIf { talk.canWrite }?.groups.orEmpty()
        show(talk.state, presets + talk.groups)
        eqIs(equalizer?.let { BoseQceBandEq(it).let { band -> band.eqBandsHz to band.eqReport } })
    }

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val eq = equalizer?.takeIf { talk?.canWrite == true && it.bandsHz.isNotEmpty() } ?: return null
        val band = BoseQceBandEq(eq)
        val target = BandEqTarget(band)
        return EqSource(eq to band.eqBandsHz, target.layout, target) { current -> band.eqReport?.let { target.reportedAs(it, current) } }
    }

    override fun sendEq(frames: List<ByteArray>) {
        val eq = equalizer ?: return
        val running = eqConversation ?: return
        if (!host.connected) return
        running.send(eq.takeWrite())
    }

    override fun changeSetting(change: SettingChange) {
        if (change.key != BoseQceEq.PRESET && change.key != BoseQceEq.MULTIPOINT &&
            !change.key.startsWith(BoseQceEq.BROADCAST_KEYS)) return super.changeSetting(change)
        val eq = equalizer ?: return
        val running = eqConversation ?: return
        val rpc = talk ?: return
        if (!host.connected || !rpc.canWrite || !eq.canWrite) return
        running.send(eq.change(change) ?: return)
        publish(rpc)
    }

    override fun report(info: ReportInfo): String? {
        val session = talk ?: return null
        return buildString {
            reportHead(info, bluetoothName = false)
            appendLine("Brand:           Bose")
            appendLine("Transport:       Bose QCE BOS-RPC over RFCOMM")
            appendLine("Model:           ${session.qceModel?.code ?: "unconfirmed"}")
            appendLine("State:           ${session.diagnostic}")
            equalizer?.let { appendLine("Equalizer:       ${it.diagnostic}") }
            reportTraffic()
            reportApp(info)
        }
    }
}
