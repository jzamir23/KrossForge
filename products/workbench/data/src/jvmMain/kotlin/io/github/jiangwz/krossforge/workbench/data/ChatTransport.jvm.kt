package io.github.jiangwz.krossforge.workbench.data

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.cio.CIO
import io.ktor.client.engine.cio.CIOEngineConfig
import io.ktor.client.engine.cio.FailToConnectException
import io.ktor.http.cio.ParserException
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.jvm.javaio.toInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import java.nio.channels.UnresolvedAddressException
import java.nio.channels.UnsupportedAddressTypeException
import java.security.GeneralSecurityException
import java.util.zip.GZIPInputStream

internal actual fun chatClient(): HttpClient = HttpClient(CIO) { cioPolicy() }

internal fun HttpClientConfig<CIOEngineConfig>.cioPolicy() {
    chatPolicy()
    engine {
        requestTimeout = EngineTimeoutMs.toLong()
        endpoint.connectAttempts = 1
        endpoint.connectTimeout = EngineTimeoutMs.toLong()
    }
}

internal actual fun platformFailure(cause: Throwable): Wire? = when (cause) {
    is ParserException -> Wire.Unsupported
    is GeneralSecurityException, is UnresolvedAddressException,
    is UnsupportedAddressTypeException, is FailToConnectException,
    -> Wire.Failure
    // Ktor 3.6.2 的 verifyHello 用 check 拒绝未协商的密码套件，只匹配该握手失败。
    is IllegalStateException -> if (cause.message?.matches(unsupportedSuite) == true) Wire.Failure else null
    else -> null
}

private val unsupportedSuite = Regex("Unsupported cipher suite [A-Za-z0-9_]+ in SERVER_HELLO")

internal actual suspend fun readResponse(
    channel: ByteReadChannel,
    encoding: String,
    budget: Int,
    send: suspend (ByteArray) -> Unit,
): Boolean = when (encoding) {
    "", "identity" -> readPlain(channel, budget, send)
    "gzip" -> withContext(Dispatchers.IO) {
        // 将阻塞等待绑定到本次协程，取消时即使对端静默也可退出。
        channel.toInputStream(coroutineContext.job).use { source ->
            GZIPInputStream(source).use { gzip ->
                val bytes = ByteArray(BlockSize)
                var remaining = budget
                while (remaining > 0) {
                    currentCoroutineContext().ensureActive()
                    val count = gzip.read(bytes, 0, minOf(remaining, bytes.size))
                    if (count < 0) break
                    remaining -= count
                    send(bytes.copyOf(count))
                }
                remaining > 0
            }
        }
    }
    else -> false
}
