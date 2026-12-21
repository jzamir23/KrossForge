package io.github.jiangwz.krossforge.workbench.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.jiangwz.krossforge.workbench.app.resources.Res
import io.github.jiangwz.krossforge.workbench.app.resources.wb_add
import io.github.jiangwz.krossforge.workbench.app.resources.wb_address
import io.github.jiangwz.krossforge.workbench.app.resources.wb_cancel
import io.github.jiangwz.krossforge.workbench.app.resources.wb_name
import io.github.jiangwz.krossforge.workbench.app.resources.wb_save
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_auth
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_changed
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_clear
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_edit
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_format
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_keep
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_limits
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_model
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_none
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_remember
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_replace
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_required
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_secret
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_skip
import io.github.jiangwz.krossforge.workbench.app.resources.wb_svc_volatile
import io.github.jiangwz.krossforge.workbench.domain.ChatTarget
import io.github.jiangwz.krossforge.workbench.domain.CredentialState
import io.github.jiangwz.krossforge.workbench.domain.KeyUpdate
import io.github.jiangwz.krossforge.workbench.domain.Service
import io.github.jiangwz.krossforge.workbench.domain.ServiceConfig
import io.github.jiangwz.krossforge.workbench.domain.StorageMode
import io.github.jiangwz.krossforge.workbench.domain.canonicalChatEndpoint

private class ServiceFields(original: Service?) {
    var name by mutableStateOf(original?.name.orEmpty())
    var address by mutableStateOf(original?.target?.endpoint.orEmpty())
    var model by mutableStateOf(original?.model.orEmpty())
    var bearer by mutableStateOf(original?.target?.bearer == true)

    val endpoint get() = canonicalChatEndpoint(address)

    fun config(): ServiceConfig? = endpoint?.takeIf { name.validLabel(120) && model.validLabel(256) }?.let {
        ServiceConfig(name, it, model, bearer)
    }
}

private fun String.validLabel(limit: Int): Boolean = isNotBlank() && length <= limit && none { it.isISOControl() } &&
    try {
        encodeToByteArray(throwOnInvalidSequence = true).size <= limit
    } catch (_: CharacterCodingException) {
        false
    }

private fun Service.hasCredential() = credential == CredentialState.Session || credential == CredentialState.Device

@Composable
internal fun ServiceEditor(
    original: Service?,
    mode: StorageMode?,
    enabled: Boolean,
    save: (ServiceConfig, ChatTarget?, KeyUpdate) -> Unit,
    cancel: () -> Unit,
) {
    val fields = remember { ServiceFields(original) }
    val endpoint = fields.endpoint
    val config = fields.config()
    val hasKey = original?.hasCredential() == true
    val canKeep = hasKey && original.target.endpoint == endpoint && fields.bearer
    // 切换目标或鉴权后销毁旧输入框及其编辑状态，避免把未提交的密钥带到另一个目标。
    val draft = remember(endpoint, fields.bearer) { CredentialDraft(canKeep, fields.bearer) }
    CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
        Panel(Modifier.fillMaxWidth()) {
            Text(label(if (original == null) Res.string.wb_add else Res.string.wb_svc_edit), style = MaterialTheme.typography.titleMedium)
            ProfileFields(fields, enabled, config != null)
            if (endpoint != null) ServiceTarget(endpoint)
            if (original != null) CredentialStatus(original)
            AuthOptions(fields, enabled)
            if (hasKey && !canKeep) Text(label(Res.string.wb_svc_changed), color = MaterialTheme.colorScheme.error)
            if (fields.bearer && endpoint != null) {
                key(draft) { KeyOptions(draft, mode, enabled) }
            }
            ServiceActions(config, draft, enabled, cancel) { value, update -> save(value, original?.target, update) }
        }
    }
}

@Composable
private fun ServiceActions(
    config: ServiceConfig?,
    draft: CredentialDraft,
    enabled: Boolean,
    cancel: () -> Unit,
    save: (ServiceConfig, KeyUpdate) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            enabled = enabled && config != null && draft.valid,
            onClick = {
                // 只提交本帧实际预览的配置，避免将旧输入与尚未重组的新地址拼接。
                if (config != null && draft.valid) save(config, draft.update())
            },
        ) { Text(label(Res.string.wb_save)) }
        TextButton(onClick = cancel) { Text(label(Res.string.wb_cancel)) }
    }
}

