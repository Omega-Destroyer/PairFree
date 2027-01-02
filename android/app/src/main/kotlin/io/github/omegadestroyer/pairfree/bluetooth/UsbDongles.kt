package io.github.omegadestroyer.pairfree.bluetooth

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import androidx.core.content.ContextCompat
import io.github.omegadestroyer.pairfree.protocol.sennheiser.Btd700Session
import io.github.omegadestroyer.pairfree.protocol.sennheiser.Btd700Wire
import java.io.IOException

/** The USB dongles plugged into the phone that PairFree can control: Sennheiser's BTD 700 (docs/sennheiser/PROTOCOL.md section 8). */
class UsbDongles(private val context: Context) {
    private val manager: UsbManager? = context.getSystemService(UsbManager::class.java)

    /** By the address PairFree gives each: the same after unplugging, and never the serial number or Android's device path. */
    private fun attached(): Map<String, UsbDevice> = manager?.deviceList?.values.orEmpty()
        .filter { it.vendorId == Btd700Wire.VENDOR && it.productId == Btd700Wire.PRODUCT }
        .sortedBy { it.deviceName }
        .withIndex().associate { (n, device) -> "$BTD700:$n" to device }

    fun devices(): List<Paired> =
        attached().keys.map { Paired(it, "Sennheiser ${Btd700Session.NAME}", Brand.SENNHEISER, model = Btd700Session.NAME, wired = true) }

    /** Android asks the user once for each time a dongle is plugged in. */
    fun mayOpen(address: String): Boolean = attached()[address]?.let { manager?.hasPermission(it) } == true

    /** Shows Android's question and tells [answered] what the user chose; false at once when the dongle is gone. */
    fun ask(address: String, answered: (Boolean) -> Unit) {
        val device = attached()[address]
        if (manager == null || device == null) return answered(false)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                context.unregisterReceiver(this)
                answered(mayOpen(address))
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(ACTION_ANSWERED), ContextCompat.RECEIVER_NOT_EXPORTED)
        // Mutable, because Android puts its answer into the intent; it names this app, so no other can be sent it.
        val intent = Intent(ACTION_ANSWERED).setPackage(context.packageName)
        manager.requestPermission(device, PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }

    fun link(address: String, log: ((String) -> Unit)? = null): ControlLink {
        val device = attached()[address] ?: throw IOException("the BTD 700 is no longer connected")
        return UsbHidLink(manager ?: throw IOException("no USB on this phone"), device, Btd700Wire.USAGE_PAGE, Btd700Wire.REPORT_ID, log)
    }

    /** Calls [changed] when something is plugged in or out, until the returned function is called. */
    fun watch(changed: () -> Unit): () -> Unit {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) = changed()
        }
        val filter = IntentFilter(UsbManager.ACTION_USB_DEVICE_ATTACHED).apply { addAction(UsbManager.ACTION_USB_DEVICE_DETACHED) }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        return { context.unregisterReceiver(receiver) }
    }

    private companion object {
        const val BTD700 = "usb:3542:3001"
        const val ACTION_ANSWERED = "io.github.omegadestroyer.pairfree.USB_ANSWERED"
    }
}
