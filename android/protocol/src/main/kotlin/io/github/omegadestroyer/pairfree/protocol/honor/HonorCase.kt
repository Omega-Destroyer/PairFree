package io.github.omegadestroyer.pairfree.protocol.honor

import io.github.omegadestroyer.pairfree.protocol.PickedFiles
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.huawei.HuaweiPacket
import io.github.omegadestroyer.pairfree.protocol.huawei.HuaweiTlv
import io.github.omegadestroyer.pairfree.protocol.soundcore.Sha256
import kotlin.time.Clock

/**
 * The smart screen case of the HONOR CHOICE CuBuds: the music kept in the case (upload of an mp3, the list, removal), its storage, and its wallpapers (which one
 * it shows, a new one from a picture or GIF, removal). The file transfer is service `28`: the phone announces the file (`28 02`), the case says how to send it
 * (`28 04`), asks for blocks (`28 05`), for the file's SHA-256 (`28 03`) and confirms (`28 07`). A new wallpaper is first put in the list (`2B 7D`) and sent
 * once the case has taken the list, as the app does; the picture is made by [HonorWallpaper] (docs/honor/PROTOCOL.md section 5).
 */
internal class HonorCase(private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() }) {
    private class Track(val index: Int, val name: String)

    private class Picture(val index: Int, val name: String)

    private class Upload(val name: String, val bytes: ByteArray, val type: Int) {
        var id: Int? = null
        var blockLimit = 0
        var sent = 0L
    }

    private var storage: Pair<Int, Int>? = null
    private var frames = 0
    private var listed = 0
    private var tracks = mutableListOf<Track>()
    private var pictures: List<Picture> = emptyList()
    private var current: String? = null
    private var upload: Upload? = null

    /** The case's screen (`2B 7B` tags 2 and 3) and how many wallpapers it keeps (`2B 7C` tag 1). */
    private var screen: Pair<Int, Int>? = null
    private var most: Int? = null

    /** A new wallpaper whose list was written and not answered yet, and the list to write back if the file does not arrive. */
    private var waiting: Upload? = null
    private var before: Pair<List<Picture>, String?> = emptyList<Picture>() to null

    /** The last list this wrote, the only `2B 7D` it lets through. */
    private var written: ByteArray? = null

    /** `hn_up_done` or `hn_up_failed` after an upload; `hn_up_uploading` during one. */
    var status: String? = null
        private set

    val opening: List<HonorMessage> = listOf(
        honorRead(HonorCommand.CASE_INFO, 1, 2, 3, 4, 5), honorRead(HonorCommand.CASE_WALLPAPER_READ, 1, 2, 3, 4, 5, 6),
        honorRead(HonorCommand.MUSIC_STORAGE, 1, 2, 3, 4),
    )

    fun wants(op: Int): Boolean = op shr 8 == FILE_SERVICE || op in CASE_REPLIES

    fun owns(key: String): Boolean = key == UPLOAD || key == CANCEL || key == DELETE || key == WALLPAPER || key == PICTURE || key == PICTURE_REMOVE

    fun readBacks(): List<HonorMessage> = if (waiting != null) emptyList() else buildList {
        add(opening[2])
        if (current != null) add(opening[1])
    }