@Composable
private fun ProfileFields(fields: ServiceFields, enabled: Boolean, valid: Boolean) {
    OutlinedTextField(
        fields.name, { fields.name = it }, Modifier.fillMaxWidth(), enabled,
        label = { Text(label(Res.string.wb_name)) }, singleLine = true,
        isError = fields.name.isNotEmpty() && !fields.name.validLabel(120),
    )
    OutlinedTextField(
        fields.address, { fields.address = it }, Modifier.fillMaxWidth(), enabled,
        label = { Text(label(Res.string.wb_address)) }, singleLine = true,
        placeholder = { Text("https://gateway.example/v1/chat/completions") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        isError = fields.address.isNotEmpty() && fields.endpoint == null,
    )
    OutlinedTextField(
        fields.model, { fields.model = it }, Modifier.fillMaxWidth(), enabled,
        label = { Text(label(Res.string.wb_svc_model)) }, singleLine = true,
        isError = fields.model.isNotEmpty() && !fields.model.validLabel(256),
    )
    if (!valid) Text(label(Res.string.wb_svc_limits), style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun AuthOptions(fields: ServiceFields, enabled: Boolean) {
    Text(label(Res.string.wb_svc_auth), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!fields.bearer, { fields.bearer = false }, { Text(label(Res.string.wb_svc_none)) }, enabled = enabled)
        FilterChip(fields.bearer, { fields.bearer = true }, { Text("Bearer") }, enabled = enabled)
    }
}

private enum class KeyAction { Keep, Replace, Clear }

private class CredentialDraft(val canKeep: Boolean, bearer: Boolean) {
    var action by mutableStateOf(if (bearer && !canKeep) KeyAction.Replace else KeyAction.Keep)
    var secret by mutableStateOf("")
    var persist by mutableStateOf(false)
    val valid get() = action != KeyAction.Replace || (secret.length in 1..512 && secret.all { it.code in 33..126 })

    fun choose(next: KeyAction) {
        if (next == action) return
        secret = ""
        persist = false
        action = next
    }

    fun update(): KeyUpdate = when (action) {
        KeyAction.Keep -> KeyUpdate.Keep
        KeyAction.Replace -> KeyUpdate.Replace(secret, persist)
        KeyAction.Clear -> KeyUpdate.Clear
    }
}

@Composable
private fun KeyOptions(draft: CredentialDraft, mode: StorageMode?, enabled: Boolean) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (draft.canKeep) {
            FilterChip(draft.action == KeyAction.Keep, { draft.choose(KeyAction.Keep) }, {
                Text(label(Res.string.wb_svc_keep))
            }, enabled = enabled)
        }
        FilterChip(draft.action == KeyAction.Replace, { draft.choose(KeyAction.Replace) }, {
            Text(label(Res.string.wb_svc_replace))
        }, enabled = enabled)
        FilterChip(draft.action == KeyAction.Clear, { draft.choose(KeyAction.Clear) }, {
            Text(label(if (draft.canKeep) Res.string.wb_svc_clear else Res.string.wb_svc_skip))
        }, enabled = enabled)
    }
    if (draft.action == KeyAction.Clear) Text(label(Res.string.wb_svc_required), color = MaterialTheme.colorScheme.error)
    if (draft.action == KeyAction.Replace) {
        OutlinedTextField(
            draft.secret, { draft.secret = it }, Modifier.fillMaxWidth(), enabled,
            label = { Text(label(Res.string.wb_svc_secret)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation(),
            isError = draft.secret.isNotEmpty() && !draft.valid,
        )
        Text(label(Res.string.wb_svc_format), style = MaterialTheme.typography.bodySmall)
        if (mode == StorageMode.Database) {
            FilterChip(draft.persist, { draft.persist = !draft.persist }, { Text(label(Res.string.wb_svc_remember)) }, enabled = enabled)
        }
        if (!draft.persist) Text(label(Res.string.wb_svc_volatile), style = MaterialTheme.typography.bodySmall)
    }
}
