package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.workbench.domain.ChatEvent
import io.github.jiangwz.krossforge.workbench.domain.ChatOptions
import io.github.jiangwz.krossforge.workbench.domain.ChatRequest
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.ChatTarget
import io.github.jiangwz.krossforge.workbench.domain.NotSent
import io.github.jiangwz.krossforge.workbench.domain.Outcome
import io.github.jiangwz.krossforge.workbench.domain.RejectedParameter
import io.github.jiangwz.krossforge.workbench.domain.RequestReuse
import io.github.jiangwz.krossforge.workbench.domain.RunSnapshot
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val service = ChatTarget("s", 1, 1, 0, "https://service.example/v1/chat/completions", false)
private val sse = headersOf(HttpHeaders.ContentType, "text/event-stream")
private val json = headersOf(HttpHeaders.ContentType, "application/json")
private const val Chunk = "data:{\"choices\":[{\"delta\":{\"content\":\"你\"}}]}\n\n"
private const val End = "data:{\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\ndata:[DONE]\n\n"

private fun request(
    target: ChatTarget = service,
    options: ChatOptions = ChatOptions(true),
    user: String = "测试",
) = ChatRequest("run", target, "fixture", user, options)

@OptIn(ExperimentalCoroutinesApi::class)
private fun TestScope.executor(
    resolve: suspend (String) -> ChatAccess? = { ChatAccess(service) },
    handler: MockRequestHandler,
): KtorChatExecutor {
    val client = HttpClient(MockEngine) {
        chatPolicy()
        engine {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler(handler)
        }
    }
    return KtorChatExecutor(client, resolve, clock = { testScheduler.currentTime })
}

class KtorChatExecutorTest {

    @Test
    fun stopFromLastTextSuppressesMetadataAndCompletion() = runTest {
        for (stream in listOf(true, false)) {
            val key = if (stream) "delta" else "message"
            val body = """{"choices":[{"$key":{"content":"末"},"finish_reason":"stop"}],"usage":{"total_tokens":1}}"""
            executor {
                if (stream) respond("data:$body\n\ndata:[DONE]\n\n", headers = sse) else respond(body, headers = json)
            }.use { client ->
                val result = client.execute(request(options = ChatOptions(stream))) {
                    if (it is ChatEvent.Text) client.stop("run")
                    assertFalse(it is ChatEvent.Metadata)
                } as ChatResult.Attempt
                assertEquals(Outcome.Stopped, result.diagnostics.outcome)
                assertTrue(result.diagnostics.hasText)
                assertNull(result.diagnostics.finishReason)
                assertNull(result.diagnostics.usage.total)
            }
        }
    }

    @Test
    fun rejectsStackedEncodingsBeforeDecodingText() = runTest {
        val headers = headersOf(
            HttpHeaders.ContentType to listOf("text/event-stream"),
            HttpHeaders.ContentEncoding to listOf("identity", "br"),
        )
        executor { respond(Chunk + End, headers = headers) }.use { client ->
            val result = client.execute(request()) { assertFalse(it is ChatEvent.Text) } as ChatResult.Attempt
            assertEquals(Outcome.ProtocolError, result.diagnostics.outcome)
        }
    }

    @Test
    fun canonicalTargetsReachTransportUnchanged() = runTest {
        for (url in listOf("https://example.com/", "https://[::1]/", "https://example.com:8443/A;v=1/a+b")) {
            val target = service.copy(endpoint = url)
            executor({ ChatAccess(target) }) {
                assertEquals(url, it.url.toString())
                respond(Chunk + End, headers = sse)
            }.use {
                val result = it.execute(request(target)) {} as ChatResult.Attempt
                assertEquals(Outcome.Completed, result.diagnostics.outcome)
            }
        }
    }

