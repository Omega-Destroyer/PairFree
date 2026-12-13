package io.github.omegadestroyer.pairfree.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import io.github.omegadestroyer.pairfree.brands.GattChannel
import io.github.omegadestroyer.pairfree.brands.GattSpec
import io.github.omegadestroyer.pairfree.brands.LeTarget
import io.github.omegadestroyer.pairfree.brands.LocalTime
import io.github.omegadestroyer.pairfree.brands.QcyFound
import io.github.omegadestroyer.pairfree.brands.Transport
import io.github.omegadestroyer.pairfree.eq.PrefsTextStore
import io.github.omegadestroyer.pairfree.protocol.jbl.JblModel
import java.io.IOException
import java.util.UUID

/**
 * Android's Bluetooth as the brands open their channels through it: each call makes the link class that did the same
 * before the brands' files stopped naming Android's types ([SppLink], [GattLink], [EnvelopeGattLink], [AppleLink]) or
 * runs the same finder. [context] opens LE connections; without one there is no LE.
 */
@SuppressLint("MissingPermission") // only used while connecting, which needs the permission; the scan's is asked through mayScan
class AndroidTransport(private val context: Context?, private val adapter: BluetoothAdapter?) : Transport {
    private class Target(val device: BluetoothDevice, override val addressTypeName: String? = null) : LeTarget {
        override val address: String get() = device.address
    }

    private fun target(device: BluetoothDevice) = Target(device, addressTypeOf(device).name.lowercase())

    private val jblLeCache: JblLeCache? by lazy {
        context?.let { JblLeCache(PrefsTextStore(it.getSharedPreferences("pairfree", Context.MODE_PRIVATE))) }
    }

