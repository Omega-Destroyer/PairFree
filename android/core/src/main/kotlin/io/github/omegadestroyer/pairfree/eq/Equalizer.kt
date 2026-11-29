package io.github.omegadestroyer.pairfree.eq

import io.github.omegadestroyer.pairfree.eq.Stored.array
import io.github.omegadestroyer.pairfree.eq.Stored.doubles
import io.github.omegadestroyer.pairfree.eq.Stored.ints
import io.github.omegadestroyer.pairfree.eq.Stored.objects
import io.github.omegadestroyer.pairfree.eq.Stored.optInt
import io.github.omegadestroyer.pairfree.eq.Stored.optString
import io.github.omegadestroyer.pairfree.eq.Stored.string
import io.github.omegadestroyer.pairfree.protocol.EqBand
import io.github.omegadestroyer.pairfree.protocol.EqBandTune
import io.github.omegadestroyer.pairfree.protocol.EqLayout
import io.github.omegadestroyer.pairfree.protocol.EqPreset
import io.github.omegadestroyer.pairfree.protocol.EqTuning
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.sameCurve
import io.github.omegadestroyer.pairfree.protocol.tuned
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.ln
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Something the Sound tab can put on the earbuds: user gains, one per band in dB (whole, or half steps where the brand takes them) on
 * top of the model's base curve, or a [preset], a complete curve sent as it is. Stock
 * (all gains 0) and the model's presets are built in; the user's own are saved on the phone.
 */
data class EqProfile(val id: String, val name: String, val gains: List<Double>, val preset: EqPreset? = null, val tune: List<EqBandTune>? = null) {
    /** Built in: Stock or a preset. Cannot be changed or deleted. */
    val builtIn: Boolean get() = !id.startsWith(USER)

    companion object {
        const val STOCK = "builtin:stock"
        const val PRESET = "preset:"
        const val USER = "user:"
    }
}

/** What this phone last sent to the earbuds. The earbuds cannot report their EQ (docs/soundpeats/PROTOCOL.md section 4). */
data class EqSetting(
    val profileId: String?,
    val gains: List<Double>,
    val preampDb: Int = 0,
    /** Every band's frequency and Q where the user changed any; null for the model's own bands. */
    val tune: List<EqBandTune>? = null,
)

/**
 * How the Sound tab reaches one brand's earbuds. SoundPEATS earbuds cannot report their EQ,
 * so the phone remembers it and puts it back on each connect; Soundcore earbuds report theirs.
 */
interface EqTarget {
    /** True when the earbuds report their EQ: the screen shows what they hold and nothing is put back on connect. */
    val reportsEq: Boolean
    val hasPreamp: Boolean

    /** True when a Stock profile (every gain 0 on the base curve) belongs in the list. */
    val hasStock: Boolean

    /** How far a band's gain moves in one step, in dB: 1, or 0.5 where the earbuds' wire takes half steps. */
    val gainStepDb: Double get() = 1.0

    /** False when the model takes only its presets, no curve of the user's own. */
    val hasCustom: Boolean get() = true

    /** False when the earbuds apply their presets themselves and their curves are not known, so none is drawn. */
    val presetCurves: Boolean get() = true

    /** False when the brand's own app does not put the EQ back each time the channel opens, so PairFree does not either. */
    val restoresOnConnect: Boolean get() = true

    /** True when the earbuds report the custom curve they hold, not only the preset: the Sound tab then needs no note about forgetting it. */
    val reportsCustom: Boolean get() = false

    /** False when nothing has confirmed the frames for this model yet: the screen says so. */
    val confirmed: Boolean get() = true

    /** What the user may change of each band's frequency and Q; null where the bands are fixed. */
    val tuning: EqTuning? get() = null

    /** Where the bands are the earbuds' own: what they are now ([BandEq.eqDeviceBands]). */
    val deviceBands: List<EqBand>? get() = null

    /** The frames that put [setting] on the earbuds; [preset] when the setting is one of the model's presets. */
    fun frames(layout: EqLayout, setting: EqSetting, preset: EqPreset?): List<ByteArray>
}

