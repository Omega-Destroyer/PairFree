package io.github.omegadestroyer.pairfree.protocol.lenovo

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value

/** The keys of Smart Wearable+'s own rows (data/lenovo/rows.json names them all). */
public object LenovoBenioKeys {
    public const val FIELD_EFFECT: String = "lenovo_benio_field_effect"
    public const val LOW_LATENCY: String = "lenovo_benio_low_latency"
    public const val HANDSET_GAIN: String = "lenovo_benio_handset_gain"
    public const val MIC_GAIN: String = "lenovo_benio_mic_gain"
    public const val AUTO_OFF: String = "lenovo_benio_auto_off"
    public const val LANGUAGE: String = "lenovo_benio_language"
    public const val LEFT_ONLINE: String = "lenovo_benio_left_online"
    public const val RIGHT_ONLINE: String = "lenovo_benio_right_online"

    public fun key(token: String): String = "lenovo_benio_key_$token"
    public fun favouriteEq(token: String): String = "lenovo_benio_favourite_eq_$token"
    public fun favouriteEffect(token: String): String = "lenovo_benio_favourite_effect_$token"
}

/**
 * A Smart Wearable+ 1.2.6 headset (Lenovo G40/S40/S20/QD700/LEGION GH500, or a server-listed name PairFree has not confirmed answers the same frames:
 * docs/lenovo/PROTOCOL.md): the "BN" binary protocol over its BLE GATT service (JieLi's AE00, also used by KZ and GOBOULT, so PairFree only opens it for a
 * device whose name this brand's [LenovoModels.fromName] or the generic "Lenovo" word already placed, never by the service alone). One request is in
 * flight at a time, as the app does (`SimpleBleRequest`): a get or set sent, its reply awaited up to [Pacing.replyMs], one resend. Never sent: cancel bond
 * (cmd 15), close headset (cmd 29) and disconnect host (cmd 32); the app's own JieLi OTA traffic is a different, non-BN protocol on the same service and is
 * never touched. The app has no ANC screen (cmd 33's own SDK enum gives open and transparent the same value), so none is offered. Nothing here has been
 * tried on a device; the server-listed names beyond the five the app's own code names have not been confirmed to answer these frames at all
 * (data/completeness.json, lenovo-benio-server-models).
 */
