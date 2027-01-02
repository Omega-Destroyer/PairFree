import groovy.json.JsonSlurper

// The tasks that write Kotlin tables from data/<brand>/*.json. Applied by the Android build (android/protocol) and by the desktop
// build (desktop/protocol), which compile the same sources: each build writes the tables into its own build folder. Both builds' roots
// sit one folder below the repository, so "../data" is the same place from either.

val dataDir: Directory = rootProject.layout.projectDirectory.dir("../data/soundpeats")

/** Writes Kotlin constants and tables from data/soundpeats/commands.json and data/soundpeats/devices.json, so no number is retyped. */
abstract class GenerateTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val devicesJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val qcyJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val root = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        fun obj(m: Map<String, Any?>, key: String) = m.getValue(key) as Map<String, Any?>
        fun hex(v: Any?) = "0x" + (v as String).uppercase()
        fun str(v: Any?) = "\"" + (v as String).replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""
        fun intMap(v: Any?): String {
            @Suppress("UNCHECKED_CAST")
            val m = v as Map<String, Any?>? ?: emptyMap()
            return if (m.isEmpty()) "emptyMap()"
            else m.entries.joinToString(", ", "mapOf(", ")") { "${it.key.toInt()} to ${str(it.value)}" }
        }

        val frame = obj(root, "frame")
        val eq = obj(root, "eq")
        val transports = obj(root, "transports")
        val spp = obj(transports, "spp")
        val ble = obj(transports, "ble")
        val keys = obj(root, "custom_keys")
        val gaia = obj(root, "gaia")
        @Suppress("UNCHECKED_CAST")
        val commands = root.getValue("commands") as List<Map<String, Any?>>
        val kinds = commands.map { it.getValue("kind") as String }.distinct()

        val out = StringBuilder()
        out.appendLine("// Generated from data/soundpeats/commands.json by the generateTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        out.appendLine("/** Fixed values of the frame format and the transports. */")
        out.appendLine("public object Wire {")
        out.appendLine("    public const val SOF: Int = ${hex(frame["sof"])}")
        out.appendLine("    public const val VERSION: Int = ${hex(frame["version"])}")
        out.appendLine("    public const val FLAGS: Int = ${hex(frame["flags"])}")
        out.appendLine("    public const val VENDOR_MAIN: Int = ${hex(frame["vendor_main"])}")
        out.appendLine("    public const val VENDOR_EQ: Int = ${hex(frame["vendor_eq"])}")
        out.appendLine("    public const val REPLY_MASK: Int = ${hex(frame["reply_mask"])}")
        out.appendLine("    public const val EQ_COMMAND_QUALCOMM: Int = ${hex(eq["command_qualcomm"])}")
        out.appendLine("    public const val EQ_COMMAND_OTHER: Int = ${hex(eq["command_other"])}")
        out.appendLine("    public const val SPP_UUID: String = ${str(spp["uuid"])}")
        out.appendLine("    public const val BLE_SERVICE: String = ${str(ble["service"])}")
        out.appendLine("    public const val BLE_WRITE: String = ${str(ble["write"])}")
        out.appendLine("    public const val BLE_NOTIFY: String = ${str(ble["notify"])}")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** How a command's value is encoded. */")
        out.appendLine("public enum class Kind { ${kinds.joinToString(", ") { it.uppercase() }} }")
        out.appendLine()
        out.appendLine("/** Every command in data/soundpeats/commands.json. [get] or [set] is null when there is none. */")
        out.appendLine("public enum class Command(")
        out.appendLine("    public val id: String,")
        out.appendLine("    public val get: Int?,")
        out.appendLine("    public val set: Int?,")
        out.appendLine("    public val kind: Kind,")
        out.appendLine("    public val labels: Map<Int, String>,")
        out.appendLine("    /** False when data/soundpeats/commands.json marks the command do-not-probe: never read it unasked. */")
        out.appendLine("    public val probe: Boolean,")
        out.appendLine("    /** True when a model must list the command under confirmed in data/soundpeats/devices.json for the app to offer it. */")
        out.appendLine("    public val perModel: Boolean,")
        out.appendLine("    /** True when the reply holds other people's devices or the like: never put it in a report, even from a recording. */")
        out.appendLine("    public val private: Boolean = false,")
        out.appendLine(") {")
        for (c in commands) {
            val id = c.getValue("id") as String
            val get = c["get"]?.let(::hex) ?: "null"
            val set = c["set"]?.let(::hex) ?: "null"
            val kind = (c.getValue("kind") as String).uppercase()
            val private = if (c["private"] == true) ", private = true" else ""
            out.appendLine("    ${id.uppercase()}(${str(id)}, $get, $set, Kind.$kind, ${intMap(c["values"])}, ${c["probe"] != false}, ${c["per_model"] == true}$private),")
        }
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** Gesture and action numbers for the custom keys command. */")
        out.appendLine("public object CustomKeys {")
        out.appendLine("    public val GESTURES: Map<Int, String> = ${intMap(keys["gestures"])}")
        out.appendLine("    public val ACTIONS: Map<Int, String> = ${intMap(keys["actions"])}")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** Qualcomm GAIA v3 on [VENDOR], for QUALCOMM models only (docs/soundpeats/PROTOCOL.md section 11). */")
        out.appendLine("public object Gaia {")
        out.appendLine("    public const val VENDOR: Int = ${hex(gaia["vendor"])}")
        out.appendLine("    /** Added to a command's number in the earbuds' response to it. */")
        out.appendLine("    public const val RESPONSE: Int = ${hex(gaia["response"])}")
        out.appendLine("    public const val GET_FEATURES: Int = ${hex(gaia["get_features"])}")
        out.appendLine("    public const val REGISTER_NOTIFICATION: Int = ${hex(gaia["register_notification"])}")
        out.appendLine("    public const val FIT_FEATURE: Int = ${hex(gaia["fit_feature"])}")
        out.appendLine("    public const val FIT_START: Int = ${hex(gaia["fit_start"])}")
        out.appendLine("    public const val FIT_START_PAYLOAD: Int = ${hex(gaia["fit_start_payload"])}")
        out.appendLine("    public const val FIT_RESULT: Int = ${hex(gaia["fit_result"])}")
        out.appendLine("    /** What each per-earbud byte of a fit result means. */")
        out.appendLine("    public val FIT_RESULTS: Map<Int, String> = ${intMap(gaia["fit_results"])}")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** Band layouts the official app's custom EQ screen offers. */")
        out.appendLine("public object CustomEqBands {")
        out.appendLine("    public val HZ: List<Int> = listOf(${(eq["custom_bands_hz"] as List<*>).joinToString(", ")})")
        out.appendLine("    public val HZ_BLUETRUM: List<Int> = listOf(${(eq["custom_bands_hz_bluetrum"] as List<*>).joinToString(", ")})")
        out.appendLine("    public const val Q: Double = ${eq["custom_band_q"]}")
        out.appendLine("}")

        @Suppress("UNCHECKED_CAST")
        val devices = (JsonSlurper().parse(devicesJson.get().asFile) as Map<String, Any?>).getValue("devices") as List<Map<String, Any?>>
        out.appendLine()
        out.appendLine("/** Every model in data/soundpeats/devices.json. Use [Models] to look one up. */")
        out.appendLine("internal val MODEL_TABLE: List<Model> = listOf(")
        // The feature codes that make SOUNDPEATS' app show each command's setting.
        val featureCodes = commands.mapNotNull { c -> (c["feature_codes"] as List<*>?)?.let { c.getValue("id") as String to it } }.toMap()
        fun num(v: Any?) = (v as Number).toDouble().toString()
        // Each model's EQ is built in a function of its own: in one initializer they pass the JVM's 64 KB method limit.
        val eqFunctions = StringBuilder()
        for ((index, d) in devices.withIndex()) {
            val names = (d.getValue("names") as List<*>).joinToString(", ", "listOf(", ")") { str(it) }
            val excludes = (d["ldac_excludes"] as List<*>? ?: emptyList<Any>())
                .joinToString(", ", "setOf(", ")") { "Command.${(it as String).uppercase()}" }
            val either = d["ldac_or_multipoint"] == true
            val keepsAnc = d["fit_keeps_anc"] == true
            val confirmed = (d["confirmed"] as List<*>? ?: emptyList<Any>())
                .joinToString(", ", "setOf(", ")") { "Command.${(it as String).uppercase()}" }
            @Suppress("UNCHECKED_CAST")
            val eqJson = d["eq"] as Map<String, Any?>?
            val eq = if (eqJson == null) {
                "null"
            } else {
                @Suppress("UNCHECKED_CAST")
                fun bands(list: Any?, gainKey: String) = (list as List<Map<String, Any?>>).joinToString(", ", "listOf(", ")") {
                    "EqBand(${(it.getValue("hz") as Number).toInt()}, ${num(it["q"])}, ${num(it[gainKey])})"
                }
                @Suppress("UNCHECKED_CAST")
                val presets = (eqJson["presets"] as List<Map<String, Any?>>? ?: emptyList()).joinToString(", ", "listOf(", ")") {
                    "EqPreset(${str(it["name"])}, ${bands(it["bands"], "gain_db")})"
                }
                val fixed = eqJson["fixed_bands"]?.let { ", fixedBands = ${bands(it, "gain_db")}" } ?: ""
                eqFunctions.appendLine("private fun eq$index(): EqLayout = EqLayout(${hex(eqJson["command"])}, ${num(eqJson["master_gain_db"])}, " +
                    "${(eqJson.getValue("user_range_db") as Number).toInt()}, ${bands(eqJson["bands"], "base_gain_db")}, $presets$fixed)")
                "eq$index()"
            }
            // The server's noise control for the model: absent features means the list was not fetched (null).
            @Suppress("UNCHECKED_CAST")
            val featuresJson = d["features"] as Map<String, Any?>?
            val noise = if (featuresJson == null) "" else {
                @Suppress("UNCHECKED_CAST")
                val modes = (featuresJson["noise"] as List<Map<String, Any?>>? ?: emptyList()).joinToString(";") { m ->
                    val scenes = (m["scenes"] as List<*>).joinToString(",")
                    "${m["mode"]}" + if (scenes.isEmpty()) "" else ":$scenes"
                }
                ", noiseModes = noiseModes(\"$modes\")"
            }
            // A setting is hidden when the model's feature list is known and names none of its codes, or a report showed the app has no such control (`not_offered`).
            val listed = featuresJson?.get("features") as List<*>?
            val hiddenIds = (if (listed == null) emptyList() else featureCodes.filterValues { codes -> codes.none { it in listed } }.keys.toList()) +
                (d["not_offered"] as List<*>? ?: emptyList<Any>()).map { it as String }
            val hidden = if (hiddenIds.isEmpty()) "" else ", hidden = " + hiddenIds.distinct().joinToString(", ", "setOf(", ")") { "Command.${it.uppercase()}" }
            out.appendLine("    Model(${str(d["firmware_code"])}, $names, ${str(d["family"])}, $excludes, $either, $eq, $confirmed, $keepsAnc, fastPair = ${d["fast_pair"]}$noise$hidden, touchInverted = ${d["touch_disable_inverted"] == true}),")
        }
        out.appendLine(")")
        out.appendLine()
        out.append(eqFunctions)

        // The Capsule3 Pro's QCY protocol (data/soundpeats/qcy_commands.json, docs/soundpeats/PROTOCOL.md section 10).
        @Suppress("UNCHECKED_CAST")
        val qcy = JsonSlurper().parse(qcyJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val qcyItems = (qcy.getValue("items") as List<Map<String, Any?>>).associateBy { it.getValue("name") as String }
        @Suppress("UNCHECKED_CAST")
        val noise = qcyItems.getValue("noise_mode").getValue("values") as Map<String, String>
        @Suppress("UNCHECKED_CAST")
        val buttons = obj(qcy, "buttons").getValue("functions") as Map<String, String>
        out.appendLine()
        out.appendLine("/** The SOUNDPEATS models built by QCY (data/soundpeats/qcy_commands.json). */")
        out.appendLine("public object CapsuleWire {")
        out.appendLine("    public const val COMPANY: Int = ${hex(obj(obj(qcy, "transport"), "advertisement")["manufacturer_id"])}")
        for ((v, name) in noise) out.appendLine("    public const val NOISE_${name.uppercase()}: Int = ${hex(v)}")
        for (name in listOf("noise_mode", "game_mode", "touch_disabled", "ldac", "multipoint")) {
            out.appendLine("    public const val ${name.uppercase()}: Int = ${hex(qcyItems.getValue(name)["id"])}")
        }
        out.appendLine("    public const val ACTION_ANC_CYCLE: Int = ${buttons.entries.single { it.value == "ANC cycle" }.key}")
        out.appendLine("}")

        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("Tables.kt").writeText(out.toString())
    }
}

val generateTables = tasks.register<GenerateTables>("generateTables") {
    commandsJson = dataDir.file("commands.json")
    devicesJson = dataDir.file("devices.json")
    qcyJson = dataDir.file("qcy_commands.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol"
    outputDir = layout.buildDirectory.dir("generated/tables")
}

/** Writes the Soundcore frame constants, command numbers and models from data/soundcore. */
abstract class GenerateSoundcoreTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val devicesJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val eqPresetsJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val buttonActionsJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val eqFiltersJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val json = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val frame = json.getValue("frame") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val commands = json.getValue("commands") as List<Map<String, Any?>>
        fun bytes(hex: String) = hex.chunked(2).joinToString(", ") { "0x$it.toByte()" }

        val out = StringBuilder()
        out.appendLine("// Generated from data/soundcore/commands.json by the generateSoundcoreTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        out.appendLine("/** Soundcore frame constants (docs/soundcore/PROTOCOL.md section 2). */")
        out.appendLine("public object SoundcoreWire {")
        out.appendLine("    /** Direction header, command and length: the bytes before the body. */")
        out.appendLine("    public const val HEADER_SIZE: Int = ${frame.getValue("header_size")}")
        out.appendLine("    /** The earbuds' vendor RFCOMM service UUIDs start with this; the last five hex digits vary. */")
        out.appendLine("    public const val VENDOR_SERVICE_PREFIX: String = \"${frame.getValue("vendor_service_uuid_prefix")}\"")
        out.appendLine("    internal val TO_EARBUDS_HEADER: ByteArray = byteArrayOf(${bytes(frame.getValue("to_earbuds_header") as String)})")
        out.appendLine("    internal val FROM_EARBUDS_HEADER: ByteArray = byteArrayOf(${bytes(frame.getValue("from_earbuds_header") as String)})")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** Soundcore command numbers: the two command bytes as one number, so `01 01` is 0x0101. */")
        out.appendLine("public object SoundcoreCommand {")
        for (c in commands) {
            c["note"]?.let { out.appendLine("    /** $it */") }
            out.appendLine("    public const val ${(c.getValue("id") as String).uppercase()}: Int = 0x${c.getValue("command")}")
        }
        val never = commands.filter { it["never_send"] == true }.joinToString(", ") { "0x${it.getValue("command")}" }
        out.appendLine("    /** Commands PairFree never sends. */")
        out.appendLine("    public val NEVER_SEND: Set<Int> = setOf($never)")
        val private = commands.filter { it["private"] == true }.joinToString(", ") { "0x${it.getValue("command")}" }
        out.appendLine("    /** Commands whose body can carry personal data; a recording of the official app leaves it out. */")
        out.appendLine("    public val PRIVATE: Set<Int> = setOf($private)")
        val names = commands.joinToString(", ") { "0x${it.getValue("command")} to \"${it.getValue("id")}\"" }
        out.appendLine("    /** Each command's name in data/soundcore/commands.json. */")
        out.appendLine("    public val NAMES: Map<Int, String> = mapOf($names)")
        val captureSizes = commands.filter { it["capture_max_bytes"] != null }
            .joinToString(", ") { "0x${it.getValue("command")} to ${it.getValue("capture_max_bytes")}" }
        out.appendLine("    /** Maximum verified recording body size; larger bodies get only a short preview. */")
        out.appendLine("    public val CAPTURE_MAX_BYTES: Map<Int, Int> = mapOf($captureSizes)")
        out.appendLine("}")

        @Suppress("UNCHECKED_CAST")
        val devices = (JsonSlurper().parse(devicesJson.get().asFile) as Map<String, Any?>).getValue("devices") as List<Map<String, Any?>>
        fun str(v: Any?) = "\"" + (v as String) + "\""
        out.appendLine()
        out.appendLine("/** Every model in data/soundcore/devices.json, as a [io.github.omegadestroyer.pairfree.protocol.Model] for the screens. */")
        out.appendLine("internal val SOUNDCORE_MODEL_TABLE: List<io.github.omegadestroyer.pairfree.protocol.Model> = listOf(")
        for (d in devices) {
            val names = (d.getValue("names") as List<*>).joinToString(", ", "listOf(", ")") { str(it) }
            val excludes = (d["ldac_excludes"] as List<*>? ?: emptyList<Any>())
                .joinToString(", ", "setOf(", ")") { "io.github.omegadestroyer.pairfree.protocol.Command.${(it as String).uppercase()}" }
            val form = "io.github.omegadestroyer.pairfree.protocol.Form." + ((d["kind"] as String?) ?: "earbuds").uppercase()
            out.appendLine("    io.github.omegadestroyer.pairfree.protocol.Model(${str(d["model"])}, $names, \"SOUNDCORE\", ldacExcludes = $excludes, form = $form, fastPair = ${d["fast_pair"]}, reportOnly = ${d["report_only"] == true}),")
        }
        out.appendLine(")")

        out.appendLine()
        out.appendLine("/** Every model's state layout and quirks (data/soundcore/devices.json), read from OpenSCQ30's parsers. */")
        // Split into functions of a dozen layouts each: one initialiser holding every model overflows the JVM's method size limit.
        val layoutLines = mutableListOf<String>()
        for (d in devices) {
            @Suppress("UNCHECKED_CAST")
            val state = d["state"] as List<List<Any?>>? ?: continue
            val fields = state.joinToString(", ", "listOf(", ")") { f ->
                val name = f[0] as String
                val optional = if (name.startsWith("optional:")) ", true" else ""
                "SoundcoreField(${str(name.removePrefix("optional:"))}, ${(f[1] as Number).toInt()}$optional)"
            }
            @Suppress("UNCHECKED_CAST")
            val battery = d["battery"] as Map<String, Any?>? ?: emptyMap()
            fun scale(key: String): String {
                @Suppress("UNCHECKED_CAST")
                val s = battery[key] as Map<String, Any?>? ?: return "null"
                return "BatteryScale(${(s.getValue("max") as Number).toInt()}, ${(s.getValue("offset") as Number).toInt()})"
            }
            val singleBattery = if (battery["single"] == true) ", singleBattery = true" else ""
            val checksum = d["checksum"] != false
            val uuid = (d["service_uuid"] as String?)?.let { str(it) } ?: "null"
            @Suppress("UNCHECKED_CAST")
            val gaming = ((d["commands"] as Map<String, Any?>?)?.get("gaming_mode") as String?)?.let { "0x$it" }
                ?: "SoundcoreCommand.GAMING_MODE"
            // The other per-model command numbers, by the state field they write (a6611: auto_power_off_prompt).
            @Suppress("UNCHECKED_CAST")
            val commandFor = ((d["commands"] as Map<String, Any?>?) ?: emptyMap()).filterKeys { it != "gaming_mode" }
                .entries.joinToString(", ", ", commandFor = mapOf(", ")") { (k, v) -> "${str(k)} to 0x${v as String}" }
                .let { if (it.endsWith("mapOf()")) "" else it }
            @Suppress("UNCHECKED_CAST")
            val nameServices = ((d["name_services"] as Map<String, Any?>?) ?: emptyMap())
                .entries.joinToString(", ", ", nameServices = mapOf(", ")") { (k, v) -> "${str(k)} to ${str(v)}" }
                .let { if (it.endsWith("mapOf()")) "" else it }
            @Suppress("UNCHECKED_CAST")
            val minFirmware = (d["min_firmware"] as Map<String, Any?>? ?: emptyMap())
                .entries.joinToString(", ", "mapOf(", ")") { (k, v) -> "${str(k)} to ${str(v)}" }
            // What OpenSCQ30 offers, what the Soundcore app's own code shows on a model OpenSCQ30 lacks, and what PairFree
            // confirmed, less what the Soundcore app shows the model does not have.
            @Suppress("UNCHECKED_CAST")
            val app = d["soundcore_app"] as Map<String, Any?>? ?: emptyMap()
            @Suppress("UNCHECKED_CAST")
            val features = ((((d["openscq30"] as Map<String, Any?>?)?.get("features") as List<*>? ?: emptyList<Any>()) +
                (app["features"] as List<*>? ?: emptyList<Any>()) + (d["extra_features"] as List<*>? ?: emptyList<Any>())) -
                (app["lacks"] as List<*>? ?: emptyList<Any>()).toSet()).distinct().joinToString(", ", "setOf(", ")") { str(it) }
            val vendorIds = (d["vendor_ids"] as List<*>? ?: emptyList<Any>()).joinToString(", ", "setOf(", ")") { str(it) }
            // A model that answers in tag-length-value records: [tag, at, size] bytes, [tag, at, "bit", n], or [tag, at, "opt" | "lo" | "hi" | "pack" | "level"].
            @Suppress("UNCHECKED_CAST")
            val tlvItems = d["tlv"] as List<List<Any?>>?
            val tlv = if (tlvItems == null) "" else tlvItems.joinToString(", ", ", tlv = listOf(", ")") { item ->
                val tag = (item[0] as Number).toInt()
                val at = (item[1] as Number).toInt()
                val kind = item[2]
                when (kind) {
                    is Number -> "SoundcoreTlv($tag, $at, SoundcoreTlv.Op.BYTES, ${kind.toInt()})"
                    "bit" -> "SoundcoreTlv($tag, $at, SoundcoreTlv.Op.BIT, 1, ${(item[3] as Number).toInt()})"
                    "opt" -> "SoundcoreTlv($tag, $at, SoundcoreTlv.Op.OPTIONAL)"
                    "lo" -> "SoundcoreTlv($tag, $at, SoundcoreTlv.Op.LOW)"
                    "hi" -> "SoundcoreTlv($tag, $at, SoundcoreTlv.Op.HIGH)"
                    "pack" -> "SoundcoreTlv($tag, $at, SoundcoreTlv.Op.PACK)"
                    "level" -> "SoundcoreTlv($tag, $at, SoundcoreTlv.Op.LEVEL)"
                    "swap" -> "SoundcoreTlv($tag, $at, SoundcoreTlv.Op.SWAP)"
                    else -> error("unknown tlv item $item in ${d["model"]}")
                }
            }
            val tlvPrivate = (d["tlv_private"] as List<*>?)?.joinToString(", ", ", tlvPrivate = setOf(", ")") { (it as Number).toInt().toString() } ?: ""
            val stateCommand = (d["state_command"] as String?)?.let { hex ->
                ", stateCommand = SoundcoreCommand.${(commands.first { it["command"] == hex }["id"] as String).uppercase()}"
            } ?: ""
            layoutLines += "        SoundcoreLayout(${str(d["model"])}, $fields, ${scale("earbuds")}, ${scale("case")}, $checksum, $uuid, $gaming, $minFirmware, $features, $vendorIds$tlv$tlvPrivate$stateCommand$singleBattery$commandFor$nameServices),"
        }
        val chunks = layoutLines.chunked(12)
        chunks.forEachIndexed { i, lines ->
            out.appendLine("private fun soundcoreLayouts$i(): List<SoundcoreLayout> = listOf(")
            lines.forEach(out::appendLine)
            out.appendLine("    )")
        }
        out.appendLine("internal val SOUNDCORE_LAYOUTS: List<SoundcoreLayout> = " + chunks.indices.joinToString(" + ") { "soundcoreLayouts$it()" })

        @Suppress("UNCHECKED_CAST")
        val actionSets = (JsonSlurper().parse(buttonActionsJson.get().asFile) as Map<String, Any?>).getValue("sets") as Map<String, List<List<Any?>>>
        fun enumName(v: Any?) = (v as String).uppercase()
        fun side(button: String) = if (button.startsWith("left_")) "TouchSide.LEFT" else "TouchSide.RIGHT"
        fun press(name: String) = "TouchPress.${enumName(name)}"
        fun enabledOverride(g: Map<String, Any?>, order: List<*>): String {
            @Suppress("UNCHECKED_CAST")
            val from = g["enabled_from"] as List<Map<String, Any?>>? ?: return "emptyList()"
            return from.joinToString(", ", "listOf(", ")") { e ->
                "EnabledOverride(${order.indexOf(e.getValue("button"))}, ${e["low_only"] == true})"
            }
        }
        out.appendLine()
        out.appendLine("/** Every model's touch controls (data/soundcore/devices.json buttons, data/soundcore/button_actions.json), read from OpenSCQ30. */")
        out.appendLine("internal val SOUNDCORE_BUTTONS: List<SoundcoreButtonSpec> = listOf(")
        for (d in devices) {
            @Suppress("UNCHECKED_CAST")
            val buttons = d["buttons"] as Map<String, Any?>? ?: continue
            fun groupsOf(list: List<Map<String, Any?>>) = list.joinToString(",\n        ", "listOf(\n        ", ",\n    )") { g ->
                val order = (g.getValue("order") as List<*>).joinToString(", ", "listOf(", ")") {
                    val b = it as String
                    "${side(b)} to ${press(b.substringAfter('_'))}"
                }
                @Suppress("UNCHECKED_CAST")
                val presses = (g.getValue("presses") as Map<String, Map<String, Any?>>).entries.joinToString(", ", "mapOf(", ")") { (name, p) ->
                    val actions = actionSets.getValue(p.getValue("actions") as String).joinToString(", ", "listOf(", ")") { a ->
                        "SoundcoreAction(${(a[0] as Number).toInt()}, ${str(a[1])})"
                    }
                    val off = when (p.getValue("off")) {
                        "never" -> "TurnOff.NEVER"
                        "each_side" -> "TurnOff.EACH_SIDE"
                        "both_sides" -> "TurnOff.BOTH_SIDES"
                        else -> error("unknown off rule ${p["off"]}")
                    }
                    "${press(name)} to SoundcorePressSpec(${press(name)}, ${(p.getValue("id") as Number).toInt()}, " +
                        "ButtonByte.${enumName(p["enabled"])}, ButtonByte.${enumName(p["action"])}, $off, $actions)"
                }
                val command = (g["command"] as String?)?.let { "0x$it" } ?: "SoundcoreCommand.BUTTON_ACTION"
                "SoundcoreButtonGroup(${(g.getValue("fields") as List<*>).joinToString(", ", "listOf(", ")") { str(it) }}, $order, $presses, " +
                    "setAll = ${g["set_all"] == true}, ignoreEnabled = ${g["ignore_enabled"] == true}, actionCommand = $command, " +
                    "duringCall = ${g["during"] == "call"}, wide = ${g["wide"] == true}, " +
                    "enabledOverride = ${enabledOverride(g, order = g.getValue("order") as List<*>)}, " +
                    "enabledSuffix = ${((g["enabled_suffix"] as List<*>?) ?: emptyList<Any?>()).joinToString(", ", "listOf(", ")") { (it as Number).toInt().toString() }})"
            }
            @Suppress("UNCHECKED_CAST")
            val groups = groupsOf(buttons.getValue("groups") as List<Map<String, Any?>>)
            @Suppress("UNCHECKED_CAST")
            val variants = ((buttons["variants"] as List<Map<String, Any?>>?) ?: emptyList()).joinToString(", ", "listOf(", ")") { v ->
                @Suppress("UNCHECKED_CAST")
                "SoundcoreButtonVariant(${(v.getValue("min_firmware") as Number).toInt()}, ${groupsOf(v.getValue("groups") as List<Map<String, Any?>>)})"
            }
            @Suppress("UNCHECKED_CAST")
            val fixed = (buttons["fixed"] as Map<String, Any?>? ?: emptyMap()).entries.joinToString(", ", "mapOf(", ")") { (k, v) -> "${press(k)} to ${str(v)}" }
            out.appendLine(
                "    SoundcoreButtonSpec(${str(d["model"])}, $groups, reset = ${buttons["reset"] == true}, fixed = $fixed, " +
                    "checked = ${(buttons["checked"] as String?)?.let { str(it) } ?: "null"}, variants = $variants),",
            )
        }
        out.appendLine(")")

        fun ints(v: Any?) = (v as List<*>).joinToString(", ") { (it as Number).toInt().toString() }
        @Suppress("UNCHECKED_CAST")
        val sets = (JsonSlurper().parse(eqPresetsJson.get().asFile) as Map<String, Any?>).getValue("sets") as Map<String, Map<String, Any?>>
        out.appendLine()
        out.appendLine("/** The EQ preset sets in data/soundcore/eq_presets.json, read from OpenSCQ30. */")
        // One function a set: the whole map in one initializer is too large a method for the JVM.
        val functions = mutableListOf<Pair<String, String>>()
        for ((name, s) in sets) {
            @Suppress("UNCHECKED_CAST")
            val presets = (s.getValue("presets") as List<Map<String, Any?>>).joinToString(",\n        ", "listOf(\n        ", ",\n    )") { p ->
                "SoundcorePreset(${(p.getValue("id") as Number).toInt()}, ${str(p["key"])}, ${str(p["name"])}, intArrayOf(${ints(p["values"])}))"
            }
            val custom = (s["custom_preset"] as Number?)?.toInt()?.toString() ?: "null"
            val range = s.getValue("custom_range") as List<*>
            val function = "soundcorePresets${functions.size}"
            functions += name to function
            out.appendLine("private fun $function(): SoundcorePresetSet = SoundcorePresetSet($custom, listOf(${ints(s["band_hz"])}), listOf(${ints(s["hidden_bands"])}), " +
                "${(range[0] as Number).toInt()}, ${(range[1] as Number).toInt()}, $presets)")
        }
        out.appendLine("internal val SOUNDCORE_PRESET_SETS: Map<String, SoundcorePresetSet> = mapOf(")
        for ((name, function) in functions) out.appendLine("    ${str(name)} to $function(),")
        out.appendLine(")")

        out.appendLine()
        out.appendLine("/** Every model's equalizer (data/soundcore/devices.json eq), read from OpenSCQ30. */")
        out.appendLine("internal val SOUNDCORE_EQ: List<SoundcoreEqSpec> = listOf(")
        for (d in devices) {
            @Suppress("UNCHECKED_CAST")
            val eq = d["eq"] as Map<String, Any?>? ?: continue
            val range = eq.getValue("range") as List<*>
            val channels = (eq.getValue("channels") as Number).toInt()
            @Suppress("UNCHECKED_CAST")
            val hearId = (eq["hear_id"] as Map<String, Any?>?)?.let { h ->
                "SoundcoreHearIdLayout(${str(h["field"])}, ${(h.getValue("channels") as Number).toInt()}, " +
                    "${(h.getValue("bands") as Number).toInt()}, listOf(${(h.getValue("parts") as List<*>).joinToString(", ") { str(it) }}), " +
                    "${h["empty_curve_ends_in_zero"] == true})"
            } ?: "null"
            out.appendLine(
                "    SoundcoreEqSpec(${str(d["model"])}, ${str(eq["write"])}, $channels, ${(eq.getValue("bands") as Number).toInt()}, " +
                    "${(range[0] as Number).toInt()}, ${(range[1] as Number).toInt()}, ${(eq.getValue("digits") as Number).toInt()}, " +
                    "presets = ${str(eq["presets"])}, presetBytes = ${(eq["preset_bytes"] as Number?)?.toInt() ?: 2}, " +
                    "stateChannels = ${(eq["state_channels"] as Number?)?.toInt() ?: channels}, presetOnly = ${eq["state"] == "preset_only"}, " +
                    "hearId = $hearId, gender = ${(eq["gender"] as Number?)?.toInt() ?: "null"}, " +
                    "checked = ${(eq["checked"] as String?)?.let { str(it) } ?: "null"}),",
            )
        }
        out.appendLine(")")

        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        // The parametric presets of the `03 8A` models (data/soundcore/eq_filters.json) and which model takes which table (devices.json eq_normalized).
        @Suppress("UNCHECKED_CAST")
        val filterTables = (JsonSlurper().parse(eqFiltersJson.get().asFile) as Map<String, Any?>).getValue("tables") as Map<String, List<Map<String, Any?>>>
        fun flt(v: Any?) = "${(v as Number).toDouble()}f"
        out.appendLine()
        out.appendLine("/** The normalised equalizers' presets (data/soundcore/eq_filters.json). */")
        out.appendLine("internal val SOUNDCORE_FILTER_TABLES: Map<String, List<SoundcoreNormalizedPreset>> = mapOf(")
        for ((name, presets) in filterTables) {
            val list = presets.joinToString(",\n        ", "listOf(\n        ", ",\n    )") { p ->
                @Suppress("UNCHECKED_CAST")
                val filters = (p.getValue("filters") as List<List<Any?>>).joinToString(", ", "listOf(", ")") { f ->
                    "SoundcoreFilter(${(f[0] as Number).toInt()}, ${flt(f[1])}, ${flt(f[2])}, ${flt(f[3])})"
                }
                "SoundcoreNormalizedPreset(${(p.getValue("command") as Number).toInt()}, ${str(p["key"])}, ${str(p["name"])}, $filters)"
            }
            out.appendLine("    ${str(name)} to $list,")
        }
        out.appendLine(")")
        out.appendLine()
        out.appendLine("/** Every model whose equalizer is the normalised `03 8A` (data/soundcore/devices.json eq_normalized). */")
        out.appendLine("internal val SOUNDCORE_NORMALIZED_EQ: List<SoundcoreNormalizedSpec> = listOf(")
        for (d in devices) {
            @Suppress("UNCHECKED_CAST")
            val n = d["eq_normalized"] as Map<String, Any?>? ?: continue
            val whenTable = (n["table_when"] as String?)?.let { str(it) } ?: "null"
            @Suppress("UNCHECKED_CAST")
            val ranges = (n["firmware_ranges"] as List<List<Any?>>? ?: emptyList()).joinToString(", ", "listOf(", ")") { r ->
                "${(r[0] as Number).toInt()}..${(r[1] as Number).toInt()}"
            }
            out.appendLine("    SoundcoreNormalizedSpec(${str(d["model"])}, ${str(n["table"])}, $whenTable, $ranges),")
        }
        out.appendLine(")")

        dir.resolve("SoundcoreTables.kt").writeText(out.toString())
    }
}

