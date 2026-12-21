@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.shell.ReleaseInfo
import io.github.omegadestroyer.pairfree.shell.UpdateKey
import io.github.omegadestroyer.pairfree.shell.Updates
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.set
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import kotlinx.io.writeString
import platform.posix.O_CREAT
import platform.posix.O_NOFOLLOW
import platform.posix.O_TRUNC
import platform.posix.O_WRONLY
import platform.posix.close as closeFile
import platform.posix.fchmod as fchmodFile
import platform.posix.fsync as fsyncFile
import platform.posix.getenv
import platform.posix.mkdtemp
import platform.posix.open as openFile
import platform.posix.rename
import platform.posix.write as writeFile

/**
 * The update check and the swap of the program on Linux. The release tarball (or, when running from an AppImage, the AppImage) and its
 * signature come from GitHub over HTTPS; only a file whose signature checks against the release key the program carries is installed.
 */
internal object SelfUpdate {
    private const val MAX_BYTES = 200L * 1024 * 1024
    private const val MAX_BYTES_TEXT = "209715200"
    private const val NOT_WRITABLE = "the program's folder is not writable, use the installer"

    fun fetchLatestRelease(): ReleaseInfo? {
        val text = downloadText(Updates.LATEST_URL) ?: return null
        return Updates.parseLatest(text) {
            if (runningFromAppImage()) Updates.linuxAppImageName(it, linuxArch()) else Updates.linuxProgramName(it, linuxArch())
        }
    }

    /**
     * Downloads [release]'s tarball and signature, checks the signature, replaces the running program and returns null.
     * Otherwise returns a short reason for the screen. The settings file is never touched.
     */
    internal fun install(
        release: ReleaseInfo,
        download: (String, Path) -> Boolean = { url, target -> downloadFile(url, target) },
        executable: () -> String? = ::installedProgramPath,
        appImage: Boolean = runningFromAppImage(),
        keyX: String = UpdateKey.X,
        keyY: String = UpdateKey.Y,
    ): String? {
        if (keyX.length != 64 || keyY.length != 64) return "no key"
        val programUrl = release.programUrl ?: return "no program in the release"
        val signatureUrl = release.signatureUrl ?: return "no signature"
        if (!programUrl.startsWith("https://") || !signatureUrl.startsWith("https://")) return "the release files are not https"
        if (!hasProgram("openssl")) return "openssl is needed to check the update"
        if (!appImage && !hasProgram("tar")) return "tar is needed to unpack the update"

        val folder = temporaryFolder() ?: return "could not create a temporary folder"
        try {
            val archiveName = if (appImage) "PairFree.AppImage" else "PairFree.tar.gz"
            val archive = Path(folder, archiveName)
            val signature = Path(folder, "$archiveName.sig")
            if (!download(programUrl, archive)) return "download failed"
            if (!download(signatureUrl, signature)) return "signature download failed"
            val bytes = readBytes(signature)
            if (bytes.size != 64) return "the signature is ${bytes.size} bytes, not 64"
            if (!verify(archive, bytes, folder, keyX, keyY)) return "signature does not match"
            // An AppImage is the program itself: its signature was checked above, so it goes into the old file's place as it is.
            val fresh = if (appImage) archive else extract(archive, folder, release.version) ?: return "could not unpack the update"
            val exe = executable() ?: return "could not find the program"
            return replaceProgram(exe, fresh)
        } finally {
            deleteRecursively(folder)
        }
    }

    /** Puts [fresh] in [executable]'s place, keeping the old program as `.old` for the next start to remove. */
    internal fun replaceProgram(executable: String, fresh: Path): String? {
        val next = Path("$executable.new")
        val old = Path("$executable.old")
        val data = try {
            readBytes(fresh)
        } catch (_: Exception) {
            return NOT_WRITABLE
        }
        // O_NOFOLLOW: a `.new` someone left as a symlink must not redirect the write outside the program's folder.
        if (!writeNew(next, data)) return NOT_WRITABLE
        return try {
            SystemFileSystem.delete(old, mustExist = false)
            if (rename(executable, old.toString()) != 0) {
                SystemFileSystem.delete(next, mustExist = false)
                return NOT_WRITABLE
            }
            if (rename(next.toString(), executable) != 0) {
                rename(old.toString(), executable)
                SystemFileSystem.delete(next, mustExist = false)
                return NOT_WRITABLE
            }
            return null
        } catch (_: Exception) {
            try {
                SystemFileSystem.delete(next, mustExist = false)
            } catch (_: Exception) {
            }
            NOT_WRITABLE
        }
    }

