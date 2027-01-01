package io.github.omegadestroyer.pairfree.protocol.denon

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.denon.DenonPerlControls.Edit
import io.github.omegadestroyer.pairfree.protocol.denon.DenonPerlControls.Field
import io.github.omegadestroyer.pairfree.protocol.sennheiser.Gaia3Packet
import kotlin.io.encoding.Base64
import kotlin.uuid.Uuid

/** Optional authenticated part of [DenonSession]. One request at a time: encrypted replies carry no inner command ID. */
internal class DenonPerlSession(private val pro: Boolean, private val hasEq: Boolean, private val newNonce: () -> ByteArray) {
    private enum class Step {
        CHALLENGE, VALIDATE, MODE, PROFILE, READ, SAVE, GET, CHECK, SET, VERIFY, PAIR,
        SLOT_INFO, NEUTRAL_PROFILE, CHECK_SLOT, CHECK_MODE, CHECK_PROFILE, SWITCH, VERIFY_MODE, VERIFY_PROFILE,
        REMOTES, DELETE, VERIFY_DELETE,
    }
    private enum class Status { LOCKED, INVALID, CHECKING, REJECTED, LOADING, READY, SAVING, FAILED, TIMEOUT }

    private class Request(
        val step: Step, val id: String, val field: Field?, val change: SettingChange?, val edit: Edit?, val value: Int = -1,
    ) {
        var sent = false
        val optional get() = step == Step.GET || step == Step.SLOT_INFO || step == Step.NEUTRAL_PROFILE ||
            step == Step.REMOTES || step == Step.VERIFY_DELETE
        val command = when (step) {
            Step.CHALLENGE -> DenonCommands.CHALLENGE
            Step.VALIDATE -> DenonCommands.VALIDATE
            else -> DenonCommands.ENCRYPTED
        }
        fun matches(word: Int): Boolean {
            val reply = if (command == DenonCommands.ENCRYPTED) DenonCommands.ENCRYPTED_REPLY else command
            val ack = DenonWire.ACK or denonCommand(reply).get
            // Firmware 450215 sets bit 13 on the authenticated save acknowledgement.
            val write = step == Step.SAVE || step == Step.SET || step == Step.PAIR || step == Step.SWITCH || step == Step.DELETE
            return sent && (word == ack || (write && word == (ack or DenonWire.SAVE_ACK_FLAG)))
        }
    }

    private var status = Status.LOCKED
    private var key = byteArrayOf()
    private var nonce = byteArrayOf()
    private var challenge = byteArrayOf()
    private var encCtr = 2L
    private var decCtr = 2L
    private var sequence = 0L
    private var request: Request? = null
    private var outbox: String? = null
    private var refresh = false
    private var slot = -1
    private var controls: DenonPerlControls? = null
    private var pairRequested = false
    private var noiseRequested: Int? = null
    val noiseMode: Int? get() = controls?.noiseMode

    /** Told the key, as hex, once the earbuds have proved it, and "" when the user forgets it. */
    var keep: (String) -> Unit = {}

    /** Starts with a key the user typed on an earlier connection. Nothing happens unless it is one. */
    fun restore(text: String) {
        if (key.isNotEmpty()) return
        key = parseKey(text) ?: return
        status = Status.CHECKING
        schedule(Step.CHALLENGE)
    }
    // The EQ uses slot 3 in neutral mode. The selected hearing profile is a separate value.
    private var selected: Int? = null
    private val occupied = mutableListOf<Boolean>()
    private val names = mutableListOf<String>()
    // Null until read. The app shows who else is connected beside the setting for Multi-point.
    private var remotes: List<String>? = null
    private var deleting: Int? = null
    private val busy get() = switching != null || deleting != null
    private var switching: Switch? = null
    private class Switch(val profile: Int, val neutral: Boolean) {
        var checkAgain = false
        var repeated = false
    }
    private val neutral get() = slot == DenonWire.PRO_EQ_GENERIC
    private val canSwitch get() = occupied.size == DenonWire.PRO_EQ_GENERIC && occupied.getOrNull(selected ?: -1) == true
    private val choices get() = occupied.indices.filter { occupied[it] }.map { "profile_${it + 1}" }
    private var desired: DenonProEq.Curve? = null
    private var writing: DenonProEq.Curve? = null
    var eq: DenonProEq? = null
        private set
    // This profile's curve has a layout PairFree does not know: leave the editor out, keep the other settings.
    private var eqUnknown = false

