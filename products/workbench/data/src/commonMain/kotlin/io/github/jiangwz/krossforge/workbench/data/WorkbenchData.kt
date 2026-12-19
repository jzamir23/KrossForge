package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.core.security.SecureStorage
import io.github.jiangwz.krossforge.workbench.domain.ChatEvent
import io.github.jiangwz.krossforge.workbench.domain.ChatRequest
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.ChatTarget
import io.github.jiangwz.krossforge.workbench.domain.Execution
import io.github.jiangwz.krossforge.workbench.domain.KeyUpdate
import io.github.jiangwz.krossforge.workbench.domain.NotSent
import io.github.jiangwz.krossforge.workbench.domain.RequestReuse
import io.github.jiangwz.krossforge.workbench.domain.RunHistory
import io.github.jiangwz.krossforge.workbench.domain.RunSnapshot
import io.github.jiangwz.krossforge.workbench.domain.Service
import io.github.jiangwz.krossforge.workbench.domain.ServiceConfig
import io.github.jiangwz.krossforge.workbench.domain.StorageFailure
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import io.github.jiangwz.krossforge.workbench.domain.WorkbenchRepository
import io.github.jiangwz.krossforge.workbench.domain.Workspace
import io.ktor.client.HttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

internal class WorkbenchData private constructor(
    private val history: History,
    private val store: LedgerStore,
    client: HttpClient = chatClient(),
    slot: (String) -> SecureStorage,
) : WorkbenchRepository, RunHistory by history {
    internal constructor(store: LedgerStore, client: HttpClient = chatClient(), slot: (String) -> SecureStorage) :
        this(History(store), store, client, slot)

    override val mode = store.mode
    private val providers = Providers(store, slot)
    private val active = MutableStateFlow<Authorization?>(null)
    private val editing = MutableStateFlow(emptySet<String>())
    private val closed = MutableStateFlow(false)
    private val executor = KtorChatExecutor(client, { id ->
        val call = checkNotNull(active.value)
        if (id in editing.value || call.stopped.isCompleted) fail(StorageIssue.Busy)
        providers.authorize(call, history)
    }, Dispatchers.Default)

    override suspend fun refresh(): Workspace = history.refresh { db ->
        providers.prune(db)
        db.providers.values.map(providers::service)
    }

    override suspend fun save(config: ServiceConfig, previous: ChatTarget?, key: KeyUpdate): Service {
        val checked = config.checked(key)
        return edit(previous) { providers.save(checked, previous, key) }
    }

    override suspend fun remove(target: ChatTarget) = edit(target) {
        providers.remove(target)
        history.forgetProvider(target.providerId)
    }

    override suspend fun recover(target: ChatTarget) = edit(target) {
        providers.recover(target).also { if (it == null) history.forgetProvider(target.providerId) }
    }

    private suspend fun <T> edit(target: ChatTarget?, change: suspend () -> T): T {
        if (closed.value) fail(StorageIssue.Unavailable)
        val id = target?.providerId ?: return change()
        editing.update { current ->
            if (id in current) fail(StorageIssue.Busy)
            current + id
        }
        return try {
            active.value?.takeIf { it.request.target.providerId == id }?.let {
                stop(it.request.runId)
                it.done.await()
            }
            change()
        } finally {
            editing.update { it - id }
        }
    }

    override suspend fun send(
        request: ChatRequest,
        reuse: RequestReuse?,
        confirmation: RequestReuse.Confirmation?,
        emit: (ChatEvent) -> Unit,
    ): Execution {
        if (closed.value) return Execution(ChatResult.Rejected(NotSent.Closed))
        if (request.derived && reuse == null) return Execution(ChatResult.Rejected(NotSent.ConfirmationRequired))
        if (!request.runId.isId()) return Execution(ChatResult.Rejected(NotSent.InvalidInput))
        val call = Authorization(request, reuse)
        if (!active.compareAndSet(null, call)) return Execution(ChatResult.Rejected(NotSent.Busy))
        return try {
            if (call.stopped.isCompleted) return Execution(ChatResult.Rejected(NotSent.Stopped))
            execute(call, reuse, confirmation, emit)
        } catch (failure: StorageFailure) {
            if (call.stopped.isCompleted) Execution(ChatResult.Rejected(NotSent.Stopped))
            else Execution(ChatResult.Rejected(failure.issue.rejection()), failure.issue)
        } finally {
            active.compareAndSet(call, null)
            call.done.complete(Unit)
        }
    }

    private suspend fun execute(
        call: Authorization,
        reuse: RequestReuse?,
        confirmation: RequestReuse.Confirmation?,
        emit: (ChatEvent) -> Unit,
    ): Execution {
        val output = StringBuilder()
        val forward: (ChatEvent) -> Unit = {
            if (it is ChatEvent.Text) output.append(it.value)
            emit(it)
        }
        val result = if (reuse == null) executor.execute(call.request, forward)
        else reuse.execute(executor, call.request, confirmation, forward)
        if (result !is ChatResult.Attempt) return Execution(result)
        return try {
            history.complete(RunSnapshot(call.request, result, output.toString()), call.epoch)
            Execution(result)
        } catch (failure: StorageFailure) {
            Execution(result, failure.issue)
        }
    }

    override fun stop(runId: String) {
        active.value?.takeIf { it.request.runId == runId }?.stopped?.complete(Unit)
        executor.stop(runId)
    }

    override fun close() {
        closed.value = true
        executor.close()
        providers.release()
        history.close()
    }
}

private fun StorageIssue.rejection() = when (this) {
    StorageIssue.Busy -> NotSent.Busy
    StorageIssue.MissingCredential, StorageIssue.CredentialLocked -> NotSent.InvalidCredential
    else -> NotSent.StaleTarget
}
