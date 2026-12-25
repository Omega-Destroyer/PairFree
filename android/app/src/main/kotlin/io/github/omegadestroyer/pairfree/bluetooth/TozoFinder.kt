package io.github.omegadestroyer.pairfree.bluetooth

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import androidx.annotation.RequiresPermission
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoAdvert
import android.bluetooth.BluetoothDevice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Reads the product mark from the advert of paired TOZO earbuds (docs/tozo/PROTOCOL.md section 2): the TOZO Tech app scans, finds the advert that carries the
 * earbuds' classic address and takes the mark (the id and batch bytes) from it, which names the product in its table. The scan ends as soon as the paired earbuds'
 * advert is heard, or after [SCAN_MS]; nothing is kept. It needs BLUETOOTH_SCAN, which PairFree asks for when the user opens TOZO earbuds, and declares it is never
 * used for location.
 */
class TozoFinder(private val adapter: BluetoothAdapter, private val log: ((String) -> Unit)? = null) {
    @RequiresPermission(allOf = [Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT])
    suspend fun find(address: String): Pair<String, BluetoothDevice>? {
        val scanner = adapter.bluetoothLeScanner ?: return null
        val result = CompletableDeferred<Pair<String, BluetoothDevice>?>()
        var adverts = 0
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, scan: ScanResult) {
                val record = scan.scanRecord?.bytes ?: return
                val advert = TozoAdvert.parse(record) ?: return
                synchronized(this) { adverts++ }
                if (advert.address.equals(address, ignoreCase = true)) result.complete(advert.mark to scan.device)
            }

            override fun onScanFailed(errorCode: Int) {
                log?.invoke("scan failed: $errorCode")
                result.complete(null)
            }
        }
        scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
        return try {
            withTimeoutOrNull(SCAN_MS) { result.await() }
        } finally {
            try {
                scanner.stopScan(callback)
            } catch (_: IllegalStateException) {
                // Bluetooth went off meanwhile.
            }
        }.also {
            log?.invoke(if (it == null) "scan heard ${synchronized(callback) { adverts }} TOZO adverts, none of this pair" else "scan read the product mark of this pair's advert")
        }
    }

    /**
     * The smart charging case whose advert carries the id byte [id] and a batch of 09 to 0C (the app's `DeviceType.CHARGING_CASE`): the scan ends [CASE_SETTLE_MS] after the
     * first such advert, or after [SCAN_MS], and the case heard loudest wins (the one nearest the phone).
     */
    @RequiresPermission(allOf = [Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT])
    suspend fun findCase(id: String): BluetoothDevice? {
        val scanner = adapter.bluetoothLeScanner ?: return null
        val first = CompletableDeferred<Unit>()
        val heard = mutableMapOf<String, Pair<BluetoothDevice, Int>>()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, scan: ScanResult) {
                val record = scan.scanRecord?.bytes ?: return
                val advert = TozoAdvert.parse(record) ?: return
                if (!advert.id.equals(id, ignoreCase = true) || advert.batch.toIntOrNull(16) !in 9..12) return
                synchronized(heard) { heard[scan.device.address] = scan.device to scan.rssi }
                first.complete(Unit)
            }

            override fun onScanFailed(errorCode: Int) {
                log?.invoke("scan failed: $errorCode")
                first.complete(Unit)
            }
        }
        scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
        try {
            withTimeoutOrNull(SCAN_MS) { first.await() } ?: return null.also { log?.invoke("scan heard no charging case of id $id") }
            delay(CASE_SETTLE_MS)
        } finally {
            try {
                scanner.stopScan(callback)
            } catch (_: IllegalStateException) {
                // Bluetooth went off meanwhile.
            }
        }
        return synchronized(heard) { heard.values.maxByOrNull { it.second }?.first }.also { log?.invoke("scan found ${synchronized(heard) { heard.size }} charging case(s) of id $id") }
    }

    companion object {
        const val SCAN_MS = 8_000L
        const val CASE_SETTLE_MS = 1_500L
    }
}
