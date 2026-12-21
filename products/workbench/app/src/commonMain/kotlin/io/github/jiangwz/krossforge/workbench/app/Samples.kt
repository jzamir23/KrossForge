package io.github.jiangwz.krossforge.workbench.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeSpacing
import io.github.jiangwz.krossforge.workbench.app.resources.Res
import io.github.jiangwz.krossforge.workbench.app.resources.wb_choose
import io.github.jiangwz.krossforge.workbench.app.resources.wb_chunk
import io.github.jiangwz.krossforge.workbench.app.resources.wb_compare_both
import io.github.jiangwz.krossforge.workbench.app.resources.wb_compare_note
import io.github.jiangwz.krossforge.workbench.app.resources.wb_compare_title
import io.github.jiangwz.krossforge.workbench.app.resources.wb_done
import io.github.jiangwz.krossforge.workbench.app.resources.wb_earlier
import io.github.jiangwz.krossforge.workbench.app.resources.wb_elapsed
import io.github.jiangwz.krossforge.workbench.app.resources.wb_events
import io.github.jiangwz.krossforge.workbench.app.resources.wb_finish
import io.github.jiangwz.krossforge.workbench.app.resources.wb_first
import io.github.jiangwz.krossforge.workbench.app.resources.wb_header
import io.github.jiangwz.krossforge.workbench.app.resources.wb_heartbeat
import io.github.jiangwz.krossforge.workbench.app.resources.wb_history_note
import io.github.jiangwz.krossforge.workbench.app.resources.wb_history_title
import io.github.jiangwz.krossforge.workbench.app.resources.wb_inspect_run
import io.github.jiangwz.krossforge.workbench.app.resources.wb_interrupted
import io.github.jiangwz.krossforge.workbench.app.resources.wb_model
import io.github.jiangwz.krossforge.workbench.app.resources.wb_pause
import io.github.jiangwz.krossforge.workbench.app.resources.wb_play
import io.github.jiangwz.krossforge.workbench.app.resources.wb_playback
import io.github.jiangwz.krossforge.workbench.app.resources.wb_prompt
import io.github.jiangwz.krossforge.workbench.app.resources.wb_response
import io.github.jiangwz.krossforge.workbench.app.resources.wb_resume
import io.github.jiangwz.krossforge.workbench.app.resources.wb_role
import io.github.jiangwz.krossforge.workbench.app.resources.wb_sample
import io.github.jiangwz.krossforge.workbench.app.resources.wb_sample_note
import io.github.jiangwz.krossforge.workbench.app.resources.wb_swap
import io.github.jiangwz.krossforge.workbench.app.resources.wb_usage
import io.github.jiangwz.krossforge.workbench.app.resources.wb_waiting
import io.github.jiangwz.krossforge.workbench.domain.Outcome
import io.github.jiangwz.krossforge.workbench.domain.RunSnapshot
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
internal fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(KrossForgeSpacing.medium), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun PairLayout(first: @Composable () -> Unit, second: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = Arrangement.spacedBy(KrossForgeSpacing.medium)
        if (maxWidth >= 720.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)) {
            Row(horizontalArrangement = gap) {
                Column(Modifier.weight(1f)) { first() }
                Column(Modifier.weight(1f)) { second() }
            }
        } else {
            Column(verticalArrangement = gap) {
                first()
                second()
            }
        }
    }
}

