package io.github.jiangwz.krossforge.workbench.domain

/** 跨启动仍可核对的字段，不包含地址、原文或密钥。 */
public class RunSummary(
    public val runId: String,
    public val target: TargetVersion,
    public val options: ChatOptions,
    public val diagnostics: Diagnostics,
)

/** 仅在会话内保留原始请求与输出。淘汰时仅保留 summary。 */
public class RunSnapshot private constructor(
    public val summary: RunSummary,
    public val request: ChatRequest?,
    public val output: String?,
) {
    public constructor(summary: RunSummary) : this(summary, null, null)

    public constructor(request: ChatRequest, result: ChatResult.Attempt, output: String) : this(
        RunSummary(
            request.runId,
            TargetVersion(request.target.providerId, request.target.targetVersion, request.model),
            request.options,
            result.diagnostics,
        ),
        request,
        output,
    )
}

public enum class Difference { Same, Different, Unavailable }

/** 保留两侧原值，交换顺序只重新计算差值。 */
public class RunComparison(public val a: RunSnapshot, public val b: RunSnapshot) {
    private val left = a.summary
    private val right = b.summary

    public val service: Difference = compare(left.target.providerId, right.target.providerId)
    public val model: Difference = compare(left.target.model, right.target.model)
    public val endpoint: Difference = original { it.target.endpoint }
    public val system: Difference = original { it.system }
    public val user: Difference = original { it.user }
    public val output: Difference = if (a.output == null || b.output == null) Difference.Unavailable else compare(a.output, b.output)
    public val streaming: Difference = compare(left.options.streaming, right.options.streaming)
    public val temperature: Difference = compare(left.options.temperature, right.options.temperature)
    public val maxCompletionTokens: Difference = compare(left.options.maxCompletionTokens, right.options.maxCompletionTokens)
    public val includeUsage: Difference = compare(left.options.includeUsage, right.options.includeUsage)

    public val metrics: MetricDifference = compareMetrics(
        left.diagnostics,
        right.diagnostics,
        left.target,
        right.target.takeUnless { endpoint == Difference.Different },
    ).let { delta ->
        if (left.options.streaming && right.options.streaming) delta else delta.copy(firstTextMs = null)
    }

    private fun original(field: (ChatRequest) -> String?): Difference =
        if (a.request == null || b.request == null) Difference.Unavailable else compare(field(a.request), field(b.request))
}

private fun <T> compare(a: T, b: T): Difference = if (a == b) Difference.Same else Difference.Different
