package io.github.jiangwz.krossforge.workbench.app

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeColumnScrollbar
import io.github.jiangwz.krossforge.workbench.app.resources.Res
import io.github.jiangwz.krossforge.workbench.app.resources.wb_cancel
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_auth
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_billing
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_blocked
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_changed
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_confirm
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_editor
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_limit
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_new
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_next
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_none
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_old
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_preview
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_select
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_send
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_stop
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_stopping
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_stream
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_system
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_temp
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_usage
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_version
import io.github.jiangwz.krossforge.workbench.app.resources.wb_model
import io.github.jiangwz.krossforge.workbench.app.resources.wb_no_services
import io.github.jiangwz.krossforge.workbench.app.resources.wb_prompt
import io.github.jiangwz.krossforge.workbench.app.resources.wb_response
import io.github.jiangwz.krossforge.workbench.app.resources.wb_services
import io.github.jiangwz.krossforge.workbench.domain.ChatTarget
import io.github.jiangwz.krossforge.workbench.domain.CredentialState
import io.github.jiangwz.krossforge.workbench.domain.Service

@Composable
internal fun LiveInspector(
    model: WorkbenchModel,
    state: WorkbenchState,
    openServices: () -> Unit,
    openHistory: () -> Unit,
) {
    // 输入、选区和请求结果限于会话，不参与导航或进程状态恢复。
    CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
        Column(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val wide = maxWidth >= 800.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                val run = state.run
                var editing by remember(run?.request?.runId) { mutableStateOf(false) }
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (run == null || wide || editing) {
                        Box(Modifier.weight(1f)) {
                            LiveScroll {
                                if (run != null && !wide) {
                                    TextButton(onClick = { editing = false }) { Text(label(Res.string.wb_response)) }
                                }
                                Editor(model, state, openServices)
                            }
                        }
                    }
                    if (run != null && (wide || !editing)) {
                        key(run.request.runId) {
                            Box(Modifier.weight(1f)) {
                                LiveResult(model, state, run, openHistory, if (wide) null else { { editing = true } })
                            }
                        }
                    }
                }
            }
            SendBar(model, state, openServices)
        }
        state.confirmation?.let { Confirmation(model, it, state.busy) }
    }
}

@Composable
internal fun LiveScroll(content: @Composable () -> Unit) {
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(scroll).padding(end = 12.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) { content() }
        KrossForgeColumnScrollbar(scroll, Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
private fun Editor(model: WorkbenchModel, state: WorkbenchState, openServices: () -> Unit) {
    val enabled = !state.busy && !state.running
    val draft = state.draft
    Panel(Modifier.fillMaxWidth()) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label(Res.string.wb_live_editor), style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = model::resetDraft, enabled = enabled) { Text(label(Res.string.wb_live_new)) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.services.forEach { service ->
                FilterChip(
                    selected = service.target == draft.target,
                    onClick = { model.select(service) },
                    enabled = enabled,
                    label = { Text(service.name) },
                )
            }
            TextButton(onClick = openServices) { Text(label(Res.string.wb_services)) }
        }
        if (state.services.isEmpty()) Text(label(Res.string.wb_no_services))
        state.services.firstOrNull { it.target == draft.target }?.let { CredentialStatus(it) }
        if (draft.target != null && !state.canSendToTarget()) {
            Text(label(Res.string.wb_live_blocked), color = MaterialTheme.colorScheme.error)
        }
        OutlinedTextField(
            draft.model, { model.edit(draft.copy(model = it)) }, Modifier.fillMaxWidth(), enabled,
            label = { Text(label(Res.string.wb_model)) }, singleLine = true,
        )
        OutlinedTextField(
            draft.system, { model.edit(draft.copy(system = it)) }, Modifier.fillMaxWidth(), enabled,
            label = { Text(label(Res.string.wb_live_system)) }, maxLines = 5,
        )
        OutlinedTextField(
            draft.user, { model.edit(draft.copy(user = it)) }, Modifier.fillMaxWidth().testTag("live-user"), enabled,
            label = { Text(label(Res.string.wb_prompt)) }, minLines = 3, maxLines = 9,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                draft.streaming, { model.edit(draft.copy(streaming = !draft.streaming, includeUsage = false)) },
                label = { Text(label(Res.string.wb_live_stream)) }, enabled = enabled,
            )
            FilterChip(
                draft.includeUsage, { model.edit(draft.copy(includeUsage = !draft.includeUsage)) },
                label = { Text(label(Res.string.wb_live_usage)) }, enabled = enabled && draft.streaming,
            )
        }
        OutlinedTextField(
            draft.temperature, { model.edit(draft.copy(temperature = it)) }, Modifier.fillMaxWidth(), enabled,
            label = { Text(label(Res.string.wb_live_temp)) }, singleLine = true,
        )
        OutlinedTextField(
            draft.limit, { model.edit(draft.copy(limit = it)) }, Modifier.fillMaxWidth(), enabled,
            label = { Text(label(Res.string.wb_live_limit)) }, singleLine = true,
        )
    }
}

