package io.github.jiangwz.krossforge.workbench.app

import io.github.jiangwz.krossforge.workbench.app.resources.Res
import io.github.jiangwz.krossforge.workbench.app.resources.allStringResources
import io.github.jiangwz.krossforge.workbench.domain.ChatEvent
import io.github.jiangwz.krossforge.workbench.domain.ChatRequest
import io.github.jiangwz.krossforge.workbench.domain.ChatTarget
import io.github.jiangwz.krossforge.workbench.domain.CredentialState
import io.github.jiangwz.krossforge.workbench.domain.KeyUpdate
import io.github.jiangwz.krossforge.workbench.domain.RequestReuse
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServiceCatalogTest {
    @Test
    fun switchingLanguageHasCompleteResources() {
        val keys = Res.allStringResources.keys
        val base = keys.filter { it.startsWith("wb_") }
        assertTrue(base.isNotEmpty())
        assertEquals(keys, (base + base.map { "zh_$it" } + base.map { "ja_$it" }).toSet())
    }

    @Test
    fun recoveredDeletionStaysRemovedEvenIfRefreshFails() = runTest {
        val store = LocalOnlyStore()
        store.proceed.complete(Unit)
        val catalog = WorkbenchModel(this) { store }
        catalog.save(ServiceConfig("local", "https://local.invalid/", "model", false), null, KeyUpdate.Keep)
        val service = catalog.state.value.services.single()
        store.failRead = true
        catalog.recover(service)
        assertEquals(StorageIssue.Busy, catalog.state.value.issue)
        assertTrue(catalog.state.value.services.isEmpty())
        assertNull(catalog.state.value.draft.target)
        catalog.close()
    }

    @Test
    fun localActionsNeverSendAndCompetingSavesDoNotDuplicate() = runTest {
        val store = LocalOnlyStore()
        val catalog = WorkbenchModel(this) { store }
        catalog.refresh()
        val config = ServiceConfig("Example", "https://sample.invalid/chat", "fixture", false)
        catalog.save(config, null, KeyUpdate.Keep)
        store.entered.await()
        assertTrue(catalog.state.value.busy)
        catalog.save(config, null, KeyUpdate.Keep)
        store.proceed.complete(Unit)
        store.completed.await()
        assertEquals(1, store.saves)
        val saved = catalog.state.value.services.single()
        assertEquals(config.endpoint, saved.target.endpoint)
        store.failRead = true
        catalog.refresh()
        assertEquals(StorageIssue.Busy, catalog.state.value.issue)
        assertFalse(catalog.state.value.busy)
        assertEquals(saved, catalog.state.value.services.single())
        catalog.remove(saved)
        assertTrue(catalog.state.value.services.isEmpty())
        catalog.close()
        assertTrue(store.closed)
    }
}

private class LocalOnlyStore : WorkbenchRepository {
    override val mode = StorageMode.MemoryOnly
    val completed = CompletableDeferred<Unit>()
    val entered = CompletableDeferred<Unit>()
    val proceed = CompletableDeferred<Unit>()
    var closed = false
    var failRead = false
    var saves = 0
    private var service: Service? = null

    override suspend fun refresh(): Workspace {
        if (failRead) throw StorageFailure(StorageIssue.Busy)
        return Workspace(listOfNotNull(service), emptyList(), 0)
    }

    override suspend fun save(config: ServiceConfig, previous: ChatTarget?, key: KeyUpdate): Service {
        saves++
        entered.complete(Unit)
        proceed.await()
        val target = ChatTarget("test", 1, 1, 0, config.endpoint, config.bearer)
        return Service(target, config.name, config.model, CredentialState.Missing, false).also { service = it; completed.complete(Unit) }
    }

    override suspend fun remove(target: ChatTarget) {
        check(target == service?.target)
        service = null
    }

    override fun close() {
        closed = true
    }

    override suspend fun send(
        request: ChatRequest,
        reuse: RequestReuse?,
        confirmation: RequestReuse.Confirmation?,
        emit: (ChatEvent) -> Unit,
    ): Nothing = error("本地操作不得发送模型请求")

    override fun stop(runId: String): Nothing = error("不能停止不存在的请求")
    override suspend fun recover(target: ChatTarget): Service? {
        remove(target)
        return null
    }

    override suspend fun pin(id: String, selected: Boolean): Nothing = error("不得固定真实记录")
    override suspend fun prepareReuse(id: String, draft: ChatRequest): Nothing = error("不得复用真实请求")
    override suspend fun deleteRun(id: String): Nothing = error("不得删除真实记录")
    override suspend fun clearHistory(): Nothing = error("不得清空真实记录")
}
