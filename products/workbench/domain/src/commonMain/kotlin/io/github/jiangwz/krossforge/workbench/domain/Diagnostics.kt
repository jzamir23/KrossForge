package io.github.jiangwz.krossforge.workbench.domain

public enum class ResponseStage { Headers, FirstText, Receiving, Tail, Body }

public enum class FinishReason { Stop, Length, Filtered, Tools, Unknown }

public enum class Outcome {
    Completed, Empty, Truncated, Filtered, Refusal, UnsupportedTools,
    Interrupted, Stopped, ProtocolError, StreamError, HttpError, NetworkError, SizeLimit,
    HeadersTimeout, FirstTextTimeout, IdleTimeout, TailTimeout, TotalTimeout,
}

public data class TokenUsage(
    val input: Long? = null,
    val output: Long? = null,
    val total: Long? = null,
)

public data class Diagnostics(
    val outcome: Outcome,
    val stage: ResponseStage,
    val status: Int?,
    val headersMs: Long?,
    val firstTextMs: Long?,
    val totalMs: Long,
    val finishReason: FinishReason?,
    val usage: TokenUsage,
    val hasText: Boolean,
)

public data class TargetVersion(val providerId: String, val version: Long, val model: String)

public data class MetricDifference(
    val headersMs: Long?,
    val firstTextMs: Long?,
    val completionMs: Long?,
    val inputTokens: Long?,
    val outputTokens: Long?,
    val totalTokens: Long?,
)

/** 仅比较实际调用。缺失目标快照时不推断用量是否可比。 */
public fun compareMetrics(
    a: Diagnostics,
    b: Diagnostics,
    targetA: TargetVersion?,
    targetB: TargetVersion?,
): MetricDifference {
    val completed = a.outcome == Outcome.Completed && b.outcome == Outcome.Completed
    val sameTarget = targetA != null && targetA == targetB
    return MetricDifference(
        difference(a.headersMs, b.headersMs),
        difference(a.firstTextMs, b.firstTextMs),
        if (completed) b.totalMs - a.totalMs else null,
        if (sameTarget) difference(a.usage.input, b.usage.input) else null,
        if (sameTarget) difference(a.usage.output, b.usage.output) else null,
        if (sameTarget) difference(a.usage.total, b.usage.total) else null,
    )
}

private fun difference(a: Long?, b: Long?) = if (a != null && b != null) b - a else null
