package io.github.omegadestroyer.pairfree.protocol.bose

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiProto
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiRpc
import io.github.omegadestroyer.pairfree.protocol.skullcandy.SkullcandyRpc
import io.github.omegadestroyer.pairfree.protocol.skullcandy.field
import io.github.omegadestroyer.pairfree.protocol.skullcandy.fields
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BoseQceControlsTest {
    private var nextTag = 10
    private var enabled = false
    private val controls = BoseQceControls({ nextTag++ }) { enabled }
    private val row = "bose_qce_left_double"

    private fun item(kind: Int, name: String, type: Int? = null): ByteArray {
        val fields = BragiProto.text(1, name) + (type?.let { BragiProto.unsigned(2, it.toULong()) } ?: byteArrayOf())
        return BragiProto.bytes(1, BragiProto.bytes(kind, fields))
    }

    private fun reply(rpc: BragiRpc, body: ByteArray) = rpc.copy(type = SkullcandyRpc.RESPONSE, body = body)
    private fun action(name: String) = BragiProto.bytes(4, BragiProto.text(1, name))

    private fun discover(): BragiRpc {
        val info = controls.start().single()
        assertEquals(3 to 7, info.service to info.method)
        assertTrue(info.body.isEmpty())
        assertTrue(controls.allowed(info))
        assertFalse(controls.allowed(info.copy(method = 4)))
        assertTrue(controls.start().isEmpty())
        controls.sent(info)
        assertTrue(controls.receive(reply(info, item(1, "left") + item(2, "power", 1) + item(3, "click", 2))))
        assertTrue(controls.takeOutbox().isEmpty())
        val second = item(3, "click2", 1) + item(5, "media.next") + item(5, "media.play_pause") + item(5, "device.reset") +
            item(5, "telephony.reject_end") + item(5, "call.unverified")
        assertTrue(controls.receive(reply(info, second)))
        assertTrue(controls.receive(reply(info, second)))
        val read = controls.takeOutbox().single()
        assertEquals(3 to 2, read.service to read.method)
        val body = BragiProto.parse(read.body)!!
        assertEquals("left", body.field(1)?.text())
        assertEquals(1, body.field(2)?.int())
        assertEquals("power.click2", body.field(3)?.text())
        assertTrue(controls.allowed(read))
        controls.sent(read)
        return read
    }

    @Test
    fun onlyLiveRecognizedMappingsBecomeChoicesAndWritesRequireReadback() {
        val read = discover()
        val change = SettingChange.Choice(row, "play_pause")
        val binding = reply(read, read.body + action("media.next"))
        assertFalse(controls.receive(binding.copy(tag = 101)))
        assertNull(controls.change(change))
        assertTrue(controls.receive(binding))
        assertEquals(SettingTab.CONTROLS, controls.groups.single().tab)
        assertEquals(Setting.Information(row, "track_forward"), controls.groups.single().settings.single())
        assertNull(controls.change(change))
        enabled = true
        assertNull(controls.change(SettingChange.Choice(row, "volume_up")))
        assertNull(controls.change(SettingChange.Choice(row, "track_forward")))
        assertNull(controls.change(SettingChange.Choice(row, "device.reset")))
        assertNull(controls.change(SettingChange.Choice("bose_qce_right_double", "play_pause")))
        val choice = controls.groups.single().settings.single() as Setting.Choice
        assertEquals(listOf("play_pause", "track_forward"), choice.options)
        val write = controls.change(change)!!.single()
        assertEquals(3 to 3, write.service to write.method)
        assertTrue(controls.allowed(write))
        assertFalse(controls.allowed(write.copy()))
        assertNull(controls.change(change))
        val fields = BragiProto.parse(write.body)!!
        assertEquals("left", fields.field(1)?.text())
        assertEquals("power.click2", fields.field(2)?.text())
        assertEquals("media.play_pause", fields.field(3)?.message()?.single()?.text())
        controls.sent(write)
        assertFalse(controls.allowed(write))
        assertTrue(controls.receive(reply(write, byteArrayOf())))
        assertEquals(Setting.Information(row, "track_forward"), controls.groups.single().settings.single())
        val check = controls.takeReadBacks().single()
        controls.sent(check)
        assertTrue(controls.receive(reply(check, check.body + action("media.play_pause"))))
        assertEquals("play_pause", (controls.groups.single().settings.single() as Setting.Choice).value)
        assertTrue(controls.change(SettingChange.Choice(row, "track_forward"))!!.isNotEmpty())
    }

    @Test
    fun unsolicitedDefaultMapperIsIgnoredWithoutLoggingDeviceData() {
        val read = discover()
        enabled = true
        val body = BragiProto.text(1, "left") + BragiProto.unsigned(2, 0uL) + BragiProto.text(3, "power.click2") +
            BragiProto.bytes(4, BragiProto.text(1, "volume.down") + BragiProto.text(2, "private")) + BragiProto.text(6, "secret")
        assertTrue(controls.receive(reply(read, body)))
        val d = controls.diagnostic
        assertTrue(d.contains("bindings=0 editable=0 unknown=1"), d)
        assertFalse(d.contains("volume") || d.contains("left") || d.contains("click"))
        assertFalse(d.contains("secret") || d.contains("private"))
        assertNull(controls.change(SettingChange.Choice(row, "play_pause")))
    }

    @Test
    fun missingMapperIsRejectedOnUserRead() {
        val read = discover()
        val body = BragiProto.text(1, "left") + BragiProto.text(3, "power.click2")
        assertTrue(controls.receive(reply(read, body)))
        assertTrue(controls.diagnostic.contains("unknown=1"))
        assertTrue(controls.takeOutbox().isEmpty())
        assertTrue(controls.groups.isEmpty())
    }

    @Test
    fun emptyUserMappingReadsFactoryOnceAcceptsOmittedZeroAndAllowsAnOverride() {
        val read = discover()
        enabled = true
        assertTrue(controls.receive(reply(read, read.body)))
        val factory = controls.takeOutbox().single()
        assertEquals(3 to 2, factory.service to factory.method)
        assertEquals(0, BragiProto.parse(factory.body)!!.field(2)?.int())
        controls.sent(factory)
        val body = BragiProto.text(1, "left") + BragiProto.text(3, "power.click2") + action("media.play_pause")
        assertTrue(controls.receive(reply(factory, body)))
        assertTrue(controls.takeOutbox().isEmpty())
        assertEquals("play_pause", (controls.groups.single().settings.single() as Setting.Choice).value)
        val write = controls.change(SettingChange.Choice(row, "track_forward"))!!.single()
        assertEquals(3 to 3, write.service to write.method)
        assertEquals("media.next", BragiProto.parse(write.body)!!.field(3)?.message()?.single()?.text())
    }

    @Test
    fun emptyFactoryReplyDoesNotRepeatDiscovery() {
        val read = discover()
        assertTrue(controls.receive(reply(read, read.body)))
        val factory = controls.takeOutbox().single()
        controls.sent(factory)
        assertTrue(controls.receive(reply(factory, factory.body)))
        assertTrue(controls.takeOutbox().isEmpty())
        assertTrue(controls.groups.isEmpty())
    }

    @Test
    fun allEightQuietComfortGesturesCanBeReassignedAndRestoredWithoutLosingCompanions() {
        data class Gesture(
            val side: String, val gesture: String, val key: String, val option: String, val original: String,
            val companion: String? = null, val factory: Boolean = true,
        ) {
            val row = "bose_qce_${side}_$key"
            val ekg = "power.$gesture"
        }
        val examples = listOf(
            Gesture("left", "click", "single", "play_pause", "media.play_pause", "telephony.take"),
            Gesture("left", "click2", "double", "volume_down", "volume.down", "telephony.reject_end", false),
            Gesture("left", "click3", "triple", "track_back", "media.prev"),
            Gesture("left", "hold_up", "hold", "noise_cycle", "ancat.toggle"),
            Gesture("right", "click", "single", "play_pause", "media.play_pause", "telephony.take"),
            Gesture("right", "click2", "double", "volume_up", "volume.up", "telephony.reject_end", false),
            Gesture("right", "click3", "triple", "track_forward", "media.next", "device.app_launch", false),
            Gesture("right", "hold_up", "hold", "noise_cycle", "ancat.toggle"),
        )
        val info = controls.start().single()
        controls.sent(info)
        var features = item(1, "left") + item(1, "right") + item(2, "power", 1)
        for (name in examples.map { it.gesture }.distinct()) features += item(3, name, 1)
        val advertised = examples.flatMap { listOfNotNull(it.original, it.companion) }.distinct()
        for (name in advertised) features += item(5, name)
        assertTrue(controls.receive(reply(info, features)))
        enabled = true

        fun Gesture.mapping(primary: String) = (companion?.let { action(it) } ?: byteArrayOf()) + action(primary)
        for ((mapper, count) in listOf(1 to 8, 0 to 5)) {
            val batch = controls.takeOutbox()
            assertEquals(count, batch.size)
            batch.forEach { controls.sent(it) }
            for (read in batch.reversed()) {
                val fields = BragiProto.parse(read.body)!!
                assertEquals(mapper, fields.field(2)?.int())
                val entry = examples.single { it.side == fields.field(1)?.text() && it.ekg == fields.field(3)?.text() }
                if (mapper == 0) assertTrue(entry.factory)
                val actions = if (mapper == 1 && entry.factory) byteArrayOf() else entry.mapping(entry.original)
                assertTrue(controls.receive(reply(read, read.body + actions)))
            }
        }
        assertTrue(controls.takeOutbox().isEmpty())
        assertTrue(controls.diagnostic.contains("bindings=8 editable=8 unknown=0 companions=5"))
        fun choices() = controls.groups.flatMap { it.settings }.map { it as Setting.Choice }.associateBy { it.key }
        assertEquals(examples.associate { it.row to it.option }, choices().mapValues { it.value.value })
        for (entry in examples) {
            val replacement = if (entry.option == "play_pause") "noise_cycle" to "ancat.toggle" else "play_pause" to "media.play_pause"
            for ((option, primary) in listOf(replacement, entry.option to entry.original)) {
                val write = controls.change(SettingChange.Choice(entry.row, option))!!.single()
                assertEquals(3 to 3, write.service to write.method)
                val fields = BragiProto.parse(write.body)!!
                assertEquals(entry.side, fields.field(1)?.text())
                assertEquals(entry.ekg, fields.field(2)?.text())
                val parts = fields.fields(3)
                assertEquals(listOfNotNull(entry.companion, primary), parts.map { it.message()?.single()?.text() })
                entry.companion?.let { assertTrue(parts.first().data.contentEquals(BragiProto.text(1, it))) }
                controls.sent(write)
                assertTrue(controls.receive(reply(write, byteArrayOf())))
                val read = controls.takeReadBacks().single()
                assertEquals(1, BragiProto.parse(read.body)!!.field(2)?.int())
                controls.sent(read)
                assertTrue(controls.receive(reply(read, read.body + entry.mapping(primary))))
                assertEquals(option, choices().getValue(entry.row).value)
                assertTrue(controls.diagnostic.contains(if (entry.companion == null) "check=none" else "check=ok"))
                assertTrue(controls.takeOutbox().isEmpty())
            }
        }
    }

    @Test
    fun companionAfterPrimaryKeepsItsPositionAndMissingCompanionDisablesFurtherEdits() {
        val read = discover()
        enabled = true
        assertTrue(controls.receive(reply(read, read.body + action("media.next") + action("telephony.reject_end"))))
        val write = controls.change(SettingChange.Choice(row, "play_pause"))!!.single()
        val parts = BragiProto.parse(write.body)!!.fields(3)
        assertEquals(listOf("media.play_pause", "telephony.reject_end"), parts.map { it.message()?.single()?.text() })
        controls.sent(write)
        val check = controls.takeReadBacks().single()
        controls.sent(check)
        assertTrue(controls.receive(reply(check, check.body + action("media.play_pause"))))
        assertTrue(controls.diagnostic.contains("check=failed"))
        assertTrue(controls.groups.isEmpty())
        assertNull(controls.change(SettingChange.Choice(row, "track_forward")))
    }

    @Test
    fun evenAdvertisedCompanionsMustBeRecognized() {
        val read = discover()
        enabled = true
        assertTrue(controls.receive(reply(read, read.body + action("media.next") + action("call.unverified"))))
        assertFalse(controls.diagnostic.contains("call.unverified"))
        assertTrue(controls.groups.isEmpty())
        assertNull(controls.change(SettingChange.Choice(row, "play_pause")))
    }

    @Test
    fun multiActionMappingAndUnrecognizedActionsNeverGetOverwritten() {
        val read = discover()
        enabled = true
        assertTrue(controls.receive(reply(read, read.body + action("media.next") + action("private.variant"))))
        assertTrue(controls.groups.isEmpty())
        assertNull(controls.change(SettingChange.Choice(row, "play_pause")))
        assertFalse(controls.diagnostic.contains("private"))
    }

    @Test
    fun accessDenialOrTimeoutLeavesNoPendingOperations() {
        val info = controls.start().single()
        controls.sent(info)
        assertTrue(controls.receive(info.copy(type = SkullcandyRpc.STATUS, body = byteArrayOf(41))))
        assertTrue(controls.groups.isEmpty())
        assertTrue(controls.takeOutbox().isEmpty())
        assertFalse(controls.receive(reply(info, item(1, "left"))))
        assertTrue(controls.diagnostic.contains("41"))
        val other = BoseQceControls({ nextTag++ }) { true }
        val timed = other.start().single()
        other.sent(timed)
        assertTrue(other.unanswered(timed))
        assertFalse(other.receive(reply(timed, item(1, "left"))))
        assertTrue(other.groups.isEmpty())
    }
}
