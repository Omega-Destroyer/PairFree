package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.protocol.jbl.JblModel
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.qcy.QcyAdvert
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.IOException

/**
 * A Bluetooth LE device a channel can be opened to: the earbuds' classic address where their LE side answers on it
 * ([Transport.at]), or the device a scan found.
 */
interface LeTarget {
    val address: String

    /** The system's name for the address type ("public", "random", "anonymous", "unknown"), or null where it does not say. */
    val addressTypeName: String? get() = null
}

/** A command service over GATT: its UUID, the characteristic the device notifies on, the one PairFree writes to, and the MTU asked for. */
class GattUuids(val service: String, val notify: String, val write: String, val mtu: Int) {
    companion object {
        /**
         * The channel is the first service the device lists, its first characteristic notifying and its second written to: what
         * Baseus' app does for the models on its discovery list (`BleToolManager.b0`). Android only; elsewhere nothing matches it.
         */
        const val FIRST_SERVICE = "00000000-0000-0000-0000-000000000000"
        /** Harman's command service ("excelpoint.com" in ASCII) and its characteristics, from JBL's app (Constants), with the MTU it asks for. */
        val HARMAN = GattUuids(
            "65786365-6c70-6f69-6e74-2e636f6d0000",
            "65786365-6c70-6f69-6e74-2e636f6d0001",
            "65786365-6c70-6f69-6e74-2e636f6d0002",
            512,
        )

        /** Airoha's service on JBL's Airoha models (data/jbl/commands.json), with the MTU Airoha's SDK asks for (GattLinkParam). */
        val AIROHA = GattUuids(JblRace.GATT_SERVICE, JblRace.GATT_NOTIFY, JblRace.GATT_WRITE, 517)

        /** The Jieli RCSP service the Xiaomi Earbuds app uses over Bluetooth LE (`BluetoothConstant`: service AF00, write AF05, notify AF06), with the protocol's own MTU (RCSP.DEFAULT_PROTOCOL_MTU). */
        val XIAOMI = GattUuids(
            "0000af00-0000-1000-8000-00805f9b34fb",
            "0000af06-0000-1000-8000-00805f9b34fb",
            "0000af05-0000-1000-8000-00805f9b34fb",
            512,
        )

        /**
         * Philips Headphones' own GATT service for the catalogue's Bluetooth LE-only models (`com.tpvison.headphone.tool.Define`): one
         * characteristic for both the write and the notify side, and the MTU `BleService.requestMtu` asks for (256). The same "Philips API
         * Command" frame as the classic SPP models carries over the wire unchanged (data/philips/commands.json, philips-ble-only-models).
         */
        val PHILIPS = GattUuids(
            "80727376-7380-8372-6965-688072797869",
            "80727376-7380-8365-8665-667669658073",
            "80727376-7380-8365-8665-667669658073",
            256,
        )
    }
}

/** Sennheiser's Bluetooth LE bonding: the characteristic its pairing steps are written to, and the encrypted one whose read provokes the bond. */
class GattPairing(val characteristic: String, val encrypted: String)

/** An optional metadata query on a characteristic that supports both writing and notifications. */
class GattStartupQuery(val service: String, val characteristic: String, val request: ByteArray)

/**
 * How a GATT command channel opens. [rawNotify]: JBL's protocol 4 security modes 1 and 3 also subscribe the raw
 * characteristic (docs/jbl/PROTOCOL.md section 7). [rawPreamble]: mode 3 writes this frame (the host name's checksum) to
 * the raw characteristic before the main subscription. [pairing]: Sennheiser's bonding steps, for a device that is not
 * bonded yet (docs/sennheiser/PROTOCOL.md section 6); null for every other brand.
 */