val generateSoundcoreTables = tasks.register<GenerateSoundcoreTables>("generateSoundcoreTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/soundcore/commands.json")
    devicesJson = rootProject.layout.projectDirectory.file("../data/soundcore/devices.json")
    eqPresetsJson = rootProject.layout.projectDirectory.file("../data/soundcore/eq_presets.json")
    buttonActionsJson = rootProject.layout.projectDirectory.file("../data/soundcore/button_actions.json")
    eqFiltersJson = rootProject.layout.projectDirectory.file("../data/soundcore/eq_filters.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.soundcore"
    outputDir = layout.buildDirectory.dir("generated/soundcore")
}

/** Writes the Samsung message numbers and models from data/samsung. */
abstract class GenerateSamsungTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val messagesJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val devicesJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val messages = (JsonSlurper().parse(messagesJson.get().asFile) as Map<String, Any?>).getValue("messages") as List<Map<String, Any?>>
        @Suppress("UNCHECKED_CAST")
        val devices = (JsonSlurper().parse(devicesJson.get().asFile) as Map<String, Any?>).getValue("devices") as List<Map<String, Any?>>
        fun str(v: Any?) = "\"" + (v as String) + "\""
        fun int(v: Any?) = (v as Number).toInt()

        val out = StringBuilder()
        out.appendLine("// Generated from data/samsung by the generateSamsungTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        out.appendLine("/** Samsung message numbers (data/samsung/messages.json), from GalaxyBudsClient. */")
        out.appendLine("public object SamsungMessage {")
        for (m in messages) {
            m["note"]?.let { out.appendLine("    /** $it */") }
            out.appendLine("    public const val ${(m.getValue("id") as String).uppercase()}: Int = ${int(m["number"])}")
        }
        val never = messages.filter { it["never_send"] == true }.joinToString(", ") { int(it["number"]).toString() }
        out.appendLine("    /** Messages PairFree never sends. */")
        out.appendLine("    public val NEVER_SEND: Set<Int> = setOf($never)")
        val names = messages.joinToString(", ") { "${int(it["number"])} to \"${it.getValue("id")}\"" }
        out.appendLine("    /** Each message's name in data/samsung/messages.json. */")
        out.appendLine("    public val NAMES: Map<Int, String> = mapOf($names)")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** Every model in data/samsung/devices.json, with GalaxyBudsClient's specification of it. */")
        out.appendLine("internal val SAMSUNG_MODELS: List<SamsungModel> = listOf(")
        for (d in devices) {
            // Samsung's own plugin (samsung_app) wins over GalaxyBudsClient field by field.
            @Suppress("UNCHECKED_CAST")
            val app = d["samsung_app"] as Map<String, Any?>? ?: emptyMap()
            @Suppress("UNCHECKED_CAST")
            val g = (d["galaxybudsclient"] as Map<String, Any?>? ?: emptyMap()) + app
            val names = (d.getValue("names") as List<*>).joinToString(", ", "listOf(", ")") { str(it) }
            val matchNames = (app["match_names"] as List<*>? ?: emptyList<Any>())
            val match = matchNames.joinToString(", ", "listOf(", ")") { str(it) }
            val baseName = g["base_name"] ?: matchNames.first()
            val layout = app["layout"]?.let { str(it) } ?: "null"
            val form = if (d["kind"] == "headphones") "io.github.omegadestroyer.pairfree.protocol.Form.HEADPHONES" else "io.github.omegadestroyer.pairfree.protocol.Form.EARBUDS"
            val touch = (g.getValue("touch_hold") as List<*>).joinToString(", ", "listOf(", ")") { p ->
                val pair = p as List<*>
                "${int(pair[0])} to ${str(pair[1])}"
            }
            @Suppress("UNCHECKED_CAST")
            val colors = (g.getValue("colors") as Map<String, Any?>).entries.joinToString(", ", "mapOf(", ")") { (k, v) -> "$k to ${str(v)}" }
            @Suppress("UNCHECKED_CAST")
            val added = app["added_features"] as Map<String, Any?>? ?: emptyMap()
            @Suppress("UNCHECKED_CAST")
            val features = ((g.getValue("features") as Map<String, Any?>) + added).entries.joinToString(", ", "mapOf(", ")") { (k, v) ->
                "${str(k)} to ${(v as Number?)?.toInt() ?: "null"}"
            }
            out.appendLine(
                "    SamsungModel(${str(d["model"])}, $names, ${str(g["device"])}, ${int(g["generation"])}, ${str(baseName)}, " +
                    "${str(g["service_uuid"])}, legacy = ${g["framing"] == "legacy"}, maxAmbientVolume = ${int(g["max_ambient_volume"])}, " +
                    "touchHold = $touch, colors = $colors, features = $features, layout = $layout, matchNames = $match, form = $form),",
            )
        }
        out.appendLine(")")

        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("SamsungTables.kt").writeText(out.toString())
    }
}

val generateSamsungTables = tasks.register<GenerateSamsungTables>("generateSamsungTables") {
    messagesJson = rootProject.layout.projectDirectory.file("../data/samsung/messages.json")
    devicesJson = rootProject.layout.projectDirectory.file("../data/samsung/devices.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.samsung"
    outputDir = layout.buildDirectory.dir("generated/samsung")
}

/** Writes Sony's command numbers, function codes and models from data/sony. */
abstract class GenerateSonyTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val functionsJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val devicesJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val presetsJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val commands = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val functions = JsonSlurper().parse(functionsJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val devices = (JsonSlurper().parse(devicesJson.get().asFile) as Map<String, Any?>).getValue("devices") as List<Map<String, Any?>>
        fun str(v: Any?) = "\"" + (v as String) + "\""
        fun int(v: Any?) = (v as Number).toInt()
        fun hex(v: Int) = "0x" + v.toString(16).uppercase().padStart(2, '0')

        val out = StringBuilder()
        out.appendLine("// Generated from data/sony by the generateSonyTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val services = commands.getValue("services") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val types = commands.getValue("data_types") as Map<String, Any?>
        out.appendLine("/** Sony's services and data types (data/sony/commands.json). */")
        out.appendLine("public object SonyWire {")
        out.appendLine("    /** The RFCOMM service of table set 1. */")
        out.appendLine("    public const val SET1_SERVICE: String = ${str(services["set1"])}")
        out.appendLine("    /** The RFCOMM service of table set 2. */")
        out.appendLine("    public const val SET2_SERVICE: String = ${str(services["set2"])}")
        out.appendLine("    /** Sony's GATT service of table set 2 (TANDEM_V2_HPC_SERVICE), used while LE Audio is on: frames are written to [GATT_WRITE] in chunks of the length [GATT_LENGTH] gives and come back as notifications of [GATT_NOTIFY]. */")
        out.appendLine("    public const val GATT_SERVICE: String = ${str(services["gatt_service"])}")
        out.appendLine("    public const val GATT_WRITE: String = ${str(services["gatt_write"])}")
        out.appendLine("    public const val GATT_NOTIFY: String = ${str(services["gatt_notify"])}")
        out.appendLine("    public const val GATT_LENGTH: String = ${str(services["gatt_length"])}")
        out.appendLine("    public const val ACK: Int = ${hex(int(types["ack"]))}")
        out.appendLine("    /** The data type of table 1's messages. */")
        out.appendLine("    public const val TABLE1: Int = ${hex(int(types["table1"]))}")
        out.appendLine("    /** The data type of table 2's messages. */")
        out.appendLine("    public const val TABLE2: Int = ${hex(int(types["table2"]))}")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val tables = commands.getValue("tables") as Map<String, Map<String, Any?>>
        val objects = mapOf("set1_table1" to "Set1", "set1_table2" to "Set1Table2", "set2_table1" to "Set2", "set2_table2" to "Set2Table2")
        out.appendLine("/** Sony's command numbers (data/sony/commands.json), one object per table: Set1 and Set2 are table 1 of each set. */")
        out.appendLine("public object SonyCommand {")
        for ((key, obj) in objects) {
            @Suppress("UNCHECKED_CAST")
            val rows = tables.getValue(key)["commands"] as List<Map<String, Any?>>
            out.appendLine("    public object $obj {")
            for (c in rows) out.appendLine("        public const val ${c["name"]}: Int = ${hex(int(c["number"]))}")
            val never = rows.filter { it["never_send"] == true }.joinToString(", ") { hex(int(it["number"])) }
            out.appendLine("        /** Commands PairFree never sends: firmware update, test and logs. */")
            out.appendLine("        public val NEVER_SEND: Set<Int> = setOf($never)")
            out.appendLine("        public val NAMES: Map<Int, String> = mapOf(${rows.joinToString(", ") { "${hex(int(it["number"]))} to ${str(it["name"])}" }})")
            out.appendLine("    }")
        }
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** The functions earbuds list in their reply to CONNECT_GET_SUPPORT_FUNCTION (data/sony/functions.json). */")
        out.appendLine("public object SonyFunction {")
        for ((key, obj) in listOf("set1" to "Set1", "set2_table1" to "Set2", "set2_table2" to "Set2Table2")) {
            @Suppress("UNCHECKED_CAST")
            val rows = functions.getValue(key) as List<Map<String, Any?>>
            out.appendLine("    public object $obj {")
            for (f in rows) out.appendLine("        public const val ${f["name"]}: Int = ${hex(int(f["code"]))}")
            out.appendLine("        public val NAMES: Map<Int, String> = mapOf(${rows.joinToString(", ") { "${hex(int(it["code"]))} to ${str(it["name"])}" }})")
            out.appendLine("    }")
        }
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val presetData = JsonSlurper().parse(presetsJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val presets = presetData.getValue("presets") as List<Map<String, Any?>>
        out.appendLine("/** Sony's EQ presets by id (data/sony/eq_presets.json). */")
        out.appendLine("internal val SONY_EQ_PRESETS: List<SonyEqPreset> = listOf(")
        for (e in presets) out.appendLine("    SonyEqPreset(${hex(int(e["id"]))}, ${str(e["name"])}, ${str(e["label"])}, custom = ${e["custom"] == true}),")
        out.appendLine(")")
        out.appendLine()
        out.appendLine("/** The preset id that names no preset, which set 1 sends with its own bands. */")
        out.appendLine("internal const val SONY_EQ_UNSPECIFIED: Int = ${hex(int(presetData["unspecified"]))}")
        out.appendLine()
        out.appendLine("/** Every model in data/sony/devices.json. */")
        out.appendLine("internal val SONY_MODELS: List<SonyModel> = listOf(")
        for (d in devices) {
            val names = (d.getValue("names") as List<*>).joinToString(", ", "listOf(", ")") { str(it) }
            val form = when (d["kind"]) {
                "earbuds" -> "EARBUDS"
                "headphones", "neckband" -> "HEADPHONES"
                else -> error("unknown kind ${d["kind"]}")
            }
            val set = (d["table_set"] as Number?)?.toInt()?.toString() ?: "null"
            out.appendLine("    SonyModel(${str(d["name"])}, $names, io.github.omegadestroyer.pairfree.protocol.Form.$form, tableSet = $set),")
        }
        out.appendLine(")")

        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("SonyTables.kt").writeText(out.toString())
    }
}

val generateSonyTables = tasks.register<GenerateSonyTables>("generateSonyTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/sony/commands.json")
    functionsJson = rootProject.layout.projectDirectory.file("../data/sony/functions.json")
    devicesJson = rootProject.layout.projectDirectory.file("../data/sony/devices.json")
    presetsJson = rootProject.layout.projectDirectory.file("../data/sony/eq_presets.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.sony"
    outputDir = layout.buildDirectory.dir("generated/sony")
}

/** Writes Bose's BMAP functions, QCE wire constants and models from data/bose. */
abstract class GenerateBoseTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val devicesJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val commands = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val devices = (JsonSlurper().parse(devicesJson.get().asFile) as Map<String, Any?>).getValue("devices") as List<Map<String, Any?>>
        fun str(v: Any?) = "\"" + (v as String) + "\""
        fun int(v: Any?) = (v as Number).toInt()
        fun hex(v: Int, digits: Int) = "0x" + v.toString(16).uppercase().padStart(digits, '0')
        // SettingsMultipoint -> SETTINGS_MULTIPOINT, ControlANROnly -> CONTROL_ANR_ONLY.
        fun snake(name: String) = name.replace(Regex("([a-z0-9])([A-Z])"), "$1_$2").replace(Regex("([A-Z]+)([A-Z][a-z])"), "$1_$2").uppercase()

        val out = StringBuilder()
        out.appendLine("// Generated from data/bose by the generateBoseTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val qce = commands.getValue("qce") as Map<String, Any?>
        out.appendLine("/** Bragi services and fields for QuietComfort Earbuds (2024). */")
        out.appendLine("public object BoseQceWire {")
        for ((name, value) in qce) {
            val definition = if (value is String) "String = ${str(value)}" else "Int = ${int(value)}"
            out.appendLine("    public const val $name: $definition")
        }
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val operators = commands.getValue("operators") as Map<String, Any?>
        out.appendLine("/** BMAP operators (data/bose/commands.json), the low four bits of a packet's third byte. */")
        out.appendLine("public object BoseOperator {")
        for ((name, value) in operators) out.appendLine("    public const val ${name.uppercase()}: Int = ${int(value)}")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val blocks = commands.getValue("blocks") as List<Map<String, Any?>>
        out.appendLine("/**")
        out.appendLine(" * Bose's BMAP functions (data/bose/commands.json), each as its function block shifted left by 8 and its")
        out.appendLine(" * function: [block] and [function] take them apart.")
        out.appendLine(" */")
        out.appendLine("public object BoseFunction {")
        val seen = mutableSetOf<String>()
        val all = mutableListOf<Triple<String, Int, Boolean>>()
        for (b in blocks) {
            @Suppress("UNCHECKED_CAST")
            for (f in b.getValue("functions") as List<Map<String, Any?>>) {
                val name = snake(f.getValue("name") as String)
                check(seen.add(name)) { "two functions named $name" }
                val id = (int(b["block"]) shl 8) or int(f["function"])
                all += Triple(f.getValue("name") as String, id, f["never_send"] == true)
                out.appendLine("    public const val $name: Int = ${hex(id, 4)}")
            }
        }
        out.appendLine("    /** Functions PairFree never sends: firmware update, factory default, ship mode, reset, power and authentication. */")
        out.appendLine("    public val NEVER_SEND: Set<Int> = setOf(${all.filter { it.third }.joinToString(", ") { hex(it.second, 4) }})")
        out.appendLine("    public val NAMES: Map<Int, String> = mapOf(${all.joinToString(", ") { "${hex(it.second, 4)} to ${str(it.first)}" }})")
        out.appendLine("    public fun block(id: Int): Int = id shr 8")
        out.appendLine("    public fun function(id: Int): Int = id and 0xFF")
        out.appendLine("    public fun of(block: Int, function: Int): Int = (block shl 8) or function")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** Every model in data/bose/devices.json. */")
        out.appendLine("internal val BOSE_MODELS: List<BoseModel> = listOf(")
        for (d in devices) {
            val form = when (d["kind"]) {
                "earbuds" -> "EARBUDS"
                "headphones", "neckband" -> "HEADPHONES"
                else -> error("unknown kind ${d["kind"]}")
            }
            val id = (d.getValue("product_id") as String).toInt(16)
            out.appendLine("    BoseModel(${hex(id, 4)}, ${str(d["name"])}, ${str(d["codename"])}, io.github.omegadestroyer.pairfree.protocol.Form.$form),")
        }
        out.appendLine(")")

        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("BoseTables.kt").writeText(out.toString())
    }
}

val generateBoseTables = tasks.register<GenerateBoseTables>("generateBoseTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/bose/commands.json")
    devicesJson = rootProject.layout.projectDirectory.file("../data/bose/devices.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.bose"
    outputDir = layout.buildDirectory.dir("generated/bose")
}

/** Writes JBL's Harman commands and models from data/jbl. */
abstract class GenerateJblTables : DefaultTask() {
    /** A model's newer gesture page sets as one string (JblModel.ui4Gestures), or null. */
    private fun ui4(value: Any?): String {
        val sides = value as Map<*, *>? ?: return "null"
        return sides.entries.joinToString("|", "\"", "\"") { (side, sets) ->
            "$side:" + (sets as Map<*, *>).entries.joinToString(";") { (set, actions) ->
                "$set=" + (actions as List<*>).joinToString(",") { if (it == null) "" else (it as Number).toInt().toString() }
            }
        }
    }

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val devicesJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val eqPresetsJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val gestureConfigJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val commands = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val devices = (JsonSlurper().parse(devicesJson.get().asFile) as Map<String, Any?>).getValue("devices") as List<Map<String, Any?>>
        @Suppress("UNCHECKED_CAST")
        val eqPresets = JsonSlurper().parse(eqPresetsJson.get().asFile) as Map<String, Any?>
        fun str(v: Any?) = "\"" + (v as String) + "\""
        fun hex(v: Int) = "0x" + v.toString(16).uppercase().padStart(2, '0')
        fun byte(v: Any?) = (v as String).toInt(16)
        fun int(v: Any?) = (v as Number).toInt()
        @Suppress("UNCHECKED_CAST")
        fun map(key: String) = commands.getValue(key) as Map<String, Any?>
        fun constants(name: String, doc: String, values: Map<String, Int>, out: StringBuilder) {
            out.appendLine("/** $doc */")
            out.appendLine("public object $name {")
            for ((k, v) in values) out.appendLine("    public const val ${k.uppercase()}: Int = ${hex(v)}")
            out.appendLine("}")
            out.appendLine()
        }

        val out = StringBuilder()
        out.appendLine("// Generated from data/jbl by the generateJblTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val list = commands.getValue("commands") as List<Map<String, Any?>>
        out.appendLine("/** Harman's command numbers (data/jbl/commands.json); a reply comes back under the command's reply number. */")
        out.appendLine("public object JblCommand {")
        out.appendLine("    public const val START: Int = ${hex(int(commands["start"]))}")
        for (c in list) {
            val name = (c.getValue("name") as String).uppercase()
            out.appendLine("    public const val $name: Int = ${hex(byte(c["command"]))}")
            c["reply"]?.let { out.appendLine("    public const val ${name}_REPLY: Int = ${hex(byte(it))}") }
        }
        out.appendLine("    /** Commands with a two-byte length, low byte first. */")
        out.appendLine("    public val WIDE: Set<Int> = setOf(${list.filter { it["wide"] == true }.joinToString(", ") { hex(byte(it["command"])) }})")
        @Suppress("UNCHECKED_CAST")
        val never = commands.getValue("never_send") as Map<String, Any?>
        out.appendLine("    /** Commands PairFree never sends: ${never.values.joinToString(", ")}. */")
        out.appendLine("    public val NEVER_SEND: Set<Int> = setOf(${never.keys.joinToString(", ") { hex(byte(it)) }})")
        out.appendLine("}")
        out.appendLine()
        constants("JblStatus", "The status types of command 21 (data/jbl/commands.json).", map("status_types").mapValues { byte(it.value) }, out)
        constants("JblNoise", "Command 91's sub-commands, and its modes (data/jbl/commands.json).",
            map("noise_sub").mapValues { byte(it.value) } + map("noise_modes").mapKeys { "mode_" + it.key }.mapValues { int(it.value) }, out)
        constants("JblAmbient", "Command 32's values (data/jbl/commands.json).", map("ambient_values").mapValues { int(it.value) }, out)
        constants("JblEqWire", "The EQ command's sub-commands and categories (data/jbl/commands.json eq).", map("eq").mapValues { int(it.value) }, out)
        constants("JblSegmentEq", "Realtek's segment EQ's sub-commands, provider, part spacing and rate codes (data/jbl/commands.json segment_eq).",
            map("segment_eq").filterKeys { !it.startsWith("_") }.mapValues { int(it.value) }, out)
        constants("JblEq41", "The older BES classes' EQ commands, sizes and categories (data/jbl/commands.json eq41).",
            map("eq41").filterKeys { !it.startsWith("_") }.mapValues { (_, v) -> if (v is String) byte(v) else int(v) }, out)
        constants("JblFeature", "Harman's feature record types and the feature ids PairFree reads or writes (data/jbl/commands.json).",
            map("feature_types").mapKeys { "type_" + it.key }.mapValues { int(it.value) } + map("features").mapValues { int(it.value) }, out)
        val p4 = map("protocol4")
        @Suppress("UNCHECKED_CAST")
        val p4Never = p4.getValue("never_send") as Map<String, Any?>
        out.appendLine("/** JBL's protocol 4: its identifiers, commands and the feature ids PairFree uses (data/jbl/commands.json). */")
        out.appendLine("public object JblP4 {")
        out.appendLine("    public const val IDENTIFIER: Int = ${hex(int(p4["identifier"]))}")
        out.appendLine("    public const val IDENTIFIER_CASE: Int = ${hex(int(p4["identifier_case"]))}")
        @Suppress("UNCHECKED_CAST")
        for ((k, v) in p4.getValue("commands") as Map<String, Any?>) out.appendLine("    public const val ${k.uppercase()}: Int = ${hex((v as String).toInt(16))}")
        @Suppress("UNCHECKED_CAST")
        for ((k, v) in p4.getValue("features") as Map<String, Any?>) out.appendLine("    public const val FEATURE_${k.uppercase()}: Int = ${hex(int(v))}")
        out.appendLine("    /** The EQ info's category for a curve of the user's own, which JBL's app calls 230 elsewhere. */")
        out.appendLine("    public const val EQ_CUSTOM: Int = ${int(p4["eq_custom"])}")
        out.appendLine("    /** A level of 127 leaves the mode's level as it is. */")
        out.appendLine("    public const val IGNORE_LEVEL: Int = ${int(p4["ignore_level"])}")
        out.appendLine("    /** Commands PairFree never sends: ${p4Never.values.joinToString(", ")}. */")
        out.appendLine("    public val NEVER_SEND: Set<Int> = setOf(${p4Never.keys.joinToString(", ") { hex(it.toInt(16)) }})")
        out.appendLine("}")
        out.appendLine()
        val race = map("airoha")
        @Suppress("UNCHECKED_CAST")
        fun raceMap(key: String) = race.getValue(key) as Map<String, Any?>
        out.appendLine("/** Airoha's RACE commands as JBL's app sends them to its Airoha models (data/jbl/commands.json, airoha). */")
        out.appendLine("public object JblRace {")
        out.appendLine("    public const val START: Int = ${hex(byte(race["start"]))}")
        for ((k, v) in raceMap("types")) out.appendLine("    public const val TYPE_${k.uppercase()}: Int = ${hex(byte(v))}")
        out.appendLine("    public const val SPP_UUID: String = ${str(race["spp_uuid"])}")
        for ((k, v) in raceMap("gatt")) out.appendLine("    public const val GATT_${k.uppercase()}: String = ${str(v)}")
        for ((k, v) in raceMap("commands")) out.appendLine("    public const val ${k.uppercase()}: Int = 0x${(v as String).uppercase()}")
        for ((k, v) in raceMap("mmi_modules")) out.appendLine("    public const val MMI_${k.uppercase()}: Int = ${int(v)}")
        for ((k, v) in raceMap("config_modules")) out.appendLine("    public const val CONFIG_${k.uppercase()}: Int = ${int(v)}")
        for ((k, v) in raceMap("notify_modules")) out.appendLine("    public const val NOTIFY_${k.uppercase()}: Int = ${int(v)}")
        for ((k, v) in raceMap("nv_keys")) out.appendLine("    public const val NV_${k.uppercase()}: Int = 0x${(v as String).uppercase()}")
        for ((k, v) in raceMap("peq")) if (!k.startsWith("_")) out.appendLine("    public const val PEQ_${k.uppercase()}: Int = ${if (v is String) "0x" + v.uppercase() else int(v).toString()}")
        for ((k, v) in raceMap("gesture")) if (v is String && !k.startsWith("_")) out.appendLine("    public const val GESTURE_${k.uppercase()}: Int = 0x${v.uppercase()}")
        out.appendLine("    public const val GESTURE_READ_LENGTH: Int = ${int(raceMap("gesture")["read_length"])}")
        for ((k, v) in raceMap("anc")) out.appendLine("    public const val ANC_${k.uppercase()}: Int = ${if (v is String) hex(byte(v)) else int(v).toString()}")
        for ((k, v) in raceMap("key_events")) out.appendLine("    public const val KEY_${k.uppercase()}: Int = 0x${(v as String).uppercase()}")
        for ((k, v) in raceMap("prompt_language")) out.appendLine("    public const val PROMPT_${k.uppercase()}: Int = ${int(v)}")
        out.appendLine("    /** The sound effects' numbers in the voice EQ setting, by the names devices.json gives them. */")
        out.appendLine("    public val SOUND_EFFECTS: Map<String, Int> = mapOf(${raceMap("sound_effects").entries.joinToString(", ") { "${str(it.key)} to ${int(it.value)}" }})")
        val raceNever = raceMap("never_send")
        out.appendLine("    /** Commands PairFree never sends: ${raceNever.values.joinToString(", ")}. */")
        out.appendLine("    public val NEVER_SEND: Set<Int> = setOf(${raceNever.keys.joinToString(", ") { "0x" + it.uppercase() }})")
        out.appendLine("    /** The only key events PairFree sends; the others include factory reset, power off and pairing. */")
        out.appendLine("    public val KEY_EVENTS: Set<Int> = setOf(${raceMap("key_events").values.joinToString(", ") { "0x" + (it as String).uppercase() }})")
        out.appendLine("}")
        out.appendLine()
        // Airoha's gesture key map per chip variant (data/jbl/commands.json, airoha.gesture): K, the gesture's own key type, is -1.
        @Suppress("UNCHECKED_CAST")
        val gestureVariants = raceMap("gesture").getValue("variants") as Map<String, Map<String, Any?>>
        // JBL's plain variant writes eight zero bytes for an earbud with no gesture (MmiStage_SetGesture).
        AirohaGestureCode.write("AIROHA_GESTURE_VARIANTS", "data/jbl/commands.json, airoha.gesture", gestureVariants, setOf("plain"), out)

        // JBL's presets (data/jbl/eq_presets.json): one list per preset file, and per series the standard ones its group names
        // after an Off of flat bands, as JBL's app adds it (pp.a.f).
        fun f(v: Any?) = (v as Number).toFloat().toString() + "f"
        @Suppress("UNCHECKED_CAST")
        fun preset(p: Map<String, Any?>): String {
            val gains = (p["gains"] as List<Number>?) ?: listOf(0, 0)
            val bands = (p.getValue("bands") as List<List<Number>>).joinToString(", ") { b -> "JblEqBand(${b[0].toInt()}, ${f(b[1])}, ${f(b[2])}, ${f(b[3])})" }
            return "JblEqPreset(${str(p["name"])}, ${int(p["category"])}, ${(p["index"] as Number?)?.toInt()}, ${f(gains[0])}, ${f(gains[1])}, listOf($bands))"
        }
        @Suppress("UNCHECKED_CAST")
        val presetFiles = eqPresets.getValue("files") as Map<String, List<Map<String, Any?>>>
        @Suppress("UNCHECKED_CAST")
        val standard = (eqPresets.getValue("standard") as List<Map<String, Any?>>)
        @Suppress("UNCHECKED_CAST")
        val groups = eqPresets.getValue("groups") as Map<String, List<Number>>
        fun ident(key: String) = "EQ_" + key.uppercase().replace(Regex("[^A-Z0-9]"), "_")
        val off = "JblEqPreset(\"Off\", 0, null, 0f, 0f, listOf(" + listOf(32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000).joinToString(", ") { "JblEqBand(1, $it.0f, 0f, 1f)" } + "))"
        // One function per list: as values they would all be built in one class initialiser, which grows past the JVM's limit.
        for ((key, list) in presetFiles) out.appendLine("private fun ${ident(key)}(): List<JblEqPreset> = listOf(${list.joinToString(", ") { preset(it) }})")
        for ((series, categories) in groups) {
            val picked = categories.map { c -> standard.first { int(it["category"]) == c.toInt() } }
            out.appendLine("private fun ${ident("series_" + series)}(): List<JblEqPreset> = listOf($off, ${picked.joinToString(", ") { preset(it) }})")
        }
        out.appendLine()
        // The protocol 4 models' gesture page (data/jbl/gesture_config.json).
        @Suppress("UNCHECKED_CAST")
        val gestureConfig = JsonSlurper().parse(gestureConfigJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        fun p5(entry: Any?): String = ((entry as Map<String, Any?>).getValue("gestures") as List<Map<String, Any?>>).joinToString(", ", "listOf(", ")") { g ->
            @Suppress("UNCHECKED_CAST")
            val functions = (g.getValue("functions") as Map<String, Any?>).entries.joinToString(", ", "linkedMapOf(", ")") { "${str(it.key)} to ${int(it.value)}" }
            "JblP5Gesture(0x${g["feature"]}, ${str(g["place"])}, ${str(g["gesture"])}, ${g["default"]?.let { str(it) } ?: "null"}, $functions)"
        }
        out.appendLine("/** The protocol 4 models' gesture pages, \"common\" or by product id (data/jbl/gesture_config.json). */")
        out.appendLine("internal val JBL_P5_GESTURES: Map<String, List<JblP5Gesture>> = mapOf(")
        out.appendLine("    \"common\" to ${p5(gestureConfig["common"])},")
        @Suppress("UNCHECKED_CAST")
        for ((pid, e) in gestureConfig.getValue("products") as Map<String, Any?>) out.appendLine("    ${str(pid)} to ${p5(e)},")
        out.appendLine(")")
        out.appendLine()
        out.appendLine("/** Every model in data/jbl/devices.json. */")
        out.appendLine("internal val JBL_MODELS: List<JblModel> = listOf(")
        for (d in devices) {
            val form = when (d["kind"]) {
                "earbuds" -> "EARBUDS"
                "headphones", "glasses" -> "HEADPHONES"
                else -> error("unknown kind ${d["kind"]}")
            }
            @Suppress("UNCHECKED_CAST")
            val pids = (d.getValue("pids") as List<String>).joinToString(", ") { "0x" + it.uppercase() }
            val family = when (d["family"]) {
                "direct" -> "DIRECT"
                "feature" -> "FEATURE"
                "p4" -> "P4"
                "airoha" -> "AIROHA"
                else -> error("unknown family ${d["family"]}")
            }
            val noise = d["noise"]?.let { "JblModel.Noise." + (it as String).uppercase() } ?: "null"
            @Suppress("UNCHECKED_CAST")
            val modes = (d["modes"] as List<String>?).orEmpty().joinToString(", ") { "JblModel.Mode." + it.uppercase() }
            val autoOff = d["auto_off"]?.let { "JblModel.AutoOff." + (it as String).uppercase() } ?: "null"
            @Suppress("UNCHECKED_CAST")
            val minutes = (d["auto_off_minutes"] as List<Number>?).orEmpty().joinToString(", ")
            val gatt = when (d["connect"]) {
                "BLE" -> "true"
                "BT" -> "false"
                else -> error("unknown connect ${d["connect"]}")
            }
            val security = (d["security"] as Number?)?.toInt() ?: 0
            val extras = (d["settings"] as List<*>? ?: emptyList<Any>()).joinToString(", ", "setOf(", ")") { str(it) }
            @Suppress("UNCHECKED_CAST")
            val sav = (d["smart_audio_video"] as Map<String, List<Number>>?)?.let { m ->
                m.entries.joinToString(", ", "mapOf(", ")") { (k, v) -> "${str(k)} to listOf(${v.joinToString(", ") { it.toInt().toString() }})" }
            } ?: "emptyMap()"
            val effects = (d["effects"] as List<*>? ?: emptyList<Any>()).joinToString(", ", "listOf(", ")") { str(it) }
            @Suppress("UNCHECKED_CAST")
            val eq = (d["eq"] as Map<String, Any?>?)?.let { e ->
                val path = when (e["path"]) {
                    "a2" -> "A2"
                    "a2_q10" -> "A2_Q10"
                    "41" -> "CMD41"
                    "club" -> "CLUB"
                    "segment" -> "SEGMENT"
                    "p4" -> "P4"
                    "airoha" -> "AIROHA"
                    else -> error("unknown eq path ${e["path"]}")
                }
                val presets = ((e["presets"] as String?)?.let { ident(it) } ?: ident("series_" + (e["series"] as String))) + "()"
                val range = (e.getValue("range") as List<Number>).maxOf { Math.abs(it.toInt()) }
                "JblEqSpec(JblEqSpec.Path.$path, $presets, $range, readsDesign = ${e["design"] == true}, calibrate = ${e["calibrate"] == true}, airohaLib = ${e["lib"] == "airoha"}, " +
                    "halveCustomUntil = ${(e["halve_custom_until"] as String?)?.let { str(it) }}, " +
                    "airohaRates = listOf(${(e["rates"] as List<*>?).orEmpty().joinToString(", ") { int(it).toString() }}), " +
                    "eqSettings2 = ${e["eq_settings2"] == true})"
            } ?: "null"
            out.appendLine(
                "    JblModel(${str(d["name"])}, listOf($pids), io.github.omegadestroyer.pairfree.protocol.Form.$form, gatt = $gatt, " +
                    "family = JblModel.Family.$family, noise = $noise, modes = listOf($modes), autoOff = $autoOff, " +
                    "autoOffMinutes = listOf($minutes), autoPlayPause = ${d["auto_play_pause"] == true}, security = $security, " +
                    "extras = $extras, smartAudioVideo = $sav, besSmartSwitch = ${d["smart_switch"] == "bes"}, findStatus = ${d["find"] == "status"}, effects = $effects, gestureNoise = ${(d["gesture_noise"] as Number?)?.toInt() ?: 11}, " +
                    "racePush = ${d["push_status"] != false}, names = ${(d["names"] as List<*>? ?: emptyList<Any>()).joinToString(", ", "listOf(", ")") { str(it) }}, eq = $eq, " +
                    "airohaGestures = ${d["airoha_gestures"]?.let { str(it) } ?: "null"}, gestureUll = ${d["gesture_ull"] == true}, " +
                    "p5Gestures = ${d["p5_gestures"]?.let { str(it) } ?: "null"}, ui4Gestures = ${ui4(d["ui4_gestures"])}, scanFirst = ${d["scan_first"] == true}, leAudio = ${d["le_audio"] == true}, " +
                    "ancSubModes = ${(d["anc_sub_modes"] as List<*>? ?: emptyList<Any>()).joinToString(", ", "listOf(", ")") { str(it) }}, " +
                    "assistants = ${(d["assistants"] as List<*>? ?: emptyList<Any>()).joinToString(", ", "listOf(", ")") { str(it) }}, alexaAfter = ${d["alexa_after"]?.let { str(it) } ?: "null"}, " +
                    "assistantHeadband = ${d["assistant_headband"] == true}, hotword = ${d["hotword"] == true}),",
            )
        }
        out.appendLine(")")

        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("JblTables.kt").writeText(out.toString())
    }
}

val generateJblTables = tasks.register<GenerateJblTables>("generateJblTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/jbl/commands.json")
    devicesJson = rootProject.layout.projectDirectory.file("../data/jbl/devices.json")
    eqPresetsJson = rootProject.layout.projectDirectory.file("../data/jbl/eq_presets.json")
    gestureConfigJson = rootProject.layout.projectDirectory.file("../data/jbl/gesture_config.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.jbl"
    outputDir = layout.buildDirectory.dir("generated/jbl")
}

/** Writes Apple's accessory protocol constants and the AirPods and Beats models from data/apple. */
abstract class GenerateAppleTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val devicesJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val commands = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val devices = (JsonSlurper().parse(devicesJson.get().asFile) as Map<String, Any?>).getValue("devices") as List<Map<String, Any?>>
        fun str(v: Any?) = "\"" + (v as String) + "\""
        fun hex(v: Int) = "0x" + v.toString(16).uppercase().padStart(2, '0')
        fun byte(v: Any?) = (v as String).toInt(16)
        fun bytes(v: Any?) = "byteArrayOf(" + (v as String).chunked(2).joinToString(", ") { "0x${it.uppercase()}.toByte()" } + ")"
        @Suppress("UNCHECKED_CAST")
        fun map(key: String) = commands.getValue(key) as Map<String, Any?>

        val out = StringBuilder()
        out.appendLine("// Generated from data/apple by the generateAppleTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        out.appendLine("/** The channel and the fixed packets of Apple's accessory protocol (data/apple/commands.json). */")
        out.appendLine("public object AppleWire {")
        out.appendLine("    /** The L2CAP channel (PSM) the AirPods listen on. */")
        out.appendLine("    public const val PSM: Int = ${(commands["psm"] as Number).toInt()}")
        out.appendLine("    /** The service AirPods and Apple-chip Beats list, by which a paired device is known as one. */")
        out.appendLine("    public const val SERVICE_UUID: String = ${str(commands["service_uuid"])}")
        out.appendLine("    public val HEADER: ByteArray get() = ${bytes(commands["header"])}")
        out.appendLine("    /** Sent first, whole; the AirPods answer nothing before it. */")
        out.appendLine("    public val HANDSHAKE: ByteArray get() = ${bytes(commands["handshake"])}")
        out.appendLine("    /** The opcode and data that switch on features Apple keeps to its own devices. */")
        out.appendLine("    public val FEATURE_FLAGS: ByteArray get() = ${bytes(commands["feature_flags"])}")
        out.appendLine("    /** The opcode and data that ask for notifications: battery, ear detection, settings. */")
        out.appendLine("    public val NOTIFICATIONS: ByteArray get() = ${bytes(commands["notifications"])}")
        val switch = map("switch")
        out.appendLine("    public const val ON: Int = ${(switch["on"] as Number).toInt()}")
        out.appendLine("    public const val OFF: Int = ${(switch["off"] as Number).toInt()}")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val never = commands.getValue("never_send") as Map<String, Map<String, Any?>>
        out.appendLine("/** The opcodes PairFree reads (data/apple/commands.json). */")
        out.appendLine("public object AppleOpcode {")
        for ((name, v) in map("opcodes")) out.appendLine("    public const val ${name.uppercase()}: Int = ${hex(byte(v))}")
        out.appendLine("    /** Opcodes PairFree never sends: ${never.getValue("opcodes").values.joinToString("; ")}. */")
        out.appendLine("    public val NEVER_SEND: Set<Int> = setOf(${never.getValue("opcodes").keys.joinToString(", ") { hex(byte(it)) }})")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val controls = commands.getValue("controls") as List<Map<String, Any?>>
        out.appendLine("/** Control command ids (opcode 09) and the values of those with named ones (data/apple/commands.json). */")
        out.appendLine("public object AppleControl {")
        for (c in controls) out.appendLine("    public const val ${(c.getValue("name") as String).uppercase()}: Int = ${hex(byte(c["id"]))}")
        out.appendLine("    /** Control commands PairFree never sends: ${never.getValue("controls").values.joinToString("; ")}. */")
        out.appendLine("    public val NEVER_SEND: Set<Int> = setOf(${never.getValue("controls").keys.joinToString(", ") { hex(byte(it)) }})")
        out.appendLine("    public val VALUES: Map<Int, Map<Int, String>> = mapOf(")
        for (c in controls) {
            @Suppress("UNCHECKED_CAST")
            val values = c["values"] as Map<String, Any?>? ?: continue
            out.appendLine("        ${hex(byte(c["id"]))} to mapOf(${values.entries.joinToString(", ") { "${it.key.toInt()} to ${str(it.value)}" }}),")
        }
        out.appendLine("    )")
        out.appendLine("    public val SWITCHES: Set<Int> = setOf(${controls.filter { it["kind"] == "switch" }.joinToString(", ") { hex(byte(it["id"])) }})")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** Every model in data/apple/devices.json. */")
        out.appendLine("internal val APPLE_MODELS: List<AppleModel> = listOf(")
        for (d in devices) {
            val form = when (d["kind"]) {
                "earbuds" -> "EARBUDS"
                "headphones" -> "HEADPHONES"
                else -> error("unknown kind ${d["kind"]}")
            }
            @Suppress("UNCHECKED_CAST")
            val numbers = (d.getValue("model_numbers") as List<String>).joinToString(", ") { str(it) }
            out.appendLine(
                "    AppleModel(${str(d["name"])}, io.github.omegadestroyer.pairfree.protocol.Form.$form, listOf($numbers), " +
                    "0x${d["product_id"]}, adaptive = ${d["adaptive"] == true}, b2p = ${d["b2p"] == true}, bcd = ${d["bcd"] == true}, features = listOf(${((d["features"] as? List<String>) ?: emptyList()).joinToString(", ") { str(it) }})),",
            )
        }
        out.appendLine(")")

        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("AppleTables.kt").writeText(out.toString())
    }
}

val generateAppleTables = tasks.register<GenerateAppleTables>("generateAppleTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/apple/commands.json")
    devicesJson = rootProject.layout.projectDirectory.file("../data/apple/devices.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.apple"
    outputDir = layout.buildDirectory.dir("generated/apple")
}

/** Writes Nothing's commands, frame constants and models from data/nothing. */
abstract class GenerateNothingTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val devicesJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val commands = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val devices = (JsonSlurper().parse(devicesJson.get().asFile) as Map<String, Any?>).getValue("devices") as List<Map<String, Any?>>
        fun str(v: Any?) = "\"" + (v as String).replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""
        fun int(v: Any?) = (v as Number).toInt()
        fun hex(v: Int) = "0x" + v.toString(16).uppercase().padStart(4, '0')
        fun strings(v: Any?) = (v as List<*>).joinToString(", ", "listOf(", ")") { str(it) }
        fun ints(v: Any?) = (v as List<*>).joinToString(", ", "listOf(", ")") { int(it).toString() }

        val out = StringBuilder()
        out.appendLine("// Generated from data/nothing by the generateNothingTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val frame = commands.getValue("frame") as Map<String, Any?>
        out.appendLine("/** The frame's constants (data/nothing/commands.json, frame). */")
        out.appendLine("public object NothingWire {")
        out.appendLine("    /** The serial service Nothing's earbuds offer for control. */")
        out.appendLine("    public const val SERVICE_UUID: String = ${str(frame["service_uuid"])}")
        out.appendLine("    public const val START: Int = 0x${frame["start"]}")
        out.appendLine("    /** The control field Nothing's app sends: a TWS headset, multi-frame bit, and a CRC. */")
        out.appendLine("    public const val CONTROL_SENT: Int = 0x${frame["control_sent"]}")
        out.appendLine("    public const val DEVICE_TYPE_TWS: Int = ${int(frame["device_type_tws"])}")
        out.appendLine("    /** A reply is the command it answers with this mask applied. */")
        out.appendLine("    public const val REPLY_MASK: Int = 0x${frame["reply_mask"]}")
        out.appendLine("    /** The frame sequence number counts up to this, then starts over at 0. */")
        out.appendLine("    public const val FSN_WRAP: Int = ${int(frame["fsn_wrap"])}")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val list = commands.getValue("commands") as List<Map<String, Any?>>
        out.appendLine("/** Nothing's commands (data/nothing/commands.json), by the names Nothing X gives them. */")
        out.appendLine("public object NothingCommand {")
        val seen = mutableSetOf<String>()
        for (c in list) {
            val name = c.getValue("name") as String
            check(seen.add(name)) { "two commands named $name" }
            out.appendLine("    public const val $name: Int = 0x${c["code"]}")
        }
        fun codes(pred: (Map<String, Any?>) -> Boolean) = list.filter(pred).joinToString(", ") { "0x${it["code"]}" }
        out.appendLine("    /** Firmware update, factory reset, calibration, test and debug traffic: never sent. */")
        out.appendLine("    public val NEVER_SEND: Set<Int> = setOf(${codes { it["never_send"] == true }})")
        out.appendLine("    /** Reads whose replies hold a serial number or other devices' addresses: never sent. */")
        out.appendLine("    public val PRIVATE: Set<Int> = setOf(${codes { it["private"] == true }})")
        out.appendLine("    public val NAMES: Map<Int, String> = mapOf(${list.joinToString(", ") { "0x${it["code"]} to ${str(it["name"])}" }})")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** Every model in data/nothing/devices.json. */")
        out.appendLine("internal val NOTHING_MODELS: List<NothingModel> = listOf(")
        for (d in devices) {
            val form = when (d["kind"]) {
                "earbuds" -> "EARBUDS"
                "headphones", "neckband" -> "HEADPHONES"
                else -> error("unknown kind ${d["kind"]}")
            }
            out.appendLine("    NothingModel(")
            out.appendLine("        ${str(d["product_id"])}, ${str(d["name"])}, ${str(d["codename"])}, ${strings(d["names"])}, io.github.omegadestroyer.pairfree.protocol.Form.$form,")
            out.appendLine("        crc = ${d["crc"]}, activate = ${d["activate"]}, headTracking = ${d["head_tracking"]},")
            out.appendLine("        configs = listOf(")
            @Suppress("UNCHECKED_CAST")
            for (c in d.getValue("configs") as List<Map<String, Any?>>) {
                @Suppress("UNCHECKED_CAST")
                val gestures = (c["gestures"] as List<Map<String, Any?>>).joinToString(", ", "listOf(", ")") { g ->
                    "NothingGesture(${int(g["device"])}, ${int(g["button"])}, ${int(g["gesture"])}, ${g["custom"]}, ${ints(g["operations"])}, ${ints(g["fixed"])})"
                }
                out.appendLine("            NothingConfig(")
                out.appendLine("                minFirmware = ${c["min_firmware"]?.let(::str) ?: "null"}, maxFirmware = ${c["max_firmware"]?.let(::str) ?: "null"},")
                out.appendLine("                anc = ${strings(c["anc"])}, eqPresets = ${c["eq_presets"]}, bassBoost = ${c["bass_boost"]}, spatialAudio = ${c["spatial_audio"]},")
                out.appendLine("                codecs = ${strings(c["codecs"])}, earDetection = ${c["ear_detection"]}, lowLatency = ${c["low_latency"]}, fitTest = ${c["fit_test"] == true}, dualConnection = ${c["dual_connection"] == true}, diracOpteo = ${c["dirac_opteo"] == true}, personalizedAnc = ${c["personalized_anc"] == true}, powerOffTime = ${c["power_off_time"] == true}, callTransparency = ${c["call_transparency"] == true}, advancedEq = ${c["advanced_eq"] == true}, leakageProtection = ${c["leakage_protection"] == true}, spatialModes = ${strings(c["spatial_modes"] ?: emptyList<String>())},")
                out.appendLine("                gestures = $gestures,")
                @Suppress("UNCHECKED_CAST")
                val simple = c["simple_eq"] as Map<String, Any?>?
                if (simple != null) {
                    fun num(key: String) = (simple.getValue(key) as Number).toDouble()
                    out.appendLine("                simpleEq = NothingSimpleEq(${num("freqLow")}, ${num("qLow")}, ${num("freqPeak")}, ${num("qPeak")}, ${num("freqHigh")}, ${num("qHigh")}),")
                }
                out.appendLine("            ),")
            }
            out.appendLine("        ),")
            out.appendLine("    ),")
        }
        out.appendLine(")")

        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("NothingTables.kt").writeText(out.toString())
    }
}