    val groups: List<SettingGroup> get() = listOf(access) + controls?.groups.orEmpty() + hostGroup

    private val hostGroup: List<SettingGroup>
        get() = remotes?.takeIf { it.isNotEmpty() }?.let {
            listOf(SettingGroup("denon_hosts_group", SettingTab.DEVICE, listOf(Setting.Information("denon_hosts", it.joinToString("\n")))))
        }.orEmpty()

    private val access: SettingGroup
        get() = SettingGroup("denon_pro_eq", SettingTab.SOUND, buildList {
            add(Setting.Information("denon_eq_status", status.name.lowercase()))
            if (key.isEmpty()) {
                add(Setting.Text("denon_key", "", 64, secret = true))
            } else {
                if (slot >= 0) {
                    val label = if (neutral) "neutral" else "profile_${slot + 1}"
                    if (canSwitch && !neutral && choices.size > 1) add(Setting.Choice("denon_profile", label, choices))
                    else add(Setting.Information("denon_eq_profile", label))
                    if (canSwitch) add(Setting.Toggle("denon_personalised", !neutral))
                    val listed = occupied.indices.filter { occupied[it] && names.getOrNull(it)?.isNotEmpty() == true }
                    if (listed.isNotEmpty()) {
                        add(Setting.Information("denon_profiles", listed.joinToString("\n") { "${it + 1}: ${names[it]}" }))
                    }
                    // Denon Headphones refuses to delete the selected profile, so only the others are offered.
                    if (canSwitch) occupied.indices.filter { occupied[it] && it != selected }
                        .forEach { add(Setting.Action("denon_delete_profile_${it + 1}")) }
                }
                desired?.let { add(Setting.Toggle("denon_eq", it.enabled)) }
                add(Setting.Action("denon_key_remove"))
            }
        }, eqSetup = true)

    fun change(change: SettingChange): List<String>? = when {
        change is SettingChange.Choice && change.key == "denon_key" && key.isEmpty() -> {
            val input = parseKey(change.option.trim())
            if (input == null) {
                status = Status.INVALID
            } else {
                key = input
                status = Status.CHECKING
                schedule(Step.CHALLENGE)
            }
            takeOutbox()
        }
        change is SettingChange.Press && change.key == "denon_key_remove" && key.isNotEmpty() -> {
            clear()
            keep("")
            emptyList()
        }
        busy -> null
        change is SettingChange.Press && change.key.startsWith("denon_delete_profile_") && status == Status.READY && canSwitch -> {
            val target = occupied.indices.firstOrNull { occupied[it] && change.key == "denon_delete_profile_${it + 1}" } ?: return null
            if (target == selected) return null
            deleting = target
            startEdits()
        }
        change is SettingChange.Toggle && change.key == "denon_eq" -> desired?.let { edit(it.copy(enabled = change.on)) }
        change == SettingChange.Press("denon_pair") && status == Status.READY && !pairRequested -> {
            pairRequested = true
            startEdits()
        }
        change is SettingChange.Choice && change.key == "denon_profile" && status == Status.READY && canSwitch && !neutral -> {
            val target = occupied.indices.firstOrNull { occupied[it] && change.option == "profile_${it + 1}" } ?: return null
            if (target == selected) return null
            switching = Switch(target, neutral = false)
            startEdits()
        }
        change is SettingChange.Toggle && change.key == "denon_personalised" && status == Status.READY && canSwitch && change.on == neutral -> {
            switching = Switch(checkNotNull(selected), neutral = !change.on)
            startEdits()
        }
        controls?.enqueue(change) == true -> startEdits()
        else -> null
    }

    private fun startEdits(): List<String> {
        val pending = request
        if (pending != null && (!pending.optional || pending.sent)) return emptyList()
        advance()
        return takeOutbox()
    }

    fun setNoise(mode: Int): List<String>? {
        if (mode !in 0..2 || noiseMode == null || busy) return null
        noiseRequested = mode
        return startEdits()
    }

    fun eqMessages(frames: List<ByteArray>): List<String>? {
        if (busy) return null
        val gains = eq?.takeGains(frames) ?: return null
        return edit((desired ?: return null).copy(gains = gains))
    }

    private fun edit(curve: DenonProEq.Curve): List<String> {
        desired = curve
        // Coalesce drags and switch changes even while an earlier save is being checked.
        val pending = request
        if ((pending == null || (pending.optional && !pending.sent)) && curve != eq?.confirmed) {
            status = Status.SAVING
            schedule(Step.MODE)
        } else if (pending?.step == Step.SAVE && !pending.sent && curve == eq?.confirmed) {
            request = null
            outbox = null
            advance()
        } else return emptyList()
        return takeOutbox()
    }

