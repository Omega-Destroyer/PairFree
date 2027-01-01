package io.github.omegadestroyer.pairfree.protocol

import io.github.omegadestroyer.pairfree.protocol.bang_olufsen.BangOlufsenModels
import io.github.omegadestroyer.pairfree.protocol.baseus.BaseusModels
import io.github.omegadestroyer.pairfree.protocol.beyerdynamic.BeyerModels
import io.github.omegadestroyer.pairfree.protocol.boat.BoatModels
import io.github.omegadestroyer.pairfree.protocol.cambridge.CambridgeModels
import io.github.omegadestroyer.pairfree.protocol.denon.DenonCatalog
import io.github.omegadestroyer.pairfree.protocol.edifier.EdifierModels
import io.github.omegadestroyer.pairfree.protocol.epos.EposModels
import io.github.omegadestroyer.pairfree.protocol.fairbuds.FairbudsModel
import io.github.omegadestroyer.pairfree.protocol.goboult.GoboultModels
import io.github.omegadestroyer.pairfree.protocol.hoco.HocoModels
import io.github.omegadestroyer.pairfree.protocol.honor.HonorModels
import io.github.omegadestroyer.pairfree.protocol.kz.KzModels
import io.github.omegadestroyer.pairfree.protocol.lenovo.LenovoModels
import io.github.omegadestroyer.pairfree.protocol.motorola.MotorolaModels
import io.github.omegadestroyer.pairfree.protocol.oneplus.OneplusModels
import io.github.omegadestroyer.pairfree.protocol.oneplus.OneplusWire

import io.github.omegadestroyer.pairfree.protocol.apple.AppleModels
import io.github.omegadestroyer.pairfree.protocol.apple.AppleWire
import io.github.omegadestroyer.pairfree.protocol.bose.BoseModels
import io.github.omegadestroyer.pairfree.protocol.earfun.EarfunModels
import io.github.omegadestroyer.pairfree.protocol.dell.DellProduct
import io.github.omegadestroyer.pairfree.protocol.huawei.HuaweiModels
import io.github.omegadestroyer.pairfree.protocol.jabra.JabraModels
import io.github.omegadestroyer.pairfree.protocol.jabra.fromName
import io.github.omegadestroyer.pairfree.protocol.jbl.AvneraModels
import io.github.omegadestroyer.pairfree.protocol.jbl.JblModels
import io.github.omegadestroyer.pairfree.protocol.nothing.NothingModels
import io.github.omegadestroyer.pairfree.protocol.nothing.NothingWire
import io.github.omegadestroyer.pairfree.protocol.onemore.OneMoreModels
import io.github.omegadestroyer.pairfree.protocol.philips.PhilipsModels
import io.github.omegadestroyer.pairfree.protocol.pixel.PixelModels
import io.github.omegadestroyer.pairfree.protocol.qcy.QcyModels
import io.github.omegadestroyer.pairfree.protocol.samsung.SamsungModels
import io.github.omegadestroyer.pairfree.protocol.sennheiser.Gaia2Models
import io.github.omegadestroyer.pairfree.protocol.sennheiser.Gaia2Wire
import io.github.omegadestroyer.pairfree.protocol.sennheiser.NautilusModels
import io.github.omegadestroyer.pairfree.protocol.sennheiser.NautilusWire
import io.github.omegadestroyer.pairfree.protocol.sennheiser.SennheiserModels
import io.github.omegadestroyer.pairfree.protocol.moondrop.MoondropModels
import io.github.omegadestroyer.pairfree.protocol.sennheiser.SennheiserWire
import io.github.omegadestroyer.pairfree.protocol.shokz.ShokzModels
import io.github.omegadestroyer.pairfree.protocol.sony.SonyModels
import io.github.omegadestroyer.pairfree.protocol.sony.SonyWire
import io.github.omegadestroyer.pairfree.protocol.skullcandy.SkullcandyModels
import io.github.omegadestroyer.pairfree.protocol.skullcandy.SkullcandyServices
import io.github.omegadestroyer.pairfree.protocol.soundcore.SoundcoreModels
import io.github.omegadestroyer.pairfree.protocol.technics.TechnicsModels
import io.github.omegadestroyer.pairfree.protocol.teufel.TeufelModels
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoModels
import io.github.omegadestroyer.pairfree.protocol.ugreen.UgreenModels
import io.github.omegadestroyer.pairfree.protocol.vivo.VivoModels
import io.github.omegadestroyer.pairfree.protocol.walkers.WalkersModels
import io.github.omegadestroyer.pairfree.protocol.xiaomi.XiaomiModels
import io.github.omegadestroyer.pairfree.protocol.yandex.YandexModels
import io.github.omegadestroyer.pairfree.protocol.yandex.YandexWire

