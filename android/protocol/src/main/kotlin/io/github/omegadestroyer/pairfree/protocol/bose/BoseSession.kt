package io.github.omegadestroyer.pairfree.protocol.bose

import io.github.omegadestroyer.pairfree.protocol.sortedValues
import io.github.omegadestroyer.pairfree.protocol.toHex2

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.FitResult
import io.github.omegadestroyer.pairfree.protocol.FitTest
import io.github.omegadestroyer.pairfree.protocol.PowerActions
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value

/**
 * One connection to Bose headphones or earbuds over BMAP (docs/bose/PROTOCOL.md), shown on PairFree's
 * screens. It reads the product, the firmware, the battery and every setting PairFree offers; a
 * function the device does not have answers with an error and stays out. The battery and firmware go
 * to [state], everything else to [groups].
 *
 * Every write is a SETGET, as Bose's own app sends these settings, or for the listening mode a START;
 * bosectl (github.com/aaronsb/bosectl, MIT) found both work without Bose's cloud sign-in, which plain
 * SET needs. The device answers a SETGET with the new value, or with an error, after which PairFree
 * reads the setting again so the screen shows what the device holds.
 */
public class BoseSession : FitTest {
    /** What the shared screens show. */
    override var state: EarbudState = EarbudState()
        private set

    public var productId: Int? = null
        private set

    public var variant: Int? = null
        private set

    public var firmware: String? = null
        private set

    /** The model, once the device has reported its product id. */
    public val model: BoseModel? get() = BoseModels.of(productId)

    /**
     * The last payload of each function and operator the device sent, for the device report: only the
     * functions PairFree reads, so nothing the device sends unasked (which can hold another device's
     * address) and no mode names, which the user types.
     */
    public val replies: Map<String, ByteArray> get() = _replies
    private val _replies = linkedMapOf<String, ByteArray>()

    private var voicePrompts: Int? = null
    private var cnc: ByteArray? = null
    private var anr: Int? = null
    private var eq: List<EqBand> = emptyList()
    private var multipoint: Int? = null
    private var sidetone: ByteArray? = null
    private var autoPlayPause: Boolean? = null
    private var autoAnswer: Boolean? = null
    private var standbyMinutes: Int? = null
    private var button: ByteArray? = null
    private var spatial: Int? = null
    private var currentMode: Int? = null
    private var notificationsAsked = false      // the push registration (9.2) was sent on this channel
    private var settingsConfig: ByteArray? = null
    private val modes = mutableMapOf<Int, Mode>()
    private val outbox = mutableListOf<BosePacket>()
    private val flags = mutableMapOf<String, Boolean>()
    private var alerts: Int? = null
    private var onHead: ByteArray? = null        // on-head detection: the flags (enabled, then which automatic actions exist) and which are on
    private var leAudio: Boolean? = null
    private var volumeControl: Pair<Int, Int>? = null   // how the volume is changed (0 off, 1 buttons, 2 touch, 3 motion) and the supported bits
    private var teamsButton: Int? = null
    private var volume: Pair<Int, Int>? = null    // the headphones' own volume: the highest level, then the current one
    private var defaultMode: Int? = null        // the mode the headphones start in
    private var modesPersist: Boolean? = null    // whether the headphones keep the mode they were in
    private var modesCapabilities: ByteArray? = null  // 31.2, answered by the models whose level is edited in each mode
    private val modeConfigs = linkedMapOf<Int, ByteArray>()  // every mode's last 31.6 reply, whole
    private var latency: Triple<Int, Int, Int>? = null   // the audio delay in ms: current, lowest, highest
    private var chirping: Boolean? = null         // the find chirp, null while the headphones have not answered
    private val peers = linkedMapOf<String, Peer>()   // the devices the headphones have paired (DeviceManagement), by address as hex
    private var pairingMode: Boolean? = null
    private var favorites: List<Int>? = null       // 31.8: the modes in the quick list, as Bose's AudioModesFavoritesResponse reads the bitmask
    private var namesSupported: Set<Int>? = null    // 31.11: the prompts a mode may be named with, when the headphones list them
    private var pendingNew: Int? = null             // the slot a new mode was written to, until the headphones answer
    private var pendingDelete: Int? = null          // the mode being cleared, until the headphones answer

    /** One device the headphones have paired: Bose's PairedDevice. The names and the phone's own entry come from the Info reply. */
    public class Peer(public val mac: ByteArray, public val name: String?, public val connected: Boolean, public val local: Boolean)

    /** One EQ band as the device reports it: its id, range and value (Bose's RangeControl). */
    public data class EqBand(val id: Int, val min: Int, val max: Int, val value: Int)

    /** One listening mode: index, prompt (Quiet is 0 1, Aware 0 2), name, and whether it is set up. */
    public data class Mode(val index: Int, val prompt: Int, val name: String, val userSlot: Boolean, val configured: Boolean) {
        /** Firmware presets and the modes the user set up; empty user slots are left out. */
        val listed: Boolean get() = (!userSlot || configured) && name.isNotBlank()
    }

    /** The reads on opening the channel. */
    public fun start(): List<BosePacket> = buildList {
        // The BMAP version first: bosectl sends it before anything else, as the QC35 and QC45 need.
        add(BosePacket.get(BoseFunction.PRODUCT_INFO_BMAP_VERSION))
        // Bose's app (13.3.4) opens with the version, the list of function blocks and the product ids, in that order
        // (virtual QC Ultra 2 run, docs/bose/VIRTUAL_TESTING.md); the block list is read for the device report.
        add(BosePacket.get(BoseFunction.PRODUCT_INFO_ALL_FBLOCKS))
        add(BosePacket.get(BoseFunction.PRODUCT_INFO_PRODUCT_ID_VARIANTS))
        add(BosePacket.get(BoseFunction.PRODUCT_INFO_FIRMWARE_VERSION))
        add(BosePacket.get(BoseFunction.STATUS_BATTERY_LEVEL))
        for (f in SETTINGS) add(BosePacket.get(f))
        for (f in FLAGS.values) add(BosePacket.get(f))
        add(BosePacket.get(BoseFunction.SETTINGS_ALERTS))
        add(BosePacket.get(BoseFunction.SETTINGS_ON_HEAD_DETECTION))
        add(BosePacket.get(BoseFunction.AUDIO_MANAGEMENT_VOLUME))
        add(BosePacket.get(BoseFunction.CONTROL_CHIRP))
        add(BosePacket.get(BoseFunction.AUDIO_MODES_DEFAULT_MODE))
        add(BosePacket.get(BoseFunction.AUDIO_MODES_PERSISTENCE))
        add(BosePacket.get(BoseFunction.AUDIO_MANAGEMENT_LATENCY))
        add(BosePacket.get(BoseFunction.SETTINGS_LE_AUDIO_CONTROL))
        add(BosePacket.get(BoseFunction.SETTINGS_VOLUME_CONTROL))
        add(BosePacket.get(BoseFunction.SETTINGS_TEAMS_BUTTON_MODE))
        add(BosePacket.get(BoseFunction.AUDIO_MANAGEMENT_SPATIAL_AUDIO_MODE))
        add(BosePacket.get(BoseFunction.AUDIO_MODES_CURRENT_MODE))
        add(BosePacket.get(BoseFunction.AUDIO_MODES_SETTINGS_CONFIG))
        add(BosePacket.get(BoseFunction.AUDIO_MODES_CAPABILITIES))
        add(BosePacket.get(BoseFunction.AUDIO_MODES_FAVORITES))
        add(BosePacket.get(BoseFunction.AUDIO_MODES_NAMES_SUPPORTED))
        // The paired devices (multipoint, issue #71): the list, then each one's name as the list's answer asks.
        add(BosePacket.get(BoseFunction.DEVICE_MANAGEMENT_LIST_DEVICES))
        add(BosePacket.get(BoseFunction.DEVICE_MANAGEMENT_PAIRING_MODE))
        // Every mode's configuration, as STATUS messages (bosectl's mode list).
        add(BosePacket.start(BoseFunction.AUDIO_MODES_GET_ALL))
    }

    /** What the session wants sent next: settings to read again after a refused write. */
    public fun takeOutbox(): List<BosePacket> = outbox.toList().also { outbox.clear() }

    /**
     * The reads to send again now and then: the battery, and the current mode once it is known, so a mode changed with the headphones' own button reaches the screen
     * within one round even when the headphones do not push it (issue #106: the QC Headphones' 31.3 read 00 after the button where it read 03 before; whether it was pushed is not known).
     */
    public fun batteryRequests(): List<BosePacket> = buildList {
        add(BosePacket.get(BoseFunction.STATUS_BATTERY_LEVEL))
        if (currentMode != null) add(BosePacket.get(BoseFunction.AUDIO_MODES_CURRENT_MODE))
    }

    /** True when [reply] answers [sent]: the same function, whatever the operator. */
    public fun answers(sent: BosePacket, reply: BosePacket): Boolean = reply.function == sent.function

