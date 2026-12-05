@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.shell.ReleaseInfo
import io.github.omegadestroyer.pairfree.shell.UpdateKey
import io.github.omegadestroyer.pairfree.shell.Updates
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.set
import kotlinx.cinterop.toKString
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import kotlinx.io.write
import kotlinx.io.writeString
import platform.posix.chmod
import platform.posix.getenv
import platform.posix.mkdtemp
import platform.posix.rename

/**
 * The update check and the swap of the program on Linux. The release tarball and its signature come from GitHub over HTTPS;
 * only a tarball whose signature checks against the release key the program carries is unpacked.
 */
internal object SelfUpdate {
    private const val MAX_BYTES = 200L * 1024 * 1024

    fun fetchLatestRelease(): ReleaseInfo? {
        val text = downloadText(Updates.LATEST_URL) ?: return null
        return Updates.parseLatest(text) { Updates.linuxProgramName(it) }
    }

    /**
     * Downloads [release]'s tarball and signature, checks the signature, replaces the running program and returns null.
     * Otherwise returns a short reason for the screen. The settings file is never touched.
     */
    fun install(release: ReleaseInfo): String? {
        if (!UpdateKey.present) return "no key"
        val programUrl = release.programUrl ?: return "no program in the release"
        val signatureUrl = release.signatureUrl ?: return "no signature"
        if (!programUrl.startsWith("https://") || !signatureUrl.startsWith("https://")) return "the release files are not https"
        if (!hasProgram("openssl")) return "openssl is needed to check the update"
        if (!hasProgram("tar")) return "tar is needed to unpack the update"

        val folder = temporaryFolder() ?: return "could not create a temporary folder"
        try {
            val archive = Path(folder, "PairFree.tar.gz")
            val signature = Path(folder, "PairFree.tar.gz.sig")
            if (!downloadFile(programUrl, archive)) return "download failed"
            if (!downloadFile(signatureUrl, signature)) return "signature download failed"
            val bytes = readBytes(signature)
            if (bytes.size != 64) return "the signature is ${bytes.size} bytes, not 64"
            if (!verify(archive, bytes, folder)) return "signature does not match"
            val fresh = extract(archive, folder) ?: return "could not unpack the update"
            val exe = programPath() ?: return "could not find the program"
            return replaceProgram(exe, fresh)
        } finally {
            deleteRecursively(folder)
        }
    }

    /** Puts [fresh] in [executable]'s place, keeping the old program as `.old` for the next start to remove. */
    internal fun replaceProgram(executable: String, fresh: Path): String? {
        val next = Path("$executable.new")
        val old = Path("$executable.old")
        return try {
            SystemFileSystem.source(fresh).buffered().use { input ->
                SystemFileSystem.sink(next).buffered().use { output -> output.write(input.readByteArray()) }
            }
            if (chmod(next.toString(), 0x1EDu /* 0755 */) != 0) {
                SystemFileSystem.delete(next, mustExist = false)
                return "could not make the new program executable"
            }
            SystemFileSystem.delete(old, mustExist = false)
            if (rename(executable, old.toString()) != 0) {
                SystemFileSystem.delete(next, mustExist = false)
                return "could not move the program aside"
            }
            if (rename(next.toString(), executable) != 0) {
                rename(old.toString(), executable)
                SystemFileSystem.delete(next, mustExist = false)
                return "could not put the new program in place"
            }
            null
        } catch (_: Exception) {
            try {
                SystemFileSystem.delete(next, mustExist = false)
            } catch (_: Exception) {
            }
            "could not write next to the program"
        }
    }

    private fun downloadText(url: String): String? {
        for (command in listOf(
            listOf("curl", "-fsSL", "--proto", "=https", "--tlsv1.2", url),
            listOf("wget", "-qO-", url),
        )) {
            if (!hasProgram(command.first())) continue
            capture(command)?.let { return it }
        }
        return null
    }

    private fun downloadFile(url: String, target: Path): Boolean {
        if (!url.startsWith("https://")) return false
        for (command in listOf(
            listOf("curl", "-fsSL", "--proto", "=https", "--tlsv1.2", "-o", target.toString(), url),
            listOf("wget", "-q", "-O", target.toString(), url),
        )) {
            if (!hasProgram(command.first())) continue
            if (capture(command) == null) continue
            val size = SystemFileSystem.metadataOrNull(target)?.size ?: return false
            return size in 1..MAX_BYTES
        }
        return false
    }

    private fun verify(archive: Path, signature: ByteArray, folder: Path): Boolean {
        val hex = signature.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        val sigConf = Path(folder, "sig.conf")
        val keyConf = Path(folder, "key.conf")
        val sigDer = Path(folder, "sig.der")
        val keyDer = Path(folder, "key.der")
        writeText(sigConf, "asn1=SEQUENCE:rs\n[rs]\nr=INTEGER:0x${hex.substring(0, 64)}\ns=INTEGER:0x${hex.substring(64)}\n")
        writeText(
            keyConf,
            "asn1=SEQUENCE:spki\n[spki]\nalg=SEQUENCE:alg\nkey=FORMAT:HEX,BITSTRING:04${UpdateKey.X}${UpdateKey.Y}\n" +
                "[alg]\noid1=OID:id-ecPublicKey\noid2=OID:prime256v1\n",
        )
        if (capture(listOf("openssl", "asn1parse", "-genconf", sigConf.toString(), "-noout", "-out", sigDer.toString())) == null) return false
        if (capture(listOf("openssl", "asn1parse", "-genconf", keyConf.toString(), "-noout", "-out", keyDer.toString())) == null) return false
        return capture(
            listOf("openssl", "dgst", "-sha256", "-verify", keyDer.toString(), "-keyform", "DER", "-signature", sigDer.toString(), archive.toString()),
        ) != null
    }

    internal fun extract(archive: Path, folder: Path): Path? {
        if (capture(listOf("tar", "-xzf", archive.toString(), "-C", folder.toString(), "PairFree")) == null) return null
        return Path(folder, "PairFree").takeIf { SystemFileSystem.exists(it) }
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