val generateNothingTables = tasks.register<GenerateNothingTables>("generateNothingTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/nothing/commands.json")
    devicesJson = rootProject.layout.projectDirectory.file("../data/nothing/devices.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.nothing"
    outputDir = layout.buildDirectory.dir("generated/nothing")
}

/** Writes the Pixel Buds' transports, settings, values and models from data/pixel. */
abstract class GeneratePixelTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val devicesJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val c = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val devices = (JsonSlurper().parse(devicesJson.get().asFile) as Map<String, Any?>).getValue("devices") as List<Map<String, Any?>>
        fun str(v: Any?) = "\"" + (v as String).replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""
        fun int(v: Any?) = (v as Number).toLong().toInt()
        fun num(v: Any?) = (v as Number).toDouble().toString() + "f"
        @Suppress("UNCHECKED_CAST")
        fun obj(v: Any?) = v as Map<String, Any?>
        fun intMap(v: Any?) = obj(v).entries.joinToString(", ", "mapOf(", ")") { "${str(it.key)} to ${int(it.value)}" }
        fun strings(v: Any?) = (v as List<*>).joinToString(", ", "listOf(", ")") { str(it) }

        val maestro = obj(c["maestro"])
        val tlv = obj(c["tlv"])
        val peers = obj(maestro["peers"])
        val codes = obj(tlv["codes"])
        val types = obj(maestro["packet_types"])
        val methods = obj(maestro["methods"])
        val slots = obj(c["family_slots"])
        val out = StringBuilder()
        out.appendLine("// Generated from data/pixel by the generatePixelTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        out.appendLine("/** The Pixel Buds' two transports (data/pixel/commands.json, maestro and tlv). */")
        out.appendLine("public object PixelWire {")
        out.appendLine("    /** Maestro's serial service, on the Pixel Buds Pro, Pro 2 and 2a, and as some phones list it, byte-reversed. */")
        out.appendLine("    public const val MAESTRO_UUID: String = ${str(maestro["uuid"])}")
        out.appendLine("    public const val MAESTRO_UUID_REVERSED: String = ${str(maestro["uuid_reversed"])}")
        out.appendLine("    /** The plain frames' serial service, on the Pixel Buds (2020) and A-Series. */")
        out.appendLine("    public const val TLV_UUID: String = ${str(tlv["uuid"])}")
        out.appendLine("    public const val TLV_UUID_REVERSED: String = ${str(tlv["uuid_reversed"])}")
        out.appendLine("    /** The original Pixel Buds' (2017) three services, all listed together (data/pixel/commands.json, first_generation). */")
        out.appendLine("    public val FIRST_GENERATION_UUIDS: List<String> = ${strings(obj(c["first_generation"])["uuids"])}")
        out.appendLine("    public const val HDLC_CONTROL: Int = ${int(maestro["hdlc_control"])}")
        out.appendLine("    /** The RPC channels to try, each as its HDLC address: source << 6 | target << 10. */")
        @Suppress("UNCHECKED_CAST")
        val channels = maestro["channels"] as List<Map<String, Any?>>
        out.appendLine("    public val CHANNELS: Map<Int, Int> = linkedMapOf(" + channels.joinToString(", ") {
            val address = (int(peers[it["source"]]) and 0xF shl 6) or (int(peers[it["target"]]) and 0xF shl 10)
            "${int(it["id"])} to $address"
        } + ")")
        out.appendLine("    public const val PROBE_CALL_ID: Int = ${(maestro["probe_call_id"] as Number).toLong().toInt()}")
        out.appendLine("    public const val CALL_ID: Int = ${int(maestro["call_id"])}")
        out.appendLine("    public const val PACKET_REQUEST: Int = ${int(types["request"])}")
        out.appendLine("    public const val PACKET_RESPONSE: Int = ${int(types["response"])}")
        out.appendLine("    public const val PACKET_SERVER_ERROR: Int = ${int(types["server_error"])}")
        out.appendLine("    public const val PACKET_SERVER_STREAM: Int = ${int(types["server_stream"])}")
        out.appendLine("    public const val SERVICE: String = ${str(maestro["service"])}")
        val fit = obj(maestro["fit_test"])
        out.appendLine("    /** The ear tip seal test's service, its methods and the thresholds of its verdict (data/pixel/commands.json, maestro.fit_test). */")
        out.appendLine("    public const val FIT_SERVICE: String = ${str(fit["service"])}")
        for ((k, v) in obj(fit["methods"])) out.appendLine("    public const val FIT_METHOD_${k.uppercase()}: String = ${str(v)}")
        for (k in listOf("good_min", "max", "invalid", "noise_limit", "noise_limit_high", "left_peer", "right_peer")) out.appendLine("    public const val FIT_${k.uppercase()}: Int = ${int(fit[k])}")
        out.appendLine("    public val FIT_NOISE_LIMIT_HIGH_TYPES: Set<Int> = setOf(${(fit["noise_limit_high_types"] as List<*>).joinToString(", ") { int(it).toString() }})")
        for ((k, v) in methods) out.appendLine("    public const val METHOD_${k.uppercase()}: String = ${str(v)}")
        out.appendLine("    public const val TLV_GROUP: Int = ${int(tlv["group"])}")
        out.appendLine("    public const val TLV_MAX_LENGTH: Int = ${int(tlv["max_length"])}")
        out.appendLine("    /** Firmware update, crash reports, firmware-update debug and usage statistics: never sent. */")
        out.appendLine("    public val NEVER_SEND_GROUPS: Set<Int> = setOf(${(tlv["never_send_groups"] as List<*>).joinToString(", ") { int(it).toString() }})")
        for ((k, v) in codes) out.appendLine("    public const val CODE_${k.uppercase()}: Int = ${int(v)}")
        for ((k, v) in slots) out.appendLine("    public const val SLOT_${k.uppercase()}: Int = ${int(v)}")
        out.appendLine("}")
        out.appendLine()

        val eq = obj(c["eq"])
        val bass = obj(c["bass_level"])
        val balance = obj(c["balance"])
        out.appendLine("/** What the settings take (data/pixel/commands.json). */")
        out.appendLine("public object PixelValues {")
        out.appendLine("    public val ANC_STATES: Map<String, Int> = ${intMap(c["anc_states"])}")
        out.appendLine("    public val NOISE_CYCLE: Map<String, Int> = ${intMap(c["noise_cycle"])}")
        out.appendLine("    public val HEAD_GESTURES: Map<String, Int> = ${intMap(c["head_gestures"])}")
        out.appendLine("    public val EQ_MODE: Map<String, Int> = ${intMap(c["eq_mode"])}")
        out.appendLine("    public const val BASS_MIN: Int = ${int(bass["min"])}")
        out.appendLine("    public const val BASS_MAX: Int = ${int(bass["max"])}")
        out.appendLine("    public const val BASS_OFFSET: Int = ${int(bass["offset"])}")
        out.appendLine("    public const val BALANCE_MIN: Int = ${int(balance["min"])}")
        out.appendLine("    public const val BALANCE_MAX: Int = ${int(balance["max"])}")
        out.appendLine("    public val HOLD_SIDES: Map<String, Int> = ${intMap(c["hold_sides"])}")
        out.appendLine("    public val TOUCH_ACTIONS: Map<String, Int> = ${intMap(c["touch_actions"])}")
        out.appendLine("    public val HOLD_OPTIONS: List<String> = ${strings(c["hold_options"])}")
        out.appendLine("    public val ATTENTION_ALERTS: Map<String, Int> = ${intMap(c["attention_alerts"])}")
        out.appendLine("    public val EQ_BANDS: List<String> = ${strings(eq["bands"])}")
        out.appendLine("    public const val EQ_RANGE_DB: Int = ${int(eq["range_db"])}")
        out.appendLine("    public const val EQ_STEP_DB: Float = ${num(eq["step_db"])}")
        @Suppress("UNCHECKED_CAST")
        val presets = eq["presets"] as List<Map<String, Any?>>
        out.appendLine("    public val EQ_PRESETS: List<PixelEqPreset> = listOf(" + presets.joinToString(", ") { p ->
            "PixelEqPreset(${str(p["name"])}, listOf(${(p["gains"] as List<*>).joinToString(", ") { num(it) }}))"
        } + ")")
        out.appendLine("}")
        out.appendLine()

        out.appendLine("/** Each family's settings fields (data/pixel/commands.json, settings). */")
        out.appendLine("internal val PIXEL_SETTINGS: Map<PixelFamily, List<PixelField>> = mapOf(")
        @Suppress("UNCHECKED_CAST")
        for ((family, fields) in obj(c["settings"]) as Map<String, List<Map<String, Any?>>>) {
            out.appendLine("    PixelFamily.${family.uppercase()} to listOf(")
            for (f in fields) {
                val type = when (f["type"]) {
                    "bool" -> "BOOL"; "enum" -> "ENUM"; "int" -> "INT"; "sint32" -> "SINT32"; "message" -> "MESSAGE"
                    else -> error("unknown type ${f["type"]}")
                }
                out.appendLine(
                    "        PixelField(${int(f["field"])}, PixelFieldType.$type, ${str(f["name"])}, read = ${f["read"] == true}, " +
                        "neverSend = ${f["never_send"] == true}, key = ${f["key"]?.let(::str) ?: "null"}, shared = ${f["shared"]?.let(::str) ?: "null"}),",
                )
            }
            out.appendLine("    ),")
        }
        out.appendLine(")")
        out.appendLine()

        out.appendLine("/** Every device type in data/pixel/devices.json. */")
        out.appendLine("internal val PIXEL_MODELS: List<PixelModel> = listOf(")
        for (d in devices) {
            @Suppress("UNCHECKED_CAST")
            val features = (d["features"] as List<List<Any?>>).joinToString(", ", "listOf(", ")") { f ->
                "${int(f[0])} to ${f[1]?.let { "${(it as Number).toLong()}L" } ?: "null"}"
            }
            out.appendLine(
                "    PixelModel(${int(d["device_type"])}, ${str(d["name"])}, ${str(d["codename"])}, PixelFamily.${(d["family"] as String).uppercase()}, " +
                    "PixelTransport.${(d["transport"] as String).uppercase()}, adaptive = ${d["adaptive"]}, names = ${strings(d["names"])}, features = $features),",
            )
        }
        out.appendLine(")")

        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("PixelTables.kt").writeText(out.toString())
    }
}

val generatePixelTables = tasks.register<GeneratePixelTables>("generatePixelTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/pixel/commands.json")
    devicesJson = rootProject.layout.projectDirectory.file("../data/pixel/devices.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.pixel"
    outputDir = layout.buildDirectory.dir("generated/pixel")
}

/** Writes the brand words and the not-ours names from data/identify.json, for [Identify]. */
abstract class GenerateIdentifyTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val identifyJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val data = JsonSlurper().parse(identifyJson.get().asFile) as Map<String, Any?>
        fun str(v: Any?) = "\"" + (v as String).replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        @Suppress("UNCHECKED_CAST")
        val words = data.getValue("brand_words") as Map<String, List<String>>
        @Suppress("UNCHECKED_CAST")
        val notOurs = data.getValue("not_ours") as List<String>
        val out = StringBuilder()
        out.appendLine("// Generated from data/identify.json by the generateIdentifyTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        out.appendLine("/** The words that name each brand, and the names of devices that are not ours (data/identify.json). */")
        out.appendLine("internal object IdentifyTables {")
        out.appendLine("    val BRAND_WORDS: Map<String, List<String>> = mapOf(")
        for ((k, v) in words) out.appendLine("        ${str(k)} to listOf(${v.joinToString(", ") { str(it) }}),")
        out.appendLine("    )")
        out.appendLine("    val NOT_OURS: List<String> = listOf(${notOurs.joinToString(", ") { str(it) }})")
        // Brands whose word is also a person's name: it counts only when no other brand and no model name claims the device.
        val weak = (data["weak_brands"] as List<*>?)?.map { it as String } ?: emptyList()
        out.appendLine("    val WEAK_BRANDS: Set<String> = setOf(${weak.joinToString(", ") { str(it) }})")
        out.appendLine("}")
        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("IdentifyTables.kt").writeText(out.toString())
    }
}

val generateIdentifyTables = tasks.register<GenerateIdentifyTables>("generateIdentifyTables") {
    identifyJson = rootProject.layout.projectDirectory.file("../data/identify.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol"
    outputDir = layout.buildDirectory.dir("generated/identify")
}

/** Writes QCY's items, characteristics and models from data/qcy. */
abstract class GenerateQcyTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val devicesJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val commands = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val devices = (JsonSlurper().parse(devicesJson.get().asFile) as Map<String, Any?>).getValue("devices") as List<Map<String, Any?>>
        fun str(v: Any?) = "\"" + (v as String).replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""
        fun int(v: Any?) = (v as Number).toInt()
        fun hex(v: Any?) = "0x" + (v as String).uppercase()
        fun strings(v: Any?) = (v as List<*>?).orEmpty().joinToString(", ", "listOf(", ")") { str(it) }

        val out = StringBuilder()
        out.appendLine("// Generated from data/qcy by the generateQcyTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val chars = commands.getValue("characteristics") as Map<String, Any?>
        out.appendLine("/** QCY's Bluetooth LE service, its characteristics and the advert's company id (data/qcy/commands.json). */")
        out.appendLine("public object QcyWire {")
        out.appendLine("    public const val SERVICE: String = ${str(commands["service"])}")
        out.appendLine("    public const val COMPANY: Int = ${hex(commands["company_id"])}")
        for ((name, uuid) in chars) {
            out.appendLine("    public const val ${name.uppercase()}: String = ${str(uuid)}")
            // The 16-bit short form, which the GATT envelope carries.
            out.appendLine("    public const val ${name.uppercase()}_SHORT: Int = 0x${(uuid as String).substring(4, 8)}")
        }
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val items = commands.getValue("items") as List<Map<String, Any?>>
        out.appendLine("/** The items QCY's packets carry (data/qcy/commands.json), by their names in QCY's app. */")
        out.appendLine("public object QcyItem {")
        for (i in items) out.appendLine("    public const val ${i["name"]}: Int = ${hex(i["id"])}")
        out.appendLine("    /** Resets, pairing, test and firmware traffic, renaming, clock and alarm writes: never sent. */")
        out.appendLine("    public val NEVER_SEND: Set<Int> = setOf(${items.filter { it["never_send"] == true }.joinToString(", ") { hex(it["id"]) }})")
        out.appendLine("    public val NAMES: Map<Int, String> = mapOf(${items.joinToString(", ") { "${hex(it["id"])} to ${str(it["name"])}" }})")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val keys = commands.getValue("keys") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        fun map(name: String) = (keys.getValue(name) as Map<String, Any?>).entries.joinToString(", ", "mapOf(", ")") { "${hex(it.key)} to ${str(it.value)}" }
        out.appendLine("/** The key table's keys and actions (data/qcy/commands.json, keys). */")
        out.appendLine("public object QcyKeys {")
        out.appendLine("    public val KEYS: Map<Int, String> = ${map("keys")}")
        out.appendLine("    public val ACTIONS: Map<Int, String> = ${map("actions")}")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val jieli = commands.getValue("jieli") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val opcodes = jieli.getValue("opcodes") as List<Map<String, Any?>>
        out.appendLine("/** JieLi's RCSP as QCY's JieLi models speak it (data/qcy/commands.json, jieli). */")
        out.appendLine("public object JieliWire {")
        out.appendLine("    public const val SERVICE: String = ${str(jieli["service"])}")
        for (name in listOf("write", "notify")) {
            out.appendLine("    public const val ${name.uppercase()}_SHORT: Int = 0x${(jieli[name] as String).substring(4, 8)}")
        }
        for (o in opcodes) out.appendLine("    public const val ${o["name"]}: Int = ${hex(o["id"])}")
        out.appendLine("    /** Opcodes PairFree never sends. */")
        out.appendLine("    public val NEVER_SEND: Set<Int> = setOf(${opcodes.filter { it["never_send"] == true }.joinToString(", ") { hex(it["id"]) }})")
        @Suppress("UNCHECKED_CAST")
        for ((name, v) in jieli.getValue("adv") as Map<String, Any?>) out.appendLine("    public const val ADV_$name: Int = ${int(v)}")
        @Suppress("UNCHECKED_CAST")
        for ((name, v) in jieli.getValue("target_info") as Map<String, Any?>) out.appendLine("    public const val TARGET_$name: Int = ${int(v)}")
        @Suppress("UNCHECKED_CAST")
        for ((name, v) in jieli.getValue("sys") as Map<String, Any?>) out.appendLine("    public const val SYS_$name: Int = ${int(v)}")
        out.appendLine("}")
        out.appendLine()
        // The models in groups of 20, each in an object of its own: one initializer holding all of them passes the JVM's 64 KB method limit.
        val groups = devices.chunked(20)
        for ((n, group) in groups.withIndex()) {
        out.appendLine("private object QcyModelGroup$n {")
        out.appendLine("val MODELS: List<QcyModel> = listOf(")
        for (d in group) {
            val form = when (d["kind"]) {
                "earbuds" -> "EARBUDS"
                "headphones" -> "HEADPHONES"
                else -> error("unknown kind ${d["kind"]}")
            }
            val protocol = (d["protocol"] as String).uppercase()
            @Suppress("UNCHECKED_CAST")
            val anc = (d["anc"] as List<Map<String, Any?>>?).orEmpty().joinToString(", ", "listOf(", ")") { m ->
                @Suppress("UNCHECKED_CAST")
                val scenes = (m["scenes"] as List<Map<String, Any?>>?).orEmpty().joinToString(", ", "listOf(", ")") { s ->
                    "QcyScene(${str(s["scene"])}, ${hex(s["from"])}, ${hex(s["to"])})"
                }
                "QcyNoiseMode(${str(m["mode"])}, ${hex(m["from"])}, ${hex(m["to"])}, ${hex(m["default"])}, $scenes, strength = ${m["strength"] == true})"
            }
            @Suppress("UNCHECKED_CAST")
            val touch = (d["touch"] as Map<String, Any?>?)?.let { "QcyTouch(${strings(it["gestures"])}, ${strings(it["actions"])}${(it["extra_actions"] as Map<String, String>?)?.entries?.joinToString(", ", ", mapOf(", ")") { e -> "${e.key} to ${str(e.value)}" } ?: ""})" } ?: "null"
            @Suppress("UNCHECKED_CAST")
            val settings = (d["settings"] as List<Map<String, Any?>>?).orEmpty().joinToString(", ", "listOf(", ")") { "QcySetting(${hex(it["item"])}, ${str(it["setting"])}${(it["options"] as List<Map<String, Any?>>?)?.joinToString(", ", ", listOf(", ")") { o -> "${hex(o["key"])} to ${str(o["name"].toString().lowercase().removeSuffix(" mode"))}" } ?: ""})" }
            out.appendLine("    QcyModel(")
            out.appendLine("        ${int(d["vendor_id"])}, ${str(d["name"])}, ${strings(d["names"])}, ${str(d["family"])}, QcyProtocol.$protocol,")
            out.appendLine("        io.github.omegadestroyer.pairfree.protocol.Form.$form, anc = $anc,")
            @Suppress("UNCHECKED_CAST")
            val eq = (d["eq"] as Map<String, Any?>?)?.let { e ->
                @Suppress("UNCHECKED_CAST")
                // As one string per model ("name=g,g,g;name=..."): a list of doubles per preset passes the JVM's 64 KB method limit over 194 models.
                val curves = str((e["preset_gains"] as List<Map<String, Any?>>?).orEmpty().joinToString(";") { p ->
                    "${p["name"]}=${(p["gains"] as List<*>).joinToString(",") { (it as Number).toDouble().toString() }}"
                })
                // The parametric presets the same way: "name|id|master|hz/gain/q/type hz/..." joined by ";", the id and master empty where the panel has none.
                val params = str((e["preset_params"] as List<Map<String, Any?>>?).orEmpty().joinToString(";") { p ->
                    "${p["name"]}|${p["id"] ?: ""}|${p["master"] ?: ""}|${p["bands"]}"
                })
                // The personalised listening test as "bands|db|volume|base" (QcyPersonal.parse), empty where the panel has none.
                val personal = str((e["personal"] as Map<String, Any?>?)?.let { p -> "${p["bands"]}|${p["db"]}|${p["volume"]}|${p["base"]}" } ?: "")
                val q = str((e["q"] as List<*>?).orEmpty().joinToString(",") { (it as Number).toDouble().toString() })
                "QcyEqSpec(${int(e["bands"])}, ${int(e["max_db"])}, ${(e["freqs"] as List<*>).joinToString(", ", "listOf(", ")") { int(it).toString() }}, ${strings(e["presets"])}, $curves, $params, $personal, $q)"
            } ?: "null"
            out.appendLine("        touch = $touch, balance = ${d["balance"] == true}, settings = $settings, sleepTimer = ${d["sleep_timer"] == true}, fitTest = ${d["fit_test"] == true}, jieliNoise = ${d["jieli_noise"] == true},")
            out.appendLine("        eq = $eq,")
            // The switches whose off byte the panel gives as 00, and LDAC and two devices excluding each other (tools/import_qcy_panels.py --switches).
            val zeroOff = (d["zero_off"] as List<*>?).orEmpty().joinToString(", ", "setOf(", ")") { hex(it) }
            out.appendLine("        zeroOff = $zeroOff, ldacExcludesMultipoint = ${d["ldac_excludes_multipoint"] == true},")
            out.appendLine("        findTone = ${d["find_tone"] == true}, headControl = ${d["head_control"] == true}, phoneList = ${d["phone_list"] == true},")
            out.appendLine("        aiAnc = ${d["ai_anc"] == true}, spatialAudio = ${d["spatial_audio"] == true}, gameConfig = ${d["game_config"] == true}, disconnectPower = ${d["disconnect_power"] == true},")
            out.appendLine("    ),")
        }
        out.appendLine(")")
        out.appendLine("}")
        out.appendLine()
        }
        out.appendLine("/** Every model in data/qcy/devices.json. */")
        out.appendLine("internal val QCY_MODELS: List<QcyModel> = " + groups.indices.joinToString(" + ") { "QcyModelGroup$it.MODELS" })

        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("QcyTables.kt").writeText(out.toString())
    }
}