    /** Applies one packet from the device. Returns true when [state] or [groups] changed. */
    public fun receive(packet: BosePacket): Boolean {
        val p = packet.payload
        if (packet.function in REPORTED) _replies["${packet.block}.${BoseFunction.function(packet.function)} op ${packet.operator}"] = p.copyOf()
        // Each mode's whole configuration, name zeroed (the user types it), so a report shows where its settings sit (issue #106).
        if (packet.function == BoseFunction.AUDIO_MODES_MODE_CONFIG && packet.operator == BoseOperator.STATUS && p.size >= MODE_NAME_END) {
            _replies["31.6 mode ${p.u8(0)} op ${packet.operator}"] = p.copyOf().also { it.fill(0, MODE_NAME_START, MODE_NAME_END) }
        }
        val before = state to groups
        when (packet.operator) {
            BoseOperator.STATUS, BoseOperator.RESULT -> status(packet.function, p)
            // A refused write: read the setting again, so the screen shows what the device holds.
            BoseOperator.ERROR -> when {
                // Bose's app clears a mode by hand when its reset fails (QP4.d2): the slot written back with no prompt and no name.
                packet.function == BoseFunction.AUDIO_MODES_RESET -> clearByHand()
                packet.function == BoseFunction.AUDIO_MODES_MODE_CONFIG -> {
                    // A refused write of a new or cleared mode ends that step; the modes are read again below.
                    pendingNew = null
                    pendingDelete = null
                    outbox += BosePacket.get(packet.function)
                }
                packet.function in WRITTEN -> outbox += BosePacket.get(packet.function)
            }
        }
        refresh()
        return (state to groups) != before
    }

    private fun status(function: Int, p: ByteArray) {
        when (function) {
            BoseFunction.PRODUCT_INFO_PRODUCT_ID_VARIANTS -> if (p.size >= 3) {
                productId = (p.u8(0) shl 8) or p.u8(1)
                variant = p.u8(2)
            }
            BoseFunction.PRODUCT_INFO_ALL_FBLOCKS -> enableNotifications(p)
            BoseFunction.PRODUCT_INFO_FIRMWARE_VERSION -> firmware = p.decodeToString().trim { it <= ' ' }.ifEmpty { null }
            BoseFunction.STATUS_BATTERY_LEVEL -> battery(p)
            BoseFunction.SETTINGS_VOICE_PROMPTS -> if (p.isNotEmpty()) voicePrompts = p.u8(0)
            BoseFunction.SETTINGS_CNC -> if (p.size >= 3) cnc = p.copyOf()
            BoseFunction.SETTINGS_ANR -> if (p.isNotEmpty()) anr = p.u8(0)
            BoseFunction.SETTINGS_RANGE_CONTROL -> eq = rangeControl(p)
            BoseFunction.SETTINGS_MULTIPOINT -> if (p.isNotEmpty()) multipoint = p.u8(0)
            BoseFunction.SETTINGS_SIDETONE -> if (p.size >= 2) sidetone = p.copyOf()
            BoseFunction.SETTINGS_AUTO_PLAY_PAUSE -> if (p.isNotEmpty()) autoPlayPause = p.u8(0) == 1
            BoseFunction.SETTINGS_AUTO_ANSWER -> if (p.isNotEmpty()) autoAnswer = p.u8(0) == 1
            // Minutes, 0 for never; Bose's app reads a reply of three bytes or more as the first byte and the third.
            BoseFunction.SETTINGS_STANDBY_TIMER -> if (p.isNotEmpty()) standbyMinutes = if (p.size < 3) p.u8(0) else (p.u8(2) shl 8) or p.u8(0)
            BoseFunction.SETTINGS_BUTTONS -> if (p.size >= 3) button = p.copyOf()
            BoseFunction.SETTINGS_ALERTS -> if (p.isNotEmpty()) alerts = p.u8(0)
            // Bose's SettingsOnHeadDetectionResponse: bit 0 of the first byte is on, bits 1 to 3 say the automatic play, answer and transparency exist; the second byte's bits 0 to 2 are theirs.
            BoseFunction.SETTINGS_ON_HEAD_DETECTION -> if (p.size >= 2) onHead = p.copyOf(2)
            BoseFunction.SETTINGS_LE_AUDIO_CONTROL -> if (p.isNotEmpty()) leAudio = p.u8(0) and 1 == 1
            // The way the volume is changed, then which ways exist (bit 0 buttons, bit 1 touch, both for motion), as the app reads it.
            BoseFunction.SETTINGS_VOLUME_CONTROL -> if (p.isNotEmpty()) volumeControl = p.u8(0) to (if (p.size > 1) p.u8(1) else 0)
            BoseFunction.SETTINGS_TEAMS_BUTTON_MODE -> if (p.isNotEmpty()) teamsButton = p.u8(0)
            // The volume: the highest level, then the current one (Bose's AudioManagementVolumeResponse). The chirp: bit 0 is whether it is sounding.
            BoseFunction.AUDIO_MANAGEMENT_VOLUME -> if (p.size >= 2 && p.u8(0) > 0) volume = p.u8(0) to p.u8(1).coerceAtMost(p.u8(0))
            BoseFunction.CONTROL_CHIRP -> if (p.isNotEmpty()) chirping = p.u8(0) and 1 == 1
            BoseFunction.AUDIO_MODES_DEFAULT_MODE -> if (p.isNotEmpty()) defaultMode = p.u8(0)
            BoseFunction.AUDIO_MODES_PERSISTENCE -> if (p.isNotEmpty()) modesPersist = p.u8(0) == 1
            // The latency: the current, lowest and highest, each two bytes, high byte first (Bose's AudioManagementLatencyResponse).
            BoseFunction.AUDIO_MANAGEMENT_LATENCY -> if (p.size >= 6) latency = Triple((p.u8(0) shl 8) or p.u8(1), (p.u8(2) shl 8) or p.u8(3), (p.u8(4) shl 8) or p.u8(5))
            BoseFunction.CONTROL_FIT_QUALITY -> if (p.size >= 4) fitStatus(p)
            in FLAGS.values -> if (p.isNotEmpty()) FLAGS.entries.firstOrNull { it.value == function }?.let { flags[it.key] = p.u8(0) and 1 == 1 }
            BoseFunction.AUDIO_MANAGEMENT_SPATIAL_AUDIO_MODE -> if (p.isNotEmpty()) spatial = p.u8(0)
            BoseFunction.AUDIO_MODES_CURRENT_MODE -> if (p.isNotEmpty()) currentMode = p.u8(0)
            BoseFunction.AUDIO_MODES_SETTINGS_CONFIG -> if (p.size >= SETTINGS_CONFIG_SIZE) settingsConfig = p.copyOf(SETTINGS_CONFIG_SIZE)
            BoseFunction.AUDIO_MODES_MODE_CONFIG -> mode(p)?.let {
                modes[it.index] = it
                if (p.size >= MODE_CONFIG_MIN) modeConfigs[it.index] = p.copyOf()
                if (it.index == pendingNew) finishNew(it.index)
                if (it.index == pendingDelete && it.prompt == PROMPT_NONE) finishDelete(it.index)
            }
            BoseFunction.AUDIO_MODES_FAVORITES -> favorites = favoritesOf(p)
            BoseFunction.AUDIO_MODES_NAMES_SUPPORTED -> namesSupported = namesOf(p)
            // The reset's answer: the mode is cleared.
            BoseFunction.AUDIO_MODES_RESET -> pendingDelete?.let { finishDelete(it) }
            BoseFunction.AUDIO_MODES_CAPABILITIES -> if (p.isNotEmpty()) modesCapabilities = p.copyOf()
            BoseFunction.DEVICE_MANAGEMENT_LIST_DEVICES -> peerList(p)
            BoseFunction.DEVICE_MANAGEMENT_INFO -> peerInfo(p)
            BoseFunction.DEVICE_MANAGEMENT_PAIRING_MODE -> if (p.isNotEmpty()) pairingMode = p.u8(0) and 1 == 1
            // A connection, disconnection or removal finished: the list as it is now, and the name of any device new to it.
            BoseFunction.DEVICE_MANAGEMENT_CONNECT, BoseFunction.DEVICE_MANAGEMENT_DISCONNECT, BoseFunction.DEVICE_MANAGEMENT_REMOVE_DEVICE ->
                outbox += BosePacket.get(BoseFunction.DEVICE_MANAGEMENT_LIST_DEVICES)
        }
    }

    /**
     * Asks the headphones to push what changes on them, as Bose's app does on connecting (`BluetoothCapableConnectionService`, `D0`): Notification's NotificationByFblock (9.2) SETGET,
     * the mask Enable (1), then the bit set of the function blocks the app wants (Status, Settings, ProductInfo, DeviceManagement, AudioManagement, Authentication, Vpa, AudioModes
     * and Notification) that the device lists in its 0.2 reply, one bit per block number, most significant byte first and only as long as its highest bit needs (4 bytes with AudioModes).
     * Without it a mode changed with the headphones' button reaches the screen only on the next poll (issue #106). Sent once, and only to a device that lists Notification.
     */
    private fun enableNotifications(listed: ByteArray) {
        if (notificationsAsked || listed.isEmpty()) return
        val device = blockBits(listed)
        if (NOTIFICATION_BLOCK !in device) return
        val wanted = device intersect PUSHED_BLOCKS
        notificationsAsked = true
        outbox += BosePacket(BoseFunction.NOTIFICATION_BY_FBLOCK, BoseOperator.SETGET, byteArrayOf(NOTIFY_ENABLE.toByte()) + blockMask(wanted))
    }

