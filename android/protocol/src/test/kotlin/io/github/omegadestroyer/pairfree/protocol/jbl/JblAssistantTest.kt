package io.github.omegadestroyer.pairfree.protocol.jbl

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.hexBytes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The voice assistant the earbuds are set to (docs/jbl/PROTOCOL.md section 4.20): `AA 34 01 <value>`, the holds of the touch sets rewritten as `gs.m` and `sp.a.b` rewrite them, the
 * hot word mode for Alexa, and on the Airoha models Airoha's NV key. Built from JBL Headphones 5.37.10's code; no earbuds have answered it.
 */
class JblAssistantTest {
    private fun model(name: String) = JblModels.ALL.first { it.name == name }

    private fun packet(hex: String) = JblReader().feed(hex.hexBytes()).single()

    private fun JblFrame.hex() = bytes().joinToString("") { "%02x".format(it) }

    private fun row(s: JblSession, key: String) = s.groups.flatMap { it.settings }.firstOrNull { it.key == key }

    /** The whole status with [assistant] in the byte after the EQ preset. */
    private fun JblSession.status(assistant: String) = receive(packet("aa22" + "09" + "30" + "00" + "00" + "00" + "00" + assistant + "00" + "00" + "01"))

    @Test
    fun theChoiceIsOneByteOfCommand34() {
        val s = JblSession(model("JBL TUNE230NC TWS"))
        assertNull(row(s, "jbl_assistant"), "nothing until the status says")
        s.status("df")
        assertEquals(Setting.Choice("jbl_assistant", "phone", listOf("phone", "google", "alexa")), row(s, "jbl_assistant"))
        // The touch controls are not known yet: only the choice goes, and the earbuds are asked for it (status type 35) and for the gestures.
        assertEquals(listOf("aa340101"), s.change(SettingChange.Choice("jbl_assistant", "google"))!!.map { it.hex() })
        assertEquals("google", (row(s, "jbl_assistant") as Setting.Choice).value)
        assertEquals(listOf("aa210135", "aa770201ff"), s.takeReadBacks().map { it.hex() })
        s.receive(packet("aa2202" + "3502"))
        assertEquals("alexa", (row(s, "jbl_assistant") as Setting.Choice).value)
        assertEquals(listOf("aa3401df"), s.change(SettingChange.Choice("jbl_assistant", "phone"))!!.map { it.hex() })
        assertNull(s.change(SettingChange.Choice("jbl_assistant", "xiaowei")), "the page does not offer Xiaowei")
    }

    @Test
    fun anotherAssistantMovesTheHoldOfThePlaybackSetOnly() {
        val s = JblSession(model("JBL TUNE230NC TWS"))
        // The left earbud on playback with the phone's assistant, the right one on volume.
        s.receive(packet("aa7711" + "01" + "060a" + "0705" + "0806" + "0ca1" + "0901" + "0a02" + "0b00" + "0ea1"))
        s.status("df")
        // Google Assistant: the playback side holds 164 (gestures 06, 07, 08 and 0C); the volume side keeps what it has; then the choice.
        val google = s.change(SettingChange.Choice("jbl_assistant", "google"))!!.map { it.hex() }
        assertEquals(listOf("aa7709" + "00" + "060a" + "0705" + "0806" + "0ca4", "aa340101"), google)
        // Back to the phone's own: both sides are written for it, each as its set.
        val phone = s.change(SettingChange.Choice("jbl_assistant", "phone"))!!.map { it.hex() }
        assertEquals(listOf("aa7711" + "00" + "060a" + "0705" + "0806" + "0ca1" + "0901" + "0a02" + "0b00" + "0ea1", "aa3401df"), phone)
        // The reads that follow: the status type, and the gestures.
        assertEquals(listOf("aa210135", "aa7702" + "01ff"), s.takeReadBacks().map { it.hex() }.distinct())
    }