private fun WorkbenchState.canSendToTarget(): Boolean {
    val service = services.firstOrNull { it.target == draft.target } ?: return false
    return service.ready()
}

private fun Service.ready() = credential != CredentialState.Pending && (!target.bearer || credential != CredentialState.Missing)

@Composable
private fun SendBar(model: WorkbenchModel, state: WorkbenchState, openServices: () -> Unit) {
    val draft = state.draft
    val active = state.run?.request.takeIf { state.running }
    val target = active?.target ?: draft.target
    val name = active?.model ?: draft.model
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // 窄长窗口上下排列。横屏或键盘压缩可用高度时保留单行，给正文留出滚动空间。
        val stacked = maxWidth < 360.dp * fontScale && maxHeight > maxWidth
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium) {
            if (stacked) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (state.running) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                            StopAction(model, state.stopping)
                        }
                        SendInfo(target, name, Modifier.fillMaxWidth())
                    } else {
                        SendInfo(target, name, Modifier.fillMaxWidth())
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            IdleAction(model, state, openServices)
                        }
                    }
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // 停止固定在起始端，发送固定在末端；运行后原发送位置转为非操作信息区，避免连点误停。
                    if (state.running) StopAction(model, state.stopping)
                    SendInfo(target, name, Modifier.weight(1f))
                    if (!state.running) IdleAction(model, state, openServices)
                }
            }
        }
    }
}

@Composable
private fun SendInfo(target: ChatTarget?, name: String, modifier: Modifier) {
    key(target) {
        Column(modifier) {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                if (target == null) Text(label(Res.string.wb_live_select)) else ServiceTarget(target.endpoint)
            }
            Text(
                label(Res.string.wb_model) + " · " + name.ifBlank { "—" },
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                style = MaterialTheme.typography.labelLarge,
            )
            Text(label(Res.string.wb_live_billing), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun StopAction(model: WorkbenchModel, stopping: Boolean) {
    Button(onClick = model::stop, enabled = !stopping, modifier = Modifier.testTag("live-stop")) {
        Text(label(if (stopping) Res.string.wb_live_stopping else Res.string.wb_live_stop))
    }
}

@Composable
private fun IdleAction(model: WorkbenchModel, state: WorkbenchState, openServices: () -> Unit) {
    val focus = LocalFocusManager.current
    val draft = state.draft
    if (draft.target == null) {
        Button(onClick = openServices) { Text(label(Res.string.wb_services)) }
    } else {
        Button(
            onClick = {
                focus.clearFocus()
                model.send()
            },
            enabled = !state.busy && state.canSendToTarget() && draft.model.isNotBlank() && draft.user.isNotBlank(),
            modifier = Modifier.testTag("live-send"),
        ) { Text(label(Res.string.wb_live_send)) }
    }
}

@Composable
private fun Confirmation(model: WorkbenchModel, pending: PendingSend, busy: Boolean) {
    val request = pending.draft
    Dialog(onDismissRequest = model::cancelConfirmation) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val system = label(Res.string.wb_live_system)
                val prompt = label(Res.string.wb_prompt)
                val empty = label(Res.string.wb_live_none)
                LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Text(label(Res.string.wb_live_preview), style = MaterialTheme.typography.titleLarge)
                        Text(label(Res.string.wb_live_changed))
                        Destination(label(Res.string.wb_live_old), pending.source)
                        Destination(label(Res.string.wb_live_next), request.target)
                        Text(label(Res.string.wb_model), style = MaterialTheme.typography.labelLarge)
                        Text(request.model)
                    }
                    section(system, request.system ?: empty)
                    section(prompt, request.user)
                }
                Text(label(Res.string.wb_live_billing), color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = model::cancelConfirmation) { Text(label(Res.string.wb_cancel)) }
                    Button(onClick = { model.confirm(pending) }, enabled = !busy, modifier = Modifier.testTag("live-confirm")) {
                        Text(label(Res.string.wb_live_confirm))
                    }
                }
            }
        }
    }
}

@Composable
private fun Destination(title: String, target: ChatTarget) {
    val auth = if (target.bearer) "Bearer" else label(Res.string.wb_live_auth)
    Text("$title · $auth", style = MaterialTheme.typography.titleMedium)
    ServiceTarget(target.endpoint)
    Text(
        label(Res.string.wb_live_version, target.providerId, target.targetVersion.toString(), target.credentialGeneration.toString()),
        style = MaterialTheme.typography.bodySmall,
    )
}