    private fun schedule(step: Step, field: Field? = null, change: SettingChange? = null, edit: Edit? = null, value: Int = -1) {
        val id = "perl:${++sequence}"
        request = Request(step, id, field, change, edit, value)
        outbox = id
    }

    /** Edits take precedence over background reads. Never interleave the check, set and verification of one value. */
    private fun advance(profileChecked: Boolean = false) {
        val settings = checkNotNull(controls)
        if (desired != eq?.confirmed) {
            status = Status.SAVING
            schedule(Step.MODE)
            return
        }
        noiseRequested?.let { mode ->
            status = Status.SAVING
            if (profileChecked) {
                noiseRequested = null
                schedule(Step.CHECK, Field.ANC_ENABLED, value = mode)
            } else schedule(Step.MODE)
            return
        }
        while (settings.nextChange != null) {
            val change = checkNotNull(settings.nextChange)
            val edit = settings.edit(change)
            if (edit == null) {
                settings.pop()
                continue
            }
            status = Status.SAVING
            if (edit.field.perProfile && !profileChecked) schedule(Step.MODE)
            else schedule(Step.CHECK, edit.field, settings.pop())
            return
        }
        if (pairRequested) {
            status = Status.SAVING
            schedule(Step.PAIR)
            return
        }
        switching?.let {
            status = Status.SAVING
            schedule(Step.CHECK_SLOT, value = it.profile)
            return
        }
        deleting?.let {
            status = Status.SAVING
            schedule(Step.CHECK_SLOT, value = it)
            return
        }
        status = Status.READY
        val next = settings.nextRead
        when {
            next != null -> schedule(Step.GET, next)
            occupied.size < DenonWire.PRO_EQ_GENERIC -> schedule(Step.SLOT_INFO, value = occupied.size)
            neutral && selected == null && occupied.any { it } -> schedule(Step.NEUTRAL_PROFILE)
            remotes == null -> schedule(Step.REMOTES)
        }
    }

    fun takeOutbox(): List<String> = listOfNotNull(outbox).also { outbox = null }
    fun allowed(id: String): Boolean = request?.let { it.id == id && !it.sent } == true

    /** Firmware 450215 acknowledges Immersion before the DSP applies it; an immediate GET returns the old value. */
    fun delayBeforeMs(id: String): Long {
        val active = request ?: return 0
        if (active.id != id) return 0
        if (active.step == Step.VERIFY_MODE || active.step == Step.VERIFY_DELETE) return 600
        if (active.step != Step.VERIFY) return 0
        return when (active.field) {
            Field.IMMERSION, Field.SPATIAL, Field.ANC_ENABLED -> 600
            else -> 0
        }
    }

    /** Called only at transmission. Dropping or replacing a queued edit must never consume a counter. */
    fun packet(id: String): Gaia3Packet {
        require(allowed(id))
        val active = checkNotNull(request)
        active.sent = true
        val payload = when (active.step) {
            Step.CHALLENGE -> byteArrayOf()
            Step.VALIDATE -> {
                val (_, tag) = DenonPerlGcm.seal(key, j0(1, false), challenge, byteArrayOf())
                nonce + tag
            }
            Step.MODE, Step.CHECK_MODE, Step.VERIFY_MODE -> seal(denonCommand(DenonCommands.PERSONALISED).get)
            Step.PROFILE, Step.NEUTRAL_PROFILE, Step.CHECK_PROFILE, Step.VERIFY_PROFILE ->
                seal(denonCommand(DenonCommands.CURRENT_PROFILE).get)
            Step.SLOT_INFO, Step.CHECK_SLOT, Step.VERIFY_DELETE ->
                seal(denonCommand(DenonCommands.PROFILE_INFO).get, byteArrayOf(active.value.toByte()))
            Step.REMOTES -> seal(denonCommand(DenonCommands.REMOTE_NAMES).get)
            Step.DELETE -> seal(checkNotNull(denonCommand(DenonCommands.PROFILE_DELETE).set), byteArrayOf(active.value.toByte()))
            Step.SWITCH -> {
                val target = checkNotNull(switching)
                if (target.neutral != neutral) seal(denonCommand(DenonCommands.MODE_WRITE).get, byteArrayOf(if (target.neutral) 1 else 0))
                else seal(denonCommand(DenonCommands.PROFILE_WRITE).get, byteArrayOf(target.profile.toByte()))
            }
            Step.PAIR -> {
                val seconds = DenonWire.DISCOVERABLE_SECONDS
                seal(denonCommand(DenonCommands.DISCOVERABLE).get, byteArrayOf((seconds shr 8).toByte(), seconds.toByte()))
            }
            Step.READ -> seal(proEq.get, byteArrayOf(slot.toByte()))
            Step.SAVE -> {
                val curve = checkNotNull(desired)
                writing = curve
                seal(checkNotNull(proEq.set), byteArrayOf(slot.toByte()) + checkNotNull(eq).psKey(curve))
            }
            Step.GET, Step.CHECK, Step.VERIFY -> {
                val field = checkNotNull(active.field)
                seal(denonCommand(field.id).get, checkNotNull(controls).readParams(field))
            }
            Step.SET -> {
                val edit = checkNotNull(active.edit)
                seal(checkNotNull(denonCommand(edit.command).set), edit.payload)
            }
        }
        return Gaia3Packet(DenonWire.NURA, denonCommand(active.command).get, payload)
    }