    @Test
    fun alexaTurnsTheHotWordOnWhereTheModelHasIt() {
        val s = JblSession(model("JBL Live 670NC"))
        assertTrue("aa920101" in s.start().map { it.hex() }, "the hot word mode is read")
        s.status("df")
        // The headphones whose product entry has a customized gesture page: the right side's playback set with the assistant's hold, the hot word, the choice.
        val alexa = s.change(SettingChange.Choice("jbl_assistant", "alexa"))!!.map { it.hex() }
        assertEquals(listOf("aa7709" + "00" + "090a" + "0a05" + "0b06" + "0ea6", "aa92030002" + "01", "aa340102"), alexa)
        // The switch shows once the earbuds answer the hot word read (sub-command, voice assistant, status).
        s.receive(packet("aa9203" + "010200"))
        assertEquals(Setting.Toggle("jbl_hotword", false), row(s, "jbl_hotword"))
        assertEquals(listOf("aa92030002" + "01"), s.change(SettingChange.Toggle("jbl_hotword", true))!!.map { it.hex() })
        // Without Alexa as the assistant the switch is hidden.
        s.receive(packet("aa9203" + "010201"))
        s.change(SettingChange.Choice("jbl_assistant", "google"))
        assertNull(row(s, "jbl_hotword"))
    }

    @Test
    fun alexaIsOnlyOfferedWhereJblsPageOffersIt() {
        for (name in listOf("JBL Tune 245NC TWS", "JBL Live 775NC", "JBL Tune 775NC", "JBL Tune 777NC", "JBL Endurance Peak 3", "JBL TUNE FLEX")) {
            assertFalse("alexa" in model(name).assistants, name)
        }
        // The Tune Beam and Tune Buds depend on the firmware: newer than 2.0.0 and 4.0.0.
        assertEquals("2.0.0", model("JBL TUNE BEAM").alexaAfter)
        assertEquals("4.0.0", model("JBL TUNE BUDS").alexaAfter)
        val s = JblSession(model("JBL TUNE BEAM"))
        s.receive(packet("aa12" + "1d" + "00".repeat(16) + "bb20" + "00".repeat(8) + "010203"))
        s.status("df")
        assertEquals(listOf("phone", "google"), (row(s, "jbl_assistant") as Setting.Choice).options)
        s.receive(packet("aa12" + "1d" + "00".repeat(16) + "bb20" + "00".repeat(8) + "030000"))
        assertEquals(listOf("phone", "google", "alexa"), (row(s, "jbl_assistant") as Setting.Choice).options)
    }

    @Test
    fun theHoldRewriteFollowsSpABAndLeavesWhatItDoesNotKnow() {
        // Both sides' sets with the phone's own assistant: volume with the Quantum's low latency switch, the noise set with the tap it has, an unknown side left alone.
        val current = mapOf(1 to 1, 3 to 2, 7 to 14, 49 to 0, 2 to 9, 4 to 4, 8 to 0, 50 to 0)
        val rewritten = JblAssistant.rewrite(JblAssistant.PHONE, true, true) { current[it] }.sortedBy { it.first }
        // Left: volume with the low latency switch on the triple tap; right: the noise set keeping its tap (9) with the ULL switch; the hold is the phone's own, and 5 and 6 are 0 on Airoha.
        assertEquals(listOf(1 to 1, 2 to 9, 3 to 2, 4 to 4, 5 to 0, 6 to 0, 7 to 14, 8 to 14, 49 to 161, 50 to 161), rewritten)
        // The sports set is left as it is, and a side with nothing known is skipped.
        val sports = mapOf(1 to 15)
        assertTrue(JblAssistant.rewrite(JblAssistant.PHONE, false, false) { sports[it] }.isEmpty())
        assertTrue(JblAssistant.rewrite(JblAssistant.GOOGLE, false, false) { null }.isEmpty())
        // Google Assistant on the voice assistant set is not rewritten (only playback sets are), the playback set takes 164 and the headphones' right side the same.
        assertEquals(listOf(1 to 10, 3 to 5, 7 to 6, 49 to 164), JblAssistant.rewrite(JblAssistant.GOOGLE, false, false) { mapOf(1 to 10, 49 to 161)[it] })
        assertEquals(listOf(2 to 10, 4 to 5, 8 to 6, 50 to 168), JblAssistant.headband(JblAssistant.AIROHA_XIAOWEI))
        // The phone's own assistant on Airoha includes Xiaowei's first number.
        assertTrue(JblAssistant.isPhone(JblAssistant.XIAOWEI, true))
        assertFalse(JblAssistant.isPhone(JblAssistant.XIAOWEI, false))
    }

