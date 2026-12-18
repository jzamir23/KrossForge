package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import io.github.jiangwz.krossforge.terminal.domain.EndpointProbeStatus
import io.github.jiangwz.krossforge.terminal.domain.ProbeTransportFailure
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

class EndpointProbeTest {
    private val endpoint = Endpoint(name = "诊断服务", url = "https://service.example/ready")

    @Test
    fun neverFollowsRedirectOrForwardsToken() = runTest {
        val requests = mutableListOf<String>()
        val client = mockClient { request ->
            requests += request.url.toString()
            assertEquals(HttpMethod.Head, request.method)
            assertEquals("Bearer sample", request.headers[HttpHeaders.Authorization])
            respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "http://127.0.0.1/other"))
        }
        KtorEndpointProbe(client).use { probe ->
            val result = probe.check(endpoint, "sample")
            assertEquals(302, result.httpStatus)
            assertEquals(EndpointProbeStatus.Unknown, result.status)
            assertEquals(null, result.transportFailure)
            assertEquals(listOf(endpoint.url), requests)
        }
    }

    @Test
    fun usesRangedGetWhenHeadIsUnsupportedAndAbandonsUnboundedBody() = runTest {
        val requests = mutableListOf<HttpMethod>()
        // 生产者故意不关闭通道；若探针尝试读完整正文，结果将因超时而失败。
        val openBody = ByteChannel()
        val client = mockClient { request ->
            requests += request.method
            if (request.method == HttpMethod.Head) {
                respond("", HttpStatusCode.MethodNotAllowed)
            } else {
                assertEquals("bytes=0-1023", request.headers[HttpHeaders.Range])
                respond(openBody, HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, "10000000"))
            }
        }
        KtorEndpointProbe(client).use { probe ->
            assertEquals(EndpointProbeStatus.Connected, probe.check(endpoint, null).status)
            assertEquals(listOf(HttpMethod.Head, HttpMethod.Get), requests)
            assertTrue(openBody.isClosedForRead)
        }
    }

    @Test
    fun routesLocalAddressesSeparatelyAndPreservesHttpStatus() = runTest {
        val public = mockClient { respond("", HttpStatusCode.ServiceUnavailable) }
        val direct = mockClient { respond("", HttpStatusCode.Unauthorized) }
        KtorEndpointProbe(public, direct).use { probe ->
            assertEquals(EndpointProbeStatus.ServerError, probe.check(endpoint, null).status)
            for (url in listOf("http://localhost", "http://192.168.1.3", "https://[fd01::5]")) {
                val result = probe.check(endpoint.copy(url = url), "sample")
                assertEquals(EndpointProbeStatus.AuthFailed, result.status)
                assertEquals(401, result.httpStatus)
            }
        }
    }

    @Test
    fun slowThresholdUsesMonotonicTime() = runTest {
        val clock = TestTimeSource()
        val client = mockClient {
            clock += 1001.milliseconds
            respond("", HttpStatusCode.NoContent)
        }
        KtorEndpointProbe(client, timeSource = clock).use { probe ->
            val result = probe.check(endpoint, null)
            assertEquals(EndpointProbeStatus.Degraded, result.status)
            assertEquals(1001L, result.latencyMillis)
        }
    }

    @Test
    fun timeoutBudgetIncludesBothRequests() = runTest {
        val client = mockClient { request ->
            delay(600)
            val status = if (request.method == HttpMethod.Head) HttpStatusCode.NotImplemented else HttpStatusCode.OK
            respond("", status)
        }
        KtorEndpointProbe(client).use { probe ->
            val result = probe.check(endpoint.copy(timeoutMillis = 1000), null)
            assertEquals(EndpointProbeStatus.Unreachable, result.status)
            assertEquals(null, result.httpStatus)
            assertEquals(ProbeTransportFailure.Timeout, result.transportFailure)
        }
    }

    @Test
    fun recordsTypedTimeoutAndOtherNetworkErrorsSeparately() = runTest {
        val timedOut = mockClient { throw HttpRequestTimeoutException(it) }
        val disconnected = mockClient { throw IOException("network unavailable") }
        KtorEndpointProbe(timedOut, disconnected).use { probe ->
            val timeout = probe.check(endpoint, null)
            val networkError = probe.check(endpoint.copy(url = "http://localhost"), null)
            assertEquals(EndpointProbeStatus.Unreachable, timeout.status)
            assertEquals(ProbeTransportFailure.Timeout, timeout.transportFailure)
            assertEquals(EndpointProbeStatus.Unreachable, networkError.status)
            assertEquals(ProbeTransportFailure.NetworkError, networkError.transportFailure)
        }
    }

    @Test
    fun callerCancellationReachesPendingTransport() = runTest {
        val entered = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val client = mockClient {
            entered.complete(Unit)
            try {
                awaitCancellation()
            } finally {
                stopped.complete(Unit)
            }
        }
        KtorEndpointProbe(client).use { probe ->
            val check = async { probe.check(endpoint, null) }
            entered.await()
            check.cancel()
            assertFailsWith<CancellationException> { check.await() }
            stopped.await()
        }
    }

    private fun TestScope.mockClient(handler: MockRequestHandler): HttpClient = HttpClient(MockEngine) {
        probePolicy()
        engine {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler(handler)
        }
    }
}
