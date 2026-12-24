package io.github.omegadestroyer.pairfree.protocol.tozo

import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.PickedFiles
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.image.Raster

/**
 * The smart charging case of TOZO's earbuds, a second Bluetooth LE device with its own link (the app's `DeviceType.CHARGING_CASE`, found by its advert: the earbuds' id
 * and a batch of 09 to 0C), spoken to in the same frames as the earbuds (docs/tozo/PROTOCOL.md section 11): battery, firmware, screen brightness and time, language,
 * wallpaper, clock and its display. [model] is the case's own product of the app's function table, which says which of its settings it has (`brighten10`: the screen
 * stays on 10 s and not 5 s; `language13`: thirteen languages and not ten; `time_form`: 12 or 24 hour clock; [TozoModel.wallpapers]: how many wallpapers it holds);
 * [clock] gives the phone's date and time as the six bytes the app writes (year since 2000, month, day, hour, minute, second), or null where the system does not say it.
 *
 * The rows show once the case has said which earbuds it belongs to, when it does: a case that names other earbuds than [earbudsAddress] is not this pair's. Never sent:
 * the case's firmware update (`box_ota`), the message push (`110C`, phone notifications onto the screen) and the forwarding between the case and the earbuds
 * (`110A`, `1021`, `2018`, `2101`), which the app's connection to both runs on its own.
 */
