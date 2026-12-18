package io.github.omegadestroyer.pairfree.protocol.jbl

/**
 * What a JBL Bluetooth LE scan has seen and when it has found the earbuds (docs/jbl/PROTOCOL.md section 3): the first advert whose product
 * id is [model]'s (any entry of its name) and that carries the CRC of the classic [address] or of this phone's name. JBL's app's scanner
 * (`qi.n.I`) takes the first advert whose CRC matches, the phone's name's included, at once and stops the scan; it does not wait for an
 * advert carrying the classic address's CRC.
 */
public class JblScan(private val model: JblModel, private val address: String, private val phoneName: String?) {
    /** Harman adverts seen so far. */
    public var seen: Int = 0
        private set

    /** Those whose product id is the model's (any entry of its name). */
    public var ours: Int = 0
        private set

    /**
     * Takes one Harman advert from a device at [deviceAddress]; true when it is the paired earbuds and the scan can end now: it is at the
     * classic address itself, or its product id is the model's and its CRC matches the classic address's or this phone's name's.
     */
    public fun offer(data: ByteArray, deviceAddress: String): Boolean {
        seen++
        val modelAdvert = JblAdvert.isModel(data, model)
        if (modelAdvert) ours++
        val score = if (modelAdvert && deviceAddress.equals(address, ignoreCase = true)) SAME_ADDRESS else JblAdvert.score(data, model, address, phoneName)
        return score > 0
    }

    private companion object {
        const val SAME_ADDRESS = 3
    }
}
