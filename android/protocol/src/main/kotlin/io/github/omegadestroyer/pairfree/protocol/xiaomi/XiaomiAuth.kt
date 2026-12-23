package io.github.omegadestroyer.pairfree.protocol.xiaomi

/**
 * The answer to Xiaomi's AUTH_CHECK: the earbuds send a 16-byte challenge (and the phone sends one back), and the other side
 * answers with this transform of it. It is Bluetooth's legacy E21 key function (SAFER+ Ar', Core specification, Vol 2 Part H
 * section 6.2): the key is the challenge with its last byte xored with 6, the plaintext is the six placeholder address bytes
 * repeated to 16, and the first round of the third block adds the input again. The app (libxm_bluetooth.so, function_E21)
 * always passes the same placeholder address, never the device's. There is no secret in it: the vendor key the library holds
 * only feeds a result the app throws away (docs/xiaomi/PROTOCOL.md, Authentication). Written from the specification and the
 * library's behaviour; checked against three answers recorded from real earbuds (XiaomiTest).
 */
public object XiaomiAuth {
    /** The address the app's library is always given. */
    public val ADDRESS: ByteArray = byteArrayOf(0x11, 0x22, 0x33, 0x33, 0x22, 0x11)

    private val EXP = IntArray(256)
    private val LOG = IntArray(256)
    private val XOR_AT = booleanArrayOf(true, false, false, true, true, false, false, true, true, false, false, true, true, false, false, true)
    private val SHUFFLE = intArrayOf(8, 11, 12, 15, 2, 1, 6, 5, 10, 9, 14, 13, 0, 7, 4, 3)

    init {
        var power = 1
        for (i in 0 until 256) {
            EXP[i] = power and 0xFF
            LOG[EXP[i]] = i
            power = power * 45 % 257
        }
    }

    /** The 16 bytes to answer [challenge] with. */
    public fun response(challenge: ByteArray): ByteArray {
        require(challenge.size == 16) { "a challenge is 16 bytes" }
        val key = challenge.copyOf()
        key[15] = (key[15].toInt() xor 6).toByte()
        val data = IntArray(16) { ADDRESS[it % 6].toInt() and 0xFF }
        return encrypt(key, data)
    }

    private fun rol(value: Int, by: Int): Int = ((value shl by) or (value ushr (8 - by))) and 0xFF

    private fun subKeys(key: ByteArray): Array<IntArray> {
        val register = IntArray(17)
        var parity = 0
        for (i in 0 until 16) {
            register[i] = key[i].toInt() and 0xFF
            parity = parity xor register[i]
        }
        register[16] = parity
        val keys = ArrayList<IntArray>(17)
        keys += IntArray(16) { register[it] }
        for (p in 2..17) {
            for (i in 0 until 17) register[i] = rol(register[i], 3)
            keys += IntArray(16) { i -> (register[(i + p - 1) % 17] + EXP[EXP[(17 * p + i + 1) % 256]]) and 0xFF }
        }
        return keys.toTypedArray()
    }

    private fun hadamard(b: IntArray): IntArray =
        IntArray(16) { i -> if (i % 2 == 0) (2 * b[i] + b[i + 1]) and 0xFF else (b[i - 1] + b[i]) and 0xFF }

    private fun encrypt(key: ByteArray, plain: IntArray): ByteArray {
        val keys = subKeys(key)
        var x = plain.copyOf()
        val first = plain.copyOf()
        for (round in 1..8) {
            if (round == 3) x = IntArray(16) { if (XOR_AT[it]) x[it] xor first[it] else (x[it] + first[it]) and 0xFF }
            val a = keys[2 * round - 2]
            val b = keys[2 * round - 1]
            x = IntArray(16) { if (XOR_AT[it]) x[it] xor a[it] else (x[it] + a[it]) and 0xFF }
            x = IntArray(16) { if (XOR_AT[it]) EXP[x[it]] else LOG[x[it]] }
            x = IntArray(16) { if (XOR_AT[it]) (x[it] + b[it]) and 0xFF else x[it] xor b[it] }
            x = hadamard(x)
            repeat(3) {
                val shuffled = x
                x = hadamard(IntArray(16) { shuffled[SHUFFLE[it]] })
            }
        }
        val last = keys[16]
        return ByteArray(16) { (if (XOR_AT[it]) x[it] xor last[it] else (x[it] + last[it]) and 0xFF).toByte() }
    }
}
