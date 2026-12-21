package io.github.jiangwz.krossforge.workbench.app

import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue

internal fun WorkbenchModel.clearHistory() = change { repo ->
    repo.clearHistory()
    update { it.withoutHistory { _, _ -> true } }
}

internal fun WorkbenchModel.deleteRun(id: String) = change { repo ->
    repo.deleteRun(id)
    update { it.withoutHistory { runId, _ -> runId == id } }
}

internal fun WorkbenchState.withoutHistory(matches: (String, String) -> Boolean): WorkbenchState {
    val remaining = history.filterNot { item ->
        val summary = item.snapshot.summary
        matches(summary.runId, summary.target.providerId)
    }
    val ids = remaining.map { it.snapshot.summary.runId }
    val expired = draft.sourceId != null && draft.sourceId !in ids
    if (expired) confirmation?.reuse?.cancel()
    return copy(
        history = remaining,
        a = a?.takeIf { it in ids },
        b = b?.takeIf { it in ids },
        draft = if (expired) Draft() else draft,
        confirmation = if (expired) null else confirmation,
        run = run?.takeUnless {
            val deleted = matches(it.request.runId, it.request.target.providerId)
            !running && (deleted || (expired && it.result is ChatResult.Rejected))
        },
    )
}

internal fun WorkbenchModel.choose(id: String, first: Boolean) = change { repo ->
    val before = state.value
    val old = if (first) before.a else before.b
    val other = if (first) before.b else before.a
    if (id == other) {
        swapSlots()
    } else {
        if (old != null) {
            repo.pin(old, false)
            update { if (first) it.copy(a = null) else it.copy(b = null) }
        }
        if (old != id) {
            repo.pin(id, true)
            update { if (first) it.copy(a = id) else it.copy(b = id) }
        }
    }
}

private fun WorkbenchModel.swapSlots() = update { it.copy(a = it.b, b = it.a) }

internal fun WorkbenchModel.swap() {
    if (!state.value.busy) swapSlots()
}

internal fun WorkbenchModel.reuse(id: String, inspect: () -> Unit) {
    if (state.value.running) return
    val original = state.value.original(id) ?: return
    val version = intentVersion
    change(afterRead = {
        val current = state.value
        val destination = current.services.find { it.target.providerId == original.target.providerId }
        if (version != intentVersion) return@change
        val valid = current.original(id) === original
        if (valid && destination != null && !current.running) {
            cancelConfirmation()
            update { it.copy(run = null, draft = original.asDraft(destination.target), issue = null) }
            inspect()
        } else {
            update { it.copy(issue = StorageIssue.Stale) }
        }
    })
}

internal fun WorkbenchModel.retry() {
    val id = state.value.run?.request?.runId ?: return
    reuse(id) { send() }
}

internal fun WorkbenchModel.background() {
    cancelConfirmation()
    stop()
}

internal fun WorkbenchModel.showInspector(visible: Boolean) {
    val leaving = inspecting && !visible
    inspecting = visible
    if (!visible) {
        cancelConfirmation()
        update { if (leaving && !it.running && it.run?.detached == true) it.copy(run = null) else it }
    }
}
