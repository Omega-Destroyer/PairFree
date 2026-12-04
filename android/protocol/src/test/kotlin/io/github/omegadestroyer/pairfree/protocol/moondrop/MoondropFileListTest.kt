package io.github.omegadestroyer.pairfree.protocol.moondrop

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

private fun String.bytes() = replace(" ", "").let { s -> ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() } }
private fun ascii(s: String) = s.map { "%02x".format(it.code) }.joinToString("")

/** The file list reply's layouts (docs/moondrop/PROTOCOL.md section 14), with replies built by hand; none is a capture from earbuds. */
class MoondropFileListTest {
    private fun names(hex: String) = MoondropFileList.decode(hex.bytes())?.map { it.name }

    @Test
    fun theAreaAndCountHeaderWithIndexedRecords() {
        assertEquals(listOf("rain", "ocean"), names("00 02 0000 04 ${ascii("rain")} 0100 05 ${ascii("ocean")}"))
        assertEquals(listOf(0, 1), MoondropFileList.decode("00 02 0000 04 ${ascii("rain")} 0100 05 ${ascii("ocean")}".bytes())!!.map { it.index })
    }

    @Test
    fun theOtherLayoutsAreReadWhenTheyReadWhole() {
        assertEquals(listOf("wind"), names("04 ${ascii("wind")}"))
        assertEquals(listOf("a1", "b2"), names("02 02 ${ascii("a1")} 02 ${ascii("b2")}"))
        assertEquals(listOf("fire"), names("01 04 ${ascii("fire")}"))
    }

    @Test
    fun anEmptyReplyIsAnEmptyListAndGarbageIsNoList() {
        assertEquals(emptyList<String>(), names(""))
        assertNull(names("05 ff ff"))
        // A record running past the end, or a name with a control byte, is refused.
        assertNull(names("00 01 0000 09 ${ascii("rain")}"))
        assertNull(names("00 01 0000 04 41 42 01 43"))
    }
}
