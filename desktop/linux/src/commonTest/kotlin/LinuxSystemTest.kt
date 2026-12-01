package io.github.omegadestroyer.pairfree.linux

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinuxSystemTest {
    @Test
    fun aProfileNameReachesTheProgramAsItIsAndIsNeverRun() {
        val name = "a\$(echo ran)`echo ran`;'\" b"

        assertEquals(name, capture(listOf("printf", "%s", name)))
        assertEquals("--filename=$name", FileDialogs.zenitySave(name).last())
        assertEquals("./-x", FileDialogs.kdialogSave("-x").last())
    }

    @Test
    fun aProgramThatFailsOrIsMissingGivesNothing() {
        assertNull(capture(listOf("false")))
        assertNull(capture(listOf("pairfree-no-such-program")))
        assertFalse(hasProgram("pairfree-no-such-program"))
        assertTrue(hasProgram("printf"))
    }

    @Test
    fun readsEachChannelsVolumeFromPactl() {
        val stereo = "Volume: front-left: 32768 /  50% / -18.06 dB,   front-right: 19661 /  30% / -31.37 dB\n        balance -0.40\n"

        assertEquals(listOf(32768, 19661), sinkVolume(stereo))
        assertEquals(listOf(65536), sinkVolume("Volume: mono: 65536 / 100% / 0.00 dB"))
        assertNull(sinkVolume("Failure: No such entity"))
    }

    @Test
    fun onlyAStreamThatIsNotPausedCountsAsSound() {
        assertFalse(soundIsPlaying(""))
        assertFalse(soundIsPlaying("Sink Input #5\n\tCorked: yes\n"))
        assertTrue(soundIsPlaying("Sink Input #5\n\tCorked: yes\nSink Input #6\n\tCorked: no\n"))
    }

    @Test
    fun aServiceWrittenInCapitalsIsFoundAmongBlueZsLowercaseOnes() {
        val service = "5052494d-2dab-0341-6972-6f6861424c45"
        val notify = "43484152-2dab-3141-6972-6f6861424c45"
        val objects = GattObjects(
            listOf(BluezService("/dev/service1", service)),
            listOf(BluezCharacteristic("/dev/service2/char1", notify, 23), BluezCharacteristic("/dev/service1/char1", notify, 23)),
        )

        assertEquals("/dev/service1/char1", objects.characteristic(service.uppercase(), notify.uppercase())?.path)
        assertNull(objects.characteristic("0000fdce-0000-1000-8000-00805f9b34fb", notify, onlyThere = true))
    }

    @Test
    fun theDesktopsOwnBluetoothSettingsComeFirst() {
        assertEquals("systemsettings", bluetoothSettingsCommands("KDE").first().first())
        assertEquals("gnome-control-center", bluetoothSettingsCommands("ubuntu:GNOME").first().first())
    }
}
