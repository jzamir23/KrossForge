package io.github.jiangwz.krossforge.workbench.data

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.io.IOException

// 阶段与总期限归应用所有，引擎上限留出取消清理余量。
internal const val EngineTimeoutMs = 190_000
internal const val BlockSize = 8192

internal expect fun chatClient(): HttpClient

internal expect fun platformFailure(cause: Throwable): Wire?

internal expect suspend fun readResponse(
    channel: ByteReadChannel,
    encoding: String,
    budget: Int,
    send: suspend (ByteArray) -> Unit,
): Boolean

internal fun HttpClientConfig<*>.chatPolicy() {
    followRedirects = false
    expectSuccess = false
}

internal sealed interface Wire {
    class Headers(val code: Int, val type: String?, val retry: String?) : Wire
    class Bytes(val data: ByteArray) : Wire
    data object Eof : Wire
    data object Failure : Wire
    data object Unsupported : Wire
}

internal suspend fun readPlain(channel: ByteReadChannel, budget: Int, send: suspend (ByteArray) -> Unit): Boolean {
    val buffer = ByteArray(BlockSize)
    var remaining = budget
    while (remaining > 0) {
        currentCoroutineContext().ensureActive()
        val count = channel.readAvailable(buffer, 0, minOf(remaining, buffer.size))
        if (count < 0) break
        remaining -= count
        if (count > 0) send(buffer.copyOf(count))
    }
    channel.closedCause?.let { throw it }
    // 预算用尽后不再等下一字节。无法确认完整性的错误体不参与诊断。
    return remaining > 0 || channel.isClosedForRead
}

internal class PreparedPost(val url: Url, val json: String, private val token: String?) {
    suspend fun transfer(client: HttpClient, events: SendChannel<Wire>) {
        val outcome = runCatching {
            client.preparePost(url) {
                contentType(ContentType.Application.Json)
                token?.let { bearerAuth(it) }
                setBody(json)
            }.execute { response ->
                val headers = response.headers
                events.send(Wire.Headers(response.status.value, headers[HttpHeaders.ContentType], headers[HttpHeaders.RetryAfter]))
                val encoding = headers.getAll(HttpHeaders.ContentEncoding)?.joinToString(",") { it.trim().lowercase() }.orEmpty()
                val budget = if (response.status.value == 200) MaxResponseBytes + 1 else ErrorBytes
                val supported = readResponse(response.bodyAsChannel(), encoding, budget) { events.send(Wire.Bytes(it)) }
                events.send(if (supported) Wire.Eof else Wire.Unsupported)
            }
        }
        currentCoroutineContext().ensureActive()
        outcome.exceptionOrNull()?.let { failure ->
            val event = when (failure) {
                is IOException, is CancellationException -> Wire.Failure
                else -> platformFailure(failure) ?: throw failure
            }
            events.send(event)
        }
    }
}
