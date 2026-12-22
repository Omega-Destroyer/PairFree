package io.github.omegadestroyer.pairfree.bluetooth

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import androidx.annotation.RequiresPermission
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoAdvert
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Reads the product mark from the advert of paired TOZO earbuds (docs/tozo/PROTOCOL.md section 2): the TOZO Tech app scans, finds the advert that carries the
 * earbuds' classic address and takes the mark (the id and batch bytes) from it, which names the product in its table. The scan ends as soon as the paired earbuds'
 * advert is heard, or after [SCAN_MS]; nothing is kept. It needs BLUETOOTH_SCAN, which PairFree asks for when the user opens TOZO earbuds, and declares it is never
 * used for location.
 */
class TozoFinder(private val adapter: BluetoothAdapter, private val log: ((String) -> Unit)? = null) {
    @RequiresPermission(allOf = [Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT])
    suspend fun find(address: String): String? {
        val scanner = adapter.bluetoothLeScanner ?: return null
        val result = CompletableDeferred<String?>()
        var adverts = 0
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, scan: ScanResult) {
                val record = scan.scanRecord?.bytes ?: return
                val advert = TozoAdvert.parse(record) ?: return
                synchronized(this) { adverts++ }
                if (advert.address.equals(address, ignoreCase = true)) result.complete(advert.mark)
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

    companion object {
        const val SCAN_MS = 8_000L
    }
}
