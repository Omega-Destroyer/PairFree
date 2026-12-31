package io.github.omegadestroyer.pairfree.protocol.bose

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.bose.BoseQceWire as Q
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BosRpc
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiField
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiProto
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiRpc
import io.github.omegadestroyer.pairfree.protocol.skullcandy.RpcButtons
import io.github.omegadestroyer.pairfree.protocol.skullcandy.SkullcandyRpc
import io.github.omegadestroyer.pairfree.protocol.skullcandy.fields

/**
 * Bose QCE shortcuts. Discover supported keys and gestures before reading their user mappings.
 * Only unambiguous, argument-free bindings can be changed. A factory binding is overridden
 * by an explicit user mapping. Paired call and app actions stay in their original position.
 * The action service is optional and its errors stay separate from hearing and battery.
 */
internal class BoseQceControls(private val tag: () -> Int, private val canWrite: () -> Boolean) {
    private data class Slot(val config: String, val control: String, val gesture: String, val short: String) {
        val key = "bose_qce_${config.lowercase()}_$short"
        val ekg = "$control.$gesture"
    }

    private class Request(val rpc: BragiRpc, val slot: Slot?, val factory: Boolean) {
        val expected = rpc.body.copyOf()
        var sent = false
    }

    private class Binding(val option: String, val index: Int, val actions: List<BragiField>) {
        fun sameCompanions(other: Binding): Boolean =
            index == other.index && actions.size == other.actions.size &&
                actions.indices.all { it == index || actions[it].data.contentEquals(other.actions[it].data) }
    }

    private val requests = mutableMapOf<Int, Request>()
    private val outbox = mutableListOf<BragiRpc>()
    private val readBacks = mutableListOf<BragiRpc>()
    private val configs = linkedSetOf<String>()
    private val controls = linkedSetOf<String>()
    private val gestures = linkedSetOf<String>()
    private val actions = linkedSetOf<String>()
    private val catalog = linkedSetOf<String>()
    private val asked = mutableSetOf<Slot>()
    private val bindings = mutableMapOf<Slot, Binding>()
    private var companionCheck = "idle"
    private var pending: Slot? = null
    private var blocked = false
    private var started = false
    private var result = "idle"
    private var records = 0
    private var unknownBindings = 0

    private fun editable(binding: Binding) =
        !blocked && pending == null && canWrite() && actions.size > 1 && binding.option in actions

    /** Counts and result codes only. */
    val diagnostic: String
        get() = "buttons=$result info=$records asked=${asked.size} bindings=${bindings.size} " +
            "editable=${bindings.values.count(::editable)} unknown=$unknownBindings " +
            "companions=${bindings.values.count { it.actions.size == 2 }} check=$companionCheck"

    val groups: List<SettingGroup>
        get() {
            if (blocked) return emptyList()
            val options = ACTIONS.keys.filter { it in actions }
            return listOf("left", "right").mapNotNull { side ->
                val rows = GESTURES.keys.mapNotNull gestureRow@{ gesture ->
                    val entry = bindings.entries.singleOrNull { (slot, _) ->
                        slot.config.equals(side, ignoreCase = true) && slot.short == gesture
                    } ?: return@gestureRow null
                    val (slot, binding) = entry
                    if (editable(binding)) {
                        Setting.Choice(slot.key, binding.option, options)
                    } else Setting.Information(slot.key, binding.option)
                }
                if (rows.isEmpty()) null else SettingGroup("bose_qce_$side", SettingTab.CONTROLS, rows)
            }
        }

    private fun request(method: Int, slot: Slot? = null, body: ByteArray = byteArrayOf(), factory: Boolean = false): BragiRpc {
        val rpc = BragiRpc(SkullcandyRpc.REQUEST, BosRpc.BUTTONS, method, tag(), body)
        requests[rpc.tag] = Request(rpc, slot, factory)
        return rpc
    }

    fun start(): List<BragiRpc> {
        if (started) return emptyList()
        started = true
        result = "discovery"
        return listOf(request(BosRpc.BUTTON_INFO_V2))
    }

    fun owns(rpc: BragiRpc): Boolean = rpc.service == BosRpc.BUTTONS