val generateQcyTables = tasks.register<GenerateQcyTables>("generateQcyTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/qcy/commands.json")
    devicesJson = rootProject.layout.projectDirectory.file("../data/qcy/devices.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.qcy"
    outputDir = layout.buildDirectory.dir("generated/qcy")
}

/** Writes 1MORE's commands, frame constants and models from data/1more. */
abstract class GenerateOneMoreTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val devicesJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val commands = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val devices = (JsonSlurper().parse(devicesJson.get().asFile) as Map<String, Any?>).getValue("devices") as List<Map<String, Any?>>
        fun str(v: Any?) = "\"" + (v as String).replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\$") + "\""
        fun strings(v: Any?) = (v as List<*>).joinToString(", ", "listOf(", ")") { str(it) }

        val out = StringBuilder()
        out.appendLine("// Generated from data/1more by the generateOneMoreTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val frame = commands.getValue("frame") as Map<String, Any?>
        out.appendLine("/** The frame's constants (data/1more/commands.json, frame). */")
        out.appendLine("public object OneMoreWire {")
        out.appendLine("    /** The serial service 1MORE's app opens: the standard serial port. */")
        out.appendLine("    public const val SERVICE_UUID: String = ${str(frame["service_uuid"])}")
        out.appendLine("    /** The first two bytes of a frame from the phone ... */")
        out.appendLine("    public const val SENT: Int = 0x${frame["sent"]}")
        out.appendLine("    /** ... and of one from the earbuds. */")
        out.appendLine("    public const val REPLY: Int = 0x${frame["reply"]}")
        out.appendLine("    public const val HEADER: Int = ${(frame["header"] as Number).toInt()}")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val list = commands.getValue("commands") as List<Map<String, Any?>>
        out.appendLine("/** 1MORE's commands (data/1more/commands.json), by the names 1MORE's app gives them. */")
        out.appendLine("public object OneMoreCommand {")
        val seen = mutableSetOf<String>()
        for (c in list) {
            val name = c.getValue("name") as String
            check(seen.add(name)) { "two commands named $name" }
            out.appendLine("    public const val $name: Int = 0x${c["code"]}")
        }
        out.appendLine("    /** The handshake, the AI licence read, and deleting or uploading music: never sent. */")
        out.appendLine("    public val NEVER_SEND: Set<Int> = setOf(${list.filter { it["never_send"] == true }.joinToString(", ") { "0x${it["code"]}" }})")
        out.appendLine("    public val NAMES: Map<Int, String> = mapOf(${list.joinToString(", ") { "0x${it["code"]} to ${str(it["name"])}" }})")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val presets = (commands.getValue("values") as Map<String, Any?>).getValue("preset_sound") as Map<String, Any?>
        out.appendLine("/** The preset sounds by the byte 1MORE's app sends for each (data/1more/commands.json, values.preset_sound). */")
        out.appendLine("public val ONEMORE_PRESET_SOUNDS: Map<Int, String> = mapOf(${presets.entries.joinToString(", ") { "${it.key} to ${str(it.value)}" }})")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val classic = (commands.getValue("values") as Map<String, Any?>).getValue("preset_sound_classic") as Map<String, Any?>
        out.appendLine("/** The older preset sounds, sent as their index (data/1more/commands.json, values.preset_sound_classic). */")
        out.appendLine("public val ONEMORE_PRESET_SOUNDS_CLASSIC: Map<Int, String> = mapOf(${classic.entries.joinToString(", ") { "${it.key} to ${str(it.value)}" }})")
        out.appendLine()
        out.appendLine("/** Every model in data/1more/devices.json. */")
        out.appendLine("internal val ONEMORE_MODELS: List<OneMoreModel> = listOf(")
        for (d in devices) {
            val form = when (d["kind"]) {
                "earbuds" -> "EARBUDS"
                "headphones" -> "HEADPHONES"
                else -> error("unknown kind ${d["kind"]}")
            }
            out.appendLine("    OneMoreModel(")
            out.appendLine("        ${str(d["name"])}, ${str(d["model"])}, io.github.omegadestroyer.pairfree.protocol.Form.$form, case = ${d["case"]}, tuya = ${d["tuya"]},")
            out.appendLine("        listenModes = ${strings(d["listen_modes"])}, connection = ${strings(d["connection"])},")
            out.appendLine("        autoplay = ${d["autoplay"]}, spatialAudio = ${d["spatial_audio"]}, sleepDetection = ${d["sleep_detection"]}, dualDevice = ${d["dual_device"]}, hotWord = ${d["hot_word"]},")
            out.appendLine("        touch = ${d["touch"]?.let(::str) ?: "null"}, touchAssistant = ${d["touch_assistant"]}, eq = ${strings(d["eq"])},")
            out.appendLine("        earReturn = ${d["ear_return"]}, volumeLimit = ${d["volume_limit"]}, lights = ${d["lights"] == true}, sleepMode = ${d["sleep_mode"] == true}, voiceEnhancement = ${d["voice_enhancement"] == true},")
            out.appendLine("        eqClassic = ${d["eq_classic"] == true}, aliases = ${strings(d["aliases"] ?: emptyList<String>())}, touchLock = ${d["touch_lock"] == true}, longTouch = ${strings(d["long_touch"] ?: emptyList<String>())},")
            @Suppress("UNCHECKED_CAST")
            val bands = (d["eq_bands"] as Map<String, Any?>?)?.let { b ->
                fun ints(v: Any?) = (v as List<*>).joinToString(", ", "listOf(", ")") { (it as Number).toInt().toString() }
                "OneMoreEqBands(${ints(b["hz"])}, ${ints(b["q"])}, ${(b["zero"] as Number).toInt()}, " +
                    "${b["offsets"]?.let(::ints) ?: "emptyList()"}, wholeDb = ${b["whole_db"] == true})"
            } ?: "null"
            out.appendLine("        eqPresets = ${strings(d["eq_presets"])}, eqBands = $bands,")
            out.appendLine("    ),")
        }
        out.appendLine(")")

        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("OneMoreTables.kt").writeText(out.toString())
    }
}

val generateOneMoreTables = tasks.register<GenerateOneMoreTables>("generateOneMoreTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/1more/commands.json")
    devicesJson = rootProject.layout.projectDirectory.file("../data/1more/devices.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.onemore"
    outputDir = layout.buildDirectory.dir("generated/onemore")
}

/** Writes EarFun's two command sets, its value tables, preset EQ curves and models from data/earfun. */
abstract class GenerateEarfunTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val devicesJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val presetsJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val commands = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val devices = (JsonSlurper().parse(devicesJson.get().asFile) as Map<String, Any?>).getValue("devices") as List<Map<String, Any?>>
        @Suppress("UNCHECKED_CAST")
        val presets = JsonSlurper().parse(presetsJson.get().asFile) as Map<String, Any?>
        fun str(v: Any?) = "\"" + (v as String).replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\$") + "\""
        fun strings(v: Any?) = (v as List<*>?).orEmpty().joinToString(", ", "listOf(", ")") { str(it) }
        fun dbl(v: Any?) = (v as Number).toDouble().toString()
        fun doubles(v: Any?) = (v as List<*>).joinToString(", ", "listOf(", ")") { dbl(it) }
        fun ints(v: Any?) = (v as List<*>).joinToString(", ", "listOf(", ")") { (it as Number).toInt().toString() }
        fun intMap(v: Any?) = (v as Map<*, *>).entries.filter { !(it.key as String).startsWith("_") }
            .joinToString(", ", "mapOf(", ")") { "${str(it.key)} to ${(it.value as Number).toInt()}" }
        fun tables(v: Any?) = (v as Map<*, *>).entries.filter { !(it.key as String).startsWith("_") }
            .joinToString(", ", "mapOf(", ")") { "${str(it.key)} to ${intMap(it.value)}" }

        val out = StringBuilder()
        out.appendLine("// Generated from data/earfun by the generateEarfunTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val qcc = commands.getValue("qualcomm") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val qccList = qcc.getValue("commands") as List<Map<String, Any?>>
        out.appendLine("/** The Qualcomm models' commands (data/earfun/commands.json, qualcomm): GAIA vendor 000A, command 03 and this number. */")
        out.appendLine("public object EarfunQcc {")
        out.appendLine("    public const val SERVICE_UUID: String = ${str(qcc["service_uuid"])}")
        out.appendLine("    public const val VENDOR: Int = 0x${qcc["vendor"]}")
        out.appendLine("    public const val COMMAND_PREFIX: Int = 0x${qcc["command_prefix"]}")
        out.appendLine("    public val REPLY_PREFIXES: Set<Int> = setOf(${(qcc["reply_prefixes"] as List<*>).joinToString(", ") { "0x$it" }})")
        out.appendLine("    public const val EQ_VENDOR: Int = 0x${qcc["eq_vendor"]}")
        out.appendLine("    public const val EQ_COMMAND: Int = 0x${qcc["eq_command"]}")
        val seen = mutableSetOf<String>()
        for (c in qccList) {
            val name = c.getValue("name") as String
            check(seen.add(name)) { "two qualcomm commands named $name" }
            out.appendLine("    public const val $name: Int = ${(c["code"] as Number).toInt()}")
        }
        out.appendLine("    /** Factory reset, renaming, firmware update and device management: never sent. */")
        out.appendLine("    public val NEVER_SEND: Set<Int> = setOf(${qccList.filter { it["never_send"] == true }.joinToString(", ") { (it["code"] as Number).toInt().toString() }})")
        out.appendLine("    /** Restarting and powering off: sent only from an action the user confirms on screen. */")
        out.appendLine("    public val CONFIRM: Set<Int> = setOf(${qccList.filter { it["confirm"] == true }.joinToString(", ") { (it["code"] as Number).toInt().toString() }})")
        out.appendLine("    /** Reads that return phones' names and addresses or a serial number: never sent. */")
        out.appendLine("    public val PRIVATE: Set<Int> = setOf(${qccList.filter { it["private"] == true }.joinToString(", ") { (it["code"] as Number).toInt().toString() }})")
        out.appendLine("    public val NAMES: Map<Int, String> = mapOf(${qccList.joinToString(", ") { "${(it["code"] as Number).toInt()} to ${str(it["name"])}" }})")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val ef = commands.getValue("earfun") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val efList = ef.getValue("commands") as List<Map<String, Any?>>
        out.appendLine("/** EarFun's own commands (data/earfun/commands.json, earfun), two bytes each. */")
        out.appendLine("public object EarfunCommand {")
        out.appendLine("    public const val SERVICE_UUID: String = ${str(ef["service_uuid"])}")
        out.appendLine("    public const val START: Int = 0x${ef["start"]}")
        out.appendLine("    public const val END: Int = 0x${ef["end"]}")
        seen.clear()
        for (c in efList) {
            val name = c.getValue("name") as String
            check(seen.add(name)) { "two earfun commands named $name" }
            out.appendLine("    public const val $name: Int = 0x${c["code"]}")
        }
        out.appendLine("    /** Factory reset, renaming and device management: never sent. */")
        out.appendLine("    public val NEVER_SEND: Set<Int> = setOf(${efList.filter { it["never_send"] == true }.joinToString(", ") { "0x${it["code"]}" }})")
        out.appendLine("    /** Powering off: sent only from an action the user confirms on screen. */")
        out.appendLine("    public val CONFIRM: Set<Int> = setOf(${efList.filter { it["confirm"] == true }.joinToString(", ") { "0x${it["code"]}" }})")
        out.appendLine("    /** Reads that return phones' names and addresses: never sent. */")
        out.appendLine("    public val PRIVATE: Set<Int> = setOf(${efList.filter { it["private"] == true }.joinToString(", ") { "0x${it["code"]}" }})")
        out.appendLine("    public val NAMES: Map<Int, String> = mapOf(${efList.joinToString(", ") { "0x${it["code"]} to ${str(it["name"])}" }})")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val values = commands.getValue("values") as Map<String, Any?>
        out.appendLine("/** What EarFun's app writes and reads for each setting (data/earfun/commands.json, values), by table name. */")
        out.appendLine("public object EarfunValues {")
        out.appendLine("    public val AUTO_OFF: Map<String, Map<String, Int>> = ${tables(values["auto_off"])}")
        out.appendLine("    public val VOICE_VOLUME: Map<String, Map<String, Int>> = ${tables(values["voice_volume"])}")
        out.appendLine("    public val VOICE_PROTECT: Map<String, Int> = ${intMap(values["voice_protect"])}")
        out.appendLine("    public val NOISE_CANCEL_MODE: Map<String, Map<String, Int>> = ${tables(values["noise_cancel_mode"])}")
        out.appendLine("    public val AMBIENT_MODE: Map<String, Map<String, Int>> = ${tables(values["ambient_mode"])}")
        out.appendLine("    public val KEY_ACTIONS: Map<String, Map<String, Int>> = ${tables(values["key_actions"])}")
        out.appendLine("    public val KEY_GESTURES: Map<String, Map<String, Int>> = ${tables(values["key_gestures"])}")
        out.appendLine("    public val KEY_BUTTONS: Map<String, Map<String, Int>> = ${tables(values["key_buttons"])}")
        out.appendLine("    public val QUALITY_BITS: Map<String, Map<String, Int>> = ${tables(values["quality_bits"])}")
        out.appendLine("    public val VOICE_LANGUAGE: Map<String, Map<String, Int>> = ${tables(values["voice_language"])}")
        out.appendLine("    /** A slider position (-10 to 10) as a gain on the 10-band models (data/earfun/eq_presets.json, gain_db). */")
        out.appendLine("    public val GAIN_DB: List<Double> = ${doubles(presets["gain_db"])}")
        out.appendLine("    /** EarFun's preset curves as slider positions, by list (10 or 6 bands). */")
        val lists = presets.entries.filter { it.value is List<*> && it.key != "gain_db" }
        out.appendLine("    public val PRESETS: Map<String, List<Pair<String, List<Int>>>> = mapOf(")
        for ((key, list) in lists) {
            out.appendLine("        ${str(key)} to listOf(")
            @Suppress("UNCHECKED_CAST")
            for (p in list as List<Map<String, Any?>>) out.appendLine("            ${str(p["name"])} to ${ints(p["positions"])},")
            out.appendLine("        ),")
        }
        out.appendLine("    )")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** Every model in data/earfun/devices.json. */")
        out.appendLine("internal val EARFUN_MODELS: List<EarfunModel> = listOf(")
        for (d in devices) {
            val form = when (d["kind"]) {
                "earbuds" -> "EARBUDS"
                "headphones" -> "HEADPHONES"
                else -> error("unknown kind ${d["kind"]}")
            }
            fun sub(v: Any?) = (v as Map<*, *>?)?.let { "EarfunSubMode(${str(it["table"])}, ${strings(it["options"])})" } ?: "null"
            val noise = (d["noise"] as Map<*, *>?)?.let { n -> "EarfunNoise(${intMap(n["values"])}, ${sub(n["cancelling"])}, ${sub(n["ambient"])})" } ?: "null"
            val touch = (d["touch"] as Map<*, *>?)?.let { t ->
                val gestures = (t["gestures"] as Map<*, *>).entries.joinToString(", ", "mapOf(", ")") { "${str(it.key)} to ${strings(it.value)}" }
                "EarfunTouch(${str(t["map"])}, $gestures, ${t["disable"]?.let(::str) ?: "null"}, callMap = ${t["call_map"]?.let(::str) ?: "null"})"
            } ?: "null"
            val eq = (d["eq"] as Map<*, *>?)?.let { e ->
                val m = e["master"] as Map<*, *>
                val master = "EarfunMaster(db = ${m["db"]?.let(::dbl) ?: "null"}, base = ${m["base"]?.let(::dbl) ?: "null"}, whole = ${m["whole"] == true}, " +
                    "byPeak = ${m["by_peak"]?.let(::doubles) ?: "null"})"
                val fixed = (e["fixed_after"] as List<*>?).orEmpty().joinToString(", ", "listOf(", ")") { b ->
                    val f = b as Map<*, *>
                    "EarfunFixedBand(${dbl(f["hz"])}, ${dbl(f["q"])}, ${dbl(f["db"])})"
                }
                "EarfunEqSpec(${doubles(e["hz"])}, ${doubles(e["q"])}, ${str(e["frame"])}, positionGain = ${e["gain"] == "position"}, master = $master, " +
                    "presets = ${str(e["presets"])}, fixedAfter = $fixed)"
            } ?: "null"
            val buttons = (d["buttons"] as Map<*, *>?)?.let { b ->
                val gestures = (b["gestures"] as Map<*, *>).entries.joinToString(", ", "mapOf(", ")") { "${str(it.key)} to ${strings(it.value)}" }
                "EarfunButtons(${str(b["layout"])}, ${str(b["map"])}, $gestures)"
            } ?: "null"
            out.appendLine("    EarfunModel(")
            out.appendLine("        ${strings(d["codes"])}, ${str(d["name"])}, ${strings(d["names"])}, ${str(d["protocol"])}, ${str(d["chip"])},")
            out.appendLine("        io.github.omegadestroyer.pairfree.protocol.Form.$form, case = ${d["case"]}, covered = ${d["covered"]},")
            out.appendLine("        noise = $noise,")
            out.appendLine("        game = ${d["game"]}, multipoint = ${d["multipoint"]}, mic = ${d["mic"]}, promptVolume = ${d["prompt_volume"]}, find = ${d["find"]},")
            out.appendLine("        hearingProtection = ${d["hearing_protection"]}, spatial = ${d["spatial"]}, inEar = ${d["in_ear"]}, caseChargeBit = ${d["case_charge_bit"]},")
            // in_ear_kind: bits (pausing and answering calls off, the Air Pro 4+ and 5) or detection (one switch, the Air Pro 4); absent means bits.
            val inEarKind = when (val kind = d["in_ear_kind"]) {
                null -> "EarfunModel.IN_EAR_BITS"
                "detection" -> "EarfunModel.IN_EAR_DETECTION"
                "bits" -> "EarfunModel.IN_EAR_BITS"
                else -> error("unknown in_ear_kind $kind on ${d["name"]}")
            }
            out.appendLine("        inEarKind = $inEarKind,")
            out.appendLine("        autoOff = ${strings(d["auto_off"])}, autoOffTable = ${d["auto_off_table"]?.let(::str) ?: "null"},")
            out.appendLine("        touch = $touch,")
            out.appendLine("        eq = $eq,")
            out.appendLine("        versionText = ${d["version"] == "text"}, gaiaInit = ${d["gaia_init"]},")
            out.appendLine("        quality = ${strings(d["quality"])}, ldacAptxConflict = ${d["ldac_aptx_conflict"]}, ldacMultipointConflict = ${d["ldac_multipoint_conflict"]},")
            out.appendLine("        ldacGameConflict = ${d["ldac_game_conflict"]}, multipointRestart = ${d["multipoint_restart"]}, restart = ${d["restart"]}, powerOff = ${d["power_off"]},")
            out.appendLine("        voiceLanguages = ${strings(d["voice_languages"])}, promptVolumes = ${strings(d["prompt_volumes"])}, buttons = $buttons, extras = ${strings(d["extras"])},")
            val pids = (d["pids"] as List<*>?).orEmpty().joinToString(", ", "listOf(", ")") { ints(it) }
            out.appendLine("        pids = $pids,")
            out.appendLine("    ),")
        }
        out.appendLine(")")

        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("EarfunTables.kt").writeText(out.toString())
    }
}

val generateEarfunTables = tasks.register<GenerateEarfunTables>("generateEarfunTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/earfun/commands.json")
    devicesJson = rootProject.layout.projectDirectory.file("../data/earfun/devices.json")
    presetsJson = rootProject.layout.projectDirectory.file("../data/earfun/eq_presets.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.earfun"
    outputDir = layout.buildDirectory.dir("generated/earfun")
}

/** Writes the hearing tests' tone tables (data/<brand>/hearing_test.json). */
abstract class GenerateHearingTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val soundpeatsJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val sp = JsonSlurper().parse(soundpeatsJson.get().asFile) as Map<String, Any?>
        fun f(v: Any?) = (v as Number).toFloat().toString() + "f"
        val out = StringBuilder()
        out.appendLine("// Generated from data/<brand>/hearing_test.json by the generateHearingTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val tones = (sp.getValue("tones") as List<List<Number>>).joinToString(", ") { "HearingTone(${f(it[0])}, ${f(it[1])}, ${f(it[2])})" }
        out.appendLine("/** SOUNDPEATS' hearing test (data/soundpeats/hearing_test.json). */")
        out.appendLine("internal val SOUNDPEATS_HEARING: HearingTable = HearingTable(listOf($tones), start = ${(sp.getValue("start") as Number).toInt()}, " +
            "q = ${f(sp["q"])}, seconds = ${(sp.getValue("seconds") as Number).toInt()})")
        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("HearingTables.kt").writeText(out.toString())
    }
}

val generateHearingTables = tasks.register<GenerateHearingTables>("generateHearingTables") {
    soundpeatsJson = dataDir.file("hearing_test.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.hearing"
    outputDir = layout.buildDirectory.dir("generated/hearing")
}

/** Cambridge's legacy GAIA commands, field offsets and two models, read from its own app. */
abstract class GenerateCambridgeTables : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val devicesJson: RegularFileProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val c = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val d = JsonSlurper().parse(devicesJson.get().asFile) as Map<String, Any?>
        fun quoted(v: Any?) = groovy.json.JsonOutput.toJson(v)
        fun connectConfig(m: Map<String, Any?>): String {
            @Suppress("UNCHECKED_CAST")
            val cfg = m["config"] as Map<String, Any?>? ?: return "null"
            @Suppress("UNCHECKED_CAST")
            val eq = m.getValue("eq") as Map<String, Any?>
            @Suppress("UNCHECKED_CAST")
            val presets = (eq.getValue("presets") as List<Map<String, Any?>>).joinToString(", ") { p -> "${quoted(p.getValue("name"))} to listOf(${(p.getValue("gains") as List<*>).joinToString(", ")})" }
            return "ConnectConfig(headphones = ${cfg["headphones"]}, touch = ${cfg["touch"]}, mono = ${cfg["mono"]}, sleep = ${cfg["sleep"]}, loudness = ${cfg["loudness"]}, " +
                "sideTone = ${cfg["side_tone"]}, connected = ${cfg["connected"]}, codec = ${cfg["codec"]}, spatial = ${cfg["spatial"]}, adaptive = ${cfg["adaptive"]}, " +
                "eqMinDb = ${eq["min_db"]}, eqMaxDb = ${eq["max_db"]}, eqCustom = ${eq["custom"]}, eqPresets = listOf($presets))"
        }
        val out = StringBuilder("// Generated from data/cambridge; do not edit.\npackage io.github.omegadestroyer.pairfree.protocol.cambridge\n\n")
        for ((section, type) in mapOf("wire" to "CambridgeWire", "commands" to "CambridgeCommand", "values" to "CambridgeValue", "offsets" to "CambridgeOffset")) {
            out.appendLine("public object $type {")
            @Suppress("UNCHECKED_CAST")
            for ((key, value) in c.getValue(section) as Map<String, Any>) {
                check(key.matches(Regex("[A-Z_]+")))
                out.appendLine("    public const val $key: ${if (value is String) "String" else "Int"} = ${quoted(value)}")
            }
            out.appendLine("}")
        }
        @Suppress("UNCHECKED_CAST")
        val connect = c.getValue("connect") as Map<String, Any?>
        for ((key, value) in connect) {
            if (value !is Map<*, *>) continue
            val name = "CambridgeConnect" + key.split('_').joinToString("") { it.replaceFirstChar(Char::uppercase) }
            out.appendLine("public object $name {")
            for ((k, v) in value) {
                check(k.toString().matches(Regex("[A-Z_0-9]+")))
                out.appendLine("    public const val $k: Int = $v")
            }
            out.appendLine("}")
        }
        out.appendLine("public val CAMBRIDGE_CONNECT_AUTO_OFF: List<Int> = listOf(${(connect.getValue("auto_power_down_seconds") as List<*>).joinToString(", ")})")
        out.appendLine("public object CambridgeValues {")
        for (key in listOf("languages", "codecs", "controls")) {
            val values = (c.getValue(key) as List<*>).joinToString(", ") { quoted(it) }
            out.appendLine("    public val ${key.uppercase()}: List<String> = listOf($values)")
        }
        @Suppress("UNCHECKED_CAST")
        val presets = c.getValue("presets") as List<Map<String, Any?>>
        out.appendLine("    public val PRESETS: List<Pair<String, List<Int>>> = listOf(")
        for (p in presets) out.appendLine("        ${quoted(p.getValue("name"))} to listOf(${(p.getValue("gains") as List<*>).joinToString(", ")}),")
        out.appendLine("    )\n}")
        out.appendLine("internal val CAMBRIDGE_MODELS: List<CambridgeModel> = listOf(")
        @Suppress("UNCHECKED_CAST")
        for (m in d.getValue("devices") as List<Map<String, Any?>>) {
            val names = (m.getValue("names") as List<*>).joinToString(", ") { quoted(it) }
            out.appendLine("    CambridgeModel(${quoted(m.getValue("name"))}, listOf($names), ${m.getValue("ambient")}, ${m.getValue("control_count")}, ${m["connect"] == true}, ${connectConfig(m)}),")
        }
        out.appendLine(")")
        val target = outputDir.get().asFile.resolve("io/github/omegadestroyer/pairfree/protocol/cambridge/CambridgeTables.kt")
        target.parentFile.mkdirs()
        target.writeText(out.toString())
    }
}

val generateCambridgeTables = tasks.register<GenerateCambridgeTables>("generateCambridgeTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/cambridge/commands.json")
    devicesJson = rootProject.layout.projectDirectory.file("../data/cambridge/devices.json")
    outputDir = layout.buildDirectory.dir("generated/cambridge")
}

/** Generated wire constants for oneplus's protocol-core review draft. */
abstract class GenerateOneplusTables : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val sourceJson: RegularFileProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val sections = JsonSlurper().parse(sourceJson.get().asFile) as Map<String, Any?>
        val text = StringBuilder("// Generated from data/oneplus/commands.json; do not edit.\npackage io.github.omegadestroyer.pairfree.protocol.oneplus\n\n")
        for ((section, raw) in sections.filterKeys { !it.startsWith("_") }) {
            check(section.matches(Regex("[a-z]+")))
            text.appendLine("public object Oneplus${section.replaceFirstChar { it.uppercase() }} {")
            @Suppress("UNCHECKED_CAST")
            for ((key, value) in raw as Map<String, Any>) {
                check(key.matches(Regex("[A-Z_0-9]+")) && (value is String || value is Number))
                text.appendLine("    public const val $key: ${if (value is String) "String" else "Int"} = ${groovy.json.JsonOutput.toJson(value)}")
            }
            text.appendLine("}")
        }
        val target = outputDir.get().asFile.resolve("io/github/omegadestroyer/pairfree/protocol/oneplus/OneplusTables.kt")
        target.parentFile.mkdirs()
        target.writeText(text.toString())
    }
}
val generateOneplusTables = tasks.register<GenerateOneplusTables>("generateOneplusTables") {
    sourceJson = rootProject.layout.projectDirectory.file("../data/oneplus/commands.json")
    outputDir = layout.buildDirectory.dir("generated/oneplus")
}

