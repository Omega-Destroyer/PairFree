package io.github.omegadestroyer.pairfree.protocol.earfun

import io.github.omegadestroyer.pairfree.protocol.AdvertRule
import io.github.omegadestroyer.pairfree.protocol.Maker

/**
 * EarFun's rule for placing a renamed pair (docs/earfun/PROTOCOL.md section 2). EarFun's app scans every advert, looks for the paired classic address
 * written out in the advert's bytes (`BtEngine.scanResult`) and takes what follows it as the product id, which it compares with each model's
 * (`DeviceType.getType`, `matchPid`). The advert is read whole, whatever company id it sits under, so the rule is [raw].
 */
public object EarfunAdvertRule : AdvertRule {
    override val maker: Maker get() = Maker.EARFUN
    override val company: Int get() = -1
    override val raw: Boolean get() = true

    override fun carries(data: ByteArray, address: String): Boolean = after(data, address) != null

    override fun modelName(data: ByteArray, address: String): String? {
        val id = after(data, address) ?: return null
        // Only a name the brand's own matcher takes back (a model whose chip PairFree does not cover is left to the report).
        return EarfunModels.fromPid(id)?.name?.takeIf { EarfunModels.fromName(it)?.covered == true }
    }

    /** What follows the first place [address] (six bytes in the order it is written) stands in [record], without the record's last byte as the app drops it; null where it is not there. */
    private fun after(record: ByteArray, address: String): ByteArray? {
        val bytes = address.split(":").mapNotNull { it.toIntOrNull(HEX) }.map { it.toByte() }
        if (bytes.size != ADDRESS || record.size < ADDRESS) return null
        for (i in 0..record.size - ADDRESS) {
            if ((0 until ADDRESS).all { record[i + it] == bytes[it] }) {
                return record.copyOfRange(i + ADDRESS, maxOf(i + ADDRESS, record.size - 1))
            }
        }
        return null
    }

    private const val ADDRESS = 6
    private const val HEX = 16
}