    @Test
    fun sendsOneExactPostAndOrdersDeltas() = runTest {
        var calls = 0
        val target = service.copy(bearer = true)
        val client = executor({ ChatAccess(target, "synthetic") }) { req ->
            calls++
            assertEquals(HttpMethod.Post, req.method)
            assertEquals(target.endpoint, req.url.toString())
            assertEquals("Bearer synthetic", req.headers[HttpHeaders.Authorization])
            assertEquals(
                """{"model":"fixture","messages":[{"role":"system","content":"s"},{"role":"user","content":"u"}],"stream":true,"temperature":0.0,"max_completion_tokens":9,"stream_options":{"include_usage":true}}""",
                (req.body as TextContent).text,
            )
            delay(35_000)
            respond(Chunk + End, headers = sse)
        }
        client.use {
            val events = mutableListOf<ChatEvent>()
            val req = ChatRequest("id", target, "fixture", "u", ChatOptions(true, -0.0, 9, true), "s")
            val result = it.execute(req, events::add) as ChatResult.Attempt
            assertEquals(1, calls)
            assertEquals(Outcome.Completed, result.diagnostics.outcome)
            assertEquals(35_000L, result.diagnostics.firstTextMs)
            assertEquals(ChatEvent.Headers(200), events.first())
            assertEquals("你", (events[1] as ChatEvent.Text).value)
            assertTrue(events.last() is ChatEvent.Metadata)
        }
    }

    @Test
    fun slowJsonOmitsDefaultsAndDoesNotInventFirstText() = runTest {
        executor { req ->
            assertNull(req.headers[HttpHeaders.Authorization])
            assertEquals("""{"model":"fixture","messages":[{"role":"user","content":"测试"}],"stream":false}""", (req.body as TextContent).text)
            delay(103_000)
            respond("""{"choices":[{"message":{"content":"完成"},"finish_reason":"stop"}]}""", headers = json)
        }.use {
            val result = it.execute(request(options = ChatOptions(false))) {} as ChatResult.Attempt
            assertEquals(Outcome.Completed, result.diagnostics.outcome)
            assertEquals(103_000L, result.diagnostics.headersMs)
            assertNull(result.diagnostics.firstTextMs)
        }
    }

    @Test
    fun invalidStaleOrUnboundCredentialsNeverSend() = runTest {
        executor({ ChatAccess(service, "unexpected") }) { error("不应调用 HTTP") }.use {
            suspend fun check(req: ChatRequest, reason: NotSent) {
                assertEquals(ChatResult.Rejected(reason), it.execute(req) {})
            }
            check(request(user = ""), NotSent.InvalidInput)
            check(request(service.copy(endpoint = "https://bad.example/?key=x")), NotSent.InvalidAddress)
            check(request(service.copy(revision = 2)), NotSent.StaleTarget)
            check(request(service.copy(credentialGeneration = 3)), NotSent.StaleTarget)
            check(request(), NotSent.InvalidCredential)
        }
    }

    @Test
    fun activeTimerCancelsSilentRequests() = runTest {
        val exited = CompletableDeferred<Unit>()
        var calls = 0
        executor {
            calls++
            try {
                awaitCancellation()
            } finally {
                exited.complete(Unit)
            }
        }.use {
            val result = it.execute(request()) {} as ChatResult.Attempt
            assertTrue(exited.isCompleted)
            assertEquals(1, calls)
            assertEquals(Outcome.HeadersTimeout, result.diagnostics.outcome)
            assertEquals(45_000L, result.diagnostics.totalMs)
            assertNull(result.diagnostics.status)
        }
    }

    @Test
    fun deadlinesAlsoInterruptBlockedBodyReads() = runTest {
        for ((bytes, expected) in listOf(
            "" to Outcome.FirstTextTimeout,
            Chunk to Outcome.IdleTimeout,
            (Chunk + End.substringBefore("data:[DONE]")) to Outcome.TailTimeout,
        )) {
            val channel = ByteChannel(autoFlush = true)
            if (bytes.isNotEmpty()) channel.writeStringUtf8(bytes)
            executor { respond(channel, headers = sse) }.use {
                val result = it.execute(request()) {} as ChatResult.Attempt
                assertEquals(expected, result.diagnostics.outcome)
                assertEquals(if (expected == Outcome.TailTimeout) 10_000L else 45_000L, result.diagnostics.totalMs)
                assertTrue(channel.isClosedForRead)
            }
        }
    }