/** The brands PairFree controls. */
public enum class Maker { SOUNDPEATS, SOUNDCORE, SAMSUNG, SONY, BOSE, JBL, APPLE, NOTHING, PIXEL, QCY, ONEMORE, EARFUN, CAMBRIDGE, ONEPLUS, SENNHEISER, JABRA, SKULLCANDY, HUAWEI, BASEUS, DELL, FAIRBUDS, MOONDROP, YANDEX, BEYERDYNAMIC, TEUFEL, MOTOROLA, KZ, XIAOMI, TOZO, WALKERS, EPOS, HONOR, BOAT, GOBOULT, TECHNICS, HOCO, LENOVO, SHOKZ, PHILIPS, UGREEN, EDIFIER, VIVO, DENON, BANG_OLUFSEN }

/**
 * Which brand a paired device is, from what Android keeps for it: its Bluetooth name and the services it lists
 * (data/identify.json, docs/DESIGN.md, Finding the earbuds). Brand first, model later: each brand's own code then
 * picks the model, and its protocol reports the model once connected.
 *
 * 1. A name in the not-ours list ([IdentifyTables.NOT_OURS]) is no brand of ours.
 * 2. A service only one brand's devices list decides; with two such brands the name (steps 3 and 4) decides between those two, else nothing.
 * 3. Else a whole word of the name that is one brand's ([IdentifyTables.BRAND_WORDS]).
 * 4. Else the name is exactly a model name of one brand (Sony's as Sony matches them: its names hold no brand word).
 * 5. Else a brand word that is also a person's name ([IdentifyTables.WEAK_BRANDS]: "Walker's"), so that "Walker's AirPods" stays Apple's.
 *
 * Two brands claiming a device at any step leave it out rather than guess.
 */
public object Identify {
    public fun maker(name: String, uuids: List<String>): Maker? {
        val n = name.trim()
        val words = words(n)
        if (IdentifyTables.NOT_OURS.any { phrase -> containsPhrase(words, words(phrase)) }) return null
        val lowerUuids = uuids.map { it.lowercase() }
        val byService = Maker.entries.filter { hasOwnService(it, lowerUuids) }
        // Two brands' services on one device (a user's "Nothing Ear" listed Nothing's and another brand's, issue #30) are told apart by the name, never guessed.
        val only = byService.singleOrNull()
        // EPOS' headsets open the same serial service as Sennheiser's Nautilus headphones (EPOS was Sennheiser's headset line), so a name of EPOS' decides over it.
        if (only == Maker.SENNHEISER && (EposModels.fromName(n) != null || byName(listOf(Maker.EPOS), n, words)?.value == Maker.EPOS)) return Maker.EPOS
        if (only != null && only != Maker.ONEPLUS) return only
        // OnePlus's service may sit on other makers' OPPO-based chips (a hypothesis for issue #30), so a name that is another brand's decides over it.
        if (only == Maker.ONEPLUS) return byName(Maker.entries.filter { it != Maker.ONEPLUS }, n, words)?.value ?: Maker.ONEPLUS
        return byName(byService.ifEmpty { Maker.entries }, n, words)?.value
    }

