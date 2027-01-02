@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.omegadestroyer.pairfree.windows

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.brands.TozoSighting
import io.github.omegadestroyer.pairfree.brands.GattChannel
import io.github.omegadestroyer.pairfree.brands.GattSpec
import io.github.omegadestroyer.pairfree.brands.LeTarget
import io.github.omegadestroyer.pairfree.brands.LocalTime
import io.github.omegadestroyer.pairfree.brands.PlatformInfo
import io.github.omegadestroyer.pairfree.brands.PropertyGattChannel
import io.github.omegadestroyer.pairfree.brands.QcyFound
import io.github.omegadestroyer.pairfree.brands.Transport
import io.github.omegadestroyer.pairfree.protocol.jbl.JblModel
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import kotlinx.io.IOException
import platform.windows.GetLocalTime
import platform.windows.SYSTEMTIME

/**
 * Windows' Bluetooth as the brands open their channels through it: the classic serial channel (Winsock) and Bluetooth LE (the Windows
 * Runtime's GATT and advertisement APIs). The AirPods' channel is not here (docs/DESKTOP.md): Windows gives programs no L2CAP.
 */
class WindowsTransport : Transport {
    override val isOn: Boolean get() = true

    override fun notPermitted(failure: Throwable): Boolean = false

    override fun hiddenBySystem(failure: Throwable): Boolean = false

    override fun deviceFacts(address: String): List<Pair<String, String>> =
        if (address.startsWith("usb:")) listOf("Transport" to "USB HID") else emptyList()

    override val hasLe: Boolean get() = true

    override val mayScan: Boolean get() = true

    override val opensAppleChannel: Boolean get() = false

    override fun isLeOnly(address: String): Boolean = false

    override fun hostName(): String? = computerName()

    override fun localTime(): LocalTime = memScoped {
        val t = alloc<SYSTEMTIME>()
        GetLocalTime(t.ptr)
        LocalTime(t.wYear.toInt(), t.wMonth.toInt(), t.wDay.toInt(), t.wDayOfWeek.toInt(), t.wHour.toInt(), t.wMinute.toInt(), t.wSecond.toInt())
    }

    override fun at(address: String): LeTarget = WinLeTarget(address)

    override fun serial(address: String, uuid: String, log: (String) -> Unit): ControlLink = WinsockLink(address, uuid, log)

    /** Connected USB headsets are available even if the Windows Bluetooth radio is off. */
    fun devices(): List<Paired> = BoseUsbHid.interfaces().map { path ->
        Paired(BoseUsbHid.key(path), "Bose QC Ultra 2 HP (USB)", Brand.BOSE, model = "4082", wired = true)
    } + MoondropUsbHid.devices() + Btd700Usb.devices() + JabraLinkUsb.devices() + PairedDevices.earbuds()

    override fun usb(address: String): ControlLink {
        if (address.startsWith("usb:35d8:")) {
            val moondrop = MoondropUsbHid.interfaces().firstOrNull { MoondropUsbHid.key(it) == address }
                ?: throw IOException("the Moondrop USB product is no longer connected")
            return MoondropUsbLink(moondrop)
        }
        if (address.startsWith(Btd700Usb.KEY_PREFIX)) {
            return MoondropUsbLink(Btd700Usb.path(address) ?: throw IOException("the BTD 700 is no longer connected"), "Sennheiser")
        }
        if (address.startsWith(JabraLinkUsb.KEY_PREFIX)) {
            return MoondropUsbLink(JabraLinkUsb.path(address) ?: throw IOException("the Jabra Link 390 is no longer connected"), "Jabra")
        }
        val path = BoseUsbHid.interfaces().firstOrNull { BoseUsbHid.key(it) == address }
            ?: throw IOException("the Bose USB headset is no longer connected")
        return BoseUsbLink(path)
    }

    override fun gatt(target: LeTarget, spec: GattSpec, log: (String) -> Unit): GattChannel = WinRtGattChannel(target.address, spec, log)

    override fun envelopeGatt(target: LeTarget, service: String, log: (String) -> Unit): ControlLink = WinRtEnvelopeLink(target.address, service, log)

    override fun propertyGatt(target: LeTarget, aliases: Map<Int, String>, log: (String) -> Unit): PropertyGattChannel =
        WinRtEnvelopeLink(target.address, null, log, aliases)

    override fun appleChannel(address: String, log: (String) -> Unit): ControlLink = throw IOException("AirPods are not supported on Windows")

    override suspend fun findJbl(model: JblModel, address: String, log: (String) -> Unit): LeTarget? = LeScan.findJbl(model, address, hostName(), log)

    override suspend fun findQcy(company: Int, address: String, log: (String) -> Unit): QcyFound? = LeScan.findQcy(company, address, log)

    override suspend fun findSennheiser(names: List<String>, address: String, log: (String) -> Unit): LeTarget? = LeScan.findSennheiser(names, address, log)

    override suspend fun findNamedLe(names: List<String>, address: String, log: (String) -> Unit): LeTarget? = LeScan.findNamedLe(names, address, log)

    override suspend fun findTozoAdvert(address: String, log: (String) -> Unit): TozoSighting? = LeScan.findTozoAdvert(address, log)

    override suspend fun findTozoCase(id: String, log: (String) -> Unit): LeTarget? = LeScan.findTozoCase(id, log)

    override suspend fun findBoatCase(address: String, log: (String) -> Unit): LeTarget? = LeScan.findBoatCase(address, log)

    companion object {
        /** What the connection and the reports say about this computer. */
        val platform = PlatformInfo(
            os = "Windows",
            osAndDevice = "Windows",
            madeBySamsung = false,
            androidSdk = 0,
            hostLabel = "Computer",
            host = "Windows",
        )
    }
}

/** This computer's name, which JBL's earbuds advertise a checksum of while connected to it. */
private fun computerName(): String? = memScoped {
    val buffer = allocArray<platform.windows.WCHARVar>(256)
    val size = alloc<kotlinx.cinterop.UIntVar>()
    size.value = 256u
    if (platform.windows.GetComputerNameW(buffer, size.ptr) != 0) buffer.toKString() else null
}
