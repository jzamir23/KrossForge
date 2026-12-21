package io.github.jiangwz.krossforge.workbench.app

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.ChatTarget
import io.github.jiangwz.krossforge.workbench.domain.CredentialState
import io.github.jiangwz.krossforge.workbench.domain.KeyUpdate
import io.github.jiangwz.krossforge.workbench.domain.Service
import io.github.jiangwz.krossforge.workbench.domain.ServiceConfig
import io.github.jiangwz.krossforge.workbench.domain.StorageFailure
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import io.github.jiangwz.krossforge.workbench.domain.WorkbenchRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.dsl.koinApplication
import org.koin.dsl.module

@Composable
internal expect fun repositoryFactory(): suspend () -> WorkbenchRepository

internal class WorkbenchOwner(factory: suspend () -> WorkbenchRepository) : ViewModel() {
    val context = koinApplication { modules(module { single { WorkbenchModel(viewModelScope, factory) } }) }
    val model = context.koin.get<WorkbenchModel>()

    override fun onCleared() {
        model.close()
        context.close()
    }
}

// 用户意图在宿主主线程串行进入。只有流式事件从传输线程通过原子更新合并。
internal class WorkbenchModel(val scope: CoroutineScope, private val factory: suspend () -> WorkbenchRepository) {
    private val mutable = MutableStateFlow(WorkbenchState())
    val state: StateFlow<WorkbenchState> = mutable
    var repository: WorkbenchRepository? = null
        private set
    private var refreshPending = false
    private var closed = false
    var inspecting = false
    var intentVersion = 0L

    fun update(change: (WorkbenchState) -> WorkbenchState) = mutable.update(change)

    fun refresh() {
        if (state.value.busy) refreshPending = true else change()
    }

    fun save(config: ServiceConfig, previous: ChatTarget?, key: KeyUpdate) = editService { repo ->
        val saved = repo.save(config, previous, key)
        val fallback = key is KeyUpdate.Replace && key.remember && saved.credential == CredentialState.Session
        update {
            val entries = it.services.filterNot { old -> old.target.providerId == saved.target.providerId } + saved
            it.copy(services = entries, saved = true, saveVersion = it.saveVersion + 1, deviceFallback = fallback)
        }
    }

    fun remove(service: Service) = editService { repo ->
        repo.remove(service.target)
        forget(service)
    }

    fun recover(service: Service) = editService { repo ->
        val recovered = repo.recover(service.target)
        if (recovered == null) {
            forget(service)
        } else {
            update { state -> state.copy(services = state.services.map { if (it === service) recovered else it }) }
        }
    }

    private fun forget(service: Service) {
        val id = service.target.providerId
        cancelConfirmation()
        update { state ->
            val next = state.withoutHistory { _, provider -> provider == id }
            next.copy(
                services = next.services.filterNot { it.target.providerId == id },
                draft = if (next.draft.target?.providerId == id) Draft() else next.draft,
            )
        }
    }

    private fun editService(action: suspend (WorkbenchRepository) -> Unit) {
        if (!state.value.running) change(action = action)
    }

    fun change(afterRead: (() -> Unit)? = null, action: (suspend (WorkbenchRepository) -> Unit)? = null) {
        if (closed || state.value.busy) return
        update { it.copy(busy = true, issue = null, saved = false) }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var read = false
            try {
                val repo = repository ?: factory().also { repository = it }
                update { it.copy(mode = repo.mode) }
                action?.invoke(repo)
                val data = repo.refresh()
                update { it.reconcile(data) }
                read = true
            } catch (failure: StorageFailure) {
                update { it.failed(failure.issue, inspecting) }
                // 写入结果未知时只重新读取，绝不重放操作。
                if (action != null && failure.issue.needsSync()) refreshPending = true
            } finally {
                update { it.copy(busy = false) }
                if (refreshPending) {
                    refreshPending = false
                    val issue = state.value.issue
                    change()
                    if (issue != null) update { it.copy(issue = it.issue ?: issue) }
                }
            }
            if (read) afterRead?.invoke()
        }
    }

    fun close() {
        closed = true
        state.value.confirmation?.reuse?.cancel()
        repository?.close()
        repository = null
        mutable.value = WorkbenchState()
    }
}

private fun StorageIssue.needsSync() = this in setOf(
    StorageIssue.Stale, StorageIssue.Unconfirmed, StorageIssue.CredentialLocked, StorageIssue.Unavailable,
)

private fun WorkbenchState.failed(reason: StorageIssue, inspecting: Boolean): WorkbenchState {
    confirmation?.reuse?.cancel()
    val failed = copy(issue = reason, confirmation = null)
    return when (reason) {
        StorageIssue.Unconfirmed, StorageIssue.ProtectedData, StorageIssue.Unavailable -> {
            val temporary = run?.takeIf {
                it.result is ChatResult.Attempt && (inspecting || it.storageIssue != null)
            }?.copy(detached = true)
            val cleared = failed.withoutHistory { _, _ -> true }
            cleared.copy(run = temporary ?: cleared.run)
        }
        else -> failed
    }
}