public class LenovoBenioTalk(public val model: LenovoModel?) : SessionTalk<ByteArray>() {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = 3_000L, gapMs = 50L, startGapMs = 50L, pollMs = 30_000L, resends = 1)

    private var buffer = ByteArray(0)
    private val rows = LinkedHashMap<String, Setting>()
    private val answered = LinkedHashMap<Int, ByteArray>()

    /** The last answer to each command, for the device report. */
    public val lastAnswers: Map<Int, ByteArray> get() = answered

    private var leftOnline: Boolean? = null
    private var rightOnline: Boolean? = null
    private var eqMode: Int? = null
    private var customEq: List<Int>? = null
    private var effect: Int? = null
    private var autoOffMinutes: Int? = null
    private var language: Int? = null
    private var supportedLanguages: List<Int> = emptyList()
    private var supportedActions: List<Int> = emptyList()
    private var keyActions: List<Pair<Int, Int>> = emptyList()
    private var favouriteEq: List<Int>? = null
    private var favouriteEffect: List<Int>? = null

    public val bandEq: LenovoBenioEq by lazy { LenovoBenioEq(this) }
    override val eq: Any? get() = if (bandEq.available) bandEq.eqBandsHz to bandEq.eqPresetNames else null

    private val neverSend = setOf(LenovoCommands.BN_CMD_CANCEL_BOND, LenovoCommands.BN_CMD_CLOSE_HEADSET, LenovoCommands.BN_CMD_DISCONNECT_HOST)

    override fun start(): List<ByteArray> = listOf(
        LenovoCommands.BN_CMD_DEVICE_INFO, LenovoCommands.BN_CMD_DEVICE_STATUS, LenovoCommands.BN_CMD_BATTERY,
        LenovoCommands.BN_CMD_EQ_MODE, LenovoCommands.BN_CMD_CUSTOM_EQ, LenovoCommands.BN_CMD_SOUND_EFFECT,
        LenovoCommands.BN_CMD_AUTO_OFF, LenovoCommands.BN_CMD_SUPPORTED_ACTIONS, LenovoCommands.BN_CMD_KEY_ACTION,
        LenovoCommands.BN_CMD_VOICE_LANGUAGE, LenovoCommands.BN_CMD_SUPPORTED_LANGUAGES, LenovoCommands.BN_CMD_LOW_LATENCY,
        LenovoCommands.BN_CMD_HANDSET_GAIN, LenovoCommands.BN_CMD_MIC_GAIN_SWITCH, LenovoCommands.BN_CMD_FAVOURITE_EQ,
        LenovoCommands.BN_CMD_FAVOURITE_EFFECT,
    ).map { LenovoBnFrame.get(it).bytes() }

    override fun poll(): List<ByteArray> = listOf(LenovoBnFrame.get(LenovoCommands.BN_CMD_BATTERY).bytes())

    override fun allowed(message: ByteArray): Boolean {
        val f = LenovoBnFrame.decode(message) ?: return false
        if (f.command in neverSend) return false
        if (f.flags != LenovoWire.BN_FLAG_GET && f.flags != LenovoWire.BN_FLAG_SET) return false
        if (f.flags == LenovoWire.BN_FLAG_GET) return f.items.isEmpty() && f.command in READABLE
        return when (f.command) {
            LenovoCommands.BN_CMD_EQ_MODE -> f.items.size == 1 && f.item(LenovoWire.BN_ITEM_EQ)?.u32() in (0..8).map { it.toLong() }
            LenovoCommands.BN_CMD_SOUND_EFFECT -> f.items.size == 1 && f.item(LenovoWire.BN_ITEM_EFFECT)?.u32() in (0..6).map { it.toLong() }
            LenovoCommands.BN_CMD_CUSTOM_EQ -> f.items.size == 1 && f.item(LenovoWire.BN_ITEM_CUSTOM_EQ)?.value?.size == 1 + LenovoWire.BN_CUSTOM_EQ_SLOTS
            LenovoCommands.BN_CMD_AUTO_OFF -> f.items.size == 1 && f.item(LenovoWire.BN_ITEM_DURATION)?.u32() in LenovoTables.BENIO_AUTO_OFF_MINUTES.map { it.toLong() }
            LenovoCommands.BN_CMD_KEY_ACTION -> f.items.size == 1 && f.item(LenovoWire.BN_ITEM_KEY_ACTION)?.value?.size == 4
            LenovoCommands.BN_CMD_VOICE_LANGUAGE -> f.items.size == 1 && f.item(LenovoWire.BN_ITEM_LANGUAGE)?.u32() in LenovoTables.BENIO_LANGUAGE_TOKENS.keys.map { it.toLong() }
            LenovoCommands.BN_CMD_LOW_LATENCY, LenovoCommands.BN_CMD_HANDSET_GAIN, LenovoCommands.BN_CMD_MIC_GAIN_SWITCH ->
                f.items.size == 1 && f.item(LenovoWire.BN_ITEM_SWITCH)?.u32() in listOf(0L, 1L)
            LenovoCommands.BN_CMD_FAVOURITE_EQ -> f.items.isNotEmpty() && f.items.all { it.type == LenovoWire.BN_ITEM_EQ }
            LenovoCommands.BN_CMD_FAVOURITE_EFFECT -> f.items.isNotEmpty() && f.items.all { it.type == LenovoWire.BN_ITEM_EFFECT }
            else -> false
        }
    }

    override fun bytes(message: ByteArray): ByteArray = message

    override fun answers(sent: ByteArray, got: Any): Boolean = LenovoBnFrame.decode(sent)?.command == got

    override fun feed(bytes: ByteArray): Fed {
        noteReceived(bytes)
        val (frames, rest) = LenovoBnFrame.feed(buffer + bytes)
        buffer = rest
        var changed = false
        val got = mutableListOf<Any>()
        for (f in frames) guarded {
            log?.invoke("recv cmd=${f.command} flags=${f.flags} items=${f.items.size}")
            val result = f.result()
            if (result != null) {
                got += f.command
                if (result != LenovoWire.BN_RESULT_OK) return@guarded
            }
            changed = apply(f) || changed
        }
        return Fed(changed, got)
    }

    private var received = 0L
    public val receivedBytes: Long get() = received
    private fun noteReceived(b: ByteArray) {
        received += b.size
    }

    private fun apply(f: LenovoBnFrame): Boolean {
        var changed = false
        when (f.command) {
            LenovoCommands.BN_CMD_DEVICE_INFO -> f.item(LenovoWire.BN_ITEM_DEVICE_INFO)?.value?.let { v ->
                answered[f.command] = v
                if (v.size >= 82) {
                    val sw = v.copyOfRange(54, minOf(62, v.size)).takeWhile { it.toInt() != 0 }.toByteArray().decodeToString().trim()
                    if (sw.isNotEmpty()) changed = value(Command.FIRMWARE_VERSION, Value.Text(sw)) || changed
                }
            }
            LenovoCommands.BN_CMD_DEVICE_STATUS -> f.item(LenovoWire.BN_ITEM_DEVICE_STATUS)?.value?.let { v ->
                answered[f.command] = v
                if (v.size >= 6) {
                    leftOnline = v[4].toInt() != 0
                    rightOnline = v[5].toInt() != 0
                    changed = refreshStatusRows() || changed
                }
            }
            LenovoCommands.BN_CMD_BATTERY -> f.item(LenovoWire.BN_ITEM_POWER)?.value?.let { v ->
                answered[f.command] = v
                if (v.size >= 3) {
                    fun pct(b: Int) = (b and 0x7F).takeIf { it in 0..100 }
                    pct(v[0].toInt() and 0xFF)?.let { changed = value(Command.BATTERY_LEFT, Value.Number(it)) || changed }
                    pct(v[1].toInt() and 0xFF)?.let { changed = value(Command.BATTERY_RIGHT, Value.Number(it)) || changed }
                    pct(v[2].toInt() and 0xFF)?.let { changed = value(Command.BATTERY_CASE, Value.Number(it)) || changed }
                }
            }
            LenovoCommands.BN_CMD_EQ_MODE -> f.item(LenovoWire.BN_ITEM_EQ)?.u32()?.let {
                answered[f.command] = byteArrayOf(it.toByte())
                eqMode = it.toInt()
                changed = true
            }
            LenovoCommands.BN_CMD_CUSTOM_EQ -> f.item(LenovoWire.BN_ITEM_CUSTOM_EQ)?.value?.let { v ->
                answered[f.command] = v
                if (v.isNotEmpty()) {
                    val n = (v[0].toInt() and 0xFF).coerceIn(0, minOf(LenovoWire.BN_CUSTOM_EQ_SLOTS, v.size - 1))
                    customEq = (0 until n).map { v[1 + it].toInt() }
                    changed = true
                }
            }
            LenovoCommands.BN_CMD_SOUND_EFFECT -> f.item(LenovoWire.BN_ITEM_EFFECT)?.u32()?.let {
                answered[f.command] = byteArrayOf(it.toByte())
                effect = it.toInt()
                changed = row(Setting.Choice(LenovoBenioKeys.FIELD_EFFECT, LenovoTables.BENIO_EFFECT_TOKENS[it.toInt()], LenovoTables.BENIO_EFFECT_TOKENS.values.toList())) || changed
            }
            LenovoCommands.BN_CMD_AUTO_OFF -> f.item(LenovoWire.BN_ITEM_DURATION)?.u32()?.let {
                autoOffMinutes = it.toInt()
                changed = row(Setting.Choice(LenovoBenioKeys.AUTO_OFF, autoOffToken(it.toInt()), LenovoTables.BENIO_AUTO_OFF_MINUTES.map(::autoOffToken))) || changed
            }
            LenovoCommands.BN_CMD_SUPPORTED_ACTIONS -> {
                supportedActions = f.itemsOf(LenovoWire.BN_ITEM_ACTION).mapNotNull { it.u32()?.toInt() }
                changed = keyRows() || changed
            }
            LenovoCommands.BN_CMD_KEY_ACTION -> {
                val list = f.itemsOf(LenovoWire.BN_ITEM_KEY_ACTION).mapNotNull { item ->
                    val v = item.value
                    if (v.size < 4) null else {
                        val keyType = (v[0].toInt() and 0xFF) or ((v[1].toInt() and 0xFF) shl 8)
                        val action = (v[2].toInt() and 0xFF) or ((v[3].toInt() and 0xFF) shl 8)
                        keyType to action
                    }
                }
                if (list.isNotEmpty()) {
                    keyActions = list
                    changed = keyRows() || changed
                }
            }
            LenovoCommands.BN_CMD_VOICE_LANGUAGE -> f.item(LenovoWire.BN_ITEM_LANGUAGE)?.u32()?.let {
                language = it.toInt()
                changed = languageRow() || changed
            }
            LenovoCommands.BN_CMD_SUPPORTED_LANGUAGES -> {
                val list = f.itemsOf(LenovoWire.BN_ITEM_LANGUAGE).mapNotNull { it.u32()?.toInt() }
                if (list.isNotEmpty()) {
                    supportedLanguages = list
                    changed = languageRow() || changed
                }
            }
            LenovoCommands.BN_CMD_LOW_LATENCY -> f.item(LenovoWire.BN_ITEM_SWITCH)?.u32()?.let {
                changed = row(Setting.Toggle(LenovoBenioKeys.LOW_LATENCY, it == 1L)) || changed
            }
            LenovoCommands.BN_CMD_HANDSET_GAIN -> f.item(LenovoWire.BN_ITEM_SWITCH)?.u32()?.let {
                changed = row(Setting.Toggle(LenovoBenioKeys.HANDSET_GAIN, it == 1L)) || changed
            }
            LenovoCommands.BN_CMD_MIC_GAIN_SWITCH -> f.item(LenovoWire.BN_ITEM_SWITCH)?.u32()?.let {
                changed = row(Setting.Toggle(LenovoBenioKeys.MIC_GAIN, it == 1L)) || changed
            }
            LenovoCommands.BN_CMD_FAVOURITE_EQ -> {
                val list = f.itemsOf(LenovoWire.BN_ITEM_EQ).mapNotNull { it.u32()?.toInt() }
                if (list.isNotEmpty()) {
                    favouriteEq = list
                    changed = favouriteRows() || changed
                }
            }
            LenovoCommands.BN_CMD_FAVOURITE_EFFECT -> {
                val list = f.itemsOf(LenovoWire.BN_ITEM_EFFECT).mapNotNull { it.u32()?.toInt() }
                if (list.isNotEmpty()) {
                    favouriteEffect = list
                    changed = favouriteRows() || changed
                }
            }
        }
        return changed
    }

    private fun autoOffToken(minutes: Int): String = if (minutes == 0) "never" else "minutes_$minutes"

    private fun refreshStatusRows(): Boolean {
        var changed = false
        leftOnline?.let { changed = row(Setting.Information(LenovoBenioKeys.LEFT_ONLINE, if (it) "yes" else "no")) || changed }
        rightOnline?.let { changed = row(Setting.Information(LenovoBenioKeys.RIGHT_ONLINE, if (it) "yes" else "no")) || changed }
        return changed
    }

    private fun languageRow(): Boolean {
        val options = (supportedLanguages.ifEmpty { LenovoTables.BENIO_LANGUAGE_TOKENS.keys.toList() }).mapNotNull { LenovoTables.BENIO_LANGUAGE_TOKENS[it] }
        if (options.isEmpty()) return false
        val current = language?.let { LenovoTables.BENIO_LANGUAGE_TOKENS[it] }
        return row(Setting.Choice(LenovoBenioKeys.LANGUAGE, current, options))
    }

    private fun keyRows(): Boolean {
        var changed = false
        val actionTokens = (supportedActions.ifEmpty { LenovoTables.BENIO_ACTION_TOKENS.keys.toList() }).mapNotNull { LenovoTables.BENIO_ACTION_TOKENS[it] }
        if (actionTokens.isEmpty()) return false
        for ((keyType, action) in keyActions) {
            val token = LenovoTables.BENIO_KEY_TYPE_TOKENS[keyType] ?: continue
            val current = LenovoTables.BENIO_ACTION_TOKENS[action]
            val options = if (current != null && current !in actionTokens) actionTokens + current else actionTokens
            changed = row(Setting.Choice(LenovoBenioKeys.key(token), current, options)) || changed
        }
        return changed
    }

    private fun favouriteRows(): Boolean {
        var changed = false
        favouriteEq?.let { chosen ->
            for ((value, token) in LenovoTables.BENIO_EQ_MODE_TOKENS) changed = row(Setting.Toggle(LenovoBenioKeys.favouriteEq(token), value in chosen, enabled = value !in chosen || chosen.size > 1)) || changed
        }
        favouriteEffect?.let { chosen ->
            for ((value, token) in LenovoTables.BENIO_EFFECT_TOKENS) changed = row(Setting.Toggle(LenovoBenioKeys.favouriteEffect(token), value in chosen, enabled = value !in chosen || chosen.size > 1)) || changed
        }
        return changed
    }

    private fun row(setting: Setting): Boolean {
        val changed = rows[setting.key] != setting
        rows[setting.key] = setting
        return changed
    }

    private fun value(command: Command, v: Value): Boolean {
        val next = current.values + (command to v)
        val changed = next != current.values
        current = current.copy(values = next)
        return changed
    }

    private var readBacks = emptyList<ByteArray>()
    override fun takeReadBacks(): List<ByteArray> = readBacks.also { readBacks = emptyList() }

    override fun change(change: SettingChange): List<ByteArray>? {
        val key = change.key
        if (change is SettingChange.Choice) {
            when {
                key == LenovoBenioKeys.FIELD_EFFECT -> {
                    val value = LenovoTables.BENIO_EFFECT_TOKENS.entries.firstOrNull { it.value == change.option }?.key ?: return null
                    effect = value
                    row(Setting.Choice(key, change.option, LenovoTables.BENIO_EFFECT_TOKENS.values.toList()))
                    readBacks = listOf(LenovoBnFrame.get(LenovoCommands.BN_CMD_SOUND_EFFECT).bytes())
                    return listOf(LenovoBnFrame.set(LenovoCommands.BN_CMD_SOUND_EFFECT, LenovoBnItem.u32(LenovoWire.BN_ITEM_EFFECT, value.toLong())).bytes())
                }
                key == LenovoBenioKeys.AUTO_OFF -> {
                    val minutes = LenovoTables.BENIO_AUTO_OFF_MINUTES.firstOrNull { autoOffToken(it) == change.option } ?: return null
                    autoOffMinutes = minutes
                    row(Setting.Choice(key, change.option, LenovoTables.BENIO_AUTO_OFF_MINUTES.map(::autoOffToken)))
                    readBacks = listOf(LenovoBnFrame.get(LenovoCommands.BN_CMD_AUTO_OFF).bytes())
                    return listOf(LenovoBnFrame.set(LenovoCommands.BN_CMD_AUTO_OFF, LenovoBnItem.u32(LenovoWire.BN_ITEM_DURATION, minutes.toLong())).bytes())
                }
                key == LenovoBenioKeys.LANGUAGE -> {
                    val value = LenovoTables.BENIO_LANGUAGE_TOKENS.entries.firstOrNull { it.value == change.option }?.key ?: return null
                    language = value
                    languageRow()
                    readBacks = listOf(LenovoBnFrame.get(LenovoCommands.BN_CMD_VOICE_LANGUAGE).bytes())
                    return listOf(LenovoBnFrame.set(LenovoCommands.BN_CMD_VOICE_LANGUAGE, LenovoBnItem.u32(LenovoWire.BN_ITEM_LANGUAGE, value.toLong())).bytes())
                }
                key.startsWith("lenovo_benio_key_") -> {
                    val token = key.removePrefix("lenovo_benio_key_")
                    val keyType = LenovoTables.BENIO_KEY_TYPE_TOKENS.entries.firstOrNull { it.value == token }?.key ?: return null
                    val action = LenovoTables.BENIO_ACTION_TOKENS.entries.firstOrNull { it.value == change.option }?.key ?: return null
                    keyActions = keyActions.map { if (it.first == keyType) keyType to action else it }
                    keyRows()
                    readBacks = listOf(LenovoBnFrame.get(LenovoCommands.BN_CMD_KEY_ACTION).bytes())
                    val value = byteArrayOf((keyType and 0xFF).toByte(), ((keyType shr 8) and 0xFF).toByte(), (action and 0xFF).toByte(), ((action shr 8) and 0xFF).toByte())
                    return listOf(LenovoBnFrame.set(LenovoCommands.BN_CMD_KEY_ACTION, LenovoBnItem(LenovoWire.BN_ITEM_KEY_ACTION, value)).bytes())
                }
            }
        }
        if (change is SettingChange.Toggle) {
            when (key) {
                LenovoBenioKeys.LOW_LATENCY -> return switchChange(key, LenovoCommands.BN_CMD_LOW_LATENCY, change.on)
                LenovoBenioKeys.HANDSET_GAIN -> return switchChange(key, LenovoCommands.BN_CMD_HANDSET_GAIN, change.on)
                LenovoBenioKeys.MIC_GAIN -> return switchChange(key, LenovoCommands.BN_CMD_MIC_GAIN_SWITCH, change.on)
            }
            for ((value, token) in LenovoTables.BENIO_EQ_MODE_TOKENS) if (key == LenovoBenioKeys.favouriteEq(token)) return favouriteChange(isEq = true, value, change.on)
            for ((value, token) in LenovoTables.BENIO_EFFECT_TOKENS) if (key == LenovoBenioKeys.favouriteEffect(token)) return favouriteChange(isEq = false, value, change.on)
        }
        return null
    }

    private fun switchChange(key: String, cmd: Int, on: Boolean): List<ByteArray> {
        row(Setting.Toggle(key, on))
        readBacks = listOf(LenovoBnFrame.get(cmd).bytes())
        return listOf(LenovoBnFrame.set(cmd, LenovoBnItem.u32(LenovoWire.BN_ITEM_SWITCH, if (on) 1L else 0L)).bytes())
    }

    private fun favouriteChange(isEq: Boolean, value: Int, on: Boolean): List<ByteArray>? {
        val chosen = (if (isEq) favouriteEq else favouriteEffect) ?: return null
        val next = if (on) (chosen + value).distinct() else chosen.filter { it != value }
        if (next.isEmpty()) return null
        if (isEq) favouriteEq = next else favouriteEffect = next
        favouriteRows()
        val cmd = if (isEq) LenovoCommands.BN_CMD_FAVOURITE_EQ else LenovoCommands.BN_CMD_FAVOURITE_EFFECT
        val itemType = if (isEq) LenovoWire.BN_ITEM_EQ else LenovoWire.BN_ITEM_EFFECT
        readBacks = listOf(LenovoBnFrame.get(cmd).bytes())
        return listOf(LenovoBnFrame(LenovoWire.BN_FLAG_SET, cmd, next.map { LenovoBnItem.u32(itemType, it.toLong()) }).bytes())
    }

    override val groups: List<SettingGroup>
        get() = buildList {
            fun group(key: String, tab: SettingTab, keys: List<String>) {
                val held = keys.mapNotNull { rows[it] }
                if (held.isNotEmpty()) add(SettingGroup(key, tab, held))
            }
            group(
                "lenovo_benio_sound", SettingTab.SOUND,
                listOf(LenovoBenioKeys.FIELD_EFFECT, LenovoBenioKeys.LOW_LATENCY, LenovoBenioKeys.HANDSET_GAIN, LenovoBenioKeys.MIC_GAIN) +
                    LenovoTables.BENIO_EQ_MODE_TOKENS.values.map { LenovoBenioKeys.favouriteEq(it) } + LenovoTables.BENIO_EFFECT_TOKENS.values.map { LenovoBenioKeys.favouriteEffect(it) },
            )
            group("lenovo_benio_device", SettingTab.DEVICE, listOf(LenovoBenioKeys.AUTO_OFF, LenovoBenioKeys.LANGUAGE, LenovoBenioKeys.LEFT_ONLINE, LenovoBenioKeys.RIGHT_ONLINE))
            group("lenovo_benio_controls", SettingTab.CONTROLS, LenovoTables.BENIO_KEY_TYPE_TOKENS.values.map { LenovoBenioKeys.key(it) })
        }

    public companion object {
        private val READABLE = setOf(
            LenovoCommands.BN_CMD_DEVICE_INFO, LenovoCommands.BN_CMD_DEVICE_STATUS, LenovoCommands.BN_CMD_BATTERY, LenovoCommands.BN_CMD_EQ_MODE,
            LenovoCommands.BN_CMD_CUSTOM_EQ, LenovoCommands.BN_CMD_SOUND_EFFECT, LenovoCommands.BN_CMD_AUTO_OFF, LenovoCommands.BN_CMD_SUPPORTED_ACTIONS,
            LenovoCommands.BN_CMD_KEY_ACTION, LenovoCommands.BN_CMD_VOICE_LANGUAGE, LenovoCommands.BN_CMD_SUPPORTED_LANGUAGES, LenovoCommands.BN_CMD_LOW_LATENCY,
            LenovoCommands.BN_CMD_HANDSET_GAIN, LenovoCommands.BN_CMD_MIC_GAIN_SWITCH, LenovoCommands.BN_CMD_FAVOURITE_EQ, LenovoCommands.BN_CMD_FAVOURITE_EFFECT,
        )
    }

    internal fun eqWillWrite(mode: Int?, gains: List<Int>?) {
        if (mode != null) eqMode = mode
        if (gains != null) customEq = gains
    }

    internal val currentEqMode: Int? get() = eqMode
    internal val currentCustomEq: List<Int>? get() = customEq
}

