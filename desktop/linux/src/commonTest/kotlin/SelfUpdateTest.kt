package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.shell.ReleaseInfo
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.write
import kotlinx.io.writeString
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SelfUpdateTest {
    // Throwaway P-256 key and its signature over "the release", made with tools/release_signing.py's algorithm.
    private val keyX = "8c89691f00105aa6546ae6ed87ab598562ccc934cee861603cbffd4b9fd97de0"
    private val keyY = "6430ad89ea4c7b5269d984211697cf5a4d1537f753d26d5801e2938608eeaae1"
    private val wrongX = "ada710dea5cf4efd10f22d60867b479ea2e36769b06f6d3b38c54a7bb606914a"
    private val wrongY = "798ac2326899098fbc9a73f7a4b3b73db32a310724e1b8a6dc52994feb220aa0"
    private val signature = hex("8d162ea7749573e1ccc7b02ac29443d00b8426bacb878747d3e24c4ccff7bdc8b0695be7057a222ff00b34d84fde8d52db10a5a1fcd39d52a4a1751ca90c6906")

    @Test
    fun extractsTheProgramFromTheReleaseTarball() {
        withFolder("extract") { dir ->
            val root = Path(dir, "PairFree-9.9.9")
            SystemFileSystem.createDirectories(root)
            write(Path(root, "PairFree"), "new")
            val archive = Path(dir, "PairFree-9.9.9-linux-x86_64.tar.gz")
            assertNotNull(capture(listOf("tar", "-czf", archive.toString(), "-C", dir.toString(), "PairFree-9.9.9")))
            val folder = Path(dir, "out")
            SystemFileSystem.createDirectories(folder)

            val fresh = SelfUpdate.extract(archive, folder, "9.9.9")

            assertNotNull(fresh)
            assertEquals("new", read(fresh))
        }
    }

    @Test
    fun refusesATarballWithoutTheVersionFolder() {
        withFolder("extract-layout") { dir ->
            write(Path(dir, "PairFree"), "new")
            val archive = Path(dir, "PairFree-9.9.9-linux-x86_64.tar.gz")
            assertNotNull(capture(listOf("tar", "-czf", archive.toString(), "-C", dir.toString(), "PairFree")))
            val folder = Path(dir, "out")
            SystemFileSystem.createDirectories(folder)

            assertNull(SelfUpdate.extract(archive, folder, "9.9.9"))
        }
    }

    @Test
    fun refusesATarballWithAnotherMember() {
        withFolder("extract-extra") { dir ->
            val root = Path(dir, "PairFree-9.9.9")
            SystemFileSystem.createDirectories(root)
            write(Path(root, "PairFree"), "new")
            write(Path(dir, "other"), "x")
            val archive = Path(dir, "PairFree-9.9.9-linux-x86_64.tar.gz")
            assertNotNull(capture(listOf("tar", "-czf", archive.toString(), "-C", dir.toString(), "PairFree-9.9.9", "other")))
            val folder = Path(dir, "out")
            SystemFileSystem.createDirectories(folder)

            assertNull(SelfUpdate.extract(archive, folder, "9.9.9"))
        }
    }

    @Test
    fun acceptsAGoodSignatureAndRejectsTamperingAndAnotherKey() {
        withFolder("verify") { dir ->
            val archive = Path(dir, "PairFree.tar.gz")
            write(archive, "the release")
            assertTrue(SelfUpdate.verify(archive, signature, dir, keyX, keyY))
            write(archive, "the tampered release")
            assertFalse(SelfUpdate.verify(archive, signature, dir, keyX, keyY))
            write(archive, "the release")
            assertFalse(SelfUpdate.verify(archive, signature, dir, wrongX, wrongY))
            assertFalse(SelfUpdate.verify(archive, signature.copyOf(63), dir, keyX, keyY))
        }
    }

    @Test
    fun aFailedInstallLeavesTheProgramAlone() {
        withFolder("install") { dir ->
            val exe = Path(dir, "PairFree.kexe")
            write(exe, "old")
            val release = ReleaseInfo(
                "9.9.9",
                "https://example/page",
                "https://example/PairFree-9.9.9-linux-x86_64.tar.gz",
                "https://example/PairFree-9.9.9-linux-x86_64.tar.gz.sig",
            )
            val reason = SelfUpdate.install(
                release,
                download = { _, target ->
                    if (target.toString().endsWith(".sig")) write(target, signature) else write(target, "tampered")
                    true
                },
                executable = { exe.toString() },
                keyX = keyX,
                keyY = keyY,
            )

            assertEquals("signature does not match", reason)
            assertEquals("old", read(exe))
        }
    }

    @Test
    fun anAppImageIsCheckedAndThenReplacesTheAppImageFileItself() {
        withFolder("appimage") { dir ->
            val appImage = Path(dir, "PairFree.AppImage")
            write(appImage, "old")
            val release = ReleaseInfo(
                "9.9.9",
                "https://example/page",
                "https://example/PairFree-9.9.9-linux-x86_64.AppImage",
                "https://example/PairFree-9.9.9-linux-x86_64.AppImage.sig",
            )
            val ok = SelfUpdate.install(
                release,
                download = { _, target ->
                    if (target.toString().endsWith(".sig")) write(target, signature) else write(target, "the release")
                    true
                },
                executable = { appImage.toString() },
                appImage = true,
                keyX = keyX,
                keyY = keyY,
            )
            assertNull(ok)
            assertEquals("the release", read(appImage))

            write(appImage, "old")
            val tampered = SelfUpdate.install(
                release,
                download = { _, target ->
                    if (target.toString().endsWith(".sig")) write(target, signature) else write(target, "tampered")
                    true
                },
                executable = { appImage.toString() },
                appImage = true,
                keyX = keyX,
                keyY = keyY,
            )
            assertEquals("signature does not match", tampered)
            assertEquals("old", read(appImage))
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
    fun doesNotFollowASymlinkedNewFile() {
        withFolder("symlink") { dir ->
            val exe = Path(dir, "PairFree.kexe")
            val elsewhere = Path(dir, "elsewhere")
            val fresh = Path(dir, "fresh")
            write(exe, "old")
            write(elsewhere, "safe")
            write(fresh, "new")
            assertNotNull(capture(listOf("ln", "-s", elsewhere.toString(), "$exe.new")))

            assertNotNull(SelfUpdate.replaceProgram(exe.toString(), fresh))

            assertEquals("safe", read(elsewhere))
            assertEquals("old", read(exe))
        }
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

    private fun write(path: Path, bytes: ByteArray) = SystemFileSystem.sink(path).buffered().use { it.write(bytes) }

    private fun read(path: Path) = SystemFileSystem.source(path).buffered().use { it.readString() }

    private fun hex(text: String): ByteArray = ByteArray(text.length / 2) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun deleteRecursively(path: Path) {
        val metadata = SystemFileSystem.metadataOrNull(path)
        if (metadata?.isDirectory == true) {
            for (child in SystemFileSystem.list(path)) deleteRecursively(child)
        }
        try {
            SystemFileSystem.delete(path, mustExist = false)
        } catch (_: Exception) {
        }
    }
}
