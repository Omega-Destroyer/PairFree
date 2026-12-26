package io.github.omegadestroyer.pairfree.linux

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.io.IOException

class LinuxProfileTest {
    @Test
    fun canonicalizesWhicheverFormTheBrandsTableWroteTheUuidIn() {
        val dashedUpper = "00001101-0000-1000-8000-00805F9B34FB"
        val compactLower = "0000110100001000800000805f9b34fb"

        assertEquals("00001101-0000-1000-8000-00805f9b34fb", LinuxProfile.canonicalUuid(dashedUpper))
        assertEquals("00001101-0000-1000-8000-00805f9b34fb", LinuxProfile.canonicalUuid(compactLower))
    }

    @Test
    fun objectPathIsStableForTheSameUuidWhicheverFormItWasWrittenIn() {
        val fromDashed = LinuxProfile.profilePath("00001101-0000-1000-8000-00805F9B34FB")
        val fromCompact = LinuxProfile.profilePath("0000110100001000800000805f9b34fb")

        assertEquals(fromDashed, fromCompact)
        assertEquals("/io/github/omegadestroyer/pairfree/profile/0000110100001000800000805f9b34fb", fromDashed)
    }

    @Test
    fun differentServicesGetDifferentProfilePaths() {
        val spp = LinuxProfile.profilePath("00001101-0000-1000-8000-00805F9B34FB")
        val other = LinuxProfile.profilePath("0000fdab-0000-1000-8000-00805f9b34fb")

        assertEquals(false, spp == other)
    }

    @Test
    fun rejectsAServiceUuidThatIsNotA128BitUuid() {
        assertFailsWith<IOException> { LinuxProfile.canonicalUuid("not-a-uuid") }
    }
}
