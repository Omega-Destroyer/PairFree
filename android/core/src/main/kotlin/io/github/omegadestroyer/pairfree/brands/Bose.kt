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
import io.github.omegadestroyer.pairfree.protocol.bose.BoseService
import io.github.omegadestroyer.pairfree.protocol.bose.BoseSession
import io.github.omegadestroyer.pairfree.protocol.bose.BoseTalk

/** Bose (docs/bose/PROTOCOL.md). It has no shared noise mode: its settings are all rows. */
object BoseSpec : BrandSpec(Brand.BOSE) {
    override val offersRecording: Boolean get() = false

    override val officialApp = "Bose"

    override val rows get() = io.github.omegadestroyer.pairfree.rows.BoseRows.data

    override fun eqNote(device: Paired): EqNote = EqNote.BOSE

    override fun paired(address: String, name: String, uuids: List<String>): Paired = Paired(address, name, Brand.BOSE, service = BoseService.forServices(uuids))

    /** By the product the device reports, which names the firmware line; before then, its name. */
    override fun model(device: Paired, state: EarbudState): Model? =
        BoseModels.model(
            state.firmware?.code ?: BoseModels.of(device.model?.toIntOrNull(16))?.name ?: device.name,
            if (state.supports(Command.BATTERY_RIGHT)) Form.EARBUDS else Form.HEADPHONES,
        )

    override fun driver(device: Paired, host: DriverHost): BrandDriver = BoseDriver(host)

    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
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
