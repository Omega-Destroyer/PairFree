package io.github.omegadestroyer.pairfree.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import io.github.omegadestroyer.pairfree.protocol.boat.BoatCaseAdvert
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Scans for the charging case that names the earbuds at an address (docs/boat/PROTOCOL.md section 10). */
@SuppressLint("MissingPermission")
class BoatCaseFinder(private val adapter: BluetoothAdapter, private val log: ((String) -> Unit)? = null) {
    suspend fun find(address: String): BluetoothDevice? {
        val scanner = adapter.bluetoothLeScanner ?: return null
        val found = CompletableDeferred<BluetoothDevice?>()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, scan: ScanResult) {
                val data = scan.scanRecord?.getManufacturerSpecificData(BoatCaseAdvert.COMPANY) ?: return
                if (BoatCaseAdvert.earbuds(BoatCaseAdvert.COMPANY, data).equals(address, ignoreCase = true)) found.complete(scan.device)
            }

            override fun onScanFailed(errorCode: Int) {
                log?.invoke("scan failed: $errorCode")
                found.complete(null)
            }
        }
        scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
        return try {
            withTimeoutOrNull(SCAN_MS) { found.await() }.also { if (it == null) log?.invoke("scan heard no charging case of these earbuds") }
        } finally {
            try {
                scanner.stopScan(callback)
            } catch (_: IllegalStateException) {
                // Bluetooth went off meanwhile.
            }
        }
    }

    private companion object {
        const val SCAN_MS = 10_000L
    }
}