/** The OnePlus, OPPO, realme and DIZO model table from data/oneplus/devices.json (tools/import_heymelody_catalog.py) and data/oneplus/realme.json (tools/import_realme_link.py). */
abstract class GenerateOneplusModels : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val devicesJson: RegularFileProperty
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val realmeJson: RegularFileProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        fun str(v: Any?) = "\"" + (v as String).replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""
        @Suppress("UNCHECKED_CAST")
        val devices = ((JsonSlurper().parse(devicesJson.get().asFile) as Map<String, Any?>).getValue("devices") as List<Map<String, Any?>>) +
            ((JsonSlurper().parse(realmeJson.get().asFile) as Map<String, Any?>).getValue("devices") as List<Map<String, Any?>>)
        fun noise(list: Any?): String {
            @Suppress("UNCHECKED_CAST")
            val items = (list as? List<Map<String, Any?>>).orEmpty()
            return items.joinToString(", ", "listOf(", ")") { "OneplusNoise(${it["index"]}, ${str(it["type"])}, ${noise(it["children"])})" }
        }
        fun touch(list: Any?): String {
            @Suppress("UNCHECKED_CAST")
            val items = (list as? List<Map<String, Any?>>).orEmpty().filter { (it["button"] == 1 || it["button"] == 6 || it["side"] != null) && it["functions"] != null }
            return items.joinToString(", ", "listOf(", ")") { t ->
                @Suppress("UNCHECKED_CAST")
                val fns = (t["functions"] as List<Map<String, Any?>>).filter { it["wire"] != null }.joinToString(", ", "listOf(", ")") { "OneplusFunction(${str(it["key"])}, ${it["wire"]})" }
                "OneplusTouch(${str(t["gesture"])}, ${t["action_byte"]}, $fns, ${t["button"]}, ${if (t["side"] != null) t["device_type"] else 0}, ${if (t["side"] != null) str(t["side"]) else "\"\""})"
            }
        }
        val out = StringBuilder("// Generated from data/oneplus/devices.json; do not edit.\npackage io.github.omegadestroyer.pairfree.protocol.oneplus\n\n")
        // One function for each dozen models: a single list of all of them is too large for a JVM method.
        val parts = (devices.size + 11) / 12
        out.appendLine("internal val ONEPLUS_MODELS: List<OneplusModel> = " + (0 until parts).joinToString(" + ") { "oneplusPart$it()" } + "\n")
        for ((position, d) in devices.withIndex()) {
            if (position % 12 == 0) out.appendLine("private fun oneplusPart${position / 12}(): List<OneplusModel> = listOf(")
            @Suppress("UNCHECKED_CAST")
            val eq = d["eq"] as? Map<String, Any?>
            @Suppress("UNCHECKED_CAST")
            val presets = (eq?.get("presets") as? List<Map<String, Any?>>).orEmpty().joinToString(", ", "listOf(", ")") { "OneplusPreset(${it["index"]}, ${str(it["name"])})" }
            @Suppress("UNCHECKED_CAST")
            val features = d["features"] as? Map<String, Any?>
            @Suppress("UNCHECKED_CAST")
            val names = (d["names"] as List<String>).joinToString(", ") { str(it) }
            out.appendLine(
                "    OneplusModel(${str(d["id"])}, ${str(d["name"])}, listOf($names), ${str(d["brand"])}, ${d["hidden"] == true}, " +
                    "${noise(d["noise"])}, $presets, ${eq?.get("custom") == true}, ${features?.get("gameMode") == 1}, ${touch(d["touch"])}, ${((eq?.get("frequencies") as? List<*>).orEmpty()).joinToString(", ", "listOf(", ")")}, ${eq?.get("slots") ?: 0}, ${if (d["transport"] != null) d["noise_cycle"] == true else (d["noise"] != null && ((features?.get("longPressType") as? Number)?.toInt() ?: 0) == 0)}, ${((features?.get("spatialTypes") as? List<*>).orEmpty()).joinToString(", ", "listOf(", ")")}, ${features?.get("heyFindDevice") == 1 || features?.get("findDevice") == 1}, ${((d["switches"] as? List<*>).orEmpty()).joinToString(", ", "listOf(", ")")}, ${(d["prompt_volume"] as? Map<*, *>)?.let { "listOf(${it["min"]}, ${it["max"]})" } ?: "emptyList()"}, ${d["tap_level"] == true}, ${d["fit_test"] == true}, ${features?.get("highAudio") == 1}, ${d["transport"] != null}, ${d["transport"] == "tl"}, ${d["noise_write_type"] ?: 1}, ${str(d["bass"] ?: "")}, ${d["volume_enhancer"] == true}, ${d["transport"] == "ld"}, ${d["dynamic_bass"] == true}, ${str(if (d["transport"] == "wm") (d["wm"] ?: "") else "")}, ${d["ear_scan"] == true}, ${str(d["hearing"] ?: "")}),",
            )
            if (position % 12 == 11 || position == devices.size - 1) out.appendLine(")\n")
        }
        val target = outputDir.get().asFile.resolve("io/github/omegadestroyer/pairfree/protocol/oneplus/OneplusModelTable.kt")
        target.parentFile.mkdirs()
        target.writeText(out.toString())
    }
}
val generateOneplusModels = tasks.register<GenerateOneplusModels>("generateOneplusModels") {
    devicesJson = rootProject.layout.projectDirectory.file("../data/oneplus/devices.json")
    realmeJson = rootProject.layout.projectDirectory.file("../data/oneplus/realme.json")
    outputDir = layout.buildDirectory.dir("generated/oneplus-models")
}

/** Writes Sennheiser's GAIA v3 commands and models from data/sennheiser. */
abstract class GenerateSennheiserTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val devicesJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val eqJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val touchJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val gaia2Json: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val nautilusJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val btd700Json: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val commands = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val touch = JsonSlurper().parse(touchJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val gaia2 = JsonSlurper().parse(gaia2Json.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val nautilus = JsonSlurper().parse(nautilusJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val devices = (JsonSlurper().parse(devicesJson.get().asFile) as Map<String, Any?>).getValue("models") as List<Map<String, Any?>>
        @Suppress("UNCHECKED_CAST")
        val eq = JsonSlurper().parse(eqJson.get().asFile) as Map<String, Any?>
        fun str(v: Any?) = "\"" + (v as String).replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""
        fun hex(v: Any?) = "0x" + (v as String).uppercase()
        fun dbl(v: Any?) = (v as Number).toDouble().toString()
        fun doubles(v: Any?) = (v as List<*>).joinToString(", ", "listOf(", ")") { dbl(it) }
        fun ints(v: Any?) = (v as List<*>).joinToString(", ", "listOf(", ")") { (it as Number).toInt().toString() }
        fun strings(v: Any?) = (v as List<*>).joinToString(", ", "listOf(", ")") { str(it) }

        val out = StringBuilder()
        out.appendLine("// Generated from data/sennheiser by the generateSennheiserTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val transport = commands.getValue("transport") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val register = commands.getValue("register_notification") as Map<String, Any?>
        out.appendLine("/** The transport and the notification registration (data/sennheiser/commands.json). */")
        out.appendLine("public object SennheiserWire {")
        out.appendLine("    /** The RFCOMM service of Sennheiser's GAIA 3 products. */")
        out.appendLine("    public const val CLASSIC_UUID: String = ${str(transport["classic_uuid"])}")
        out.appendLine("    /** Sennheiser's own vendor id, and Qualcomm's. */")
        out.appendLine("    public const val VENDOR: Int = 0x0495")
        out.appendLine("    public const val QUALCOMM_VENDOR: Int = 0x001D")
        out.appendLine("    public const val REGISTER_VENDOR: Int = ${hex(register["vendor"])}")
        out.appendLine("    public const val REGISTER_COMMAND: Int = ${hex(register["command"])}")
        @Suppress("UNCHECKED_CAST")
        val features = register.getValue("features") as Map<String, Any?>
        out.appendLine("    /** The Sennheiser feature ids a registration names. */")
        out.appendLine("    public val FEATURES: Map<String, Int> = mapOf(${features.entries.joinToString(", ") { "${str(it.key)} to ${(it.value as Number).toInt()}" }})")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val list = commands.getValue("commands") as List<Map<String, Any?>>
        out.appendLine("/** One property: its read and its write, as command words (data/sennheiser/commands.json). */")
        out.appendLine("public class SennheiserCommand(")
        out.appendLine("    public val id: String,")
        out.appendLine("    public val vendor: Int,")
        out.appendLine("    public val get: Int?,")
        out.appendLine("    public val replyParams: List<String>,")
        out.appendLine("    public val notification: Int?,")
        out.appendLine("    public val set: Int?,")
        out.appendLine("    public val setParams: List<String>,")
        out.appendLine("    public val values: Map<String, Int>,")
        out.appendLine("    /** True when the channel's opening reads it (a read with no payload); the others are read by the feature that needs them. */")
        out.appendLine("    public val open: Boolean,")
        out.appendLine(")")
        out.appendLine()
        out.appendLine("public object SennheiserCommands {")
        out.appendLine("    public val ALL: List<SennheiserCommand> = listOf(")
        @Suppress("UNCHECKED_CAST")
        fun send(m: Map<String, Any?>?) = m?.get("send") as Map<String, Any?>?
        @Suppress("UNCHECKED_CAST")
        fun reply(m: Map<String, Any?>?) = m?.get("reply") as Map<String, Any?>?
        @Suppress("UNCHECKED_CAST")
        fun types(m: Map<String, Any?>?) = ((m?.get("params") as List<List<String>>?) ?: emptyList()).map { it[0] }
        for (c in list) {
            @Suppress("UNCHECKED_CAST")
            val get = c["get"] as Map<String, Any?>?
            @Suppress("UNCHECKED_CAST")
            val set = c["set"] as Map<String, Any?>?
            val vendor = (send(get) ?: send(set))!!.getValue("vendor")
            @Suppress("UNCHECKED_CAST")
            val values = (c["values"] as Map<String, Any?>?)?.entries?.joinToString(", ") { "${str(it.key)} to ${(it.value as Number).toInt()}" } ?: ""
            val notification = reply(get)?.get("notification")
            out.appendLine("        SennheiserCommand(")
            out.appendLine("            ${str(c["id"])}, ${hex(vendor)}, ${send(get)?.let { hex(it["command"]) } ?: "null"}, ${strings(types(reply(get)))}, ${notification?.let { hex(it) } ?: "null"},")
            out.appendLine("            ${send(set)?.let { hex(it["command"]) } ?: "null"}, ${strings(types(send(set)))}, mapOf($values), ${c["open"] != false},")
            out.appendLine("        ),")
        }
        out.appendLine("    )")
        for (c in list) out.appendLine("    public const val ${(c["id"] as String).uppercase()}: String = ${str(c["id"])}")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val gen1 = eq.getValue("gen1") as Map<String, Map<String, Any?>>
        @Suppress("UNCHECKED_CAST")
        val three = eq.getValue("three_band") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val gen2 = eq.getValue("gen2") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val presets = eq.getValue("presets") as Map<String, List<Map<String, Any?>>>
        out.appendLine("/** The equalizers' numbers (data/sennheiser/eq.json): the five-band shelf filter sets, the three-band constants and the presets. */")
        out.appendLine("public object SennheiserEqTables {")
        out.appendLine("    public val GEN2_HZ: List<Int> = ${ints(gen2["hz"])}")
        out.appendLine("    public const val GEN2_RANGE_DB: Int = ${(gen2["range_db"] as Number).toInt()}")
        out.appendLine("    public val THREE_BAND_HZ: List<Int> = ${ints(three["hz"])}")
        out.appendLine("    public const val THREE_BAND_BASS_BOOST: Double = ${dbl(three["bass_boost"])}")
        out.appendLine("    public const val THREE_BAND_BASS_FREQUENCY: Int = ${(three["bass_boost_frequency"] as Number).toInt()}")
        out.appendLine("    public const val THREE_BAND_LOWER_MID_FREQUENCY: Int = ${(three["lower_mid_frequency"] as Number).toInt()}")
        out.appendLine("    public const val THREE_BAND_UPPER_MID_FREQUENCY: Int = ${(three["upper_mid_frequency"] as Number).toInt()}")
        out.appendLine("    public const val THREE_BAND_RANGE_DB: Int = ${(three["range_db"] as Number).toInt()}")
        out.appendLine("    public val GEN1: Map<String, SennheiserShelfEq> = mapOf(")
        for ((k, v) in gen1) {
            out.appendLine("        ${str(k)} to SennheiserShelfEq(${doubles(v["bass_boost"])}, ${doubles(v["loudness_weights"])}, ${doubles(v["max_headroom"])}, ${doubles(v["q"])}, ${ints(v["band_frequencies"])}, ${ints(v["hz"])}, ${(v["range_db"] as Number).toInt()}),")
        }
        out.appendLine("    )")
        out.appendLine("    public val PRESETS: Map<String, List<Pair<String, List<Double>>>> = mapOf(")
        for ((k, list) in presets) {
            out.appendLine("        ${str(k)} to listOf(${list.joinToString(", ") { "${str(it["name"])} to ${doubles(it["gains"])}" }}),")
        }
        out.appendLine("    )")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        fun intMap(v: Any?) = (v as Map<String, Any?>).entries.joinToString(", ", "mapOf(", ")") { "${str(it.key)} to ${(it.value as Number).toInt()}" }
        out.appendLine("/** The touch and button numbers and the choices of auto power-off and transparency (data/sennheiser/touch.json). */")
        out.appendLine("public object SennheiserTouchTables {")
        out.appendLine("    public val ACTIONS: Map<String, Int> = ${intMap(touch["actions"])}")
        out.appendLine("    public val GESTURES: Map<String, Int> = ${intMap(touch["gestures"])}")
        out.appendLine("    public val BUTTONS: Map<String, Int> = ${intMap(touch["buttons"])}")
        out.appendLine("    public val AUTO_OFF_SECONDS: List<Int> = ${ints(touch["auto_off_seconds"])}")
        out.appendLine("    public val TRANSPARENCY_LEVELS: List<Int> = ${ints(touch["transparency_levels"])}")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val g2transport = gaia2.getValue("transport") as Map<String, Any?>
        out.appendLine("/** The older GAIA v2 products (data/sennheiser/gaia2.json): their serial service and vendors. */")
        out.appendLine("public object Gaia2Wire {")
        out.appendLine("    public const val SPP_UUID: String = ${str(g2transport["spp_uuid"])}")
        out.appendLine("    public const val VENDOR: Int = ${hex(g2transport["vendor"])}")
        out.appendLine("    public const val QUALCOMM_VENDOR: Int = ${hex(g2transport["qualcomm_vendor"])}")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** One property of a GAIA v2 product: the vendor and command of its read and its write (null when it has none), and the app's map of names to numbers. */")
        out.appendLine("public class Gaia2Prop(public val id: String, public val getVendor: Int?, public val get: Int?, public val setVendor: Int?, public val set: Int?, public val values: Map<String, Int>)")
        out.appendLine()
        out.appendLine("public class Gaia2Model(public val name: String, public val form: io.github.omegadestroyer.pairfree.protocol.Form, public val names: List<String>, public val ble: Boolean, public val eq: Boolean, public val props: Map<String, Gaia2Prop>, public val bleUuids: SennheiserBle? = null, public val probe: Boolean = false)")
        out.appendLine()
        out.appendLine("internal val GAIA2_MODELS: List<Gaia2Model> = listOf(")
        @Suppress("UNCHECKED_CAST")
        for (p in gaia2.getValue("products") as List<Map<String, Any?>>) {
            val form = if (p["kind"] == "earbuds") "EARBUDS" else "HEADPHONES"
            @Suppress("UNCHECKED_CAST")
            val props = (p["properties"] as Map<String, Map<String, Any?>>).entries.joinToString(", ") { (id, e) ->
                @Suppress("UNCHECKED_CAST")
                val g = e["get"] as Map<String, Any?>?
                @Suppress("UNCHECKED_CAST")
                val st = e["set"] as Map<String, Any?>?
                @Suppress("UNCHECKED_CAST")
                val values = (e["values"] as Map<String, Any?>?)?.entries?.joinToString(", ") { "${str(it.key)} to ${(it.value as Number).toInt()}" } ?: ""
                "${str(id)} to Gaia2Prop(${str(id)}, ${g?.let { hex(it["vendor"]) } ?: "null"}, ${g?.let { hex(it["command"]) } ?: "null"}, ${st?.let { hex(it["vendor"]) } ?: "null"}, ${st?.let { hex(it["command"]) } ?: "null"}, mapOf($values))"
            }
            out.appendLine("    Gaia2Model(${str(p["name"])}, io.github.omegadestroyer.pairfree.protocol.Form.$form, ${strings(p["names"])}, ${p["transport"] == "ble"}, ${p["eq"] == true}, mapOf(")
            out.appendLine("            $props,")
            @Suppress("UNCHECKED_CAST")
            val g2ble = p["ble"] as Map<String, Any?>?
            out.appendLine("    ), ${if (g2ble == null) "null" else "SennheiserBle(${str(g2ble["service"])}, ${str(g2ble["write"])}, ${str(g2ble["notify"])}, ${str(g2ble["data"])}, ${str(g2ble["pairing"])})"}, ${p["probe"] == true}),")
        }
        out.appendLine(")")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val btd = JsonSlurper().parse(btd700Json.get().asFile) as Map<String, Any?>
        out.appendLine("/** The BTD 700 USB dongle's HID collection, report markers, commands and codec bits (data/sennheiser/btd700.json). */")
        out.appendLine("public object Btd700Wire {")
        for ((section, suffix) in listOf("usb" to "", "markers" to "_MARKER", "commands" to "")) {
            @Suppress("UNCHECKED_CAST")
            for ((k, v) in btd.getValue(section) as Map<String, Any?>) out.appendLine("    public const val ${k.uppercase()}$suffix: Int = ${hex(v)}")
        }
        out.appendLine("    /** The codecs by their bit, the lowest first. */")
        out.appendLine("    public val CODECS: List<String> = ${strings(btd["codecs"])}")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val ntransport = nautilus.getValue("transport") as Map<String, Any?>
        out.appendLine("/** The Nautilus headphones (data/sennheiser/nautilus.json): their serial service. */")
        out.appendLine("public object NautilusWire {")
        out.appendLine("    public const val SPP_UUID: String = ${str(ntransport["spp_uuid"])}")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** A Nautilus command: module, optional submodule, command, and the same of the answer (the answer's module and command are the app's own). */")
        out.appendLine("public class NautilusCmd(public val module: Int, public val submodule: Int?, public val command: Int, public val replyModule: Int?, public val replySubmodule: Int?, public val replyCommand: Int?)")
        out.appendLine()
        out.appendLine("public class NautilusProp(public val id: String, public val get: NautilusCmd?, public val set: NautilusCmd?, public val values: Map<String, Int>)")
        out.appendLine()
        out.appendLine("public class NautilusModel(public val name: String, public val form: io.github.omegadestroyer.pairfree.protocol.Form, public val names: List<String>, public val props: Map<String, NautilusProp>)")
        out.appendLine()
        fun nint(v: Any?) = "0x" + (v as String).uppercase()
        @Suppress("UNCHECKED_CAST")
        fun ncmd(m: Map<String, Any?>?): String {
            if (m == null) return "null"
            val r = m["reply"] as Map<String, Any?>?
            return "NautilusCmd(${nint(m["module"])}, ${m["submodule"]?.let { nint(it) } ?: "null"}, ${nint(m["command"])}, ${r?.let { nint(it["module"]) } ?: "null"}, ${r?.get("submodule")?.let { nint(it) } ?: "null"}, ${r?.let { nint(it["command"]) } ?: "null"})"
        }
        out.appendLine("internal val NAUTILUS_MODELS: List<NautilusModel> = listOf(")
        @Suppress("UNCHECKED_CAST")
        for (p in nautilus.getValue("products") as List<Map<String, Any?>>) {
            @Suppress("UNCHECKED_CAST")
            val props = (p["properties"] as Map<String, Map<String, Any?>>).entries.joinToString(", ") { (id, e) ->
                @Suppress("UNCHECKED_CAST")
                val values = (e["values"] as Map<String, Any?>?)?.entries?.joinToString(", ") { "${str(it.key)} to ${(it.value as Number).toInt()}" } ?: ""
                @Suppress("UNCHECKED_CAST")
                "${str(id)} to NautilusProp(${str(id)}, ${ncmd(e["get"] as Map<String, Any?>?)}, ${ncmd(e["set"] as Map<String, Any?>?)}, mapOf($values))"
            }
            out.appendLine("    NautilusModel(${str(p["name"])}, io.github.omegadestroyer.pairfree.protocol.Form.HEADPHONES, ${strings(p["names"])}, mapOf($props)),")
        }
        out.appendLine(")")
        out.appendLine()
        out.appendLine("/** Every model in data/sennheiser/devices.json. */")
        out.appendLine("internal val SENNHEISER_MODELS: List<SennheiserModel> = listOf(")
        for (d in devices) {
            val form = when (d["kind"]) {
                "earbuds" -> "EARBUDS"
                "headband" -> "HEADPHONES"
                else -> error("unknown kind ${d["kind"]}")
            }
            val props = if (d["properties"] == null) "null" else "setOf(" + (d["properties"] as List<*>).joinToString(", ") { str(it) } + ")"
            @Suppress("UNCHECKED_CAST")
            val eqm = d["eq"] as Map<String, Any?>?
            val eqText = if (eqm == null) "null" else {
                @Suppress("UNCHECKED_CAST")
                val g1 = eqm["gen1"] as List<Any?>?
                "SennheiserModelEq(${eqm["gen2"]}, ${if (g1 == null) "null" else str(g1[0])}, ${if (g1 == null) "null" else str(g1[1])}, ${(eqm["three_band"] as Number).toInt()}, ${str(eqm["presets"])})"
            }
            fun bleText(b: Any?): String {
                if (b == null) return "null"
                @Suppress("UNCHECKED_CAST")
                val m = b as Map<String, Any?>
                return "SennheiserBle(${str(m["service"])}, ${str(m["write"])}, ${str(m["notify"])}, ${str(m["data"])}, ${str(m["pairing"])})"
            }
            fun featuresText(m: Map<String, Any?>): String {
                @Suppress("UNCHECKED_CAST")
                val f = (m["features"] as Map<String, Any?>?) ?: emptyMap()
                return f.entries.joinToString(", ", "mapOf(", ")") { "${str(it.key)} to ${str(it.value)}" }
            }
            @Suppress("UNCHECKED_CAST")
            val touchList = d["touch"] as List<Map<String, Any?>>?
            val touchText = if (touchList == null) "null" else touchList.joinToString(", ", "listOf(", ")") {
                "SennheiserTouchAction(${str(it["action"])}, ${strings(it["gestures"])}, ${it["min_firmware"]?.let { f -> str(f) } ?: "null"})"
            }
            val sidetone = (d["sidetone_max"] as Number?)?.toInt()?.toString() ?: "null"
            val transparency = (d["transparency"] as String?)?.let { str(it) } ?: "null"
            out.appendLine("    SennheiserModel(${str(d["name"])}, io.github.omegadestroyer.pairfree.protocol.Form.$form, ${strings(d["names"])}, $props, $eqText, $sidetone, $transparency, $touchText, ${featuresText(d)}, ${d["peers"] == true}, ${d["fit_test"] == true}, ${d["sensors"] == true}, ${bleText(d["ble"])}),")
        }
        out.appendLine(")")

        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("SennheiserTables.kt").writeText(out.toString())
    }
}

val generateSennheiserTables = tasks.register<GenerateSennheiserTables>("generateSennheiserTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/sennheiser/commands.json")
    devicesJson = rootProject.layout.projectDirectory.file("../data/sennheiser/devices.json")
    eqJson = rootProject.layout.projectDirectory.file("../data/sennheiser/eq.json")
    touchJson = rootProject.layout.projectDirectory.file("../data/sennheiser/touch.json")
    gaia2Json = rootProject.layout.projectDirectory.file("../data/sennheiser/gaia2.json")
    nautilusJson = rootProject.layout.projectDirectory.file("../data/sennheiser/nautilus.json")
    btd700Json = rootProject.layout.projectDirectory.file("../data/sennheiser/btd700.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.sennheiser"
    outputDir = layout.buildDirectory.dir("generated/sennheiser")
}

/** Writes Jabra's GNP command constants, settings, firmware snapshots and models from data/jabra. */
abstract class GenerateJabraTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val settingsJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val devicesJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val linkJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val commands = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val settings = (JsonSlurper().parse(settingsJson.get().asFile) as Map<String, Any?>).getValue("settings") as Map<String, Map<String, Any?>>
        @Suppress("UNCHECKED_CAST")
        val devices = JsonSlurper().parse(devicesJson.get().asFile) as Map<String, Any?>
        fun str(v: Any?) = "\"" + (v as String).replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""
        fun strings(v: Any?) = ((v as List<*>?) ?: emptyList<Any?>()).joinToString(", ", "listOf<String>(", ")") { str(it) }
        fun int(v: Any?) = (v as Number).toInt()

        val out = StringBuilder()
        out.appendLine("// Generated from data/jabra by the generateJabraTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val wire = commands.getValue("wire") as Map<String, Any?>
        out.appendLine("/** The transport's constants (data/jabra/commands.json). */")
        out.appendLine("public object JabraWire {")
        out.appendLine("    public const val SPP_UUID: String = ${str(wire["spp_uuid"])}")
        out.appendLine("    public const val DESTINATION: Int = ${int(wire["destination"])}")
        out.appendLine("    public const val SOURCE: Int = ${int(wire["source"])}")
        @Suppress("UNCHECKED_CAST")
        val addresses = wire.getValue("addresses") as Map<String, Any?>
        out.appendLine("    public const val DSP: Int = ${int(addresses["dsp"])}")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val link = JsonSlurper().parse(linkJson.get().asFile) as Map<String, Any?>
        out.appendLine("/** The Link 390 USB dongle's HID collection and addresses (data/jabra/link.json). */")
        out.appendLine("public object JabraLinkWire {")
        out.appendLine("    public const val PRODUCT: String = ${str(link["product"])}")
        for (section in listOf("usb", "addresses")) {
            @Suppress("UNCHECKED_CAST")
            for ((k, v) in link.getValue(section) as Map<String, Any?>) out.appendLine("    public const val ${k.uppercase()}: Int = 0x$v")
        }
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** A command PairFree sends by name: the vendor's group and its main and subcommand bytes. */")
        out.appendLine("public class JabraCommand(public val family: String, public val main: Int, public val sub: Int)")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val named = commands.getValue("named") as Map<String, Map<String, Any?>>
        out.appendLine("public object JabraCommands {")
        for ((k, v) in named) out.appendLine("    public val ${k.uppercase()}: JabraCommand = JabraCommand(${str(v["family"])}, ${int(v["main"])}, ${int(v["sub"])})")
        @Suppress("UNCHECKED_CAST")
        val never = commands.getValue("never_send") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val families = never.getValue("families") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val neverCommands = never.getValue("commands") as Map<String, Map<String, Any?>>
        out.appendLine("    /** Main command groups never sent: production tests, firmware, debug (hard rules). */")
        out.appendLine("    public val NEVER_SEND_GROUPS: Set<Int> = setOf(${families.values.map { int(it) }.toSortedSet().joinToString(", ")})")
        out.appendLine("    /** Single commands never sent: factory default, restart preparation, pairing database writes, link keys. */")
        out.appendLine("    public val NEVER_SEND: List<Pair<Int, Int>> = listOf(${neverCommands.values.joinToString(", ") { "${int(it["main"])} to ${int(it["sub"])}" }})")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val presets = commands.getValue("eq_presets") as List<Map<String, Any?>>
        out.appendLine("public object JabraPresets {")
        out.appendLine("    public val ALL: List<JabraPreset> = listOf(")
        for (p in presets) out.appendLine("        JabraPreset(${str(p["name"])}, listOf(${(p["gain_percent"] as List<*>).joinToString(", ") { int(it).toString() }})),")
        out.appendLine("    )")
        out.appendLine("}")
        out.appendLine()

        fun selText(m: Map<String, Any?>): String {
            @Suppress("UNCHECKED_CAST")
            val sel = (m["selectors"] as List<List<Any?>>?) ?: emptyList()
            return sel.joinToString(",") { "${int(it[0])}:${it[1]}" }
        }
        fun optText(m: Map<String, Any?>): String {
            @Suppress("UNCHECKED_CAST")
            val opts = (m["options"] as List<List<String>>?) ?: emptyList()
            for (o in opts) require(!o[0].contains(';') && !o[0].contains(':')) { "option ${o[0]}" }
            return opts.joinToString(";") { "${it[0]}:${it[1]}" }
        }
        val entries = settings.entries.toList()
        out.appendLine("public object JabraSettings {")
        val chunks = entries.chunked(40)
        for ((i, chunk) in chunks.withIndex()) {
            out.appendLine("    private fun part$i(): List<JabraSetting> = listOf(")
            for ((id, m) in chunk) {
                val main = (m["main"] as Number?)?.toInt() ?: -1
                val sub = (m["sub"] as Number?)?.toInt() ?: -1
                val cfg = ((m["config_mode"] as List<*>?) ?: emptyList<Any?>()).joinToString(",")
                val virtual = (m["virtual"] as String?)?.let { str(it) } ?: "null"
                out.appendLine("        make(${str(id)}, ${str(m["name"])}, ${str(m["group"])}, ${int(m["dest"])}, ${str(m["command"])}, ${str(m["widget"])}, $main, $sub, ${str(selText(m))}, ${(m["pos"] as Number?)?.toInt() ?: 0}, ${int(m["width"])}, ${m["shared"] == true}, ${str(optText(m))}, ${str(cfg)}, ${m["special"] == true}, $virtual, ${strings(m["depends"])}),")
            }
            out.appendLine("    )")
            out.appendLine()
        }
        out.appendLine("    public val ALL: List<JabraSetting> = ${(0 until chunks.size).joinToString(" + ") { "part$it()" }}")
        out.appendLine()
        out.appendLine("    public val BY_ID: Map<String, JabraSetting> = ALL.associateBy { it.id }")
        out.appendLine()
        out.appendLine("    private fun make(")
        out.appendLine("        id: String, name: String, group: String, dest: Int, command: String, widget: String, main: Int, sub: Int, selectors: String, pos: Int, width: Int,")
        out.appendLine("        shared: Boolean, options: String, configMode: String, special: Boolean, virtual: String?, depends: List<String>,")
        out.appendLine("    ): JabraSetting = JabraSetting(")
        out.appendLine("        id, name, group, dest, command, JabraWidget.valueOf(widget.uppercase()), main.takeIf { it >= 0 }, sub.takeIf { it >= 0 },")
        out.appendLine("        if (selectors.isEmpty()) emptyList() else selectors.split(',').map { it.substringBefore(':').toInt() to it.substringAfter(':').toInt(16) },")
        out.appendLine("        pos, width, shared,")
        out.appendLine("        if (options.isEmpty()) emptyList() else options.split(';').map { JabraOption(it.substringBefore(':'), it.substringAfter(':').toInt(16)) },")
        out.appendLine("        if (configMode.isEmpty()) emptySet() else configMode.split(',').toSet(), special, virtual, depends,")
        out.appendLine("    )")
        out.appendLine("}")
        out.appendLine()

        @Suppress("UNCHECKED_CAST")
        val profiles = devices.getValue("profiles") as Map<String, Map<String, Any?>>
        out.appendLine("/** The firmware snapshots the Sound+ app bundles (data/jabra/devices.json). */")
        out.appendLine("public object JabraProfiles {")
        out.appendLine("    public val ALL: List<JabraProfile> = listOf(")
        for ((snapshot, p) in profiles) {
            out.appendLine("        JabraProfile(${str(snapshot)}, ${int(p["pid"])}, ${str(p["variant"])}, ${str(p["firmware"])}, ${strings(p["caps"])}.toSet(), ${strings(p["settings"])}),")
        }
        out.appendLine("    )")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val models = devices.getValue("models") as List<Map<String, Any?>>
        out.appendLine("/** Jabra's production models by display name (data/jabra/devices.json). */")
        out.appendLine("public object JabraModels {")
        out.appendLine("    public val ALL: List<JabraModel> = listOf(")
        for (m in models) {
            @Suppress("UNCHECKED_CAST")
            val variants = m["variants"] as List<Map<String, Any?>>
            out.appendLine("        JabraModel(${str(m["name"])}, ${str(m["kind"])}, listOf(")
            for (v in variants) {
                @Suppress("UNCHECKED_CAST")
                val spatial = ((v["spatial"] as Map<String, Any?>?) ?: emptyMap()).keys
                val le = (v["le_audio_firmware"] as String?)?.let { str(it) } ?: "null"
                out.appendLine("            JabraVariant(${int(v["pid"])}, ${str(v["definition"])}, ${str(v["protocol"])}, ${strings(v["flags"])}.toSet(), ${str(v["battery"])}, ${str(v["wear"])}, ${strings(v["snapshots"])}, ${strings(v["noise_loop"])}, ${v["my_controls"] == true}, ${v["mysound"] == true}, ${v["spotify"] == true}, ${strings(v["assistants"])}, ${strings(spatial.toList())}.toSet(), $le),")
            }
            out.appendLine("        )),")
        }
        out.appendLine("    )")
        out.appendLine("}")

        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("JabraTables.kt").writeText(out.toString())
    }
}

val generateJabraTables = tasks.register<GenerateJabraTables>("generateJabraTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/jabra/commands.json")
    settingsJson = rootProject.layout.projectDirectory.file("../data/jabra/settings.json")
    devicesJson = rootProject.layout.projectDirectory.file("../data/jabra/devices.json")
    linkJson = rootProject.layout.projectDirectory.file("../data/jabra/link.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.jabra"
    outputDir = layout.buildDirectory.dir("generated/jabra")
}

/** Generated wire constants for skullcandy's protocol-core review draft. */
abstract class GenerateSkullcandyTables : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val sourceJson: RegularFileProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val sections = JsonSlurper().parse(sourceJson.get().asFile) as Map<String, Any?>
        val text = StringBuilder("// Generated from data/skullcandy/commands.json; do not edit.\npackage io.github.omegadestroyer.pairfree.protocol.skullcandy\n\n")
        for ((section, raw) in sections.filterKeys { !it.startsWith("_") }) {
            check(section.matches(Regex("[a-z]+")))
            text.appendLine("public object Skullcandy${section.replaceFirstChar { it.uppercase() }} {")
            @Suppress("UNCHECKED_CAST")
            for ((key, value) in raw as Map<String, Any>) {
                check(key.matches(Regex("[A-Z_0-9]+")) && (value is String || value is Number))
                text.appendLine("    public const val $key: ${if (value is String) "String" else "Int"} = ${groovy.json.JsonOutput.toJson(value)}")
            }
            text.appendLine("}")
        }
        val target = outputDir.get().asFile.resolve("io/github/omegadestroyer/pairfree/protocol/skullcandy/SkullcandyTables.kt")
        target.parentFile.mkdirs()
        target.writeText(text.toString())
    }
}
val generateSkullcandyTables = tasks.register<GenerateSkullcandyTables>("generateSkullcandyTables") {
    sourceJson = rootProject.layout.projectDirectory.file("../data/skullcandy/commands.json")
    outputDir = layout.buildDirectory.dir("generated/skullcandy")
}

/**
 * Airoha's gesture key map per chip variant as Kotlin, in the schema of data/jbl/commands.json airoha.gesture (K, the gesture's own key type, is -1);
 * [emptyZeros] names the variants that write eight zero bytes for an earbud with no gesture. JBL's tables and Skullcandy's share it.
 */
