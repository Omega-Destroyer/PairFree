package io.github.omegadestroyer.pairfree.widget

import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.EqState
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Level
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import io.github.omegadestroyer.pairfree.protocol.widget.Sub
import io.github.omegadestroyer.pairfree.protocol.widget.WidgetGrid
import io.github.omegadestroyer.pairfree.protocol.widget.WidgetSlot
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** One widget's buttons for each pair of earbuds ([devices], by address), and the pair it showed last. */
data class WidgetConfig(val last: String?, val devices: Map<String, List<WidgetSlot>>)

/** The widgets' settings on the phone, one JSON value per widget (docs/DESIGN.md, Widget). */
object WidgetStore {
    private const val KEY = "widget_"

    fun load(prefs: SharedPreferences, id: Int): WidgetConfig? = try {
        prefs.getString(KEY + id, null)?.let { text ->
            val o = JSONObject(text)
            val devices = o.optJSONObject("devices")
            WidgetConfig(
                o.optString("last").ifEmpty { null },
                devices?.keys()?.asSequence()?.associateWith { address -> slotsOf(devices.getJSONObject(address).optJSONArray("slots")) }.orEmpty(),
            )
        }
    } catch (_: JSONException) {
        null
    }

    fun save(prefs: SharedPreferences, id: Int, config: WidgetConfig) {
        val devices = JSONObject()
        for ((address, slots) in config.devices) devices.put(address, JSONObject().put("slots", JSONArray(padded(slots).map(::slotJson))))
        prefs.edit { putString(KEY + id, JSONObject().put("last", config.last ?: "").put("devices", devices).toString()) }
    }

    fun delete(prefs: SharedPreferences, id: Int) = prefs.edit { remove(KEY + id) }

    /** Always [WidgetGrid.SLOTS] slots: missing ones are empty. */
    fun padded(slots: List<WidgetSlot>): List<WidgetSlot> = List(WidgetGrid.SLOTS) { slots.getOrNull(it) ?: WidgetSlot.Empty }

    private fun slotsOf(a: JSONArray?): List<WidgetSlot> = padded(List(a?.length() ?: 0) { slotFrom(a!!.optJSONObject(it)) })

    private fun slotJson(slot: WidgetSlot): JSONObject = when (slot) {
        WidgetSlot.Battery -> JSONObject().put("type", "battery")
        WidgetSlot.Empty -> JSONObject().put("type", "empty")
        is WidgetSlot.Noise -> choiceJson(slot.choice).put("type", "noise")
        is WidgetSlot.NoiseCycle -> JSONObject().put("type", "noise_cycle").put("choices", JSONArray(slot.choices.map(::choiceJson)))
        is WidgetSlot.Eq -> JSONObject().put("type", "eq").put("profile", slot.profileId)
        is WidgetSlot.EqCycle -> JSONObject().put("type", "eq_cycle").put("profiles", JSONArray(slot.profileIds))
        WidgetSlot.UseForSound -> JSONObject().put("type", "use_for_sound")
        is WidgetSlot.Toggle -> JSONObject().put("type", "toggle").put("key", slot.key)
    }

    private fun choiceJson(c: NoiseChoice): JSONObject {
        val o = JSONObject().put("mode", c.mode)
        when (val sub = c.sub) {
            null -> Unit
            is Sub.Level -> o.put("sub", JSONObject().put("level", sub.command.name).put("code", sub.code))
            is Sub.Row -> o.put("sub", JSONObject().put("row", sub.key).put("option", sub.option))
            is Sub.Step -> o.put("sub", JSONObject().put("step", sub.key).put("value", sub.value))
        }
        return o
    }

    private fun choiceFrom(o: JSONObject?): NoiseChoice? {
        o ?: return null
        val mode = o.optString("mode")
        if (mode !in Command.ANC_MODE.labels.values) return null
        val sub = o.optJSONObject("sub")?.let { s ->
            when {
                s.has("level") -> {
                    val command = Command.entries.firstOrNull { it.name == s.optString("level") } ?: return null
                    Sub.Level(command, s.optInt("code"))
                }
                s.has("row") -> Sub.Row(s.optString("row"), s.optString("option"))
                s.has("step") -> Sub.Step(s.optString("step"), s.optInt("value"))
                else -> return null
            }
        }
        return NoiseChoice(mode, sub)
    }

