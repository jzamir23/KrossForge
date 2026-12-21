package io.github.jiangwz.krossforge.workbench.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeLazyListScrollbar
import io.github.jiangwz.krossforge.workbench.app.resources.Res
import io.github.jiangwz.krossforge.workbench.app.resources.wb_address
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_no_text
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_omitted
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_reuse
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_service
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_session
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_summary
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_system
import io.github.jiangwz.krossforge.workbench.app.resources.wb_hist_unavailable
import io.github.jiangwz.krossforge.workbench.app.resources.wb_prompt
import io.github.jiangwz.krossforge.workbench.app.resources.wb_response
import io.github.jiangwz.krossforge.workbench.domain.RunSnapshot

@Composable
internal fun availability(run: RunSnapshot): String =
    label(if (run.request == null) Res.string.wb_hist_summary else Res.string.wb_hist_session)

@Composable
internal fun ReuseRun(model: WorkbenchModel, state: WorkbenchState, run: RunSnapshot, inspect: () -> Unit) {
    OutlinedButton(
        enabled = !state.running && !state.busy && run.request != null,
        onClick = { model.reuse(run.summary.runId, inspect) },
    ) { Text(label(Res.string.wb_hist_reuse)) }
}

@Composable
internal fun RunParameters(run: RunSnapshot) {
    val target = run.summary.target
    val options = run.summary.options
    val omitted = label(Res.string.wb_hist_omitted)
    // 历史只展示当时的服务引用和目标，禁止从当前配置补齐旧地址。
    Text("${label(Res.string.wb_hist_service)} · ${target.providerId} · v${target.version}")
    Text("${label(Res.string.wb_address)} · ${run.request?.target?.endpoint ?: label(Res.string.wb_hist_unavailable)}")
    Text(
        "stream = ${options.streaming}\n" +
            "temperature = ${options.temperature ?: omitted}\n" +
            "max_completion_tokens = ${options.maxCompletionTokens ?: omitted}\n" +
            "stream_options.include_usage = ${if (options.includeUsage) "true" else omitted}",
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
internal fun RunTexts(run: RunSnapshot, scroll: LazyListState = rememberLazyListState()) {
    val request = run.request ?: return
    val response = label(Res.string.wb_response)
    val prompt = label(Res.string.wb_prompt)
    val system = label(Res.string.wb_hist_system)
    val omitted = label(Res.string.wb_hist_omitted)
    val empty = label(Res.string.wb_hist_no_text)
    Box(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
        LazyColumn(Modifier.fillMaxWidth().padding(end = 12.dp), state = scroll) {
            section(response, run.output.orEmpty().ifEmpty { empty })
            section(prompt, request.user)
            section(system, request.system ?: omitted)
        }
        KrossForgeLazyListScrollbar(scroll, Modifier.matchParentSize())
    }
}

internal const val TextBlockSize = 1024

internal fun LazyListScope.section(title: String, text: String) {
    item {
        Text(
            title, Modifier.padding(vertical = 8.dp),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        )
    }
    // 最长可达 2 MiB，按可见块排版，避免单个 Text 超出平台布局范围。边界不拆分代理对或 CRLF。
    items((text.length + TextBlockSize - 1) / TextBlockSize) { index ->
        val block = text.substring(text.textBoundary(index), text.textBoundary(index + 1))
        SelectionContainer { Text(block) }
    }
}

internal fun String.textBoundary(index: Int): Int {
    val offset = index * TextBlockSize
    if (offset >= length) return length
    return if (this[offset].isLowSurrogate() || (this[offset] == '\n' && getOrNull(offset - 1) == '\r')) offset + 1 else offset
}