object AirohaGestureCode {
    fun write(name: String, source: String, variants: Map<String, Map<String, Any?>>, emptyZeros: Set<String>, out: StringBuilder) {
        fun int(v: Any?) = (v as Number).toInt()
        fun str(v: Any?) = "\"" + (v as String) + "\""
        fun keyType(v: Any?) = if (v == "K") "-1" else int(v).toString()
        out.appendLine("/** Airoha's gesture key map per chip variant ($source). */")
        out.appendLine("internal val $name: Map<String, AirohaGestureVariant> = mapOf(")
        for ((variant, v) in variants) {
            @Suppress("UNCHECKED_CAST")
            fun entries(list: Any?) = (list as List<List<Any?>>).joinToString(", ", "listOf(", ")") { e -> "intArrayOf(${keyType(e[0])}, ${e.drop(1).joinToString(", ") { "${(it as Number).toLong()}L.toInt()" }})" }
            @Suppress("UNCHECKED_CAST")
            val write = (v.getValue("write") as Map<String, Any?>).entries.joinToString(", ", "mapOf(", ")") { "${it.key} to ${entries(it.value)}" }
            @Suppress("UNCHECKED_CAST")
            val overrides = (v.getValue("write_overrides") as Map<String, Any?>).entries.joinToString(", ", "mapOf(", ")") { (k, e) ->
                val (g, act) = k.split("/")
                "($g to $act) to ${entries(e)}"
            }
            @Suppress("UNCHECKED_CAST")
            val keyTypes = (v.getValue("key_types") as Map<String, Any?>).entries.joinToString(", ", "mapOf(", ")") { "${it.key} to ${int(it.value)}" }
            @Suppress("UNCHECKED_CAST")
            val read = (v.getValue("read") as List<List<Any?>>).joinToString(", ", "listOf(", ")") { r -> "${int(r[0])} to ${entries(r[1])}" }
            @Suppress("UNCHECKED_CAST")
            val order = (v.getValue("read_order") as List<Any?>).joinToString(", ", "listOf(", ")") { int(it).toString() }
            val unmatched = (v["unmatched"] as Number?)?.toInt() ?: 0
            out.appendLine("    ${str(variant)} to AirohaGestureVariant(${int(v["key_id"])}, ${v["key_id_from_read"]}, ${v["fills_unmatched"]}, $keyTypes,")
            out.appendLine("        $write,")
            out.appendLine("        $overrides,")
            out.appendLine("        $order, $read, unmatched = $unmatched, emptyZeros = ${variant in emptyZeros}),")
        }
        out.appendLine(")")
        out.appendLine()
    }
}

/** Writes the Skullcandy product table from data/skullcandy/devices.json (the app's manifest joined to its chip table). */
abstract class GenerateSkullcandyProducts : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val buttonsJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val devicesJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val modesJson: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val data = JsonSlurper().parse(devicesJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val products = data.getValue("products") as List<Map<String, Any?>>
        fun str(v: Any?) = "\"" + (v as String).replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""
        fun strings(v: Any?) = ((v as List<*>?) ?: emptyList<Any?>()).joinToString(", ", "listOf<String>(", ")") { str(it) }
        val out = StringBuilder("// Generated from data/skullcandy/devices.json by the generateSkullcandyModels task. Do not edit.\n")
        out.appendLine("package io.github.omegadestroyer.pairfree.protocol.skullcandy")
        out.appendLine()
        out.appendLine("import io.github.omegadestroyer.pairfree.protocol.jbl.AirohaGestureVariant")
        out.appendLine()
        out.appendLine("/** One product of Skullcandy's app (5.0.6), by its product id, with the chip family the app puts it on and the features its firmware lists. */")
        out.appendLine("public class SkullcandyProduct(")
        out.appendLine("    public val id: Int,")
        out.appendLine("    public val name: String,")
        out.appendLine("    public val enumName: String,")
        out.appendLine("    public val modelIds: List<String>,")
        out.appendLine("    public val alternateNames: List<String>,")
        out.appendLine("    public val sdkNames: List<String>,")
        out.appendLine("    public val android: List<String>,")
        out.appendLine("    public val chip: String,")
        out.appendLine("    public val sdk: String?,")
        out.appendLine("    public val features: Set<String>,")
        out.appendLine("    /** The actions the app lets each button take (the manifest's mappable_buttons). */")
        out.appendLine("    public val mappableButtons: List<String> = emptyList(),")
        out.appendLine("    /** The firmware's button settings out of the box, by press (the manifest's default_buttons). */")
        out.appendLine("    public val defaultButtons: Map<String, List<SkullcandyDefaultButton>> = emptyMap(),")
        out.appendLine(")")
        out.appendLine()
        out.appendLine("/** One press's default action on one button: the side (left, right) or none on headphones, and the button's key id where the manifest gives one (hex). */")
        out.appendLine("public class SkullcandyDefaultButton(public val side: String?, public val keyId: String?, public val action: String)")
        out.appendLine()
        out.appendLine("public object SkullcandyProducts {")
        out.appendLine("    public val ALL: List<SkullcandyProduct> = listOf(")
        for (p in products) {
            val id = Integer.decode(p["id"] as String)
            val sdk = (p["sdk"] as String?)?.let { str(it) } ?: "null"
            fun opt(v: Any?) = (v as String?)?.let { str(it) } ?: "null"
            @Suppress("UNCHECKED_CAST")
            val defaults = (p["default_buttons"] as Map<String, List<Map<String, Any?>>>?).orEmpty().entries.joinToString(", ", "mapOf(", ")") { (press, list) ->
                "${str(press)} to listOf(" + list.joinToString(", ") { b -> "SkullcandyDefaultButton(${opt(b["side"])}, ${opt(b["keyId"])}, ${str(b["action"])})" } + ")"
            }
            out.appendLine("        SkullcandyProduct($id, ${str(p["name"])}, ${str(p["enum"])}, ${strings(p["models"])}, ${strings(p["alternate_names"])}, ${strings(p["sdk_names"])}, ${strings(p["android"])}, ${str(p["chip"])}, $sdk, ${strings(p["features"])}.toSet(), ${strings(p["mappable_buttons"])}, $defaults),")
        }
        out.appendLine("    )")
        out.appendLine("}")
        @Suppress("UNCHECKED_CAST")
        val modes = (JsonSlurper().parse(modesJson.get().asFile) as Map<String, Any?>).getValue("modes") as Map<String, Map<String, Any?>>
        out.appendLine()
        out.appendLine("/** The equalizer modes each product offers, by the app's enum name, with the number each is sent as (data/skullcandy/eq_modes.json): 1 to 7 pick a preset the earbuds hold, 101 and up are custom curves. */")
        out.appendLine("public object SkullcandyEqModes {")
        out.appendLine("    public val BY_ENUM: Map<String, List<Pair<String, Int>>> = mapOf(")
        for ((product, row) in modes) {
            out.appendLine("        ${str(product)} to listOf(" + row.entries.joinToString(", ") { "${str(it.key)} to ${(it.value as Number).toInt()}" } + "),")
        }
        out.appendLine("    )")
        out.appendLine("}")
        // The buttons of the Airoha models without an SDK configuration (data/skullcandy/buttons.json).
        @Suppress("UNCHECKED_CAST")
        val buttons = JsonSlurper().parse(buttonsJson.get().asFile) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        AirohaGestureCode.write("SKULLCANDY_AIROHA_GESTURE_VARIANTS", "data/skullcandy/buttons.json, variants", buttons.getValue("variants") as Map<String, Map<String, Any?>>, emptySet(), out)
        @Suppress("UNCHECKED_CAST")
        val generic = buttons.getValue("generic") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val vendor = buttons.getValue("vendor") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        fun pairs(v: Any?) = (v as Map<String, List<Number>>).entries.joinToString(", ", "mapOf(", ")") { "${str(it.key)} to (${it.value[0].toInt()} to ${it.value[1].toInt()})" }
        @Suppress("UNCHECKED_CAST")
        fun ints(v: Any?) = (v as Map<String, Number>).entries.joinToString(", ", "mapOf(", ")") { "${str(it.key)} to ${it.value.toInt()}" }
        @Suppress("UNCHECKED_CAST")
        fun lists(v: Any?) = (v as Map<String, List<Number>>).entries.joinToString(", ", "mapOf(", ")") { "${str(it.key)} to listOf(${it.value.joinToString(", ") { n -> n.toInt().toString() }})" }
        fun num(v: Any?) = (v as Number).toInt()
        out.appendLine("/** The button tables of the Airoha models without an SDK configuration (data/skullcandy/buttons.json). */")
        out.appendLine("internal object SkullcandyButtonTables {")
        out.appendLine("    /** Each press's Airoha gesture ids, left then right. */")
        out.appendLine("    val GESTURES: Map<String, Pair<Int, Int>> = ${pairs(generic["gestures"])}")
        out.appendLine("    /** The Mod's own. */")
        out.appendLine("    val GESTURES_MOD: Map<String, Pair<Int, Int>> = ${pairs(generic["gestures_mod"])}")
        out.appendLine("    /** Each action's Airoha action id. */")
        out.appendLine("    val ACTIONS: Map<String, Int> = ${ints(generic["actions"])}")
        out.appendLine("    val STAY_AWARE_SWITCH_MODELS: Set<String> = ${strings(generic["stay_aware_switch_models"])}.toSet()")
        out.appendLine("    const val STAY_AWARE_SWITCH: Int = ${num(generic["stay_aware_switch"])}")
        out.appendLine("    const val DEFAULT: Int = ${num(generic["default"])}")
        out.appendLine("    /** The products whose key map the app reads and writes itself, by a vendor key id. */")
        out.appendLine("    val VENDOR_MODELS: Set<String> = ${strings(vendor["models"])}.toSet()")
        out.appendLine("    const val VENDOR_NV_KEY: Int = 0x${vendor["nv_key"]}")
        out.appendLine("    val VENDOR_KEY_TYPES: Map<String, Int> = ${ints(vendor["key_types"])}")
        out.appendLine("    val VENDOR_EVENTS: Map<String, List<Int>> = ${lists(vendor["events"])}")
        out.appendLine("}")
        val target = outputDir.get().asFile.resolve("io/github/omegadestroyer/pairfree/protocol/skullcandy/SkullcandyProducts.kt")
        target.parentFile.mkdirs()
        target.writeText(out.toString())
    }
}

val generateSkullcandyModels = tasks.register<GenerateSkullcandyProducts>("generateSkullcandyModels") {
    devicesJson = rootProject.layout.projectDirectory.file("../data/skullcandy/devices.json")
    modesJson = rootProject.layout.projectDirectory.file("../data/skullcandy/eq_modes.json")
    buttonsJson = rootProject.layout.projectDirectory.file("../data/skullcandy/buttons.json")
    outputDir = layout.buildDirectory.dir("generated/skullcandyProducts")
}

abstract class GenerateHuaweiTables : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val sourceJson: RegularFileProperty
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val devicesJson: RegularFileProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val sections = JsonSlurper().parse(sourceJson.get().asFile) as Map<String, Any?>
        val text = StringBuilder("// Generated from data/huawei/commands.json; do not edit.\npackage io.github.omegadestroyer.pairfree.protocol.huawei\n\n")
        for ((section, raw) in sections.filterKeys { !it.startsWith("_") }) {
            check(section.matches(Regex("[a-z]+")))
            text.appendLine("public object Huawei${section.replaceFirstChar { it.uppercase() }} {")
            @Suppress("UNCHECKED_CAST")
            for ((key, value) in raw as Map<String, Any>) {
                check(key.matches(Regex("[A-Z_0-9]+")) && (value is String || value is Number))
                text.appendLine("    public const val $key: ${if (value is String) "String" else "Int"} = ${groovy.json.JsonOutput.toJson(value)}")
            }
            // What is never sent, as a set the session checks before anything else.
            if (section.startsWith("never")) text.appendLine("    public val ALL: Set<Int> = setOf(${(raw as Map<String, Any>).values.joinToString(", ")})")
            text.appendLine("}")
        }
        val products = (JsonSlurper().parse(devicesJson.get().asFile) as Map<*, *>)["products"] as List<*>
        fun quote(value: Any?): String = groovy.json.JsonOutput.toJson(value)
        fun strings(value: Any?): String = (value as? List<*>).orEmpty().joinToString(", ", transform = ::quote)
        text.appendLine("internal val HUAWEI_PRODUCTS: List<HuaweiProduct> = listOf(")
        for (raw in products) {
            val product = raw as Map<*, *>
            val presets = (product["presets"] as? Map<*, *>).orEmpty().entries.joinToString(", ") { (id, name) ->
                "${id.toString().toInt()} to ${quote(name)}"
            }
            text.appendLine("    HuaweiProduct(${quote(product["id"])}, ${quote(product["name"])}, " +
                "listOf(${strings(product["aliases"])}), io.github.omegadestroyer.pairfree.protocol.Form.${product["form"]}, " +
                "setOf(${strings(product["features"])}), linkedMapOf($presets)" +
                (product["curves"] as? Map<*, *>)?.entries?.joinToString(", ", ", linkedMapOf(", ")") { (name, gains) ->
                    "${quote(name)} to listOf(${(gains as List<*>).joinToString(", ")})"
                }.orEmpty() +
                (product["curve_ids"] as? Map<*, *>)?.entries?.joinToString(", ", ", curveIds = mapOf(", ")") { (name, id) ->
                    "${quote(name)} to $id"
                }.orEmpty() +
                (product["gestures"] as? Map<*, *>)?.entries?.joinToString(", ", ", gestures = mapOf(", ")") { (name, values) ->
                    "${quote(name)} to listOf(${(values as List<*>).joinToString(", ")})"
                }.orEmpty() + "),")
        }
        text.appendLine(")")
        val target = outputDir.get().asFile.resolve("io/github/omegadestroyer/pairfree/protocol/huawei/HuaweiTables.kt")
        target.parentFile.mkdirs()
        target.writeText(text.toString())
    }
}
val generateHuaweiTables = tasks.register<GenerateHuaweiTables>("generateHuaweiTables") {
    sourceJson = rootProject.layout.projectDirectory.file("../data/huawei/commands.json")
    devicesJson = rootProject.layout.projectDirectory.file("../data/huawei/devices.json")
    outputDir = layout.buildDirectory.dir("generated/huawei")
}

/** Baseus model routes, settings and filters from the APK catalogue and public preset data. */
abstract class GenerateBaseusTables : DefaultTask() {
    /** The opcodes the Baseus app's classifier knows, as constants a test can check are used (data/baseus/opcodes.json). */
    private fun writeOpcodes() {
        val ops = JsonSlurper().parse(opcodes.get().asFile) as Map<*, *>
        val reads = (ops["reads"] as String).split(" ")
        val writes = (ops["writes"] as String).split(" ")
        val out = StringBuilder("// Generated from data/baseus/opcodes.json. Do not edit.\npackage io.github.omegadestroyer.pairfree.protocol.baseus\n\n")
        out.appendLine("internal object BaseusOpcodes {")
        for (op in reads) out.appendLine("    const val READ_${op.uppercase()}: Int = 0x$op")
        for (op in writes) out.appendLine("    const val WRITE_${op.uppercase()}: Int = 0x$op")
        out.appendLine("    val READS: Set<Int> = setOf(${reads.joinToString(", ") { "READ_${it.uppercase()}" }})")
        out.appendLine("    val WRITES: Set<Int> = setOf(${writes.joinToString(", ") { "WRITE_${it.uppercase()}" }})")
        out.appendLine("}")
        val target = outputDir.get().asFile.resolve("io/github/omegadestroyer/pairfree/protocol/baseus/BaseusOpcodes.kt")
        target.parentFile.mkdirs()
        target.writeText(out.toString())
    }

    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val catalogue: RegularFileProperty
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val presets: RegularFileProperty
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val opcodes: RegularFileProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        writeOpcodes()
        val source = JsonSlurper().parse(catalogue.get().asFile) as Map<*, *>
        val eq = JsonSlurper().parse(presets.get().asFile) as Map<*, *>
        val presetProfiles = eq["profiles"] as List<*>
        val modelProfiles = eq["models"] as Map<*, *>
        fun q(value: Any?): String = groovy.json.JsonOutput.toJson(value).replace("$", "\\$")
        val out = StringBuilder("// Generated from data/baseus.\npackage io.github.omegadestroyer.pairfree.protocol.baseus\n\n")

        // One function per row keeps the initialiser small enough for the JVM.
        val models = (source["models"] as List<*>).map { it as Map<*, *> }.filter { it["passes_audio_gate"] == true }
        for ((index, row) in models.withIndex()) {
            val name = row["model"]
            val aliases = (row["bluetooth_aliases"] as List<*>).joinToString(", ", transform = ::q)
            val groups = (row["static_controls"] as List<*>).joinToString(", ", transform = ::q)
            val protocol = row["protocol"] as? Map<*, *>
            val eqMode = protocol?.get("eq_editor_preset_write")?.toString()?.uppercase() ?: "NONE"
            val gatt = (row["gatt"] as? Map<*, *>)?.let {
                "BaseusGatt(${q(it["service"])}, ${q(it["notify"])}, ${q(it["write"])}, ${it["use_discovered_uuids"] == true})"
            } ?: "null"
            val listings = row["public_listings"] as Map<*, *>
            val category = (listings.values.firstOrNull() as? Map<*, *>)?.get("category")?.toString()
            val form = when {
                category == "Speaker series" || name.toString().startsWith("AeQur ") && name in setOf("AeQur DS10", "AeQur N10", "AeQur VO20") -> "SPEAKER"
                category == "Headwear series" || name.toString().contains(Regex("(Bowie (H[12]|D05|35 Max|30 Max)|(?:BH|EH)[0-9]|Inspire XH1|AeQur GH)")) -> "HEADPHONES"
                else -> "EARBUDS"
            }
            val gesture = row["gesture"] as Map<*, *>
            val v1 = gesture["v1"] as? Map<*, *>
            val v2 = gesture["v2"] as? Map<*, *>
            val layouts = v1?.get("layouts") as? List<*>
            val layout = layouts?.singleOrNull() as? Map<*, *>
            val defaults = layout?.get("defaults") as? Map<*, *>
            val slots = listOf(3 to "singleClick", 0 to "doubleClick", 1 to "tripleClick", 2 to "longPress")
            val v1Buttons = if (defaults == null) emptyList() else slots.mapNotNull { (slot, press) ->
                val actions = ((v1?.get(press) as? List<*>)?.singleOrNull() as? Map<*, *>)?.get("actions") as? List<*> ?: return@mapNotNull null
                val title = press.replaceFirstChar(Char::uppercase)
                val shared = defaults.containsKey("dual$title") ||
                    slot == 1 && row["panel"] == "EarPhoneActivity" && protocol?.get("legacy_v1_split_triple_press") != true
                if (!shared && !defaults.containsKey("${press}Left") && !defaults.containsKey("${press}Right")) return@mapNotNull null
                "BaseusGesture($slot, $shared, setOf(${actions.joinToString(", ")}))"
            }
            val v2Buttons = ((v2?.get("layouts") as? List<*>)?.singleOrNull() as? List<*>).orEmpty()
                .flatMap { it as Map<*, *>
                    val button = it["button_id"] as Number
                    (it["layout_types"] as List<*>).mapNotNull { slot ->
                        val press = slots.firstOrNull { (id, _) -> id == slot }?.second ?: return@mapNotNull null
                        val cfg = ((v2?.get("$button/$press") as? List<*>)?.singleOrNull() as? Map<*, *>)
                            ?: return@mapNotNull null
                        val subchoices = (cfg["subchoices"] as? Map<*, *>).orEmpty()
                        val actions = cfg["actions"] as List<*>
                        if (actions.isEmpty()) return@mapNotNull null
                        val children = subchoices.entries.joinToString(", ") { (action, values) ->
                            "$action to listOf(${(values as List<*>).joinToString(", ")})"
                        }
                        "BaseusGesture($slot, true, setOf(${actions.joinToString(", ")}), $button, mapOf($children))"
                    }
                }
            val buttons = v1Buttons + v2Buttons
            val ref = (modelProfiles[name] as? Number)?.toInt()?.let { "presets$it()" } ?: "emptyList()"
            out.appendLine("private fun model$index() = BaseusProduct(${q(name)}, listOf($aliases), BaseusTransport.${row["transport"].toString().uppercase()}, $gatt, io.github.omegadestroyer.pairfree.protocol.Form.$form, setOf($groups), BaseusEqMode.$eqMode, ${protocol?.get("eq_alternate_grid") == true}, $ref, listOf(${buttons.joinToString(", ")}), ${row["panel"] == "EarPodNewActivity"})")
        }
        for ((index, row) in presetProfiles.withIndex()) {
            val entries = (row as List<*>).joinToString(", ") { entry ->
                val preset = entry as Map<*, *>
                val banks = (preset["banks"] as List<*>).joinToString(", ") { bank ->
                    q((bank as? List<*>)?.joinToString(""))
                }
                "BaseusPreset(${preset["id"]}, ${q(preset["name"])}, listOf($banks))"
            }
            out.appendLine("private fun presets$index(): List<BaseusPreset> = listOf($entries)")
        }
        out.appendLine("internal val BASEUS_PRODUCTS: List<BaseusProduct> = listOf(${models.indices.joinToString(", ") { "model$it()" }})")
        val target = outputDir.get().asFile.resolve("io/github/omegadestroyer/pairfree/protocol/baseus/BaseusTables.kt")
        target.parentFile.mkdirs()
        target.writeText(out.toString())
    }
}

val generateBaseusTables = tasks.register<GenerateBaseusTables>("generateBaseusTables") {
    opcodes = rootProject.layout.projectDirectory.file("../data/baseus/opcodes.json")
    catalogue = rootProject.layout.projectDirectory.file("../data/baseus/catalogue.json")
    presets = rootProject.layout.projectDirectory.file("../data/baseus/eq-presets.json")
    outputDir = layout.buildDirectory.dir("generated/baseus")
}

/** Writes the Dell Audio SKU catalogue from the same data that drives the device page. */
abstract class GenerateDellModels : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val productsJson: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val data = JsonSlurper().parse(productsJson.get().asFile) as Map<*, *>
        val products = data["products"] as List<*>
        val dir = outputDir.get().asFile
        dir.mkdirs()
        dir.resolve("DellCatalog.kt").writeText(buildString {
            appendLine("// Generated from data/dell/devices.json. Do not edit.")
            appendLine("package io.github.omegadestroyer.pairfree.protocol.dell")
            appendLine()
            appendLine("import io.github.omegadestroyer.pairfree.protocol.Form")
            appendLine()
            appendLine("internal data class DellEntry(val id: String, val form: Form, val noise: Boolean)")
            appendLine("internal val DELL_CATALOG: Map<String, DellEntry> = mapOf(")
            for (product in products) {
                val row = product as Map<*, *>
                val model = row["model"] as String
                val id = row["product_id"] as String
                val form = row["type"] as String
                val noise = row["noise_control"] as Boolean
                require(model.matches(Regex("[A-Z]{2}[0-9]{3,4}")))
                require(id.matches(Regex("[0-9A-F]{4}")))
                require(form in setOf("HEADPHONES", "EARBUDS", "SPEAKER"))
                appendLine("    \"$model\" to DellEntry(\"$id\", Form.$form, $noise),")
            }
            appendLine(")")
        })
    }
}

tasks.register<GenerateDellModels>("generateDellModels") {
    productsJson = rootProject.layout.projectDirectory.file("../data/dell/devices.json")
    outputDir = layout.buildDirectory.dir("generated/dell")
}

/** Writes Moondrop's GAIA v3 commands, mode tables and models from data/moondrop/commands.json. */
abstract class GenerateMoondropTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val data = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        fun str(v: Any?) = "\"" + (v as String).replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""
        fun hex(v: Any?) = "0x" + (v as String).uppercase()
        fun num(v: Any?) = (v as Number).toInt()
        @Suppress("UNCHECKED_CAST")
        val transport = data.getValue("transport") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val features = data.getValue("features") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val commands = data.getValue("commands") as List<Map<String, Any?>>
        @Suppress("UNCHECKED_CAST")
        val tables = data.getValue("tables") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val curation = tables.getValue("curation") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val dac = tables.getValue("dac_gain") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val models = data.getValue("models") as List<Map<String, Any?>>

        val out = StringBuilder()
        out.appendLine("// Generated from data/moondrop/commands.json by the generateMoondropTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        out.appendLine("/** The transports and the vendor ids (data/moondrop/commands.json). */")
        out.appendLine("public object MoondropWire {")
        for ((name, key) in listOf("GAIA_SERVICE" to "gaia_service", "GAIA_WRITE" to "gaia_write", "GAIA_NOTIFY" to "gaia_notify", "CLASSIC_UUID" to "classic_uuid", "CLASSIC_GAIA_UUID" to "classic_gaia_uuid")) {
            out.appendLine("    public const val $name: String = ${str(transport[key])}")
        }
        out.appendLine("    public const val VENDOR: Int = ${hex(transport["vendor"])}")
        out.appendLine("    public const val NEGOTIATION_VENDOR: Int = ${hex(transport["negotiation_vendor"])}")
        out.appendLine("    public const val NEGOTIATION_WORD: Int = ${hex(transport["negotiation_word"])}")
        out.appendLine("    public const val MTU: Int = ${num(transport["mtu"])}")
        for ((k, v) in features) out.appendLine("    public const val FEATURE_${k.uppercase()}: Int = ${num(v)}")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** One command: [get] is the read's command number (or the only one), [set] the write's, [notification] the number the earbuds notify the change with. */")
        out.appendLine("public class MoondropCommand(public val id: String, public val feature: Int, public val get: Int, public val set: Int?, public val notification: Int?)")
        out.appendLine()
        out.appendLine("public object MoondropCommands {")
        out.appendLine("    public val ALL: List<MoondropCommand> = listOf(")
        for (c in commands) {
            val f = num(features.getValue(c["feature"] as String))
            out.appendLine("        MoondropCommand(${str(c["id"])}, $f, ${num(c["command"])}, ${c["set"]?.let { num(it).toString() } ?: "null"}, ${c["notification"]?.let { num(it).toString() } ?: "null"}),")
        }
        out.appendLine("    )")
        for (c in commands) out.appendLine("    public const val ${(c["id"] as String).uppercase()}: String = ${str(c["id"])}")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val write = curation.getValue("write") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val read = curation.getValue("read") as Map<String, Any?>
        out.appendLine("/** The mode and gain tables (data/moondrop/commands.json, tables). */")
        out.appendLine("public object MoondropTables {")
        out.appendLine("    /** The byte a write of each Audio Curation mode carries. */")
        out.appendLine("    public val CURATION_WRITE: Map<String, Int> = mapOf(${write.entries.joinToString(", ") { "${str(it.key)} to ${num(it.value)}" }})")
        out.appendLine("    /** The mode a read or a change notification's byte stands for. */")
        out.appendLine("    public val CURATION_READ: Map<Int, String> = mapOf(${read.entries.joinToString(", ") { "${it.key} to ${str(it.value)}" }})")
        @Suppress("UNCHECKED_CAST")
        val touch = tables.getValue("touch_v2") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val touchActions = touch.getValue("actions") as Map<String, Any?>
        out.appendLine("    /** Touch V2's gestures, in the order of its five bytes. */")
        out.appendLine("    public val TOUCH_V2_GESTURES: List<String> = listOf(${(touch.getValue("gestures") as List<*>).joinToString(", ") { str(it) }})")
        out.appendLine("    /** Touch V2's action byte to action. */")
        out.appendLine("    public val TOUCH_V2_ACTIONS: Map<Int, String> = mapOf(${touchActions.entries.joinToString(", ") { "${it.key} to ${str(it.value)}" }})")
        @Suppress("UNCHECKED_CAST")
        val anc = tables.getValue("anc") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val ancModes = anc.getValue("modes") as Map<String, Any?>
        out.appendLine("    /** ANC V2 and V3 mode byte to mode. */")
        out.appendLine("    public val ANC_MODES: Map<Int, String> = mapOf(${ancModes.entries.joinToString(", ") { "${it.key} to ${str(it.value)}" }})")
        out.appendLine("    /** The button's cycle orders, by their number. */")
        out.appendLine("    public val ANC_CYCLE_ORDERS: List<String> = listOf(${(anc.getValue("cycle_orders") as List<*>).joinToString(", ") { str(it) }})")
        for (v in listOf("touch_v3", "touch_v4")) {
            @Suppress("UNCHECKED_CAST")
            val tv = tables.getValue(v) as Map<String, Any?>
            out.appendLine("    public val ${v.uppercase()}_GESTURES: List<String> = listOf(${(tv.getValue("gestures") as List<*>).joinToString(", ") { str(it) }})")
        }
        @Suppress("UNCHECKED_CAST")
        val legacy = tables.getValue("legacy") as Map<String, Any?>
        out.appendLine("    /** The legacy touch's eleven actions in the order of its array, and the ear and gesture bytes. */")
        out.appendLine("    public val LEGACY_ACTIONS: List<String> = listOf(${(legacy.getValue("actions") as List<*>).joinToString(", ") { str(it) }})")
        @Suppress("UNCHECKED_CAST")
        val legacyEars = legacy.getValue("ears") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val legacyGestures = legacy.getValue("gestures") as Map<String, Any?>
        out.appendLine("    public val LEGACY_EARS: Map<Int, String> = mapOf(${legacyEars.entries.joinToString(", ") { "${it.key} to ${str(it.value)}" }})")
        out.appendLine("    public val LEGACY_GESTURES: Map<Int, String> = mapOf(${legacyGestures.entries.joinToString(", ") { "${it.key} to ${str(it.value)}" }})")
        out.appendLine("    /** The byte of a legacy action that has no gesture. */")
        out.appendLine("    public const val LEGACY_NONE: Int = ${num(legacy.getValue("none"))}")
        @Suppress("UNCHECKED_CAST")
        val legacyOff = legacy.getValue("unavailable") as Map<String, List<String>>
        out.appendLine("    /** The legacy actions the app offers no row for, by product name. */")
        out.appendLine("    public val LEGACY_UNAVAILABLE: Map<String, List<String>> = mapOf(${legacyOff.entries.joinToString(", ") { e -> "${str(e.key)} to listOf(${e.value.joinToString(", ") { str(it) }})" }})")
        out.appendLine("    /** DAC gain index to level, by the model's table. */")
        out.appendLine("    public val DAC_GAIN: Map<String, Map<Int, String>> = mapOf(")
        for ((k, v) in dac) {
            if (k.startsWith("_")) continue
            @Suppress("UNCHECKED_CAST")
            val t = v as Map<String, Any?>
            out.appendLine("        ${str(k)} to mapOf(${t.entries.joinToString(", ") { "${it.key} to ${str(it.value)}" }}),")
        }
        out.appendLine("    )")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val settings = data.getValue("settings") as List<Map<String, Any?>>
        out.appendLine("/** One setting row built the same way for every product that lists its [feature]: one byte (a switch, a choice or a whole-number level) read with [get] and written with [set]. */")
        out.appendLine("public class MoondropSetting(")
        out.appendLine("    public val id: String, public val feature: Int, public val get: Int, public val set: Int, public val kind: String, public val tab: String, public val group: String,")
        out.appendLine("    public val confirm: Boolean, public val invert: Boolean, public val notification: Int?, public val min: Int, public val max: Int, public val scale: Int,")
        out.appendLine("    public val options: Map<Int, String>, public val readAfterSet: Boolean,")
        out.appendLine(")")
        out.appendLine()
        out.appendLine("public object MoondropSettings {")
        out.appendLine("    public val ALL: List<MoondropSetting> = listOf(")
        for (r in settings) {
            @Suppress("UNCHECKED_CAST")
            val opts = (r["options"] as Map<String, Any?>?)?.entries?.joinToString(", ") { "${it.key} to ${str(it.value)}" } ?: ""
            out.appendLine("        MoondropSetting(${str(r["id"])}, ${num(features.getValue(r["feature"] as String))}, ${num(r["get"])}, ${num(r["set"])}, ${str(r["kind"])}, ${str(r["tab"])}, ${str(r["group"])}, ${r["confirm"] == true}, ${r["invert"] == true}, ${r["notification"]?.let { num(it).toString() } ?: "null"}, ${num(r["min"] ?: 0)}, ${num(r["max"] ?: 1)}, ${num(r["scale"] ?: 1)}, mapOf($opts), ${r["read_after_set"] == true}),")
        }
        out.appendLine("    )")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val usb = data.getValue("usb") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val spv = data.getValue("spv_settings") as List<Map<String, Any?>>
        out.appendLine("/** The USB side: Moondrop's vendor id and the HID report id of the SPV and Jiu protocols (data/moondrop/commands.json, usb). */")
        out.appendLine("public object MoondropUsb {")
        out.appendLine("    public const val VENDOR_ID: Int = ${hex(usb["vendor"])}")
        out.appendLine("    public const val REPORT_ID: Int = ${hex(usb["spv_report_id"])}")
        for ((k, v) in usb) if (v is String && k != "_about" && k != "vendor" && k != "spv_report_id") out.appendLine("    public const val ${k.uppercase()}: Int = ${hex(v)}")
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val spvCommands = data.getValue("spv_commands") as List<Map<String, Any?>>
        out.appendLine("/** The SPV commands the sessions name (data/moondrop/commands.json, spv_commands). */")
        out.appendLine("public object MoondropSpvCommands {")
        for (c in spvCommands) out.appendLine("    public const val ${(c["id"] as String).uppercase()}: Int = ${num(c["command"])}")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** One SPV setting row: a one-byte control read and written with the same command number. */")
        out.appendLine("public class MoondropSpvSetting(public val id: String, public val command: Int, public val kind: String, public val tab: String, public val group: String, public val min: Int, public val max: Int, public val scale: Int)")
        out.appendLine()
        out.appendLine("public object MoondropSpvSettings {")
        out.appendLine("    public val ALL: List<MoondropSpvSetting> = listOf(")
        for (r in spv) out.appendLine("        MoondropSpvSetting(${str(r["id"])}, ${num(r["get"])}, ${str(r["kind"])}, ${str(r["tab"])}, ${str(r["group"])}, ${num(r["min"] ?: 0)}, ${num(r["max"] ?: 1)}, ${num(r["scale"] ?: 1)}),")
        out.appendLine("    )")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** A Moondrop product PairFree knows. [curation] are the modes it offers, [dacGain] names its gain table, [ble] whether its control channel is Bluetooth LE. */")
        out.appendLine("public class MoondropModel(public val name: String, public val names: List<String>, public val ble: Boolean, public val curation: List<String>, public val dacGain: String?, public val eqBackend: String, public val chip: String, public val usb: Boolean, public val eqBands: Int, public val eqMinDb: Int? = null, public val eqMaxDb: Int? = null)")
        out.appendLine()
        out.appendLine("public object MoondropModels {")
        out.appendLine("    /** The product whose Bluetooth name is [name] (the case and surrounding space do not count), or null. */")
        out.appendLine("    public fun fromName(name: String): MoondropModel? = ALL.firstOrNull { m -> m.names.any { it.equals(name.trim(), ignoreCase = true) } }")
        out.appendLine()
        out.appendLine("    /** The shared model record the screens use. */")
        out.appendLine("    public fun model(name: String): io.github.omegadestroyer.pairfree.protocol.Model? = fromName(name)?.let { io.github.omegadestroyer.pairfree.protocol.Model(it.name, listOf(it.name), \"Moondrop\", fitKeepsAnc = true) }")
        out.appendLine()
        out.appendLine("    public val ALL: List<MoondropModel> = listOf(")
        for (m in models) {
            @Suppress("UNCHECKED_CAST")
            val names = (m["bluetooth_names"] as List<String>).joinToString(", ", "listOf(", ")") { str(it) }
            @Suppress("UNCHECKED_CAST")
            val modes = (m["curation"] as List<String>).joinToString(", ", "listOf(", ")") { str(it) }
            out.appendLine("        MoondropModel(${str(m["name"])}, $names, ${m["transport"] == "ble"}, $modes, ${m["dac_gain"]?.let { str(it) } ?: "null"}, ${str(m["eq_backend"] ?: "gaia")}, ${str(m["chip"] ?: "")}, ${m["transport"] == "usb"}, ${(m["eq_bands"] as Number?)?.toInt() ?: 0}, ${(m["eq_min_db"] as Number?)?.toInt() ?: "null"}, ${(m["eq_max_db"] as Number?)?.toInt() ?: "null"}),")
        }
        out.appendLine("    )")
        out.appendLine("}")
        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("MoondropTables.kt").writeText(out.toString())
    }
}