    fun receive(packet: HuaweiPacket): Pair<List<HonorMessage>, Boolean> {
        val op = packet.service shl 8 or packet.command
        val f = packet.fields
        return when (op) {
            HonorCommand.MUSIC_STORAGE -> {
                val count = f.value(1)?.number() ?: return none()
                val space = f.value(2)?.number() ?: return none()
                storage = count to space
                frames = count
                listed = 0
                tracks = mutableListOf()
                (if (count > 0) listOf(listRequest(0)) else emptyList()) to true
            }
            HonorCommand.MUSIC_LIST -> {
                for (entry in f.filter { it.tag == 2 }) {
                    val inner = honorFields(entry.value)?.firstOrNull { it.tag == 3 }?.let { honorFields(it.value) } ?: continue
                    val index = inner.value(4)?.number() ?: continue
                    val name = inner.value(5)?.decodeToString()?.filterNot(Char::isISOControl)?.take(64)?.ifEmpty { null } ?: "$index"
                    tracks.add(Track(index, name))
                }
                listed++
                (if (listed < frames) listOf(listRequest(listed)) else emptyList()) to true
            }
            HonorCommand.MUSIC_EDIT -> none()
            HonorCommand.CASE_INFO -> {
                val width = f.value(2)?.number() ?: return none()
                val height = f.value(3)?.number() ?: return none()
                screen = width to height
                emptyList<HonorMessage>() to true
            }
            HonorCommand.CASE_WALLPAPER_SET -> {
                val result = f.value(127)?.number()
                val next = waiting ?: return (if (result == null || result == OK) listOf(opening[1]) else emptyList()) to false
                waiting = null
                if (result != null && result != OK) {
                    pictures = before.first
                    current = before.second
                    return finish("hn_up_failed")
                }
                upload = next
                listOf(announce(next)) to true
            }
            HonorCommand.CASE_WALLPAPER_READ -> {
                most = f.byte(1) ?: most
                current = f.value(2)?.decodeToString()?.trimEnd('\u0000')
                pictures = honorFields(f.value(3) ?: byteArrayOf()).orEmpty().filter { it.tag == 4 }.mapNotNull { entry ->
                    val inner = honorFields(entry.value) ?: return@mapNotNull null
                    Picture(inner.byte(5) ?: return@mapNotNull null, inner.value(6)?.decodeToString() ?: return@mapNotNull null)
                }
                emptyList<HonorMessage>() to true
            }
            HonorCommand.FILE_INFO -> {
                val up = upload ?: return none()
                val result = f.value(127)?.number()
                val id = f.byte(4)
                if (id == null || result != null && result != OK) return finish("hn_up_failed")
                up.id = id
                emptyList<HonorMessage>() to true
            }
            HonorCommand.FILE_CONSULT -> {
                val up = upload ?: return none()
                val id = f.byte(1)
                if (id == null || id != up.id) return finish("hn_up_failed")
                val limit = f.value(5)?.number() ?: return finish("hn_up_failed")
                if (limit !in 1..MAX_BLOCK) return finish("hn_up_failed")
                up.blockLimit = limit
                listOf(HonorMessage(HonorCommand.FILE_CONSULT, tlv(1, id) + tlv(127, int32(OK)))) to false
            }
            HonorCommand.FILE_DATA_REQUEST -> data(f)
            HonorCommand.FILE_VERIFY -> {
                val up = upload ?: return none()
                val id = f.byte(1)
                if (id == null || id != up.id || f.byte(2) != VERIFY_SHA256) return finish("hn_up_failed")
                listOf(HonorMessage(HonorCommand.FILE_VERIFY, tlv(1, id) + tlv(3, Sha256.digest(up.bytes)))) to false
            }
            HonorCommand.FILE_CONFIRM -> {
                val up = upload ?: return none()
                val id = f.byte(1)
                if (id == null || id != up.id || f.byte(2) != 1) return finish("hn_up_failed")
                val reply = HonorMessage(HonorCommand.FILE_CONFIRM, tlv(1, id) + tlv(127, int32(OK)))
                val again = if (up.type == FILE_TYPE_MUSIC) listOf(opening[2]) else listOf(opening[1], opening[0])
                upload = null
                status = "hn_up_done"
                (listOf(reply) + again) to true
            }
            HonorCommand.FILE_INTERRUPT -> {
                val up = upload ?: return none()
                if (f.byte(1) == up.id && f.value(127)?.number() == OK) return none()
                finish("hn_up_failed")
            }
            else -> none()
        }
    }

    private fun none(): Pair<List<HonorMessage>, Boolean> = emptyList<HonorMessage>() to false

    /** Ends what is being sent; a wallpaper that did not arrive is taken out of the case's list again. */
    private fun finish(how: String): Pair<List<HonorMessage>, Boolean> {
        val up = upload
        upload = null
        waiting = null
        status = how
        if (up == null || up.type == FILE_TYPE_MUSIC || how != "hn_up_failed") return emptyList<HonorMessage>() to true
        val (list, shown) = before
        pictures = list
        current = shown
        return listOf(wallpaperWrite(list, shown), opening[1]) to true
    }

