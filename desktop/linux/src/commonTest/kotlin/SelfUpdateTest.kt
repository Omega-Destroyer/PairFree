package io.github.omegadestroyer.pairfree.linux

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SelfUpdateTest {
    @Test
    fun extractsTheProgramFromTheReleaseTarball() {
        withFolder("extract") { dir ->
            val payload = Path(dir, "PairFree")
            write(payload, "new")
            val archive = Path(dir, "PairFree-9.9.9-linux-x86_64.tar.gz")
            assertNotNull(capture(listOf("tar", "-czf", archive.toString(), "-C", dir.toString(), "PairFree")))
            SystemFileSystem.delete(payload)
            val folder = Path(dir, "out")
            SystemFileSystem.createDirectories(folder)

            val fresh = SelfUpdate.extract(archive, folder)

            assertNotNull(fresh)
            assertEquals("new", read(fresh))
        }
    }

    @Test
    fun aRestartIsRequestedOnce() {
        assertFalse(takeRestartAfterUpdate())
        requestRestartAfterUpdate()
        assertTrue(takeRestartAfterUpdate())
        assertFalse(takeRestartAfterUpdate())
    }

    @Test
    fun replacesTheProgramAndKeepsTheOldCopy() {
        withFolder("replace") { dir ->
            val exe = Path(dir, "PairFree.kexe")
            val fresh = Path(dir, "fresh")
            write(exe, "old")
            write(fresh, "new")

            assertNull(SelfUpdate.replaceProgram(exe.toString(), fresh))

            assertEquals("new", read(exe))
            assertEquals("old", read(Path("$exe.old")))
        }
    }

    private fun withFolder(name: String, block: (Path) -> Unit) {
        val dir = Path("build/self-update-test-$name-${Random.nextInt(0, Int.MAX_VALUE)}")
        SystemFileSystem.createDirectories(dir)
        try {
            block(dir)
        } finally {
            deleteRecursively(dir)
        }
    }

    private fun write(path: Path, text: String) = SystemFileSystem.sink(path).buffered().use { it.writeString(text) }

    private fun read(path: Path) = SystemFileSystem.source(path).buffered().use { it.readString() }

    private fun deleteRecursively(path: Path) {
        val metadata = SystemFileSystem.metadataOrNull(path) ?: return
        if (metadata.isDirectory) {
            for (child in SystemFileSystem.list(path)) deleteRecursively(child)
        }
        SystemFileSystem.delete(path)
    }
}