    /** An unknown type, or a toggle with fewer than two entries, reads as empty. */
    private fun slotFrom(o: JSONObject?): WidgetSlot = try {
        when (o?.optString("type")) {
            "noise" -> choiceFrom(o)?.let { WidgetSlot.Noise(it) } ?: WidgetSlot.Empty
            "noise_cycle" -> {
                val a = o.optJSONArray("choices")
                val choices = List(a?.length() ?: 0) { choiceFrom(a!!.optJSONObject(it)) }.filterNotNull()
                if (choices.size >= 2) WidgetSlot.NoiseCycle(choices) else WidgetSlot.Empty
            }
            "eq" -> o.optString("profile").takeIf { it.isNotEmpty() }?.let { WidgetSlot.Eq(it) } ?: WidgetSlot.Empty
            "eq_cycle" -> {
                val a = o.optJSONArray("profiles")
                val ids = List(a?.length() ?: 0) { a!!.optString(it) }.filter { it.isNotEmpty() }
                if (ids.size >= 2) WidgetSlot.EqCycle(ids) else WidgetSlot.Empty
            }
            "battery" -> WidgetSlot.Battery
            "use_for_sound" -> WidgetSlot.UseForSound
            "toggle" -> o.optString("key").takeIf { it.isNotEmpty() }?.let { WidgetSlot.Toggle(it) } ?: WidgetSlot.Empty
            else -> WidgetSlot.Empty
        }
    } catch (_: JSONException) {
        WidgetSlot.Empty
    }
}

/**
 * The last noise state the earbuds showed while connected (their mode, scene and level, and the brand rows a widget button can
 * fix), kept so the widget can show which button is current while the channel is closed, as it is most of the time.
 * [choices] and [steps] are the brand's `Setting.Choice` and `Setting.Level` rows by key; a key can repeat (EarFun's).
 */
data class WidgetNoise(
    val mode: Int?,
    val ancLevel: Int?,
    val transparencyLevel: Int?,
    val choices: List<Pair<String, String>>,
    val steps: List<Pair<String, Int>>,
    val left: Int? = null,
    val right: Int? = null,
    val caseLevel: Int? = null,
) {
    val hasBattery: Boolean get() = left != null || right != null || caseLevel != null

    /** The state and rows [io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice.isActive] reads. */
    fun asState(): Pair<EarbudState, List<Setting>> {
        val values = buildMap<Command, Value> {
            left?.let { put(Command.BATTERY_LEFT, Value.Number(it)) }
            caseLevel?.let { put(Command.BATTERY_CASE, Value.Number(it)) }
            right?.let { put(Command.BATTERY_RIGHT, Value.Number(it)) }
            mode?.let { put(Command.ANC_MODE, Value.Number(it)) }
            ancLevel?.let { put(Command.ANC_LEVEL, Value.Levels(listOf(Level(it, true)))) }
            transparencyLevel?.let { put(Command.TRANSPARENCY_LEVEL, Value.Levels(listOf(Level(it, true)))) }
        }
        val rows = choices.map { (k, v) -> Setting.Choice(k, v, listOf(v)) as Setting } + steps.map { (k, v) -> Setting.Level(k, v, v, v) }
        return EarbudState(values) to rows
    }

    companion object {
        private const val KEY = "widget_noise_"

        /** The rows that carry a sub-mode a widget button can fix (see [WidgetOptions]). */
        val KEYS = setOf(
            "anc_scene", "anc_scene_level", "transparency_strength", "anc_level", "noise_strength", "transparency_mode",
            "ef_anc_mode", "ef_ambient_mode",
        )

        fun load(prefs: SharedPreferences, address: String): WidgetNoise? = try {
            prefs.getString(KEY + address, null)?.let { text ->
                val o = JSONObject(text)
                fun pairs(name: String) = o.optJSONArray(name)?.let { a -> List(a.length()) { a.getJSONArray(it) } }.orEmpty()
                WidgetNoise(
                    o.optInt("mode", -1).takeIf { it >= 0 },
                    o.optInt("anc_level", -1).takeIf { it >= 0 },
                    o.optInt("transparency_level", -1).takeIf { it >= 0 },
                    pairs("choices").map { it.getString(0) to it.getString(1) },
                    pairs("steps").map { it.getString(0) to it.getInt(1) },
                    o.optInt("left", -1).takeIf { it in 0..100 },
                    o.optInt("right", -1).takeIf { it in 0..100 },
                    o.optInt("case", -1).takeIf { it in 0..100 },
                )
            }
        } catch (_: JSONException) {
            null
        }

        /**
         * Notes what the connected earbuds [address] show now. Only what they have reported is taken: the state is empty
         * for a moment after the channel opens, and what they did not say yet stays as it was.
         */
        fun record(prefs: SharedPreferences, address: String, state: EarbudState, groups: List<io.github.omegadestroyer.pairfree.protocol.SettingGroup>) {
            val old = load(prefs, address)
            val rows = groups.flatMap { it.settings }.filter { it.key in KEYS }
            val choices = rows.filterIsInstance<Setting.Choice>().mapNotNull { r -> r.value?.let { r.key to it } }.distinct()
            val steps = rows.filterIsInstance<Setting.Level>().map { it.key to it.value }.distinct()
            val new = WidgetNoise(
                state.number(Command.ANC_MODE) ?: old?.mode,
                state.levels(Command.ANC_LEVEL).firstOrNull { it.active }?.code ?: old?.ancLevel,
                state.levels(Command.TRANSPARENCY_LEVEL).firstOrNull { it.active }?.code ?: old?.transparencyLevel,
                // A key the earbuds report now replaces its old values; one they do not show (its mode is off) keeps them.
                (old?.choices.orEmpty().filter { (k, _) -> k !in choices.map { it.first } } + choices),
                (old?.steps.orEmpty().filter { (k, _) -> k !in steps.map { it.first } } + steps),
                state.batteryLeft ?: old?.left,
                state.batteryRight ?: old?.right,
                state.batteryCase ?: old?.caseLevel,
            )
            if (new == old || (new.mode == null && !new.hasBattery && old == null)) return
            val o = JSONObject()
                .put("case", new.caseLevel).put("left", new.left).put("right", new.right)
                .put("mode", new.mode ?: -1).put("anc_level", new.ancLevel ?: -1).put("transparency_level", new.transparencyLevel ?: -1)
                .put("choices", JSONArray(new.choices.map { (k, v) -> JSONArray().put(k).put(v) }))
                .put("steps", JSONArray(new.steps.map { (k, v) -> JSONArray().put(k).put(v) }))
            prefs.edit { putString(KEY + address, o.toString()) }
        }
    }
}