    private fun announce(up: Upload): HonorMessage =
        HonorMessage(HonorCommand.FILE_INFO, tlv(1, up.name.encodeToByteArray()) + tlv(2, int32(up.bytes.size)) + tlv(3, up.type))

    /** The blocks of one asked range that the case says it does not have (bit clear), as `28 06`, file, block, offset, bytes. */
    private fun data(f: List<HuaweiTlv>): Pair<List<HonorMessage>, Boolean> {
        val up = upload ?: return none()
        val id = f.byte(1)
        if (id == null || id != up.id || up.blockLimit <= 0) return finish("hn_up_failed")
        val offset = f.value(2)?.number() ?: return finish("hn_up_failed")
        val length = f.value(3)?.number() ?: return finish("hn_up_failed")
        if (offset < 0 || length <= 0 || offset + length > up.bytes.size) return finish("hn_up_failed")
        val have = f.value(4)
        val count = (length + up.blockLimit - 1) / up.blockLimit
        if (count > 256) return finish("hn_up_failed")
        val out = (0 until count).mapNotNull { block ->
            val got = have != null && block / 8 < have.size && have[block / 8].toInt() and (1 shl block % 8) != 0
            if (got) return@mapNotNull null
            val from = offset + block * up.blockLimit
            val to = minOf(from + up.blockLimit, offset + length)
            HonorMessage(HonorCommand.FILE_DATA, byteArrayOf(id.toByte(), block.toByte()) + int32(from) + up.bytes.copyOfRange(from, to))
        }
        up.sent = maxOf(up.sent, (offset + length).toLong())
        return out to true
    }

    private fun listRequest(frame: Int): HonorMessage = HonorMessage(HonorCommand.MUSIC_LIST, tlv(1, byteArrayOf((frame shr 8).toByte(), frame.toByte())))

    fun rows(): List<Setting> = buildList {
        storage?.let { (_, space) ->
            add(Setting.Information("hn_case_space", space.toString()))
            add(Setting.Pick(UPLOAD, "mp3", enabled = idle))
        }
        status?.let { add(Setting.Information("hn_case_status", it)) }
        if (upload?.id != null) add(Setting.Action(CANCEL, true))
        if (tracks.isNotEmpty() && idle) add(Setting.Choice(DELETE, null, trackNames()))
        if (screen != null && most != null) add(Setting.Pick(PICTURE, PICTURE_PATTERN, enabled = idle && pictures.size < (most ?: 0)))
        if (pictures.isNotEmpty()) add(Setting.Choice(WALLPAPER, current?.takeIf { c -> pictures.any { it.name == c } }, pictures.map { it.name }))
        if (pictures.isNotEmpty() && idle) add(Setting.Choice(PICTURE_REMOVE, null, pictures.map { it.name }))
    }

    private val idle: Boolean get() = upload == null && waiting == null

    private fun trackNames(): List<String> = tracks.map { track -> if (tracks.count { it.name == track.name } > 1) "${track.name} (${track.index})" else track.name }

