package io.github.jiangwz.krossforge.workbench.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jiangwz.krossforge.workbench.app.resources.Res
import io.github.jiangwz.krossforge.workbench.app.resources.wb_add
import io.github.jiangwz.krossforge.workbench.app.resources.wb_cancel
import io.github.jiangwz.krossforge.workbench.app.resources.wb_local
import io.github.jiangwz.krossforge.workbench.app.resources.wb_memory
import io.github.jiangwz.krossforge.workbench.app.resources.wb_no_services
import io.github.jiangwz.krossforge.workbench.app.resources.wb_refresh
import io.github.jiangwz.krossforge.workbench.app.resources.wb_remove
import io.github.jiangwz.krossforge.workbench.app.resources.wb_saved
import io.github.jiangwz.krossforge.workbench.app.resources.wb_services
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_browser
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_check
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_database
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_delete
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_device
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_edit
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_fallback
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_missing
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_none
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_note
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_pending
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_recover
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_running
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_session
import io.github.jiangwz.krossforge.workbench.domain.CredentialState
import io.github.jiangwz.krossforge.workbench.domain.Service
import io.github.jiangwz.krossforge.workbench.domain.StorageMode

private class ServiceSelection(val original: Service?) {
    fun matches(service: Service): Boolean =
        original != null && original.target == service.target && original.credential == service.credential
}

private fun WorkbenchState.showEmptyServices() = !busy && services.isEmpty() && issue == null

@Composable
internal fun Services(model: WorkbenchModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val enabled = !state.busy && !state.running && state.mode != null
    ServiceHeader(state, model)
    var editor by remember(state.saveVersion) { mutableStateOf<ServiceSelection?>(null) }
    val adding = editor != null && editor?.original == null
    val editing = state.services.firstOrNull { editor?.matches(it) == true }
    if (adding) {
        ServiceEditor(null, state.mode, enabled, model::save) { editor = null }
    } else {
        Button(enabled = enabled && editing == null, onClick = { editor = ServiceSelection(null) }) { Text(label(Res.string.wb_add)) }
    }
    if (state.showEmptyServices() && !adding) Text(label(Res.string.wb_no_services))
    state.services.forEach { item ->
        // 服务修订或凭据状态变化时，一并丢弃该服务的未提交输入和确认。
        key(item.target, item.credential) {
            if (editing === item) {
                ServiceEditor(item, state.mode, enabled, model::save) { editor = null }
            } else {
                LocalService(item, enabled && editing == null && !adding, model) { editor = ServiceSelection(item) }
            }
        }
    }
}

@Composable
private fun ServiceHeader(state: WorkbenchState, model: WorkbenchModel) {
    Text(label(Res.string.wb_services), style = MaterialTheme.typography.headlineMedium)
    Text(label(Res.string.wb_svc_note))
    val storage = when (state.mode) {
        StorageMode.Database -> Res.string.wb_svc_database
        StorageMode.SharedBrowser -> Res.string.wb_svc_browser
        StorageMode.MemoryOnly -> Res.string.wb_memory
        null -> null
    }
    if (storage != null) Text(label(storage), style = MaterialTheme.typography.bodySmall)
    if (state.running) Text(label(Res.string.wb_svc_running))
    if (state.saved) {
        Text(label(Res.string.wb_saved), color = MaterialTheme.colorScheme.tertiary)
        if (state.deviceFallback) Text(label(Res.string.wb_svc_fallback), color = MaterialTheme.colorScheme.error)
    }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label(Res.string.wb_local), style = MaterialTheme.typography.titleLarge)
        TextButton(enabled = !state.busy, onClick = model::refresh) { Text(label(Res.string.wb_refresh)) }
    }
}

@Composable
private fun LocalService(service: Service, enabled: Boolean, model: WorkbenchModel, edit: () -> Unit) {
    var confirming by remember(enabled) { mutableStateOf(false) }
    Panel(Modifier.fillMaxWidth()) {
        Text(service.name + "  /  " + service.model, style = MaterialTheme.typography.titleMedium)
        ServiceTarget(service.target.endpoint)
        CredentialStatus(service)
        if (service.credential == CredentialState.Pending) {
            OutlinedButton(enabled = enabled, onClick = { model.recover(service) }) { Text(label(Res.string.wb_svc_recover)) }
        } else {
            if (confirming) Text(label(Res.string.wb_svc_delete), color = MaterialTheme.colorScheme.error)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!confirming) {
                    OutlinedButton(enabled = enabled, onClick = edit) { Text(label(Res.string.wb_svc_edit)) }
                }
                TextButton(enabled = enabled, onClick = {
                    if (confirming) model.remove(service)
                    confirming = !confirming
                }) { Text(label(Res.string.wb_remove)) }
                if (confirming) TextButton(onClick = { confirming = false }) { Text(label(Res.string.wb_cancel)) }
            }
        }
    }
}

@Composable
internal fun CredentialStatus(service: Service) {
    val status = when (service.credential) {
        CredentialState.Pending -> Res.string.wb_svc_pending
        CredentialState.Device -> Res.string.wb_svc_device
        CredentialState.Session -> Res.string.wb_svc_session
        CredentialState.Missing -> if (service.target.bearer) Res.string.wb_svc_missing else Res.string.wb_svc_none
    }
    Text(label(status))
    if (service.checkCredential) Text(label(Res.string.wb_svc_check), color = MaterialTheme.colorScheme.error)
}

// 仅对 Domain 已规范化的目标补显默认端口，方括号内的 IPv6 冒号不属于端口。
@Composable
internal fun ServiceTarget(endpoint: String) {
    val address = endpoint.removePrefix("https://")
    val authority = address.substringBefore('/')
    val port = if (':' in authority.substringAfter(']')) "" else ":443"
    Text("https://$authority$port/${address.substringAfter('/')}", color = MaterialTheme.colorScheme.primary)
}