    @Test
    fun stopDoesNotLoseAlreadyReceivedTextOrAcceptLateBytes() = runTest {
        executor { respond(Chunk + Chunk + End, headers = sse) }.use { client ->
            val text = StringBuilder()
            val result = client.execute(request()) {
                if (it is ChatEvent.Text) {
                    text.append(it.value)
                    client.stop("run")
                }
            } as ChatResult.Attempt
            assertEquals("你", text.toString())
            assertEquals(Outcome.Stopped, result.diagnostics.outcome)
        }
    }

    @Test
    fun stopBeforeHeadersSerializesCleanupAndRejectsDuplicate() = runTest {
        val entered = CompletableDeferred<Unit>()
        var calls = 0
        executor {
            calls++
            entered.complete(Unit)
            awaitCancellation()
        }.use { client ->
            val run = async { client.execute(request()) {} }
            entered.await()
            client.stop("old")
            assertEquals(ChatResult.Rejected(NotSent.Busy), client.execute(request()) {})
            client.stop("run")
            assertEquals(Outcome.Stopped, (run.await() as ChatResult.Attempt).diagnostics.outcome)
            assertEquals(1, calls)
        }
    }

    @Test
    fun parentCancellationPropagatesAndClosedExecutorRejects() = runTest {
        val entered = CompletableDeferred<Unit>()
        val client = executor {
            entered.complete(Unit)
            awaitCancellation()
        }
        client.use {
            val run = async { client.execute(request()) {} }
            entered.await()
            run.cancel()
            assertFailsWith<CancellationException> { run.await() }
        }
        assertEquals(ChatResult.Rejected(NotSent.Closed), client.execute(request()) {})
    }

    @Test
    fun redirectAndNetworkFailureNeverReplay() = runTest {
        var calls = 0
        executor {
            calls++
            respond("", HttpStatusCode.TemporaryRedirect, headersOf(HttpHeaders.Location, "https://other.example/"))
        }.use {
            val result = it.execute(request()) {} as ChatResult.Attempt
            assertEquals(307, result.diagnostics.status)
        }
        executor {
            calls++
            throw IOException("private")
        }.use {
            val result = it.execute(request()) {} as ChatResult.Attempt
            assertEquals(Outcome.NetworkError, result.diagnostics.outcome)
            assertFalse(result.toString().contains("private"))
        }
        assertEquals(2, calls)
    }

