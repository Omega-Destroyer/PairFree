package io.github.omegadestroyer.pairfree.protocol.bang_olufsen

/** Play-stack capability flags read from the B&O app product capability classes (see vault Play Model Capabilities). */
internal data class BangOlufsenCapabilities(
    val ancPresets: Boolean = false,
    val adaptiveAnc: Boolean = false,
    val transparency: Boolean = false,
    val toneTouchV2: Boolean = false,
    val leftRightBattery: Boolean = false,
    val batteryExtended: Boolean = false,
    val windNoise: Boolean = false,
    val gesture: Boolean = false,
) {
    companion object {
        private val EXT = BangOlufsenCapabilities(ancPresets = true, adaptiveAnc = true, transparency = true, toneTouchV2 = true, leftRightBattery = true, batteryExtended = true, windNoise = true)
        fun of(chip: String?): BangOlufsenCapabilities = when (chip) {
            "BeoPlayH4" -> BangOlufsenCapabilities()
            "BeoPlayH4MKII" -> BangOlufsenCapabilities()
            "BeoPlayH4MKIINonGva" -> BangOlufsenCapabilities()
            "BeoPlayH5" -> BangOlufsenCapabilities()
            "BeoPlayE6" -> BangOlufsenCapabilities()
            "BeoPlayE6Motion" -> BangOlufsenCapabilities()
            "BeoPlayH7" -> BangOlufsenCapabilities()
            "BeoPlayE8" -> BangOlufsenCapabilities(transparency = true)
            "BeoPlayE8MKII" -> BangOlufsenCapabilities(transparency = true)
            "BeoPlayE8MKIII" -> BangOlufsenCapabilities(transparency = true, toneTouchV2 = true, leftRightBattery = true)
            "BeoPlayE8SportRapha" -> BangOlufsenCapabilities(transparency = true, toneTouchV2 = true, leftRightBattery = true)
            "BeoPlayE8Sport" -> BangOlufsenCapabilities(transparency = true, toneTouchV2 = true, leftRightBattery = true)
            "DE9" -> BangOlufsenCapabilities(ancPresets = true, transparency = true, toneTouchV2 = true, leftRightBattery = true)
            "DE14" -> BangOlufsenCapabilities(adaptiveAnc = true, transparency = true, toneTouchV2 = true, leftRightBattery = true)
            "DE10" -> BangOlufsenCapabilities(ancPresets = true, adaptiveAnc = true, transparency = true, toneTouchV2 = true, leftRightBattery = true, batteryExtended = true, windNoise = true)
            "DE10_WFH_UC" -> BangOlufsenCapabilities(ancPresets = true, adaptiveAnc = true, transparency = true, toneTouchV2 = true, leftRightBattery = true, batteryExtended = true, windNoise = true)
            "DE10_WFH_MS" -> BangOlufsenCapabilities(ancPresets = true, adaptiveAnc = true, transparency = true, toneTouchV2 = true, leftRightBattery = true, batteryExtended = true, windNoise = true)
            "DE10_Cisco_950" -> BangOlufsenCapabilities(ancPresets = true, adaptiveAnc = true, transparency = true, toneTouchV2 = true, leftRightBattery = true, batteryExtended = true, windNoise = true, gesture = true)
            "DE10_Cisco_950_MS" -> BangOlufsenCapabilities(ancPresets = true, adaptiveAnc = true, transparency = true, toneTouchV2 = true, leftRightBattery = true, batteryExtended = true, windNoise = true, gesture = true)
            "DE11" -> BangOlufsenCapabilities(ancPresets = true, transparency = true, toneTouchV2 = true, leftRightBattery = true, batteryExtended = true, windNoise = true)
            "BeoPlayE8MKIIMotion" -> BangOlufsenCapabilities(transparency = true)
            "BeoPlayDE8" -> BangOlufsenCapabilities()
            "BeoPlayH8" -> BangOlufsenCapabilities()
            "BeoPlayH8i" -> BangOlufsenCapabilities(transparency = true)
            "BeoPlayH9" -> BangOlufsenCapabilities()
            "BeoPlayH9i" -> BangOlufsenCapabilities(transparency = true)
            "BeoPlayH93Gen" -> BangOlufsenCapabilities(transparency = true)
            "BeoPlayH93GenNonGva" -> BangOlufsenCapabilities(transparency = true)
            "BeoPlayDH3" -> BangOlufsenCapabilities(windNoise = true)
            "BeoPlayEarSet" -> BangOlufsenCapabilities()
            else -> EXT
        }
    }
}