    private fun writeNew(path: Path, data: ByteArray): Boolean {
        val fd = openFile(path.toString(), O_WRONLY or O_CREAT or O_TRUNC or O_NOFOLLOW, 0x1EDu /* 0755 */)
        if (fd < 0) return false
        try {
            data.usePinned { pinned ->
                var offset = 0
                while (offset < data.size) {
                    val count = writeFile(fd, pinned.addressOf(offset), (data.size - offset).convert())
                    if (count <= 0) return false
                    offset += count.toInt()
                }
            }
            // fsync before the rename: a crash after it must not leave an empty program in place.
            return fchmodFile(fd, 0x1EDu /* 0755 */) == 0 && fsyncFile(fd) == 0
        } finally {
            closeFile(fd)
        }
    }

    private fun downloadText(url: String): String? {
        for (command in listOf(
            listOf("curl", "-fsSL", "--proto", "=https", "--tlsv1.2", "--connect-timeout", "20", "--max-time", "60", "--max-filesize", MAX_BYTES_TEXT, url),
            listOf("wget", "-q", "--https-only", "--timeout=60", "-O-", url),
        )) {
            if (!hasProgram(command.first())) continue
            capture(command)?.let { return it }
        }
        return null
    }

    private fun downloadFile(url: String, target: Path): Boolean {
        if (!url.startsWith("https://")) return false
        for (command in listOf(
            listOf(
                "curl", "-fsSL", "--proto", "=https", "--tlsv1.2", "--connect-timeout", "20", "--max-time", "300",
                "--max-filesize", MAX_BYTES_TEXT, "-o", target.toString(), url,
            ),
            listOf("wget", "-q", "--https-only", "--timeout=60", "-O", target.toString(), url),
        )) {
            if (!hasProgram(command.first())) continue
            if (capture(command) == null) continue
            val size = SystemFileSystem.metadataOrNull(target)?.size ?: return false
            return size in 1..MAX_BYTES
        }
        return false
    }

    internal fun verify(archive: Path, signature: ByteArray, folder: Path, keyX: String = UpdateKey.X, keyY: String = UpdateKey.Y): Boolean {
        if (signature.size != 64 || keyX.length != 64 || keyY.length != 64) return false
        val hex = signature.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        val sigConf = Path(folder, "sig.conf")
        val keyConf = Path(folder, "key.conf")
        val sigDer = Path(folder, "sig.der")
        val keyDer = Path(folder, "key.der")
        writeText(sigConf, "asn1=SEQUENCE:rs\n[rs]\nr=INTEGER:0x${hex.substring(0, 64)}\ns=INTEGER:0x${hex.substring(64)}\n")
        writeText(
            keyConf,
            "asn1=SEQUENCE:spki\n[spki]\nalg=SEQUENCE:alg\nkey=FORMAT:HEX,BITSTRING:04$keyX$keyY\n" +
                "[alg]\noid1=OID:id-ecPublicKey\noid2=OID:prime256v1\n",
        )
        if (capture(listOf("openssl", "asn1parse", "-genconf", sigConf.toString(), "-noout", "-out", sigDer.toString())) == null) return false
        if (capture(listOf("openssl", "asn1parse", "-genconf", keyConf.toString(), "-noout", "-out", keyDer.toString())) == null) return false
        return capture(
            listOf("openssl", "dgst", "-sha256", "-verify", keyDer.toString(), "-keyform", "DER", "-signature", sigDer.toString(), archive.toString()),
        ) != null
    }

    /** Unpacks `PairFree-<version>/PairFree` only, refusing a tarball with any other layout. */
    internal fun extract(archive: Path, folder: Path, version: String): Path? {
        val root = "PairFree-$version"
        val listing = capture(listOf("tar", "-tzf", archive.toString())) ?: return null
        val names = listing.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (names.isEmpty() || names.any { it != root && !it.startsWith("$root/") }) return null
        if ("$root/PairFree" !in names) return null
        if (capture(listOf("tar", "-xzf", archive.toString(), "-C", folder.toString(), "$root/PairFree")) == null) return null
        return Path(folder, root, "PairFree").takeIf { SystemFileSystem.exists(it) }
    }

    private fun temporaryFolder(): Path? = memScoped {
        val base = getenv("TMPDIR")?.toKString()?.takeIf { it.isNotBlank() } ?: "/tmp"
        val template = "$base/pairfree-update-XXXXXX"
        val buffer = allocArray<ByteVar>(template.length + 1)
        for (i in template.indices) buffer[i] = template[i].code.toByte()
        buffer[template.length] = 0
        val created = mkdtemp(buffer) ?: return@memScoped null
        Path(created.toKString())
    }

    private fun writeText(path: Path, text: String) = SystemFileSystem.sink(path).buffered().use { it.writeString(text) }

    private fun readBytes(path: Path): ByteArray = SystemFileSystem.source(path).buffered().use { it.readByteArray() }

    private fun deleteRecursively(path: Path) {
        val metadata = SystemFileSystem.metadataOrNull(path) ?: return
        if (metadata.isDirectory) {
            for (child in SystemFileSystem.list(path)) deleteRecursively(child)
        }
        try {
            SystemFileSystem.delete(path, mustExist = false)
        } catch (_: Exception) {
        }
    }
}