    /** The block numbers set in [p], Bose's `BitSetUtil.fromByteArray`: the last byte holds blocks 0 to 7. */
    private fun blockBits(p: ByteArray): Set<Int> = buildSet {
        for (i in 0 until p.size * 8) if (p[p.size - 1 - i / 8].toInt() and (1 shl (i % 8)) != 0) add(i)
    }

    /** The payload bytes of a set of blocks, Bose's `createNotificationByFBlockPacketPayload`: big-endian, as long as the highest block needs (1, 2, 4 or 8 bytes), two zero bytes for none. */
    private fun blockMask(blocks: Set<Int>): ByteArray {
        if (blocks.isEmpty()) return ByteArray(2)
        val length = (blocks.max() + 8) / 8
        val width = when { length <= 1 -> 1; length == 2 -> 2; length <= 4 -> 4; else -> 8 }
        val out = ByteArray(width)
        for (b in blocks) out[width - 1 - b / 8] = (out[width - 1 - b / 8].toInt() or (1 shl (b % 8))).toByte()
        return out
    }

    /**
     * The list of paired devices (Bose's DeviceManagementListDevicesResponse): a byte with a bit for each entry that is connected, then each device's address, six bytes.
     * A list of one byte is empty. A device whose name is not known is asked for with the Info read.
     */
    private fun peerList(p: ByteArray) {
        val next = linkedMapOf<String, Peer>()
        if (p.size > 1) {
            val mask = p.u8(0)
            for (i in 0 until (p.size - 1) / MAC) {
                val mac = p.copyOfRange(1 + i * MAC, 1 + (i + 1) * MAC)
                val key = mac.joinToString("") { it.toHex2() }
                val known = peers[key]
                next[key] = Peer(mac, known?.name, mask and (1 shl i) != 0, known?.local ?: false)
                if (known?.name == null) outbox += BosePacket(BoseFunction.DEVICE_MANAGEMENT_INFO, BoseOperator.GET, mac)
            }
        }
        peers.clear()
        peers.putAll(next)
    }

    /**
     * One device's information (Bose's DeviceManagementInfoProcessingStatusResultResponse): its address, a flags byte (bit 0 connected, bit 1 this phone, bit 2 a Bose product, bit 3 a component),
     * two bytes, and the name as text: after one more byte for a Bose product, else right after them.
     */
    private fun peerInfo(p: ByteArray) {
        if (p.size < 9) return
        val mac = p.copyOf(MAC)
        val key = mac.joinToString("") { it.toHex2() }
        val flags = p.u8(MAC)
        val start = if (flags and 4 != 0) 10 else 9
        val name = if (p.size > start) p.copyOfRange(start, p.size).decodeToString().trim { it <= ' ' || it == '\u0000' }.ifEmpty { null } else null
        peers[key] = Peer(mac, name, flags and 1 != 0, flags and 2 != 0)
    }

    /** What the screens name a device: its name, or its address's last two bytes when it has none or another carries the same name. */
    private fun peerLabel(p: Peer, all: Collection<Peer>): String {
        val tail = p.mac.takeLast(2).joinToString("") { it.toHex2().uppercase() }
        val name = p.name ?: return "?? $tail"
        return if (all.count { it.name == name } > 1) "$name ($tail)" else name
    }

    private fun peerRows(): List<Setting> {
        // This phone's own entry is left out of every action: cutting it would cut PairFree's channel.
        val others = peers.values.filter { !it.local }
        if (others.isEmpty()) return emptyList()
        val off = others.filter { !it.connected }.map { peerLabel(it, others) }
        val on = others.filter { it.connected }.map { peerLabel(it, others) }
        return buildList {
            if (off.isNotEmpty()) add(Setting.Choice(KEY_PEER_CONNECT, null, off))
            if (on.isNotEmpty()) add(Setting.Choice(KEY_PEER_DISCONNECT, null, on))
            add(Setting.Choice(KEY_PEER_DELETE, null, others.map { peerLabel(it, others) }))
        }
    }

    /** The packet that connects, disconnects or forgets the device [label] names (the screens confirm forgetting first), as Bose's app writes each. */
    private fun peerChange(key: String, label: String): BosePacket? {
        val others = peers.values.filter { !it.local }
        val target = others.firstOrNull { peerLabel(it, others) == label } ?: return null
        return when (key) {
            // Connect takes a zero byte before the address (DeviceManagementConnectStartPacket), disconnect and remove the address alone.
            KEY_PEER_CONNECT -> BosePacket(BoseFunction.DEVICE_MANAGEMENT_CONNECT, BoseOperator.START, byteArrayOf(0) + target.mac)
            KEY_PEER_DISCONNECT -> BosePacket(BoseFunction.DEVICE_MANAGEMENT_DISCONNECT, BoseOperator.START, target.mac)
            else -> BosePacket(BoseFunction.DEVICE_MANAGEMENT_REMOVE_DEVICE, BoseOperator.START, target.mac).also { peers.remove(target.mac.joinToString("") { it.toHex2() }) }
        }
    }

    /**
     * The battery: one record of the level, the minutes left (2 bytes, FFFF unknown) and the component
     * (0 single, 1 right, 2 left, 3 case), as Bose's app reads it; one battery may come without a
     * component. A level over 100 is unknown.
     */
    private fun battery(p: ByteArray) {
        if (p.isEmpty()) return
        val records = if (p.size <= RECORD) listOf(p) else (0 until p.size / RECORD).map { p.copyOfRange(it * RECORD, it * RECORD + RECORD) }
        val values = mutableMapOf<Command, Value>()
        for (r in records) {
            val level = r.u8(0).takeIf { it <= 100 }
            when (if (r.size >= RECORD) r.u8(3) else SINGLE) {
                SINGLE -> values[Command.BATTERY_LEFT] = Value.Number(level)
                RIGHT -> values[Command.BATTERY_RIGHT] = Value.Number(level)
                LEFT -> values[Command.BATTERY_LEFT] = Value.Number(level)
                CASE -> values[Command.BATTERY_CASE] = Value.Number(level)
            }
        }
        state = state.copy(values = state.values + values)
    }

    /**
     * The EQ: four bytes per band, its minimum, maximum and value (signed) and its id. A band whose minimum is above its
     * maximum is left out: it cannot be a slider, and [groups] would throw on it for the rest of the connection.
     */
    private fun rangeControl(p: ByteArray): List<EqBand> =
        (0 until p.size / EQ_BAND).map { i ->
            val at = i * EQ_BAND
            EqBand(p.u8(at + 3), p[at].toInt(), p[at + 1].toInt(), p[at + 2].toInt())
        }.filter { it.min <= it.max }

    /** A mode's configuration: index, prompt (2 bytes), user slot, set up, favourite, then 32 bytes of name. */
    private fun mode(p: ByteArray): Mode? {
        if (p.size < MODE_NAME_END) return null
        val name = p.copyOfRange(MODE_NAME_START, MODE_NAME_END).takeWhile { it != 0.toByte() }.toByteArray().decodeToString()
        return Mode(p.u8(0), (p.u8(1) shl 8) or p.u8(2), name, userSlot = p.u8(3) == 1, configured = p.u8(4) == 1)
    }

    /**
     * The fit test (Bose's `ControlFitQualityStartPacket`, control 15): the earbuds answer with a status for each earbud: which one (1 left, 2 right), the
     * personalisation result, a debug byte and the level. Bose's app (`FitQualityInfo`) counts a complete personalisation at the customisable level as a good fit,
     * a complete one at another level as a poor fit, and every other result as an error, which is no result here.
     */
    private fun fitStatus(p: ByteArray) {
        val fit = when {
            p.u8(1) != FIT_COMPLETE -> FitResult.Fit.UNKNOWN
            p.u8(3) == FIT_CUSTOMIZABLE -> FitResult.Fit.GOOD
            else -> FitResult.Fit.NOT_FIT
        }
        val held = state.fit
        state = state.copy(fit = when (p.u8(0)) {
            FIT_LEFT -> FitResult(fit, held?.right ?: FitResult.Fit.UNKNOWN)
            FIT_RIGHT -> FitResult(held?.left ?: FitResult.Fit.UNKNOWN, fit)
            else -> held
        })
    }

    /** True for the earbuds of Bose's that have the fit test: the QC Earbuds II and the QC Ultra Earbuds. */
    /** The ways to change the volume the headphones list: off, plus each the supported bits name (the app's own reading: bit 0 buttons, bit 1 touch, both motion). */
    private fun volumeOptions(bits: Int, current: Int): List<String> = buildList {
        add(VOLUME_CONTROL.getValue(0))
        if (bits and 1 != 0) add(VOLUME_CONTROL.getValue(1))
        if (bits and 2 != 0) add(VOLUME_CONTROL.getValue(2))
        if (bits and 3 == 3) add(VOLUME_CONTROL.getValue(3))
        VOLUME_CONTROL[current]?.let { if (it !in this) add(it) }
    }

    /** On-head detection: the switch, and the automatic play, answer and transparency the headphones have. */
    private fun onHeadRows(): List<Setting> {
        val h = onHead ?: return emptyList()
        return buildList {
            add(Setting.Toggle(ON_HEAD_KEY, h.u8(0) and 1 != 0))
            if (h.u8(0) and 2 != 0) add(Setting.Toggle(ON_HEAD_PLAY_KEY, h.u8(1) and 1 != 0, enabled = h.u8(0) and 1 != 0))
            if (h.u8(0) and 4 != 0) add(Setting.Toggle(ON_HEAD_ANSWER_KEY, h.u8(1) and 2 != 0, enabled = h.u8(0) and 1 != 0))
            if (h.u8(0) and 8 != 0) add(Setting.Toggle(ON_HEAD_TRANSPARENCY_KEY, h.u8(1) and 4 != 0, enabled = h.u8(0) and 1 != 0))
        }
    }

