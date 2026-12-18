package io.github.jiangwz.krossforge.terminal.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeLazyListScrollbar
import io.github.jiangwz.krossforge.terminal.app.resources.Res
import io.github.jiangwz.krossforge.terminal.app.resources.availability
import io.github.jiangwz.krossforge.terminal.app.resources.average
import io.github.jiangwz.krossforge.terminal.app.resources.back
import io.github.jiangwz.krossforge.terminal.app.resources.clear_history
import io.github.jiangwz.krossforge.terminal.app.resources.copy_summary
import io.github.jiangwz.krossforge.terminal.app.resources.delete_target
import io.github.jiangwz.krossforge.terminal.app.resources.delete_warning
import io.github.jiangwz.krossforge.terminal.app.resources.details
import io.github.jiangwz.krossforge.terminal.app.resources.edit_target
import io.github.jiangwz.krossforge.terminal.app.resources.failures
import io.github.jiangwz.krossforge.terminal.app.resources.history
import io.github.jiangwz.krossforge.terminal.app.resources.last_error
import io.github.jiangwz.krossforge.terminal.app.resources.network_error
import io.github.jiangwz.krossforge.terminal.app.resources.offline_hint
import io.github.jiangwz.krossforge.terminal.app.resources.opaque
import io.github.jiangwz.krossforge.terminal.app.resources.timed_out
import io.github.jiangwz.krossforge.terminal.app.resources.unchecked
import io.github.jiangwz.krossforge.terminal.domain.HostNetworkState
import io.github.jiangwz.krossforge.terminal.domain.HostNetworkStatus
import kotlinx.coroutines.launch

@Composable
internal fun Details(
    model: TerminalScopeViewModel,
    target: Target,
    host: HostNetworkState?,
    web: Boolean,
    back: () -> Unit,
    edit: () -> Unit,
) {
    val id = target.endpoint.id
    val scope = rememberCoroutineScope()
    var deleting by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    Box(Modifier.widthIn(max = 820.dp).fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.matchParentSize().testTag("terminal-detail-list"),
            contentPadding = PaddingValues(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(back) { Text("‹  " + label(Res.string.back)) }
                    TextButton(edit) { Text(label(Res.string.edit_target)) }
                }
                Text(target.endpoint.name, style = MaterialTheme.typography.headlineMedium)
                Text(target.endpoint.url.substringBefore('?'), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (target.endpoint.notes.isNotBlank()) Text(target.endpoint.notes)
            }
            item { SummaryPanel(target, host, web) }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ProbeButton(model, target.endpoint)
                    CopySummary(model, target)
                    TextButton({ deleting = true }, Modifier.testTag("delete-target"), enabled = !model.busy) {
                        Text(label(Res.string.delete_target), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            item {
                FlowRow(
                    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(label(Res.string.history), style = MaterialTheme.typography.titleMedium)
                    TextButton({ clearing = true }, enabled = target.history.isNotEmpty() && !model.busy) {
                        Text(label(Res.string.clear_history))
                    }
                }
                if (target.history.isEmpty()) Text(label(Res.string.unchecked))
            }
            items(target.history) { record ->
                HorizontalDivider()
                FlowRow(
                    Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(timestamp(record.checkedAtMillis), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(record.description(), Modifier.testTag("history-record"), fontWeight = FontWeight.Medium)
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
        KrossForgeLazyListScrollbar(
            listState = listState,
            modifier = Modifier.matchParentSize(),
        )
    }
    if (deleting) {
        Confirmation(label(Res.string.delete_warning), { deleting = false }) {
            deleting = false
            scope.launch { if (model.delete(id)) back() }
        }
    }
    if (clearing) {
        Confirmation(label(Res.string.clear_history), { clearing = false }) {
            clearing = false
            scope.launch { model.clearHistory(id) }
        }
    }
}

@Composable
private fun SummaryPanel(target: Target, host: HostNetworkState?, web: Boolean) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(label(Res.string.details), style = MaterialTheme.typography.titleLarge)
            FlowRow(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Metric(label(Res.string.availability), target.summary.availabilityText())
                Metric(label(Res.string.average), target.summary.latencyText())
                Metric(label(Res.string.failures), target.summary.consecutiveFailures.toString())
            }
            target.error?.let { error ->
                HorizontalDivider()
                Text("${label(Res.string.last_error)} · ${timestamp(error.checkedAtMillis)}")
                val reason = when (error.failure(host?.status ?: HostNetworkStatus.Unknown, web)) {
                    Failure.Timeout -> label(Res.string.timed_out)
                    Failure.Network -> label(Res.string.network_error)
                    Failure.Offline -> label(Res.string.offline_hint)
                    Failure.Opaque -> label(Res.string.opaque)
                    Failure.Authentication, Failure.Server, Failure.Other -> error.description()
                }
                Text(reason, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun Metric(title: String, value: String) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun CopySummary(model: TerminalScopeViewModel, target: Target) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    OutlinedButton({
        scope.launch {
            val copied = attempt { clipboard.setClipEntry(summaryClip(target.diagnostic())) }
            model.notices.post(if (copied != null) Notice.Copied else Notice.Error)
        }
    }) { Text(label(Res.string.copy_summary)) }
}

internal expect fun summaryClip(text: String): ClipEntry
