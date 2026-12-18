package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.workbench.domain.ChatEvent
import io.github.jiangwz.krossforge.workbench.domain.Diagnostics
import io.github.jiangwz.krossforge.workbench.domain.Outcome
import io.github.jiangwz.krossforge.workbench.domain.ResponseTimeline
import kotlinx.serialization.SerializationException

internal const val MaxResponseBytes = 2 * 1024 * 1024

/** 每次请求单独创建，按序输入解压后的字节。调用方在终态立即释放传输。 */
public class ChatResponseReader(
    private val streaming: Boolean,
    private val elapsedMs: () -> Long,
    private val onText: (String) -> Unit,
) {
    internal var stopped: () -> Boolean = { false }
    internal var metadata: (ChatEvent.Metadata) -> Unit = {}
    internal var errorDetail: (String) -> Unit = {}

    private val timeline = ResponseTimeline(streaming)
    private var events: EventStream? = null
    private var body: ByteArray? = null
    private var received = 0

    public val result: Diagnostics? get() = timeline.result
    public val deadlineMs: Long? get() = timeline.deadlineMs

    public fun headers(code: Int, contentType: String?) {
        timeline.headers(elapsedMs(), code)
        if (result != null) return
        val expected = if (streaming) "text/event-stream" else "application/json"
        if (!expected.equals(contentType?.substringBefore(';')?.trim(), ignoreCase = true)) {
            fail(Outcome.ProtocolError)
        } else if (streaming) {
            events = EventStream(::dispatch)
        } else {
            body = ByteArray(MaxResponseBytes)
        }
    }

    public fun checkDeadline(): Boolean {
        if (stopped()) fail(Outcome.Stopped)
        val active = timeline.active(elapsedMs())
        if (!active) releaseBuffers()
        return active
    }

    public fun feed(bytes: ByteArray, count: Int = bytes.size) {
        require(count in 0..bytes.size)
        if (!checkDeadline()) return
        val stream = events
        val available = minOf(count, MaxResponseBytes - received)
        if (stream == null) {
            bytes.copyInto(checkNotNull(body), received, 0, available)
            received += available
        } else {
            readEvents(stream, bytes, available)
        }
        if (available < count && result == null) fail(Outcome.SizeLimit)
        if (result != null) releaseBuffers()
    }

    private fun readEvents(stream: EventStream, bytes: ByteArray, count: Int) {
        try {
            for (index in 0 until count) {
                received++
                if (!stream.accept(bytes[index])) fail(Outcome.SizeLimit)
                if (result != null) break
            }
        } catch (_: CharacterCodingException) {
            fail(Outcome.ProtocolError)
        }
    }

    private fun dispatch(type: String, data: String) {
        if (!checkDeadline()) return
        when (type) {
            "error" -> fail(Outcome.StreamError, data)
            "", "message" -> if (data == "[DONE]") timeline.complete(elapsedMs()) else decode(data)
        }
    }

    private fun decode(data: String) {
        val payload = try {
            parsePayload(data, streaming)
        } catch (_: SerializationException) {
            ChatPayload.Invalid
        }
        val now = elapsedMs()
        when (payload) {
            ChatPayload.Invalid -> fail(Outcome.ProtocolError)
            ChatPayload.Error -> fail(Outcome.StreamError, data)
            is ChatPayload.Part -> {
                if (!payload.text.isNullOrEmpty() && timeline.text(now)) {
                    onText(payload.text)
                    if (!checkDeadline()) return
                }
                timeline.metadata(elapsedMs(), payload.reason, payload.usage, payload.refusal, payload.toolCall)
                if (result == null && (payload.reason != null || payload.usage != null)) {
                    metadata(ChatEvent.Metadata(payload.reason, payload.usage))
                }
                if (!streaming && checkDeadline()) timeline.complete(elapsedMs())
            }
        }
    }

    public fun eof() {
        if (!checkDeadline()) return
        try {
            if (streaming) {
                checkNotNull(events).validateTrailingBytes()
                fail(Outcome.Interrupted)
            } else {
                val json = checkNotNull(body).decodeToString(0, received, throwOnInvalidSequence = true)
                body = null
                decode(json)
            }
        } catch (_: CharacterCodingException) {
            fail(Outcome.ProtocolError)
        }
    }

    public fun stop(): Unit = fail(Outcome.Stopped)

    public fun networkFailure(): Unit = fail(Outcome.NetworkError)

    internal fun fail(outcome: Outcome, error: String? = null) {
        timeline.terminate(elapsedMs(), outcome)
        if (error != null && result?.outcome == Outcome.StreamError) errorDetail(error)
        releaseBuffers()
    }

    private fun releaseBuffers() {
        events = null
        body = null
    }
}
