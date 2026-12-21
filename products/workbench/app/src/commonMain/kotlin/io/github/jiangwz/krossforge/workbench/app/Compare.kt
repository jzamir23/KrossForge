package io.github.jiangwz.krossforge.workbench.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeSpacing
import io.github.jiangwz.krossforge.workbench.app.resources.Res
import io.github.jiangwz.krossforge.workbench.app.resources.wb_address
import io.github.jiangwz.krossforge.workbench.app.resources.wb_compare_title
import io.github.jiangwz.krossforge.workbench.app.resources.wb_first
import io.github.jiangwz.krossforge.workbench.app.resources.wb_header
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_choose
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_completion
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_delta
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_delta_hint
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_different
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_input
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_missing
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_output
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_same
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_service
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_system
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_unavailable
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_unpin
import io.github.jiangwz.krossforge.workbench.app.resources.wb_inspect
import io.github.jiangwz.krossforge.workbench.app.resources.wb_model
import io.github.jiangwz.krossforge.workbench.app.resources.wb_prompt
import io.github.jiangwz.krossforge.workbench.app.resources.wb_response
import io.github.jiangwz.krossforge.workbench.app.resources.wb_swap
import io.github.jiangwz.krossforge.workbench.app.resources.wb_usage
import io.github.jiangwz.krossforge.workbench.domain.Difference
import io.github.jiangwz.krossforge.workbench.domain.RunComparison
import io.github.jiangwz.krossforge.workbench.domain.RunSnapshot

@Composable
internal fun LiveComparison(
    model: WorkbenchModel,
    state: WorkbenchState,
    inspect: () -> Unit,
    history: () -> Unit,
) {
    val a = state.history.find { it.snapshot.summary.runId == state.a }?.snapshot
    val b = state.history.find { it.snapshot.summary.runId == state.b }?.snapshot
    Text(label(Res.string.wb_compare_title), style = MaterialTheme.typography.headlineMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = history) { Text(label(Res.string.wb_hist_choose)) }
        OutlinedButton(onClick = { model.swap() }, enabled = !state.busy && a != null && b != null) {
            Text(label(Res.string.wb_swap))
        }
        TextButton(onClick = inspect) { Text(label(Res.string.wb_inspect)) }
    }
    if (a == null || b == null) {
        Text(label(Res.string.wb_hist_missing))
        if (a != null) RunSummaryCard("A", a, model, state, inspect)
        if (b != null) RunSummaryCard("B", b, model, state, inspect)
    } else {
        val result = remember(a, b) { RunComparison(a, b) }
        DifferencePanel(result)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 720.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            Column(verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.medium)) {
                ComparisonPair(wide) { side, first ->
                    RunSummaryCard(side, if (first) a else b, model, state, inspect)
                }
                CompareTexts(result, wide)
            }
        }
    }
}

@Composable
private fun ComparisonPair(wide: Boolean, content: @Composable (String, Boolean) -> Unit) {
    if (wide) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.medium)) {
            Column(Modifier.weight(1f)) { content("A", true) }
            Column(Modifier.weight(1f)) { content("B", false) }
        }
    } else {
        content("A", true)
        content("B", false)
    }
}

@Composable
private fun RunSummaryCard(side: String, run: RunSnapshot, model: WorkbenchModel, state: WorkbenchState, inspect: () -> Unit) {
    val summary = run.summary
    Panel(Modifier.fillMaxWidth()) {
        Text("$side  /  ${summary.target.model}", style = MaterialTheme.typography.titleLarge)
        Text(availability(run), color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReuseRun(model, state, run, inspect)
            TextButton(onClick = { model.choose(summary.runId, side == "A") }, enabled = !state.busy) {
                Text(label(Res.string.wb_hist_unpin, side))
            }
        }
        DiagnosticsPanel(summary.diagnostics, summary.options.streaming)
        RunParameters(run)
    }
}

@Composable
private fun DifferencePanel(result: RunComparison) {
    val delta = result.metrics
    Panel(Modifier.fillMaxWidth()) {
        Text("${label(Res.string.wb_hist_delta)}  ·  B − A", style = MaterialTheme.typography.titleLarge)
        DeltaLine(label(Res.string.wb_header), delta.headersMs, " ms")
        DeltaLine(label(Res.string.wb_first), delta.firstTextMs, " ms")
        DeltaLine(label(Res.string.wb_hist_completion), delta.completionMs, " ms")
        DeltaLine(label(Res.string.wb_hist_input), delta.inputTokens)
        DeltaLine(label(Res.string.wb_hist_output), delta.outputTokens)
        DeltaLine(label(Res.string.wb_usage), delta.totalTokens)
        Text(label(Res.string.wb_hist_delta_hint), style = MaterialTheme.typography.bodySmall)
        val fields = listOf(
            label(Res.string.wb_hist_service) to result.service,
            label(Res.string.wb_address) to result.endpoint,
            label(Res.string.wb_model) to result.model,
            label(Res.string.wb_hist_system) to result.system,
            label(Res.string.wb_prompt) to result.user,
            label(Res.string.wb_response) to result.output,
            "stream" to result.streaming,
            "temperature" to result.temperature,
            "max_completion_tokens" to result.maxCompletionTokens,
            "stream_options.include_usage" to result.includeUsage,
        )
        FieldGroup(label(Res.string.wb_hist_different), fields, Difference.Different)
        FieldGroup(label(Res.string.wb_hist_unavailable), fields, Difference.Unavailable)
        FieldGroup(label(Res.string.wb_hist_same), fields, Difference.Same)
    }
}

@Composable
private fun DeltaLine(title: String, delta: Long?, unit: String = "") {
    val value = if (delta == null) "—" else (if (delta > 0) "+" else "") + delta + unit
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun FieldGroup(title: String, fields: List<Pair<String, Difference>>, kind: Difference) {
    val names = fields.filter { it.second == kind }.joinToString(" · ") { it.first }
    if (names.isNotEmpty()) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text(names)
    }
}

@Composable
private fun CompareTexts(result: RunComparison, wide: Boolean) {
    if (result.a.request == null && result.b.request == null) return
    // 每份原文的位置随记录移动。状态留在宽窄布局与正文切换分支外，保存时只有列表位置。
    val scrolls = listOf(result.a, result.b).map { run ->
        key(run.summary.runId) { rememberLazyListState() }
    }
    var showA by rememberSaveable { mutableStateOf(true) }
    if (!wide) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(showA, { showA = true }, { Text("A · ${label(Res.string.wb_response)}") })
            FilterChip(!showA, { showA = false }, { Text("B · ${label(Res.string.wb_response)}") })
        }
    }
    ComparisonPair(wide) { side, first ->
        if (wide || first == showA) {
            val run = if (first) result.a else result.b
            Panel(Modifier.fillMaxWidth()) {
                Text("$side  /  ${run.summary.target.model}", style = MaterialTheme.typography.titleMedium)
                if (run.request == null) {
                    Text(availability(run))
                } else {
                    RunTexts(run, scrolls[if (first) 0 else 1])
                }
            }
        }
    }
}
