@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.brands.GattSpec
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.io.IOException
import platform.posix.STDERR_FILENO
import platform.posix.write

/**
 * A developer's command line check of PairFree's Linux Bluetooth, so SDP, RFCOMM and GATT can be retried without the
 * app or a window:
 *
 *     pairfree-linux-diag                     what BlueZ knows: the adapter and the paired earbuds PairFree supports
 *     pairfree-linux-diag channel ADDRESS UUID the RFCOMM channel BlueZ's SDP gives that service on that device
 *     pairfree-linux-diag connect ADDRESS UUID resolve it, open the channel, then close it
 *     pairfree-linux-diag gatt ADDRESS [SECONDS] open Harman's command service, print what the earbuds notify
 *
 * It exits non-zero with the reason on stderr when a step fails, so a shell script or a test can drive it.
 */
fun main(args: Array<String>) {
    val why = try {
        when (val command = args.firstOrNull()) {
            null -> describe()
            "channel" -> {
                val channel = channelOf(args)
                println(channel)
                null
            }
            "connect" -> connectTo(args)
            "gatt" -> gattTo(args)
            else -> "unknown command: $command"
        }
    } catch (failure: Exception) {
        failure.message ?: failure.toString()
    }
    if (why != null) {
        val bytes = (why + "\n").encodeToByteArray()
        bytes.usePinned { platform.posix.write(STDERR_FILENO, it.addressOf(0), bytes.size.convert()) }
        kotlin.system.exitProcess(1)
    }
}

private fun describe(): String? {
    val transport = LinuxTransport()
    println("adapter powered: ${transport.isOn}")
    val devices = transport.devices()
    if (devices.isEmpty()) println("no paired earbuds PairFree supports")
    for (device in devices) {
        println("${device.address}  ${device.name}  brand=${device.brand}  service=${device.service ?: "SPP"}")
    }
    return null
}

private fun channelOf(args: Array<String>): Int {
    val (address, service) = target(args)
    val channel = rfcommChannel(address, service)
    if (channel !in 1..30) throw IllegalStateException("SDP returned channel $channel for $service on $address")
    return channel
}

private fun connectTo(args: Array<String>): String? {
    val (address, service) = target(args)
    val link = LinuxRfcommLink(address, service, ::println)
    return try {
        runBlocking { link.connect() }
        println("opened RFCOMM channel to $address ($service)")
        null
    } finally {
        link.close()
    }
}

private fun target(args: Array<String>): Pair<String, String> {
    val address = args.getOrNull(1) ?: throw IllegalStateException("no device address")
    val service = args.getOrNull(2) ?: throw IllegalStateException("no service UUID")
    return normalizeBluetoothAddress(address) to service
}

/** Opens Harman's command service the way the app does, then prints every notification for a few seconds. */
private fun gattTo(args: Array<String>): String? {
    val address = normalizeBluetoothAddress(args.getOrNull(1) ?: throw IllegalStateException("no device address"))
    val seconds = (args.getOrNull(2)?.toLongOrNull() ?: 5L).coerceIn(1L, 60L)
    val link = LinuxGatt(address, GattSpec(), ::println)
    return try {
        runBlocking {
            link.connect()
            println("opened GATT channel to $address (mtu ${link.mtu})")
            val reader = launch {
                try {
                    link.reads().collect { frame -> println("recv ${frame.toHex()}") }
                } catch (stopped: IOException) {
                    println("notifications ended: ${stopped.message}")
                }
            }
            delay(seconds * 1000)
            link.close()        // closing the descriptors is what unblocks the reader
            reader.join()
            println(link.traffic)
            null
        }
    } finally {
        link.close()
    }
}

private fun ByteArray.toHex(): String = joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
