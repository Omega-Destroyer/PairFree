package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeout
import kotlinx.io.IOException

/** How long a remembered LE address may take before a scan takes over. */
internal const val REMEMBERED_MS = 1_000L

internal sealed class LeAttempt {
    class Direct(val link: ControlLink) : LeAttempt()
    class DirectFailed(val error: IOException) : LeAttempt()
    class Scanned(val target: LeTarget) : LeAttempt()
    object NoScan : LeAttempt()
}

/**
 * Tries [remembered] and a scan at the same time: a sleeping earbud's scan should not wait for the remembered
 * address to time out. [open] makes and connects a link to one target. The scan is cancelled when the remembered
 * address wins; the link the remembered address made is closed when the scan wins.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun rememberedOrScan(
    env: OpenEnv,
    device: Paired,
    model: String?,
    remembered: LeTarget,
    scan: suspend () -> LeTarget?,
    open: suspend (LeTarget) -> ControlLink,
): ControlLink? = coroutineScope {
    val transport = env.transport
    fun forget() = transport.forgetLe(device.brand, device.address, model)

    val scanned = if (transport.mayScan) async {
        val found = try {
            scan()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            env.log?.invoke("scan failed: ${e.message}")
            null
        }
        if (found != null) LeAttempt.Scanned(found) else LeAttempt.NoScan
    } else null

    val direct = async {
        try {
            withTimeout(REMEMBERED_MS) { LeAttempt.Direct(open(remembered)) }
        } catch (e: TimeoutCancellationException) {
            LeAttempt.DirectFailed(IOException("remembered address did not answer"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LeAttempt.DirectFailed(e as? IOException ?: IOException(e.message ?: "remembered address failed"))
        }
    }

    if (scanned == null) {
        return@coroutineScope when (val result = direct.await()) {
            is LeAttempt.Direct -> result.link
            is LeAttempt.DirectFailed -> {
                env.log?.invoke("remembered LE address: ${result.error.message}")
                forget()
                null
            }
            else -> null
        }
    }

    when (val first = select<LeAttempt> {
        direct.onAwait { it }
        scanned.onAwait { it }
    }) {
        is LeAttempt.Direct -> {
            scanned.cancel()
            first.link
        }
        is LeAttempt.Scanned -> {
            direct.cancel()
            // The link may have been made between the select and the cancel.
            (runCatching { direct.getCompleted() }.getOrNull() as? LeAttempt.Direct)?.link?.close()
            env.log?.invoke("scan found the earbuds before the remembered address answered")
            scannedLink(env, device, model, first.target, open)
        }
        is LeAttempt.DirectFailed -> {
            env.log?.invoke("remembered LE address: ${first.error.message}")
            when (val second = scanned.await()) {
                is LeAttempt.Scanned -> scannedLink(env, device, model, second.target, open)
                else -> {
                    forget()
                    null
                }
            }
        }
        is LeAttempt.NoScan -> when (val second = direct.await()) {
            is LeAttempt.Direct -> second.link
            is LeAttempt.DirectFailed -> {
                env.log?.invoke("remembered LE address: ${second.error.message}")
                forget()
                null
            }
            else -> null
        }
    }
}

private suspend fun scannedLink(
    env: OpenEnv,
    device: Paired,
    model: String?,
    target: LeTarget,
    open: suspend (LeTarget) -> ControlLink,
): ControlLink? {
    val transport = env.transport
    transport.rememberLe(device.brand, device.address, model, target)
    env.log?.invoke("scanned LE address type: ${target.addressTypeName ?: "unknown"}")
    env.note("LE (GATT) on the address the scan found")
    return try {
        open(target)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        transport.forgetLe(device.brand, device.address, model)
        env.log?.invoke("LE on the scanned address: ${e.message}")
        null
    }
}