/** Smart Wearable+'s equalizer (cmd 11 mode, cmd 13 custom curve): 9 modes, 10 fixed bands, no frequency or Q. */
public class LenovoBenioEq internal constructor(private val session: LenovoBenioTalk) : BandEq {
    override val eqBandsHz: List<Int> get() = LenovoTables.BENIO_EQ_FREQUENCIES_HZ
    override val eqRangeDb: Int = 8
    override val eqPresetNames: List<String> get() = LenovoTables.BENIO_EQ_MODE_TOKENS.values.filter { it != "customization" }
    override val eqReportsCustom: Boolean get() = true
    override val eqReportsState: Boolean get() = true
    override val eqConfirmed: Boolean get() = false
    override val eqRestoresOnConnect: Boolean get() = false

    public val available: Boolean get() = session.currentEqMode != null

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        val mode = LenovoTables.BENIO_EQ_MODE_TOKENS.entries.firstOrNull { it.value == name }?.key ?: return null
        session.eqWillWrite(mode, null)
        return listOf(
            LenovoBnFrame.set(LenovoCommands.BN_CMD_EQ_MODE, LenovoBnItem.u32(LenovoWire.BN_ITEM_EQ, mode.toLong())).bytes(),
            LenovoBnFrame.get(LenovoCommands.BN_CMD_EQ_MODE).bytes(),
        )
    }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? {
        val n = minOf(gains.size, eqBandsHz.size, LenovoWire.BN_CUSTOM_EQ_SLOTS)
        val clipped = (0 until n).map { gains[it].coerceIn(-eqRangeDb, eqRangeDb) }
        session.eqWillWrite(CUSTOM_MODE, clipped)
        val value = ByteArray(1 + LenovoWire.BN_CUSTOM_EQ_SLOTS)
        value[0] = n.toByte()
        for (i in 0 until n) value[1 + i] = clipped[i].toByte()
        return listOf(
            LenovoBnFrame.set(LenovoCommands.BN_CMD_CUSTOM_EQ, LenovoBnItem(LenovoWire.BN_ITEM_CUSTOM_EQ, value)).bytes(),
            LenovoBnFrame.set(LenovoCommands.BN_CMD_EQ_MODE, LenovoBnItem.u32(LenovoWire.BN_ITEM_EQ, CUSTOM_MODE.toLong())).bytes(),
            LenovoBnFrame.get(LenovoCommands.BN_CMD_CUSTOM_EQ).bytes(),
        )
    }

    override val eqReport: BandEqReport?
        get() {
            val mode = session.currentEqMode ?: return null
            val name = LenovoTables.BENIO_EQ_MODE_TOKENS[mode]
            val gains = session.currentCustomEq?.let { g -> List(eqBandsHz.size) { g.getOrNull(it) ?: 0 } }
            return BandEqReport(name, gains)
        }

    private companion object {
        const val CUSTOM_MODE = 8
    }
}