    private val hasFitTest: Boolean get() = model?.name in FIT_MODELS
    private val isUltra2Headphones: Boolean get() = productId == 0x4082

    override fun startFitTest(): List<ByteArray>? {
        if (!hasFitTest) return null
        state = state.copy(fit = null)
        return listOf(BosePacket.start(BoseFunction.CONTROL_FIT_QUALITY).bytes())
    }

    /** Puts the firmware where the shared screens read it: the model's name and the version. */
    private fun refresh() {
        if (state.fitTest != hasFitTest) state = state.copy(fitTest = hasFitTest)
        val fw = firmware ?: return
        val name = model?.name ?: productId?.let { "Bose " + it.toString(16).uppercase().padStart(4, '0') } ?: "Bose"
        state = state.copy(values = state.values + (Command.FIRMWARE_VERSION to Value.Text("${name}_$fw")))
    }

    /** Every setting the device has, grouped by heading and tab. */
    public val groups: List<SettingGroup>
        get() = listOfNotNull(
            group("noise", SettingTab.HOME, noiseRows()),
            group("bose_modes", SettingTab.HOME, modeEditorRows()),
            group(
                "sound", SettingTab.SOUND,
                eq.mapNotNull { b -> EQ_KEYS[b.id]?.let { Setting.Level(it, b.value.coerceIn(b.min, b.max), b.min, b.max) } } +
                    listOfNotNull(
                        volume?.let { (max, now) -> Setting.Level("bose_volume", now, 0, max) },
                        latency?.takeIf { it.third > it.second }?.let { (now, low, high) -> Setting.Level("bose_latency", now.coerceIn(low, high), low, high) },
                        (modeSpatial()?.u8(MODE_CONFIG_SPATIAL) ?: ultra2Config()?.u8(2) ?: spatial)?.let { v ->
                            SPATIAL.firstOrNull { it.first == v }?.let { Setting.Choice(SPATIAL_KEY, it.second, SPATIAL.map { s -> s.second }) }
                        },
                    ),
            ),
            group("find", SettingTab.DEVICE, listOfNotNull(chirping?.let { Setting.Action("find", it) })),
            group(
                "touch", SettingTab.CONTROLS,
                listOfNotNull(
                    flags[DISABLE_TOUCH_KEY]?.takeIf { isUltra2Headphones }?.let { Setting.Toggle(TOUCH_CONTROLS_KEY, it) },
                    button?.let(::buttonRow),
                ),
            ),
            group(
                "connection", SettingTab.DEVICE,
                listOfNotNull(
                    multipoint?.takeIf { it and MULTIPOINT_SUPPORTED != 0 }?.let {
                        val on = it and MULTIPOINT_ENABLED != 0
                        // Some models cannot turn it off (Bose's "disable supported" bit).
                        Setting.Toggle("multipoint", on, enabled = !on || it and MULTIPOINT_DISABLE_SUPPORTED != 0)
                    },
                    standbyMinutes?.let { m ->
                        val current = if (m == 0) NEVER else m.toString()
                        Setting.Choice(AUTO_OFF_KEY, current, (STANDBY_MINUTES.map { it.toString() } + NEVER + current).distinct())
                    },
                    autoPlayPause?.let { Setting.Toggle("pause_taken_off", it) },
                    autoAnswer?.let { Setting.Toggle("auto_answer", it) },
                ) + FLAGS.keys.filterNot { it == DISABLE_TOUCH_KEY && isUltra2Headphones }
                    .mapNotNull { key -> flags[key]?.let { Setting.Toggle(key, it) } } + onHeadRows() + listOfNotNull(
                    leAudio?.let { Setting.Toggle("bose_le_audio", it) },
                    modesPersist?.let { Setting.Toggle("bose_modes_persist", it) },
                    volumeControl?.takeIf { it.second != 0 }?.let { (value, bits) ->
                        Setting.Choice(VOLUME_CONTROL_KEY, VOLUME_CONTROL[value], volumeOptions(bits, value))
                    },
                    teamsButton?.takeIf { it in TEAMS_BUTTON }?.let { Setting.Choice(TEAMS_BUTTON_KEY, TEAMS_BUTTON[it], TEAMS_BUTTON.values.toList()) },
                    alerts?.let { Setting.Toggle(ALERT_RINGTONE, it and 1 != 0) },
                    alerts?.let { Setting.Toggle(ALERT_HAPTICS, it and 2 != 0) },
                ) + listOfNotNull(
                    voicePrompts?.takeIf { it and PROMPTS_TOGGLABLE != 0 }?.let { Setting.Toggle("voice_prompts", it and PROMPTS_ENABLED != 0) },
                ) + peerRows() + listOfNotNull(pairingMode?.let { Setting.Action(KEY_PAIRING_MODE, it) }),
            ),
            group(
                "calls", SettingTab.DEVICE,
                listOfNotNull(
                    sidetone?.let { s ->
                        val supported = if (s.size >= 3) s.u8(2) else ALL_SIDETONE
                        val options = SIDETONE.filter { (value, _) -> supported and (1 shl value) != 0 }.map { it.second }
                        Setting.Choice("sidetone_level", SIDETONE.firstOrNull { it.first == s.u8(1) }?.second, options)
                    },
                ),
            ),
            // Bose's library powers off with Control's Power, START 00 (ControlPowerStartPacket), as bosectl does.
            group(PowerActions.GROUP, SettingTab.DEVICE, listOf(Setting.Action(PowerActions.POWER_OFF))),
        )

    private fun noiseRows(): List<Setting> = buildList {
        val listed = modes.sortedValues().filter { it.listed }
        val current = currentMode
        if (listed.isNotEmpty() && current != null) {
            add(Setting.Choice("audio_mode", listed.firstOrNull { it.index == current }?.let(::optionOf), listed.map(::optionOf)))
            // Bose's app (13.3.4) has no screen for the mode at start (31.4): it never reads or writes it (issue #106).
        }
        modeLevel()?.let { add(Setting.Level(ANC_LEVEL_KEY, MODE_LEVEL_MAX - it.u8(MODE_CONFIG_CNC), 0, MODE_LEVEL_MAX)) }
        modeWind()?.let { add(Setting.Toggle(WIND_BLOCK_KEY, it.u8(MODE_CONFIG_WIND) == 1)) }
        modeAuto()?.let { add(Setting.Toggle(KEY_MODE_AUTO, it.u8(MODE_CONFIG_AUTO) == 1)) }
        modeAnc()?.let { add(Setting.Toggle(KEY_MODE_ANC, it.u8(MODE_CONFIG_ANC) == 1)) }
        anr?.let { v -> add(Setting.Choice("anr", ANR.firstOrNull { it.first == v }?.second, ANR.map { it.second })) }
        ultra2Config()?.let { config ->
            if (config.u8(4) in 0..1) add(Setting.Toggle(ANC_KEY, config.u8(4) == 1))
            if (config.u8(3) in 0..1) add(Setting.Toggle(WIND_BLOCK_KEY, config.u8(3) == 1))
        }
        cnc?.takeIf { !levelInModes() }?.let { c ->
            val max = c.u8(0) - 1
            val step = ultra2Config()?.u8(0) ?: c.u8(1)
            if (max > 0) {
                val key = if (productId == QC_ULTRA_2_HEADPHONES) ANC_LEVEL_KEY else "noise_level"
                add(Setting.Level(key, convertNoiseLevel(step.coerceIn(0, max), max), 0, max))
            }
        }
    }

    /**
     * The configurable button (Bose's SettingsButtons, 1.9): the button, its gesture, the action, then a mask of the
     * actions it can take and one of those it cannot take now, read as Bose's app reads them (the last byte holds
     * actions 0 to 7). PairFree offers those that need nothing set up elsewhere, and shows any other as it is.
     */
    private fun buttonRow(b: ByteArray): Setting.Choice {
        val supported = actionMask(b, 3)
        val unavailable = actionMask(b, MASK_SIZE + 3)
        val offered = supported.filter { it in SELECTABLE_ACTIONS && it !in unavailable }
        return Setting.Choice(BUTTON_KEY + b.u8(0), actionName(b.u8(2)), (offered + b.u8(2)).distinct().map(::actionName))
    }

    /** The actions a mask of up to four bytes from [at] names, as Bose's BitSetUtil reads it: bit 0 is in the last byte. */
    private fun actionMask(b: ByteArray, at: Int): List<Int> {
        if (b.size <= at) return emptyList()
        val bytes = b.copyOfRange(at, minOf(at + MASK_SIZE, b.size))
        return (1 until bytes.size * 8).filter { i -> (bytes[bytes.size - 1 - i / 8].toInt() shr (i % 8)) and 1 == 1 }
    }

    private fun actionName(id: Int): String = ACTIONS[id] ?: "other_$id"

    /** A mode as a choice: its name, with its index where two share a name. */
    private fun optionOf(m: Mode): String = if (modes.sortedValues().count { it.listed && it.name == m.name } > 1) "${m.name} (${m.index})" else m.name

