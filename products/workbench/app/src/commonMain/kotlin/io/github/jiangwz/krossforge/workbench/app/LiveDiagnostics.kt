package io.github.jiangwz.krossforge.workbench.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.unit.dp
import io.github.jiangwz.krossforge.workbench.app.resources.Res
import io.github.jiangwz.krossforge.workbench.app.resources.wb_done
import io.github.jiangwz.krossforge.workbench.app.resources.wb_elapsed
import io.github.jiangwz.krossforge.workbench.app.resources.wb_first
import io.github.jiangwz.krossforge.workbench.app.resources.wb_header
import io.github.jiangwz.krossforge.workbench.app.resources.wb_interrupted
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_absent
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_auth_hint
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_blocked
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_body
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_busy
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_copied
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_copy
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_copy_failed
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_empty
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_filtered
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_finish
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_first_hint
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_forbidden
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_headers
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_http_error
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_http_hint
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_incomplete
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_input
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_input_hint
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_invalid
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_limit_hint
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_na
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_network
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_network_hint
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_not_sent
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_output
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_param
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_present
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_protocol
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_protocol_hint
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_rate
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_receiving
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_refusal
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_reload
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_server
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_size
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_size_hint
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_stage
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_stop_hint
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_stopped
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_stream_error
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_stream_hint
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_tail
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_timeout_first
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_timeout_headers
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_timeout_idle
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_timeout_tail
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_timeout_total
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_tools
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_total_hint
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_truncated
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_wait
import io.github.jiangwz.krossforge.workbench.app.resources.wb_usage
import io.github.jiangwz.krossforge.workbench.app.resources.wb_waiting
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.Diagnostics
import io.github.jiangwz.krossforge.workbench.domain.FinishReason
import io.github.jiangwz.krossforge.workbench.domain.NotSent
import io.github.jiangwz.krossforge.workbench.domain.Outcome
import io.github.jiangwz.krossforge.workbench.domain.RejectedParameter
import io.github.jiangwz.krossforge.workbench.domain.ResponseStage
import io.github.jiangwz.krossforge.workbench.domain.TokenUsage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal expect fun summaryClip(text: String): ClipEntry

// 剪贴板只接收领域枚举及数字字段。不接受请求快照、原始错误、参数名及重试信息。
internal fun diagnosticText(diagnostics: Diagnostics, streaming: Boolean): String = with(diagnostics) {
    listOf(
        "stream=$streaming", "stage=$stage", "http=${status ?: "—"}", "outcome=$outcome",
        "finish=${finishReason ?: "—"}", "headersMs=${headersMs ?: "—"}",
        "firstTextMs=${if (streaming) firstTextMs ?: "—" else "N/A"}", "totalMs=$totalMs",
        "inputTokens=${usage.input ?: "—"}", "outputTokens=${usage.output ?: "—"}", "totalTokens=${usage.total ?: "—"}",
    ).joinToString("\n")
}

@Composable
private fun CopyDiagnostics(diagnostics: Diagnostics, streaming: Boolean) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var notice by remember(diagnostics, streaming) { mutableStateOf<Boolean?>(null) }
    FlowRow {
        OutlinedButton(onClick = {
            scope.launch {
                notice = runCatching {
                    clipboard.setClipEntry(summaryClip(diagnosticText(diagnostics, streaming)))
                }.onFailure {
                    if (it is CancellationException || it is Error) throw it
                }.isSuccess
            }
        }) { Text(label(Res.string.wb_live_copy)) }
        notice?.let { Text(label(if (it) Res.string.wb_live_copied else Res.string.wb_live_copy_failed)) }
    }
}

@Composable
internal fun DiagnosticsPanel(diagnostics: Diagnostics, streaming: Boolean) {
    val first = when {
        !streaming -> label(Res.string.wb_live_na)
        !diagnostics.hasText -> label(Res.string.wb_live_absent)
        else -> diagnostics.firstTextMs.ms()
    }
    Panel(Modifier.fillMaxWidth()) {
        val complete = diagnostics.outcome == Outcome.Completed
        Text(
            outcomeLabel(diagnostics.outcome) + "  ·  HTTP ${diagnostics.status ?: "—"}",
            style = MaterialTheme.typography.titleMedium,
            color = if (complete) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
        )
        Text(label(Res.string.wb_live_stage) + " · " + stageLabel(diagnostics.stage))
        Text(label(if (diagnostics.hasText) Res.string.wb_live_present else Res.string.wb_live_absent))
        if (!complete && diagnostics.hasText) Text(label(Res.string.wb_live_incomplete), color = MaterialTheme.colorScheme.error)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(label(Res.string.wb_header) + " · " + diagnostics.headersMs.ms())
            Text(label(Res.string.wb_first) + " · " + first)
            Text(label(Res.string.wb_elapsed) + " · " + diagnostics.totalMs.ms())
        }
        FinishAndUsage(diagnostics.finishReason, diagnostics.usage)
        hint(diagnostics)?.let { Text(label(it)) }
        CopyDiagnostics(diagnostics, streaming)
    }
}

private fun Long?.ms() = this?.let { "$it ms" } ?: "—"

