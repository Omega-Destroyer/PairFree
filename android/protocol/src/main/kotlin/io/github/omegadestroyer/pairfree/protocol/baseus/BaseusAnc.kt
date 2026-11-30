package io.github.omegadestroyer.pairfree.protocol.baseus

/** Scene groups from NoiseReduceDataModel.f and slider limits from DeviceManager.l. */
internal data class BaseusAnc(
    val scenes: Map<String, Int>,
    val strengths: IntRange = IntRange.EMPTY,
    val defaultScene: Int = 0xff,
    val defaultStrength: Int = 1,
) {
    companion object {
        private val COMMUTE = mapOf("commute" to 0x65, "indoor" to 0x66, "outdoor" to 0x67)
        private val ADAPTIVE = mapOf("adaptive" to 0x68)
        private val TRAVEL = mapOf("travel" to 0x6c)
        private val MILD = mapOf("mild" to 0x69, "deep" to 0x6a)
        private val COMMUTE_CUSTOM = BaseusAnc(COMMUTE, 1..10)
        private val MAP = buildMap {
            val legacy = setOf("Bowie 30 Max", "Bowie 35 Max", "Bowie H1s Pro")
            val commute = legacy + setOf(
                "AirNora 2", "AirNora 3", "Baseus Bowie MA10s", "Bowie MA20 Pro", "Bowie MA10 Pro",
                "Bowie M2s Pro", "Bowie WM05", "Bowie MA20", "Bowie MA10", "M2s Ultra",
                "Bowie W04 Plus", "Bowie M2s", "Bowie M2+", "Bowie M2", "Bowie 35", "Bowie 30",
            )
            for (model in commute) put(model, if (model in legacy) COMMUTE_CUSTOM.copy(defaultScene = 0x65) else COMMUTE_CUSTOM)
            val travel = setOf("Baseus Inspire XH1", "Baseus Bowie MP1", "Baseus Bowie M4s",
                "Baseus Bass EP10 Ultra", "Baseus Bass BP1 Ultra", "Baseus Flopods air")
            for (model in travel) put(model, BaseusAnc(ADAPTIVE + COMMUTE + TRAVEL, 1..5,
                defaultStrength = if (model == "Baseus Bowie MP1") 1 else 5))
            for (model in listOf("Baseus Bass BP1 Pro", "Baseus Bass EP10 Pro", "Baseus Bowie M3s")) {
                put(model, BaseusAnc(ADAPTIVE + COMMUTE, 1..5))
            }
            for (model in listOf("Baseus Bass BS2 NC", "Baseus EH10 NC Lite", "Baseus BH1 NC Lite")) {
                put(model, BaseusAnc(emptyMap(), 1..3, defaultStrength = 3))
            }
            put("Baseus Bowie MS1", BaseusAnc(ADAPTIVE, 1..5, defaultStrength = 5))
            put("Baseus Bass BS1 NC", BaseusAnc(ADAPTIVE, 1..5))
            put("Baseus Bowie MC2 NC", BaseusAnc(ADAPTIVE + TRAVEL, 1..3, defaultStrength = 3))
            put("Baseus Inspire XP1", BaseusAnc(ADAPTIVE + COMMUTE, 1..5, defaultStrength = 5))
            put("Bowie H2", BaseusAnc(MILD))
            put("Baseus Storm 1", BaseusAnc(ADAPTIVE + MILD))
            put("Baseus Storm 3", BaseusAnc(ADAPTIVE + mapOf("normal" to 0x6b)))
            put("Bowie H1s", BaseusAnc(COMMUTE))
            put("Bowie 10 Max", BaseusAnc(COMMUTE))
        }

        fun forModel(name: String, firmware: String?): BaseusAnc? = when (name) {
            "Bowie H1 Pro" -> COMMUTE_CUSTOM.takeIf { firmware?.substringBefore('.') == "3" }
            "Baseus Bass BH1 NC", "Baseus Bass EH10 NC" -> BaseusAnc(
                COMMUTE + TRAVEL + if (hasAdaptive(firmware)) ADAPTIVE else emptyMap(),
                1..5, defaultStrength = 5,
            )
            else -> MAP[name]
        }

        private fun hasAdaptive(firmware: String?): Boolean {
            val parts = firmware?.split('.')?.mapNotNull(String::toIntOrNull) ?: return false
            if (parts.size != 3) return false
            val (major, minor, patch) = parts
            return major > 1 || major == 1 && (minor > 1 || minor == 1 && patch >= 16)
        }
    }
}