@Composable
private fun Heading(title: String, note: String) {
    Text(title, style = MaterialTheme.typography.headlineMedium)
    Text(note, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// 将时间线位置与样例模型绑定保存，避免导航重入或状态恢复时把旧样例索引误用到另一条样例。
private fun sampleIndexSaver(model: String, lastIndex: Int): Saver<Int, Any> = Saver(
    save = { index -> "$model:$index" },
    restore = { saved ->
        val text = saved as? String
        val separator = text?.lastIndexOf(':') ?: -1
        val savedModel = if (separator >= 0) text?.substring(0, separator) else null
        val savedIndex = if (separator >= 0) text?.substring(separator + 1)?.toIntOrNull() else null
        if (savedModel == model && savedIndex != null && savedIndex in -1..lastIndex) savedIndex else lastIndex
    },
)

@Composable
internal fun Inspector(selected: Int, select: (Int) -> Unit, compare: () -> Unit) {
    val sample = samples[selected]
    val events = sample.events
    val indexSaver = remember(sample.model, events.lastIndex) {
        sampleIndexSaver(sample.model, events.lastIndex)
    }
    var index by rememberSaveable(selected, stateSaver = indexSaver) { mutableStateOf(events.lastIndex) }
    var playing by remember(selected) { mutableStateOf(false) }
    LaunchedEffect(playing, selected) {
        if (playing) {
            while (index < events.lastIndex) {
                val previous = events.getOrNull(index)?.ms ?: 0L
                delay((events[index + 1].ms - previous) * 4)
                index++
            }
            playing = false
        }
    }
    Heading(label(Res.string.wb_sample), label(Res.string.wb_sample_note))
    PairLayout(
        first = {
            Panel(Modifier.fillMaxWidth()) {
                Text(label(Res.string.wb_model), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    samples.forEachIndexed { position, item ->
                        FilterChip(
                            selected = position == selected,
                            onClick = { select(position) },
                            label = { Text(item.model) },
                            modifier = Modifier.testTag("sample-model-${item.model}"),
                        )
                    }
                }
                Text(label(Res.string.wb_prompt), style = MaterialTheme.typography.labelLarge)
                Text(sample.prompt, style = MaterialTheme.typography.titleLarge)
                Text(label(Res.string.wb_response), style = MaterialTheme.typography.labelLarge)
                val output = sample.outputAt(events.getOrNull(index)?.ms ?: 0)
                SelectionContainer {
                    Text(
                        output.ifEmpty { label(Res.string.wb_waiting) },
                        modifier = Modifier.testTag("sample-response"),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val playbackTag = when {
                        playing -> "sample-playback-pause"
                        index == events.lastIndex -> "sample-playback-play"
                        else -> "sample-playback-resume"
                    }
                    Button(
                        onClick = {
                            if (index == events.lastIndex) index = -1
                            playing = !playing
                        },
                        modifier = Modifier.testTag(playbackTag),
                    ) {
                        Text(label(when {
                            playing -> Res.string.wb_pause
                            index == events.lastIndex -> Res.string.wb_play
                            else -> Res.string.wb_resume
                        }))
                    }
                    OutlinedButton(onClick = compare, modifier = Modifier.testTag("sample-compare")) {
                        Text(label(Res.string.wb_compare_both))
                    }
                }
                Text(label(Res.string.wb_playback), style = MaterialTheme.typography.bodySmall)
            }
        },
        second = {
            Timeline(sample, index) { playing = false; index = it }
        },
    )
}

@Composable
private fun Timeline(sample: OfflineSample, index: Int, select: (Int) -> Unit) {
    Panel(Modifier.fillMaxWidth()) {
        Text(label(Res.string.wb_events), style = MaterialTheme.typography.titleLarge)
        Text(label(Res.string.wb_choose), style = MaterialTheme.typography.bodySmall)
        val colors = MaterialTheme.colorScheme
        sample.events.forEachIndexed { position, event ->
            val title = when (event.signal) {
                Signal.Headers -> label(Res.string.wb_header) + " · HTTP 200"
                Signal.Role -> label(Res.string.wb_role)
                Signal.Heartbeat -> label(Res.string.wb_heartbeat)
                Signal.Text -> label(Res.string.wb_chunk) + " · " + event.text
                Signal.Finish -> label(Res.string.wb_finish)
                Signal.Done -> label(Res.string.wb_done)
                Signal.Disconnect -> label(Res.string.wb_interrupted)
            }
            Surface(
                Modifier.fillMaxWidth()
                    .testTag("sample-event-$position")
                    .clickable { select(position) }
                    .semantics { selected = position == index },
                color = if (position == index) colors.primaryContainer else colors.surface,
                shape = MaterialTheme.shapes.medium,
            ) {
                FlowRow(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("${event.ms} ms", fontFamily = FontFamily.Monospace, color = colors.primary)
                    Text(title, color = if (event.signal == Signal.Disconnect) colors.error else colors.onSurface)
                }
            }
        }
    }
}

@Composable
private fun ResultCard(run: RunSnapshot, name: String, action: @Composable () -> Unit = {}) {
    val metrics = run.summary.diagnostics
    val complete = metrics.outcome == Outcome.Completed
    Panel(Modifier.fillMaxWidth()) {
        Text("$name   /   ${run.summary.target.model}", style = MaterialTheme.typography.titleLarge)
        Text(
            label(if (complete) Res.string.wb_done else Res.string.wb_interrupted) + "  ·  HTTP ${metrics.status}",
            color = if (complete) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
        )
        Metric(label(Res.string.wb_header), "${metrics.headersMs} ms")
        Metric(label(Res.string.wb_first), "${metrics.firstTextMs} ms")
        Metric(label(Res.string.wb_elapsed), "${metrics.totalMs} ms")
        Metric(label(Res.string.wb_usage), metrics.usage.total?.toString() ?: "—")
        SelectionContainer { Text(run.output.orEmpty(), style = MaterialTheme.typography.headlineSmall) }
        action()
    }
}

@Composable
private fun Metric(title: String, value: String) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontFamily = FontFamily.Monospace)
    }
}

@Composable
internal fun Comparison() {
    var swapped by rememberSaveable { mutableStateOf(false) }
    val result = remember(swapped) { compareSamples(swapped) }
    val delta = checkNotNull(result.metrics.firstTextMs)
    val faster = if (delta < 0) result.b else result.a
    Heading(label(Res.string.wb_compare_title), label(Res.string.wb_compare_note))
    Text(
        label(Res.string.wb_earlier, faster.summary.target.model, abs(delta).toInt()),
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.primary,
    )
    OutlinedButton(onClick = { swapped = !swapped }, modifier = Modifier.testTag("swap-results")) {
        Text(label(Res.string.wb_swap))
    }
    PairLayout(
        first = { ResultCard(result.a, if (swapped) "B" else "A") },
        second = { ResultCard(result.b, if (swapped) "A" else "B") },
    )
}

@Composable
internal fun SampleHistory(inspect: (Int) -> Unit) {
    Heading(label(Res.string.wb_history_title), label(Res.string.wb_history_note))
    samples.forEachIndexed { index, item ->
        ResultCard(item.snapshot, if (index == 0) "A" else "B") {
            OutlinedButton(
                onClick = { inspect(index) },
                modifier = Modifier.testTag("sample-history-inspect-${item.model}"),
            ) { Text(label(Res.string.wb_inspect_run)) }
        }
    }
}