@Composable
internal fun FinishAndUsage(finish: FinishReason?, usage: TokenUsage) {
    val reason = when (finish) {
        FinishReason.Stop -> "stop"
        FinishReason.Length -> "length"
        FinishReason.Filtered -> "content_filter"
        FinishReason.Tools -> "tool_calls"
        FinishReason.Unknown -> "unknown"
        null -> "—"
    }
    Text(label(Res.string.wb_live_finish) + " · " + reason)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(label(Res.string.wb_live_input) + " · ${usage.input ?: "—"}")
        Text(label(Res.string.wb_live_output) + " · ${usage.output ?: "—"}")
        Text(label(Res.string.wb_usage) + " · ${usage.total ?: "—"}")
    }
}

@Composable
internal fun stageLabel(stage: ResponseStage): String = label(when (stage) {
    ResponseStage.Headers -> Res.string.wb_live_headers
    ResponseStage.FirstText -> Res.string.wb_waiting
    ResponseStage.Receiving -> Res.string.wb_live_receiving
    ResponseStage.Tail -> Res.string.wb_live_tail
    ResponseStage.Body -> Res.string.wb_live_body
})

private val outcomeKeys = mapOf(
    Outcome.Completed to Res.string.wb_done,
    Outcome.Empty to Res.string.wb_live_empty,
    Outcome.Truncated to Res.string.wb_live_truncated,
    Outcome.Filtered to Res.string.wb_live_filtered,
    Outcome.Refusal to Res.string.wb_live_refusal,
    Outcome.UnsupportedTools to Res.string.wb_live_tools,
    Outcome.Interrupted to Res.string.wb_interrupted,
    Outcome.Stopped to Res.string.wb_live_stopped,
    Outcome.ProtocolError to Res.string.wb_live_protocol,
    Outcome.StreamError to Res.string.wb_live_stream_error,
    Outcome.HttpError to Res.string.wb_live_http_error,
    Outcome.NetworkError to Res.string.wb_live_network,
    Outcome.SizeLimit to Res.string.wb_live_size,
    Outcome.HeadersTimeout to Res.string.wb_live_timeout_headers,
    Outcome.FirstTextTimeout to Res.string.wb_live_timeout_first,
    Outcome.IdleTimeout to Res.string.wb_live_timeout_idle,
    Outcome.TailTimeout to Res.string.wb_live_timeout_tail,
    Outcome.TotalTimeout to Res.string.wb_live_timeout_total,
)

@Composable
internal fun outcomeLabel(outcome: Outcome): String = label(outcomeKeys.getValue(outcome))

private fun hint(data: Diagnostics) = when (data.outcome) {
    Outcome.Completed -> null
    Outcome.HttpError -> httpHint(data.status)
    Outcome.Stopped -> Res.string.wb_live_stop_hint
    Outcome.HeadersTimeout, Outcome.NetworkError -> Res.string.wb_live_network_hint
    Outcome.FirstTextTimeout -> Res.string.wb_live_first_hint
    Outcome.IdleTimeout, Outcome.TailTimeout, Outcome.Interrupted, Outcome.StreamError -> Res.string.wb_live_stream_hint
    Outcome.TotalTimeout -> Res.string.wb_live_total_hint
    Outcome.Empty, Outcome.ProtocolError, Outcome.UnsupportedTools -> Res.string.wb_live_protocol_hint
    Outcome.Refusal, Outcome.Filtered -> Res.string.wb_live_input_hint
    Outcome.Truncated -> Res.string.wb_live_limit_hint
    Outcome.SizeLimit -> Res.string.wb_live_size_hint
}

private fun httpHint(status: Int?) = when (status ?: 0) {
    401 -> Res.string.wb_live_auth_hint
    403 -> Res.string.wb_live_forbidden
    429 -> Res.string.wb_live_rate
    in 500..599 -> Res.string.wb_live_server
    else -> Res.string.wb_live_http_hint
}

@Composable
internal fun AttemptDetails(attempt: ChatResult.Attempt) {
    val option = when (attempt.rejectedParameter) {
        RejectedParameter.Temperature -> "temperature"
        RejectedParameter.MaxCompletionTokens -> "max_completion_tokens"
        RejectedParameter.IncludeUsage -> "stream_options.include_usage"
        null -> null
    }
    if (option != null) Text(label(Res.string.wb_live_param, option))
    val seconds = attempt.retryAfterSeconds
    if (attempt.diagnostics.status == 429 && seconds != null && seconds in 0..86400) {
        Text(label(Res.string.wb_live_wait, seconds))
    }
}

@Composable
internal fun Rejection(reason: NotSent) {
    Text(label(Res.string.wb_live_not_sent), color = MaterialTheme.colorScheme.error)
    Text(label(when (reason) {
        NotSent.InvalidInput -> Res.string.wb_live_invalid
        NotSent.InvalidCredential -> Res.string.wb_live_blocked
        NotSent.Busy -> Res.string.wb_live_busy
        NotSent.Stopped -> Res.string.wb_live_stopped
        NotSent.StaleTarget, NotSent.ConfirmationRequired, NotSent.Closed, NotSent.InvalidAddress -> Res.string.wb_live_reload
    }))
}
