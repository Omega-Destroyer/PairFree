package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.bose.BoseModels
import io.github.omegadestroyer.pairfree.protocol.bose.BosePacket
import io.github.omegadestroyer.pairfree.protocol.bose.BoseQceModel
import io.github.omegadestroyer.pairfree.protocol.bose.BoseQceWire
import io.github.omegadestroyer.pairfree.protocol.bose.BoseService
import io.github.omegadestroyer.pairfree.protocol.bose.BoseSession
import io.github.omegadestroyer.pairfree.protocol.bose.BoseTalk
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice

/** Bose's BMAP products use settings rows. The 2024 QC Earbuds use Bragi's shared noise modes. */
object BoseSpec : BrandSpec(Brand.BOSE) {
    override val offersRecording: Boolean get() = false

    override val officialApp = "Bose"

    override val rows get() = io.github.omegadestroyer.pairfree.rows.BoseRows.data

    const val QCE_MODEL_CODE = "Bose QuietComfort Earbuds (2024)"

    /** RPC candidates still need live device identity and hearing data before they can change a mode. */
    fun isQce(device: Paired): Boolean =
        device.brand == brand && !device.wired && device.service.equals(BoseQceWire.RPC_SERVICE, ignoreCase = true)

    override val mayHaveNoise: Boolean get() = true
    override fun noiseOffline(device: Paired): List<NoiseChoice>? = if (isQce(device)) null else emptyList()

    override fun eqNote(device: Paired): EqNote = if (isQce(device)) EqNote.UNAVAILABLE else EqNote.BOSE

    override fun paired(address: String, name: String, uuids: List<String>): Paired = Paired(address, name, Brand.BOSE, service = BoseService.forServices(uuids))

    /** By the product the device reports, which names the firmware line; before then, its name. */
    override fun model(device: Paired, state: EarbudState): Model? =
        if (isQce(device)) BoseQceModel.of(state.modelName).let { qce ->
            BoseModels.model(qce?.code ?: QCE_MODEL_CODE, if (qce?.earbuds == false) Form.HEADPHONES else Form.EARBUDS)
        }
        else BoseModels.model(
            state.firmware?.code ?: BoseModels.of(device.model?.toIntOrNull(16))?.name ?: device.name,
            if (state.supports(Command.BATTERY_RIGHT)) Form.EARBUDS else Form.HEADPHONES,
        )

    override fun driver(device: Paired, host: DriverHost): BrandDriver =
        if (isQce(device)) BoseQceDriver(host, allowWrites = true) else BoseDriver(host)

    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        if (isQce(device)) {
            env.note("Bose QCE RPC service")
            // Device info can contain serial numbers. Keep message payloads out of link diagnostics.
            val link = env.transport.serial(device.address, BoseQceWire.RPC_SERVICE) { line ->
                val kind = line.substringBefore(' ')
                env.linkLog(when (kind) {
                    "send", "recv", "read", "reply", "write" -> "$kind (QCE data omitted)"
                    else -> line
                })
            }
            val pair = BoseQceLink(link) {
                env.transport.serial(device.address, BoseQceWire.RACE_SERVICE) { /* No EQ payloads in reports. */ }
            }
            return env.hold(pair).apply { connect() }
        }
        if (!device.wired) return super.open(env, device, driver)
        env.note("USB HID control channel")
        return env.hold(env.transport.usb(device.address)).apply { connect() }
    }
}

/** Bose headphones and earbuds ([BoseTalk]). */
class BoseDriver(host: DriverHost) : TalkDriver<BosePacket, BoseTalk>(host) {
    /** The session of the channel now or last open; for the device report. */
    val session: BoseSession? get() = talk?.session

    override fun talk(opened: ControlLink): BoseTalk = BoseTalk()

    /** The fit test's start goes through the talk's queue like any other message. */
    override fun sendEq(frames: List<ByteArray>) {
        val talk = talk ?: return
        if (!host.connected) return
        val parser = io.github.omegadestroyer.pairfree.protocol.bose.BoseParser()
        if (send(talk, frames.flatMap { parser.feed(it) })) publish(talk)
    }

    override fun report(info: ReportInfo): String? {
        val session = session ?: return null
        return buildString {
            reportHead(info)
            appendLine("Brand:           Bose")
            val id = session.productId?.let { it.hexText(4, upper = true) } ?: "unknown"
            appendLine("Model:           ${session.model?.name ?: "not in PairFree's table"} (product $id, variant ${session.variant ?: "?"})")
            appendLine("Firmware:        ${session.firmware ?: "unknown"}")
            reportApp(info)
            appendLine()
            appendLine("The last message of each kind the device sent (block.function, operator: payload as hex;")
            appendLine("operator 3 is a value, 4 an error, whose first byte says which):")
            reportReplies(session.replies)
        }
    }
}