    fun unanswered(id: String): Boolean {
        if (request?.id != id || request?.sent != true) return false
        clear(Status.TIMEOUT)
        return true
    }

    fun reply(word: Int, payload: ByteArray): String? {
        val active = request?.takeIf { it.matches(word) } ?: return null
        request = null
        val ok = payload.firstOrNull() == 0.toByte() && when (active.step) {
            Step.CHALLENGE -> {
                if (payload.size == 17) {
                    challenge = payload.copyOfRange(1, 17)
                    nonce = newNonce()
                    schedule(Step.VALIDATE)
                }
                payload.size == 17
            }
            Step.VALIDATE -> {
                val valid = payload.size == 17 && DenonPerlGcm.open(
                    key, j0(1, true), DEVICE_PROOF, byteArrayOf(), payload.copyOfRange(1, 17),
                ) != null
                if (valid) {
                    keep(key.toHexString())
                    status = Status.LOADING
                    schedule(Step.MODE)
                }
                valid
            }
            else -> encryptedReply(active, payload)
        }
        if (!ok) clear(if (status == Status.CHECKING) Status.REJECTED else Status.FAILED)
        return active.id
    }

    private fun encryptedReply(active: Request, payload: ByteArray): Boolean {
        if (payload.size !in 18..(18 + DenonProEq.SIZE)) return false
        val plain = DenonPerlGcm.open(
            key, j0(decCtr, true), byteArrayOf(), payload.copyOfRange(17, payload.size), payload.copyOfRange(1, 17),
        ) ?: return false
        decCtr += 1 + plain.size / 16
        if (decCtr >= COUNTER_LIMIT || encCtr >= COUNTER_LIMIT) return false
        val success = plain[0].toInt() == 0
        if (!success && !active.optional) return false
        if (refresh) {
            plain.fill(0)
            refresh = false
            schedule(Step.MODE)
            return true
        }
        if (active.step == Step.VERIFY_MODE || active.step == Step.VERIFY_PROFILE) {
            val target = checkNotNull(switching)
            if (target.checkAgain) {
                if (target.repeated) return false
                target.checkAgain = false
                target.repeated = true
                schedule(Step.VERIFY_MODE)
                return true
            }
        }
        if (active.step == Step.SLOT_INFO || active.step == Step.CHECK_SLOT || active.step == Step.VERIFY_DELETE) {
            // GetProfileName: the occupied flag, then the name in 32 bytes. The name is only shown on screen.
            val exists = success && plain.size == 34 && plain[1].toInt() == 1
            val name = if (exists) text(plain, 2, 32) else ""
            plain.fill(0)
            when (active.step) {
                Step.SLOT_INFO -> {
                    occupied.add(exists)
                    names.add(name)
                    advance()
                }
                Step.CHECK_SLOT -> {
                    if (!exists) return false
                    schedule(Step.CHECK_MODE)
                }
                else -> {
                    if (exists) return false
                    occupied[active.value] = false
                    names[active.value] = ""
                    deleting = null
                    advance()
                }
            }
            return true
        }
        val data = plain.copyOfRange(1, plain.size)
        when (active.step) {
            Step.MODE -> {
                val mode = data.singleOrNull()?.toInt() ?: return false
                when (mode) {
                    0 -> schedule(Step.PROFILE)
                    1 -> select(DenonWire.PRO_EQ_GENERIC)
                    else -> return false
                }
            }
            Step.PROFILE -> {
                val profile = data.singleOrNull()?.toInt() ?: return false
                if (profile !in 0 until DenonWire.PRO_EQ_GENERIC) return false
                select(profile)
            }
            Step.READ -> {
                val previous = eq
                if (previous == null) {
                    val read = DenonProEq.parse(data)
                    eq = read
                    desired = read?.initial
                    eqUnknown = read == null
                } else {
                    // Check the complete PS key, including the filter definitions we left untouched.
                    val written = writing ?: return false
                    if (!data.contentEquals(previous.psKey(written))) return false
                    previous.confirmed = written
                    writing = null
                }
                advance()
            }
            Step.SAVE -> {
                if (data.isNotEmpty()) return false
                schedule(Step.READ)
            }
            Step.PAIR -> {
                if (data.isNotEmpty()) return false
                pairRequested = false
                advance()
            }
            Step.NEUTRAL_PROFILE -> {
                selected = data.singleOrNull()?.toInt()?.takeIf { success && it in occupied.indices } ?: -1
                advance()
            }
            Step.CHECK_MODE, Step.VERIFY_MODE -> {
                val verify = active.step == Step.VERIFY_MODE
                val expected = if (verify) checkNotNull(switching).neutral else neutral
                if (data.singleOrNull()?.toInt() != (if (expected) 1 else 0)) return false
                schedule(if (verify) Step.VERIFY_PROFILE else Step.CHECK_PROFILE)
            }
            Step.CHECK_PROFILE -> {
                if (data.singleOrNull()?.toInt() != selected) return false
                val target = deleting
                if (target == null) schedule(Step.SWITCH) else if (target != selected) schedule(Step.DELETE, value = target) else return false
            }
            Step.DELETE -> {
                if (data.isNotEmpty()) return false
                schedule(Step.VERIFY_DELETE, value = active.value)
            }
            Step.REMOTES -> {
                remotes = if (success) hostNames(data) else emptyList()
                advance()
            }
            Step.SWITCH -> {
                if (data.isNotEmpty()) return false
                schedule(Step.VERIFY_MODE)
            }
            Step.VERIFY_PROFILE -> {
                val target = checkNotNull(switching)
                if (data.singleOrNull()?.toInt() != target.profile) return false
                select(if (target.neutral) DenonWire.PRO_EQ_GENERIC else target.profile)
            }
            Step.GET -> {
                checkNotNull(controls).receive(checkNotNull(active.field), data.takeIf { success })
                advance()
            }
            Step.CHECK -> {
                if (active.value >= 0) return noiseReply(active, data)
                val settings = checkNotNull(controls)
                val field = checkNotNull(active.field)
                if (!settings.receive(field, data)) return false
                val edit = settings.edit(checkNotNull(active.change))
                if (edit == null || edit.expected.contentEquals(data)) advance()
                else schedule(Step.SET, field, edit = edit)
            }
            Step.SET -> {
                if (data.isNotEmpty()) return false
                if (active.value >= 0) schedule(Step.VERIFY, Field.ANC_ENABLED, edit = active.edit, value = active.value)
                else schedule(Step.VERIFY, active.field, edit = active.edit)
            }
            Step.VERIFY -> {
                if (active.value >= 0) return noiseReply(active, data)
                val edit = checkNotNull(active.edit)
                if (!data.contentEquals(edit.expected) || !checkNotNull(controls).receive(edit.field, data)) return false
                advance()
            }
            else -> return false
        }
        return true
    }

