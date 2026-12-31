package io.github.omegadestroyer.pairfree.protocol.bose

import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.bose.BoseQceWire as Q
import io.github.omegadestroyer.pairfree.protocol.jbl.JblAirohaEq
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceChip
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser

/**
 * The Bose QC Earbuds (2024) AB1585 EQ channel, opened only after RPC identification.
 * Read the Airoha music path and its group table once. Only the five existing factory
 * groups can be selected. Never read or write user curves, create groups or save data.
 */
public class BoseQceEq(private val allowWrites: Boolean = false) : SessionTalk<RacePacket>() {
    public companion object {
        public const val PRESET: String = "bose_qce_preset"
        private val presets = mapOf(
            Q.EQ_FLAT to "flat", Q.EQ_BASS_BOOST to "bass_boost", Q.EQ_BASS_REDUCER to "bass_reducer",
            Q.EQ_TREBLE_BOOST to "treble_boost", Q.EQ_TREBLE_REDUCER to "treble_reducer",
        )
    }

    override val pacing: Pacing = Pacing(replyMs = 1800, gapMs = 150, pollMs = 0)
    override val state: EarbudState = EarbudState()
    private val parser = RaceParser()
    private val reader = JblAirohaEq.readBack(RaceChip.AB158X, true, null, strictReadPaths = true)
    private var stage = "new"
    private var group: Int? = null
    private var queued: RacePacket? = null
    private var waiting: RacePacket? = null
    private var outbox: RacePacket? = null

    public val canWrite: Boolean get() = allowWrites && group?.let { it in presets } == true
    public val diagnostic: String
        get() = "step=$stage group=${group ?: "?"} presets=${reader.presetGroups} custom=${reader.customGroups} canWrite=$canWrite"

    override val groups: List<SettingGroup>
        get() {
            if (!canWrite) return emptyList()
            val row = Setting.Choice(PRESET, group?.let { presets[it] }, presets.values.toList())
            return listOf(SettingGroup("bose_qce_eq", SettingTab.SOUND, listOf(row)))
        }

    override fun describe(message: RacePacket): String = "Bose QCE EQ $stage"

    // Keep the expected payload separate from the mutable bytes passed to callers.
    private fun copy(p: RacePacket): RacePacket = RacePacket(p.id, p.payload.copyOf(), p.type)

    override fun start(): List<RacePacket> {
        if (stage != "new") return emptyList()
        val first = reader.start().single()
        stage = "path"
        queued = first
        return listOf(copy(first))
    }

    override fun change(change: SettingChange): List<RacePacket>? {
        if (change !is SettingChange.Choice || change.key != PRESET || !canWrite || stage != "ready") return null
        val target = presets.entries.singleOrNull { it.value == change.option }?.key ?: return null
        if (target == group) return null
        val request = RacePacket.of(JblRace.MMI_SET, 0, 0, target)
        stage = "select"
        queued = request
        return listOf(copy(request))
    }

    override fun takeOutbox(): List<RacePacket> = listOfNotNull(outbox?.let(::copy)).also { outbox = null }

    override fun allowed(message: RacePacket): Boolean =
        waiting == null && message == queued && message.type == JblRace.TYPE_COMMAND && when (message.id) {
            JblRace.NV_READ -> stage == "path" || stage == "subset"
            JblRace.MMI_GET -> stage == "group" && message == RacePacket.mmiGet(0)
            JblRace.MMI_SET -> stage == "select" && canWrite
            else -> false
        }

    override fun bytes(message: RacePacket): ByteArray {
        require(allowed(message))
        waiting = message
        queued = null
        return message.bytes()
    }

    override fun answers(sent: RacePacket, got: Any): Boolean = sent === got

    override fun unanswered(sent: RacePacket): Boolean {
        if (sent !== waiting) return false
        waiting = null
        if (sent.id == JblRace.MMI_SET) readGroup() else {
            group = null
            stage += "-timeout"
        }
        return true
    }

    override fun feed(bytes: ByteArray): Fed {
        for (reply in parser.feed(bytes)) {
            val sent = waiting ?: continue
            if (reply.id != sent.id || reply.type !in listOf(JblRace.TYPE_RESPONSE, JblRace.TYPE_INDICATION)) continue
            if (reply.id != JblRace.NV_READ && reply.module != 0) continue
            waiting = null
            when (reply.id) {
                JblRace.NV_READ -> if (!advance(reply)) stage += "-invalid"
                // An acknowledgement alone is never proof of a change. Also refresh on rejection or timeout.
                JblRace.MMI_SET -> readGroup()
                JblRace.MMI_GET -> {
                    group = reply.data.singleOrNull()?.toInt()?.takeIf { reply.status == 0 && (it in presets || it == Q.EQ_CUSTOM) }
                    stage = if (group == null) "group-invalid" else "ready"
                }
            }
            return Fed(true, listOf(sent))
        }
        return Fed(false)
    }

    private fun readGroup() {
        stage = "group"
        queued = RacePacket.mmiGet(0)
        outbox = queued
    }

    private fun advance(reply: RacePacket): Boolean {
        val data = reply.data
        if (data.size !in 6..JblRace.PEQ_READ_LENGTH ||
            reply.payload.size != data.size + 2 || u16(reply.payload, 0) != data.size) return false
        var next: RacePacket? = null
        if (!reader.receive(reply) { next = it } || reader.failed) return false
        if (stage == "path") {
            val count = u16(data, 0)
            if (count !in 1..(data.size - 2) / 4) return false
            val music = (0 until count).singleOrNull { u16(data, 2 + it * 4) == 0 } ?: return false
            val key = u16(data, 4 + music * 4)
            if (key !in JblRace.PEQ_GROUP_BASE_V3 until JblRace.PEQ_COEF_BASE_V3 ||
                next != RacePacket.nvRead(key, JblRace.PEQ_READ_LENGTH)) return false
            stage = "subset"
            queued = next
            outbox = next
        } else {
            // The custom group is deliberately excluded, even when selected in the Bose app.
            if (!completeSubset(data) || reader.customGroups != mapOf(Q.EQ_CUSTOM_ID to Q.EQ_CUSTOM) ||
                presets.keys.any { reader.presetGroups[it] != it } || next != RacePacket.mmiGet(0)) return false
            readGroup()
        }
        return true
    }

    // The shared reader accepts partial records. A writable session requires every declared entry.
    private fun completeSubset(data: ByteArray): Boolean {
        val entries = presets.size + 1
        if (u16(data, 0) != entries) return false
        var at = 2
        repeat(entries) {
            if (at + 2 > data.size) return false
            val count = u16(data, at)
            if (count == 0) return false
            at += 2 + count * 4
        }
        return at <= data.size && (at until data.size).all { data[it].toInt() == 0 }
    }

    private fun u16(data: ByteArray, at: Int): Int = (data[at].toInt() and 255) or ((data[at + 1].toInt() and 255) shl 8)
}
