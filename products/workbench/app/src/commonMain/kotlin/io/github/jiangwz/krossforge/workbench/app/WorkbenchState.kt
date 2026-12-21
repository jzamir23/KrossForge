package io.github.jiangwz.krossforge.workbench.app

import io.github.jiangwz.krossforge.workbench.domain.ChatOptions
import io.github.jiangwz.krossforge.workbench.domain.ChatRequest
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.ChatTarget
import io.github.jiangwz.krossforge.workbench.domain.FinishReason
import io.github.jiangwz.krossforge.workbench.domain.HistoryItem
import io.github.jiangwz.krossforge.workbench.domain.RequestReuse
import io.github.jiangwz.krossforge.workbench.domain.Service
import io.github.jiangwz.krossforge.workbench.domain.StorageFailure
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import io.github.jiangwz.krossforge.workbench.domain.StorageMode
import io.github.jiangwz.krossforge.workbench.domain.TokenUsage
import io.github.jiangwz.krossforge.workbench.domain.Workspace
import kotlin.uuid.Uuid

internal data class Draft(
    val target: ChatTarget? = null,
    val model: String = "",
    val system: String = "",
    val user: String = "",
    val streaming: Boolean = true,
    val temperature: String = "",
    val limit: String = "",
    val includeUsage: Boolean = false,
    val sourceId: String? = null,
    private val userOrigins: List<ChatTarget> = emptyList(),
    private val systemOrigins: List<ChatTarget> = emptyList(),
) {
    override fun toString() = "Draft(***)"

    fun forService(service: Service): Draft {
        val next = copy(target = service.target, model = service.model)
        return if (target == null) next.bindInputs(service.target) else next
    }

    fun bindInputs(destination: ChatTarget) = copy(
        userOrigins = if (user.isEmpty()) emptyList() else listOf(destination),
        systemOrigins = if (system.isEmpty()) emptyList() else listOf(destination),
    )

    fun editedFrom(old: Draft) = copy(
        userOrigins = old.userOrigins.edited(old.user, user),
        systemOrigins = old.systemOrigins.edited(old.system, system),
    )

    fun confirmationSource(destination: ChatTarget) =
        (userOrigins + systemOrigins).firstOrNull { it.changedTo(destination) }

    // 每段输入独立追踪。混合编辑保留两个不同目标，足以为任何目的地找出需要确认的来源。
    private fun List<ChatTarget>.edited(before: String, after: String): List<ChatTarget> = when {
        after.isEmpty() -> emptyList()
        before == after || target == null -> this
        isEmpty() -> listOf(target)
        first().changedTo(target) -> listOf(first(), target)
        else -> this
    }

    private fun ChatTarget.changedTo(other: ChatTarget) = providerId != other.providerId || endpoint != other.endpoint ||
        targetVersion != other.targetVersion || bearer != other.bearer || credentialGeneration != other.credentialGeneration

    fun freeze(): ChatRequest {
        val temp = if (temperature.isBlank()) null else temperature.toDoubleOrNull() ?: invalid()
        val max = if (limit.isBlank()) null else limit.toIntOrNull() ?: invalid()
        val options = ChatOptions(streaming, temp, max, streaming && includeUsage)
        val request = ChatRequest(Uuid.random().toString(), target ?: invalid(), model, user, options, system.ifEmpty { null })
        if (!request.validInput()) invalid()
        return request
    }

    private fun invalid(): Nothing = throw StorageFailure(StorageIssue.Invalid)
}

internal fun ChatRequest.asDraft(destination: ChatTarget) = Draft(
    destination, model, system.orEmpty(), user, options.streaming, options.temperature?.toString().orEmpty(),
    options.maxCompletionTokens?.toString().orEmpty(), options.includeUsage, runId,
).bindInputs(target)

internal class PendingSend(val source: ChatTarget, val draft: ChatRequest, val reuse: RequestReuse?)

internal data class LiveRun(
    val request: ChatRequest,
    val output: String = "",
    val status: Int? = null,
    val usage: TokenUsage = TokenUsage(),
    val finish: FinishReason? = null,
    val result: ChatResult? = null,
    val storageIssue: StorageIssue? = null,
    val detached: Boolean = false,
) {
    override fun toString() = "LiveRun(***)"
}

internal data class WorkbenchState(
    val services: List<Service> = emptyList(),
    val history: List<HistoryItem> = emptyList(),
    val mode: StorageMode? = null,
    val busy: Boolean = false,
    val issue: StorageIssue? = null,
    val saved: Boolean = false,
    val saveVersion: Long = 0,
    val deviceFallback: Boolean = false,
    val draft: Draft = Draft(),
    val run: LiveRun? = null,
    val stopping: Boolean = false,
    val confirmation: PendingSend? = null,
    val a: String? = null,
    val b: String? = null,
    val epoch: Long? = null,
) {
    val running: Boolean get() = run != null && run.result == null

    fun original(id: String) = history.firstOrNull { it.snapshot.summary.runId == id }?.snapshot?.request
}

// 派生输入仅能跟随仍可读的原始记录。地址或凭据变化时保留旧目标供用户核对。
internal fun WorkbenchState.reconcile(data: Workspace): WorkbenchState {
    val pinned = data.history.filter { it.pinned }.map { it.snapshot.summary.runId }
    val current = copy(
        services = data.services, history = data.history, epoch = data.epoch,
        a = a?.takeIf { it in pinned }, b = b?.takeIf { it in pinned },
    )
    val expired = draft.sourceId?.let { current.original(it) == null || epoch != data.epoch } == true
    val updated = if (expired) Draft() else draft
    val next = updated.resolve(data.services)
    val changed = updated.target != null && updated.target != next.target
    val pending = confirmation?.takeUnless { expired || changed }
    if (pending == null) confirmation?.reuse?.cancel()
    return current.copy(
        draft = next,
        confirmation = pending,
        issue = if (expired || changed) issue ?: StorageIssue.Stale else issue,
        run = if (expired && run?.result is ChatResult.Rejected) null else current.visibleRun(this),
    )
}

private fun Draft.resolve(services: List<Service>): Draft {
    if (target == null) return services.firstOrNull()?.let(::forService) ?: this
    val service = services.firstOrNull { it.target.providerId == target.providerId } ?: return Draft()
    return copy(target = service.target)
}

private fun WorkbenchState.visibleRun(previous: WorkbenchState): LiveRun? {
    val value = run ?: return null
    val id = value.request.runId
    if (running) return if (epoch != previous.epoch) value.copy(detached = true) else value
    if (value.result is ChatResult.Attempt && value.storageIssue == null && original(id) == null) return null
    if (epoch != previous.epoch || services.none { it.target.providerId == value.request.target.providerId }) return null
    return value
}