    fun allowed(rpc: BragiRpc): Boolean {
        val req = requests[rpc.tag] ?: return false
        return !blocked && req.rpc === rpc && !req.sent && BosRpc.isAllowed(rpc) &&
            req.expected.contentEquals(rpc.body) &&
            (rpc.method != BosRpc.BUTTON_SET_ACTION || (canWrite() && pending == req.slot))
    }

    fun sent(rpc: BragiRpc) {
        require(allowed(rpc))
        requests.getValue(rpc.tag).sent = true
    }

    fun takeOutbox(): List<BragiRpc> = outbox.toList().also { outbox.clear() }
    fun takeReadBacks(): List<BragiRpc> = readBacks.toList().also { readBacks.clear() }

    private fun disable() {
        blocked = true
        requests.clear()
        outbox.clear()
        readBacks.clear()
        bindings.clear()
        pending = null
    }

    fun unanswered(rpc: BragiRpc): Boolean {
        val req = requests[rpc.tag]?.takeIf { it.rpc === rpc && it.sent } ?: return false
        requests.remove(rpc.tag)
        result = "${rpc.method}:timeout"
        if (rpc.method == BosRpc.BUTTON_INFO_V2) disable()
        if (rpc.method == BosRpc.BUTTON_GET_ACTION) req.slot?.let(::invalidate)
        return true
    }

    private fun invalidate(slot: Slot) {
        bindings.remove(slot)
        if (pending == slot) pending = null
    }

    /** Correlate each get_action separately. get_info_v2 can send many responses before its status. */
    fun receive(rpc: BragiRpc): Boolean {
        val req = requests[rpc.tag]?.takeIf { it.sent && rpc.matches(it.rpc) } ?: return false
        if (rpc.type == SkullcandyRpc.STATUS || rpc.type == SkullcandyRpc.ABORT) {
            requests.remove(rpc.tag)
            val status = if (rpc.type == SkullcandyRpc.STATUS) rpc.body.firstOrNull()?.toInt()?.and(255) else null
            result = "${rpc.method}:${status ?: "aborted"}"
            if (status == Q.ACCESS_DENIED || (rpc.method == BosRpc.BUTTON_INFO_V2 && status != SkullcandyRpc.SUCCESS)) {
                disable()
            } else if (rpc.method == BosRpc.BUTTON_GET_ACTION) {
                // A status without a corresponding action response cannot establish the binding.
                req.slot?.let(::invalidate)
            }
            return true
        }
        if (rpc.type != SkullcandyRpc.RESPONSE) return false
        val body = BragiProto.parse(rpc.body) ?: return false
        result = "${rpc.method}:reply"
        when (rpc.method) {
            BosRpc.BUTTON_INFO_V2 -> info(body)
            BosRpc.BUTTON_GET_ACTION -> {
                val slot = req.slot ?: return false
                requests.remove(rpc.tag)
                val previous = bindings[slot]?.takeIf { pending == slot }
                invalidate(slot)
                if (!matchesSlot(slot, body, req.factory)) {
                    unknownBindings++
                } else if (previous == null && !req.factory && body.fields(Q.BUTTON_GET_ACTIONS).isEmpty()) {
                    // No user override. Ask for the factory assignment once, never synthesize one.
                    outbox += read(slot, factory = true)
                } else {
                    val action = binding(body.fields(Q.BUTTON_GET_ACTIONS))
                    if (action == null || (previous != null && !previous.sameCompanions(action))) {
                        unknownBindings++
                        if (previous != null) companionCheck = "failed"
                    } else {
                        bindings[slot] = action
                        if (previous != null) companionCheck = if (action.actions.size == 2) "ok" else "none"
                    }
                }
            }
            BosRpc.BUTTON_SET_ACTION -> requests.remove(rpc.tag) // Only a subsequent read can publish the change.
        }
        return true
    }

    private fun List<BragiField>.one(id: Int): BragiField? = fields(id).singleOrNull()

