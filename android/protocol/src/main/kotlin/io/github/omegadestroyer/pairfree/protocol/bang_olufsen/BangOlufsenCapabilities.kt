package io.github.omegadestroyer.pairfree.protocol.bang_olufsen

/** Play-stack capability flags read from the B&O app product capability classes. */
public data class BangOlufsenCapabilities(
    val anc: Boolean = false,
    val ancPresets: Boolean = false,
    val adaptiveAnc: Boolean = false,
    val transparency: Boolean = false,
    val toneTouchV2: Boolean = false,
    val leftRightBattery: Boolean = false,
    val batteryExtended: Boolean = false,
    val windNoise: Boolean = false,
    val gesture: Boolean = false,
    val automaticStandby: Boolean = false,
    val cleverCase: Boolean = false,
) {
    public companion object {
        private val EXT = BangOlufsenCapabilities(anc = true, ancPresets = true, adaptiveAnc = true, transparency = true, toneTouchV2 = true, leftRightBattery = true, batteryExtended = true, windNoise = true, automaticStandby = true, cleverCase = true)
        public fun of(chip: String?): BangOlufsenCapabilities = when (chip) {
            "BeoPlayH4" -> BangOlufsenCapabilities()
            "BeoPlayH4MKII" -> BangOlufsenCapabilities()
            "BeoPlayH4MKIINonGva" -> BangOlufsenCapabilities()
            "BeoPlayH5" -> BangOlufsenCapabilities()
            "BeoPlayE6" -> BangOlufsenCapabilities()
            "BeoPlayE6Motion" -> BangOlufsenCapabilities()
            "BeoPlayH7" -> BangOlufsenCapabilities()
            "BeoPlayE8" -> BangOlufsenCapabilities(transparency = true)
            "BeoPlayE8MKII" -> BangOlufsenCapabilities(transparency = true)
            "BeoPlayE8MKIII" -> BangOlufsenCapabilities(transparency = true, toneTouchV2 = true, leftRightBattery = true, automaticStandby = true)
            "BeoPlayE8SportRapha" -> BangOlufsenCapabilities(transparency = true, toneTouchV2 = true, leftRightBattery = true, automaticStandby = true)
            "BeoPlayE8Sport" -> BangOlufsenCapabilities(transparency = true, toneTouchV2 = true, leftRightBattery = true, automaticStandby = true)
            "DE9" -> BangOlufsenCapabilities(anc = true, ancPresets = true, transparency = true, toneTouchV2 = true, leftRightBattery = true, automaticStandby = true, cleverCase = true)
            "DE14" -> BangOlufsenCapabilities(anc = true, adaptiveAnc = true, transparency = true, toneTouchV2 = true, leftRightBattery = true, automaticStandby = true, cleverCase = true)
            "DE10" -> BangOlufsenCapabilities(anc = true, ancPresets = true, adaptiveAnc = true, transparency = true, toneTouchV2 = true, leftRightBattery = true, batteryExtended = true, windNoise = true, automaticStandby = true, cleverCase = true)
            "DE10_WFH_UC" -> BangOlufsenCapabilities(anc = true, ancPresets = true, adaptiveAnc = true, transparency = true, toneTouchV2 = true, leftRightBattery = true, batteryExtended = true, automaticStandby = true, cleverCase = true)
            "DE10_WFH_MS" -> BangOlufsenCapabilities(anc = true, ancPresets = true, adaptiveAnc = true, transparency = true, toneTouchV2 = true, leftRightBattery = true, batteryExtended = true, automaticStandby = true, cleverCase = true)
            "DE10_Cisco_950" -> BangOlufsenCapabilities(anc = true, ancPresets = true, adaptiveAnc = true, transparency = true, toneTouchV2 = true, leftRightBattery = true, batteryExtended = true, windNoise = true, gesture = true, automaticStandby = true, cleverCase = true)
            "DE10_Cisco_950_MS" -> BangOlufsenCapabilities(anc = true, ancPresets = true, adaptiveAnc = true, transparency = true, toneTouchV2 = true, leftRightBattery = true, batteryExtended = true, windNoise = true, gesture = true, automaticStandby = true, cleverCase = true)
            "DE11" -> BangOlufsenCapabilities(anc = true, ancPresets = true, transparency = true, toneTouchV2 = true, leftRightBattery = true, batteryExtended = true, windNoise = true, automaticStandby = true, cleverCase = true)
            "BeoPlayE8MKIIMotion" -> BangOlufsenCapabilities(transparency = true)
            "BeoPlayDE8" -> BangOlufsenCapabilities()
            "BeoPlayH8" -> BangOlufsenCapabilities(anc = true)
            "BeoPlayH8i" -> BangOlufsenCapabilities(anc = true, transparency = true)
            "BeoPlayH9" -> BangOlufsenCapabilities(anc = true)
            "BeoPlayH9i" -> BangOlufsenCapabilities(anc = true, transparency = true)
            "BeoPlayH93Gen" -> BangOlufsenCapabilities(anc = true, transparency = true, automaticStandby = true)
            "BeoPlayH93GenNonGva" -> BangOlufsenCapabilities(anc = true, transparency = true, automaticStandby = true)
            "BeoPlayDH3" -> BangOlufsenCapabilities(windNoise = true, automaticStandby = true)
            "BeoPlayEarSet" -> BangOlufsenCapabilities()
            else -> EXT
        }

        /** BLE names the charging case advertises for a model; empty when it has no case. */
        public fun caseNames(chip: String?): List<String> = when (chip) {
            "DE9", "DE14" -> listOf("Beoplay EQ Case", "Beoplay EQI Case")
            "DE11" -> listOf("Beoplay Eleven Case")
            "DE10", "DE10_WFH_UC", "DE10_WFH_MS", "DE10_Cisco_950", "DE10_Cisco_950_MS" -> listOf("Beoplay EX Case")
            else -> emptyList()
        }
    }
}
