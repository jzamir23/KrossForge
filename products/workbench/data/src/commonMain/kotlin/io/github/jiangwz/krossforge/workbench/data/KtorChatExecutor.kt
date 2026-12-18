package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.workbench.domain.ChatEvent
import io.github.jiangwz.krossforge.workbench.domain.ChatExecutor
import io.github.jiangwz.krossforge.workbench.domain.ChatRequest
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.ChatTarget
import io.github.jiangwz.krossforge.workbench.domain.NotSent
import io.github.jiangwz.krossforge.workbench.domain.canonicalChatEndpoint
import io.ktor.client.HttpClient
import io.ktor.http.Url
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.TimeSource

/** 由 Data 从当前配置与凭据槽取得。凭据不进入领域快照。 */
public class ChatAccess(public val target: ChatTarget, internal val token: String? = null)

public fun createChatExecutor(resolve: suspend (String) -> ChatAccess?): ChatExecutor =
    KtorChatExecutor(chatClient(), resolve, Dispatchers.Default)

private class ActiveCall(val id: String) {
    val stop = CompletableDeferred<Unit>()
}

internal class KtorChatExecutor(
    private val client: HttpClient,
    private val resolve: suspend (String) -> ChatAccess?,
    private val context: CoroutineContext = EmptyCoroutineContext,
    private val clock: () -> Long = monotonicClock(),
) : ChatExecutor {
    private val closed = ActiveCall("")
    private val active = MutableStateFlow<ActiveCall?>(null)

    override suspend fun execute(request: ChatRequest, emit: (ChatEvent) -> Unit): ChatResult {
        val call = ActiveCall(request.runId)
        if (!active.compareAndSet(null, call)) {
            return ChatResult.Rejected(if (active.value === closed) NotSent.Closed else NotSent.Busy)
        }
        return try {
            withContext(context) { executeOnce(request, call, emit) }
        } finally {
            // 结构化作用域已等待传输与解压任务退出。关闭后不能重新开放。
            active.compareAndSet(call, null)
        }
    }

    private suspend fun executeOnce(
        request: ChatRequest,
        call: ActiveCall,
        emit: (ChatEvent) -> Unit,
    ): ChatResult {
        if (!request.validInput()) return ChatResult.Rejected(NotSent.InvalidInput)
        val target = request.target
        val url = checkedUrl(target.endpoint) ?: return ChatResult.Rejected(NotSent.InvalidAddress)
        val body = request.requestBody()
        val access = resolveOrStop(call, target.providerId)
        currentCoroutineContext().ensureActive()
        return when {
            call.stop.isCompleted -> ChatResult.Rejected(NotSent.Stopped)
            access == null || access.target != target -> ChatResult.Rejected(NotSent.StaleTarget)
            !access.validToken() -> ChatResult.Rejected(NotSent.InvalidCredential)
            else -> {
                val start = clock()
                val session = ChatSession(request.options, call.stop, { clock() - start }, emit)
                session.run(client, PreparedPost(url, body, access.token))
            }
        }
    }

    private suspend fun resolveOrStop(call: ActiveCall, id: String): ChatAccess? = coroutineScope {
        val access = async { resolve(id) }
        select {
            call.stop.onAwait {
                access.cancel()
                null
            }
            access.onAwait { it }
        }
    }

    override fun stop(runId: String) {
        active.value?.takeIf { it.id == runId }?.stop?.complete(Unit)
    }

    override fun close() {
        val previous = active.getAndUpdate { closed }
        if (previous !== closed) {
            previous?.stop?.complete(Unit)
            client.close()
        }
    }
}

private fun checkedUrl(endpoint: String): Url? {
    if (canonicalChatEndpoint(endpoint) != endpoint) return null
    return try {
        Url(endpoint).takeIf { it.toString() == endpoint }
    } catch (_: IllegalArgumentException) {
        null
    }
}

private fun ChatAccess.validToken(): Boolean = if (target.bearer) {
    token != null && token.length in 1..512 && token.all { it.code in 33..126 }
} else {
    token == null
}

private fun monotonicClock(): () -> Long {
    val origin = TimeSource.Monotonic.markNow()
    return { origin.elapsedNow().inWholeMilliseconds }
}
