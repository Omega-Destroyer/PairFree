package io.github.omegadestroyer.pairfree.linux

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class UpdateCleanUpTest {
    @Test
    fun removesTheCopiesAnUpdateLeavesBesideTheProgram() {
        withFolder("cleanup") { dir ->
            val exe = Path(dir, "PairFree.kexe")
            val leftovers = listOf(".old", ".new", ".tmp").map { Path(dir, "PairFree.kexe$it") }
            for (path in listOf(exe) + leftovers) SystemFileSystem.sink(path).buffered().use { it.writeString("x") }

            cleanUpBeside(exe.toString())

            assertTrue(SystemFileSystem.exists(exe))
            for (leftover in leftovers) assertFalse(SystemFileSystem.exists(leftover), leftover.toString())
        }
    }

    @Test
    fun leavesFilesWithOtherNamesAlone() {
        withFolder("other") { dir ->
            val exe = Path(dir, "PairFree.kexe")
            val backup = Path(dir, "PairFree.kexe.bak")
            for (path in listOf(exe, backup)) SystemFileSystem.sink(path).buffered().use { it.writeString("x") }

            cleanUpBeside(exe.toString())

            assertTrue(SystemFileSystem.exists(exe))
            assertTrue(SystemFileSystem.exists(backup))
        }
    }

    @Test
    fun findsTheProgramItIsRunningFrom() {
        val path = programPath()
        assertNotNull(path)
        assertTrue(path.startsWith("/"), path)
        assertTrue(SystemFileSystem.exists(Path(path)), path)
    }

    private fun <T> withFolder(name: String, block: (Path) -> T): T {
        val dir = Path("build/update-cleanup-test-$name-${Random.nextInt(0, Int.MAX_VALUE)}")
        SystemFileSystem.createDirectories(dir)
        try {
            return block(dir)
        } finally {
            deleteRecursively(dir)
        }
    }

    private fun deleteRecursively(path: Path) {
        val metadata = SystemFileSystem.metadataOrNull(path) ?: return
        if (metadata.isDirectory) {
            for (child in SystemFileSystem.list(path)) deleteRecursively(child)
        }
        SystemFileSystem.delete(path)
    }
}