    @Test
    fun boundedErrorDetailsRequireAnActuallySentOption() = runTest {
        val error = """{"error":{"code":"unsupported_parameter","param":"temperature","message":"private"}}"""
        val responseHeaders = headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.RetryAfter to listOf("0"))
        for ((content, temp) in listOf(error to 1.0, error to null, (error + " ".repeat(ErrorBytes)) to 1.0)) {
            executor { respond(content, HttpStatusCode.TooManyRequests, responseHeaders) }.use {
                val result = it.execute(request(options = ChatOptions(true, temp))) {} as ChatResult.Attempt
                assertEquals(429, result.diagnostics.status)
                assertEquals(0, result.retryAfterSeconds)
                assertEquals(RejectedParameter.Temperature.takeIf { temp != null && content == error }, result.rejectedParameter)
                assertFalse(result.toString().contains("private"))
            }
        }
    }

    @Test
    fun silentErrorBodyDoesNotReplaceHttpFailure() = runTest {
        val channel = ByteChannel()
        executor { respond(channel, HttpStatusCode.BadRequest, json) }.use {
            val result = it.execute(request()) {} as ChatResult.Attempt
            assertEquals(400, result.diagnostics.status)
            assertEquals(Outcome.HttpError, result.diagnostics.outcome)
            assertEquals(0L, result.diagnostics.totalMs)
            assertTrue(channel.isClosedForRead)
        }
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun fullErrorBudgetDoesNotWaitForAnotherByte() = runTest {
        val channel = ByteChannel(autoFlush = true)
        val producer = async { channel.writeStringUtf8(" ".repeat(ErrorBytes)) }
        executor { respond(channel, HttpStatusCode.BadRequest, json) }.use {
            val result = it.execute(request()) {} as ChatResult.Attempt
            producer.await()
            assertEquals(Outcome.HttpError, result.diagnostics.outcome)
            assertNull(result.rejectedParameter)
            assertTrue(channel.isClosedForRead)
            assertEquals(0L, testScheduler.currentTime)
        }
    }

    @Test
    fun stopWhileResolvingCredentialsDoesNotSend() = runTest {
        val entered = CompletableDeferred<Unit>()
        val client = executor({
            entered.complete(Unit)
            awaitCancellation()
        }) { error("不允许发出请求") }
        client.use {
            val run = async { client.execute(request()) {} }
            entered.await()
            client.stop("run")
            assertEquals(ChatResult.Rejected(NotSent.Stopped), run.await())
        }
    }

    @Test
    fun nonStreamingHeadersDoNotResetTotalDeadline() = runTest {
        val channel = ByteChannel()
        executor {
            delay(103_000)
            respond(channel, headers = json)
        }.use {
            val result = it.execute(request(options = ChatOptions(false))) {} as ChatResult.Attempt
            assertEquals(Outcome.TotalTimeout, result.diagnostics.outcome)
            assertEquals(103_000L, result.diagnostics.headersMs)
            assertEquals(180_000L, result.diagnostics.totalMs)
            assertTrue(channel.isClosedForRead)
        }
    }

    @Test
    fun reuseBindsConfirmationToExactDraftAndFreshAccess() = runTest {
        val a = request()
        val source = executor { respond(Chunk + End, headers = sse) }.use {
            RunSnapshot(a, it.execute(a) {} as ChatResult.Attempt, "你好")
        }
        val next = service.copy(providerId = "b", endpoint = "https://other.example/B", bearer = true)
        val draft = ChatRequest("b", next, "other", a.user, a.options)
        val edited = ChatRequest("b", next, "other", "edited", a.options)
        val plan = checkNotNull(RequestReuse.prepare(source, draft))
        val proof = plan.confirm()
        var calls = 0
        var live = next
        executor({ ChatAccess(live, "new") }) { req ->
            calls++
            assertEquals(next.endpoint, req.url.toString())
            assertEquals("Bearer new", req.headers[HttpHeaders.Authorization])
            respond(Chunk + End, headers = sse)
        }.use { client ->
            val missing = ChatResult.Rejected(NotSent.ConfirmationRequired)
            assertEquals(missing, plan.execute(client, draft) {})
            assertEquals(missing, plan.execute(client, edited, proof) {})
            val other = checkNotNull(RequestReuse.prepare(source, edited))
            assertEquals(missing, other.execute(client, edited, proof) {})
            other.cancel()
            assertEquals(ChatResult.Rejected(NotSent.Stopped), other.execute(client, edited, other.confirm()) {})
            live = next.copy(revision = 2, credentialGeneration = 1)
            assertEquals(ChatResult.Rejected(NotSent.StaleTarget), plan.execute(client, draft, proof) {})
            assertEquals(0, calls)
            val fresh = ChatRequest("fresh", live, "other", a.user, a.options)
            val confirmed = checkNotNull(RequestReuse.prepare(source, fresh))
            val result = confirmed.execute(client, fresh, confirmed.confirm()) {} as ChatResult.Attempt
            assertEquals(Outcome.Completed, result.diagnostics.outcome)
            assertEquals(ChatResult.Rejected(NotSent.Stopped), confirmed.execute(client, fresh, confirmed.confirm()) {})
            assertEquals(1, calls)
            assertEquals(service, source.request?.target)
        }
    }
}
