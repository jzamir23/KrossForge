package io.github.jiangwz.krossforge.workbench.app

import io.github.jiangwz.krossforge.workbench.domain.ChatEvent
import io.github.jiangwz.krossforge.workbench.domain.ChatRequest
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.ChatTarget
import io.github.jiangwz.krossforge.workbench.domain.CredentialState
import io.github.jiangwz.krossforge.workbench.domain.Execution
import io.github.jiangwz.krossforge.workbench.domain.HistoryItem
import io.github.jiangwz.krossforge.workbench.domain.KeyUpdate
import io.github.jiangwz.krossforge.workbench.domain.Outcome
import io.github.jiangwz.krossforge.workbench.domain.RequestReuse
import io.github.jiangwz.krossforge.workbench.domain.RunSnapshot
import io.github.jiangwz.krossforge.workbench.domain.Service
import io.github.jiangwz.krossforge.workbench.domain.ServiceConfig
import io.github.jiangwz.krossforge.workbench.domain.StorageFailure
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import io.github.jiangwz.krossforge.workbench.domain.StorageMode
import io.github.jiangwz.krossforge.workbench.domain.WorkbenchRepository
import io.github.jiangwz.krossforge.workbench.domain.Workspace
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkbenchFlowTest {
    @Test
    fun firstFrameStopBackgroundAndLateEvents() = runTest {
        val store = ControlledStore()
        val model = WorkbenchModel(this) { store }
        model.refresh()
        model.edit(model.state.value.draft.copy(user = "private", includeUsage = true))
        model.send()
        model.send()
        model.showInspector(false)
        model.refresh()
        assertEquals("你", model.state.value.run?.output)
        assertEquals(1, store.calls.size)
        assertEquals(0, store.stops)
        model.background()
        model.background()
        store.emit(ChatEvent.Text("late"))
        testScheduler.runCurrent()
        val first = assertNotNull(model.state.value.run)
        assertFalse(model.state.value.running)
        assertEquals(1, store.stops)
        assertEquals("你", first.output)
        val late = store.emit
        model.retry()
        assertNotEquals(first.request.runId, model.state.value.run?.request?.runId)
        assertEquals(2, store.calls.size)
        late(ChatEvent.Text("late"))
        store.complete()
        testScheduler.runCurrent()
        assertEquals("你好", model.state.value.run?.output)
        assertEquals(2, model.state.value.history.size)
    }

    @Test
    fun crossServiceAndRotatedKeyRequireFreshApproval() = runTest {
        val store = ControlledStore()
        val model = WorkbenchModel(this) { store }
        model.refresh()
        model.edit(model.state.value.draft.copy(user = "u", system = "s"))
        model.send()
        store.complete()
        testScheduler.runCurrent()
        val id = store.calls.first().runId
        model.choose(id, true)
        model.reuse(id) {}
        model.select(store.services.last())
        model.send()
        val first = assertNotNull(model.state.value.confirmation)
        assertEquals("s", first.draft.system)
        assertEquals("u", first.draft.user)
        model.cancelConfirmation()
        model.confirm(first)
        assertEquals(1, store.calls.size)
        model.send()
        val stale = assertNotNull(model.state.value.confirmation)
        store.rotate()
        model.refresh()
        model.confirm(stale)
        assertEquals(1, store.calls.size)
        model.send()
        val approved = assertNotNull(model.state.value.confirmation)
        assertEquals(2L, approved.draft.target.credentialGeneration)
        model.confirm(approved)
        model.confirm(approved)
        store.complete()
        testScheduler.runCurrent()
        assertEquals(2, store.calls.size)
        assertEquals(store.services.last().target, store.calls.last().target)
        model.choose(store.calls.last().runId, false)
        model.swap()
        assertEquals(id, model.state.value.b)
        model.deleteRun(id)
        assertNull(model.state.value.b)
        assertEquals("", model.state.value.draft.user)
    }

    @Test
    fun clearDuringTransmissionAndRemoteDeletion() = runTest {
        val store = ControlledStore()
        val model = WorkbenchModel(this) { store }
        model.refresh()
        model.edit(model.state.value.draft.copy(user = "independent"))
        model.send()
        model.clearHistory()
        store.complete()
        testScheduler.runCurrent()
        assertNull(model.state.value.run)
        assertEquals("independent", model.state.value.draft.user)
        model.send()
        store.complete()
        testScheduler.runCurrent()
        val id = store.calls.last().runId
        model.choose(id, true)
        store.clearHistory()
        model.reuse(id) { error("已清空的来源不能复用") }
        assertNull(model.state.value.a)
        assertNull(model.state.value.run)
        assertEquals(2, store.calls.size)
    }

    @Test
    fun typingBeforeFirstServiceStillRequiresApprovalWhenSwitching() = runTest {
        val store = ControlledStore()
        val targets = store.services
        store.services = emptyList()
        val model = WorkbenchModel(this) { store }
        model.refresh()
        model.edit(model.state.value.draft.copy(user = "early"))
        model.refresh()
        store.services = targets
        model.refresh()
        model.select(targets.last())
        model.send()
        assertEquals(targets.first().target, model.state.value.confirmation?.source)
        assertTrue(store.calls.isEmpty())
    }

    @Test
    fun systemPromptAddedAtAnotherServiceRequiresApprovalOnReturn() = runTest {
        val store = ControlledStore()
        val model = WorkbenchModel(this) { store }
        model.refresh()
        model.edit(model.state.value.draft.copy(user = "for-first"))
        model.select(store.services.last())
        model.edit(model.state.value.draft.copy(system = "for-second"))
        model.select(store.services.first())
        model.send()
        assertTrue(store.calls.isEmpty())
        val pending = assertNotNull(model.state.value.confirmation)
        assertEquals(store.services.last().target, pending.source)
        assertEquals("for-second", pending.draft.system)
        model.cancelConfirmation()
        model.edit(model.state.value.draft.copy(system = ""))
        model.confirm(pending)
        assertTrue(store.calls.isEmpty())
        model.send()
        assertNull(store.calls.single().system)
        store.complete()
        testScheduler.runCurrent()
    }

    @Test
    fun mixedUserTextNeedsApprovalForEitherDestination() = runTest {
        val store = ControlledStore()
        val model = WorkbenchModel(this) { store }
        model.refresh()
        model.edit(model.state.value.draft.copy(user = "first"))
        model.select(store.services.last())
        model.edit(model.state.value.draft.copy(user = "first and second"))
        model.send()
        assertEquals(store.services.first().target, model.state.value.confirmation?.source)
        model.cancelConfirmation()
        model.select(store.services.first())
        model.send()
        assertTrue(store.calls.isEmpty())
        val pending = assertNotNull(model.state.value.confirmation)
        assertEquals(store.services.last().target, pending.source)
        model.confirm(pending)
        store.complete()
        testScheduler.runCurrent()
        model.send()
        assertEquals(2, store.calls.size)
        store.complete()
        testScheduler.runCurrent()
    }

    @Test
    fun reusedInputEditedElsewhereNeedsApprovalEvenForOriginalTarget() = runTest {
        val store = ControlledStore()
        val model = WorkbenchModel(this) { store }
        model.refresh()
        model.edit(model.state.value.draft.copy(user = "first"))
        model.send()
        store.complete()
        testScheduler.runCurrent()
        model.reuse(store.calls.single().runId) {}
        model.select(store.services.last())
        model.edit(model.state.value.draft.copy(user = "second", system = "another"))
        model.select(store.services.first())
        model.send()
        assertEquals(1, store.calls.size)
        val pending = assertNotNull(model.state.value.confirmation)
        assertEquals(store.services.last().target, pending.source)
        assertNotNull(pending.reuse)
        model.confirm(pending)
        assertEquals("second", store.calls.last().user)
        store.complete()
        testScheduler.runCurrent()
    }

    @Test
    fun confirmedDestinationBecomesBaselineForIndependentDraft() = runTest {
        val store = ControlledStore()
        val model = WorkbenchModel(this) { store }
        model.refresh()
        model.edit(model.state.value.draft.copy(user = "for-first"))
        model.select(store.services.last())
        model.send()
        model.confirm(assertNotNull(model.state.value.confirmation))
        store.complete()
        testScheduler.runCurrent()
        model.edit(model.state.value.draft.copy(user = "for-second"))
        model.send()
        assertEquals(2, store.calls.size)
        store.complete()
        testScheduler.runCurrent()
        model.select(store.services.first())
        model.send()
        assertNotNull(model.state.value.confirmation)
        assertEquals(2, store.calls.size)
    }

    @Test
    fun changingModeDuringRetryCannotSendInBackground() = runTest {
        val store = ControlledStore()
        val model = WorkbenchModel(this) { store }
        model.refresh()
        model.edit(model.state.value.draft.copy(user = "test"))
        model.send()
        store.complete()
        testScheduler.runCurrent()
        val gate = CompletableDeferred<Unit>()
        store.holdRead = gate
        model.retry()
        assertTrue(model.state.value.busy)
        model.cancelConfirmation()
        gate.complete(Unit)
        testScheduler.runCurrent()
        assertEquals(1, store.calls.size)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun lastBurstIsVisibleBeforeCompletionAndReadFailureDoesNotEraseResult() = runTest {
        val store = ControlledStore()
        val model = WorkbenchModel(this) { store }
        model.showInspector(true)
        model.refresh()
        model.edit(model.state.value.draft.copy(user = "test"))
        model.send()
        store.emit(ChatEvent.Text("中"))
        testScheduler.advanceTimeBy(50)
        assertEquals("你中", model.state.value.run?.output)
        store.issue = StorageIssue.Unavailable
        store.complete()
        testScheduler.runCurrent()
        val result = assertNotNull(model.state.value.run)
        assertEquals("你中好", result.output)
        assertTrue(result.detached)
        assertEquals(StorageIssue.Unavailable, result.storageIssue)
        model.showInspector(false)
        assertNull(model.state.value.run)
    }

    @Test
    fun deletedRunIsReleasedEvenWhenFirstReadWasBusy() = runTest {
        val store = ControlledStore()
        val model = WorkbenchModel(this) { store }
        model.refresh()
        model.edit(model.state.value.draft.copy(user = "test"))
        model.send()
        store.issue = StorageIssue.Busy
        store.complete()
        testScheduler.runCurrent()
        assertNotNull(model.state.value.run)
        store.deleteRun(store.calls.single().runId)
        store.issue = null
        model.refresh()
        assertNull(model.state.value.run)
    }

    @Test
    fun writeFailureOnAnotherPageSurvivesUntilInspectorIsVisited() = runTest {
        val store = ControlledStore()
        val model = WorkbenchModel(this) { store }
        model.refresh()
        model.showInspector(true)
        model.edit(model.state.value.draft.copy(user = "synthetic"))
        model.send()
        store.complete()
        testScheduler.runCurrent()
        val unrelated = store.calls.single().runId
        model.send()
        model.showInspector(false)
        store.writeIssue = StorageIssue.Busy
        store.complete()
        testScheduler.runCurrent()
        model.showInspector(false)
        model.deleteRun(unrelated)
        model.showInspector(true)
        assertEquals("你好", model.state.value.run?.output)
        assertEquals(StorageIssue.Busy, model.state.value.run?.storageIssue)
        assertTrue(model.state.value.history.isEmpty())
        model.showInspector(false)
        assertNull(model.state.value.run)
    }

    @Test
    fun removedSourceDoesNotRemainInRejectedRun() = runTest {
        val store = ControlledStore()
        val model = WorkbenchModel(this) { store }
        model.refresh()
        model.edit(model.state.value.draft.copy(user = "synthetic"))
        model.send()
        store.complete()
        testScheduler.runCurrent()
        val id = store.calls.first().runId
        model.reuse(id) {}
        store.deleteRun(id)
        model.send()
        assertNull(model.state.value.run)
        assertEquals("", model.state.value.draft.user)
        assertEquals(StorageIssue.Stale, model.state.value.issue)
        assertEquals(1, store.calls.size)
    }

    @Test
    fun validationAndRedaction() = runTest {
        val store = ControlledStore()
        val model = WorkbenchModel(this) { store }
        model.refresh()
        for (temp in listOf("NaN", "3", "-1", "wrong")) {
            model.edit(model.state.value.draft.copy(user = "sensitive", temperature = temp))
            model.send()
            assertEquals(StorageIssue.Invalid, model.state.value.issue)
        }
        assertTrue(store.calls.isEmpty())
        val target = store.services.first().target
        val draft = Draft(target, "m", user = "你".repeat(21845), system = "a")
        assertTrue(draft.freeze().validInput())
        kotlin.test.assertFailsWith<StorageFailure> { draft.copy(system = "aa").freeze() }
        val copy = diagnosticText(samples.first().metrics, true)
        assertTrue("totalTokens=12" in copy)
        assertFalse(listOf("你好", "sample.invalid", "model-a", "temperature").any { it in copy })
        val text = "a".repeat(TextBlockSize - 1) + "🌏\r\n正文"
        assertEquals(TextBlockSize + 1, text.textBoundary(1))
        assertEquals(text, (0..1).joinToString("") { text.substring(text.textBoundary(it), text.textBoundary(it + 1)) })
    }
}

private fun provider(name: String, generation: Long = 1): Service = Service(
    ChatTarget(name, generation, 1, generation, "https://$name.invalid/chat", true),
    name, "model-$name", CredentialState.Session, false,
)

internal class ControlledStore : WorkbenchRepository {
    override val mode = StorageMode.MemoryOnly
    var services = listOf(provider("first"), provider("second"))
    val calls = mutableListOf<ChatRequest>()
    private val records = mutableMapOf<String, RunSnapshot>()
    private val pinned = mutableSetOf<String>()
    private var epoch = 0L
    var stops = 0
    private var gate = CompletableDeferred<Boolean>()
    lateinit var emit: (ChatEvent) -> Unit

    fun rotate() {
        services = listOf(services.first(), provider("second", 2))
    }

    fun complete() {
        gate.complete(true)
    }

    var holdRead: CompletableDeferred<Unit>? = null
    var issue: StorageIssue? = null
    var writeIssue: StorageIssue? = null

    override suspend fun refresh(): Workspace {
        holdRead?.await()
        issue?.let { throw StorageFailure(it) }
        return Workspace(services, records.map { (id, run) -> HistoryItem(1, run, id in pinned) }, epoch)
    }

    override suspend fun send(
        request: ChatRequest,
        reuse: RequestReuse?,
        confirmation: RequestReuse.Confirmation?,
        emit: (ChatEvent) -> Unit,
    ): Execution {
        check(!request.derived || reuse?.draft === request)
        check(reuse?.requiresConfirmation != true || confirmation != null)
        val original = epoch
        calls.add(request)
        gate = CompletableDeferred()
        this.emit = emit
        emit(ChatEvent.Headers(200))
        emit(ChatEvent.Text("你"))
        val ok = gate.await()
        if (ok) emit(ChatEvent.Text("好"))
        val result = ChatResult.Attempt(samples.first().metrics.copy(outcome = if (ok) Outcome.Completed else Outcome.Stopped))
        if (epoch == original && writeIssue == null) records[request.runId] = RunSnapshot(request, result, if (ok) "你好" else "你")
        return Execution(result, if (epoch == original) writeIssue ?: issue?.takeUnless { it == StorageIssue.Busy } else StorageIssue.Stale)
    }

    override fun stop(runId: String) {
        assertEquals(calls.last().runId, runId)
        stops++
        gate.complete(false)
    }

    override suspend fun prepareReuse(id: String, draft: ChatRequest): RequestReuse {
        val original = records[id] ?: throw StorageFailure(StorageIssue.Stale)
        return checkNotNull(RequestReuse.prepare(original, draft))
    }

    override suspend fun pin(id: String, selected: Boolean) {
        if (selected) pinned.add(id) else pinned.remove(id)
    }

    override suspend fun clearHistory() {
        records.clear()
        pinned.clear()
        epoch++
    }

    override suspend fun deleteRun(id: String) {
        records.remove(id)
        pinned.remove(id)
    }

    override suspend fun save(config: ServiceConfig, previous: ChatTarget?, key: KeyUpdate): Nothing = error("未授权的保存")
    override suspend fun remove(target: ChatTarget): Nothing = error("未授权的删除")
    override suspend fun recover(target: ChatTarget): Nothing = error("未授权的恢复")
    override fun close() = Unit
}
