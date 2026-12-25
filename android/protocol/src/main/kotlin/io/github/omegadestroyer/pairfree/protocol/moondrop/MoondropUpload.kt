package io.github.omegadestroyer.pairfree.protocol.moondrop

/**
 * An audio file going to the earbuds' own storage (GAIA feature 29, commands 1 to 5; docs/moondrop/PROTOCOL.md section 14), as the Moondrop app's uploader sends it:
 * START with the file's index, size and name, then chunks one at a time, each answered before the next, then END with the whole file's CRC-32. The session holds one
 * of these while a transfer is going and turns each answer into the next message ([next]).
 *
 * The app's own uploads are MP3 (it encodes with LAME and the names end in `.mp3`), so a file that is not named so is not sent.
 */
internal class MoondropUpload(val index: Int, val name: String, private val data: ByteArray) {
    /** The session the earbuds named in their answer to START, or null before it. */
    var session: Int? = null
        private set

    private var chunk = DEFAULT_CHUNK
    private var offset = 0
    private var sequence = 0

    /** 0 before START is answered, 1 while chunks go, 2 once END is sent. */
    var phase: Int = 0
        private set

    /** The share of the file the earbuds have acknowledged, 0 to 100. */
    val percent: Int get() = if (data.isEmpty()) 0 else (offset.toLong() * 100 / data.size).toInt()

    /** How many times the message waiting for its answer has been sent. */
    var attempts: Int = 1

    fun start(): MoondropBody {
        val n = name.encodeToByteArray()
        return MoondropBody(COMMAND_START, le16(index) + le32(data.size.toLong()) + byteArrayOf(n.size.toByte()) + n)
    }

    /** The message that goes after an answer to the one before it: the first chunk after START's, each next one, then END. Null after END's answer. */
    fun next(reply: ByteArray): MoondropBody? {
        attempts = 1
        when (phase) {
            0 -> {
                session = sessionOf(reply)
                chunk = suggested(reply)
                phase = 1
                return current()
            }
            1 -> {
                offset = minOf(data.size, offset + lastLength)
                sequence++
                return if (offset >= data.size) end() else current()
            }
            else -> return null
        }
    }

    /** The message the last answer asked for again (a chunk or END that went unanswered). */
    fun again(): MoondropBody? = when (phase) {
        0 -> start()
        1 -> if (offset >= data.size) end() else current()
        else -> end()
    }

    fun abort(reason: Int = 0): MoondropBody = MoondropBody(COMMAND_ABORT, le16(index) + le16(reason))

    private var lastLength = 0

    private fun current(): MoondropBody {
        val length = minOf(chunk, data.size - offset)
        lastLength = length
        val body = le16(index) + le16(session ?: 0) + le16(sequence) + le32(offset.toLong()) + le16(length) + data.copyOfRange(offset, offset + length)
        return MoondropBody(COMMAND_CHUNK, body)
    }

    private fun end(): MoondropBody {
        phase = 2
        return MoondropBody(COMMAND_END, le16(index) + le16(session ?: 0) + le32(crc32(data)))
    }

    /** The session: bytes 2 and 3 of a reply of eleven bytes or more; in a shorter one bytes 2 and 3 when the first word echoes the file index, else the first two. */
    private fun sessionOf(reply: ByteArray): Int = when {
        reply.size >= FULL_REPLY -> u16(reply, 2)
        reply.size >= 4 && u16(reply, 0) == index -> u16(reply, 2)
        reply.size >= 2 -> u16(reply, 0)
        else -> 0
    }

    private fun suggested(reply: ByteArray): Int =
        if (reply.size >= FULL_REPLY) u16(reply, 4).takeIf { it > 0 }?.coerceAtMost(MAX_CHUNK) ?: DEFAULT_CHUNK else DEFAULT_CHUNK

    internal class MoondropBody(val command: Int, val payload: ByteArray)

    companion object {
        const val COMMAND_START = 1
        const val COMMAND_CHUNK = 2
        const val COMMAND_END = 3
        const val COMMAND_ABORT = 5

        /** The chunk the app uses until the earbuds suggest one. */
        const val DEFAULT_CHUNK = 44

        /** The most data one chunk carries here: the suggestion, kept under what a one-byte frame length holds with the 12 bytes of header. */
        const val MAX_CHUNK = 230

        private const val FULL_REPLY = 11

        /** The longest name the app takes, in UTF-8 bytes. */
        const val MAX_NAME = 240

        fun u16(b: ByteArray, at: Int): Int = (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8)

        fun le16(v: Int): ByteArray = byteArrayOf(v.toByte(), (v shr 8).toByte())

        fun le32(v: Long): ByteArray = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())

        /** The CRC-32 of [data] (reflected, polynomial EDB88320, initial FFFFFFFF, final XOR FFFFFFFF) as an unsigned number. */
        fun crc32(data: ByteArray): Long {
            var crc = 0xFFFFFFFFL
            for (b in data) {
                crc = crc xor (b.toLong() and 0xFF)
                repeat(8) { crc = if (crc and 1L != 0L) (crc ushr 1) xor 0xEDB88320L else crc ushr 1 }
            }
            return crc xor 0xFFFFFFFFL
        }
    }
}
