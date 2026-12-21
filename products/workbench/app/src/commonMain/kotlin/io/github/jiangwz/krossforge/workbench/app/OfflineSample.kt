package io.github.jiangwz.krossforge.workbench.app

import io.github.jiangwz.krossforge.workbench.domain.ChatOptions
import io.github.jiangwz.krossforge.workbench.domain.ChatRequest
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.ChatTarget
import io.github.jiangwz.krossforge.workbench.domain.FinishReason
import io.github.jiangwz.krossforge.workbench.domain.Outcome
import io.github.jiangwz.krossforge.workbench.domain.ResponseTimeline
import io.github.jiangwz.krossforge.workbench.domain.RunComparison
import io.github.jiangwz.krossforge.workbench.domain.RunSnapshot
import io.github.jiangwz.krossforge.workbench.domain.TokenUsage

internal enum class Signal { Headers, Role, Heartbeat, Text, Finish, Done, Disconnect }
internal data class SampleEvent(val ms: Long, val signal: Signal, val text: String = "")

// 使用真实计时与对比规则，但不持有仓库、凭据或传输对象。样例 ID 不可用作真实运行 UUID。
internal class OfflineSample(val model: String, val events: List<SampleEvent>) {
    val metrics = ResponseTimeline(streaming = true).apply {
        for ((ms, signal) in events) {
            when (signal) {
                Signal.Headers -> headers(ms, 200)
                Signal.Role, Signal.Heartbeat -> active(ms)
                Signal.Text -> text(ms)
                Signal.Finish -> metadata(ms, FinishReason.Stop, TokenUsage(total = 12), false, false)
                Signal.Done -> complete(ms)
                Signal.Disconnect -> terminate(ms, Outcome.Interrupted)
            }
        }
    }.let { checkNotNull(it.result) }

    fun outputAt(ms: Long) = events.takeWhile { it.ms <= ms }.joinToString("") { it.text }

    private val target = ChatTarget("sample", 1, 1, 0, "https://sample.invalid/chat", false)
    val prompt = "只输出：你好"
    val snapshot = RunSnapshot(
        ChatRequest(model, target, model, prompt, ChatOptions(streaming = true, includeUsage = true)),
        ChatResult.Attempt(metrics),
        outputAt(metrics.totalMs),
    )
}

internal val samples = listOf(
    OfflineSample(
        "model-a",
        listOf(
            SampleEvent(100, Signal.Headers),
            SampleEvent(150, Signal.Role),
            SampleEvent(300, Signal.Text, "你"),
            SampleEvent(420, Signal.Text, "好"),
            SampleEvent(500, Signal.Finish),
            SampleEvent(600, Signal.Done),
        ),
    ),
    OfflineSample(
        "model-b",
        listOf(
            SampleEvent(80, Signal.Headers),
            SampleEvent(100, Signal.Heartbeat),
            SampleEvent(200, Signal.Text, "你"),
            SampleEvent(450, Signal.Disconnect),
        ),
    ),
)

internal fun compareSamples(swapped: Boolean): RunComparison {
    val (first, second) = samples
    return if (swapped) RunComparison(second.snapshot, first.snapshot) else RunComparison(first.snapshot, second.snapshot)
}