/**
 * The EQ screen's state. [known] is false until the EQ on the earbuds is known: for earbuds
 * that cannot report it, until this phone has set it; for those that can, until they have.
 */
data class EqState(
    val model: Model,
    val layout: EqLayout,
    val profiles: List<EqProfile>,
    val setting: EqSetting,
    val known: Boolean = true,
    val target: EqTarget,
) {
    /**
     * The profile on the earbuds: the one the setting came from while it still matches, or
     * else any profile that puts the same bytes on the earbuds (New with every band at 0 is
     * Stock). None while the EQ is not [known].
     */
    val selected: EqProfile?
        get() {
            if (!known) return null
            profiles.firstOrNull { it.id == setting.profileId && (it.preset != null || it.gains == setting.gains && it.tune == setting.tune) }?.let { return it }
            // Presets the earbuds apply by number have no curve here: there the same gains are the same EQ (issue #2: a Sony crashed here).
            if (!target.presetCurves) return profiles.firstOrNull { it.preset == null && it.gains == setting.gains && it.tune == setting.tune }
            val sent = layout.tuned(setting.tune).curve(setting.gains)
            // Earbuds that report their EQ name the preset they hold, so a custom curve is never a preset.
            return profiles.filter { it.preset == null || !target.reportsEq }
                .firstOrNull { p -> sameCurve(sent, if (p.preset != null) p.preset.bands else layout.tuned(p.tune).curve(p.gains)) }
        }

    /** The profile the setting started from, edited or not. */
    val basis: EqProfile? get() = profiles.firstOrNull { it.id == setting.profileId }

    /** The preset on the earbuds, if one is. Presets cannot be edited band by band. */
    val preset: EqPreset? get() = basis?.preset

    /**
     * What to draw: the difference from stock per band. For user gains these are the gains;
     * for a preset, its gain minus the base curve's at the same band.
     */
    val curve: List<Double>
        get() = preset?.let(layout::ownBands)?.takeIf { it.size == layout.bands.size }
            ?.mapIndexed { i, b -> b.gainDb - layout.bands[i].gainDb }
            ?: setting.gains

    /** The bands of [curve], leaving out the layout's fixed bands. A preset may move some bands. */
    val curveBands: List<EqBand> get() = preset?.let(layout::ownBands)?.takeIf { it.size == layout.bands.size } ?: bands

    /** The user's curve's bands, where the user put them. */
    val bands: List<EqBand> get() = layout.tuned(setting.tune).bands

    /** The frequencies band [i] may take: within the equalizer's limits and between its neighbours, so the bands keep their order. */
    fun hzRange(i: Int): IntRange {
        val now = bands
        val t = target.tuning ?: return now[i].hz..now[i].hz
        val low = maxOf(t.minHz, if (i > 0) now[i - 1].hz + 1 else t.minHz)
        val high = minOf(t.maxHz, if (i < now.lastIndex) now[i + 1].hz - 1 else t.maxHz)
        return if (low <= high) low..high else now[i].hz..now[i].hz
    }

    /** The band frequencies of [curve]. */
    val curveHz: List<Int> get() = curveBands.map { it.hz }
}

/**
 * The graph's pitch axis where bands can be moved: octaves evenly spaced, over the frequencies they may take and any a model's own bands have
 * beyond them.
 */
class PitchAxis(private val low: Double, private val high: Double) {
    /** Where [hz] falls, from 0 at the left to 1 at the right. */
    fun at(hz: Double): Float = (ln(hz.coerceIn(low, high) / low) / ln(high / low)).toFloat()

    companion object {
        /** The axis for [eq], or null where its bands are fixed and are drawn evenly spaced. */
        fun of(eq: EqState): PitchAxis? {
            val tuning = eq.target.tuning ?: return null
            val all = eq.bands.map { it.hz } + eq.curveHz
            return PitchAxis(minOf(tuning.minHz, all.min()).toDouble(), maxOf(tuning.maxHz, all.max()).toDouble())
        }
    }
}

/** What the Sound tab can do. [Equalizer] does it; previews pass a stand-in. */
interface EqActions {
    fun select(profile: EqProfile)
    fun startNew()
    fun setGain(band: Int, db: Double)
    fun setPreamp(db: Int)

