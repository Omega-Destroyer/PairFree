@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.brands.TozoSighting
import io.github.omegadestroyer.pairfree.brands.GattChannel
import io.github.omegadestroyer.pairfree.brands.GattSpec
import io.github.omegadestroyer.pairfree.brands.LeTarget
import io.github.omegadestroyer.pairfree.brands.PropertyGattChannel
import io.github.omegadestroyer.pairfree.brands.LocalTime
import io.github.omegadestroyer.pairfree.brands.PlatformInfo
import io.github.omegadestroyer.pairfree.brands.QcyFound
import io.github.omegadestroyer.pairfree.brands.Transport
import io.github.omegadestroyer.pairfree.protocol.jbl.JblModel
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.refTo
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import kotlinx.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.posix.fclose
import platform.posix.fgets
import platform.posix.fopen
import platform.posix.gethostname
import platform.posix.localtime
import platform.posix.time
import platform.posix.time_tVar

/**
 * Linux's Bluetooth as the brands open their channels through it: the classic serial channel (an RFCOMM socket whose
 * service channel comes from BlueZ's SDP, see [LinuxSdp] and [LinuxRfcommLink]), the paired devices BlueZ already
 * knows ([LinuxBluetooth]) and, over the same BlueZ connection, Bluetooth LE's command services ([LinuxGatt]).
 */
class LinuxTransport : Transport {
    override val isOn: Boolean get() = bluezPowered()

    override fun notPermitted(failure: Throwable): Boolean = false

    override fun hiddenBySystem(failure: Throwable): Boolean = false

    override fun deviceFacts(address: String): List<Pair<String, String>> = emptyList()

    override val hasLe: Boolean get() = true

    override val mayScan: Boolean get() = true

    override val opensAppleChannel: Boolean get() = false

    override fun isLeOnly(address: String): Boolean = false

    override fun hostName(): String? = memScoped {
        val buffer = allocArray<ByteVar>(256)
        if (gethostname(buffer, 256.convert()) == 0) buffer.toKString().takeIf(String::isNotBlank) else null
    }

    override fun localTime(): LocalTime? = memScoped {
        val seconds = alloc<time_tVar>()
        seconds.value = time(null)
        val parts = localtime(seconds.ptr) ?: return null
        LocalTime(
            year = parts.pointed.tm_year + 1900,
            month = parts.pointed.tm_mon + 1,
            day = parts.pointed.tm_mday,
            weekday = parts.pointed.tm_wday,
            hour = parts.pointed.tm_hour,
            minute = parts.pointed.tm_min,
            second = parts.pointed.tm_sec,
        )
    }

    override fun at(address: String): LeTarget = LinuxLeTarget(address)

    override fun serial(address: String, uuid: String, log: (String) -> Unit): ControlLink =
        LinuxRfcommLink(address, uuid, log)

    /**
     * The paired earbuds BlueZ reports, refreshed on every call. None when BlueZ does not
     * answer (no system bus, or bluetoothd stopped or not installed), which [isOn] shows as Bluetooth off.
     */
    fun devices(): List<Paired> = (try {
        LinuxBluetooth().pairedEarbuds()
    } catch (_: IOException) {
        emptyList()
    }) + MoondropHidraw.devices()

    /**
     * Calls [onChange] whenever BlueZ changes its object list. Blocks: run it on an IO thread and read [devices] from another one,
     * because the callback runs inside GLib's main loop and must not wait on a synchronous D-Bus call.
     */
    fun watchDevices(onChange: () -> Unit) {
        LinuxBluetooth().watch(onChange)
    }

    override fun usb(address: String): ControlLink = MoondropHidraw.open(address)

    override fun gatt(target: LeTarget, spec: GattSpec, log: (String) -> Unit): GattChannel =
        LinuxGatt(target.address, spec, log)

    override fun propertyGatt(target: LeTarget, aliases: Map<Int, String>, log: (String) -> Unit): PropertyGattChannel =
        LinuxPropertyGatt(target.address, aliases, log)

    override fun propertyGatt(target: LeTarget, aliases: Map<Int, String>, log: (String) -> Unit, notify: Boolean): PropertyGattChannel =
        LinuxPropertyGatt(target.address, aliases, log, notify)

    override fun envelopeGatt(target: LeTarget, service: String, log: (String) -> Unit): ControlLink =
        throw IOException("this PairFree build cannot open Bluetooth LE services read one characteristic at a time")

    override fun appleChannel(address: String, log: (String) -> Unit): ControlLink =
        throw IOException("AirPods are not supported on Linux")

    override suspend fun findJbl(model: JblModel, address: String, log: (String) -> Unit): LeTarget? =
        LinuxLeScan.findJbl(model, address, hostName(), log)

    override suspend fun findQcy(company: Int, address: String, log: (String) -> Unit): QcyFound? {
        // Finding the advert only to fail on QCY's characteristic-by-character channel wastes ten seconds.
        log("QCY needs a Bluetooth LE service read one characteristic at a time, which this build cannot open")
        return null
    }

    override suspend fun findSennheiser(names: List<String>, address: String, log: (String) -> Unit): LeTarget? =
        LinuxLeScan.findSennheiser(names, address, log)

    override suspend fun findNamedLe(names: List<String>, address: String, log: (String) -> Unit): LeTarget? =
        LinuxLeScan.findNamedLe(names, address, log)

    override suspend fun findKnownLe(names: List<String>, log: (String) -> Unit): LeTarget? =
        LinuxLeScan.findKnownLe(names, log)

    override suspend fun disconnectLe(target: LeTarget) {
        withContext(Dispatchers.IO) { LinuxLeScan.disconnectLe(target.address) }
    }

    override suspend fun findTozoAdvert(address: String, log: (String) -> Unit): TozoSighting? = LinuxLeScan.findTozoAdvert(address, log)

    override suspend fun findTozoCase(id: String, log: (String) -> Unit): LeTarget? = LinuxLeScan.findTozoCase(id, log)

    override suspend fun findBoatCase(address: String, log: (String) -> Unit): LeTarget? = LinuxLeScan.findBoatCase(address, log)

    companion object {
        /** What the connection and the reports say about this computer. */
        val platform = PlatformInfo(
            os = "Linux",
            osAndDevice = linuxPrettyName(),
            madeBySamsung = false,
            androidSdk = 0,
            hostLabel = "Computer",
            host = "Linux",
        )
    }
}

/** The LE side of a device, as BlueZ addresses it: its classic address, which the brands use as the LE target. */
internal class LinuxLeTarget(override val address: String) : LeTarget

/** The distribution's own name from os-release ("Fedora Linux 44"), for the device report; "Linux" where it is not read. */
internal fun linuxPrettyName(): String {
    val file = fopen("/etc/os-release", "r") ?: return "Linux"
    try {
        val line = ByteArray(1024)
        while (fgets(line.refTo(0), line.size, file) != null) {
            val text = line.toKString().trim()
            if (text.startsWith("PRETTY_NAME=")) return text.removePrefix("PRETTY_NAME=").trim().trim('"')
        }
        return "Linux"
    } finally {
        fclose(file)
    }
}
