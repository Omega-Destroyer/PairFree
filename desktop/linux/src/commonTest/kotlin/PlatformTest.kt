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
}