    /** Moves band [band] to [hz] and gives it [q], each brought within what the earbuds and the band's neighbours allow. */
    fun setBand(band: Int, hz: Int, q: Double)

    /** Puts every band back at the model's own frequency and Q; the gains stay. */
    fun resetBands()

    /** Saves the current gains under [name], replacing a saved profile of that name. */
    fun save(name: String)

    /** Sets [gains] as a curve of the user's own, saves it under [name] and applies it: a hearing test's result. */
    fun applyCurve(name: String, gains: List<Int>)

    /** Puts [gains] on the earbuds as a curve of the user's own without saving it: the A/B sound finder's candidates. */
    fun preview(gains: List<Int>)

    /** The same for gains in dB that may be half steps: the finder puts back the curve it started from. */
    fun previewDb(gains: List<Double>) = previewDb(gains, null)

    /** [previewDb] on the bands [tune] gives. */
    fun previewDb(gains: List<Double>, tune: List<EqBandTune>?)
    fun delete(profile: EqProfile)

    /** The current gains as a profile file. */
    fun exportJson(): String

    /** Adds the profile in [text] and applies it. False if it is not a profile for these bands. */
    fun importJson(text: String): Boolean
}

/**
 * Profiles and the current EQ for the connected earbuds. Everything is kept on the phone;
 * a change goes to the earbuds [SEND_AFTER_MS] after the last edit, every band at once,
 * as the official app does. Each time the channel opens, the setting goes out again
 * ([channelOpened]), since another app may have changed the EQ in between.
 */