    // ---- Airoha ----

    private fun nvRead(data: String) = RacePacket(JblRace.NV_READ, ("%02x00".format(data.length / 2) + data).hexBytes(), JblRace.TYPE_RESPONSE)

    private fun ok(id: Int) = RacePacket(id, byteArrayOf(0), JblRace.TYPE_RESPONSE)

    private fun raceSession(name: String, chip: String): JblSession {
        val s = JblSession(model(name))
        s.start()
        val text = chip.encodeToByteArray()
        s.receive(RacePacket(JblRace.NV_READ, byteArrayOf(text.size.toByte(), 0) + text, JblRace.TYPE_RESPONSE))
        return s
    }

    @Test
    fun theAirohaModelsKeepTheAssistantInAnNvKey() {
        val s = raceSession("JBL Tune 670NC", "AB1585")
        // The chip is known: the key is read (F2EA, 1000 bytes), as the SDK's MmiStageGetVaIndex does.
        val read = RacePacket.nvRead(JblRace.NV_ASSISTANT, 1000)
        assertTrue(s.takeOutbox().any { it.hex() == read.hex() })
        assertNull(row(s, "jbl_assistant"))
        s.receive(nvRead("01"))
        assertEquals(Setting.Choice("jbl_assistant", "google", listOf("phone", "google", "alexa")), row(s, "jbl_assistant"))
        s.takeOutbox()
        // Alexa is index 0: the key written, then reloaded; headphones have no other earbud to relay to.
        val first = s.change(SettingChange.Choice("jbl_assistant", "alexa"))!!.single()
        assertEquals(RacePacket(JblRace.NV_WRITE, byteArrayOf(0xEA.toByte(), 0xF2.toByte(), 0)).hex(), first.hex())
        assertTrue(s.allowed(first))
        s.receive(ok(JblRace.NV_WRITE))
        val reload = s.takeOutbox().single()
        assertEquals(RacePacket(JblRace.NV_RELOAD, byteArrayOf(0xEA.toByte(), 0xF2.toByte())).hex(), reload.hex())
        assertTrue(s.allowed(reload))
        s.receive(ok(JblRace.NV_RELOAD))
        // Then the key is read again to confirm.
        assertEquals(read.hex(), s.takeOutbox().single().hex())
        s.receive(nvRead("00"))
        assertEquals("alexa", (row(s, "jbl_assistant") as Setting.Choice).value)
        // An unwritten key (no data) is the phone's own.
        assertEquals(JblAssistant.PHONE, JblAirohaAssistant.toNumber(0xFF))
        assertEquals(0xFF, JblAirohaAssistant.toByte(JblAssistant.PHONE))
        assertEquals(2, JblAirohaAssistant.toByte(JblAssistant.AIROHA_XIAOWEI))
    }

    @Test
    fun theAb1562HasNoAssistant() {
        val s = raceSession("JBL Tune 670NC", "AB1562E")
        assertTrue(s.takeOutbox().none { it.hex() == RacePacket.nvRead(JblRace.NV_ASSISTANT, 1000).hex() }, "JBL's adapter for that chip does nothing")
        assertNull(row(s, "jbl_assistant"))
    }

    @Test
    fun earbudsWriteToTheOtherEarbudFirstAndAgreeOnTheRead() {
        // Driven by hand: the destination, the relayed write, the write, the relayed reload and the reload.
        val w = JblAirohaAssistant.write(true, JblAssistant.GOOGLE)
        val sent = mutableListOf<RacePacket>()
        sent += w.start()!!
        assertEquals(JblRace.RELAY_DST, sent.last().id)
        val dst = "00000508".hexBytes()
        assertTrue(w.receive(RacePacket(JblRace.RELAY_DST, dst, JblRace.TYPE_RESPONSE)) { sent += it })
        // The relay: the destination (05 08), then the NV write frame itself.
        val inner = RacePacket(JblRace.NV_WRITE, byteArrayOf(0xEA.toByte(), 0xF2.toByte(), 1))
        assertEquals(RacePacket(JblRace.RELAY, "0508".hexBytes() + inner.bytes()).hex(), sent.last().hex())
        assertNotNull(sent.last())
        assertFalse(w.done)
    }
}
