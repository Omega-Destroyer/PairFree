package io.github.omegadestroyer.pairfree.protocol.denon

/** Paired names select a transport. The PerL identification reply is more specific than the name. */
public object DenonCatalog {
    private val pairingNumber = Regex(" [0-9]{3}$")

    public fun fromName(name: String): DenonModel? {
        DenonModels.fromName(name)?.let { return it }
        val base = name.trim().replace(pairingNumber, "")
        return DenonModels.fromName(base)?.takeIf { it.chip != "Airoha" }
    }

    /** The official app looks for C500 or C840 in the device's model field. */
    internal fun fromModelNumber(value: String): DenonModel? {
        val code = listOf("C500", "C840").singleOrNull { it in value } ?: return null
        return DenonModels.ALL.firstOrNull { it.chip == "Airoha" && code in it.name }
    }

    /** NuraBluetoothManager.isMusicTakeoverSupported compares three numeric fields, unlike the combined read. */
    internal fun takeover(model: String?, firmware: String?): Boolean {
        val minimum = when {
            model == null || firmware == null -> return false
            "C500" in model -> DenonWire.TAKEOVER_C500_SINCE
            "C840" in model -> DenonWire.TAKEOVER_C840_SINCE
            else -> return false
        }
        val parts = firmware.split('.').map { it.toIntOrNull() ?: return false }
        if (parts.size != 3) return false
        for ((actual, required) in parts.zip(minimum.split('.').map(String::toInt))) {
            if (actual != required) return actual > required
        }
        return true
    }

    /** GetDeviceInfoResponse.getDeviceType and the Denon firmware gates in NuraBluetoothManager. */
    internal fun fromInfo(serial: Int, firmware: Int): DenonModel? {
        val chip = when {
            serial in DenonWire.TRUE_START until DenonWire.TRUE_END && firmware >= DenonWire.TRUE_DENON -> "NuraTrue"
            serial in DenonWire.PRO_START until DenonWire.PRO_END && firmware >= DenonWire.PRO_DENON -> "NuraPro"
            else -> return null
        }
        return DenonModels.ALL.first { it.chip == chip }
    }
}

internal fun denonCommand(id: String): DenonCommand = DenonCommands.ALL.first { it.id == id }
