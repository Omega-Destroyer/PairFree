package io.github.omegadestroyer.pairfree

import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.brands.DriverHost
import io.github.omegadestroyer.pairfree.brands.GattChannel
import io.github.omegadestroyer.pairfree.brands.LeTarget
import io.github.omegadestroyer.pairfree.brands.OpenEnv
import io.github.omegadestroyer.pairfree.brands.TechnicsSpec
import io.github.omegadestroyer.pairfree.brands.Transport
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.io.IOException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TechnicsTransportTest {
    @Test fun dualModeWithActiveLeAudioStartsWithGatt() = runBlocking {
        assertEquals(listOf("paired address"), open(retry = false))
    }

    @Test fun retryUsesTheScannedDeviceEvenAtTheSameAddress() = runBlocking {
        assertEquals(listOf("paired address", "known address from scan"), open(retry = true))
    }

    private suspend fun open(retry: Boolean): List<String> {
        val peerAddress = "00:11:22:33:44:55"
        val direct = object : LeTarget { override val address = peerAddress }
        val scanned = object : LeTarget { override val address = peerAddress }
        val paired = checkNotNull(TechnicsSpec.paired(peerAddress, "EAH-AZ100", emptyList()))
        val attempted = mutableListOf<String>()
        val env = object : OpenEnv {
            override val transport = stub<Transport> { name, args ->
                when (name) {
                    "isLeOnly", "notPermitted" -> false
                    "isLeAudioConnected", "getHasLe", "getMayScan" -> true
                    "at" -> direct
                    "findNamedLe" -> {
                        assertTrue("LE-EAH-AZ100" in (args.first() as List<*>))
                        scanned
                    }
                    "gatt" -> {
                        val first = args.first() === direct
                        attempted += if (first) "paired address" else "known address from scan"
                        object : GattChannel {
                            override val mtu = 517
                            override suspend fun connect() {
                                if (first && retry) throw IOException("direct connection timed out")
                            }
                            override suspend fun send(frame: ByteArray) = Unit
                            override fun reads() = emptyFlow<ByteArray>()
                            override fun close() = Unit
                        }
                    }
                    else -> error("Unexpected call to $name")
                }
            }
            override val log: ((String) -> Unit)? = null
            override val linkLog: (String) -> Unit = {}
            override fun note(step: String) = Unit
            override fun <L : ControlLink> hold(link: L): L = link
        }
        val host = stub<DriverHost> { name, _ -> error("Unexpected call to $name") }
        TechnicsSpec.open(env, paired, TechnicsSpec.driver(paired, host))
        return attempted
    }

    private inline fun <reified T : Any> stub(crossinline call: (String, Array<Any?>) -> Any?): T =
        checkNotNull(T::class.java.cast(Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            call(method.name, args ?: emptyArray())
        }))
}
