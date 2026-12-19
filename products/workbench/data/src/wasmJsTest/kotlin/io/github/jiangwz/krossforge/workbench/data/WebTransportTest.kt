@file:OptIn(ExperimentalWasmJsInterop::class)

package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.workbench.domain.ChatEvent
import io.github.jiangwz.krossforge.workbench.domain.ChatOptions
import io.github.jiangwz.krossforge.workbench.domain.ChatRequest
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.ChatTarget
import io.github.jiangwz.krossforge.workbench.domain.Outcome
import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.w3c.fetch.Response
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.Promise
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val webTarget = ChatTarget("s", 1, 1, 0, "https://service.example/chat", false)
private val webRequest = ChatRequest("id", webTarget, "fixture", "synthetic", ChatOptions(true))

class WebTransportTest {
    @Test
    fun sameOriginRequestsOmitCookiesDoNotReuseResponsesAndBlockRedirects() = runTest {
        withContext(Dispatchers.Default) {
            fixtureCookie(60)
            try {
                checkFixture("control", "POST/true/1/0")
                checkFixture("redirect", null)
                checkFixture("chat", "POST/false/2/0")
                checkFixture("chat", "POST/false/3/0")
            } finally {
                fixtureCookie(0)
            }
        }
    }

    @Test
    fun abortsSilentAndFullErrorBodies() = runTest {
        withContext(Dispatchers.Default) {
            checkFixture("full", "", Outcome.HttpError)
            checkFixture("partial", "", Outcome.HttpError)
            checkFixture("closed", "full/partial")
        }
    }

    private suspend fun checkFixture(
        route: String,
        expected: String?,
        outcome: Outcome = if (expected == null) Outcome.NetworkError else Outcome.Completed,
    ) {
        var signal: JsAny? = null
        val client = HttpClient(Js) {
            webPolicy()
            engine {
                // 只替换目标地址以复用 Karma 服务，对照组恢复浏览器默认凭据策略。
                val browserFetch = fetch
                fetch = { _, init ->
                    signal = init?.signal
                    if (route == "control") checkNotNull(init).credentials = "same-origin".toJsString()
                    browserFetch("/__workbench_test/$route", init)
                }
            }
        }
        KtorChatExecutor(client, { ChatAccess(webTarget) }).use { executor ->
            val request = ChatRequest(route, webTarget, "fixture", "synthetic", ChatOptions(false))
            val text = StringBuilder()
            val result = executor.execute(request) { if (it is ChatEvent.Text) text.append(it.value) } as ChatResult.Attempt
            assertEquals(outcome, result.diagnostics.outcome, "$route 返回的终态不符")
            assertEquals(expected.orEmpty(), text.toString(), "$route 夹具返回内容不符")
            if (route == "partial" || route == "full") {
                assertTrue(aborted(checkNotNull(signal)), "$route 返回时 Fetch 尚未取消")
            }
        }
    }

    @Test
    fun fetchGetsExplicitPolicyAndOpaqueErrorsHaveNoHttpMetrics() = runTest {
        withContext(Dispatchers.Default) {
            var calls = 0
            val client = HttpClient(Js) {
                webPolicy()
                engine {
                    fetch = { _, init ->
                        calls++
                        val options = checkNotNull(init)
                        assertEquals("omit", options.credentials.toString())
                        assertEquals("no-store", options.cache.toString())
                        assertEquals("error", options.redirect.toString())
                        opaqueError()
                    }
                }
            }
            KtorChatExecutor(client, { ChatAccess(webTarget) }).use {
                val result = it.execute(webRequest) { error("不可读响应不应产生事件") } as ChatResult.Attempt
                assertEquals(1, calls)
                assertEquals(Outcome.NetworkError, result.diagnostics.outcome)
                assertNull(result.diagnostics.status)
                assertNull(result.diagnostics.headersMs)
            }
        }
    }

    @Test
    fun stopBeforeHeadersAbortsPendingFetch() = runTest {
        withContext(Dispatchers.Default) {
            val started = CompletableDeferred<JsAny>()
            val client = HttpClient(Js) {
                webPolicy()
                engine {
                    fetch = { _, init ->
                        started.complete(checkNotNull(init?.signal))
                        pendingResponse()
                    }
                }
            }
            KtorChatExecutor(client, { ChatAccess(webTarget) }).use { executor ->
                val result = async { executor.execute(webRequest) {} as ChatResult.Attempt }
                val signal = started.await()
                executor.stop("id")
                assertEquals(Outcome.Stopped, result.await().diagnostics.outcome)
                assertTrue(aborted(signal))
            }
        }
    }
}

private fun opaqueError(): Promise<Response> = js("Promise.resolve(Response.error())")

private fun pendingResponse(): Promise<Response> = js("new Promise(() => {})")

private fun aborted(signal: JsAny): Boolean = js("signal.aborted")

private fun fixtureCookie(seconds: Int): Unit =
    js("document.cookie = 'wbFixture=synthetic; Path=/__workbench_test; Max-Age=' + seconds")