class GattSpec(
    val uuids: GattUuids = GattUuids.HARMAN,
    val rawNotify: Boolean = false,
    val rawPreamble: ByteArray? = null,
    val pairing: GattPairing? = null,
    val startupQuery: GattStartupQuery? = null,
    /**
     * Connect as Skullcandy's Qualcomm app does (issue #140): wait 2 s (0.8 s when the earbuds are not bonded) after the MTU answer before
     * discovering services, 1 s before writing the notification descriptor, retry a status 133 disconnect up to three times and refresh
     * Android's cache once when discovery finds no command service. Off for every other brand.
     */
    val settle: Boolean = false,
    /**
     * Also subscribe the standard Battery Level characteristic (180F/2A19) and read it once, delivering its one byte to the channel as a notification
     * of its own (a frame is never one byte long on the Skullcandy GAIA channel that asks for it).
     */
    val batteryLevel: Boolean = false,
    /** Write without a response (Sony's HPC characteristic: the app always asks for that type). */
    val writeNoResponse: Boolean = false,
    /**
     * Write with the type the characteristic itself asks for, as an app that sets none does (Walker's muffs and Suppressor): without a response where the
     * characteristic offers that, else with one. Android picks its default the same way; Linux's BlueZ picks by itself.
     */
    val writeByProperty: Boolean = false,
    /**
     * A characteristic read once before subscribing whose first two bytes (big-endian) are how many bytes one write may hold; a frame longer than that goes out in
     * chunks, one write at a time (Sony's `WRITABLE_VALUE_LENGTH`, 17 until read).
     */
    val lengthCharacteristic: String? = null,
    /**
     * Wait this long before asking for the MTU: after the link comes up by default (Sony's app sleeps 1 s, then 50 ms),
     * or after service discovery when [discoverFirst] is set (TOZO's app waits 500 ms so a spontaneous MTU callback settles first).
     */
    val mtuDelayMs: Long = 0,
    /**
     * Discover the services as soon as the link is up, then ask for the high connection priority and the MTU (JBL's app, `BleDevice` for the BES models, Airoha's
     * `GattController.init` for the Airoha ones), instead of the MTU first.
     */
    val discoverFirst: Boolean = false,
    /**
     * Open the GATT connection on the classic radio (BR/EDR) instead of Bluetooth LE: Yandex's earbuds list their state service on the classic address and the
     * Alice AI app connects to it that way (docs/yandex/PROTOCOL.md section 2). Android only; the desktop systems open what they find on the address.
     */
    val classic: Boolean = false,
)

/** A GATT command channel, where each notification is one frame. */
interface GattChannel : ControlLink {
    /** The MTU both sides agreed on; 23 (the least) until they do. */
    val mtu: Int
}

/** Airoha RACE frames are a byte stream even when the physical link is GATT. */
internal class RaceGattChannel(private val link: GattChannel) : GattChannel by link {
    private val writer = Mutex()

    override suspend fun send(frame: ByteArray): Unit = writer.withLock {
        try {
            for (chunk in RacePacket.gattWrites(frame, mtu)) link.send(chunk)
        } catch (failure: Exception) {
            // A partial command cannot be followed by another frame on this stream.
            link.close()
            throw failure
        }
    }
}

/** A GATT property channel across services, with caller-supplied aliases for full characteristic UUIDs. */
interface PropertyGattChannel : ControlLink {
    val readable: Set<Int>
    val writable: Set<Int>
}

/** QCY earbuds as a scan found them: their LE side, and the advert that names the model. */
class QcyFound(val target: LeTarget, val advert: QcyAdvert)

/** The local date and time as the system shows them; [weekday] is 0 for Sunday. */
class LocalTime(val year: Int, val month: Int, val day: Int, val weekday: Int, val hour: Int, val minute: Int, val second: Int, val twentyFourHour: Boolean = true)

/** A TOZO advert: the product's mark, and the sender, which is where the TOZO Tech app connects (its `bleMac`; the classic address is inside the advert). */
class TozoSighting(val mark: String, val target: LeTarget)

/**
 * The Bluetooth of the system PairFree runs on, as the brands open their channels through it ([BrandSpec.open]): Android's
 * in the app, and the desktop systems' in their platform modules. A brand's file decides which channel its earbuds
 * need and in what order to try; this makes the channel. A channel is returned unopened: the caller holds it
 * ([OpenEnv.hold]) and then connects, so a disconnect can abort it. Opening fails with an IOException.
 */
interface Transport {
    /** True when the system has Bluetooth and it is switched on. */
    val isOn: Boolean

    /** True when [failure] is the system refusing something PairFree has no permission for. */
    fun notPermitted(failure: Throwable): Boolean

    /** True when [failure] is the system hiding from apps what the AirPods' channel needs (Android's hidden-API rules). */
    fun hiddenBySystem(failure: Throwable): Boolean

    /**
     * What the system knows of the device paired at [address], as lines of a connection report ("Device", "Its services"):
     * its kind, whether it is paired, the services it lists. No serial number and no full address.
     */
    fun deviceFacts(address: String): List<Pair<String, String>>

    /** True when Bluetooth LE channels can be opened at all. */
    val hasLe: Boolean

    /** True when the user has allowed scanning for LE devices. */
    val mayScan: Boolean

    /** True when the system's Bluetooth stack opens the AirPods' channel (docs/apple/PROTOCOL.md section 7). */
    val opensAppleChannel: Boolean

    /** True when the device paired at [address] is an LE-only device (JBL's Airoha models paired over LE Audio). */
    fun isLeOnly(address: String): Boolean

    /** The services the system lists for the device paired at [address] (lower case UUIDs), or null where it cannot say. */
    fun serviceUuids(address: String): List<String>? = null

    /** True when the phone has the earbuds at [address] connected on the LE Audio profile, false when not, null when that cannot be told (also on systems without the profile). */
    fun leAudioConnected(address: String): Boolean? = null