class Equalizer(
    private val prefs: TextStore,
    private val scope: CoroutineScope,
    private val send: (List<ByteArray>) -> Unit,
    /** The name an imported profile gets when its file gives none, in the app's language. */
    private val importedName: () -> String = { "Imported" },
) : EqActions {
    private val _state = MutableStateFlow<EqState?>(null)
    val state: StateFlow<EqState?> = _state.asStateFlow()

    private var address: String? = null

    /** The profile the EQ of the earbuds at [address] is on: the open EQ's, else the one this phone last set (null if none). */
    fun profileOf(address: String): String? =
        if (this.address == address) _state.value?.selected?.id else try {
            prefs.get(KEY_SETTING + address)?.let { Stored.objectOf(it).optString("profile").ifEmpty { null } }
        } catch (_: IllegalArgumentException) {
            null
        }

    /** The earbuds whose EQ is open, or null while none is. */
    val openFor: String? get() = address

    private var pending: Job? = null
    private var reopened: String? = null   // earbuds whose channel opened and whose EQ has not gone back yet
    private var restoring: String? = null  // earbuds whose EQ is waiting out RESTORE_AFTER_MS before it goes back
    private var sentAt: TimeMark? = null    // when this phone last sent an EQ, for [reported]

    /**
     * Loads what this phone last sent to [address], and the profiles saved for [model]. Null [model]
     * or no [layout]: no EQ. [target] says how the EQ reaches the earbuds; SoundPEATS by default.
     */
    fun open(address: String, model: Model?, layout: EqLayout? = null, target: EqTarget? = null) {
        @Suppress("NAME_SHADOWING")
        val layout = layout?.let { l -> target?.deviceBands?.let { firstBands(address, l, it) } ?: l }
        if (model == null || layout == null || target == null) {
            keepRestore()
            this.address = null
            _state.value = null
            return
        }
        if (this.address == address && _state.value?.model == model) return
        keepRestore()
        pending?.cancel()
        this.address = address
        val zeros = List(layout.bands.size) { 0.0 }
        val saved = loadSetting(address, layout)
        _state.value = EqState(
            model,
            layout,
            builtIns(layout, target) + loadProfiles(model.code, layout),
            saved ?: EqSetting(if (target.hasStock) EqProfile.STOCK else null, zeros),
            known = saved != null && !target.reportsEq,
            target = target,
        )
        restoreIfDue()
    }

    /**
     * [layout] over the bands the earbuds at [address] had the first time this phone read them: for earbuds whose bands are their own, so what the user
     * moved can still be put back. The first read is kept; it is taken again only when the number of bands changes.
     */
    private fun firstBands(address: String, layout: EqLayout, now: List<EqBand>): EqLayout {
        if (now.size != layout.bands.size) return layout
        val kept = try {
            prefs.get(KEY_BANDS + address)?.let { text -> readTune(Stored.objectOf(text), now.size) }
        } catch (_: IllegalArgumentException) {
            null
        }
        val first = kept ?: now.map { EqBandTune(it.hz, hundredths(it.q)) }.also {
            prefs.put(KEY_BANDS + address, buildJsonObject { putTune(it) }.toString())
        }
        val moved = layout.tuned(first)
        // Presets drawn on the bands the earbuds hold now are drawn on the first ones instead.
        val presets = layout.presets.map { p ->
            if (p.bands.size == layout.bands.size && p.bands.indices.all { p.bands[it].hz == layout.bands[it].hz && p.bands[it].q == layout.bands[it].q }) {
                p.copy(bands = p.bands.mapIndexed { i, b -> b.copy(hz = first[i].hz, q = first[i].q) })
            } else {
                p
            }
        }
        return moved.copy(presets = presets)
    }

    /**
     * The EQ earbuds that report theirs hold now: one of the model's presets ([profileId]) or a
     * custom curve ([gains] in dB, to the target's step). Ignored while a change from this phone is on its way,
     * so an older report does not undo it.
     */
    fun reported(profileId: String?, gains: List<Double>, tune: List<EqBandTune>? = null) {
        val s = _state.value ?: return
        if (!s.target.reportsEq || gains.size != s.layout.bands.size) return
        if (pending?.isActive == true || sentAt?.let { it.elapsedNow().inWholeMilliseconds < SETTLE_MS } == true) return
        // A custom curve that matches the profile it came from keeps that profile's name.
        // Earbuds that report their bands say where they are; the others leave them as this phone set them.
        val held = if (profileId == null && tune != null && s.target.tuning != null) {
            normalized(s.layout, tune.map { EqBandTune(it.hz, hundredths(it.q)) })
        } else {
            s.setting.tune
        }
        val id = profileId ?: s.setting.profileId?.takeIf { id -> s.profiles.any { it.id == id && it.preset == null && it.gains == gains && it.tune == held } }
        val setting = s.setting.copy(profileId = id, gains = gains, tune = held)
        if (setting == s.setting && s.known) return
        _state.value = s.copy(setting = setting, known = true)
    }

    /**
     * Sends again the custom curve this phone last set on [address], if that is what it last set:
     * for earbuds that report they hold a custom curve but forget the curve itself when they power
     * off (Galaxy Buds), once per connection. Nothing when this phone never set one.
     */
    fun resendCustom(address: String) {
        val s = _state.value ?: return
        if (this.address != address || !s.target.hasCustom) return
        val saved = loadSetting(address, s.layout) ?: return
        if (s.profiles.firstOrNull { it.id == saved.profileId }?.preset != null) return
        _state.value = s.copy(setting = saved, known = true)
        send(s.target.frames(s.layout, saved, null))
        sentAt = TimeSource.Monotonic.markNow()
    }

    /**
     * The channel to [address] has just opened. The earbuds cannot report their EQ and
     * another app may have changed it, so what this phone last sent goes out again,
     * [RESTORE_AFTER_MS] later, as the official app does. Nothing goes to earbuds this
     * phone has never set.
     */
    fun channelOpened(address: String) {
        reopened = address
        restoreIfDue()
    }

    /**
     * The EQ is opened again (the firmware named another model entry, the earbuds listed other bands) while the setting was
     * still waiting to go back: it is due again for the screen that opens next, not dropped with the wait.
     */
    private fun keepRestore() {
        val waiting = restoring ?: return
        restoring = null
        if (pending?.isActive != true) return
        pending?.cancel()
        reopened = waiting
    }

    private fun restoreIfDue() {
        val s = _state.value ?: return
        if (reopened == null || reopened != address) return
        reopened = null
        if (!s.known || s.target.reportsEq || !s.target.restoresOnConnect) return
        pending?.cancel()
        restoring = address
        pending = scope.launch {
            delay(RESTORE_AFTER_MS)
            restoring = null
            _state.value?.let { send(framesOf(it, it.setting)) }
            sentAt = TimeSource.Monotonic.markNow()
        }
    }

    override fun select(profile: EqProfile) {
        val s = _state.value ?: return
        // A preset keeps the last user gains in the setting, so New and edits start from them.
        apply(if (profile.preset != null) s.setting.copy(profileId = profile.id) else s.setting.copy(profileId = profile.id, gains = profile.gains, tune = profile.tune))
    }

    override fun startNew() {
        val s = _state.value ?: return
        apply(s.setting.copy(profileId = null, gains = List(s.layout.bands.size) { 0.0 }, tune = null))
    }

    override fun setGain(band: Int, db: Double) {
        val s = _state.value ?: return
        if (band !in s.layout.bands.indices || s.preset != null) return
        val gains = s.setting.gains.toMutableList()
        gains[band] = snap(db, s.target.gainStepDb, s.layout.userRangeDb)
        apply(s.setting.copy(gains = gains))
    }

    override fun setPreamp(db: Int) {
        val s = _state.value ?: return
        apply(s.setting.copy(preampDb = db.coerceIn(PREAMP_MIN_DB, 0)))
    }

    override fun setBand(band: Int, hz: Int, q: Double) {
        val s = _state.value ?: return
        val tuning = s.target.tuning ?: return
        if (band !in s.layout.bands.indices || s.preset != null) return
        val range = s.hzRange(band)
        val tune = s.bands.map { EqBandTune(it.hz, it.q) }.toMutableList()
        // Only what changed is brought into range: a model's own Q or frequency outside it stays until the user moves it.
        val old = tune[band]
        tune[band] = EqBandTune(
            if (hz == old.hz) old.hz else hz.coerceIn(range.first, range.last),
            when (q) {
                old.q -> old.q
                s.layout.bands[band].q -> q
                else -> tuning.snapQ(q)
            },
        )
        apply(s.setting.copy(tune = normalized(s.layout, tune)))
    }

    override fun resetBands() {
        val s = _state.value ?: return
        if (s.preset != null || s.setting.tune == null) return
        apply(s.setting.copy(tune = null))
    }

    override fun save(name: String) {
        val s = _state.value ?: return
        if (s.preset != null) return
        val clean = name.trim().take(MAX_NAME)
        if (clean.isEmpty()) return
        val profile = EqProfile(EqProfile.USER + clean, clean, s.setting.gains, tune = s.setting.tune)
        val profiles = s.profiles.filter { it.id != profile.id } + profile
        _state.value = s.copy(profiles = profiles, setting = s.setting.copy(profileId = profile.id))
        storeProfiles(s.model.code, profiles)
        storeSetting()
    }

    override fun applyCurve(name: String, gains: List<Int>) {
        val s = _state.value ?: return
        if (gains.size != s.layout.bands.size) return
        val r = s.layout.userRangeDb
        apply(s.setting.copy(profileId = null, gains = gains.map { it.coerceIn(-r, r).toDouble() }, tune = null))
        save(name)
    }

    override fun preview(gains: List<Int>) = previewDb(gains.map(Int::toDouble))

    override fun previewDb(gains: List<Double>, tune: List<EqBandTune>?) {
        val s = _state.value ?: return
        if (gains.size != s.layout.bands.size) return
        apply(s.setting.copy(profileId = null, gains = gains.map { snap(it, s.target.gainStepDb, s.layout.userRangeDb) }, tune = tune))
    }

    override fun delete(profile: EqProfile) {
        val s = _state.value ?: return
        if (profile.builtIn) return
        val profiles = s.profiles.filter { it.id != profile.id }
        val setting = if (s.setting.profileId == profile.id) s.setting.copy(profileId = null) else s.setting
        _state.value = s.copy(profiles = profiles, setting = setting)
        storeProfiles(s.model.code, profiles)
        storeSetting()
    }

    override fun exportJson(): String {
        val s = _state.value ?: return ""
        val name = s.basis?.takeIf { !it.builtIn }?.name ?: "PairFree EQ"
        return Stored.printed(
            buildJsonObject {
                put("format", FORMAT)
                put("version", 1)
                put("model", s.model.code)
                put("name", name)
                put("bands_hz", JsonArray(s.layout.bands.map { JsonPrimitive(it.hz) }))
                put("gains_db", JsonArray(s.setting.gains.map(Stored::number)))
                put("preamp_db", s.setting.preampDb)
                // For equalizers whose bands the user may move. bands_hz stays the model's own, which says what the file is for.
                s.setting.tune?.let { tune ->
                    put("tuned_hz", JsonArray(tune.map { JsonPrimitive(it.hz) }))
                    put("q", JsonArray(tune.map { Stored.number(it.q) }))
                }
            },
        )
    }

    override fun importJson(text: String): Boolean {
        val s = _state.value ?: return false
        return try {
            val json = Stored.objectOf(text)
            if (json.optString("format") !in FORMATS || json.optInt("version") != 1) return false
            val hz = json.array("bands_hz").ints()
            if (hz != s.layout.bands.map { it.hz }) return false
            val range = -s.layout.userRangeDb..s.layout.userRangeDb
            val gains = json.array("gains_db").doubles().map { snap(it, s.target.gainStepDb, range.last) }
            // One gain per band: a file with fewer or more would break the curve the screen draws.
            if (gains.size != hz.size) return false
            val name = json.optString("name").trim().take(MAX_NAME).ifEmpty { importedName().take(MAX_NAME) }
            val tune = if (json["tuned_hz"] == null && json["q"] == null) {
                null
            } else {
                val tuning = s.target.tuning ?: return false
                val at = json.array("tuned_hz").ints()
                val q = json.array("q").doubles()
                if (at.size != hz.size || q.size != hz.size) return false
                if (at.any { it !in tuning.minHz..tuning.maxHz } || at.zipWithNext().any { (a, b) -> a >= b }) return false
                normalized(s.layout, at.indices.map { EqBandTune(at[it], tuning.snapQ(q[it])) })
            }
            val profile = EqProfile(EqProfile.USER + name, name, gains, tune = tune)
            val profiles = s.profiles.filter { it.id != profile.id } + profile
            _state.value = s.copy(profiles = profiles)
            storeProfiles(s.model.code, profiles)
            apply(EqSetting(profile.id, gains, json.optInt("preamp_db", 0).coerceIn(PREAMP_MIN_DB, 0), tune))
            true
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private fun apply(setting: EqSetting) {
        val s = _state.value ?: return
        _state.value = s.copy(setting = setting, known = true)
        storeSetting()
        // A change made while the setting waited to go back replaces it: the change itself goes out.
        restoring = null
        pending?.cancel()
        pending = scope.launch {
            delay(SEND_AFTER_MS)
            send(framesOf(s, setting))
            sentAt = TimeSource.Monotonic.markNow()
        }
    }

    private fun framesOf(s: EqState, setting: EqSetting): List<ByteArray> =
        s.target.frames(s.layout, setting, s.profiles.firstOrNull { it.id == setting.profileId }?.preset)

    // Storage: one JSON value per model for saved profiles, one per pair of earbuds for the setting.

    fun loadProfiles(code: String, layout: EqLayout): List<EqProfile> = try {
        Stored.arrayOf(prefs.get(KEY_PROFILES + code) ?: "[]").objects().mapNotNull { o ->
            val gains = o.array("gains").doubles()
            if (gains.size != layout.bands.size) null else EqProfile(EqProfile.USER + o.string("name"), o.string("name"), gains, tune = storedTune(o, layout))
        }
    } catch (_: IllegalArgumentException) {
        emptyList()
    }

    private fun storeProfiles(code: String, profiles: List<EqProfile>) {
        val array = buildJsonArray {
            for (p in profiles.filter { !it.builtIn }) {
                add(buildJsonObject { put("name", p.name); put("gains", JsonArray(p.gains.map(Stored::number))); p.tune?.let { putTune(it) } })
            }
        }
        prefs.put(KEY_PROFILES + code, array.toString())
    }

    private fun loadSetting(address: String, layout: EqLayout): EqSetting? = try {
        prefs.get(KEY_SETTING + address)?.let { text ->
            val o = Stored.objectOf(text)
            val gains = o.array("gains").doubles()
            if (gains.size != layout.bands.size) null
            else EqSetting(o.optString("profile").ifEmpty { null }, gains, o.optInt("preamp", 0), storedTune(o, layout))
        }
    } catch (_: IllegalArgumentException) {
        null
    }

    /** Stores the setting, once this phone has sent one; until then there is nothing to put back. */
    private fun storeSetting() {
        val a = address ?: return
        val setting = _state.value?.takeIf { it.known }?.setting ?: return
        val o = buildJsonObject {
            put("profile", setting.profileId ?: "")
            put("gains", JsonArray(setting.gains.map(Stored::number)))
            put("preamp", setting.preampDb)
            setting.tune?.let { putTune(it) }
        }
        prefs.put(KEY_SETTING + a, o.toString())
    }

    private fun JsonObjectBuilder.putTune(tune: List<EqBandTune>) {
        put("hz", JsonArray(tune.map { JsonPrimitive(it.hz) }))
        put("q", JsonArray(tune.map { Stored.number(it.q) }))
    }

    private fun storedTune(o: JsonObject, layout: EqLayout): List<EqBandTune>? = readTune(o, layout.bands.size)?.let { normalized(layout, it) }

    private fun readTune(o: JsonObject, bands: Int): List<EqBandTune>? {
        if (o["hz"] == null || o["q"] == null) return null
        val hz = o.array("hz").ints()
        val q = o.array("q").doubles()
        if (hz.size != bands || q.size != hz.size) return null
        return hz.indices.map { EqBandTune(hz[it], q[it]) }
    }

    /** Q as the earbuds give it, to two decimals: they hold it in their own fractions. */
    private fun hundredths(q: Double): Double = floor(q * 100 + 0.5) / 100

    companion object {
        /** [tune], or null when it is the model's own bands: an equalizer whose bands were not moved is stored, sent and matched as before. */
        fun normalized(layout: EqLayout, tune: List<EqBandTune>): List<EqBandTune>? =
            tune.takeIf { t ->
                t.size == layout.bands.size && t.indices.any { t[it].hz != layout.bands[it].hz || abs(t[it].q - layout.bands[it].q) > Q_SAME }
            }

        private const val Q_SAME = 0.005

        /** Wait this long after the last change before sending; a drag sends once it settles. */
        const val SEND_AFTER_MS = 300L

        /** After the channel opens, the setting goes back this much later; the official app takes about 2.5 s. */
        const val RESTORE_AFTER_MS = 2_500L

        /** After a send, reports from the earbuds are ignored this long; the state they send back then confirms it. */
        const val SETTLE_MS = 2_000L

        /** The preamp only lowers the master gain, never raises it. */
        const val PREAMP_MIN_DB = -6

        /** [db] on the grid of [step] dB, within plus or minus [range]. */
        fun snap(db: Double, step: Double, range: Int): Double = (floor(db / step + 0.5) * step).coerceIn(-range.toDouble(), range.toDouble())

        const val FORMAT = "pairfree-eq"

        /** Profile files this app reads: its own, and those exported while it was called SoundPeter. */
        val FORMATS = setOf(FORMAT, "soundpeter-eq")
        private const val MAX_NAME = 24
        private const val KEY_PROFILES = "eq_profiles_"
        private const val KEY_SETTING = "eq_setting_"
        private const val KEY_BANDS = "eq_bands_"

        /** Stock, the base curve alone (the earbuds' own tuning) where [target] has one, then the model's presets. */
        fun builtIns(layout: EqLayout, target: EqTarget): List<EqProfile> {
            val zeros = List(layout.bands.size) { 0.0 }
            val stock = if (target.hasStock) listOf(EqProfile(EqProfile.STOCK, "Stock", zeros)) else emptyList()
            return stock + layout.presets.map { EqProfile(EqProfile.PRESET + it.name, it.name, zeros, it) }
        }
    }
}
