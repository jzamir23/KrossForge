package io.github.jiangwz.krossforge.workbench.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.unit.dp
import io.github.jiangwz.krossforge.workbench.app.resources.Res
import io.github.jiangwz.krossforge.workbench.app.resources.wb_cancel
import io.github.jiangwz.krossforge.workbench.app.resources.wb_compare
import io.github.jiangwz.krossforge.workbench.app.resources.wb_done
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_all
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_clear
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_confirm_clear
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_confirm_delete
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_details
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_empty
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_filtered
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_less
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_note
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_other
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_pin_a
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_pin_b
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_session
import io.github.jiangwz.krossforge.workbench.app.resources.wb_history
import io.github.jiangwz.krossforge.workbench.app.resources.wb_refresh
import io.github.jiangwz.krossforge.workbench.app.resources.wb_remove
import io.github.jiangwz.krossforge.workbench.domain.HistoryItem
import io.github.jiangwz.krossforge.workbench.domain.Outcome
import org.jetbrains.compose.resources.StringResource
import kotlin.time.Instant

private enum class HistoryFilter(val title: StringResource) {
    All(Res.string.wb_hist_all),
    Completed(Res.string.wb_done),
    Other(Res.string.wb_hist_other),
    Reusable(Res.string.wb_hist_session),
    ;

    fun matches(item: HistoryItem): Boolean = when (this) {
        All -> true
        Completed -> item.snapshot.summary.diagnostics.outcome == Outcome.Completed
        Other -> item.snapshot.summary.diagnostics.outcome != Outcome.Completed
        Reusable -> item.snapshot.request != null
    }
}

@Composable
internal fun LiveHistory(
    model: WorkbenchModel,
    state: WorkbenchState,
    inspect: () -> Unit,
    compare: () -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf(HistoryFilter.All.name) }
    val shown = state.history.filter(HistoryFilter.valueOf(filter)::matches)
    Text(label(Res.string.wb_history), style = MaterialTheme.typography.headlineMedium)
    Text(label(Res.string.wb_hist_note), color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        HistoryFilter.entries.forEach { option ->
            FilterChip(filter == option.name, onClick = { filter = option.name }, label = { Text(label(option.title)) })
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = compare, enabled = state.a != null || state.b != null) { Text(label(Res.string.wb_compare)) }
        OutlinedButton(onClick = { model.refresh() }, enabled = !state.busy) { Text(label(Res.string.wb_refresh)) }
        // 清空推进历史代际，即使列表为空也要允许用户阻止当前请求写入历史。
        DeleteHistory(enabled = !state.busy && (state.running || state.history.isNotEmpty()), all = true) {
            model.clearHistory()
        }
    }
    if (shown.isEmpty() && !state.busy) {
        Text(label(if (state.history.isEmpty()) Res.string.wb_hist_empty else Res.string.wb_hist_filtered))
    }
    shown.forEach { item ->
        key(item.snapshot.summary.runId) { HistoryCard(model, state, item, inspect, compare) }
    }
}

@Composable
private fun HistoryCard(
    model: WorkbenchModel,
    state: WorkbenchState,
    item: HistoryItem,
    inspect: () -> Unit,
    compare: () -> Unit,
) {
    val run = item.snapshot
    val summary = run.summary
    val id = summary.runId
    val result = summary.diagnostics
    var expanded by rememberSaveable { mutableStateOf(false) }
    Panel(Modifier.fillMaxWidth()) {
        Text(summary.target.model, style = MaterialTheme.typography.titleLarge)
        Text("${Instant.fromEpochMilliseconds(item.timeMs)} · ${availability(run)}", style = MaterialTheme.typography.bodySmall)
        Text(
            "${outcomeLabel(result.outcome)} · HTTP ${result.status ?: "—"} · ${result.totalMs} ms",
            color = if (result.outcome == Outcome.Completed) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(state.a == id, { model.choose(id, true) }, { Text(label(Res.string.wb_hist_pin_a)) }, enabled = !state.busy)
            FilterChip(state.b == id, { model.choose(id, false) }, { Text(label(Res.string.wb_hist_pin_b)) }, enabled = !state.busy)
            if (state.a == id || state.b == id) {
                TextButton(onClick = compare) { Text(label(Res.string.wb_compare)) }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { expanded = !expanded }) {
                Text(label(if (expanded) Res.string.wb_hist_less else Res.string.wb_hist_details))
            }
            ReuseRun(model, state, run, inspect)
            DeleteHistory(enabled = !state.busy, all = false) { model.deleteRun(id) }
        }
        if (expanded) {
            RunParameters(run)
            DiagnosticsPanel(result, summary.options.streaming)
            RunTexts(run)
        }
    }
}

@Composable
private fun DeleteHistory(enabled: Boolean, all: Boolean, delete: () -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    val action = label(if (all) Res.string.wb_hist_clear else Res.string.wb_remove)
    TextButton(onClick = { confirming = true }, enabled = enabled) { Text(action) }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(action) },
            text = { Text(label(if (all) Res.string.wb_hist_confirm_clear else Res.string.wb_hist_confirm_delete)) },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    delete()
                }, enabled = enabled) { Text(action, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text(label(Res.string.wb_cancel)) }
            },
        )
    }
}
