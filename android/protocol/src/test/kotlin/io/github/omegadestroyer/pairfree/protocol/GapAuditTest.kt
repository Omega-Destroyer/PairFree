package io.github.omegadestroyer.pairfree.protocol

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The vendor-app gap check (owner, 2026-11-12: features come from the vendor's app, and "not read" is not an answer). Every feature-level id a brand's
 * generated table holds (a Sony function, a Bose function, a Nothing, EarFun, QCY, 1MORE, Soundcore or Samsung command...) must either appear in that brand's
 * hand-written code or be listed in `data/unused_ids.json` with the reason. An id nobody uses and nobody explains fails here; so does a listed id that has
 * since been used (delete its entry). A reason that starts with "gap-audit" is an open item from the 2026-11-12 audit, not an explanation:
 * `python tools/gap_audit.py` lists them.
 */
class GapAuditTest {
    private class Brand(val key: String, val generated: String, val objects: List<String>, val protocolDir: String, val appNames: List<String>, val hexLiterals: Boolean = false, val aliases: List<Pair<String, String>> = emptyList())

    private val brands = listOf(
        // SOUNDPEATS' generated table is the top-level Tables.kt: its wire constants and the GAIA and Capsule ones (its Command list is an enum, below). The Capsule models run through QCY's session, so its folder is the one searched besides the top-level files.
        Brand("soundpeats", "tables", listOf("Wire", "Gaia", "CapsuleWire", "CustomKeys", "CustomEqBands"), "qcy", listOf("Soundpeats")),
        // Baseus' opcodes are the app's two lists (data/baseus/opcodes.json); its sessions write them as hex literals or name them in constants of their own, so an opcode is used when either appears.
        Brand("baseus", "baseus", listOf("BaseusOpcodes"), "baseus", listOf("Baseus"), hexLiterals = true),
        // Dell's and Fairbuds' apps have no table of their own: the ids are the docs' tables (data/<brand>/commands.json). An id is used when the brand's code writes its hex
        // literal, or names a constant of the shared Airoha RACE table (JblRace) with that value; Fairbuds' families are searched in their own session file.
        Brand("dell", "dellCommands", listOf("DellCommands"), "dell", listOf("Dell"), hexLiterals = true, aliases = listOf("jbl" to "JblRace")),
        Brand("fairbuds", "fairbudsCommands", listOf("FairbudsCommands"), "fairbuds", listOf("Fairbuds"), hexLiterals = true, aliases = listOf("jbl" to "JblRace")),
        Brand("sony", "sony", listOf("SonyFunction"), "sony", listOf("Sony")),
        Brand("bose", "bose", listOf("BoseFunction"), "bose", listOf("Bose")),
        Brand("nothing", "nothing", listOf("NothingCommand"), "nothing", listOf("Nothing")),
        Brand("earfun", "earfun", listOf("EarfunCommand", "EarfunQcc"), "earfun", listOf("Earfun")),
        Brand("qcy", "qcy", listOf("QcyItem", "JieliWire"), "qcy", listOf("Qcy")),
        Brand("onemore", "onemore", listOf("OneMoreCommand"), "onemore", listOf("OneMore")),
        Brand("soundcore", "soundcore", listOf("SoundcoreCommand"), "soundcore", listOf("Soundcore")),
        Brand("samsung", "samsung", listOf("SamsungMessage"), "samsung", listOf("Samsung")),
        Brand("jbl", "jbl", listOf("JblCommand"), "jbl", listOf("Jbl")),
        Brand("oneplus", "oneplus", listOf("OneplusCommand"), "oneplus", listOf("Oneplus")),
        Brand("pixel", "pixel", listOf("PixelWire"), "pixel", listOf("Pixel")),
        Brand("apple", "apple", listOf("AppleControl", "AppleOpcode"), "apple", listOf("Apple")),
        Brand("cambridge", "cambridge", listOf("CambridgeCommand"), "cambridge", listOf("Cambridge")),
        Brand("sennheiser", "sennheiser", listOf("SennheiserCommands"), "sennheiser", listOf("Sennheiser")),
        Brand("moondrop", "moondrop", listOf("MoondropCommands"), "moondrop", listOf("Moondrop")),
        Brand("yandex", "yandex", listOf("YandexCommands"), "yandex", listOf("Yandex")),
        Brand("beyerdynamic", "beyerdynamic", listOf("BeyerUuid", "BeyerCmd"), "beyerdynamic", listOf("Beyerdynamic")),
        Brand("teufel", "teufel", listOf("TeufelCommands"), "teufel", listOf("Teufel")),
        Brand("motorola", "motorola", listOf("MotorolaCommands"), "motorola", listOf("Motorola")),
        Brand("kz", "kz", listOf("KzCommands"), "kz", listOf("Kz")),
        Brand("xiaomi", "xiaomi", listOf("XiaomiCommands"), "xiaomi", listOf("Xiaomi")),
        Brand("tozo", "tozo", listOf("TozoCommands"), "tozo", listOf("Tozo")),
        Brand("walkers", "walkers", listOf("WalkersCommands"), "walkers", listOf("Walkers")),
        Brand("epos", "epos", listOf("EposCommands"), "epos", listOf("Epos")),
        Brand("honor", "honor", listOf("HonorCommand"), "honor", listOf("Honor")),
        Brand("boat", "boat", listOf("BoatCommands"), "boat", listOf("Boat"), hexLiterals = true, aliases = listOf("jbl" to "JblRace")),
        Brand("goboult", "goboult", listOf("GoboultCommands"), "goboult", listOf("Goboult"), hexLiterals = true),
        Brand("technics", "technics", listOf("TechnicsCommand"), "technics", listOf("Technics")),
        Brand("hoco", "hoco", listOf("HocoCommands"), "hoco", listOf("Hoco"), hexLiterals = true),
        Brand("lenovo", "lenovo", listOf("LenovoCommands"), "lenovo", listOf("Lenovo")),
        Brand("shokz", "shokz", listOf("ShokzCommands"), "shokz", listOf("Shokz")),
        // Philips' ids are the app's own GET_*/SET_* hex (data/philips/commands.json); a hex literal in PhilipsTalk counts as using it.
        Brand("philips", "philips", listOf("PhilipsCommands"), "philips", listOf("Philips"), hexLiterals = true),
        // UGREEN's app has no SDK command table of its own id numbers (data/ugreen/commands.json), so an id is used when the hex literal of its byte value appears.
        Brand("ugreen", "ugreen", listOf("UgreenCommands"), "ugreen", listOf("Ugreen"), hexLiterals = true),
        Brand("edifier", "edifier", listOf("EdifierCommands"), "edifier", listOf("Edifier")),
        Brand("vivo", "vivo", listOf("VivoCommands"), "vivo", listOf("Vivo")),
        Brand("denon", "denon", listOf("DenonCommands"), "denon", listOf("Denon")),
        Brand("bang_olufsen", "bang_olufsen", listOf("BangOlufsenCommands"), "bang_olufsen", listOf("BangOlufsen")),
        Brand("huawei", "huawei", listOf("HuaweiCommand"), "huawei", listOf("Huawei")),
        // Jabra's settings are data (settings.json), every one drawn by the generic rows; the table's constants are its wire values.
        Brand("jabra", "jabra", listOf("JabraWire"), "jabra", listOf("Jabra")),
        // Skullcandy's table holds wire constants (the Bragi frame and RPC header, the device service, the serial services); its features are the manifest's and each session's rows.
        Brand("skullcandy", "skullcandy", listOf("SkullcandyWire", "SkullcandyRpc", "SkullcandyCommand", "SkullcandyServices"), "skullcandy", listOf("Skullcandy")),
    )

    private val listed: JsonObject = Json.parseToJsonElement(repoFile("data/unused_ids.json").readText()).jsonObject

    /** `Object.NAME` of every constant in the generated file whose top object is one of [objects]. */
    private fun constants(b: Brand): List<String> {
        val out = mutableListOf<String>()
        val dir = repoFile("android/protocol/build/generated/${b.generated}")
        assertTrue(dir.exists(), "the generated tables of ${b.key} are not built: $dir")
        for (file in dir.walkTopDown().filter { it.extension == "kt" }) {
            val stack = mutableListOf<Pair<Int, String>>()
            for (line in file.readLines()) {
                Regex("""^(\s*)(?:public |internal )?object (\w+)""").find(line)?.let { stack += it.groupValues[1].length to it.groupValues[2] }
                val indent = line.length - line.trimStart().length
                if (line.trim() == "}" && stack.isNotEmpty() && indent == stack.last().first) stack.removeAt(stack.size - 1)
                val c = Regex("""^\s*(?:public )?const val (\w+)""").find(line) ?: continue
                if (stack.isNotEmpty() && stack.first().second in b.objects) out += stack.joinToString(".") { it.second } + "." + c.groupValues[1]
            }
        }
        return out
    }

    /** The brand's hand-written code: its protocol package, its app files and the shared screens that draw settings. */
    private fun handWritten(b: Brand): String {
        val parts = mutableListOf<File>()
        parts += repoFile("android/protocol/src/main/kotlin/io/github/omegadestroyer/pairfree/protocol/${b.protocolDir}").walkTopDown().filter { it.extension == "kt" }
        val app = "android/app/src/main/kotlin/io/github/omegadestroyer/pairfree"
        val core = "android/core/src/main/kotlin/io/github/omegadestroyer/pairfree"
        // The brands' specs and drivers and the shared equalizer moved from the app to the core module; the screens (ui) and the rows' data are searched too.
        parts += repoFile("$core/brands").walkTopDown().filter { f -> f.extension == "kt" && b.appNames.any { f.name.startsWith(it) } }
        parts += repoFile("$core/rows").walkTopDown().filter { it.extension == "kt" }
        parts += repoFile("$core/eq").walkTopDown().filter { it.extension == "kt" }
        parts += repoFile("$app/ui").walkTopDown().filter { it.extension == "kt" }
        parts += repoFile("android/protocol/src/main/kotlin/io/github/omegadestroyer/pairfree/protocol").listFiles { f -> f.extension == "kt" }.orEmpty()
        return parts.joinToString("\n") { code(it) }
    }

    private val stringsOrComments = Regex("""("{3}[\s\S]*?"{3}|"(?:\\.|[^"\\\n])*"|'(?:\\.|[^'\\\n])+')|//[^\n]*|/\*[\s\S]*?\*/""")

    /** [source] with its comments blanked: a sentence about an id ("AI noise cancelling") is not a use of it. Strings are kept, so a `//` inside one is no comment. */
    private fun withoutComments(source: String): String = stringsOrComments.replace(source) { it.groups[1]?.value ?: " " }

    private fun code(file: File): String = withoutComments(file.readText())

    @Test
    fun commentsDoNotCountAsUse() {
        val source = "val a = \"http://x\" // AI one\n/* AI two\n   0x43 */ val b = QcyItem.EQ"
        val left = withoutComments(source)
        assertTrue("http://x" in left && "QcyItem.EQ" in left, left)
        assertTrue("AI" !in left && "0x43" !in left, left)
    }

    /** The numbers written as hex literals in [text] (`0x0e06`, `0x1C`). */
    private fun hexValues(text: String): Set<Long> =
        Regex("""\b0[xX]([0-9a-fA-F_]+)""").findAll(text).mapNotNull { it.groupValues[1].replace("_", "").toLongOrNull(16) }.toSet()

    /** The value of every constant of the generated object [obj] in `build/generated/[dir]` (the shared RACE table's names, say). */
    private fun constantValues(dir: String, obj: String): Map<String, Long> {
        val out = mutableMapOf<String, Long>()
        for (file in repoFile("android/protocol/build/generated/$dir").walkTopDown().filter { it.extension == "kt" }) {
            val lines = file.readLines()
            val start = lines.indexOfFirst { Regex("""^(?:public |internal )?object $obj\b""").containsMatchIn(it) }
            if (start < 0) continue
            for (line in lines.drop(start + 1)) {
                if (line.startsWith("}")) break
                Regex("""const val (\w+): Int = (0[xX][0-9a-fA-F]+|\d+)""").find(line)?.let {
                    val v = it.groupValues[2]
                    out[it.groupValues[1]] = if (v.startsWith("0x") || v.startsWith("0X")) v.substring(2).toLong(16) else v.toLong()
                }
            }
        }
        return out
    }

    /**
     * Where a family of ids is searched, when data/<brand>/commands.json says: the file-name prefixes (`files`) in the brand's own folder or in the folders named by `dirs`
     * (Fairbuds: one session file per protocol family, and the shared Airoha equalizer code for the `peq` family); null for all the brand's code.
     */
    private fun familyPlace(b: Brand, family: String): Pair<List<String>, List<String>>? {
        val file = repoFile("data/${b.key}/commands.json")
        if (!file.exists()) return null
        val families = Json.parseToJsonElement(file.readText()).jsonObject["families"] as? JsonObject ?: return null
        val spec = families[family.lowercase()] as? JsonObject ?: return null
        fun list(key: String) = (spec[key] as? kotlinx.serialization.json.JsonArray)?.map { it.jsonPrimitive.content }
        return (list("files") ?: return null) to (list("dirs") ?: listOf(b.protocolDir))
    }

    private fun codeFor(b: Brand, family: String, all: String): String {
        val (names, dirs) = familyPlace(b, family) ?: return all
        return dirs.joinToString("\n") { dir ->
            repoFile("android/protocol/src/main/kotlin/io/github/omegadestroyer/pairfree/protocol/$dir").walkTopDown()
                .filter { f -> f.extension == "kt" && names.any { f.name.startsWith(it) } }.joinToString("\n") { code(it) }
        }
    }

    /**
     * The id's name appears in the hand-written code or, for a brand whose ids are numbers from its vendor's tables (opcodes, command ids), so does the number as a hex
     * literal (`READ_1C` as `0x1c`) or as the value of a shared constant the code names (`JblRace.BATTERY` for `RACE_0CD6`), in the family's own files where it has them.
     */
    private fun used(b: Brand, id: String, text: String): Boolean {
        val name = id.substringAfterLast('.')
        if (Regex("""\b${Regex.escape(name)}\b""").containsMatchIn(text)) return true
        if (!b.hexLiterals) return false
        val family = name.substringBefore('_')
        val code = codeFor(b, family, text)
        val value = name.substringAfterLast('_').toLongOrNull(16) ?: return false
        if (value in hexValues(code)) return true
        return b.aliases.any { (dir, obj) -> constantValues(dir, obj).any { (constant, v) -> v == value && Regex("""\b$obj\.$constant\b""").containsMatchIn(code) } }
    }

    @Test
    fun everyFeatureIdIsUsedOrExplained() {
        val wrong = mutableListOf<String>()
        for (b in brands) {
            val text = handWritten(b)
            val unused = constants(b).filter { id -> !used(b, id, text) }.toSet()
            val entries = (listed[b.key] as? JsonObject)?.keys.orEmpty()
            val missing = unused - entries
            val stale = entries - unused
            if (missing.isNotEmpty()) wrong += "${b.key}: ids nobody uses and data/unused_ids.json does not explain (build them, or list them with the reason): ${missing.sorted()}"
            if (stale.isNotEmpty()) wrong += "${b.key}: ids listed in data/unused_ids.json that code uses now (delete the entries): ${stale.sorted()}"
            for (id in entries) {
                val reason = (listed[b.key] as JsonObject).getValue(id).jsonPrimitive.content
                assertTrue(reason.length > 10, "${b.key} $id: say why")
            }
        }
        assertTrue(wrong.isEmpty(), wrong.joinToString("\n"))
        assertEquals(brands.size, brands.map { it.key }.toSet().size)
    }
}