    private fun group(key: String, tab: SettingTab, settings: List<Setting>) = settings.takeIf { it.isNotEmpty() }?.let { SettingGroup(key, tab, it) }

    /**
     * The packets for a change from the screens, or null when the device does not have the setting.
     * The change shows at once; the device's answer replaces it.
     */
    public fun change(change: SettingChange): List<BosePacket>? {
        val setting = groups.flatMap { it.settings }.firstOrNull { it.key == change.key } ?: return null
        val out: BosePacket = when (change) {
            is SettingChange.Toggle -> {
                if (setting !is Setting.Toggle || !setting.enabled) return null
                val on = change.on
                val b = if (on) 1 else 0
                when (change.key) {
                    "multipoint" -> BosePacket.setGet(BoseFunction.SETTINGS_MULTIPOINT, b).also {
                        multipoint = multipoint?.let { m -> if (on) m or MULTIPOINT_ENABLED else m and MULTIPOINT_ENABLED.inv() }
                    }
                    "pause_taken_off" -> BosePacket.setGet(BoseFunction.SETTINGS_AUTO_PLAY_PAUSE, b).also { autoPlayPause = on }
                    "auto_answer" -> BosePacket.setGet(BoseFunction.SETTINGS_AUTO_ANSWER, b).also { autoAnswer = on }
                    ANC_KEY -> changeAudioConfig(4, b) ?: return null
                    KEY_MODE_AUTO -> modeAuto()?.let { modeEdit(it.copyOf().also { c -> c[MODE_CONFIG_AUTO] = b.toByte() }) } ?: return null
                    KEY_MODE_ANC -> modeAnc()?.let { modeEdit(it.copyOf().also { c -> c[MODE_CONFIG_ANC] = b.toByte() }) } ?: return null
                    WIND_BLOCK_KEY -> modeWind()?.let { modeWrite(it.copyOf().also { c -> c[MODE_CONFIG_WIND] = b.toByte() }) } ?: changeAudioConfig(3, b) ?: return null
                    ALERT_RINGTONE, ALERT_HAPTICS -> {
                        // Bose's SettingsAlertsSetGetPacket: bit 0 the ringtone, bit 1 the haptics, in one byte.
                        val held = alerts ?: return null
                        val bit = if (change.key == ALERT_RINGTONE) 1 else 2
                        val next = if (on) held or bit else held and bit.inv()
                        alerts = next
                        BosePacket.setGet(BoseFunction.SETTINGS_ALERTS, next and 3)
                    }
                    in FLAGS.keys, TOUCH_CONTROLS_KEY -> {
                        val flagKey = if (change.key == TOUCH_CONTROLS_KEY) DISABLE_TOUCH_KEY else change.key
                        BosePacket.setGet(FLAGS.getValue(flagKey), b).also { flags[flagKey] = on }
                    }
                    "bose_le_audio" -> BosePacket.setGet(BoseFunction.SETTINGS_LE_AUDIO_CONTROL, b).also { leAudio = on }
                    "bose_modes_persist" -> BosePacket.setGet(BoseFunction.AUDIO_MODES_PERSISTENCE, b).also { modesPersist = on }
                    ON_HEAD_KEY, ON_HEAD_PLAY_KEY, ON_HEAD_ANSWER_KEY, ON_HEAD_TRANSPARENCY_KEY -> {
                        val held = onHead ?: return null
                        val next = held.copyOf()
                        if (change.key == ON_HEAD_KEY) {
                            next[0] = ((next.u8(0) and 1.inv()) or b).toByte()
                        } else {
                            val bit = when (change.key) { ON_HEAD_PLAY_KEY -> 1; ON_HEAD_ANSWER_KEY -> 2; else -> 4 }
                            next[1] = (if (on) next.u8(1) or bit else next.u8(1) and bit.inv()).toByte()
                        }
                        onHead = next
                        BosePacket.setGet(BoseFunction.SETTINGS_ON_HEAD_DETECTION, next.u8(0) and 1, next.u8(1) and 7)
                    }
                    "voice_prompts" -> {
                        // Bose's app writes on (bit 5) and the language (bits 0 to 4) in one byte.
                        val v = voicePrompts ?: return null
                        val next = (if (on) PROMPTS_ENABLED else 0) or (v and LANGUAGE_MASK)
                        voicePrompts = (v and PROMPTS_ENABLED.inv()) or (next and PROMPTS_ENABLED)
                        BosePacket.setGet(BoseFunction.SETTINGS_VOICE_PROMPTS, next)
                    }
                    else -> return null
                }
            }
            is SettingChange.Level -> {
                if (setting !is Setting.Level) return null
                val v = change.value.coerceIn(setting.min, setting.max)
                when (change.key) {
                    ANC_LEVEL_KEY -> modeLevel()?.let { modeLevelWrite(it, v) } ?: noiseLevel(convertNoiseLevel(v, setting.max)) ?: return null
                    "noise_level" -> noiseLevel(convertNoiseLevel(v, setting.max)) ?: return null
                    "bose_latency" -> {
                        latency = latency?.copy(first = v) ?: return null
                        BosePacket.setGet(BoseFunction.AUDIO_MANAGEMENT_LATENCY, v shr 8, v and 0xFF)
                    }
                    "bose_volume" -> {
                        volume = volume?.copy(second = v) ?: return null
                        BosePacket.setGet(BoseFunction.AUDIO_MANAGEMENT_VOLUME, v)
                    }
                    else -> {
                        val band = EQ_KEYS.entries.firstOrNull { it.value == change.key }?.key ?: return null
                        eq = eq.map { if (it.id == band) it.copy(value = v) else it }
                        BosePacket.setGet(BoseFunction.SETTINGS_RANGE_CONTROL, v and 0xFF, band)
                    }
                }
            }
            is SettingChange.Choice -> {
                if (setting !is Setting.Choice || change.option !in setting.options) return null
                when (change.key) {
                    VOLUME_CONTROL_KEY -> {
                        val v = VOLUME_CONTROL.entries.firstOrNull { it.value == change.option }?.key ?: return null
                        volumeControl = volumeControl?.copy(first = v) ?: return null
                        BosePacket.setGet(BoseFunction.SETTINGS_VOLUME_CONTROL, v)
                    }
                    TEAMS_BUTTON_KEY -> {
                        val v = TEAMS_BUTTON.entries.firstOrNull { it.value == change.option }?.key ?: return null
                        teamsButton = v
                        BosePacket.setGet(BoseFunction.SETTINGS_TEAMS_BUTTON_MODE, v)
                    }
                    "audio_mode" -> {
                        val mode = modes.sortedValues().firstOrNull { it.listed && optionOf(it) == change.option } ?: return null
                        currentMode = mode.index
                        // The mode, then the voice prompt flag 1, as Bose's app sends it from its list (C19041rS4: START 31.3 [index, 1]).
                        BosePacket.start(BoseFunction.AUDIO_MODES_CURRENT_MODE, mode.index, 1)
                    }
                    "anr" -> {
                        val v = ANR.firstOrNull { it.second == change.option }?.first ?: return null
                        anr = v
                        BosePacket.setGet(BoseFunction.SETTINGS_ANR, v)
                    }
                    AUTO_OFF_KEY -> {
                        val m = if (change.option == NEVER) 0 else change.option.toIntOrNull() ?: return null
                        standbyMinutes = m
                        // Bose's app: one byte up to 255 minutes, else two, the low one first.
                        if (m <= 0xFF) BosePacket.setGet(BoseFunction.SETTINGS_STANDBY_TIMER, m)
                        else BosePacket.setGet(BoseFunction.SETTINGS_STANDBY_TIMER, m and 0xFF, m shr 8)
                    }
                    KEY_MODE_NEW -> createMode(change.option) ?: return null
                    KEY_MODE_RENAME -> {
                        val config = currentMode?.let { modeConfigs[it] } ?: return null
                        val prompt = modeNames().firstOrNull { it.first == change.option }?.second ?: return null
                        modeEdit(renamed(config, prompt, change.option))
                    }
                    KEY_MODE_DELETE -> clearMode(change.option) ?: return null
                    SPATIAL_KEY -> {
                        val v = SPATIAL.firstOrNull { it.second == change.option }?.first ?: return null
                        val own = modeSpatial()
                        if (own != null) modeEdit(own.copyOf().also { it[MODE_CONFIG_SPATIAL] = v.toByte() })
                        else if (ultra2Config() != null) changeAudioConfig(2, v) ?: return null
                        else BosePacket.setGet(BoseFunction.AUDIO_MANAGEMENT_SPATIAL_AUDIO_MODE, v).also { spatial = v }
                    }
                    KEY_PEER_CONNECT, KEY_PEER_DISCONNECT, KEY_PEER_DELETE -> peerChange(change.key, change.option) ?: return null
                    "sidetone_level" -> {
                        val s = sidetone ?: return null
                        val v = SIDETONE.firstOrNull { it.second == change.option }?.first ?: return null
                        sidetone = s.copyOf().also { it[1] = v.toByte() }
                        // Whether it is kept (bit 0 of the first byte, as the device reported it), then the level.
                        BosePacket.setGet(BoseFunction.SETTINGS_SIDETONE, s.u8(0) and 1, v)
                    }
                    else -> {
                        // The button: its id and gesture as the device reported them, then the action.
                        val b = button?.takeIf { change.key == BUTTON_KEY + it.u8(0) } ?: return null
                        val action = (listOf(b.u8(2)) + ACTIONS.keys).firstOrNull { actionName(it) == change.option } ?: return null
                        button = b.copyOf().also { it[2] = action.toByte() }
                        BosePacket.setGet(BoseFunction.SETTINGS_BUTTONS, b.u8(0), b.u8(1), action)
                    }
                }
            }
            // The screen asks the user to confirm first.
            is SettingChange.Press -> when (change.key) {
                PowerActions.POWER_OFF -> BosePacket.start(BoseFunction.CONTROL_POWER, POWER_OFF)
                // The find chirp: begin (1) or end (0), as Bose's ControlChirpStartPacket.
                "find" -> {
                    val on = chirping ?: return null
                    chirping = !on
                    BosePacket.start(BoseFunction.CONTROL_CHIRP, if (on) 0 else 1)
                }
                // Pairing mode, so another device can pair: on (1) or off (0), as Bose's DeviceManagementPairingModeStartPacket.
                KEY_PAIRING_MODE -> {
                    val on = pairingMode ?: return null
                    pairingMode = !on
                    BosePacket.start(BoseFunction.DEVICE_MANAGEMENT_PAIRING_MODE, if (on) 0 else 1)
                }
                else -> return null
            }
            is SettingChange.Remove, is SettingChange.Preset -> return null
        }
        return listOf(out)
    }

