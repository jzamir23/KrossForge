package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import io.github.jiangwz.krossforge.terminal.domain.EndpointProbeStatus
import io.github.jiangwz.krossforge.terminal.domain.ProbeRecord
import io.github.jiangwz.krossforge.terminal.domain.ProbeTransportFailure
import io.github.jiangwz.krossforge.terminal.domain.isValidTerminalToken
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.prepareRequest
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.IOException
import kotlin.time.Clock
import kotlin.time.TimeSource

internal interface EndpointProbe : AutoCloseable {
    suspend fun check(endpoint: Endpoint, token: String?): ProbeRecord
}

internal expect fun createEndpointProbe(): EndpointProbe

internal expect fun isOpaqueBrowserFailure(failure: Throwable): Boolean

internal fun HttpClientConfig<*>.probePolicy() {
    followRedirects = false
    expectSuccess = false
    install(HttpTimeout)
}

internal class KtorEndpointProbe(
    private val publicClient: HttpClient,
    private val localClient: HttpClient = publicClient,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) : EndpointProbe {
    override suspend fun check(endpoint: Endpoint, token: String?): ProbeRecord {
        require(token == null || isValidTerminalToken(token)) { "探测凭据格式无效" }
        val checkedAt = Clock.System.now().toEpochMilliseconds()
        val start = timeSource.markNow()
        val client = if (endpoint.isLocalTarget) localClient else publicClient
        val outcome = runCatching {
            // 一个预算覆盖 HEAD 及可能的 GET，外部协程取消必须继续传播。
            withTimeoutOrNull(endpoint.timeoutMillis.toLong()) {
                val head = client.checkStatus(endpoint, token, HttpMethod.Head)
                if (head == HttpStatusCode.MethodNotAllowed || head == HttpStatusCode.NotImplemented) {
                    client.checkStatus(endpoint, token, HttpMethod.Get)
                } else {
                    head
                }
            }
        }
        currentCoroutineContext().ensureActive()
        val elapsed = start.elapsedNow().inWholeMilliseconds
        val code = outcome.getOrNull()?.value
        if (code == null) return failedProbe(outcome.exceptionOrNull(), checkedAt, elapsed)
        return ProbeRecord(classifyResponse(code, elapsed > endpoint.slowMillis), checkedAt, elapsed, code.takeIf { it > 0 })
    }

    override fun close() {
        publicClient.close()
        if (localClient !== publicClient) localClient.close()
    }
}

private suspend fun HttpClient.checkStatus(endpoint: Endpoint, token: String?, verb: HttpMethod): HttpStatusCode =
    prepareRequest(endpoint.url) {
        method = verb
        if (verb == HttpMethod.Get) header(HttpHeaders.Range, "bytes=0-1023")
        token?.let { bearerAuth(it) }
        timeout {
            connectTimeoutMillis = endpoint.timeoutMillis.toLong()
            socketTimeoutMillis = endpoint.timeoutMillis.toLong()
            requestTimeoutMillis = endpoint.timeoutMillis.toLong()
        }
    }.execute { response ->
        // 仅消费响应头。流式 execute 退出即取消未读正文，即使服务端忽略 Range 也不读取或缓存正文。
        response.status
    }

private fun failedProbe(error: Throwable?, checkedAt: Long, elapsed: Long): ProbeRecord {
    val failure = when (error) {
        null, is ConnectTimeoutException, is SocketTimeoutException, is HttpRequestTimeoutException -> ProbeTransportFailure.Timeout
        is CancellationException -> throw error
        else -> when {
            // Fetch 对 DNS、TLS、网络和 CORS 拒绝给出相同的不透明错误。
            isOpaqueBrowserFailure(error) -> null
            error is IOException -> ProbeTransportFailure.NetworkError
            else -> throw error
        }
    }
    val status = if (failure == null) EndpointProbeStatus.Unknown else EndpointProbeStatus.Unreachable
    return ProbeRecord(status, checkedAt, elapsed, httpStatus = null, transportFailure = failure)
}

private fun classifyResponse(code: Int, slow: Boolean): EndpointProbeStatus = when (code) {
    in 200..299 -> if (slow) EndpointProbeStatus.Degraded else EndpointProbeStatus.Connected
    401 -> EndpointProbeStatus.AuthFailed
    in 500..599 -> EndpointProbeStatus.ServerError
    else -> EndpointProbeStatus.Unknown
}
