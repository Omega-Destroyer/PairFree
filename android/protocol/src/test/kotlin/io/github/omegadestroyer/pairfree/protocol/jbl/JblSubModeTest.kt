package io.github.omegadestroyer.pairfree.protocol.jbl

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.hexBytes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The noise cancelling modes of JBL's old Home screen (`ln.r`, the sports switch `ln.e0`; docs/jbl/PROTOCOL.md section 4.4) on the Club Pro+, the UA Project Rock and the
 * Live Pro+, which the product list's `dashboardModel.ancSubMode` names. Built from JBL Headphones 5.37.10's code (ClubProControl.setANCSubModes, BesDeviceStatusControl.setANCSubMode,
 * ln.r.w); no earbuds have answered them.
 */
class JblSubModeTest {
    private fun model(name: String) = JblModels.ALL.first { it.name == name }

    private fun packet(hex: String) = JblReader().feed(hex.hexBytes()).single()

    private fun JblFrame.hex() = bytes().joinToString("") { "%02x".format(it) }

    private fun row(s: JblSession, key: String) = s.groups.flatMap { it.settings }.firstOrNull { it.key == key }

    private fun raceSession(name: String, chip: String): JblSession {
        val s = JblSession(model(name))
        s.start()
        val text = chip.encodeToByteArray()
        s.receive(RacePacket(JblRace.NV_READ, byteArrayOf(text.size.toByte(), 0) + text, JblRace.TYPE_RESPONSE))
        return s
    }

    /** An unasked change of the noise filter, as the earbuds push it (module 5's status, the filter and the gain). */
    private fun JblSession.filter(f: Int) = RaceParser().feed(("055d06000109050000" + "%02x".format(f)).hexBytes()).forEach { receive(it) }

    @Test
    fun theModelsHaveTheModesTheirProductEntriesName() {
        assertEquals(listOf("everyday", "active"), model("JBL CLUB PRO+ TWS").ancSubModes)
        assertEquals(listOf("everyday", "active"), model("UA PROJECT ROCK").ancSubModes)
        assertEquals(listOf("everyday", "travel", "active"), model("JBL LIVE PRO+ TWS").ancSubModes)
        // The Tour One's own card (adaptive and everyday) and every other model keep what they had.
        assertTrue(model("JBL TOUR ONE").ancSubModes.isEmpty())
    }

    @Test
    fun theClubProPlusWritesTheSportsFilterAsActive() {
        // AB1568: the filter and the mode (0 noise cancelling); no gain, JBL's app disables it there.
        val s = raceSession("JBL CLUB PRO+ TWS", "AB1568")
        s.filter(JblRace.ANC_FILTER_ANC)
        assertEquals(Setting.Choice("jbl_anc_style", "everyday", listOf("everyday", "active")), row(s, "jbl_anc_style"))
        val active = s.change(SettingChange.Choice("jbl_anc_style", "active"))!!.map { it.hex() }
        assertEquals(listOf("055a0600060e000a0200"), active)
        assertEquals("active", (row(s, "jbl_anc_style") as Setting.Choice).value)
        assertEquals(listOf("055a0600060e000a0100"), s.change(SettingChange.Choice("jbl_anc_style", "everyday"))!!.map { it.hex() })
        // The earbuds report the sports filter as noise cancelling with the Active mode.
        s.filter(JblRace.ANC_FILTER_ANC_SPORTS)
        assertEquals("active", (row(s, "jbl_anc_style") as Setting.Choice).value)
        assertEquals(io.github.omegadestroyer.pairfree.protocol.Value.Number(Command.ANC_MODE.labels.entries.first { it.value == "anc" }.key), s.state.values[Command.ANC_MODE])
    }

    @Test
    fun theAb155xSendsTheNoiseGainAfterTheFilter() {
        val s = raceSession("JBL CLUB PRO+ TWS", "AB1552")
        s.filter(JblRace.ANC_FILTER_ANC)
        // Filter 2, then the gain command (0E06 00 0F, -10 dB in hundredths, low byte first): 18 FC.
        assertEquals(listOf("055a0500060e000a02", "055a0600060e000f18fc"), s.change(SettingChange.Choice("jbl_anc_style", "active"))!!.map { it.hex() })
        // Everyday is -15 dB: 0xFA24.
        assertEquals(listOf("055a0500060e000a01", "055a0600060e000f24fa"), s.change(SettingChange.Choice("jbl_anc_style", "everyday"))!!.map { it.hex() })
        assertTrue(s.allowed(RacePacket.of(JblRace.ANC, 0, JblRace.ANC_GAIN, 0x18, 0xFC)))
    }

    @Test
    fun theAb1562TakesItsOwnForm() {
        val s = raceSession("JBL CLUB PRO+ TWS", "AB1562E")
        s.filter(JblRace.ANC_FILTER_ANC)
        // Mode 1 and the sync byte, as for plain noise cancelling on that chip.
        assertEquals(listOf("055a0700060e000a020101"), s.change(SettingChange.Choice("jbl_anc_style", "active"))!!.map { it.hex() })
    }

    @Test
    fun theLiveProPlusTakesCommand91sSubModes() {
        val s = JblSession(model("JBL LIVE PRO+ TWS"))
        assertTrue("aa910101" in s.start().map { it.hex() }, "the sub-mode is asked for")
        // Noise cancelling off (status type 31), the sub-mode answer: everyday (2).
        s.receive(packet("aa220231" + "00"))
        s.receive(packet("aa91020202"))
        assertEquals(Setting.Choice("jbl_anc_style", "everyday", listOf("everyday", "travel", "active")), row(s, "jbl_anc_style"))
        // Picking a mode with noise cancelling off turns it on first (ln.r.w): the old command 31, then the sub-mode.
        assertEquals(listOf("aa310101", "aa91020003"), s.change(SettingChange.Choice("jbl_anc_style", "travel"))!!.map { it.hex() })
        s.receive(packet("aa220231" + "01"))
        assertEquals(listOf("aa91020004"), s.change(SettingChange.Choice("jbl_anc_style", "active"))!!.map { it.hex() })
        // The sports value (1) shows as Active, as the app's pop-up does.
        s.receive(packet("aa91020201"))
        assertEquals("active", (row(s, "jbl_anc_style") as Setting.Choice).value)
        assertNull(s.change(SettingChange.Choice("jbl_anc_style", "adaptive")), "not one of the model's modes")
    }

    @Test
    fun theUaProjectRockHasEverydayAndActive() {
        val s = JblSession(model("UA PROJECT ROCK"))
        s.start()
        s.receive(packet("aa91" + "07" + "12" + "01010200" + "0300"))
        s.receive(packet("aa91020200"))
        assertEquals(Setting.Choice("jbl_anc_style", "everyday", listOf("everyday", "active")), row(s, "jbl_anc_style"))
        // Noise cancelling is on: the sub-mode alone goes out.
        assertEquals(listOf("aa91020004"), s.change(SettingChange.Choice("jbl_anc_style", "active"))!!.map { it.hex() })
    }
}