    /**
     * The noise cancelling level. Models with AudioModes' settings (31.10) take it there, with the rest
     * of those settings as they are, as bosectl writes it; the others through Settings' CNC (1.5): the
     * step, and whether it is on.
     */
    private fun noiseLevel(v: Int): BosePacket? {
        val c = cnc ?: return null
        cnc = c.copyOf().also { it[1] = v.toByte() }
        return changeAudioConfig(0, v) ?: BosePacket.setGet(BoseFunction.SETTINGS_CNC, v, c.u8(2) and CNC_ENABLED)
    }

    /**
     * The current mode's whole 31.6 reply when the noise cancelling level is that mode's own, as in Bose's app: the device answered 31.2 and not 31.10
     * (the app builds the 1.5 slider only without 31.2, and 31.10 only when it answers) and the mode lets the level change (flag bit 0).
     */
    private fun modeLevel(): ByteArray? {
        if (!levelInModes()) return null
        val config = modeConfigs[currentMode ?: return null] ?: return null
        // The level cannot change in a mode with wind block on (byte 46, WindBlockEnabled): the QC Headphones' report (issue #106, 2026-12-09) holds a mode with flag 09 and wind 01,
        // which the owner's screenshots of Bose's app show without a level, and one with flag 09 and wind 00 with it; Quiet and Aware have flag 00.
        if (config.size > MODE_CONFIG_WIND && config.u8(MODE_CONFIG_WIND) == 1) return null
        return config.takeIf { it.u8(MODE_CONFIG_FLAGS) and MODE_CNC_MUTABLE != 0 }
    }

    /** Whether the noise cancelling level belongs to each mode (the device answered 31.2 and not 31.10) and not to the 1.5 slider. */
    private fun levelInModes(): Boolean = modesCapabilities != null && settingsConfig == null

    /**
     * Bose's write for a mode's level: 31.6 SETGET, `[index, prompt, prompt, name x32, level, auto, (spatial, wind), (anc)]`
     * (AudioModesModeConfigSetGetPacket), the other fields as the mode's last reply held them. The wire step runs 0 (strongest) to 10.
     */
    private fun modeLevelWrite(config: ByteArray, strength: Int): BosePacket {
        val wire = (MODE_LEVEL_MAX - strength).coerceIn(0, MODE_LEVEL_MAX)
        return modeWrite(config.copyOf().also { it[MODE_CONFIG_CNC] = wire.toByte() })
    }

    /** The same write for a [config] whose fields were changed: the app's packet carries the whole mode, so one changed byte is the rest as the device reported it. */
    private fun modeWrite(config: ByteArray): BosePacket {
        val name = config.copyOfRange(MODE_NAME_START, MODE_NAME_END).also { n -> n.indexOf(0).takeIf { it >= 0 }?.let { n.fill(0, it, n.size) } }
        val payload = byteArrayOf(config[0], config[1], config[2]) + name + byteArrayOf(config[MODE_CONFIG_CNC], config[43]) +
            (if (config.size >= 45) byteArrayOf(config[44], if (config.size >= 47) config[46] else 0) else byteArrayOf()) +
            (if (config.size >= 48) byteArrayOf(config[47]) else byteArrayOf())
        modeConfigs[config.u8(0)] = config.copyOf()
        return BosePacket(BoseFunction.AUDIO_MODES_MODE_CONFIG, BoseOperator.SETGET, payload)
    }

    /**
     * The current mode's whole 31.6 reply when the mode lets its wind block change (flag bit 3, the app's `anrWindToggleMutable`) and the reply carries the wind byte (47 bytes or more):
     * the switch is the mode's own on a device whose modes hold their settings.
     */
    private fun modeWind(): ByteArray? {
        if (!levelInModes()) return null
        val config = modeConfigs[currentMode ?: return null] ?: return null
        if (config.size <= MODE_CONFIG_WIND || config.u8(MODE_CONFIG_WIND) !in 0..1) return null
        return config.takeIf { it.u8(MODE_CONFIG_FLAGS) and MODE_WIND_MUTABLE != 0 }
    }

    // ---- The mode editor (Bose's mode details and naming screens, QP4 and MQ4 of 13.3.4; docs/bose/PROTOCOL.md section 7) ----

    /** A bit of the capabilities' byte 5 (Bose's AudioModesCapabilitiesResponse): 0 level, 1 auto level, 2 spatial audio, 3 wind block, 4 favourites, 5 ANC toggle. */
    private fun capability(bit: Int): Boolean = modesCapabilities?.let { it.size > CAPABILITY_BITS && (it.u8(CAPABILITY_BITS) shr bit) and 1 == 1 } ?: false

    /** The number of modes the headphones hold, Bose's and the user's together: the count the favourites' bitmask carries. */
    private fun modeSlots(): Int = modesCapabilities?.takeIf { it.size >= 2 }?.let { it.u8(0) + it.u8(1) } ?: 0

    private fun userModeSlots(): Int = modesCapabilities?.takeIf { it.size >= 2 }?.u8(1) ?: 0

    /** How few favourites the headphones keep (the capabilities' seventh byte, 0 when it is not there). */
    private fun minimumFavorites(): Int = modesCapabilities?.takeIf { it.size > CAPABILITY_BITS + 1 }?.u8(CAPABILITY_BITS + 1) ?: 0

    /**
     * The favourites as Bose's `AudioModesFavoritesResponse` reads them: a byte with the number of modes, then ceil(n / 8) bytes of bits, the last one holding modes 0 to 7.
     */
    private fun favoritesOf(p: ByteArray): List<Int>? {
        if (p.isEmpty()) return null
        val bytes = (p.u8(0) + 7) / 8
        if (p.size < bytes + 1) return null
        return buildList { for (i in bytes downTo 1) for (bit in 0 until 8) if ((p.u8(i) shr bit) and 1 == 1) add((bytes - i) * 8 + bit) }
    }

    /** Bose's `AudioModesFavoritesSetGetPacket` payload: the number of modes, then the bitmask with each favourite's bit, mode 0 in the last byte. */
    private fun favoritesPacket(list: List<Int>): BosePacket {
        val n = modeSlots()
        val size = (n + 7) / 8 + 1
        val out = ByteArray(size)
        out[0] = n.toByte()
        for (m in list) if (m < n) out[size - 1 - m / 8] = (out[size - 1 - m / 8].toInt() or (1 shl (m % 8))).toByte()
        return BosePacket(BoseFunction.AUDIO_MODES_FAVORITES, BoseOperator.SETGET, out)
    }

    /** The prompts the headphones say a mode may carry (Bose's `AudioModesNamesResponse`: five bytes of bits, prompt 8 * byte + bit; the last byte only to bit 4). */
    private fun namesOf(p: ByteArray): Set<Int> = buildSet {
        for (i in 0 until minOf(p.size, 5)) for (bit in 0 until 8) if ((i != 4 || bit <= 4) && (p.u8(i) shr bit) and 1 == 1) add(i * 8 + bit)
    }

    /** The names Bose's naming screen offers (its `ModeNameCollection`), limited to those the headphones list when they list any. */
    private fun modeNames(): List<Pair<String, Int>> {
        val supported = namesSupported?.takeIf { it.isNotEmpty() }
        return MODE_NAMES.filter { supported == null || it.second in supported }.ifEmpty { MODE_NAMES }
    }

    private fun modeNameKey(m: Mode): String? = MODE_NAMES.firstOrNull { it.second == m.prompt }?.first

    /** The first slot with no prompt, which a new mode is written to (Bose's `C19041rS4.j2`), when the headphones have user modes. */
    private fun emptySlot(): Mode? {
        if (userModeSlots() == 0) return null
        return modes.sortedValues().firstOrNull { it.prompt == PROMPT_NONE && it.userSlot && modeConfigs[it.index] != null }
    }