    private fun info(body: List<BragiField>) {
        for (record in body.fields(Q.BUTTON_INFO_RECORD)) {
            val feature = record.message()?.singleOrNull() ?: continue
            val details = feature.message() ?: continue
            val name = details.one(Q.BUTTON_NAME)?.text() ?: continue
            records++
            val type = details.one(Q.BUTTON_CONTROL_TYPE)?.unsigned()
            val button = type == Q.BUTTON_TYPE.toULong()
            when (feature.number) {
                Q.BUTTON_INFO_CONFIG -> if (name == "left" || name == "right") configs += name
                Q.BUTTON_INFO_CONTROL -> if (button && name == "power") controls += name
                Q.BUTTON_INFO_GESTURE -> if (button && name in GESTURES.values) gestures += name
                Q.BUTTON_INFO_ACTION -> {
                    if (name in ACTIONS.values || name in COMPANIONS) catalog += name
                    ACTIONS.entries.singleOrNull { it.value == name }?.let { actions += it.key }
                }
            }
        }
        val control = controls.singleOrNull() ?: return
        for (config in configs) for ((short, gesture) in GESTURES) {
            if (gesture !in gestures) continue
            val slot = Slot(config, control, gesture, short)
            if (asked.add(slot)) outbox += read(slot)
        }
    }

    private fun read(slot: Slot, factory: Boolean = false): BragiRpc = request(
        BosRpc.BUTTON_GET_ACTION, slot, BragiProto.text(Q.BUTTON_CONFIG, slot.config) +
            BragiProto.unsigned(Q.BUTTON_GET_MAPPER, if (factory) 0uL else Q.BUTTON_USER_MAPPER.toULong()) +
            BragiProto.text(Q.BUTTON_GET_KEY, slot.ekg), factory,
    )

    private fun matchesSlot(slot: Slot, fields: List<BragiField>, factory: Boolean): Boolean {
        if (fields.one(Q.BUTTON_CONFIG)?.text() != slot.config || fields.one(Q.BUTTON_GET_KEY)?.text() != slot.ekg) return false
        val mapper = fields.fields(Q.BUTTON_GET_MAPPER)
        if (mapper.isEmpty()) return factory // protobuf omits the zero enum value
        return mapper.singleOrNull()?.unsigned() == if (factory) 0uL else Q.BUTTON_USER_MAPPER.toULong()
    }

    private fun binding(parts: List<BragiField>): Binding? {
        if (parts.size !in 1..2) return null
        val tokens = parts.map { part ->
            val field = part.message()?.singleOrNull()?.takeIf { it.number == Q.BUTTON_ACTION_NAME } ?: return null
            field.text()?.takeIf { it in catalog } ?: return null
        }
        val index = tokens.indices.singleOrNull { tokens[it] in ACTIONS.values } ?: return null
        val option = ACTIONS.entries.single { it.value == tokens[index] }.key
        if (tokens.size == 2 && tokens[1 - index] !in COMPANIONS) return null
        return Binding(option, index, parts)
    }

    fun change(change: SettingChange): List<BragiRpc>? {
        if (change !is SettingChange.Choice) return null
        val (slot, current) = bindings.entries.singleOrNull { it.key.key == change.key } ?: return null
        if (!editable(current) || change.option !in actions || current.option == change.option) return null
        val action = ACTIONS[change.option] ?: return null
        var body = BragiProto.text(Q.BUTTON_CONFIG, slot.config) + BragiProto.text(Q.BUTTON_SET_KEY, slot.ekg)
        for ((index, entry) in current.actions.withIndex()) {
            val nested = if (index == current.index) BragiProto.text(Q.BUTTON_ACTION_NAME, action) else entry.data
            body += BragiProto.bytes(Q.BUTTON_SET_ACTIONS, nested)
        }
        pending = slot
        companionCheck = "unverified"
        val write = request(BosRpc.BUTTON_SET_ACTION, slot, body)
        readBacks += read(slot)
        return listOf(write)
    }

    private companion object {
        // Observed in Bose QCE mappings. Preserve these byte-for-byte, never offer them as choices.
        val COMPANIONS = setOf("telephony.take", "telephony.reject_end", "device.app_launch")
        // Use only the portable, argument-free subset of Bragi actions, and only if listed by this pair.
        val ACTIONS = RpcButtons.ACTIONS.filterKeys {
            it in setOf("play_pause", "track_forward", "track_back", "volume_up", "volume_down", "voice_assistant", "none")
        } + ("noise_cycle" to "ancat.toggle")
        val GESTURES = RpcButtons.GESTURES.toMap()
    }
}
