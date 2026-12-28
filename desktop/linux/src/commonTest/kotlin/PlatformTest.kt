@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.omegadestroyer.pairfree.linux

import kotlinx.cinterop.toKString
import platform.posix.getenv
import platform.posix.setenv
import platform.posix.unsetenv
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlatformTest {
    @Test
    fun recognisesTheAppImageRuntime() {
        val old = getenv("APPIMAGE")?.toKString()
        try {
            unsetenv("APPIMAGE")
            assertFalse(runningFromAppImage())
            setenv("APPIMAGE", "/tmp/PairFree.AppImage", 1)
            assertTrue(runningFromAppImage())
        } finally {
            if (old == null) unsetenv("APPIMAGE") else setenv("APPIMAGE", old, 1)
        }
    }

    @Test
    fun recognisesTheFlatpakSandboxByItsEnvironmentVariable() {
        // /.flatpak-info is the other half of runningFromFlatpak(); this test's container is not sandboxed, so
        // that file is never present here, and FLATPAK_ID alone is enough to exercise both branches.
        val old = getenv("FLATPAK_ID")?.toKString()
        try {
            unsetenv("FLATPAK_ID")
            assertFalse(runningFromFlatpak())
            setenv("FLATPAK_ID", "io.github.omegadestroyer.PairFree", 1)
            assertTrue(runningFromFlatpak())
        } finally {
            if (old == null) unsetenv("FLATPAK_ID") else setenv("FLATPAK_ID", old, 1)
        }
    }
}