    /** Read both ANC registers before editing and after each write. Never retry a write or cycle between them. */
    private fun noiseReply(active: Request, data: ByteArray): Boolean {
        val settings = checkNotNull(controls)
        val field = checkNotNull(active.field)
        val written = active.edit
        if (written?.field == field && !data.contentEquals(written.expected)) return false
        if (!settings.receive(field, data)) return false
        if (field == Field.ANC_ENABLED) {
            schedule(active.step, Field.ANC_LEVEL, edit = written, value = active.value)
            return true
        }
        val next = settings.noiseEdit(active.value)
        if (next == null) {
            advance()
        } else {
            // Enable before choosing a level; reset the level before turning cancellation off.
            val first = if (active.value == 0) Field.ANC_LEVEL else Field.ANC_ENABLED
            if (written != null && (written.field != first || next.field == first)) return false
            schedule(Step.SET, next.field, edit = next, value = active.value)
        }
        return true
    }

    /** Recheck the active slot before saving. A change of profile cancels edits to the old one. */
    private fun select(profile: Int) {
        if (slot != profile) {
            forgetCurve()
            slot = profile
            if (!neutral) selected = profile
            controls = DenonPerlControls(pro, slot)
        }
        when {
            hasEq && eq == null && !eqUnknown -> schedule(Step.READ)
            desired != eq?.confirmed -> schedule(Step.SAVE)
            else -> advance(profileChecked = true)
        }
    }

