package io.github.omegadestroyer.pairfree.bluetooth

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import androidx.annotation.RequiresPermission
import io.github.omegadestroyer.pairfree.protocol.qcy.QcyAdvert
import io.github.omegadestroyer.pairfree.protocol.qcy.QcyWire
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Finds the Bluetooth LE side of paired QCY earbuds (docs/qcy/PROTOCOL.md section 2): QCY's app scans for
 * adverts under QCY's company id, reads each one's classic addresses, and connects over LE to the device
 * whose advert carries the paired address. The advert also names the model (its vendor id). The scan lasts
 * at most [SCAN_MS] and nothing is kept. It needs BLUETOOTH_SCAN, which PairFree asks for only when the user
 * opens QCY earbuds, and declares it is never used for location.
 */
class QcyFinder(private val adapter: BluetoothAdapter, private val log: ((String) -> Unit)? = null, private val company: Int = QcyWire.COMPANY) {
    /** The earbuds' LE side and their advert. */
    data class Found(val device: BluetoothDevice, val advert: QcyAdvert)

    @RequiresPermission(allOf = [Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT])
    suspend fun find(address: String): Found? {
        val scanner = adapter.bluetoothLeScanner ?: return null
        val result = CompletableDeferred<Found?>()
        // An advert without batteries is kept only in case no other comes (QcyAdvert.hasBattery); the senders are counted for the report.
        var withoutBattery: Found? = null
        val senders = HashSet<String>()
        // What the scan saw besides the matching adverts, for the report: a "found nothing" cannot otherwise tell no adverts at all from adverts of another address (issue #131).
        val seenSenders = HashSet<String>()
        val sizes = sortedSetOf<Int>()
        val vendors = sortedSetOf<Int>()
        var adverts = 0
        var unreadable = 0
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, scan: ScanResult) {
                val data = scan.scanRecord?.getManufacturerSpecificData(company) ?: return
                val advert = QcyAdvert.parse(data)
                synchronized(senders) {
                    adverts++
                    seenSenders.add(scan.device.address)
                    sizes.add(data.size)
                    if (advert == null) unreadable++ else vendors.add(advert.vendorId)
                }
                if (advert == null || !advert.matches(address)) return
                synchronized(senders) {
                    if (senders.add(scan.device.address) && !advert.hasBattery) log?.invoke("advert without batteries (earbuds in their case?), looking for another")
                    if (advert.hasBattery) result.complete(Found(scan.device, advert)) else if (withoutBattery == null) withoutBattery = Found(scan.device, advert)
                }
            }

            override fun onScanFailed(errorCode: Int) {
                log?.invoke("scan failed: $errorCode")
                result.complete(null)
            }
        }
        val filters = listOf(ScanFilter.Builder().setManufacturerData(company, ByteArray(0), ByteArray(0)).build())
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        log?.invoke("scanning for QCY earbuds")
        scanner.startScan(filters, settings, callback)
        return try {
            withTimeoutOrNull(SCAN_MS) { result.await() } ?: synchronized(senders) { withoutBattery }
        } finally {
            try {
                scanner.stopScan(callback)
            } catch (_: IllegalStateException) {
                // Bluetooth went off meanwhile.
            }
        }.also {
            val from = synchronized(senders) { senders.size }
            log?.invoke(
                if (it == null) synchronized(senders) {
                    if (adverts == 0) "scan found nothing: no advert under QCY's company id at all"
                    else "scan found nothing for this pair: $adverts adverts under QCY's company id from ${seenSenders.size} sender${if (seenSenders.size == 1) "" else "s"}, sizes $sizes, vendor ids $vendors, $unreadable unreadable, none with the paired address"
                }
                else "scan found vendor id ${it.advert.vendorId}, ${if (it.advert.hasBattery) "with" else "without"} batteries ($from sender${if (from == 1) "" else "s"} of its adverts)",
            )
        }
    }

    companion object {
        /** QCY's app scans without a break and restarts its scan about every 20 s; ours ends as soon as the paired earbuds are found. */
        const val SCAN_MS = 20_000L
    }
}