    /** The modes the user may clear: set up, in a user slot, and not one of the last favourites the headphones need. */
    private fun clearableModes(): List<Mode> {
        val keep = if (capability(4)) favorites?.takeIf { it.size <= minimumFavorites() }.orEmpty().toSet() else emptySet()
        return modes.sortedValues().filter { it.userSlot && it.configured && it.listed && it.index !in keep && modeConfigs[it.index] != null }
    }

    /** The rows of the editor: rename the current mode, add a mode, clear a mode. Where the headphones answer 31.2 and have user modes only. */
    private fun modeEditorRows(): List<Setting> {
        if (modesCapabilities == null || userModeSlots() == 0) return emptyList()
        val names = modeNames().map { it.first }
        return buildList {
            val current = currentMode?.let { modes[it] }
            if (current != null && current.userSlot && current.configured && modeConfigs[current.index] != null) add(Setting.Choice(KEY_MODE_RENAME, modeNameKey(current), names))
            if (emptySlot() != null) add(Setting.Choice(KEY_MODE_NEW, null, names))
            clearableModes().takeIf { it.isNotEmpty() }?.let { add(Setting.Choice(KEY_MODE_DELETE, null, it.map(::optionOf))) }
        }
    }

    /** The write that gives [config]'s mode the prompt and name [prompt] and [name], the rest as it is. */
    private fun renamed(config: ByteArray, prompt: Int, name: String): ByteArray {
        val next = config.copyOf()
        next[1] = (prompt shr 8).toByte()
        next[2] = prompt.toByte()
        next.fill(0, MODE_NAME_START, MODE_NAME_END)
        // Bose's `getModeName`: at most 31 bytes, then a zero.
        name.encodeToByteArray().take(MODE_NAME_END - MODE_NAME_START - 1).toByteArray().copyInto(next, MODE_NAME_START)
        return next
    }

    /** Writes a mode (31.6 SETGET) and keeps what the screen shows in step until the headphones answer. */
    private fun modeEdit(config: ByteArray): BosePacket {
        val packet = modeWrite(config)
        mode(config)?.let { modes[it.index] = it }
        return packet
    }

    private fun createMode(label: String): BosePacket? {
        val slot = emptySlot() ?: return null
        val (_, prompt) = modeNames().firstOrNull { it.first == label } ?: return null
        val config = modeConfigs[slot.index] ?: return null
        pendingNew = slot.index
        // A new mode starts at level 5, as Bose's naming screen writes it (MQ4.F), the other fields as the empty slot holds them; it counts as set up at once.
        val next = renamed(config, prompt, label).also { it[MODE_CONFIG_CNC] = NEW_MODE_LEVEL.toByte(); it[4] = 1 }
        return modeEdit(next)
    }

    /** The new mode is there: it joins the favourites and becomes the current mode, as Bose's mode screen leaves it (QP4.s2 and r4). */
    private fun finishNew(index: Int) {
        pendingNew = null
        val held = favorites
        if (capability(4) && held != null && index !in held) {
            val next = (held + index).sorted()
            favorites = next
            outbox += favoritesPacket(next)
        }
        currentMode = index
        outbox += BosePacket.start(BoseFunction.AUDIO_MODES_CURRENT_MODE, index, 1)
    }

    /** Clears a user mode: its slot goes back to no prompt (31.9 START with the index, Bose's `AudioModesResetStartPacket`), as Bose's "Clear mode" does. */
    private fun clearMode(label: String): BosePacket? {
        val target = clearableModes().firstOrNull { optionOf(it) == label } ?: return null
        pendingDelete = target.index
        return BosePacket.start(BoseFunction.AUDIO_MODES_RESET, target.index)
    }

    /** When the reset is refused Bose's app writes the slot back with no prompt, no name and level 5 (QP4.n2). */
    private fun clearByHand() {
        val index = pendingDelete ?: return
        val config = modeConfigs[index] ?: return
        outbox += modeEdit(renamed(config, PROMPT_NONE, "").also { it[MODE_CONFIG_CNC] = NEW_MODE_LEVEL.toByte(); it[4] = 0 })
    }

    /** The mode is cleared: out of the favourites, off the screen when it was the current one, and every mode read again. */
    private fun finishDelete(index: Int) {
        pendingDelete = null
        val held = favorites
        if (capability(4) && held != null && index in held) {
            val next = held - index
            favorites = next
            outbox += favoritesPacket(next)
        }
        if (currentMode == index) {
            // Bose's app takes the first favourite, or the first mode where the headphones keep none (QP4.h2).
            val next = if (capability(4)) favorites?.firstOrNull() ?: 0 else 0
            currentMode = next
            outbox += BosePacket.start(BoseFunction.AUDIO_MODES_CURRENT_MODE, next, 1)
        }
        modes[index]?.let { modes[index] = it.copy(prompt = PROMPT_NONE, name = "", configured = false) }
        outbox += BosePacket.start(BoseFunction.AUDIO_MODES_GET_ALL)
    }

    /** The current mode's whole 31.6 reply when one of its fields is the mode's own: [mutableBit] says the mode lets it change and [capabilityBit] that the headphones have it. */
    private fun modeField(mutableBit: Int, capabilityBit: Int, minSize: Int): ByteArray? {
        if (!levelInModes() || !capability(capabilityBit)) return null
        val config = modeConfigs[currentMode ?: return null] ?: return null
        return config.takeIf { it.size >= minSize && it.u8(MODE_CONFIG_FLAGS) and mutableBit != 0 }
    }

    private fun modeAuto(): ByteArray? = modeField(MODE_AUTO_MUTABLE, 1, MODE_CONFIG_MIN)
    private fun modeSpatial(): ByteArray? = modeField(MODE_SPATIAL_MUTABLE, 2, MODE_CONFIG_SPATIAL + 1)?.takeIf { it.u8(MODE_CONFIG_SPATIAL) in 0..2 }
    private fun modeAnc(): ByteArray? = modeField(MODE_ANC_MUTABLE, 5, MODE_CONFIG_ANC + 1)?.takeIf { it.u8(MODE_CONFIG_ANC) in 0..1 }

    private fun ultra2Config(): ByteArray? = settingsConfig.takeIf { productId == QC_ULTRA_2_HEADPHONES }

    /** Convert between the QC Ultra 2's ambient step and the displayed cancellation strength. */
    private fun convertNoiseLevel(level: Int, max: Int): Int =
        if (productId == QC_ULTRA_2_HEADPHONES) max - level else level

    /** Change one field of the five-byte live configuration while preserving the others. */
    private fun changeAudioConfig(offset: Int, value: Int): BosePacket? {
        val next = settingsConfig?.copyOf() ?: return null
        next[offset] = value.toByte()
        settingsConfig = next
        return BosePacket(BoseFunction.AUDIO_MODES_SETTINGS_CONFIG, BoseOperator.SETGET, next.copyOf())
    }

    /** False for what PairFree never sends: firmware update, factory default, ship mode, reset, authentication. Power off passes: it comes only from an action the user confirms. */
    public fun allowed(packet: BosePacket): Boolean = packet.function !in BoseFunction.NEVER_SEND

    private fun ByteArray.u8(at: Int): Int = this[at].toInt() and 0xFF