    /** Steps 3 to 5 over [candidates]: a brand word of the name, else the name as a model name, else a word that is also a person's name; null when none says. */
    private fun byName(all: List<Maker>, name: String, words: List<String>): Claim? {
        fun byWord(m: Maker) = brandWordLists.getValue(m.name).any { phrase -> containsPhrase(words, phrase) }
        // HONOR's FlyPods hold Huawei's word; a name HONOR's own words claim is HONOR's.
        val candidates = if (Maker.HONOR in all && byWord(Maker.HONOR)) all - Maker.HUAWEI else all
        return single(candidates.filter { it.name !in IdentifyTables.WEAK_BRANDS && byWord(it) })
            ?: single(candidates.filter { modelName(it, name) })
            ?: single(candidates.filter { it.name in IdentifyTables.WEAK_BRANDS && byWord(it) })
    }

    /** The one maker in [makers]; null inside when two or more claim it (left out), and no result when none does. */
    private fun single(makers: List<Maker>): Claim? = when (makers.size) {
        0 -> null
        1 -> Claim(makers[0])
        else -> Claim(null)
    }

    private class Claim(val value: Maker?)

    /** [list] is already lowercase (the caller lowercases the device's UUIDs once for every brand). */
    private fun hasOwnService(m: Maker, list: List<String>): Boolean {
        return when (m) {
            Maker.SOUNDCORE -> list.any(SoundcoreModels::isVendorService)
            Maker.SAMSUNG -> SamsungModels.hasOwnService(list)
            Maker.SONY -> SonyWire.SET1_SERVICE.lowercase() in list || SonyWire.SET2_SERVICE.lowercase() in list
            Maker.BOSE -> BoseModels.hasService(list)
            Maker.APPLE -> AppleWire.SERVICE_UUID.lowercase() in list
            Maker.NOTHING -> NothingWire.SERVICE_UUID.lowercase() in list
            Maker.ONEPLUS -> OneplusWire.SPP_UUID.lowercase() in list
            Maker.PIXEL -> PixelModels.hasService(list) || PixelModels.isFirstGeneration(list)
            // Sennheiser's GAIA 3 serial service (its own UUID, not Qualcomm's) and the one that differs in its last letter for GAIA v2: Smart Control opens them.
            Maker.SENNHEISER -> SennheiserWire.CLASSIC_UUID.lowercase() in list || Gaia2Wire.SPP_UUID.lowercase() in list || NautilusWire.SPP_UUID.lowercase() in list
            // The standard serial service, and Airoha's and JieLi's, which other brands' earbuds offer too.
            // Skullcandy's own serial services: the AT one its Airoha earbuds list and Bragi's RPC one (docs/skullcandy/PROTOCOL.md section 9).
            Maker.SKULLCANDY -> SkullcandyServices.AT.lowercase() in list || SkullcandyServices.RPC.lowercase() in list
            Maker.BEYERDYNAMIC -> BeyerModels.ownService(list) != null
            Maker.SOUNDPEATS, Maker.JBL, Maker.QCY, Maker.ONEMORE, Maker.EARFUN, Maker.CAMBRIDGE, Maker.JABRA, Maker.HUAWEI, Maker.BASEUS, Maker.DELL, Maker.FAIRBUDS, Maker.MOONDROP, Maker.TEUFEL, Maker.MOTOROLA, Maker.KZ, Maker.XIAOMI, Maker.TOZO, Maker.WALKERS, Maker.EPOS, Maker.HONOR, Maker.BOAT, Maker.GOBOULT, Maker.TECHNICS, Maker.HOCO, Maker.LENOVO, Maker.SHOKZ, Maker.PHILIPS, Maker.UGREEN, Maker.EDIFIER, Maker.VIVO, Maker.DENON, Maker.BANG_OLUFSEN -> false
            // Yandex's state service (the same one a Drops earbud lists over GATT on the classic radio, docs/yandex/PROTOCOL.md section 2).
            Maker.YANDEX -> YandexWire.SERVICE.lowercase() in list
        }
    }

