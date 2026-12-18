package io.github.jiangwz.krossforge.terminal.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeColumnScrollbar
import io.github.jiangwz.krossforge.terminal.app.resources.Res
import io.github.jiangwz.krossforge.terminal.app.resources.add_target
import io.github.jiangwz.krossforge.terminal.app.resources.address
import io.github.jiangwz.krossforge.terminal.app.resources.back
import io.github.jiangwz.krossforge.terminal.app.resources.cancel
import io.github.jiangwz.krossforge.terminal.app.resources.confirm
import io.github.jiangwz.krossforge.terminal.app.resources.edit_target
import io.github.jiangwz.krossforge.terminal.app.resources.http_warning
import io.github.jiangwz.krossforge.terminal.app.resources.interval
import io.github.jiangwz.krossforge.terminal.app.resources.invalid
import io.github.jiangwz.krossforge.terminal.app.resources.missing
import io.github.jiangwz.krossforge.terminal.app.resources.name
import io.github.jiangwz.krossforge.terminal.app.resources.notes
import io.github.jiangwz.krossforge.terminal.app.resources.remove_token
import io.github.jiangwz.krossforge.terminal.app.resources.save
import io.github.jiangwz.krossforge.terminal.app.resources.session
import io.github.jiangwz.krossforge.terminal.app.resources.slow
import io.github.jiangwz.krossforge.terminal.app.resources.stored
import io.github.jiangwz.krossforge.terminal.app.resources.timeout
import io.github.jiangwz.krossforge.terminal.app.resources.token
import io.github.jiangwz.krossforge.terminal.app.resources.token_hint
import io.github.jiangwz.krossforge.terminal.app.resources.token_web
import io.github.jiangwz.krossforge.terminal.app.resources.unavailable
import io.github.jiangwz.krossforge.terminal.app.resources.url_hint
import io.github.jiangwz.krossforge.terminal.domain.CredentialState
import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import kotlinx.coroutines.launch

// 仅在当前编辑路由的生命周期内保留草稿，凭据只存在输入框所在的组合内。
private class EditorState(val original: Endpoint?) : ViewModel() {
    var draft by mutableStateOf(original?.let(::Draft) ?: Draft())
}

@Composable
internal fun Editor(model: TerminalScopeViewModel, target: Target?, web: Boolean, back: () -> Unit) {
    val editor = viewModel { EditorState(target?.endpoint) }
    val original = editor.original
    val draft = editor.draft
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    Box(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
        Column(
            Modifier
                .matchParentSize()
                .testTag("terminal-editor-scroll")
                .verticalScroll(scrollState)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TextButton(back, enabled = !model.busy) { Text("‹  " + label(Res.string.back)) }
            Text(
                label(if (original == null) Res.string.add_target else Res.string.edit_target),
                style = MaterialTheme.typography.headlineSmall,
            )
            TargetFields(draft) { editor.draft = it }
            if (target != null) CredentialPanel(model, target)
            OutlinedTextField(
                value = token,
                onValueChange = { token = it },
                label = { Text(label(Res.string.token)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = PasswordVisualTransformation(),
            )
            if (web) Text(label(Res.string.token_web), color = MaterialTheme.colorScheme.primary)
            if (draft.url.trim().startsWith("http://")) {
                Text(label(Res.string.http_warning), color = MaterialTheme.colorScheme.error)
            }
            Text(label(Res.string.token_hint), style = MaterialTheme.typography.bodySmall)
            if (invalid) {
                Text(label(Res.string.invalid), Modifier.testTag("invalid-draft"), color = MaterialTheme.colorScheme.error)
            }
            Button(
                enabled = !model.busy,
                modifier = Modifier.fillMaxWidth().testTag("save-target"),
                onClick = {
                    val secret = token
                    val endpoint = draft.validate(original, secret)
                    invalid = endpoint == null
                    if (endpoint != null) {
                        scope.launch {
                            if (model.save(original, endpoint, secret)) {
                                token = ""
                                back()
                            }
                        }
                    }
                },
            ) { Text(label(Res.string.save)) }
        }
        KrossForgeColumnScrollbar(
            scrollState = scrollState,
            modifier = Modifier.matchParentSize(),
        )
    }
}

@Composable
private fun TargetFields(draft: Draft, update: (Draft) -> Unit) {
    OutlinedTextField(
        draft.name, { update(draft.copy(name = it)) }, Modifier.fillMaxWidth().testTag("target-name"),
        label = { Text(label(Res.string.name)) }, singleLine = true,
    )
    OutlinedTextField(
        draft.url, { update(draft.copy(url = it)) }, Modifier.fillMaxWidth().testTag("target-url"),
        label = { Text(label(Res.string.address)) }, singleLine = true,
        placeholder = { Text("https://example.com/health") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
    )
    Text(label(Res.string.url_hint), style = MaterialTheme.typography.bodySmall)
    Text(label(Res.string.interval), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(15, 30, 60).forEach { seconds ->
            FilterChip(draft.interval == seconds, { update(draft.copy(interval = seconds)) }, { Text("$seconds s") })
        }
    }
    NumberField(draft.timeout, label(Res.string.timeout)) { update(draft.copy(timeout = it)) }
    NumberField(draft.slow, label(Res.string.slow)) { update(draft.copy(slow = it)) }
    OutlinedTextField(
        draft.notes, { update(draft.copy(notes = it)) }, Modifier.fillMaxWidth(),
        label = { Text(label(Res.string.notes)) }, minLines = 2,
    )
}

@Composable
private fun NumberField(value: String, title: String, update: (String) -> Unit) {
    OutlinedTextField(
        value, update, Modifier.fillMaxWidth(), label = { Text(title) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

@Composable
private fun CredentialPanel(model: TerminalScopeViewModel, target: Target) {
    val id = target.endpoint.id
    var credential by remember(id) { mutableStateOf<CredentialState?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(id, target.endpoint.url, target.latest?.checkedAtMillis) { credential = model.credential(id) }
    val state = credential ?: return
    FlowRow(itemVerticalAlignment = Alignment.CenterVertically) {
        Text(label(when (state) {
            CredentialState.Missing -> Res.string.missing
            CredentialState.StoredOnDevice -> Res.string.stored
            CredentialState.SessionOnly -> Res.string.session
            CredentialState.Unavailable -> Res.string.unavailable
        }))
        if (state != CredentialState.Missing) {
            TextButton({ confirm = true }, enabled = !model.busy) { Text(label(Res.string.remove_token)) }
        }
    }
    if (confirm) {
        Confirmation(label(Res.string.remove_token), { confirm = false }) {
            confirm = false
            scope.launch {
                model.clearToken(id)
                credential = model.credential(id)
            }
        }
    }
}

@Composable
internal fun Confirmation(message: String, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        text = { Text(message) },
        confirmButton = { TextButton(confirm, Modifier.testTag("confirm")) { Text(label(Res.string.confirm)) } },
        dismissButton = { TextButton(dismiss) { Text(label(Res.string.cancel)) } },
    )
}
