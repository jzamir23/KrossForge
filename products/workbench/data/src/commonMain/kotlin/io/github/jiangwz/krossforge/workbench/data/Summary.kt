package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.workbench.domain.ChatOptions
import io.github.jiangwz.krossforge.workbench.domain.Diagnostics
import io.github.jiangwz.krossforge.workbench.domain.FinishReason
import io.github.jiangwz.krossforge.workbench.domain.Outcome
import io.github.jiangwz.krossforge.workbench.domain.ResponseStage
import io.github.jiangwz.krossforge.workbench.domain.RunSummary
import io.github.jiangwz.krossforge.workbench.domain.TargetVersion
import io.github.jiangwz.krossforge.workbench.domain.TokenUsage
import kotlinx.serialization.Serializable

/** 跨端共用严格字段白名单，不接受原始响应、服务地址或任意错误字符串。 */
@Serializable
internal data class Summary(val id: String, val provider: String, val completed: Long, val details: Details) {
    fun validate(entry: Entry?) {
        checkStored(id.isId() && completed >= 0 && entry != null)
        checkStored(details.version in 1..checkNotNull(entry).config.version && details.model.isLabel(256))
        details.validate()
    }

    fun decode() = RunSummary(id, TargetVersion(provider, details.version, details.model), details.options(), details.metrics.decode())
}

@Serializable
internal data class Details(
    val version: Long,
    val model: String,
    val streaming: Boolean,
    val temperature: Double?,
    val limit: Int?,
    val includeUsage: Boolean,
    val metrics: Metrics,
) {
    fun options() = ChatOptions(streaming, temperature, limit, includeUsage)

    fun validate() {
        checkStored(temperature == null || temperature in 0.0..2.0)
        checkStored((limit ?: 1) > 0 && (streaming || !includeUsage))
        metrics.validate()
    }

    override fun toString() = "Details(***)"
}

@Serializable
internal data class Metrics(
    val outcome: Outcome,
    val stage: ResponseStage,
    val status: Int?,
    val headers: Long?,
    val first: Long?,
    val total: Long,
    val finish: FinishReason?,
    val input: Long?,
    val output: Long?,
    val tokens: Long?,
    val text: Boolean,
) {
    fun decode() = Diagnostics(outcome, stage, status, headers, first, total, finish, TokenUsage(input, output, tokens), text)

    fun validate() {
        checkStored(status == null || status in 100..599)
        checkStored(listOfNotNull(headers, first, total, input, output, tokens).all { it >= 0 })
    }
}

internal fun RunSummary.encode(time: Long): Summary {
    val metrics = with(diagnostics) {
        Metrics(
            outcome, stage, status, headersMs, firstTextMs, totalMs, finishReason,
            usage.input, usage.output, usage.total, hasText,
        )
    }
    val details = with(options) {
        Details(target.version, target.model, streaming, temperature, maxCompletionTokens, includeUsage, metrics)
    }
    return Summary(runId, target.providerId, time, details)
}
