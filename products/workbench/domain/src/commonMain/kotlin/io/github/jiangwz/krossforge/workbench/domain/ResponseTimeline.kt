package io.github.jiangwz.krossforge.workbench.domain

public const val ChatTotalMs: Long = 180_000L
private const val StreamWaitMs = 45_000L
private const val TailMs = 10_000L

/** 一个请求由一个所有者串行推进。所有时间均为从发起 HTTP 开始的单调经过时间。 */
public class ResponseTimeline(private val streaming: Boolean) {
    private var stage = ResponseStage.Headers
    private var stageDeadline = if (streaming) StreamWaitMs else ChatTotalMs
    private var status: Int? = null
    private var headersMs: Long? = null
    private var firstMs: Long? = null
    private var finish: FinishReason? = null
    private var usage = TokenUsage()
    private var refused = false
    private var tools = false
    private var hasText = false
    private var lastMs = 0L

    public var result: Diagnostics? = null
        private set

    public val deadlineMs: Long?
        get() = if (result == null) minOf(stageDeadline, ChatTotalMs) else null

    /** 事件与外部定时器共用此判断。终态后的迟到事件直接丢弃。 */
    public fun active(nowMs: Long): Boolean {
        if (result != null) return false
        require(nowMs >= lastMs)
        lastMs = nowMs
        when {
            nowMs >= ChatTotalMs -> end(Outcome.TotalTimeout)
            nowMs >= stageDeadline -> end(stage.timeout())
        }
        return result == null
    }

    public fun headers(nowMs: Long, code: Int) {
        if (!active(nowMs)) return
        check(stage == ResponseStage.Headers)
        if (code !in 100..599) {
            end(Outcome.NetworkError)
            return
        }
        status = code
        headersMs = nowMs
        when {
            code != 200 -> end(Outcome.HttpError)
            streaming -> {
                stage = ResponseStage.FirstText
                stageDeadline = nowMs + StreamWaitMs
            }
            else -> stage = ResponseStage.Body
        }
    }

    /** 正文先于同一事件的结束原因处理。返回 false 时不可追加。 */
    public fun text(nowMs: Long): Boolean {
        if (!active(nowMs)) return false
        check(stage != ResponseStage.Headers)
        if (stage == ResponseStage.Tail) {
            end(Outcome.ProtocolError)
            return false
        }
        hasText = true
        if (streaming) {
            if (firstMs == null) firstMs = nowMs
            stage = ResponseStage.Receiving
            stageDeadline = nowMs + StreamWaitMs
        }
        return true
    }

    public fun metadata(
        nowMs: Long,
        reason: FinishReason?,
        tokens: TokenUsage?,
        refusal: Boolean,
        toolCall: Boolean,
    ) {
        if (!active(nowMs)) return
        check(stage != ResponseStage.Headers)
        if (finish != null && reason != null && reason != finish) {
            end(Outcome.ProtocolError)
            return
        }
        refused = refused || refusal
        tools = tools || toolCall
        if (reason != null && finish == null) {
            finish = reason
            if (streaming) {
                stage = ResponseStage.Tail
                stageDeadline = nowMs + TailMs
            }
        }
        if (tokens != null) {
            usage = TokenUsage(tokens.input ?: usage.input, tokens.output ?: usage.output, tokens.total ?: usage.total)
        }
    }

    public fun complete(nowMs: Long) {
        if (!active(nowMs)) return
        val outcome = when {
            refused -> Outcome.Refusal
            tools || finish == FinishReason.Tools -> Outcome.UnsupportedTools
            finish == FinishReason.Filtered -> Outcome.Filtered
            finish == FinishReason.Length -> Outcome.Truncated
            finish != FinishReason.Stop -> Outcome.ProtocolError
            hasText -> Outcome.Completed
            else -> Outcome.Empty
        }
        end(outcome)
    }

    public fun terminate(nowMs: Long, outcome: Outcome) {
        if (active(nowMs)) end(outcome)
    }

    private fun end(outcome: Outcome) {
        result = Diagnostics(outcome, stage, status, headersMs, firstMs, lastMs, finish, usage, hasText)
    }
}

private fun ResponseStage.timeout(): Outcome = when (this) {
    ResponseStage.Headers -> Outcome.HeadersTimeout
    ResponseStage.FirstText -> Outcome.FirstTextTimeout
    ResponseStage.Receiving -> Outcome.IdleTimeout
    ResponseStage.Tail -> Outcome.TailTimeout
    ResponseStage.Body -> Outcome.TotalTimeout
}
