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
        CHALLENGE, VALIDATE, MODE, PROFILE, READ, SAVE, GET, CHECK, SET, VERIFY, PAIR, PROFILE_PRE, PROFILE_SET, MODE_SET, MODE_CHECK,
    }
    private enum class Status { LOCKED, INVALID, CHECKING, REJECTED, LOADING, READY, SAVING, FAILED, TIMEOUT }

    private class Request(
        val step: Step, val id: String, val field: Field?, val change: SettingChange?, val edit: Edit?, val value: Int = -1,
    ) {
        var sent = false
        val command = when (step) {
            Step.CHALLENGE -> DenonCommands.CHALLENGE
            Step.VALIDATE -> DenonCommands.VALIDATE
            else -> DenonCommands.ENCRYPTED
        }
        fun matches(word: Int): Boolean {
            val reply = if (command == DenonCommands.ENCRYPTED) DenonCommands.ENCRYPTED_REPLY else command
            val ack = DenonWire.ACK or denonCommand(reply).get
            // Firmware 450215 sets bit 13 on the authenticated save acknowledgement.
            val write = step == Step.SAVE || step == Step.SET || step == Step.PAIR ||
                step == Step.PROFILE_SET || step == Step.MODE_SET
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
    private var profileRequested = -1
    private var modeRequested = -1
    private var modeByte = -1
    private var desired: DenonProEq.Curve? = null
    private var writing: DenonProEq.Curve? = null
    var eq: DenonProEq? = null
        private set

    val groups: List<SettingGroup> get() = listOf(access) + controls?.groups.orEmpty()

    private val access: SettingGroup
        get() = SettingGroup("denon_pro_eq", SettingTab.SOUND, buildList {
            add(Setting.Information("denon_eq_status", status.name.lowercase()))
            if (key.isEmpty()) {
                add(Setting.Text("denon_key", "", 64, secret = true))
            } else {
                if (slot >= 0) {
                    add(Setting.Information("denon_eq_profile", if (slot == DenonWire.PRO_EQ_GENERIC) "neutral" else "profile_${slot + 1}"))
                    if (slot in 0 until DenonWire.PRO_EQ_GENERIC) {
                        add(Setting.Choice("denon_profile", "profile_${slot + 1}", listOf("profile_1", "profile_2", "profile_3")))
                    }
                }
                if (modeByte >= 0) add(Setting.Toggle("denon_personalised", modeByte == 0))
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
            emptyList()
        }
        change is SettingChange.Toggle && change.key == "denon_eq" -> desired?.let { edit(it.copy(enabled = change.on)) }
        change == SettingChange.Press("denon_pair") && status == Status.READY && !pairRequested -> {
            pairRequested = true
            startEdits()
        }
        change is SettingChange.Choice && change.key == "denon_profile" && status == Status.READY && profileRequested < 0 -> {
            val slot = change.option.removePrefix("profile_").toIntOrNull()?.minus(1) ?: return null
            if (slot !in 0 until DenonWire.PRO_EQ_GENERIC) return null
            profileRequested = slot
            startEdits()
        }
        change is SettingChange.Toggle && change.key == "denon_personalised" && status == Status.READY && modeRequested < 0 -> {
            modeRequested = if (change.on) 0 else 1
            startEdits()
        }
        controls?.enqueue(change) == true -> startEdits()
        else -> null
    }

    private fun startEdits(): List<String> {
        val pending = request
        if (pending != null && (pending.step != Step.GET || pending.sent)) return emptyList()
        advance()
        return takeOutbox()
    }

    fun eqMessages(frames: List<ByteArray>): List<String>? {
        val gains = eq?.takeGains(frames) ?: return null
        return edit((desired ?: return null).copy(gains = gains))
    }

    private fun edit(curve: DenonProEq.Curve): List<String> {
        desired = curve
        // Coalesce drags and switch changes even while an earlier save is being checked.
        val pending = request
        if ((pending == null || (pending.step == Step.GET && !pending.sent)) && curve != eq?.confirmed) {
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
        if (profileRequested >= 0) {
            status = Status.SAVING
            schedule(Step.PROFILE_PRE, value = profileRequested)
            profileRequested = -1
            return
        }
        if (modeRequested >= 0) {
            status = Status.SAVING
            schedule(Step.MODE_SET, value = modeRequested)
            modeRequested = -1
            return
        }
        status = Status.READY
        settings.nextRead?.let { schedule(Step.GET, it) }
    }

    fun takeOutbox(): List<String> = listOfNotNull(outbox).also { outbox = null }
    fun allowed(id: String): Boolean = request?.let { it.id == id && !it.sent } == true

    /** Firmware 450215 acknowledges Immersion before the DSP applies it; an immediate GET returns the old value. */
    fun delayBeforeMs(id: String): Long {
        val active = request ?: return 0
        if (active.id != id || active.step != Step.VERIFY) return 0
        return when (active.field) {
            Field.IMMERSION, Field.SPATIAL -> 600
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
            Step.MODE -> seal(denonCommand(DenonCommands.PERSONALISED).get)
            Step.PROFILE -> seal(denonCommand(DenonCommands.CURRENT_PROFILE).get)
            Step.PAIR -> {
                val seconds = DenonWire.DISCOVERABLE_SECONDS
                seal(denonCommand(DenonCommands.DISCOVERABLE).get, byteArrayOf((seconds shr 8).toByte(), seconds.toByte()))
            }
            Step.PROFILE_PRE -> seal(denonCommand(DenonCommands.CURRENT_PROFILE).get)
            Step.PROFILE_SET -> seal(denonCommand(DenonCommands.PROFILE_WRITE).get, byteArrayOf(active.value.toByte()))
            Step.MODE_SET -> seal(denonCommand(DenonCommands.MODE_WRITE).get, byteArrayOf(active.value.toByte()))
            Step.MODE_CHECK -> seal(denonCommand(DenonCommands.PERSONALISED).get)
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
                seal(checkNotNull(denonCommand(edit.field.id).set), edit.payload)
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
        if (!success && active.step != Step.GET) return false
        if (refresh) {
            refresh = false
            schedule(Step.MODE)
            return true
        }
        val data = plain.copyOfRange(1, plain.size)
        when (active.step) {
            Step.MODE -> {
                val mode = data.singleOrNull()?.toInt() ?: return false
                modeByte = mode
                when (mode) {
                    0 -> schedule(Step.PROFILE)
                    1 -> select(DenonWire.PRO_EQ_GENERIC)
                    else -> return false
                }
            }
            Step.PROFILE -> {
                val profile = data.singleOrNull()?.toInt() ?: return false
                if (profile !in 0 until DenonWire.PRO_EQ_GENERIC) return false
                if (active.value >= 0 && profile != active.value) return false
                select(profile)
            }
            Step.READ -> {
                val previous = eq
                if (previous == null) {
                    val read = DenonProEq.parse(data) ?: return false
                    eq = read
                    desired = read.initial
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
            Step.PROFILE_PRE -> {
                val fresh = data.singleOrNull()?.toInt() ?: return false
                if (fresh == active.value) schedule(Step.PROFILE, value = active.value)
                else schedule(Step.PROFILE_SET, value = active.value)
            }
            Step.PROFILE_SET -> {
                if (data.isNotEmpty()) return false
                schedule(Step.PROFILE, value = active.value)
            }
            Step.MODE_SET -> {
                if (data.isNotEmpty()) return false
                schedule(Step.MODE_CHECK, value = active.value)
            }
            Step.MODE_CHECK -> {
                val mode = data.singleOrNull()?.toInt() ?: return false
                if (mode != active.value) return false
                modeByte = mode
                advance()
            }
            Step.GET -> {
                checkNotNull(controls).receive(checkNotNull(active.field), data.takeIf { success })
                advance()
            }
            Step.CHECK -> {
                val settings = checkNotNull(controls)
                val field = checkNotNull(active.field)
                if (!settings.receive(field, data)) return false
                val edit = settings.edit(checkNotNull(active.change))
                if (edit == null || edit.expected.contentEquals(data)) advance()
                else schedule(Step.SET, field, edit = edit)
            }
            Step.SET -> {
                if (data.isNotEmpty()) return false
                schedule(Step.VERIFY, active.field, edit = active.edit)
            }
            Step.VERIFY -> {
                val edit = checkNotNull(active.edit)
                if (!data.contentEquals(edit.expected) || !checkNotNull(controls).receive(edit.field, data)) return false
                advance()
            }
            else -> return false
        }
        return true
    }

    /** Recheck the active slot before saving. A change of profile cancels edits to the old one. */
    private fun select(profile: Int) {
        if (slot != profile) {
            forgetCurve()
            slot = profile
            controls = DenonPerlControls(pro, slot)
        }
        when {
            hasEq && eq == null -> schedule(Step.READ)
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
        forgetCurve()
        // Authenticate an outstanding reply to stay in step, then discard its old profile data.
        if (request?.sent == true) refresh = true else schedule(Step.MODE)
    }

    private fun forgetCurve() {
        status = Status.LOADING
        slot = -1
        controls = null
        pairRequested = false
        profileRequested = -1
        modeRequested = -1
        eq = null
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