    @Suppress("InlinedApi")
    private fun addressTypeOf(device: BluetoothDevice): JblLeCache.AddressType = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            when (device.addressType) {
                BluetoothDevice.ADDRESS_TYPE_PUBLIC -> JblLeCache.AddressType.PUBLIC
                BluetoothDevice.ADDRESS_TYPE_RANDOM -> JblLeCache.AddressType.RANDOM
                BluetoothDevice.ADDRESS_TYPE_ANONYMOUS -> JblLeCache.AddressType.ANONYMOUS
                else -> JblLeCache.AddressType.UNKNOWN
            }
        } else {
            JblLeCache.AddressType.UNKNOWN
        }
    } catch (_: SecurityException) {
        JblLeCache.AddressType.UNKNOWN
    }

    private fun remote(address: String): BluetoothDevice = adapter?.getRemoteDevice(address) ?: throw IOException("no Bluetooth adapter")

    private fun deviceOf(target: LeTarget): BluetoothDevice = (target as? Target)?.device ?: remote(target.address)

    private fun contextForLe(): Context = context ?: throw IOException("no context for Bluetooth LE")

    override val isOn: Boolean get() = adapter?.isEnabled == true

    override fun notPermitted(failure: Throwable): Boolean = failure is SecurityException

    override fun hiddenBySystem(failure: Throwable): Boolean = failure is ConstructorsHidden

    override fun deviceFacts(address: String): List<Pair<String, String>> {
        val remote = adapter?.getRemoteDevice(address)
        fun known(read: () -> String): String = try { read() } catch (e: SecurityException) { "not allowed to read" }
        val type = remote?.let { r ->
            known {
                when (r.type) {
                    BluetoothDevice.DEVICE_TYPE_CLASSIC -> "classic"
                    BluetoothDevice.DEVICE_TYPE_LE -> "LE only"
                    BluetoothDevice.DEVICE_TYPE_DUAL -> "classic and LE"
                    else -> "unknown"
                }
            }
        } ?: "unknown"
        val bond = remote?.let { r ->
            known {
                when (r.bondState) {
                    BluetoothDevice.BOND_BONDED -> "paired"
                    BluetoothDevice.BOND_BONDING -> "pairing"
                    else -> "not paired"
                }
            }
        } ?: "unknown"
        val services = remote?.let { r -> known { r.uuids?.joinToString(", ") { it.toString() } ?: "none cached" } } ?: "unknown"
        return listOf("Device" to "$type, $bond", "Its services" to services)
    }

    override val hasLe: Boolean get() = context != null

    override val mayScan: Boolean
        get() = context != null && ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED

    override val opensAppleChannel: Boolean get() = AppleSupport.opensChannel()

    override fun isLeOnly(address: String): Boolean = remote(address).type == BluetoothDevice.DEVICE_TYPE_LE

    private val links: AudioLinks? by lazy { context?.let { AudioLinks(it, adapter) } }

    override fun leAudioConnected(address: String): Boolean? = links?.leAudioConnected(address)

    override fun hostName(): String? = try {
        adapter?.name
    } catch (_: SecurityException) {
        null
    }

    override fun localTime(): LocalTime {
        val c = java.util.Calendar.getInstance()
        return LocalTime(
            c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH),
            c.get(java.util.Calendar.DAY_OF_WEEK) - 1, c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE), c.get(java.util.Calendar.SECOND),
            context == null || android.text.format.DateFormat.is24HourFormat(context),
        )
    }

    override fun at(address: String): LeTarget = remote(address).let(::target)

    override fun serial(address: String, uuid: String, log: (String) -> Unit): ControlLink = SppLink(remote(address), log, uuid)

    override fun gatt(target: LeTarget, spec: GattSpec, log: (String) -> Unit): GattChannel = GattLink(
        contextForLe(),
        deviceOf(target),
        log,
        rawNotify = spec.rawNotify,
        rawPreamble = spec.rawPreamble,
        uuids = GattLink.Uuids(UUID.fromString(spec.uuids.service), UUID.fromString(spec.uuids.notify), UUID.fromString(spec.uuids.write), spec.uuids.mtu),
        pairing = spec.pairing?.let { GattLink.Pairing(UUID.fromString(it.characteristic), UUID.fromString(it.encrypted)) },
        startupQuery = spec.startupQuery,
        settle = spec.settle,
        batteryLevel = spec.batteryLevel,
        writeNoResponse = spec.writeNoResponse,
        lengthCharacteristic = spec.lengthCharacteristic?.let { UUID.fromString(it) },
        mtuDelayMs = spec.mtuDelayMs,
    )

    override fun envelopeGatt(target: LeTarget, service: String, log: (String) -> Unit): ControlLink =
        EnvelopeGattLink(contextForLe(), deviceOf(target), UUID.fromString(service), log)

    override fun appleChannel(address: String, log: (String) -> Unit): ControlLink =
        AppleLink(adapter ?: throw IOException("no Bluetooth adapter"), remote(address), log)

    override suspend fun findJbl(model: JblModel, address: String, log: (String) -> Unit): LeTarget? =
        adapter?.let { JblFinder(it, log).find(model, address) }?.let(::target)

    override fun jblMemory(model: JblModel, address: String): String? {
        val cache = jblLeCache ?: return null
        val bond = try {
            adapter?.getRemoteDevice(address)?.bondState
        } catch (_: IllegalArgumentException) {
            null
        }
        val bondText = when (bond) {
            BluetoothDevice.BOND_BONDED -> "bonded"
            BluetoothDevice.BOND_BONDING -> "bonding"
            null -> "no device"
            else -> "not bonded"
        }
        return "${cache.describe(model, address)}; $bondText"
    }

    override fun rememberedJbl(model: JblModel, address: String): LeTarget? {
        val a = adapter ?: return null
        val paired = try {
            a.getRemoteDevice(address)
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (paired.bondState != BluetoothDevice.BOND_BONDED) {
            jblLeCache?.remove(address)
            return null
        }
        val entry = jblLeCache?.get(model, address) ?: return null
        return try {
            Target(a.getRemoteDevice(entry.address), entry.type.name.lowercase())
        } catch (_: IllegalArgumentException) {
            jblLeCache?.remove(address)
            null
        }
    }

    override fun rememberJbl(model: JblModel, address: String, target: LeTarget) {
        val t = target as? Target ?: return
        jblLeCache?.put(model, address, t.address, addressTypeOf(t.device))
    }

    override fun forgetJbl(model: JblModel, address: String) {
        jblLeCache?.remove(address)
    }

    override suspend fun findQcy(company: Int, address: String, log: (String) -> Unit): QcyFound? =
        adapter?.let { QcyFinder(it, log, company).find(address) }?.let { QcyFound(target(it.device), it.advert) }

    override suspend fun findSennheiser(names: List<String>, address: String, log: (String) -> Unit): LeTarget? =
        adapter?.let { SennheiserFinder(it, log).find(names, address) }?.let(::target)

    override suspend fun findNamedLe(names: List<String>, address: String, log: (String) -> Unit): LeTarget? =
        adapter?.let { SkullcandyFinder(it, log).find(names, address) }?.let(::target)
}
