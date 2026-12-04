package io.github.omegadestroyer.pairfree.protocol.skullcandy

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.Value

/** True for the three Qualcomm models whose Skullcandy app service is `SKDYCrusherService`, which speaks Qualcomm's GAIA (Crusher ANC, Crusher Evo, Crusher 540 Active; docs/skullcandy/PROTOCOL.md section 17). */
public val SkullcandyProduct.usesGaia: Boolean get() = usesQualcomm && name in GAIA_NAMES

private val GAIA_NAMES = setOf("Crusher ANC", "Crusher Evo", "Crusher 540 Active")

/** True for the three Qualcomm models that speak the app's C-Chip frames (Indy Fuel, Indy Evo, Push Ultra: `SKDYEarbudService`). */
public val SkullcandyProduct.usesCChip: Boolean get() = usesQualcomm && !usesGaia

/**
 * The GAIA frames of the Crusher ANC, Crusher Evo and Crusher 540 Active, read from Skullcandy 5.0.6 (`SKDYGaiaCommand`, `SKDYCrusherService`): the vendor id `00 0A`, the command id
 * (big-endian) and the payload, written to the characteristic `...1101` of the service `...1100` and answered on `...1102`; no start byte, length or checksum.
 */
public object SkullcandyGaia {
    public const val VENDOR: Int = 0x000A

    /** Reads the equaliser preset (no payload), and sets it (one byte: the preset's number). */
    public const val EQ_GET: Int = 0x0294
    public const val EQ_SET: Int = 0x0214

    public fun frame(command: Int, vararg payload: Int): ByteArray =
        byteArrayOf((VENDOR shr 8).toByte(), VENDOR.toByte(), (command shr 8).toByte(), command.toByte()) + ByteArray(payload.size) { payload[it].toByte() }

    /** One reply: the command it answers (the response bit of the command word cleared, as the app does) and its payload. */
    public class Reply(public val command: Int, public val payload: ByteArray) {
        /**
         * The value a read answers with. The app reads the payload's second byte (`payload[1]`), the first being Qualcomm's status of an acknowledgement; a frame without a status carries it first,
         * so the last byte is the value either way (inference: no recording of these earbuds yet).
         */
        public val value: Int? get() = payload.lastOrNull()?.toInt()?.and(0xFF)
    }

    /** The reply a notification holds, or null for anything that is not a GAIA frame of vendor `00 0A` (the battery level arrives as one byte). */
    public fun parse(bytes: ByteArray): Reply? {
        if (bytes.size < 4 || bytes[0].toInt() != 0 || bytes[1].toInt() != VENDOR) return null
        val command = ((bytes[2].toInt() and 0x0F) shl 8) or (bytes[3].toInt() and 0xFF)
        return Reply(command, bytes.copyOfRange(4, bytes.size))
    }

    /** The preset numbers the app sends (`SKDYEqualizerModeUtils.valueForFeature`): Music, Podcast, Movie; the Crusher ANC has no equaliser feature, its numbers are kept as the app has them. */
    public fun presets(product: SkullcandyProduct): List<Pair<String, Int>> =
        if (product.name == "Crusher ANC") listOf("Music" to 0, "Podcast" to 2, "Movie" to 3) else listOf("Music" to 0, "Podcast" to 1, "Movie" to 2)
}

/**
 * The conversation with the Crusher ANC, Crusher Evo and Crusher 540 Active: the battery from the standard Battery Level characteristic (one byte, delivered by the channel; the app sets both sides to it),
 * and for the Evo and the 540 Active, which the app gives `definedEqualizer`, the preset read (`02 94`) and set (`02 14`). The app's service has code for noise cancelling, ambient mode and custom
 * equaliser bands too, but none of the three models' feature lists reaches it, so none of it is sent. Only these two frames go out ([allowed]).
 */
public class SkullcandyGaiaTalk(public val product: SkullcandyProduct) : SessionTalk<ByteArray>() {
    override val pacing: Pacing = Pacing(replyMs = 5000, gapMs = 200, startGapMs = 200, pollMs = 5000, resends = 1)

