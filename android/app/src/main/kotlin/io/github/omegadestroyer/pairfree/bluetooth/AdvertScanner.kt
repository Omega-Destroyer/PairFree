package io.github.omegadestroyer.pairfree.bluetooth

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import androidx.annotation.RequiresPermission
import io.github.omegadestroyer.pairfree.protocol.AdvertPlacement
import io.github.omegadestroyer.pairfree.protocol.AdvertPlacer
import io.github.omegadestroyer.pairfree.protocol.AdvertRule
import io.github.omegadestroyer.pairfree.protocol.AdvertScanSummary
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay

/**
 * Places paired devices whose name tells nothing by the brands' own adverts (owner, 2026-12-15, issue #393; docs/DESIGN.md, Finding the earbuds,
 * "Renamed earbuds"): one short scan, filtered to the company ids the brands' [AdvertRule]s read, and the matching is [AdvertPlacer]'s. It runs
 * only when the user asks for it, needs BLUETOOTH_SCAN (declared never used for location), keeps nothing from the adverts and ends after [SCAN_MS].
 */
class AdvertScanner(private val adapter: BluetoothAdapter, private val log: ((String) -> Unit)? = null) {
    /** What the scan placed, and what it saw (a summary without addresses, for the report). */
    data class Outcome(val placed: Map<String, AdvertPlacement>, val summary: AdvertScanSummary)

    @RequiresPermission(allOf = [Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT])
    suspend fun scan(rules: List<AdvertRule>, unplaced: List<String>): Outcome? {
        val scanner = adapter.bluetoothLeScanner ?: return null
        val placer = AdvertPlacer(rules, unplaced)
        val failed = AtomicBoolean(false)
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val record = result.scanRecord ?: return
                if (rules.any { it.raw }) synchronized(placer) { placer.addRaw(record.bytes ?: ByteArray(0), result.device.address) }
                for (company in rules.filter { !it.raw }.map { it.company }.distinct()) {
                    val data = record.getManufacturerSpecificData(company) ?: continue
                    synchronized(placer) { placer.add(company, data, result.device.address) }
                }
            }

            override fun onScanFailed(errorCode: Int) {
                log?.invoke("renamed-earbuds scan failed: $errorCode")
                failed.set(true)
            }
        }
        // A rule that reads whole records (EarFun's) needs every advert, so the scan is not narrowed then.
        val filters = if (rules.any { it.raw }) emptyList() else rules.map { it.company }.distinct().map { ScanFilter.Builder().setManufacturerData(it, ByteArray(0), ByteArray(0)).build() }
        // A one-off renamed-earbuds scan does not need the radio at low latency; balance battery against a few extra seconds.
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_BALANCED).build()
        log?.invoke("scanning for renamed earbuds")
        try {
            scanner.startScan(filters, settings, callback)
        } catch (e: IllegalStateException) {
            // Bluetooth went off between the isEnabled check and here.
            log?.invoke("renamed-earbuds scan could not start: ${e.message}")
            return null
        } catch (e: SecurityException) {
            // The scan permission was revoked between the caller's check and here.
            log?.invoke("renamed-earbuds scan could not start: ${e.message}")
            return null
        }
        try {
            // Every unplaced address answered, or the scan itself failed: no need to wait longer.
            var waited = 0L
            while (waited < SCAN_MS && !failed.get()) {
                delay(STEP_MS)
                waited += STEP_MS
                if (synchronized(placer) { placer.result().keys.containsAll(unplaced.map { it.uppercase() }) }) break
            }
        } finally {
            try {
                scanner.stopScan(callback)
            } catch (_: IllegalStateException) {
                // Bluetooth went off meanwhile.
            }
        }
        if (failed.get()) return null
        return synchronized(placer) { Outcome(placer.result(), placer.summary()) }.also { log?.invoke(it.summary.text()) }
    }

    companion object {
        /** About ten seconds is enough for earbuds that advertise every few hundred milliseconds. */
        const val SCAN_MS = 10_000L
        private const val STEP_MS = 500L
    }
}
