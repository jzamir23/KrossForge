package io.github.jiangwz.krossforge.workbench.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeLazyListScrollbar
import io.github.jiangwz.krossforge.workbench.app.resources.Res
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_editor
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_history
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_latest
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_retry
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_unsaved
import io.github.jiangwz.krossforge.workbench.app.resources.wb_preparing
import io.github.jiangwz.krossforge.workbench.app.resources.wb_response
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.ResponseStage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

@Composable
internal fun LiveResult(
    model: WorkbenchModel,
    state: WorkbenchState,
    run: LiveRun,
    openHistory: () -> Unit,
    edit: (() -> Unit)?,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // 整页滚动时没有可供按比例分配的高度，限制输出视口，避免把操作栏推得过远。
        val bodyHeight = if (constraints.hasBoundedHeight) (maxHeight * 0.55f).coerceIn(120.dp, 540.dp) else 120.dp
        LiveScroll {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label(Res.string.wb_response), style = MaterialTheme.typography.titleLarge)
                if (edit != null && !state.running) {
                    TextButton(onClick = edit) { Text(label(Res.string.wb_live_editor)) }
                }
            }
            val result = run.result
            if (result == null) CurrentStage(run)
            if (run.output.isNotEmpty()) LiveOutput(run.output, Modifier.fillMaxWidth().heightIn(max = bodyHeight))
            when (result) {
                null -> FinishAndUsage(run.finish, run.usage)
                is ChatResult.Rejected -> Rejection(result.reason)
                is ChatResult.Attempt -> {
                    AttemptDetails(result)
                    DiagnosticsPanel(result.diagnostics, run.request.options.streaming)
                }
            }
            if (run.storageIssue != null && result is ChatResult.Attempt) {
                Text(label(Res.string.wb_live_unsaved), color = MaterialTheme.colorScheme.error)
            }
            if (result is ChatResult.Attempt && !run.detached && state.original(run.request.runId) != null) {
                Text(run.request.target.endpoint + "  ·  " + run.request.model, style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = model::retry, enabled = !state.busy) { Text(label(Res.string.wb_live_retry)) }
                    TextButton(onClick = openHistory) { Text(label(Res.string.wb_live_history)) }
                }
            }
        }
    }
}

@Composable
private fun CurrentStage(run: LiveRun) {
    val stage = if (run.status == null) label(Res.string.wb_preparing) else stageLabel(run.currentStage())
    Text(stage + "  ·  HTTP ${run.status ?: "—"}", color = MaterialTheme.colorScheme.primary)
}

private fun LiveRun.currentStage() = when {
    status != 200 || !request.options.streaming -> ResponseStage.Body
    finish != null -> ResponseStage.Tail
    output.isEmpty() -> ResponseStage.FirstText
    else -> ResponseStage.Receiving
}

@Composable
private fun LiveOutput(output: String, modifier: Modifier) {
    val scroll = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val blocks = (output.length + TextBlockSize - 1) / TextBlockSize
    var following by remember { mutableStateOf(true) }

    LaunchedEffect(scroll) {
        var previous: OutputScrollSnapshot? = null
        snapshotFlow {
            val layout = scroll.layoutInfo
            OutputScrollSnapshot(
                layout.viewportSize,
                scroll.firstVisibleItemIndex,
                scroll.firstVisibleItemScrollOffset,
                layout.totalItemsCount - 1,
                scroll.canScrollForward,
                scroll.isScrollInProgress,
                following,
            )
        }.collect { current ->
            // 旋转和操作栏重排会改变视口及列表位置。只在同一视口内把回滚视作暂停跟随。
            val movedUp = previous?.let(current::movedUpWithinViewport) == true
            previous = current
            if (current.following && current.canScrollForward) {
                when {
                    movedUp -> following = false
                    !current.scrolling && current.tailIndex >= 0 -> scrollOutputToTail {
                        scroll.scrollToItem(current.tailIndex)
                    }
                }
            }
        }
    }
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.medium) {
        Box(Modifier.padding(12.dp)) {
            SelectionContainer {
                LazyColumn(Modifier.fillMaxWidth().padding(end = 12.dp).testTag("live-output"), state = scroll) {
                    items(blocks) { index ->
                        Text(output.substring(output.textBoundary(index), output.textBoundary(index + 1)))
                    }
                    // 固定的尾部锚点适用于单个文本块超过整个视口的情况。
                    item { Spacer(Modifier.height(1.dp)) }
                }
            }
            KrossForgeLazyListScrollbar(scroll, Modifier.matchParentSize())
            if (!following) {
                Surface(Modifier.align(Alignment.BottomEnd), shape = MaterialTheme.shapes.medium) {
                    TextButton(onClick = {
                        // 先中断向上滑动的惯性，再开启跟随，避免残余滚动帧再次暂停跟随。
                        scope.launch {
                            scroll.scrollToItem(blocks)
                            following = true
                        }
                    }) { Text(label(Res.string.wb_live_latest)) }
                }
            }
        }
    }
}

// 用户滚动可以抢占单次自动定位。保留后续位置监听，但页面退出时仍传播取消。
internal suspend fun scrollOutputToTail(scroll: suspend () -> Unit) {
    try {
        scroll()
    } catch (_: CancellationException) {
        currentCoroutineContext().ensureActive()
    }
}

private data class OutputScrollSnapshot(
    val viewport: IntSize,
    val firstIndex: Int,
    val firstOffset: Int,
    val tailIndex: Int,
    val canScrollForward: Boolean,
    val scrolling: Boolean,
    val following: Boolean,
) {
    fun movedUpWithinViewport(previous: OutputScrollSnapshot): Boolean = viewport == previous.viewport &&
        (firstIndex < previous.firstIndex || (firstIndex == previous.firstIndex && firstOffset < previous.firstOffset))
}