    private var current = EarbudState()
    override val state: EarbudState get() = current
    override val groups: List<SettingGroup> get() = listOfNotNull(SkullcandyTile.group(product))

    public val hasEq: Boolean = "definedEqualizer" in product.features
    private var mode: Int? = null
    private var readBacks: List<ByteArray> = emptyList()

    /** The last payload of each command, for the device report. */
    public val replies: MutableMap<String, ByteArray> = LinkedHashMap()

    public val eqPresets: List<Pair<String, Int>> = if (hasEq) SkullcandyGaia.presets(product) else emptyList()

    public val eqPresetName: String? get() = mode?.let { m -> eqPresets.firstOrNull { it.second == m }?.first }

    override val eq: Any? get() = mode

    override fun start(): List<ByteArray> = if (hasEq) listOf(SkullcandyGaia.frame(SkullcandyGaia.EQ_GET)) else emptyList()

    override fun poll(): List<ByteArray> = start()

    override fun allowed(message: ByteArray): Boolean {
        val r = SkullcandyGaia.parse(message) ?: return false
        return when (r.command) {
            SkullcandyGaia.EQ_GET -> hasEq && r.payload.isEmpty()
            SkullcandyGaia.EQ_SET -> hasEq && r.payload.size == 1 && (r.payload[0].toInt() and 0xFF) in eqPresets.map { it.second }
            else -> false
        }
    }

    override fun bytes(message: ByteArray): ByteArray = message

    override fun describe(message: ByteArray): String = "gaia ${SkullcandyGaia.parse(message)?.command?.toString(16) ?: "?"}"

    override fun answers(sent: ByteArray, got: Any): Boolean = (got as? SkullcandyGaia.Reply)?.command == SkullcandyGaia.parse(sent)?.command

    override fun takeReadBacks(): List<ByteArray> = readBacks.also { readBacks = emptyList() }

    override fun feed(bytes: ByteArray): Fed {
        // one byte is the Battery Level characteristic (2A19), a percentage
        if (bytes.size == 1) {
            var changed = false
            guarded { changed = level((bytes[0].toInt() and 0xFF)) }
            return Fed(changed, emptyList())
        }
        val r = SkullcandyGaia.parse(bytes) ?: return Fed(false, emptyList())
        var changed = false
        guarded {
            replies[r.command.toString(16)] = r.payload
            if (r.command == SkullcandyGaia.EQ_GET) {
                val v = r.value
                if (v != null && eqPresets.any { it.second == v } && mode != v) { mode = v; changed = true }
            }
        }
        return Fed(changed, listOf(r))
    }

    private fun level(v: Int): Boolean {
        if (v !in 0..100) return false
        val next = current.values + (Command.BATTERY_LEFT to Value.Number(v))
        if (next == current.values) return false
        current = current.copy(values = next)
        return true
    }

    /** The frame that picks the preset [name], or null for a name the model does not have. */
    public fun eqPreset(name: String): List<ByteArray>? {
        val n = eqPresets.firstOrNull { it.first == name }?.second ?: return null
        mode = n
        readBacks = listOf(SkullcandyGaia.frame(SkullcandyGaia.EQ_GET))
        return listOf(SkullcandyGaia.frame(SkullcandyGaia.EQ_SET, n))
    }
}

/** The Sound tab's view of the three presets of the Crusher Evo and the 540 Active; they take no custom curve. */
public class SkullcandyGaiaBandEq(private val talk: SkullcandyGaiaTalk) : BandEq {
    override val eqBandsHz: List<Int> = emptyList()
    override val eqRangeDb: Int = 0
    override val eqPresetNames: List<String> = talk.eqPresets.map { it.first }

    override fun eqPresetFrames(name: String): List<ByteArray>? = talk.eqPreset(name)

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = null

    override val eqReport: BandEqReport? get() = talk.eqPresetName?.let { BandEqReport(it, null) }
}