    fun change(change: SettingChange): List<HonorMessage>? {
        if (change is SettingChange.Press && change.key == CANCEL) {
            val id = upload?.id ?: return null
            val (more, _) = finish("hn_up_failed")
            return listOf(HonorMessage(HonorCommand.FILE_CANCEL, tlv(1, id))) + more
        }
        val choice = change as? SettingChange.Choice ?: return null
        return when (choice.key) {
            UPLOAD -> {
                if (!idle || storage == null) return null
                val (name, bytes) = PickedFiles.take(choice.option) ?: return null
                if (bytes.isEmpty() || !name.endsWith(".mp3", ignoreCase = true)) return null
                val up = Upload(name.substringAfterLast('/').substringAfterLast('\\').take(64), bytes, FILE_TYPE_MUSIC)
                upload = up
                status = "hn_up_uploading"
                listOf(announce(up))
            }
            PICTURE -> {
                val (width, height) = screen ?: return null
                if (!idle || pictures.size >= (most ?: return null)) return null
                val (_, bytes) = PickedFiles.take(choice.option) ?: return null
                val made = HonorWallpaper.make(bytes, width, height)
                if (made == null) {
                    status = "hn_up_failed"
                    return emptyList()
                }
                val name = "${now()}.${made.extension}"
                waiting = Upload(name, made.bytes, made.type)
                before = pictures to current
                status = "hn_up_uploading"
                pictures = listOf(Picture(0, name)) + pictures
                current = name
                listOf(wallpaperWrite(pictures, name))
            }
            PICTURE_REMOVE -> {
                if (!idle) return null
                val gone = pictures.firstOrNull { it.name == choice.option } ?: return null
                pictures = pictures - gone
                if (current == gone.name) current = pictures.firstOrNull()?.name
                listOf(wallpaperWrite(pictures, current))
            }
            DELETE -> {
                val index = trackNames().indexOf(choice.option).takeIf { it >= 0 } ?: return null
                val number = tracks[index].index
                listOf(HonorMessage(HonorCommand.MUSIC_EDIT,
                    tlv(1, byteArrayOf(0, 4)) + tlv(2, byteArrayOf(0, 0)) + tlv(4, byteArrayOf((number shr 8).toByte(), number.toByte()))))
            }
            WALLPAPER -> {
                if (!idle) return null
                val picked = pictures.firstOrNull { it.name == choice.option } ?: return null
                listOf(wallpaperWrite(pictures, picked.name))
            }
            else -> null
        }
    }

    /** `2B 7D`: how many, which one shows, then every one the case is to keep (tag `04` empty when none). */
    private fun wallpaperWrite(list: List<Picture>, shown: String?): HonorMessage {
        val entries = list.fold(byteArrayOf()) { bytes, p -> bytes + tlv(0x85, tlv(6, p.index) + tlv(7, p.name.encodeToByteArray())) }
        val payload = tlv(1, list.size) + tlv(2, shown.orEmpty().encodeToByteArray()) + tlv(if (list.isEmpty()) 4 else 0x84, entries)
        written = payload
        return HonorMessage(HonorCommand.CASE_WALLPAPER_SET, payload)
    }

    fun allows(message: HonorMessage): Boolean {
        val up = upload
        return when (message.op) {
            HonorCommand.MUSIC_LIST -> message.payload.size == 4 && message.payload[0].toInt() == 1
            HonorCommand.MUSIC_EDIT -> message.fields()?.let { f ->
                f.map(HuaweiTlv::tag) == listOf(1, 2, 4) && f.value(1)?.number() == 4 && f.value(2)?.number() == 0 &&
                    tracks.any { it.index == f.value(4)?.number() }
            } == true
            HonorCommand.FILE_INFO -> up != null && up.id == null
            // The cancel goes after the upload was dropped here.
            HonorCommand.FILE_CANCEL -> status == "hn_up_failed" && message.fields()?.map(HuaweiTlv::tag) == listOf(1)
            HonorCommand.FILE_CONSULT, HonorCommand.FILE_VERIFY, HonorCommand.FILE_CONFIRM, HonorCommand.FILE_DATA -> up != null && message.payload.isNotEmpty()
            HonorCommand.CASE_WALLPAPER_SET -> written?.contentEquals(message.payload) == true
            else -> false
        }
    }

    private companion object {
        const val FILE_SERVICE = 0x28
        const val OK = 100000
        const val VERIFY_SHA256 = 3
        const val FILE_TYPE_MUSIC = 2
        const val MAX_BLOCK = 4000
        const val UPLOAD = "hn_case_music"
        const val CANCEL = "hn_case_cancel"
        const val DELETE = "hn_case_delete"
        const val WALLPAPER = "hn_case_wallpaper"
        const val PICTURE = "hn_case_picture"
        const val PICTURE_REMOVE = "hn_case_picture_remove"

        /** The file chooser's pattern: PNG first, then JPEG and GIF. */
        const val PICTURE_PATTERN = "png;*.jpg;*.jpeg;*.gif"
        val CASE_REPLIES = setOf(
            HonorCommand.MUSIC_STORAGE, HonorCommand.MUSIC_LIST, HonorCommand.MUSIC_EDIT, HonorCommand.CASE_INFO, HonorCommand.CASE_WALLPAPER_READ,
            HonorCommand.CASE_WALLPAPER_SET,
        )
    }
}