val generateMoondropTables = tasks.register<GenerateMoondropTables>("generateMoondropTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/moondrop/commands.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.moondrop"
    outputDir = layout.buildDirectory.dir("generated/moondrop")
}

/**
 * The command ids a brand's vendor app uses, from data/<brand>/commands.json: one constant per id (`<FAMILY>_<ID>`), so GapAuditTest can check each is sent or explained.
 * A brand whose app has no table of its own (Dell, Fairbuds: the docs' tables, docs/ADDING_A_VENDOR.md) lists its ids there.
 */
abstract class GenerateCommandIds : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val commands: RegularFileProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val data = JsonSlurper().parse(commands.get().asFile) as Map<*, *>
        val pkg = data["package"] as String
        val obj = data["object"] as String
        val seen = mutableSetOf<String>()
        val out = StringBuilder("// Generated from ${commands.get().asFile.parentFile.name}/commands.json. Do not edit.\npackage $pkg\n\ninternal object $obj {\n")
        for (row in data["commands"] as List<*>) {
            val c = row as Map<*, *>
            val family = (c["family"] as String).uppercase()
            val id = c["id"] as String
            require(id.matches(Regex("[0-9A-Fa-f]{2,8}"))) { "id $id" }
            val name = "${family}_${id.uppercase()}"
            require(seen.add(name)) { "twice: $name" }
            out.appendLine("    const val $name: Int = 0x$id")
        }
        out.appendLine("}")
        val target = outputDir.get().asFile.resolve("$obj.kt")
        target.parentFile.mkdirs()
        target.writeText(out.toString())
    }
}

val generateDellCommandTables = tasks.register<GenerateCommandIds>("generateDellCommandTables") {
    commands = rootProject.layout.projectDirectory.file("../data/dell/commands.json")
    outputDir = layout.buildDirectory.dir("generated/dellCommands")
}

val generateFairbudsCommandTables = tasks.register<GenerateCommandIds>("generateFairbudsCommandTables") {
    commands = rootProject.layout.projectDirectory.file("../data/fairbuds/commands.json")
    outputDir = layout.buildDirectory.dir("generated/fairbudsCommands")
}

/** Writes a brand's wire constants, features, commands and models from data/<brand>/commands.json (written by tools/new_brand.py). */
abstract class GenerateBrandTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:Input
    abstract val brandClass: Property<String>

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val data = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        val b = brandClass.get()
        fun str(v: Any?) = "\"" + (v as String).replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""
        fun num(v: Any?) = (v as Number).toInt()
        @Suppress("UNCHECKED_CAST")
        val wire = (data["wire"] as Map<String, Any?>?) ?: emptyMap()
        @Suppress("UNCHECKED_CAST")
        val features = (data["features"] as Map<String, Any?>?) ?: emptyMap()
        @Suppress("UNCHECKED_CAST")
        val commands = (data["commands"] as List<Map<String, Any?>>?) ?: emptyList()
        @Suppress("UNCHECKED_CAST")
        val models = (data["models"] as List<Map<String, Any?>>?) ?: emptyList()
        val out = StringBuilder()
        out.appendLine("// Generated from data/${b.lowercase()}/commands.json by the generate${b}Tables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        out.appendLine("public object ${b}Wire {")
        for ((k, v) in wire) out.appendLine(if (v is String) "    public const val ${k.uppercase()}: String = ${str(v)}" else "    public const val ${k.uppercase()}: Int = ${num(v)}")
        for ((k, v) in features) out.appendLine("    public const val FEATURE_${k.uppercase()}: Int = ${num(v)}")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** One command: [get] is the read's number (or the only one), [set] the write's, [notification] the number the change is notified with. */")
        out.appendLine("public class ${b}Command(public val id: String, public val feature: Int, public val get: Int, public val set: Int?, public val notification: Int?)")
        out.appendLine()
        out.appendLine("public object ${b}Commands {")
        out.appendLine("    public val ALL: List<${b}Command> = listOf(")
        for (c in commands) {
            val f = c["feature"]
            val feature = if (f is String) num(features.getValue(f)) else num(f ?: 0)
            out.appendLine("        ${b}Command(${str(c["id"])}, $feature, ${num(c["command"])}, ${c["set"]?.let { num(it).toString() } ?: "null"}, ${c["notification"]?.let { num(it).toString() } ?: "null"}),")
        }
        out.appendLine("    )")
        for (c in commands) out.appendLine("    public const val ${(c["id"] as String).uppercase().replace(Regex("[^A-Z0-9]"), "_")}: String = ${str(c["id"])}")
        out.appendLine("}")
        out.appendLine()
        out.appendLine(
            "public class ${b}Model(public val name: String, public val names: List<String>, public val transport: String, public val chip: String, public val kind: String, " +
                "public val bleService: String = \"\", public val bleNotify: String = \"\", public val bleWrite: String = \"\")",
        )
        out.appendLine()
        out.appendLine("public object ${b}Models {")
        out.appendLine("    public val ALL: List<${b}Model> = listOf(")
        for (m in models) {
            @Suppress("UNCHECKED_CAST")
            val names = ((m["bluetooth_names"] as List<String>?) ?: listOf(m["name"] as String)).joinToString(", ", "listOf(", ")") { str(it) }
            val transport = m["transport"].let { if (it is List<*>) it.firstOrNull() as String? else it as String? } ?: ""
            @Suppress("UNCHECKED_CAST")
            val ble = m["ble"] as Map<String, Any?>?
            val bleArgs = if (ble != null) ", ${str(ble["service"])}, ${str(ble["notify"])}, ${str(ble["write"])}" else ""
            out.appendLine("        ${b}Model(${str(m["name"])}, $names, ${str(transport)}, ${str((m["chip"] as String?) ?: "")}, ${str((m["kind"] as String?) ?: "earbuds")}$bleArgs),")
        }
        out.appendLine("    )")
        out.appendLine()
        out.appendLine("    /** The product whose Bluetooth name is [name] (case and surrounding space do not count), or null. */")
        out.appendLine("    public fun fromName(name: String): ${b}Model? = ALL.firstOrNull { m -> m.names.any { it.equals(name.trim(), ignoreCase = true) } }")
        out.appendLine("}")
        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("${b}Tables.kt").writeText(out.toString())
    }
}

val generateYandexTables = tasks.register<GenerateBrandTables>("generateYandexTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/yandex/commands.json")
    brandClass = "Yandex"
    packageName = "io.github.omegadestroyer.pairfree.protocol.yandex"
    outputDir = layout.buildDirectory.dir("generated/yandex")
}

/** Beyerdynamic's live model IDs, controller options and EQ reference vectors. */
abstract class GenerateBeyerdynamicTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val devices: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commands: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun writeTables() {
        val json = JsonSlurper()
        val deviceData = json.parse(devices.get().asFile) as Map<*, *>
        val commandData = json.parse(commands.get().asFile) as Map<*, *>
        fun quote(value: Any?) = groovy.json.JsonOutput.toJson(value)
        fun list(values: Any?) = (values as? List<*>).orEmpty()
        fun strings(values: Any?) = list(values).joinToString(", ", transform = ::quote)
        fun presets(values: List<*>) = values.joinToString(", ") { entry ->
            val preset = entry as Map<*, *>
            val gains = list(preset["gains"]).joinToString(", ") { (it as Number).toDouble().toString() }
            "BeyerPreset(${preset["id"]}, ${quote(preset["name"])}, listOf($gains))"
        }
        val result = buildString {
            appendLine("// Generated from data/beyerdynamic by generateBeyerdynamicTables.")
            appendLine("package io.github.omegadestroyer.pairfree.protocol.beyerdynamic")
            appendLine()
            appendLine("import io.github.omegadestroyer.pairfree.protocol.Form")
            appendLine()
            for ((objectName, key) in listOf("BeyerUuid" to "uuids", "BeyerCmd" to "commands")) {
                appendLine("internal object $objectName {")
                (commandData[key] as Map<*, *>).forEach { (name, value) ->
                    appendLine("    const val $name = ${if (value is String) quote(value) else value}")
                }
                appendLine("}")
                appendLine()
            }
            val models = list(deviceData["products"])
            for ((index, entry) in models.withIndex()) {
                val row = entry as Map<*, *>
                val gates = (row["gates"] as? Map<*, *>).orEmpty().entries.joinToString(", ") { (key, value) -> "${quote(key)} to $value" }
                appendLine("private fun product$index() = BeyerProduct(")
                appendLine("    ${row["id"]}, ${quote(row["name"])}, BeyerRoute.${row["route"]}, Form.${row["form"]}, listOf(${strings(row["aliases"])}),")
                appendLine("    gates = mapOf($gates), hz = listOf(${list(row["hz"]).joinToString(", ")}), step = ${(row["step"] as? Number)?.toDouble() ?: 1.0}, range = ${row["range"] ?: 6},")
                appendLine("    eq = BeyerEqFormat.${row["eq"] ?: "BYTE"}, keys = BeyerKeys.${row["keys"] ?: "NONE"}, features = setOf(${strings(row["features"])}),")
                appendLine("    presets = listOf(${presets(list(row["presets"]) + list(row["presetsExtra"]))}),")
                appendLine("    presetsV3 = listOf(${presets(list(row["presetsV3"]))}),")
                appendLine("    timers = listOf(${list(row["timers"]).joinToString(", ")}),")
                val gestures = (row["gestureActions"] as? Map<*, *>).orEmpty().entries.joinToString(", ") { (key, values) ->
                    "$key to listOf(${list(values).joinToString(", ")})"
                }
                appendLine("    gestureActions = mapOf($gestures),")
                appendLine(")")
            }
            appendLine("internal val BEYER_PRODUCTS: List<BeyerProduct> = listOf(${models.indices.joinToString(", ") { "product$it()" }})")
        }
        val target = outputDir.get().asFile.resolve("io/github/omegadestroyer/pairfree/protocol/beyerdynamic/BeyerTables.kt")
        target.parentFile.mkdirs()
        target.writeText(result)
    }
}

val generateBeyerdynamicTables = tasks.register<GenerateBeyerdynamicTables>("generateBeyerdynamicTables") {
    devices = rootProject.layout.projectDirectory.file("../data/beyerdynamic/devices.json")
    commands = rootProject.layout.projectDirectory.file("../data/beyerdynamic/commands.json")
    outputDir = layout.buildDirectory.dir("generated/beyerdynamic")
}

/** Teufel's commands, wire constants and model table from data/teufel/commands.json. */
abstract class GenerateTeufelTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun writeTables() {
        val data = JsonSlurper().parse(commandsJson.get().asFile) as Map<*, *>
        fun quote(value: Any?) = groovy.json.JsonOutput.toJson(value)
        fun list(values: Any?) = (values as? List<*>).orEmpty()
        fun num(value: Any?): String = when (value) {
            is Number -> if (value.toDouble() == Math.rint(value.toDouble()) && Math.abs(value.toDouble()) < 9e15) value.toLong().toString() else value.toDouble().toString()
            else -> "0"
        }
        fun float(value: Any?): String = (value as? Number)?.toFloat()?.let { if (it == it.toLong().toFloat()) "${it.toLong()}.0f" else "${it}f" } ?: "0.0f"
        fun double(value: Any?): String = (value as? Number)?.toDouble()?.let { if (it == it.toLong().toDouble()) "${it.toLong()}.0" else it.toString() } ?: "0.0"
        val out = StringBuilder()
        out.appendLine("// Generated from data/teufel/commands.json by the generateTeufelTables task. Do not edit.")
        out.appendLine("package io.github.omegadestroyer.pairfree.protocol.teufel")
        out.appendLine()
        out.appendLine("import io.github.omegadestroyer.pairfree.protocol.Form")
        out.appendLine()
        out.appendLine("public object TeufelWire {")
        (data["wire"] as Map<*, *>).forEach { (k, v) ->
            if (v is String) out.appendLine("    public const val $k: String = ${quote(v)}")
            else out.appendLine("    public const val $k: Int = ${num(v)}")
        }
        out.appendLine("}")
        out.appendLine()
        out.appendLine("public object TeufelCommands {")
        list(data["commands"]).forEach { entry ->
            val c = entry as Map<*, *>
            out.appendLine("    public const val ${c["const"]}: Int = ${num(c["value"])}")
        }
        out.appendLine("}")
        out.appendLine()
        out.appendLine("public data class TeufelPadPoint(public val name: String, public val x: Float, public val y: Float)")
        out.appendLine("public data class TeufelExtraBand(public val gainDb: Double, public val hz: Int, public val q: Double)")
        out.appendLine("public data class TeufelPadSpec(")
        out.appendLine("    public val baseDb: Double, public val bassMin: Int, public val bassMax: Int, public val piecewiseBass: Boolean,")
        out.appendLine("    public val midMax: Int, public val trebleMin: Int, public val trebleMax: Int,")
        out.appendLine("    public val independent: Boolean, public val headroom: Boolean, public val negativeHeadroom: Boolean,")
        out.appendLine("    public val extras: List<TeufelExtraBand>,")
        out.appendLine(")")
        out.appendLine("public data class TeufelBandTuning(public val gainDb: Double, public val q: Double, public val hz: Int)")
        out.appendLine("public data class TeufelP2Preset(public val name: String, public val gains: List<Double>)")
        out.appendLine("public data class TeufelModel(")
        out.appendLine("    public val name: String,")
        out.appendLine("    public val names: List<String>,")
        out.appendLine("    public val family: TeufelFamily,")
        out.appendLine("    public val form: Form,")
        out.appendLine("    public val built: Boolean,")
        out.appendLine("    public val features: Set<TeufelFeature>,")
        out.appendLine("    public val colours: List<Int>,")
        out.appendLine("    public val transport: String,")
        out.appendLine("    public val pad: TeufelPadSpec?,")
        out.appendLine("    public val tuning: List<TeufelBandTuning>,")
        out.appendLine("    public val customGroup: Int,")
        out.appendLine("    public val p2Presets: List<TeufelP2Preset>,")
        out.appendLine("    public val batteryTable: TeufelBatteryTable,")
        out.appendLine(")")
        out.appendLine()
        out.appendLine("public object TeufelTables {")
        val tables = data["tables"] as Map<*, *>
        val autoOff = list(tables["AUTO_OFF"]).joinToString(", ") { entry ->
            val pair = entry as List<*>
            "Pair(${quote(pair[0])}, ${num(pair[1])})"
        }
        out.appendLine("    public val AUTO_OFF: List<Pair<String, Int>> = listOf($autoOff)")
        val points = list(tables["PAD_POINTS"]).joinToString(", ") { entry ->
            val p = entry as List<*>
            "TeufelPadPoint(${quote(p[0])}, ${float(p[1])}, ${float(p[2])})"
        }
        out.appendLine("    public val PAD_POINTS: List<TeufelPadPoint> = listOf($points)")
        tables.forEach { (name, value) ->
            if (name == "AUTO_OFF" || name == "PAD_POINTS") return@forEach
            val entries = (value as Map<*, *>).entries.joinToString(", ") { (option, code) -> "${num(code)} to ${quote(option)}" }
            out.appendLine("    public val $name: Map<Int, String> = mapOf($entries)")
        }
        val colours = list(data["colours"]).joinToString(", ") { entry ->
            val c = entry as Map<*, *>
            "${num(c["id"])} to ${quote("c" + num(c["id"]))}"
        }
        out.appendLine("    public val COLOUR_OPTIONS: Map<Int, String> = mapOf($colours)")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("public object TeufelModels {")
        out.appendLine("    public val ALL: List<TeufelModel> = listOf(")
        list(data["models"]).forEach { entry ->
            val m = entry as Map<*, *>
            val names = list(m["names"]).joinToString(", ", "listOf(", ")") { quote(it) }
            val features = list(m["features"]).joinToString(", ", "setOf(", ")") { "TeufelFeature.$it" }
            val cols = list(m["colours"]).joinToString(", ", "listOf(", ")") { num(it) }
            val pad = m["pad"] as? Map<*, *>
            val padText = if (pad == null) "null" else {
                val extras = list(pad["extras"]).joinToString(", ", "listOf(", ")") { e ->
                    val x = e as Map<*, *>
                    "TeufelExtraBand(${double(x["gainDb"])}, ${num(x["hz"])}, ${double(x["q"])})"
                }
                "TeufelPadSpec(${double(pad["baseDb"])}, ${num(pad["bassMin"])}, ${num(pad["bassMax"])}, ${pad["piecewiseBass"]}, " +
                    "${num(pad["midMax"])}, ${num(pad["trebleMin"])}, ${num(pad["trebleMax"])}, ${pad["independent"]}, ${pad["headroom"]}, ${pad["negativeHeadroom"]}, $extras)"
            }
            val tuning = list(m["tuning"]).joinToString(", ", "listOf(", ")") { e ->
                val x = e as Map<*, *>
                "TeufelBandTuning(${double(x["gainDb"])}, ${double(x["q"])}, ${num(x["hz"])})"
            }
            val presets = (m["p2Presets"] as? Map<*, *>)?.entries?.joinToString(", ", "listOf(", ")") { (name, gains) ->
                val g = list(gains).joinToString(", ") { double(it) }
                "TeufelP2Preset(${quote(name)}, listOf($g))"
            } ?: "emptyList()"
            out.appendLine("        TeufelModel(${quote(m["name"])}, $names, TeufelFamily.${(m["family"] as String).uppercase()}, Form.${m["form"]}, ${m["built"]}, $features, $cols, ${quote(m["transport"])}, $padText, $tuning, ${num(m["customGroup"] ?: 0)}, $presets, TeufelBatteryTable.${m["batteryTable"] ?: "DEFAULT"}),")
        }
        out.appendLine("    )")
        out.appendLine()
        out.appendLine("    /** The product whose Bluetooth name is [name] (case and surrounding space do not count), or null. */")
        out.appendLine("    public fun fromName(name: String): TeufelModel? = ALL.firstOrNull { m -> m.names.any { it.equals(name.trim(), ignoreCase = true) } }")
        out.appendLine("}")
        val dir = outputDir.get().asFile.resolve("io/github/omegadestroyer/pairfree/protocol/teufel")
        dir.mkdirs()
        dir.resolve("TeufelTables.kt").writeText(out.toString())
    }
}

val generateTeufelTables = tasks.register<GenerateTeufelTables>("generateTeufelTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/teufel/commands.json")
    outputDir = layout.buildDirectory.dir("generated/teufel")
}

/** Motorola's MIPP PDU constants, features, opcodes, value tables and model table from data/motorola/commands.json. */
abstract class GenerateMotorolaTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun writeTables() {
        val data = JsonSlurper().parse(commandsJson.get().asFile) as Map<*, *>
        fun quote(value: Any?) = groovy.json.JsonOutput.toJson(value)
        fun list(values: Any?) = (values as? List<*>).orEmpty()
        fun int(value: Any?): String = (value as Number).toInt().toString()
        fun isFloat(value: Any?): Boolean = value is Double || value is Float || value is java.math.BigDecimal ||
            (value is Number && value.toDouble() != Math.rint(value.toDouble()))
        fun double(value: Any?): String = (value as? Number)?.toDouble()?.let { if (it == it.toLong().toDouble()) "${it.toLong()}.0" else it.toString() } ?: "0.0"
        val out = StringBuilder()
        out.appendLine("// Generated from data/motorola/commands.json by the generateMotorolaTables task. Do not edit.")
        out.appendLine("package io.github.omegadestroyer.pairfree.protocol.motorola")
        out.appendLine()
        out.appendLine("public object MotorolaWire {")
        (data["wire"] as Map<*, *>).forEach { (k, v) ->
            when {
                v is String -> out.appendLine("    public const val $k: String = ${quote(v)}")
                isFloat(v) -> out.appendLine("    public const val $k: Double = ${double(v)}")
                else -> out.appendLine("    public const val $k: Int = ${int(v)}")
            }
        }
        out.appendLine("}")
        out.appendLine()
        out.appendLine("public object MotorolaFeatures {")
        (data["features"] as Map<*, *>).forEach { (k, v) ->
            out.appendLine("    public const val $k: Int = ${int(v)}")
        }
        out.appendLine("}")
        out.appendLine()
        out.appendLine("public object MotorolaCommands {")
        list(data["commands"]).forEach { entry ->
            val c = entry as Map<*, *>
            out.appendLine("    public const val ${c["const"]}: Int = ${int(c["value"])}")
        }
        out.appendLine("}")
        out.appendLine()
        out.appendLine("public object MotorolaTables {")
        val tables = data["tables"] as Map<*, *>
        fun intList(values: Any?): String = list(values).joinToString(", ") { int(it) }
        fun intMap(values: Any?): String = (values as Map<*, *>).entries.joinToString(", ") { (option, code) -> "${quote(option)} to ${int(code)}" }
        fun stringMap(values: Any?): String = (values as Map<*, *>).entries.joinToString(", ") { (code, option) -> "${(code as String).toInt()} to ${quote(option)}" }
        fun pairMap(values: Any?): String = (values as Map<*, *>).entries.joinToString(", ") { (name, pair) -> "${quote(name)} to listOf(${intList(pair)})" }
        out.appendLine("    public val GESTURE_ACTIONS: Map<String, Int> = mapOf(${intMap(tables["GESTURE_ACTIONS"])})")
        out.appendLine("    public val GESTURE_ACTION_NAMES: Map<Int, String> = mapOf(${stringMap(tables["GESTURE_ACTION_NAMES"])})")
        out.appendLine("    public val EQ_PRESET_IDS: Map<String, Int> = mapOf(${intMap(tables["EQ_PRESET_IDS"])})")
        out.appendLine("    public val EQ_PRESET_NAMES: Map<Int, String> = mapOf(${stringMap(tables["EQ_PRESET_NAMES"])})")
        out.appendLine("    public val EQ_5_BAND_HZ: List<Int> = listOf(${intList(tables["EQ_5_BAND_HZ"])})")
        out.appendLine("    public val EQ_10_BAND_HZ: List<Int> = listOf(${intList(tables["EQ_10_BAND_HZ"])})")
        out.appendLine("    public val ANC_PAIRS: Map<String, List<Int>> = mapOf(${pairMap(tables["ANC_PAIRS"])})")
        out.appendLine("    public val SPATIAL_PAIRS: Map<String, List<Int>> = mapOf(${pairMap(tables["SPATIAL_PAIRS"])})")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("public data class MotorolaModel(")
        out.appendLine("    public val name: String,")
        out.appendLine("    public val names: List<String>,")
        out.appendLine("    public val productId: String,")
        out.appendLine("    public val internalName: String,")
        out.appendLine("    public val deviceType: Int,")
        out.appendLine("    public val features: Set<Int>,")
        out.appendLine("    public val gestureVariant: Int,")
        out.appendLine("    public val gestureTypes: List<Int>,")
        out.appendLine("    public val callControlActions: List<Int>,")
        out.appendLine("    public val noneSupported: Boolean,")
        out.appendLine("    public val fiveBand: Boolean,")
        out.appendLine("    public val colourId: Int,")
        out.appendLine("    public val transport: String,")
        out.appendLine("    public val tested: Boolean,")
        out.appendLine(")")
        out.appendLine()
        out.appendLine("public object MotorolaModels {")
        out.appendLine("    public val ALL: List<MotorolaModel> = listOf(")
        list(data["models"]).forEach { entry ->
            val m = entry as Map<*, *>
            val names = list(m["names"]).joinToString(", ", "listOf(", ")") { quote(it) }
            val features = list(m["features"]).joinToString(", ", "setOf(", ")") { int(it) }
            val types = list(m["gesture_types"]).joinToString(", ", "listOf(", ")") { int(it) }
            val calls = list(m["call_control_actions"]).joinToString(", ", "listOf(", ")") { int(it) }
            out.appendLine("        MotorolaModel(${quote(m["name"])}, $names, ${quote(m["product_id"])}, ${quote(m["internal_name"])}, ${int(m["device_type"])}, $features, ${int(m["gesture_variant"])}, $types, $calls, ${m["none_supported"]}, ${m["five_band"]}, ${int(m["colour_id"])}, ${quote(m["transport"])}, ${m["tested"]}),")
        }
        out.appendLine("    )")
        out.appendLine()
        out.appendLine("    /** The product whose Bluetooth name is [name] (case and surrounding space do not count), or null. */")
        out.appendLine("    public fun fromName(name: String): MotorolaModel? = ALL.firstOrNull { m -> m.names.any { it.equals(name.trim(), ignoreCase = true) } }")
        out.appendLine()
        out.appendLine("    /** The product with product id [productId] (for example XT2645-1), or null. */")
        out.appendLine("    public fun fromProductId(productId: String): MotorolaModel? = ALL.firstOrNull { it.productId == productId.trim() }")
        out.appendLine("}")
        val dir = outputDir.get().asFile.resolve("io/github/omegadestroyer/pairfree/protocol/motorola")
        dir.mkdirs()
        dir.resolve("MotorolaTables.kt").writeText(out.toString())
    }
}

val generateMotorolaTables = tasks.register<GenerateMotorolaTables>("generateMotorolaTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/motorola/commands.json")
    outputDir = layout.buildDirectory.dir("generated/motorola")
}

/** KZ's wire constants, the 200 commands of its two bundled protocol families (JieLi RCSP and Qualcomm GAIA), its value tables and its two models. */
abstract class GenerateKzTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val data = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        fun quote(value: Any?) = groovy.json.JsonOutput.toJson(value)
        fun str(value: Any?) = quote(value)
        fun num(value: Any?) = (value as Number).toInt()
        fun intList(values: Any?) = (values as List<*>).joinToString(", ", "listOf(", ")") { num(it).toString() }
        fun stringList(values: Any?) = (values as List<*>).joinToString(", ", "listOf(", ")") { str(it) }
        fun intMap(values: Any?): String {
            val entries = (values as Map<*, *>).entries.sortedBy { (it.key as String).toInt() }
            return entries.joinToString(", ", "mapOf(", ")") { (k, v) -> "${(k as String).toInt()} to ${str(v)}" }
        }
        val out = StringBuilder()
        out.appendLine("// Generated from data/kz/commands.json by the generateKzTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        out.appendLine("public object KzWire {")
        @Suppress("UNCHECKED_CAST")
        for ((k, v) in (data["wire"] as Map<String, Any?>)) {
            when (v) {
                is String -> out.appendLine("    public const val ${k.uppercase()}: String = ${str(v)}")
                is Number -> {
                    val n = v.toLong()
                    if (n > Int.MAX_VALUE) out.appendLine("    public const val ${k.uppercase()}: Long = ${n}L")
                    else out.appendLine("    public const val ${k.uppercase()}: Int = ${n.toInt()}")
                }
            }
        }
        out.appendLine("}")
        out.appendLine()
        out.appendLine("public object KzCommands {")
        @Suppress("UNCHECKED_CAST")
        for (c in (data["commands"] as List<Map<String, Any?>>)) {
            out.appendLine("    public const val ${c["const"]}: Int = ${num(c["value"])}")
        }
        out.appendLine("}")
        out.appendLine()
        out.appendLine("public object KzTables {")
        @Suppress("UNCHECKED_CAST")
        val tables = data["tables"] as Map<String, Any?>
        for ((k, v) in tables) {
            when (v) {
                is List<*> -> {
                    if (v.isNotEmpty() && v[0] is List<*>) {
                        out.appendLine("    public val ${k}: List<List<Int>> = listOf(${v.joinToString(", ") { intList(it) }})")
                    } else if (v.isNotEmpty() && v[0] is String) {
                        out.appendLine("    public val ${k}: List<String> = ${stringList(v)}")
                    } else if (v.isNotEmpty() && v[0] is Number) {
                        out.appendLine("    public val ${k}: List<Int> = ${intList(v)}")
                    }
                }
                is Map<*, *> -> out.appendLine("    public val ${k}: Map<Int, String> = ${intMap(v)}")
                is String -> out.appendLine("    public val ${k}: String = ${str(v)}")
                is Number -> out.appendLine("    public val ${k}: Int = ${num(v)}")
            }
        }
        out.appendLine("}")
        out.appendLine()
        out.appendLine("public class KzModel(")
        out.appendLine("    public val name: String,")
        out.appendLine("    public val names: List<String>,")
        out.appendLine("    public val transport: List<String>,")
        out.appendLine("    public val chip: String,")
        out.appendLine("    public val kind: String,")
        out.appendLine("    public val protocols: List<String>,")
        out.appendLine("    public val tested: Boolean,")
        out.appendLine(")")
        out.appendLine()
        out.appendLine("public object KzModels {")
        out.appendLine("    public val ALL: List<KzModel> = listOf(")
        @Suppress("UNCHECKED_CAST")
        for (m in (data["models"] as List<Map<String, Any?>>)) {
            out.appendLine("        KzModel(${str(m["name"])}, ${stringList(m["names"])}, ${stringList(m["transport"])}, ${str(m["chip"])}, ${str(m["kind"])}, ${stringList(m["protocols"])}, ${m["tested"]}),")
        }
        out.appendLine("    )")
        out.appendLine()
        out.appendLine("    /** The product whose Bluetooth name is [name] (case and surrounding space do not count), or null. */")
        out.appendLine("    public fun fromName(name: String): KzModel? = ALL.firstOrNull { m -> m.names.any { it.equals(name.trim(), ignoreCase = true) } }")
        out.appendLine("}")
        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("KzTables.kt").writeText(out.toString())
    }
}

val generateKzTables = tasks.register<GenerateKzTables>("generateKzTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/kz/commands.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.kz"
    outputDir = layout.buildDirectory.dir("generated/kz")
}

val generateXiaomiTables = tasks.register<GenerateBrandTables>("generateXiaomiTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/xiaomi/commands.json")
    brandClass = "Xiaomi"
    packageName = "io.github.omegadestroyer.pairfree.protocol.xiaomi"
    outputDir = layout.buildDirectory.dir("generated/xiaomi")
}