    public companion object {
        private const val NOTIFICATION_BLOCK = 9
        private const val NOTIFY_ENABLE = 1

        /** The function blocks Bose's app asks to be told about (`WhitelistedBmapFunctionBlocks.NOTIFICATION_FBLOCKS`): ProductInfo, Settings, Status, DeviceManagement, AudioManagement, Notification, Vpa, Authentication, AudioModes. */
        private val PUSHED_BLOCKS = setOf(2, 1, 0, 4, 5, 18, 16, 31, NOTIFICATION_BLOCK)

        /** Control's Power state for off (Bose's PowerState.Off). */
        private const val POWER_OFF = 0

        /** The settings read on connecting. */
        private val SETTINGS = listOf(
            BoseFunction.SETTINGS_VOICE_PROMPTS, BoseFunction.SETTINGS_CNC, BoseFunction.SETTINGS_ANR,
            BoseFunction.SETTINGS_RANGE_CONTROL, BoseFunction.SETTINGS_MULTIPOINT, BoseFunction.SETTINGS_SIDETONE,
            BoseFunction.SETTINGS_AUTO_PLAY_PAUSE, BoseFunction.SETTINGS_AUTO_ANSWER, BoseFunction.SETTINGS_STANDBY_TIMER,
            BoseFunction.SETTINGS_BUTTONS,
        )

        /**
         * The on/off settings Bose's app has beyond those above, each one byte whose bit 0 is on (its Settings packets, 13.3.4): conversation mode, auto aware,
         * head gestures, flip to off, motion auto-off, disabling touch, auto volume and keeping the noise cancellation level. Not in [WRITTEN]: a model without one
         * answers its read with an error, which must not be read again.
         */
        private val FLAGS = linkedMapOf(
            "bose_conversation_mode" to BoseFunction.SETTINGS_CONVERSATION_MODE, "bose_auto_aware" to BoseFunction.SETTINGS_AUTO_AWARE_MODE,
            "bose_head_gesture" to BoseFunction.SETTINGS_HEAD_GESTURE, "bose_flip_to_off" to BoseFunction.SETTINGS_FLIP_TO_OFF,
            "bose_motion_auto_off" to BoseFunction.SETTINGS_MOTION_INACTIVITY_AUTO_OFF, DISABLE_TOUCH_KEY to BoseFunction.SETTINGS_DISABLE_CAPTOUCH,
            "bose_auto_volume" to BoseFunction.SETTINGS_AUTO_VOLUME_LEVEL, "bose_cnc_persistence" to BoseFunction.SETTINGS_CNC_PERSISTENCE,
        )
        private const val DISABLE_TOUCH_KEY = "bose_disable_touch"
        private const val TOUCH_CONTROLS_KEY = "bose_touch_controls"
        private const val ON_HEAD_KEY = "bose_on_head"
        private const val ON_HEAD_PLAY_KEY = "bose_on_head_play"
        private const val ON_HEAD_ANSWER_KEY = "bose_on_head_answer"
        private const val ON_HEAD_TRANSPARENCY_KEY = "bose_on_head_transparency"
        private const val VOLUME_CONTROL_KEY = "bose_volume_control"
        private const val TEAMS_BUTTON_KEY = "bose_teams_button"
        private val VOLUME_CONTROL = linkedMapOf(0 to "bose_volume_off", 1 to "bose_volume_buttons", 2 to "bose_volume_touch", 3 to "bose_volume_motion")
        private val TEAMS_BUTTON = linkedMapOf(0 to "bose_teams_combination", 1 to "bose_teams_dedicated")
        public const val KEY_PEER_CONNECT: String = "bose_peer_connect"
        public const val KEY_PEER_DISCONNECT: String = "bose_peer_disconnect"
        public const val KEY_PEER_DELETE: String = "bose_peer_delete"
        public const val KEY_PAIRING_MODE: String = "bose_pairing_mode"
        private const val MAC = 6
        private const val ALERT_RINGTONE = "bose_alert_ringtone"
        private const val ALERT_HAPTICS = "bose_alert_haptics"

        /** What the device report shows: the functions PairFree reads. */
        private val REPORTED = SETTINGS.toSet() + FLAGS.values + BoseFunction.SETTINGS_ALERTS + setOf(
            BoseFunction.AUDIO_MANAGEMENT_VOLUME, BoseFunction.CONTROL_CHIRP, BoseFunction.AUDIO_MODES_DEFAULT_MODE, BoseFunction.AUDIO_MODES_PERSISTENCE, BoseFunction.AUDIO_MANAGEMENT_LATENCY, BoseFunction.SETTINGS_ON_HEAD_DETECTION, BoseFunction.SETTINGS_LE_AUDIO_CONTROL, BoseFunction.SETTINGS_VOLUME_CONTROL, BoseFunction.SETTINGS_TEAMS_BUTTON_MODE,
            BoseFunction.AUDIO_MANAGEMENT_SPATIAL_AUDIO_MODE,
            BoseFunction.PRODUCT_INFO_BMAP_VERSION, BoseFunction.PRODUCT_INFO_PRODUCT_ID_VARIANTS, BoseFunction.PRODUCT_INFO_FIRMWARE_VERSION,
            BoseFunction.STATUS_BATTERY_LEVEL, BoseFunction.AUDIO_MODES_CURRENT_MODE, BoseFunction.AUDIO_MODES_SETTINGS_CONFIG,
            BoseFunction.AUDIO_MODES_CAPABILITIES, BoseFunction.AUDIO_MODES_FAVORITES, BoseFunction.AUDIO_MODES_NAMES_SUPPORTED,
        )

        /** What PairFree writes, so a refusal of one is read again. */
        private val WRITTEN = SETTINGS.toSet() + setOf(
            BoseFunction.AUDIO_MODES_CURRENT_MODE, BoseFunction.AUDIO_MODES_SETTINGS_CONFIG, BoseFunction.AUDIO_MANAGEMENT_SPATIAL_AUDIO_MODE,
            BoseFunction.AUDIO_MODES_MODE_CONFIG,
        )

        private val FIT_MODELS = setOf("Bose QC Earbuds II", "Bose QC Ultra Earbuds", "Bose QC Ultra 2 Earbuds")
        private const val FIT_LEFT = 1
        private const val FIT_RIGHT = 2
        private const val FIT_COMPLETE = 0
        private const val FIT_CUSTOMIZABLE = 2

        private const val RECORD = 4
        private const val SINGLE = 0
        private const val RIGHT = 1
        private const val LEFT = 2
        private const val CASE = 3
        private const val EQ_BAND = 4
        private const val MODE_NAME_START = 6
        private const val MODE_NAME_END = 38
        private const val SETTINGS_CONFIG_SIZE = 5
        private const val QC_ULTRA_2_HEADPHONES = 0x4082
        private const val ANC_KEY = "bose_anc"
        private const val ANC_LEVEL_KEY = "bose_anc_level"
        /** A 31.6 reply is at least this long (Bose's app parses bytes 0 to 43 whatever the model). */
        private const val MODE_CONFIG_MIN = 44
        private const val MODE_LEVEL_MAX = 10
        private const val MODE_CONFIG_FLAGS = 41
        private const val MODE_CONFIG_CNC = 42
        private const val MODE_CONFIG_WIND = 46
        private const val MODE_CNC_MUTABLE = 1
        private const val MODE_AUTO_MUTABLE = 2
        private const val MODE_SPATIAL_MUTABLE = 4
        private const val MODE_WIND_MUTABLE = 8
        private const val MODE_ANC_MUTABLE = 16
        private const val MODE_CONFIG_SPATIAL = 44
        private const val MODE_CONFIG_AUTO = 43
        private const val MODE_CONFIG_ANC = 47
        private const val CAPABILITY_BITS = 5
        private const val PROMPT_NONE = 0
        private const val NEW_MODE_LEVEL = 5
        public const val KEY_MODE_NEW: String = "bose_mode_new"
        public const val KEY_MODE_RENAME: String = "bose_mode_rename"
        public const val KEY_MODE_DELETE: String = "bose_mode_delete"
        public const val KEY_MODE_AUTO: String = "bose_mode_auto"
        public const val KEY_MODE_ANC: String = "bose_mode_anc"

        /** The names Bose's naming screen offers (`ModeNameCollection`), each with its prompt (`AudioModesPrompt`): the key of its words, then the prompt. */
        private val MODE_NAMES = listOf(
            "Commute" to 7, "Focus" to 13, "Home" to 10, "Music" to 12, "Outdoor" to 8,
            "Relax" to 14, "Run" to 20, "Walk" to 21, "Work" to 11, "Workout" to 9,
        )
        private const val WIND_BLOCK_KEY = "bose_wind_block"

        // Bose's SettingsMultipointResponse: bit 0 on, bit 1 supported, bit 2 can be turned off.
        private const val MULTIPOINT_ENABLED = 1
        private const val MULTIPOINT_SUPPORTED = 2
        private const val MULTIPOINT_DISABLE_SUPPORTED = 4

        // Bose's SettingsVoicePromptsResponse: bits 0 to 4 the language, bit 5 on, bit 7 can be switched.
        private const val LANGUAGE_MASK = 0x1F
        private const val PROMPTS_ENABLED = 0x20
        private const val PROMPTS_TOGGLABLE = 0x80

        /** Bose's SettingsCncResponse: bit 0 of the third byte is on. */
        private const val CNC_ENABLED = 1

        /** Bose's AnrMode, by value. */
        private val ANR = listOf(0 to "off", 3 to "low", 1 to "high", 2 to "wind")

        /** Bose's SidetoneMode, by value; the reply's third byte has a bit for each the device has. */
        private val SIDETONE = listOf(0 to "off", 3 to "low", 2 to "medium", 1 to "high")
        private const val ALL_SIDETONE = 0x0F

        /** The standby timer's choices: based-connect's for the QC35 (0 is never), as minutes. */
        private const val AUTO_OFF_KEY = "auto_off"
        private const val NEVER = "never"
        private val STANDBY_MINUTES = listOf(5, 20, 40, 60, 180)

        /** Bose's SpatialAudioModeTypes, by value. */
        private const val SPATIAL_KEY = "spatial_audio_mode"
        private val SPATIAL = listOf(0 to "off", 1 to "room", 2 to "head")

        /** The button's row: its key and Bose's ConfigurableButtonId. */
        private const val BUTTON_KEY = "bose_button_"
        private const val MASK_SIZE = 4

        /** Bose's ActionButtonMode, by value, for the ones PairFree names. */
        private val ACTIONS = mapOf(
            1 to "voice_assistant", 2 to "noise_cycle", 3 to "battery_level", 4 to "play_pause", 5 to "cnc_up", 6 to "cnc_down",
            7 to "wake_word", 8 to "switch_device", 9 to "conversation_mode", 10 to "track_forward", 11 to "track_back",
            13 to "wind_mode", 14 to "disabled", 16 to "spotify", 17 to "modes_carousel", 18 to "volume_presets",
            19 to "spatial_audio", 27 to "alexa",
        )

        /** What PairFree lets the user pick: the actions that need no assistant, app or account set up first. */
        private val SELECTABLE_ACTIONS = setOf(1, 2, 3, 4, 5, 6, 8, 9, 10, 11, 13, 14, 17, 18, 19)

        /** Bose's RangeControlIdentifier, by id. */
        private val EQ_KEYS = mapOf(0 to "eq_bass", 3 to "eq_low_mid", 1 to "eq_mid", 4 to "eq_high_mid", 2 to "eq_treble")
    }
}