/**
 * The switches the earbuds offered while connected (issue 72): their keys ([io.github.omegadestroyer.pairfree.protocol.widget.ToggleKeys]) and whether each was on, kept so a button can be set up
 * and show its state while the channel is closed. A key the earbuds report now replaces its old state; one they do not show keeps it.
 */
object WidgetToggles {
    private const val KEY = "widget_toggles_"

    fun load(prefs: SharedPreferences, address: String): List<Pair<String, Boolean>> = try {
        prefs.getString(KEY + address, null)?.let { text ->
            val a = JSONArray(text)
            List(a.length()) { a.getJSONArray(it).let { p -> p.getString(0) to p.getBoolean(1) } }
        }.orEmpty()
    } catch (_: JSONException) {
        emptyList()
    }

    fun record(prefs: SharedPreferences, address: String, offered: List<Pair<String, Boolean>>) {
        if (offered.isEmpty()) return
        val old = load(prefs, address)
        val seen = offered.map { it.first }.toSet()
        val merged = old.map { (k, v) -> k to (offered.firstOrNull { it.first == k }?.second ?: v) } + offered.filter { (k, _) -> old.none { it.first == k } }
        if (merged == old || seen.isEmpty()) return
        prefs.edit { putString(KEY + address, JSONArray(merged.map { (k, v) -> JSONArray().put(k).put(v) }).toString()) }
    }

    /** The state one switch was last seen in; null when the earbuds never showed it. */
    fun stateOf(prefs: SharedPreferences, address: String, key: String): Boolean? = load(prefs, address).firstOrNull { it.first == key }?.second
}

/**
 * What PairFree learnt from earbuds while connected, for the choices their tables do not give (docs/DESIGN.md, Widget):
 * SOUNDPEATS models the server's list had none for, Sony and Apple's noise control, Sony's, QCY's and Pixel's EQ.
 */
data class WidgetCache(val noise: Boolean, val ancLevels: List<Int>, val transparencyLevels: List<Int>, val eq: List<Pair<String, String>>?) {
    companion object {
        private const val KEY = "widget_cache_"

        fun load(prefs: SharedPreferences, address: String): WidgetCache? = try {
            prefs.getString(KEY + address, null)?.let { text ->
                val o = JSONObject(text)
                fun ints(name: String) = o.optJSONArray(name)?.let { a -> List(a.length()) { a.getInt(it) } }.orEmpty()
                WidgetCache(
                    o.optBoolean("noise"),
                    ints("anc_levels"),
                    ints("transparency_levels"),
                    o.optJSONArray("eq")?.let { a -> List(a.length()) { a.getJSONObject(it).let { p -> p.getString("id") to p.getString("name") } } },
                )
            }
        } catch (_: JSONException) {
            null
        }

        /** Merges what the connected earbuds [device] show now: noise control never goes back to none, level lists only grow, the EQ list is replaced. */
        fun record(prefs: SharedPreferences, device: Paired, state: EarbudState, eq: EqState?) {
            val old = load(prefs, device.address)
            val noise = (old?.noise ?: false) || state.supports(Command.ANC_MODE)
            val anc = ((old?.ancLevels.orEmpty()) + state.levels(Command.ANC_LEVEL).map { it.code }).distinct().sorted()
            val trans = ((old?.transparencyLevels.orEmpty()) + state.levels(Command.TRANSPARENCY_LEVEL).map { it.code }).distinct().sorted()
            val profiles = eq?.profiles?.map { it.id to it.name } ?: old?.eq
            val new = WidgetCache(noise, anc, trans, profiles)
            if (new == old) return
            val o = JSONObject().put("noise", noise).put("anc_levels", JSONArray(anc)).put("transparency_levels", JSONArray(trans))
            profiles?.let { list -> o.put("eq", JSONArray(list.map { (id, name) -> JSONObject().put("id", id).put("name", name) })) }
            prefs.edit { putString(KEY + device.address, o.toString()) }
        }
    }
}
