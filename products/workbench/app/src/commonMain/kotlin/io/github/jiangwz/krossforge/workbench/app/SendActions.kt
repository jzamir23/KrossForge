package io.github.jiangwz.krossforge.workbench.app

import io.github.jiangwz.krossforge.workbench.domain.ChatRequest
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.ChatTarget
import io.github.jiangwz.krossforge.workbench.domain.Execution
import io.github.jiangwz.krossforge.workbench.domain.NotSent
import io.github.jiangwz.krossforge.workbench.domain.Service
import io.github.jiangwz.krossforge.workbench.domain.StorageFailure
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

internal fun WorkbenchModel.edit(draft: Draft) {
    val current = state.value
    if (current.running || draft.sourceId != current.draft.sourceId || draft.target != current.draft.target) return
    cancelConfirmation()
    val origin = if (draft.user.isEmpty() && draft.system.isEmpty()) null else current.draft.origin ?: draft.target
    update { it.copy(draft = draft.copy(origin = origin), issue = null) }
}

internal fun WorkbenchModel.select(service: Service) {
    if (state.value.running || state.value.services.none { it.target == service.target }) return
    cancelConfirmation()
    update { it.copy(draft = it.draft.forService(service), issue = null) }
}

internal fun WorkbenchModel.resetDraft() {
    if (state.value.running) return
    cancelConfirmation()
    val selected = state.value.services.find { it.target == state.value.draft.target }
    update { it.copy(draft = Draft(selected?.target, selected?.model.orEmpty()), issue = null, run = null) }
}

internal fun WorkbenchModel.cancelConfirmation() {
    intentVersion++
    state.value.confirmation?.reuse?.cancel()
    update { it.copy(confirmation = null) }
}

internal fun WorkbenchModel.stop() {
    val before = state.value
    if (!before.running || before.stopping) return
    update { it.copy(stopping = true) }
    repository?.stop(checkNotNull(before.run).request.runId)
}

internal fun WorkbenchModel.send() = start(null)

internal fun WorkbenchModel.confirm(pending: PendingSend) {
    if (state.value.confirmation === pending) start(pending)
}

private fun WorkbenchModel.start(approved: PendingSend?) {
    val current = state.value
    if (current.busy || current.running || current.confirmation !== approved) return
    if (repository == null) return
    val request = try {
        approved?.draft ?: current.draft.freeze()
    } catch (failure: StorageFailure) {
        update { it.copy(issue = failure.issue) }
        return
    }
    update { it.copy(run = LiveRun(request), confirmation = null, issue = null, stopping = false) }
    scope.launch(start = CoroutineStart.UNDISPATCHED) {
        transmit(current.draft, request, approved)
    }
}

private suspend fun WorkbenchModel.transmit(draft: Draft, request: ChatRequest, approved: PendingSend?) {
    val repo = repository ?: return
    try {
        val reuse = approved?.reuse ?: draft.sourceId?.let { repo.prepareReuse(it, request) }
        val source = reuse?.source?.target?.takeIf { reuse.requiresConfirmation } ?: draft.origin
        when {
            state.value.stopping -> finish(request, Execution(ChatResult.Rejected(NotSent.Stopped)))
            approved == null && source != null && source.changedTo(request.target) ->
                update { it.copy(confirmation = PendingSend(source, request, reuse), run = null) }
            else -> {
                val events = RunEvents(this, request)
                val result = repo.send(request, reuse, if (approved == null) null else reuse?.confirm(), events::accept)
                events.flush()
                finish(request, result)
            }
        }
    } catch (failure: StorageFailure) {
        finish(request, Execution(ChatResult.Rejected(NotSent.StaleTarget), failure.issue))
    }
}

private fun ChatTarget.changedTo(other: ChatTarget) = providerId != other.providerId || endpoint != other.endpoint ||
    targetVersion != other.targetVersion || bearer != other.bearer || credentialGeneration != other.credentialGeneration

private fun WorkbenchModel.finish(request: ChatRequest, execution: Execution) {
    update { state ->
        val active = state.run
        if (active == null || active.request !== request) return@update state
        val attempted = execution.result is ChatResult.Attempt
        val result = active.copy(
            result = execution.result, storageIssue = execution.storageIssue,
            detached = active.detached || (attempted && execution.storageIssue != null),
        )
        val draft = if (attempted) state.draft.copy(origin = request.target) else state.draft
        state.copy(run = result.takeUnless { active.detached && !inspecting }, draft = draft, stopping = false)
    }
    refresh()
}