    fun settingChanged(identifier: Int) {
        val settings = controls ?: return
        settings.changed(identifier)
        if (request == null && settings.nextRead != null) advance()
    }

    fun profileChanged() {
        if (status != Status.LOADING && status != Status.READY && status != Status.SAVING) return
        // An indication caused by our own switch can arrive before the ACK or during the delay.
        // Retain the expected destination for the authenticated read-back.
        val active = request
        if (active?.step == Step.SWITCH && active.sent) return
        if (active?.step == Step.DELETE && active.sent || active?.step == Step.VERIFY_DELETE) return
        if (active?.step == Step.VERIFY_MODE || active?.step == Step.VERIFY_PROFILE) {
            if (active.step == Step.VERIFY_PROFILE || active.sent) checkNotNull(switching).checkAgain = true
            return
        }
        forgetCurve()
        // Authenticate an outstanding reply to stay in step, then discard its old profile data.
        if (request?.sent == true) refresh = true else schedule(Step.MODE)
    }

    private fun forgetCurve() {
        status = Status.LOADING
        slot = -1
        controls = null
        pairRequested = false
        noiseRequested = null
        selected = null
        occupied.clear()
        names.clear()
        remotes = null
        deleting = null
        switching = null
        eq = null
        eqUnknown = false
        writing = null
        desired = null
    }

    fun clear() = clear(Status.LOCKED)

    private fun clear(reason: Status) {
        forgetCurve()
        key.fill(0)
        key = byteArrayOf()
        nonce = byteArrayOf()
        challenge = byteArrayOf()
        encCtr = 2L
        decCtr = 2L
        outbox = null
        request = null
        refresh = false
        status = reason
    }

    private fun text(bytes: ByteArray, from: Int, length: Int): String {
        var end = minOf(bytes.size, from + length)
        while (end > from && bytes[end - 1] == 0.toByte()) end--
        return if (end > from) bytes.decodeToString(from, end).trim() else ""
    }

    /**
     * GetRemoteNamesCommand (parser 9A8E70): a flags byte, two name lengths, then the two names. Two bits of the flags per
     * host say which has the earbuds' attention (1 calls, 2 music), marked with the app's own signs.
     */
    private fun hostNames(data: ByteArray): List<String> {
        if (data.size < 3) return emptyList()
        var at = 3
        return (0..1).mapNotNull { i ->
            val length = data[1 + i].toInt() and 255
            val name = text(data, at, length)
            at += length
            val mark = when ((data[0].toInt() shr (2 * i)) and 3) {
                1 -> " \u260F"
                2 -> " \u266B"
                else -> ""
            }
            name.takeIf { it.isNotEmpty() }?.let { it + mark }
        }
    }

    private fun j0(counter: Long, deviceToApp: Boolean): ByteArray {
        val c = counter or if (deviceToApp) 0x80000000L else 0L
        return nonce + byteArrayOf((c shr 24).toByte(), (c shr 16).toByte(), (c shr 8).toByte(), c.toByte())
    }

    private fun seal(opcode: Int, params: ByteArray = byteArrayOf()): ByteArray {
        val plain = byteArrayOf((opcode shr 8).toByte(), opcode.toByte()) + params
        val (ct, tag) = DenonPerlGcm.seal(key, j0(encCtr, false), byteArrayOf(), plain)
        encCtr += 1 + plain.size / 16
        return tag + ct
    }

    companion object {
        private val proEq = denonCommand(DenonCommands.PRO_EQ)
        private val DEVICE_PROOF = "Kyle is awesome!".encodeToByteArray()
        private const val COUNTER_LIMIT = 0x7fffff00L

        /** Uuid.random uses the system secure random source on JVM and Native. Omit the version and variant bytes. */
        fun freshNonce(): ByteArray {
            val bytes = Uuid.random().toByteArray()
            return bytes.copyOfRange(0, 6) + bytes.copyOfRange(9, 15)
        }

        private fun parseKey(text: String): ByteArray? = try {
            when (text.length) {
                32 -> text.hexToByteArray()
                24 -> Base64.decode(text).takeIf { it.size == 16 && Base64.encode(it) == text }
                else -> null
            }
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