public class TozoCaseSession(
    public val model: TozoModel?,
    private val earbudsAddress: String,
    private val clock: () -> ByteArray?,
) : SessionTalk<ByteArray>() {
    override val state: EarbudState = EarbudState()
    override val pacing: Pacing = Pacing(replyMs = 500L, gapMs = 30L, pollMs = 60_000L)

    private val stream = TozoFrame.Stream()
    private val outbox = mutableListOf<ByteArray>()
    private val readBacks = mutableListOf<ByteArray>()

    private var firmware: String? = null
    private var battery: Int? = null
    private var brightness: Int? = null
    private var duration: Int? = null
    private var language: Int? = null
    private var picture: Int? = null
    private var timeFormat: Int? = null

    /** The finished custom wallpaper being sent, and the number of the message the case has been sent last; null when none goes. */
    private var upload: ByteArray? = null
    private var sentChunk = 0

    /** How the last wallpaper transfer ended or where it is: `uploading`, `done`, `failed`, `battery_low`, `bad_picture`; null before any. */
    public var uploadStatus: String? = null
        private set

    /** The earbuds' address the case reports, or null while it has not said. */
    public var pairedWith: String? = null
        private set

    /** Bytes received, for the device report. */
    public var received: Int = 0
        private set

    /** False once the case has said it belongs to other earbuds than this pair. */
    public val mine: Boolean get() = pairedWith?.let { it.equals(earbudsAddress, ignoreCase = true) } ?: true

    private fun has(feature: String): Boolean = model?.features?.contains(feature) == true

    private val shortScreen: Boolean get() = !has("brighten10")
    private val languages: List<String> get() = if (has("language13")) LANGUAGES_13 else LANGUAGES_10
    private val durations: List<Int> get() = listOf(if (shortScreen) 5 else 10, 30, 60, 300)
    private val wallpapers: Int get() = model?.wallpapers ?: 0

    private fun read(cmd: Int): ByteArray = TozoFrame.encode(cmd)

    private fun write(cmd: Int, vararg payload: Int): ByteArray = TozoFrame.encode(cmd, ByteArray(payload.size) { payload[it].toByte() })

    /** The app's reads of the case when its screen opens, then the writes it makes on connecting: the case is told its earbuds' side is connected, and the time. */
    override fun start(): List<ByteArray> = buildList {
        add(read(TozoCommands.GET_CB_FW_VERSION))
        add(read(TozoCommands.GET_CB_BATTERY_LEVEL))
        add(read(TozoCommands.GET_CB_SCREEN_BRIGHTNESS))
        add(read(TozoCommands.GET_CB_ON_SCREEN_DURATION))
        add(read(TozoCommands.GET_CB_LANGUAGE))
        add(read(TozoCommands.GET_CB_CURRENT_BG_PICTURE_ID))
        if (has("time_form")) add(read(TozoCommands.GET_CB_TIME_FORMAT))
        add(read(TozoCommands.GET_EARBUDS_MAC_ADDRESS))
        add(write(TozoCommands.SET_CB_FOR_EARBUDS_CONNECT_STATUS, 1))
        clock()?.let { add(TozoFrame.encode(TozoCommands.SET_CB_TIME, it)) }
    }

    override fun poll(): List<ByteArray> = listOf(read(TozoCommands.GET_CB_BATTERY_LEVEL))

    override fun bytes(message: ByteArray): ByteArray = message

    override fun answers(sent: ByteArray, got: Any): Boolean = sent.size >= 2 && got == TozoFrame.cmdOf(sent)

    override fun allowed(message: ByteArray): Boolean {
        if (message.size < 4) return false
        val cmd = TozoFrame.cmdOf(message)
        // the picture's messages go out only while a transfer of the user's own picture is going
        if (cmd == TozoCommands.SET_CB_ALBUM_BG_PICTURE) return upload != null
        return cmd in READS || cmd in WRITES
    }

    /** A message of the picture went unanswered: the app gives the transfer up at the first failure, and so does this. */
    override fun unanswered(sent: ByteArray): Boolean {
        if (sent.size < 2 || TozoFrame.cmdOf(sent) != TozoCommands.SET_CB_ALBUM_BG_PICTURE || upload == null) return false
        upload = null
        uploadStatus = "failed"
        return true
    }

    override fun takeOutbox(): List<ByteArray> = outbox.toList().also { outbox.clear() }

    override fun takeReadBacks(): List<ByteArray> = readBacks.toList().also { readBacks.clear() }

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        var changed = false
        val answers = mutableListOf<Any>()
        for (frame in stream.feed(bytes)) guarded {
            answers += frame.cmd
            if (receive(frame.cmd, frame.payload)) changed = true
        }
        return Fed(changed, answers)
    }

    private fun u8(p: ByteArray, i: Int): Int = p[i].toInt() and 0xFF

    private fun receive(id: Int, p: ByteArray): Boolean {
        when (id) {
            TozoCommands.GET_CB_FW_VERSION -> {
                if (p.size != 3) return false
                firmware = "${u8(p, 0)}.${u8(p, 1)}.${u8(p, 2)}"
            }
            TozoCommands.GET_CB_BATTERY_LEVEL, TozoCommands.CB_BATTERY_LEVEL_CHANGE -> {
                if (p.isEmpty() || u8(p, 0) !in 0..100) return false
                battery = u8(p, 0)
            }
            TozoCommands.GET_CB_SCREEN_BRIGHTNESS, TozoCommands.CB_SCREEN_BRIGHTNESS_CHANGE -> {
                if (p.isEmpty() || u8(p, 0) !in BRIGHTNESS.indices) return false
                brightness = u8(p, 0)
            }
            TozoCommands.GET_CB_ON_SCREEN_DURATION, TozoCommands.CB_ON_SCREEN_DURATION_CHANGE -> {
                if (p.isEmpty() || p.size > 2) return false
                duration = u8(p, 0) or (if (p.size == 2) u8(p, 1) shl 8 else 0)
            }
            TozoCommands.GET_CB_LANGUAGE, TozoCommands.CB_LANGUAGE_CHANGE -> {
                if (p.isEmpty() || u8(p, 0) >= languages.size) return false
                language = u8(p, 0)
            }
            TozoCommands.GET_CB_CURRENT_BG_PICTURE_ID, TozoCommands.CB_BG_PICTURE_ID_CHANGE -> {
                if (p.isEmpty()) return false
                picture = u8(p, 0)
            }
            TozoCommands.GET_CB_TIME_FORMAT, TozoCommands.CB_TIME_FORMAT_CHANGE -> {
                if (p.isEmpty() || u8(p, 0) > 1) return false
                timeFormat = u8(p, 0)
            }
            TozoCommands.SET_CB_ALBUM_BG_PICTURE -> {
                val data = upload ?: return false
                sentChunk++
                if (sentChunk < TozoWallpaper.CHUNKS) {
                    outbox += TozoFrame.encode(TozoCommands.SET_CB_ALBUM_BG_PICTURE, TozoWallpaper.chunk(data, sentChunk))
                    return false
                }
                upload = null
                uploadStatus = "done"
                readBacks += read(TozoCommands.GET_CB_CURRENT_BG_PICTURE_ID)
            }
            TozoCommands.GET_EARBUDS_MAC_ADDRESS -> {
                if (p.size != 6) return false
                pairedWith = p.joinToString(":") { (it.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0') }
            }
            else -> return false
        }
        return true
    }

    private fun edit(frame: ByteArray, readBack: Int): List<ByteArray> {
        readBacks += read(readBack)
        return listOf(frame)
    }

    /**
     * Sends the user's picture as the case's wallpaper, as the app's `setCBPicture` does: the picture is made (docs/tozo/PROTOCOL.md section 11), cut into messages of
     * [TozoWallpaper.CHUNK] bytes and sent one at a time, each after the case has answered the one before. Only a picture the screens read as PNG or baseline JPEG goes,
     * and not while the case says its battery is under 20 % (the app asks for that before it starts), or while another transfer goes.
     */
    private fun startUpload(bytes: ByteArray): List<ByteArray>? {
        if (upload != null || wallpapers == 0 || !has("wallpaper")) return null
        if ((battery ?: 100) < MIN_UPLOAD_BATTERY) {
            uploadStatus = "battery_low"
            return emptyList()
        }
        val picture = Raster.decode(bytes)
        if (picture == null) {
            uploadStatus = "bad_picture"
            return emptyList()
        }
        val data = TozoWallpaper.encode(picture)
        upload = data
        sentChunk = 0
        uploadStatus = "uploading"
        return listOf(TozoFrame.encode(TozoCommands.SET_CB_ALBUM_BG_PICTURE, TozoWallpaper.chunk(data, 0)))
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        if (change !is SettingChange.Choice) return null
        if (change.key == K_UPLOAD) return PickedFiles.take(change.option)?.let { (_, bytes) -> startUpload(bytes) }
        return when (change.key) {
            K_BRIGHTNESS -> {
                val level = BRIGHTNESS.indexOf(change.option).takeIf { it >= 0 } ?: return null
                brightness = level
                edit(write(TozoCommands.SET_CB_SCREEN_BRIGHTNESS, level), TozoCommands.GET_CB_SCREEN_BRIGHTNESS)
            }
            K_DURATION -> {
                val seconds = durations.firstOrNull { durationKey(it) == change.option } ?: return null
                duration = seconds
                edit(write(TozoCommands.SET_CB_ON_SCREEN_DURATION, seconds and 0xFF, seconds shr 8), TozoCommands.GET_CB_ON_SCREEN_DURATION)
            }
            K_LANGUAGE -> {
                val index = languages.indexOf(change.option).takeIf { it >= 0 } ?: return null
                language = index
                edit(write(TozoCommands.SET_CB_LANGUAGE, index), TozoCommands.GET_CB_LANGUAGE)
            }
            K_TIME_FORMAT -> {
                if (!has("time_form")) return null
                val index = TIME_FORMATS.indexOf(change.option).takeIf { it >= 0 } ?: return null
                timeFormat = index
                edit(write(TozoCommands.SET_CB_TIME_FORMAT, index), TozoCommands.GET_CB_TIME_FORMAT)
            }
            K_WALLPAPER -> {
                val number = change.option.removePrefix("wallpaper_").toIntOrNull()?.takeIf { it in 1..wallpapers } ?: return null
                picture = number
                edit(write(TozoCommands.SET_CB_CURRENT_BG_PICTURE_ID, number), TozoCommands.GET_CB_CURRENT_BG_PICTURE_ID)
            }
            else -> null
        }
    }

    private fun durationKey(seconds: Int): String = if (seconds >= 300 && seconds % 60 == 0) "minutes_${seconds / 60}" else "seconds_$seconds"

    /** The case's rows: one group on the Device tab, once the case is this pair's. */
    override val groups: List<SettingGroup> get() {
        if (!mine) return emptyList()
        val rows = buildList {
            battery?.let { add(Setting.Information(K_BATTERY, "$it%")) }
            firmware?.let { add(Setting.Information(K_FIRMWARE, it)) }
            brightness?.let { add(Setting.Choice(K_BRIGHTNESS, BRIGHTNESS[it], BRIGHTNESS)) }
            duration?.let { add(Setting.Choice(K_DURATION, durationKey(if (it in durations) it else 30), durations.map { d -> durationKey(d) })) }
            language?.let { add(Setting.Choice(K_LANGUAGE, languages[it], languages)) }
            if (has("time_form")) timeFormat?.let { add(Setting.Choice(K_TIME_FORMAT, TIME_FORMATS[it], TIME_FORMATS)) }
            if (wallpapers > 0 && has("wallpaper")) {
                add(Setting.Pick(K_UPLOAD, PICTURE_PATTERN, enabled = upload == null))
                uploadStatus?.let { add(Setting.Information(K_UPLOAD_STATUS, it)) }
            }
            if (wallpapers > 0) picture?.let { p ->
                add(Setting.Choice(K_WALLPAPER, if (p in 1..wallpapers) "wallpaper_$p" else null, (1..wallpapers).map { "wallpaper_$it" }))
            }
        }
        return if (rows.isEmpty()) emptyList() else listOf(SettingGroup("tozo_case", SettingTab.DEVICE, rows))
    }

    public companion object {
        public const val K_BATTERY: String = "tozo_case_battery"
        public const val K_FIRMWARE: String = "tozo_case_firmware"
        public const val K_BRIGHTNESS: String = "tozo_case_brightness"
        public const val K_DURATION: String = "tozo_case_duration"
        public const val K_LANGUAGE: String = "tozo_case_language"
        public const val K_TIME_FORMAT: String = "tozo_case_time_format"
        public const val K_WALLPAPER: String = "tozo_case_wallpaper"
        public const val K_UPLOAD: String = "tozo_case_wallpaper_upload"
        public const val K_UPLOAD_STATUS: String = "tozo_case_upload_status"

        /** The file chooser's pattern for the picture: PNG first, then JPEG (the screens that filter use the list; the rest show every file). */
        public const val PICTURE_PATTERN: String = "png;*.jpg;*.jpeg"

        /** The case's battery under which the app does not start a wallpaper transfer (`home_box_paper_transfer_tip`). */
        private const val MIN_UPLOAD_BATTERY: Int = 20

        /** The screen's three brightnesses by the value the app writes (`box_screen_brightness`). */
        private val BRIGHTNESS = listOf("low", "medium", "high")

        /** The clock's two displays by the value the app writes (`box_time_form`: 24H, then 12H). */
        private val TIME_FORMATS = listOf("hours_24", "hours_12")

        /** The case's languages by the value the app writes: ten, and thirteen for the cases of `language13` (`box_language`, `box_language_thirteen`). */
        private val LANGUAGES_10 = listOf("english", "french", "german", "italian", "spanish", "portuguese", "japanese", "russian", "chinese_simplified", "chinese_traditional")
        private val LANGUAGES_13 = LANGUAGES_10 + listOf("indonesian", "korean", "thai")

        /** What the case may be asked and told: its battery, screen, language, wallpaper and clock, and nothing of its firmware or the forwarding to the earbuds. */
        private val READS: Set<Int> = setOf(
            TozoCommands.GET_CB_FW_VERSION, TozoCommands.GET_CB_BATTERY_LEVEL, TozoCommands.GET_CB_SCREEN_BRIGHTNESS, TozoCommands.GET_CB_ON_SCREEN_DURATION,
            TozoCommands.GET_CB_LANGUAGE, TozoCommands.GET_CB_CURRENT_BG_PICTURE_ID, TozoCommands.GET_CB_TIME_FORMAT, TozoCommands.GET_EARBUDS_MAC_ADDRESS,
        )
        private val WRITES: Set<Int> = setOf(
            TozoCommands.SET_CB_SCREEN_BRIGHTNESS, TozoCommands.SET_CB_ON_SCREEN_DURATION, TozoCommands.SET_CB_LANGUAGE, TozoCommands.SET_CB_CURRENT_BG_PICTURE_ID,
            TozoCommands.SET_CB_TIME_FORMAT, TozoCommands.SET_CB_TIME, TozoCommands.SET_CB_FOR_EARBUDS_CONNECT_STATUS,
        )

        /** The case's mark for earbuds whose advert's id is [id]: the model of the function table with that id and a batch of 09 to 0C, or null. */
        public fun caseOf(id: String): TozoModel? = TozoModels.ALL.firstOrNull { it.kind == "case" && it.mark.take(2).equals(id, ignoreCase = true) }

        /** True when the earbuds of [product] have a case worth looking for: one with a screen (the app's `case` feature) or a case that holds wallpapers. */
        public fun wanted(product: TozoModel?): Boolean {
            product ?: return false
            return product.features.contains("case") || caseOf(product.mark.take(2))?.let { it.wallpapers > 0 || it.features.contains("wallpaper") } == true
        }
    }
}
