package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.workbench.domain.ChatEvent
import io.github.jiangwz.krossforge.workbench.domain.ChatOptions
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.ChatTotalMs
import io.github.jiangwz.krossforge.workbench.domain.Outcome
import io.github.jiangwz.krossforge.workbench.domain.RejectedParameter
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/** 传输只投递数据。停止、期限和响应在单一消费者内竞争，绝对期限不因心跳或空包后移。 */
internal class ChatSession(
    private val options: ChatOptions,
    private val stop: Deferred<Unit>,
    private val elapsed: () -> Long,
    private val emit: (ChatEvent) -> Unit,
) {
    private val events = Channel<Wire>(Channel.RENDEZVOUS)
    private var parameter: RejectedParameter? = null
    private var retry: Int? = null
    private val reader = ChatResponseReader(options.streaming, elapsed) { emit(ChatEvent.Text(it)) }.apply {
        stopped = { stop.isCompleted }
        metadata = { emit(it) }
        errorDetail = { parameter = options.rejectedParameter(it) }
    }

    suspend fun run(client: HttpClient, post: PreparedPost): ChatResult.Attempt = coroutineScope {
        val transfer = launch(start = CoroutineStart.UNDISPATCHED) {
            currentCoroutineContext().ensureActive()
            if (!stop.isCompleted) post.transfer(client, events)
        }
        try {
            while (reader.checkDeadline()) {
                currentCoroutineContext().ensureActive()
                val event = next(checkNotNull(reader.deadlineMs))
                if (reader.checkDeadline() && event != null) consume(event)
            }
            ChatResult.Attempt(checkNotNull(reader.result), parameter, retry)
        } finally {
            transfer.cancel()
            events.cancel()
        }
    }

    private suspend fun next(deadline: Long): Wire? = withTimeoutOrNull(deadline - elapsed()) {
        select {
            stop.onAwait { null }
            events.onReceiveCatching { it.getOrNull() ?: Wire.Failure }
        }
    }

    private suspend fun consume(event: Wire) {
        when (event) {
            is Wire.Headers -> headers(event)
            is Wire.Bytes -> reader.feed(event.data)
            Wire.Eof -> reader.eof()
            Wire.Unsupported -> reader.fail(Outcome.ProtocolError)
            Wire.Failure -> reader.networkFailure()
        }
    }

    private suspend fun headers(event: Wire.Headers) {
        reader.headers(event.code, event.type)
        val result = reader.result
        if (result == null || result.status != null) emit(ChatEvent.Headers(event.code))
        if (result?.outcome != Outcome.HttpError) return
        retry = retryAfter(event.code, event.retry)
        if (event.type?.substringBefore(';')?.trim().equals("application/json", ignoreCase = true)) {
            parameter = readError(minOf(result.totalMs + 2000, ChatTotalMs))
        }
    }

    // HTTP 失败在响应头处已确定。只在错误体完整、未超限且未被停止时提取受控字段。
    private suspend fun readError(deadline: Long): RejectedParameter? {
        val bytes = ByteArray(ErrorBytes)
        var used = 0
        var part = next(deadline)
        while (part is Wire.Bytes && !stop.isCompleted && elapsed() < deadline) {
            if (part.data.size > bytes.size - used) return null
            part.data.copyInto(bytes, used)
            used += part.data.size
            part = next(deadline)
        }
        val complete = part == Wire.Eof && !stop.isCompleted && elapsed() < deadline
        return if (complete) decodeError(bytes, used) else null
    }

    private fun decodeError(bytes: ByteArray, used: Int): RejectedParameter? = try {
        options.rejectedParameter(bytes.decodeToString(0, used, throwOnInvalidSequence = true))
    } catch (_: CharacterCodingException) {
        null
    }
}