/** Xiaomi's per-product function table (data/xiaomi/products.json): which functions each product has, with the gesture actions, levels, effects and scenes it offers. */
abstract class GenerateXiaomiProductTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val productsJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val data = JsonSlurper().parse(productsJson.get().asFile) as Map<String, Any?>
        fun str(value: Any?) = "\"" + (value as String).replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""
        val out = StringBuilder()
        out.appendLine("// Generated from data/xiaomi/products.json by the generateXiaomiProductTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        out.appendLine("/** One product: the ids its earbuds report (item 3 of the target info) and, per function id of the app, the lists the app's server gave for it. */")
        out.appendLine("public class XiaomiProduct(public val name: String, public val vendor: Int, public val product: Int, public val funcs: Map<Int, Map<String, List<Int>>>)")
        out.appendLine()
        out.appendLine("public object XiaomiProducts {")
        out.appendLine("    public val ALL: List<XiaomiProduct> = listOf(")
        @Suppress("UNCHECKED_CAST")
        for (p in (data["products"] as List<Map<String, Any?>>)) {
            val funcs = (p["funcs"] as Map<String, Map<String, List<Number>>>).entries.joinToString(", ", "mapOf(", ")") { (id, facts) ->
                "${id.toInt()} to " + if (facts.isEmpty()) "emptyMap()" else facts.entries.joinToString(", ", "mapOf(", ")") { (k, v) ->
                    "${str(k)} to " + v.joinToString(", ", "listOf(", ")") { it.toInt().toString() }
                }
            }
            out.appendLine("        XiaomiProduct(${str(p["name"])}, ${(p["vendor"] as Number).toInt()}, ${(p["product"] as Number).toInt()}, $funcs),")
        }
        out.appendLine("    )")
        out.appendLine()
        out.appendLine("    private fun key(name: String) = name.lowercase().filter { it.isLetterOrDigit() }")
        out.appendLine()
        out.appendLine("    public fun byIds(vendor: Int, product: Int): XiaomiProduct? = ALL.firstOrNull { it.vendor == vendor && it.product == product }")
        out.appendLine()
        out.appendLine("    public fun byName(name: String): XiaomiProduct? = ALL.firstOrNull { key(it.name) == key(name) }")
        out.appendLine("}")
        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("XiaomiProducts.kt").writeText(out.toString())
    }
}

val generateXiaomiProductTables = tasks.register<GenerateXiaomiProductTables>("generateXiaomiProductTables") {
    productsJson = rootProject.layout.projectDirectory.file("../data/xiaomi/products.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.xiaomi"
    outputDir = layout.buildDirectory.dir("generated/xiaomiProducts")
}

/** TOZO's wire constants, its command ids, value tables and the 214 marks of the app's function table. */
abstract class GenerateTozoTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val data = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        fun quote(value: Any?) = groovy.json.JsonOutput.toJson(value)
        fun str(value: Any?) = quote(value)
        fun num(value: Any?) = (value as Number).toInt()
        fun intList(values: Any?) = (values as List<*>).joinToString(", ", "listOf(", ")") { num(it).toString() }
        fun stringList(values: Any?) = (values as List<*>).joinToString(", ", "listOf(", ")") { str(it) }
        fun intMap(values: Any?): String {
            val entries = (values as Map<*, *>).entries.sortedBy { (it.key as String).toInt() }
            return entries.joinToString(", ", "mapOf(", ")") { (k, v) -> "${(k as String).toInt()} to ${str(v)}" }
        }
        val out = StringBuilder()
        out.appendLine("// Generated from data/tozo/commands.json by the generateTozoTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        out.appendLine("public object TozoWire {")
        @Suppress("UNCHECKED_CAST")
        for ((k, v) in (data["wire"] as Map<String, Any?>)) {
            when (v) {
                is String -> out.appendLine("    public const val ${k.uppercase()}: String = ${str(v)}")
                is Number -> {
                    val n = v.toLong()
                    if (n > Int.MAX_VALUE) out.appendLine("    public const val ${k.uppercase()}: Long = ${n}L")
                    else out.appendLine("    public const val ${k.uppercase()}: Int = ${n.toInt()}")
                }
            }
        }
        out.appendLine("}")
        out.appendLine()
        out.appendLine("public object TozoCommands {")
        @Suppress("UNCHECKED_CAST")
        for (c in (data["commands"] as List<Map<String, Any?>>)) {
            out.appendLine("    public const val ${c["const"]}: Int = ${num(c["value"])}")
        }
        out.appendLine("}")
        out.appendLine()
        out.appendLine("public object TozoTables {")
        @Suppress("UNCHECKED_CAST")
        val tables = data["tables"] as Map<String, Any?>
        for ((k, v) in tables) {
            when (v) {
                is List<*> -> {
                    if (v.isNotEmpty() && v[0] is List<*>) {
                        out.appendLine("    public val ${k}: List<List<Int>> = listOf(${v.joinToString(", ") { intList(it) }})")
                    } else if (v.isNotEmpty() && v[0] is String) {
                        out.appendLine("    public val ${k}: List<String> = ${stringList(v)}")
                    } else if (v.isNotEmpty() && v[0] is Number) {
                        out.appendLine("    public val ${k}: List<Int> = ${intList(v)}")
                    }
                }
                is Map<*, *> -> out.appendLine("    public val ${k}: Map<Int, String> = ${intMap(v)}")
                is String -> out.appendLine("    public val ${k}: String = ${str(v)}")
                is Number -> out.appendLine("    public val ${k}: Int = ${num(v)}")
            }
        }
        out.appendLine("}")
        out.appendLine()
        out.appendLine("public class TozoModel(")
        out.appendLine("    public val mark: String,")
        out.appendLine("    public val name: String,")
        out.appendLine("    public val names: List<String>,")
        out.appendLine("    public val kind: String,")
        out.appendLine("    public val chip: String,")
        out.appendLine("    public val stack: String,")
        out.appendLine("    public val touch: Int,")
        out.appendLine("    public val features: Set<String>,")
        out.appendLine("    /** The wallpapers a charging case holds, chosen by number from 1 (the app's list of the case, or its twelve pictures); 0 for the others. */")
        out.appendLine("    public val wallpapers: Int = 0,")
        out.appendLine(")")
        out.appendLine()
        out.appendLine("public object TozoModels {")
        out.appendLine("    public val ALL: List<TozoModel> = listOf(")
        @Suppress("UNCHECKED_CAST")
        for (m in (data["models"] as List<Map<String, Any?>>)) {
            out.appendLine("        TozoModel(${str(m["mark"])}, ${str(m["name"])}, ${stringList(m["names"])}, ${str(m["kind"])}, ${str(m["chip"])}, ${str(m["stack"])}, ${num(m["touch"])}, setOf(${(m["features"] as List<*>).joinToString(", ") { str(it) }}), ${num(m["wallpapers"] ?: 0)}),")
        }
        out.appendLine("    )")
        out.appendLine()
        out.appendLine("    /** The product of the app's function table whose mark (the id its Bluetooth advert carries) is [mark], or null. */")
        out.appendLine("    public fun fromMark(mark: String): TozoModel? = ALL.firstOrNull { it.mark.equals(mark.trim(), ignoreCase = true) }")
        out.appendLine()
        out.appendLine("    /** The product whose Bluetooth name is [name] (case and surrounding space do not count), or null. */")
        out.appendLine("    public fun fromName(name: String): TozoModel? = ALL.firstOrNull { m -> m.names.any { it.equals(name.trim(), ignoreCase = true) } }")
        out.appendLine("}")
        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("TozoTables.kt").writeText(out.toString())
    }
}

val generateTozoTables = tasks.register<GenerateTozoTables>("generateTozoTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/tozo/commands.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.tozo"
    outputDir = layout.buildDirectory.dir("generated/tozo")
}

/** Writes Walker's services, frame constants, command ids and products from data/walkers/commands.json. */
abstract class GenerateWalkersTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val data = JsonSlurper().parse(commandsJson.get().asFile, "UTF-8") as Map<String, Any?>
        fun str(v: Any?) = "\"" + (v as String).replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""
        fun list(v: Any?) = ((v as List<*>?) ?: emptyList<Any?>()).joinToString(", ", "listOf(", ")") { str(it) }
        @Suppress("UNCHECKED_CAST")
        val wire = data.getValue("wire") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val commands = data.getValue("commands") as List<Map<String, Any?>>
        @Suppress("UNCHECKED_CAST")
        val models = data.getValue("models") as List<Map<String, Any?>>

        val out = StringBuilder()
        out.appendLine("// Generated from data/walkers/commands.json by the generateWalkersTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        out.appendLine("/** The services and frame constants (data/walkers/commands.json). */")
        out.appendLine("public object WalkersWire {")
        for ((k, v) in wire) out.appendLine(if (v is String) "    public const val ${k.uppercase()}: String = ${str(v)}" else "    public const val ${k.uppercase()}: Int = ${(v as Number).toInt()}")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** Every command id of the app, per protocol family (`<FAMILY>_<ID>`). */")
        out.appendLine("public object WalkersCommands {")
        val seen = mutableSetOf<String>()
        for (c in commands) {
            val id = c["id"] as String
            require(id.matches(Regex("[0-9A-F]{2,4}"))) { "id $id" }
            val name = "${(c["family"] as String).uppercase()}_$id"
            require(seen.add(name)) { "twice: $name" }
            out.appendLine("    public const val $name: Int = 0x$id")
        }
        out.appendLine("}")
        out.appendLine()
        @Suppress("UNCHECKED_CAST")
        val eq = data.getValue("eq") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val presets = eq.getValue("presets") as List<Map<String, Any?>>
        fun ints(v: Any?) = (v as List<*>).joinToString(", ", "listOf(", ")") { (it as Number).toInt().toString() }
        out.appendLine("/** The Disrupter's equalizer as the app shows it: its ten bands, ranges and the presets of the app's bundled defaults. */")
        out.appendLine("public object WalkersEqTable {")
        out.appendLine("    public val BANDS_HZ: List<Int> = ${ints(eq["bands_hz"])}")
        out.appendLine("    public const val RANGE_DB: Int = ${(eq["range_db"] as Number).toInt()}")
        out.appendLine("    public const val PREAMP_MIN_DB: Int = ${(eq["preamp_min_db"] as Number).toInt()}")
        out.appendLine("    public const val PREAMP_MAX_DB: Int = ${(eq["preamp_max_db"] as Number).toInt()}")
        out.appendLine("    /** The presets by name: gains in dB per band. Each applies a preamp of 0. */")
        out.appendLine("    public val PRESETS: Map<String, List<Int>> = mapOf(")
        for (p in presets) out.appendLine("        ${str(p["name"])} to ${ints(p["gains"])},")
        out.appendLine("    )")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** The protocol family a product speaks. */")
        out.appendLine("public enum class WalkersFamily { MUFF, WALKIE, GAIA, AUDIOWISE, BLUETRUM }")
        out.appendLine()
        out.appendLine("/**")
        out.appendLine(" * One product. [classicNames] and [leNames] are what the app matches; [guesses] are spellings its tutorials use. [volumeMax] is the top of the")
        out.appendLine(" * ambient volume slider (null where the muff itself says), [balance] that the app has an Ear Balance for it, [percentBattery] that its battery is")
        out.appendLine(" * already a percentage.")
        out.appendLine(" */")
        out.appendLine("public class WalkersModel(")
        out.appendLine("    public val id: String,")
        out.appendLine("    public val name: String,")
        out.appendLine("    public val family: WalkersFamily,")
        out.appendLine("    public val classicNames: List<String>,")
        out.appendLine("    public val leNames: List<String>,")
        out.appendLine("    public val guesses: List<String>,")
        out.appendLine("    public val volumeMax: Int?,")
        out.appendLine("    public val balance: Boolean,")
        out.appendLine("    public val listeningHiddenInApp: Boolean,")
        out.appendLine("    public val percentBattery: Boolean,")
        out.appendLine(")")
        out.appendLine()
        out.appendLine("public object WalkersModels {")
        out.appendLine("    public val ALL: List<WalkersModel> = listOf(")
        for (m in models) {
            val volume = (m["volume_max"] as Number?)?.toInt()?.toString() ?: "null"
            out.appendLine(
                "        WalkersModel(${str(m["id"])}, ${str(m["name"])}, WalkersFamily.${(m["family"] as String).uppercase()}, ${list(m["classic_names"])}, ${list(m["le_names"])}, ${list(m["guesses"])}, " +
                    "$volume, ${m["balance"] == true}, ${m["listening_hidden_in_app"] == true}, ${m["battery"] == "percent"}),",
            )
        }
        out.appendLine("    )")
        out.appendLine()
        out.appendLine("    /** The product of this Bluetooth name (classic, LE or a tutorial's spelling; case and surrounding space do not count), or null. */")
        out.appendLine("    public fun fromName(name: String): WalkersModel? {")
        out.appendLine("        val n = name.trim()")
        out.appendLine("        return ALL.firstOrNull { m -> (m.classicNames + m.leNames).any { it.equals(n, ignoreCase = true) } }")
        out.appendLine("            ?: ALL.firstOrNull { m -> m.guesses.any { it.equals(n, ignoreCase = true) } }")
        out.appendLine("    }")
        out.appendLine("}")
        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("WalkersTables.kt").writeText(out.toString())
    }
}

val generateWalkersTables = tasks.register<GenerateWalkersTables>("generateWalkersTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/walkers/commands.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.walkers"
    outputDir = layout.buildDirectory.dir("generated/walkers")
}

/**
 * Writes EPOS' wire constants, command keys, never-send list and product table from data/epos/commands.json (read from EPOS Connect 2.5.0).
 * A command key is module shl 24 or submodule shl 16 or command, so a session builds the header from it.
 */
abstract class GenerateEposTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val data = JsonSlurper().parse(commandsJson.get().asFile, "UTF-8") as Map<String, Any?>
        fun str(v: Any?) = "\"" + (v as String).replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""
        fun list(v: Any?) = ((v as List<*>?) ?: emptyList<Any?>()).joinToString(", ", "listOf(", ")") { str(it) }
        @Suppress("UNCHECKED_CAST")
        val wire = data.getValue("wire") as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val commands = data.getValue("commands") as List<Map<String, Any?>>
        @Suppress("UNCHECKED_CAST")
        val models = data.getValue("models") as List<Map<String, Any?>>

        fun constant(name: String) = name.replace(Regex("([a-z0-9])([A-Z])"), "$1_$2").replace(Regex("([A-Z]+)([A-Z][a-z])"), "$1_$2").uppercase()
        fun hex(v: Any?) = (v as String).toInt(16)
        fun key(c: Map<String, Any?>): Long = (hex(c["module"]).toLong() shl 24) or ((c["submodule"]?.let { hex(it) } ?: 0).toLong() shl 16) or hex(c["command"]).toLong()

        val out = StringBuilder()
        out.appendLine("// Generated from data/epos/commands.json by the generateEposTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        out.appendLine("/** The serial service and framing bytes (data/epos/commands.json). */")
        out.appendLine("public object EposWire {")
        for ((k, v) in wire) out.appendLine(if (v is String) "    public const val ${k.uppercase()}: String = ${str(v)}" else "    public const val ${k.uppercase()}: Int = ${(v as Number).toInt()}")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** Every command the app names that PairFree may look at, as a key: module shl 24, submodule shl 16, command. */")
        out.appendLine("public object EposCommands {")
        for (c in commands) if (c["module"] != null && c["never_send"] != true) out.appendLine("    public const val ${constant(c["name"] as String)}: Int = ${key(c)}")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** Commands PairFree never sends: factory reset, pairing list changes, firmware update and debug writes. */")
        out.appendLine("public object EposNeverSend {")
        out.appendLine("    public val KEYS: Set<Int> = setOf(")
        for (c in commands) if (c["module"] != null && c["never_send"] == true) out.appendLine("        ${key(c)}, // ${c["name"]}")
        out.appendLine("    )")
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** One product of the app's list: the names it shows up under and the features the app's lists give it. */")
        out.appendLine("public class EposModel(")
        out.appendLine("    public val name: String,")
        out.appendLine("    public val identifier: String,")
        out.appendLine("    public val names: List<String>,")
        out.appendLine("    public val kind: String,")
        out.appendLine("    public val features: Set<String>,")
        out.appendLine(")")
        out.appendLine()
        out.appendLine("public object EposModels {")
        out.appendLine("    public val ALL: List<EposModel> = listOf(")
        for (m in models) out.appendLine("        EposModel(${str(m["name"])}, ${str(m["identifier"])}, ${list(m["bluetooth_names"])}, ${str(m["kind"])}, setOf(${(m["features"] as List<*>).joinToString { str(it) }})),")
        out.appendLine("    )")
        out.appendLine()
        out.appendLine("    /** The product whose Bluetooth name is [name] (case and surrounding space do not count), or null. */")
        out.appendLine("    public fun fromName(name: String): EposModel? = ALL.firstOrNull { m -> m.names.any { it.equals(name.trim(), ignoreCase = true) } }")
        out.appendLine("}")
        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("EposTables.kt").writeText(out.toString())
    }
}

val generateEposTables = tasks.register<GenerateEposTables>("generateEposTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/epos/commands.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.epos"
    outputDir = layout.buildDirectory.dir("generated/epos")
}

/** HONOR's commands (data/honor/commands.json) and products (data/honor/devices.json, tools/import_honor_app.py). */
abstract class GenerateHonorTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val devicesJson: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val sections = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        val text = StringBuilder("// Generated from data/honor/commands.json and devices.json by generateHonorTables; do not edit.\npackage io.github.omegadestroyer.pairfree.protocol.honor\n\n")
        for ((section, raw) in sections.filterKeys { !it.startsWith("_") }) {
            check(section.matches(Regex("[a-z]+")))
            val name = "Honor" + section.replaceFirstChar { it.uppercase() }
            text.appendLine("public object $name {")
            @Suppress("UNCHECKED_CAST")
            val entries = raw as Map<String, Any>
            for ((key, value) in entries) {
                check(key.matches(Regex("[A-Z_0-9]+")) && value is Number)
                text.appendLine("    public const val $key: Int = $value")
            }
            if (section.startsWith("never")) text.appendLine("    public val ALL: Set<Int> = setOf(${entries.values.joinToString(", ")})")
            text.appendLine("}")
        }
        val products = (JsonSlurper().parse(devicesJson.get().asFile) as Map<*, *>)["products"] as List<*>
        fun quote(value: Any?): String = groovy.json.JsonOutput.toJson(value).replace("\\u0024", "$").replace("$", "\\$")
        fun strings(value: Any?): String = (value as? List<*>).orEmpty().joinToString(", ", transform = ::quote)
        fun words(value: Any?): String = (value as? Map<*, *>).orEmpty().entries.joinToString(", ") { (id, word) -> "${id.toString().toInt()} to ${quote(word)}" }
        fun at(value: Any?): String = (value as String).split(".").let { "HonorProperty(${it[0]}, ${it[1]})" }
        fun gesture(value: Map<*, *>): String = "HonorGesture(${quote(value["key"] ?: "")}, ${at(value["at"])}, mapOf(${words(value["options"])}))"
        fun product(p: Map<*, *>): String {
            val parts = mutableListOf(quote(p["id"]), quote(p["name"]), "listOf(${strings(p["aliases"])})",
                "io.github.omegadestroyer.pairfree.protocol.Form.${p["form"]}", "setOf(${strings(p["features"])})")
            (p["noise"] as? List<*>)?.let { parts.add("noiseModes = listOf(${it.joinToString(", ")})") }
            p["levels"]?.let { parts.add("levels = mapOf(${words(it)})") }
            (p["awareness"] as? Map<*, *>)?.let { parts.add("awareness = ${gesture(it)}") }
            p["eq"]?.let { parts.add("eq = linkedMapOf(${words(it)})") }
            (p["switches"] as? Map<*, *>)?.let { m -> parts.add("switches = linkedMapOf(${m.entries.joinToString(", ") { (k, v) -> "${quote(k)} to ${at(v)}" }})") }
            (p["mutex"] as? Map<*, *>)?.let { m -> parts.add("mutex = mapOf(${m.entries.joinToString(", ") { (k, v) -> "${quote(k)} to listOf(${strings(v)})" }})") }
            (p["gestures"] as? List<*>)?.let { list -> parts.add("gestures = listOf(${list.joinToString(", ") { gesture(it as Map<*, *>) }})") }
            return "HonorProduct(${parts.joinToString(", ")})"
        }
        // A list this long in one initialiser is over the JVM's method size, so it is built in parts.
        val chunks = products.chunked(10)
        chunks.forEachIndexed { index, chunk ->
            text.appendLine("private fun honorProducts$index(): List<HonorProduct> = listOf(")
            for (raw in chunk) text.appendLine("    ${product(raw as Map<*, *>)},")
            text.appendLine(")")
        }
        text.appendLine("internal val HONOR_PRODUCTS: List<HonorProduct> by lazy { ${chunks.indices.joinToString(" + ") { "honorProducts$it()" }} }")
        val target = outputDir.get().asFile.resolve("io/github/omegadestroyer/pairfree/protocol/honor/HonorTables.kt")
        target.parentFile.mkdirs()
        target.writeText(text.toString())
    }
}
val generateHonorTables = tasks.register<GenerateHonorTables>("generateHonorTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/honor/commands.json")
    devicesJson = rootProject.layout.projectDirectory.file("../data/honor/devices.json")
    outputDir = layout.buildDirectory.dir("generated/honor")
}

val generateBoatTables = tasks.register<GenerateBrandTables>("generateBoatTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/boat/commands.json")
    brandClass = "Boat"
    packageName = "io.github.omegadestroyer.pairfree.protocol.boat"
    outputDir = layout.buildDirectory.dir("generated/boat")
}

val generateGoboultTables = tasks.register<GenerateBrandTables>("generateGoboultTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/goboult/commands.json")
    brandClass = "Goboult"
    packageName = "io.github.omegadestroyer.pairfree.protocol.goboult"
    outputDir = layout.buildDirectory.dir("generated/goboult")
}

/** Writes Technics' model IDs (data/technics/devices.json, shared with the device page) and command numbers (data/technics/commands.json). */
abstract class GenerateTechnicsModels : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val devices: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val data = JsonSlurper().parse(devices.get().asFile) as Map<*, *>
        val dir = outputDir.get().asFile.apply { mkdirs() }
        val usedIds = mutableSetOf<Int>()
        dir.resolve("TechnicsCatalog.kt").writeText(buildString {
            appendLine("// Generated from data/technics/devices.json. Do not edit.")
            appendLine("package io.github.omegadestroyer.pairfree.protocol.technics")
            appendLine()
            appendLine("import io.github.omegadestroyer.pairfree.protocol.Form")
            appendLine()
            appendLine("internal val TECHNICS_CATALOG: List<TechnicsProduct> = listOf(")
            for (product in data["products"] as List<*>) {
                val row = product as Map<*, *>
                val name = row["name"] as String
                val generation = row["generation"] as Int
                val form = row["form"] as String
                val ids = (row["ids"] as List<*>).map { it as Int }
                val anc = row["anc"] as Boolean
                val legacy = row["legacy"] as Boolean
                val aliases = (row["aliases"] as List<*>).map { it as String }
                require(aliases.all { it.startsWith(name) && it.matches(Regex("EAH-[A-Z0-9]+")) })
                require(name.matches(Regex("EAH-[A-Z0-9]+")) && generation in 1..5)
                require(form in setOf("HEADPHONES", "EARBUDS"))
                require(ids.isNotEmpty() && ids.all { it in 1..65535 && usedIds.add(it) })
                val names = aliases.joinToString(", ") { "\"$it\"" }
                appendLine("    TechnicsProduct(\"$name\", $generation, Form.$form, setOf(${ids.joinToString(", ")}), $anc, $legacy, listOf($names)),")
            }
            appendLine(")")
        })
        val commands = (JsonSlurper().parse(commandsJson.get().asFile) as Map<*, *>)["commands"] as List<*>
        val seen = mutableSetOf<Int>()
        dir.resolve("TechnicsCommand.kt").writeText(buildString {
            appendLine("// Generated from data/technics/commands.json. Do not edit.")
            appendLine("package io.github.omegadestroyer.pairfree.protocol.technics")
            appendLine()
            appendLine("public object TechnicsCommand {")
            for (entry in commands) {
                val row = entry as Map<*, *>
                val name = row["id"] as String
                val number = row["command"] as Int
                require(name.matches(Regex("[A-Z][A-Z0-9_]*")) && number in 0..65535 && seen.add(number))
                appendLine("    public const val $name: Int = $number")
            }
            appendLine("}")
        })
    }
}

tasks.register<GenerateTechnicsModels>("generateTechnicsModels") {
    devices = rootProject.layout.projectDirectory.file("../data/technics/devices.json")
    commandsJson = rootProject.layout.projectDirectory.file("../data/technics/commands.json")
    outputDir = layout.buildDirectory.dir("generated/technics")
}

val generateHocoTables = tasks.register<GenerateBrandTables>("generateHocoTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/hoco/commands.json")
    brandClass = "Hoco"
    packageName = "io.github.omegadestroyer.pairfree.protocol.hoco"
    outputDir = layout.buildDirectory.dir("generated/hoco")
}

/** HOCO's product list (data/hoco/products.json): the server's pid/vid pairs and the per-model hide rules of docs/hoco/PROTOCOL.md section 7. */
abstract class GenerateHocoProductTable : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val productsJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val data = JsonSlurper().parse(productsJson.get().asFile) as Map<String, Any?>
        fun str(value: Any?) = "\"" + (value as String).replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""
        val out = StringBuilder()
        out.appendLine("// Generated from data/hoco/products.json by the generateHocoProductTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        out.appendLine("/** One HOCO product, by the pid and vid its server and JieLi's settings attribute 6 give (data/hoco/products.json). */")
        out.appendLine("public class HocoProduct(public val pid: Int, public val vid: Int, public val productName: String, public val category: String, public val flags: Set<String>)")
        out.appendLine()
        out.appendLine("public object HocoProducts {")
        out.appendLine("    public val ALL: List<HocoProduct> = listOf(")
        @Suppress("UNCHECKED_CAST")
        for (p in (data["products"] as List<Map<String, Any?>>)) {
            @Suppress("UNCHECKED_CAST")
            val flags = (p["flags"] as List<String>).joinToString(", ", "setOf(", ")") { str(it) }
            val pid = (p["pid"] as String).removePrefix("0x").toInt(16)
            val vid = (p["vid"] as String).removePrefix("0x").toInt(16)
            out.appendLine("        HocoProduct($pid, $vid, ${str(p["name"])}, ${str(p["category"])}, $flags),")
        }
        out.appendLine("    )")
        out.appendLine()
        out.appendLine("    /** The product JieLi's settings attribute 6 (vid, uid, pid) names, or null when the server's list does not have it. */")
        out.appendLine("    public fun byIds(vid: Int, pid: Int): HocoProduct? = ALL.firstOrNull { it.vid == vid && it.pid == pid }")
        out.appendLine("}")
        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("HocoProducts.kt").writeText(out.toString())
    }
}

val generateHocoProductTables = tasks.register<GenerateHocoProductTable>("generateHocoProductTables") {
    productsJson = rootProject.layout.projectDirectory.file("../data/hoco/products.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.hoco"
    outputDir = layout.buildDirectory.dir("generated/hocoProducts")
}

/** Lenovo's wire constants (Smart Wearable's Aurora text commands and Smart Wearable+'s "BN" binary commands), its value tables and its 16 models. */
abstract class GenerateLenovoTables : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val commandsJson: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val data = JsonSlurper().parse(commandsJson.get().asFile) as Map<String, Any?>
        fun quote(value: Any?) = groovy.json.JsonOutput.toJson(value)
        fun str(value: Any?) = quote(value)
        fun num(value: Any?) = (value as Number).toInt()
        fun intList(values: Any?) = (values as List<*>).joinToString(", ", "listOf(", ")") { num(it).toString() }
        fun stringList(values: Any?) = (values as List<*>).joinToString(", ", "listOf(", ")") { str(it) }
        fun intMap(values: Any?): String {
            val entries = (values as Map<*, *>).entries.sortedBy { (it.key as String).toInt() }
            return entries.joinToString(", ", "mapOf(", ")") { (k, v) -> "${(k as String).toInt()} to ${str(v)}" }
        }
        val out = StringBuilder()
        out.appendLine("// Generated from data/lenovo/commands.json by the generateLenovoTables task. Do not edit.")
        out.appendLine("package ${packageName.get()}")
        out.appendLine()
        out.appendLine("public object LenovoWire {")
        @Suppress("UNCHECKED_CAST")
        for ((k, v) in (data["wire"] as Map<String, Any?>)) {
            when (v) {
                is String -> out.appendLine("    public const val ${k.uppercase()}: String = ${str(v)}")
                is Number -> {
                    val n = v.toLong()
                    if (n > Int.MAX_VALUE) out.appendLine("    public const val ${k.uppercase()}: Long = ${n}L")
                    else out.appendLine("    public const val ${k.uppercase()}: Int = ${n.toInt()}")
                }
            }
        }
        out.appendLine("}")
        out.appendLine()
        out.appendLine("/** One command of either family: [command] is the Aurora ASCII name (a String) or the Benio BN command number (an Int). */")
        out.appendLine("public object LenovoCommands {")
        @Suppress("UNCHECKED_CAST")
        for (c in (data["commands"] as List<Map<String, Any?>>)) {
            val v = c["command"]
            if (v is String) out.appendLine("    public const val ${c["id"]}: String = ${str(v)}")
            else out.appendLine("    public const val ${c["id"]}: Int = ${num(v)}")
        }
        out.appendLine("}")
        out.appendLine()
        out.appendLine("public object LenovoTables {")
        @Suppress("UNCHECKED_CAST")
        val tables = data["tables"] as Map<String, Any?>
        for ((k, v) in tables) {
            when (v) {
                is List<*> -> {
                    if (v.isNotEmpty() && v[0] is List<*>) {
                        out.appendLine("    public val ${k}: List<List<Int>> = listOf(${v.joinToString(", ") { intList(it) }})")
                    } else if (v.isNotEmpty() && v[0] is String) {
                        out.appendLine("    public val ${k}: List<String> = ${stringList(v)}")
                    } else if (v.isNotEmpty() && v[0] is Number) {
                        out.appendLine("    public val ${k}: List<Int> = ${intList(v)}")
                    }
                }
                is Map<*, *> -> out.appendLine("    public val ${k}: Map<Int, String> = ${intMap(v)}")
                is String -> out.appendLine("    public val ${k}: String = ${str(v)}")
                is Number -> out.appendLine("    public val ${k}: Int = ${num(v)}")
            }
        }
        out.appendLine("}")
        out.appendLine()
        out.appendLine("public class LenovoModel(")
        out.appendLine("    public val name: String,")
        out.appendLine("    public val names: List<String>,")
        out.appendLine("    public val family: String,")
        out.appendLine("    public val transport: String,")
        out.appendLine("    public val chip: String,")
        out.appendLine("    public val kind: String,")
        out.appendLine("    public val onServer: Boolean,")
        out.appendLine(")")
        out.appendLine()
        out.appendLine("public object LenovoModels {")
        out.appendLine("    public val ALL: List<LenovoModel> = listOf(")
        @Suppress("UNCHECKED_CAST")
        for (m in (data["models"] as List<Map<String, Any?>>)) {
            out.appendLine(
                "        LenovoModel(${str(m["name"])}, ${stringList(m["names"])}, ${str(m["family"])}, ${str(m["transport"])}, ${str(m["chip"])}, ${str(m["kind"])}, ${m["on_server"] == true}),",
            )
        }
        out.appendLine("    )")
        out.appendLine()
        out.appendLine("    /** The product whose Bluetooth name is [name] (case and surrounding space do not count), or null. */")
        out.appendLine("    public fun fromName(name: String): LenovoModel? = ALL.firstOrNull { m -> m.names.any { it.equals(name.trim(), ignoreCase = true) } }")
        out.appendLine("}")
        val dir = outputDir.get().asFile.resolve(packageName.get().replace('.', '/'))
        dir.mkdirs()
        dir.resolve("LenovoTables.kt").writeText(out.toString())
    }
}

val generateLenovoTables = tasks.register<GenerateLenovoTables>("generateLenovoTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/lenovo/commands.json")
    packageName = "io.github.omegadestroyer.pairfree.protocol.lenovo"
    outputDir = layout.buildDirectory.dir("generated/lenovo")
}

val generateShokzTables = tasks.register<GenerateBrandTables>("generateShokzTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/shokz/commands.json")
    brandClass = "Shokz"
    packageName = "io.github.omegadestroyer.pairfree.protocol.shokz"
    outputDir = layout.buildDirectory.dir("generated/shokz")
}

val generatePhilipsTables = tasks.register<GenerateBrandTables>("generatePhilipsTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/philips/commands.json")
    brandClass = "Philips"
    packageName = "io.github.omegadestroyer.pairfree.protocol.philips"
    outputDir = layout.buildDirectory.dir("generated/philips")
}

val generateUgreenTables = tasks.register<GenerateBrandTables>("generateUgreenTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/ugreen/commands.json")
    brandClass = "Ugreen"
    packageName = "io.github.omegadestroyer.pairfree.protocol.ugreen"
    outputDir = layout.buildDirectory.dir("generated/ugreen")
}

val generateEdifierTables = tasks.register<GenerateBrandTables>("generateEdifierTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/edifier/commands.json")
    brandClass = "Edifier"
    packageName = "io.github.omegadestroyer.pairfree.protocol.edifier"
    outputDir = layout.buildDirectory.dir("generated/edifier")
}

val generateVivoTables = tasks.register<GenerateBrandTables>("generateVivoTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/vivo/commands.json")
    brandClass = "Vivo"
    packageName = "io.github.omegadestroyer.pairfree.protocol.vivo"
    outputDir = layout.buildDirectory.dir("generated/vivo")
}

val generateDenonTables = tasks.register<GenerateBrandTables>("generateDenonTables") {
    commandsJson = rootProject.layout.projectDirectory.file("../data/denon/commands.json")
    brandClass = "Denon"
    packageName = "io.github.omegadestroyer.pairfree.protocol.denon"
    outputDir = layout.buildDirectory.dir("generated/denon")
}