    private fun modelName(m: Maker, name: String): Boolean = when (m) {
        Maker.SOUNDPEATS -> Models.find(null, name) != null
        Maker.SOUNDCORE -> SoundcoreModels.fromName(name) != null
        Maker.SONY -> SonyModels.fromName(name) != null
        Maker.JBL -> JblModels.fromName(name) != null || AvneraModels.fromName(name) != null
        Maker.NOTHING -> NothingModels.fromName(name) != null
        Maker.PIXEL -> PixelModels.fromName(name) != null
        Maker.QCY -> QcyModels.fromName(name).isNotEmpty()
        Maker.ONEMORE -> OneMoreModels.fromName(name) != null
        Maker.EARFUN -> EarfunModels.fromName(name) != null
        Maker.CAMBRIDGE -> CambridgeModels.fromName(name) != null
        Maker.FAIRBUDS -> FairbudsModel.fromName(name) != null
        Maker.ONEPLUS -> OneplusModels.fromName(name) != null
        Maker.JABRA -> JabraModels.fromName(name) != null
        Maker.DELL -> DellProduct.fromName(name) != null
        Maker.MOONDROP -> MoondropModels.fromName(name) != null
        Maker.HUAWEI -> HuaweiModels.fromName(name) != null
        Maker.SKULLCANDY -> SkullcandyModels.fromName(name) != null
        Maker.BASEUS -> BaseusModels.fromName(name)?.supported == true
        Maker.BEYERDYNAMIC -> BeyerModels.fromName(name) != null
        Maker.SENNHEISER -> SennheiserModels.fromName(name) != null || Gaia2Models.fromName(name) != null || NautilusModels.fromName(name) != null
        // Galaxy Buds names hold "Galaxy"; Bose's "Bose"; the Beats that speak B2P are known by name.
        Maker.APPLE -> AppleModels.b2p(name) != null || AppleModels.bcd(name) != null
        Maker.YANDEX -> YandexModels.fromName(name) != null
        Maker.TEUFEL -> TeufelModels.fromName(name) != null
        Maker.MOTOROLA -> MotorolaModels.fromName(name) != null
        Maker.KZ -> KzModels.fromName(name) != null
        Maker.XIAOMI -> XiaomiModels.fromName(name) != null
        Maker.TOZO -> TozoModels.fromName(name) != null
        Maker.WALKERS -> WalkersModels.fromName(name) != null
        // "C20" and "C50" alone say nothing of the brand: they are EPOS' only with its serial service (above).
        Maker.EPOS -> EposModels.fromName(name) != null && !name.trim().uppercase().removePrefix("LE-").let { it == "C20" || it == "C50" }
        Maker.HONOR -> HonorModels.fromName(name) != null
        Maker.BOAT -> BoatModels.fromName(name) != null
        Maker.GOBOULT -> GoboultModels.fromName(name) != null
        // Also a later product with the headphone code "EAH-" (the catalogue names all have it).
        Maker.TECHNICS -> TechnicsModels.fromName(name) != null || TechnicsModels.looksLikeHeadphone(name)
        Maker.HOCO -> HocoModels.fromName(name) != null
        Maker.LENOVO -> LenovoModels.fromName(name) != null
        Maker.SHOKZ -> ShokzModels.fromName(name) != null
        Maker.PHILIPS -> PhilipsModels.fromName(name) != null
        Maker.UGREEN -> UgreenModels.fromName(name) != null
        Maker.EDIFIER -> EdifierModels.fromName(name) != null
        Maker.VIVO -> VivoModels.fromName(name) != null
        Maker.DENON -> DenonCatalog.fromName(name) != null
        Maker.BANG_OLUFSEN -> BangOlufsenModels.fromName(name) != null
        Maker.SAMSUNG, Maker.BOSE -> false
    }

    private val WORD_SPLIT = Regex("[^A-Z0-9+\u0400-\u04FF]+")

    /** The name's words, upper case: letters (Latin and Cyrillic), digits and +, split at anything else. */
    private fun words(s: String): List<String> = s.uppercase().split(WORD_SPLIT).filter { it.isNotEmpty() }

    /** Every brand's own words, pre-split, so a scan's repeated [maker] calls don't re-split the same phrases. */
    private val brandWordLists: Map<String, List<List<String>>> by lazy {
        Maker.entries.associate { it.name to IdentifyTables.BRAND_WORDS.getValue(it.name).map { phrase -> words(phrase) } }
    }

    private fun containsPhrase(words: List<String>, phrase: List<String>): Boolean =
        phrase.isNotEmpty() && (0..words.size - phrase.size).any { i -> phrase.indices.all { words[i + it] == phrase[it] } }
}