    /** This phone's or computer's own Bluetooth name, or null where it may not be read. */
    fun hostName(): String?

    /** The local date and time, for the earbuds whose case keeps a clock (JBL's smart case); null where the system does not say. */
    fun localTime(): LocalTime? = null

    /** The LE side of the device at its classic [address]. */
    fun at(address: String): LeTarget

    /** The classic serial channel (RFCOMM) to the service [uuid] of the device at [address]. */
    fun serial(address: String, uuid: String, log: (String) -> Unit): ControlLink

    /** A wired device's USB control channel, identified by its local device key. */
    fun usb(address: String): ControlLink = throw IOException("USB control is unavailable on this system")

    fun gatt(target: LeTarget, spec: GattSpec, log: (String) -> Unit): GattChannel

    /** QCY's kind of channel: a service whose characteristics are each read, written and notified on their own ([io.github.omegadestroyer.pairfree.protocol.GattEnvelope]). */
    fun envelopeGatt(target: LeTarget, service: String, log: (String) -> Unit): ControlLink

    fun propertyGatt(target: LeTarget, aliases: Map<Int, String>, log: (String) -> Unit): PropertyGattChannel =
        throw IOException("GATT property access is unavailable on this system")

    /** Like [propertyGatt], with [notify] false when the caller only reads and must not subscribe to notify characteristics. */
    fun propertyGatt(target: LeTarget, aliases: Map<Int, String>, log: (String) -> Unit, notify: Boolean): PropertyGattChannel =
        propertyGatt(target, aliases, log)

    /** The AirPods' channel (classic L2CAP), where [opensAppleChannel]. */
    fun appleChannel(address: String, log: (String) -> Unit): ControlLink

    /** Scans for the LE side of a JBL [model] paired at [address] (docs/jbl/PROTOCOL.md section 3); null when it is not found. */
    suspend fun findJbl(model: JblModel, address: String, log: (String) -> Unit): LeTarget?

    /** What the system remembers of the LE address of [brand]'s [model] paired at [address], for the connection report; null where there is no memory. */
    fun leMemory(brand: Brand, address: String, model: String?): String? = null

    /** The LE address a scan found earlier for [brand]'s [model] paired at [address], while it is still fresh; null when there is none. */
    fun rememberedLe(brand: Brand, address: String, model: String?): LeTarget? = null

    /** Keeps the LE address a scan found for [brand]'s [model] paired at [address]. */
    fun rememberLe(brand: Brand, address: String, model: String?, target: LeTarget) {}

    /** Forgets the remembered LE address for [brand]'s [model] paired at [address]. */
    fun forgetLe(brand: Brand, address: String, model: String?) {}

    /** Scans for the advert of QCY earbuds paired at [address], sent under [company]'s id (docs/qcy/PROTOCOL.md section 2). */
    suspend fun findQcy(company: Int, address: String, log: (String) -> Unit): QcyFound?

    /** Scans for a Sennheiser product paired at [address] that advertises one of [names] (docs/sennheiser/PROTOCOL.md section 6). */
    suspend fun findSennheiser(names: List<String>, address: String, log: (String) -> Unit): LeTarget?

    /** Finds the paired address on LE or the single nearby device with an exact name match. */
    suspend fun findNamedLe(names: List<String>, address: String, log: (String) -> Unit): LeTarget?

    /** Finds a device BlueZ already knows (paired/remembered) by an exact name or alias, without requiring an active advert. */
    suspend fun findKnownLe(names: List<String>, log: (String) -> Unit): LeTarget? = null

    /** Drops an existing LE connection to [target] before a caller starts a fresh GATT connection. */
    suspend fun disconnectLe(target: LeTarget) {}

    /**
     * Scans for the advert of TOZO earbuds paired at [address], which carries that address, and returns the product mark in it with the device that sent it
     * (docs/tozo/PROTOCOL.md section 2), or null when none was heard or the system cannot scan. Nothing is kept.
     */
    suspend fun findTozoAdvert(address: String, log: (String) -> Unit): TozoSighting? = null

    /**
     * Scans for the advert of the smart charging case of TOZO earbuds whose id byte is [id] (a batch of 09 to 0C; docs/tozo/PROTOCOL.md section 11) and returns the one
     * heard loudest, or null when none was heard or the system cannot scan. Only that advert is read and nothing is kept. The desktop systems have none yet.
     */
    suspend fun findTozoCase(id: String, log: (String) -> Unit): LeTarget? = null

    /**
     * Scans for the advert of the Nirvana Crown's charging case that names the earbuds paired at [address] (docs/boat/PROTOCOL.md section 10), or null when none was heard or the
     * system cannot scan. Only that advert is read and nothing is kept.
     */
    suspend fun findBoatCase(address: String, log: (String) -> Unit): LeTarget? = null
}
