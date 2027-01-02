package io.github.omegadestroyer.pairfree.protocol

/**
 * Placing a paired device whose name tells nothing (the user, or the brand's own app, renamed it) by the Bluetooth LE adverts of the same earbuds, as
 * the vendor's own app finds them (owner, 2026-12-15, issue #393; docs/DESIGN.md, Finding the earbuds, "Renamed earbuds"). A brand that has such an
 * advert gives an [AdvertRule] through its `BrandSpec.placeByAdvert`; [AdvertPlacer] holds the matching, with no Bluetooth in it.
 */
public interface AdvertRule {
    /** The brand whose adverts these are. */
    public val maker: Maker

    /** The Bluetooth company id the adverts carry their data under; unused when [raw]. */
    public val company: Int

    /**
     * True when the brand's app reads the whole advert record, whatever company id it sits under (EarFun's app searches every advert's bytes for the
     * paired address): [carries] and [modelName] then take the raw record, and the scan is not narrowed to a company id.
     */
    public val raw: Boolean get() = false

    /** True when the advert's manufacturer data [data] carries the classic [address] of paired earbuds, whether or not the model can be told from it. */
    public fun carries(data: ByteArray, address: String): Boolean

    /** The name of the model the advert says the earbuds at [address] are, written as the brand's own name matcher takes it, or null when the model is not one PairFree knows. */
    public fun modelName(data: ByteArray, address: String): String?
}

/** A paired device the adverts placed: [maker], and [name], the model's name the brand's code takes the model from. */
public data class AdvertPlacement(val maker: Maker, val name: String)

/** What a scan saw, for the report: only counts, sizes and company ids, never an address or the bytes of an advert beyond the first four. */
public data class AdvertScanSummary(
    val adverts: Int,
    val senders: Int,
    val sizes: Set<Int>,
    /** Per rule's maker: adverts under its company id. */
    val perMaker: Map<Maker, Int>,
    /** Adverts that carried a paired unplaced address but whose model the rule does not know. */
    val unknownModel: Int,
    /** The first four bytes of each distinct advert whose model was not known (the vendor id and what follows), lower case hex. */
    val unknownHeads: Set<String>,
) {
    public fun text(): String =
        if (adverts == 0) "scanned for renamed earbuds: no advert under any brand's company id at all"
        else "scanned for renamed earbuds: $adverts adverts from $senders sender${if (senders == 1) "" else "s"}, sizes $sizes, per brand ${perMaker.entries.joinToString { "${it.key.name.lowercase()} ${it.value}" }}" +
            if (unknownModel > 0) ", $unknownModel carried a paired address of a model PairFree does not know (starts ${unknownHeads.sorted().joinToString()})" else ""
}

public class AdvertPlacer(private val rules: List<AdvertRule>, private val unplaced: List<String>) {
    private val placed = mutableMapOf<String, MutableSet<AdvertPlacement>>()
    private val sizes = mutableSetOf<Int>()
    private val senders = HashSet<String>()
    private val perMaker = linkedMapOf<Maker, Int>()
    private val unknownHeads = mutableSetOf<String>()
    private var adverts = 0
    private var unknown = 0

    /** Takes one advert's whole record [record], from the sender [sender] (only counted), for the rules that read it whole. */
    public fun addRaw(record: ByteArray, sender: String) {
        // Every advert's whole record reaches these rules, so only one that holds a paired address says anything about the brand (#509, #520).
        take(rules.filter { rule -> rule.raw && unplaced.any { rule.carries(record, it) } }, record, sender)
    }

    /** Takes one advert: its manufacturer data [data] under [company], from the sender [sender] (only counted). */
    public fun add(company: Int, data: ByteArray, sender: String) {
        take(rules.filter { !it.raw && it.company == company }, data, sender)
    }

    private fun take(matching: List<AdvertRule>, data: ByteArray, sender: String) {
        if (matching.isEmpty()) return
        adverts++
        senders.add(sender)
        sizes.add(data.size)
        for (rule in matching) {
            perMaker[rule.maker] = (perMaker[rule.maker] ?: 0) + 1
            for (address in unplaced) {
                if (!rule.carries(data, address)) continue
                val name = rule.modelName(data, address)
                if (name == null) {
                    unknown++
                    unknownHeads.add(data.take(HEAD).joinToString("") { (it.toInt() and 0xFF).toString(HEX).padStart(2, '0') })
                } else {
                    placed.getOrPut(address.uppercase()) { mutableSetOf() }.add(AdvertPlacement(rule.maker, name))
                }
            }
        }
    }

    /**
     * The addresses placed, each with its one placement. Adverts that name two models for one address (two vendor ids from one sender
     * cannot happen for one pair, so it means a stray match) leave it out rather than guess.
     */
    public fun result(): Map<String, AdvertPlacement> = placed.filterValues { it.size == 1 }.mapValues { it.value.single() }

    public fun summary(): AdvertScanSummary = AdvertScanSummary(adverts, senders.size, sizes.sorted().toSet(), perMaker.toMap(), unknown, unknownHeads.toSet())

    private companion object {
        const val HEAD = 4
        const val HEX = 16
    }
}
