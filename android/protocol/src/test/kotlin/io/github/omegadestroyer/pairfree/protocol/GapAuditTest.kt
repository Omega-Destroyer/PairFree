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
    private class Brand(val key: String, val generated: String, val objects: List<String>, val protocolDir: String, val appNames: List<String>, val hexLiterals: Boolean = false)

    private val brands = listOf(
        // SOUNDPEATS' generated table is the top-level Tables.kt: its wire constants and the GAIA and Capsule ones (its Command list is an enum, below). The Capsule models run through QCY's session, so its folder is the one searched besides the top-level files.
        Brand("soundpeats", "tables", listOf("Wire", "Gaia", "CapsuleWire", "CustomKeys", "CustomEqBands"), "qcy", listOf("Soundpeats")),
        // Baseus' opcodes are the app's two lists (data/baseus/opcodes.json); its sessions write them as hex literals or name them in constants of their own, so an opcode is used when either appears.
        Brand("baseus", "baseus", listOf("BaseusOpcodes"), "baseus", listOf("Baseus"), hexLiterals = true),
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
        return parts.joinToString("\n") { it.readText() }
    }

    /** The id's name appears in the hand-written code or, for a brand whose ids are opcodes, so does the opcode as a hex literal (`READ_1C` as `0x1c`). */
    private fun used(b: Brand, id: String, text: String): Boolean {
        val name = id.substringAfterLast('.')
        if (Regex("""\b${Regex.escape(name)}\b""").containsMatchIn(text)) return true
        if (!b.hexLiterals) return false
        val hex = name.substringAfterLast('_')
        return Regex("""\b0x$hex\b""", RegexOption.IGNORE_CASE).containsMatchIn(text)
    }

    @Test
    fun everyFeatureIdIsUsedOrExplained() {
        for (b in brands) {
            val text = handWritten(b)
            val unused = constants(b).filter { id -> !used(b, id, text) }.toSet()
            val entries = (listed[b.key] as? JsonObject)?.keys.orEmpty()
            val missing = unused - entries
            val stale = entries - unused
            assertTrue(missing.isEmpty(), "${b.key}: ids nobody uses and data/unused_ids.json does not explain (build them, or list them with the reason): ${missing.sorted()}")
            assertTrue(stale.isEmpty(), "${b.key}: ids listed in data/unused_ids.json that code uses now (delete the entries): ${stale.sorted()}")
            for (id in entries) {
                val reason = (listed[b.key] as JsonObject).getValue(id).jsonPrimitive.content
                assertTrue(reason.length > 10, "${b.key} $id: say why")
            }
        }
        assertEquals(brands.size, brands.map { it.key }.toSet().size)
    }
}
