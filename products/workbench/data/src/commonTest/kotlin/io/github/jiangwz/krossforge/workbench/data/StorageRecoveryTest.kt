package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.core.security.InMemorySecureStorage
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.CredentialState
import io.github.jiangwz.krossforge.workbench.domain.KeyUpdate
import io.github.jiangwz.krossforge.workbench.domain.NotSent
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StorageRecoveryTest {
    @Test
    fun delayedRefreshCannotDiscardRotatedSessionKey() = runTest {
        val store = ControlledStore(TestLedger())
        WorkbenchData(store, fakeClient()) { FixtureSlot() }.use { repo ->
            val original = repo.save(sampleConfig, key = KeyUpdate.Replace("first"))
            // 旧快照已读完并释放库锁，刷新协程恢复前另一次保存完成。
            store.afterRead = {
                store.afterRead = {}
                repo.save(sampleConfig, original.target, KeyUpdate.Replace("second"))
            }
            val first = repo.refresh().services.single()
            assertEquals(original.target, first.target)
            assertEquals(CredentialState.Session, first.credential)
            val current = repo.refresh().services.single()
            assertEquals(CredentialState.Session, current.credential)
            assertIs<ChatResult.Attempt>(repo.send(current.request()) {}.result)
        }
    }

    @Test
    fun closeDuringCleanupReleasesRemainingHistoryAfterUnlock() = runTest {
        var released = false
        val guard = HistoryGuard { released = true }
        guard.cleanup {
            guard.close()
            assertFalse(released)
        }
        assertTrue(released)
        expectIssue(StorageIssue.Unavailable) { guard { error("已关闭") } }
    }

    @Test
    fun cancelledWaiterStillReleasesHistoryAfterClose() = runTest {
        var released = false
        val guard = HistoryGuard { released = true }
        lateinit var waiter: Job
        guard.cleanup {
            waiter = launch(start = CoroutineStart.UNDISPATCHED) { guard { error("已取消的等待者不应执行") } }
            guard.close()
        }
        // 锁已移交，但等待者尚未恢复执行。
        waiter.cancelAndJoin()
        assertTrue(released)
    }

    @Test
    fun editingOneServiceDoesNotBlockAnother() = runTest {
        val db = TestLedger()
        val entered = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val store = object : LedgerStore by db {
            var suspendedId: String? = null
            override suspend fun <T> slot(id: String, action: suspend () -> T): T {
                if (id == suspendedId) {
                    entered.complete(Unit)
                    resume.await()
                }
                return action()
            }
        }
        WorkbenchData(store, fakeClient()) { FixtureSlot() }.use { repo ->
            val first = repo.save(sampleConfig)
            val second = repo.save(sampleConfig)
            store.suspendedId = first.target.providerId
            val removing = async { repo.remove(first.target) }
            entered.await()
            try {
                expectIssue(StorageIssue.Busy) { repo.remove(first.target) }
                repo.remove(second.target)
            } finally {
                resume.complete(Unit)
            }
            removing.await()
            assertTrue(repo.refresh().services.isEmpty())
        }
    }

    @Test
    fun closeDuringSaveCannotRepublishSessionCredential() = runTest {
        val store = ControlledStore(TestLedger())
        val repo = WorkbenchData(store, fakeClient()) { FixtureSlot() }
        store.before = { repo.close() }
        val service = repo.save(sampleConfig, key = KeyUpdate.Replace("session"))
        assertEquals(CredentialState.Missing, service.credential)
    }

    @Test
    fun clearDuringRequestInvalidatesPreviousSelectionEvenIfOldLedgerIsRestored() = runTest {
        val db = TestLedger()
        var clear = false
        val client = fakeClient {
            if (clear) History(db).clearHistory()
            respond("", HttpStatusCode.Forbidden)
        }
        WorkbenchData(db, client) { FixtureSlot() }.use { repo ->
            val service = repo.save(sampleConfig, key = KeyUpdate.Replace("session"))
            val request = service.request()
            repo.send(request) {}
            repo.pin(request.runId, true)
            val original = db.state.edit()
            clear = true
            assertEquals(StorageIssue.Stale, repo.send(service.request()) {}.storageIssue)
            assertTrue(db.state.runs.isEmpty())
            db.state = original
            val item = repo.refresh().history.single()
            assertFalse(item.pinned)
            assertNull(item.snapshot.request)
        }
    }

    @Test
    fun confirmedRemovalAndRecoveryDoNotReadAgainOrDropOtherSelections() = runTest {
        val db = TestLedger()
        val slot = FixtureSlot()
        val store = ControlledStore(db)
        WorkbenchData(store, fakeClient()) { slot }.use { repo ->
            val keep = repo.save(sampleConfig, key = KeyUpdate.Replace("session"))
            val request = keep.request()
            repo.send(request) {}
            repo.pin(request.runId, true)
            val remove = repo.save(sampleConfig, key = KeyUpdate.Replace("other"))
            val recover = repo.save(sampleConfig, key = KeyUpdate.Replace("device", true))
            slot.locked = true
            expectIssue(StorageIssue.CredentialLocked) { repo.remove(recover.target) }
            slot.locked = false
            store.remaining = 1
            repo.remove(remove.target)
            store.remaining = 2
            assertNull(repo.recover(recover.target))
            store.remaining = null
            val state = repo.refresh()
            assertEquals(keep.target, state.services.single().target)
            assertTrue(state.history.single().pinned)
            assertEquals("private-output", state.history.single().snapshot.output)
        }
    }

    @Test
    fun stopDuringAuthorizationDoesNotReportStorageErrorOrSend() = runTest {
        val store = ControlledStore(TestLedger())
        WorkbenchData(store, fakeClient { error("不得发送") }) { FixtureSlot() }.use { repo ->
            val request = repo.save(sampleConfig, key = KeyUpdate.Replace("session")).request()
            store.before = {
                repo.stop(request.runId)
                fail(StorageIssue.Stale)
            }
            val execution = repo.send(request) {}
            assertEquals(NotSent.Stopped, assertIs<ChatResult.Rejected>(execution.result).reason)
            assertNull(execution.storageIssue)
        }
    }

    @Test
    fun sessionFallbackNeverStagesADeviceWrite() = runTest {
        val db = TestLedger()
        val store = ControlledStore(db)
        WorkbenchData(store, fakeClient()) { InMemorySecureStorage() }.use { repo ->
            store.remaining = 1
            val service = repo.save(sampleConfig, key = KeyUpdate.Replace("session", true))
            assertEquals(CredentialState.Session, service.credential)
            val row = db.state.providers.values.single()
            assertFalse(row.config.device)
            assertNull(row.pending)
        }
        WorkbenchData(db, fakeClient()) { InMemorySecureStorage() }.use { repo ->
            val service = repo.refresh().services.single()
            assertEquals(CredentialState.Missing, service.credential)
            repo.remove(service.target)
        }
    }

    @Test
    fun unavailableDeviceCannotDiscardAnUnconfirmedWrite() = runTest {
        val db = TestLedger()
        val slot = FixtureSlot()
        WorkbenchData(ControlledStore(db).apply { remaining = 1 }, fakeClient()) { slot }.use { repo ->
            expectIssue(StorageIssue.Busy) { repo.save(sampleConfig, key = KeyUpdate.Replace("device", true)) }
        }
        val entry = db.state.providers.values.single()
        assertFalse(entry.config.device)
        assertEquals(1, slot.writes)
        WorkbenchData(db, fakeClient()) { InMemorySecureStorage() }.use { repo ->
            expectIssue(StorageIssue.CredentialLocked) { repo.recover(entry.target()) }
            assertEquals(CredentialState.Pending, repo.refresh().services.single().credential)
        }
        WorkbenchData(db, fakeClient()) { slot }.use { repo ->
            assertEquals(CredentialState.Device, repo.recover(entry.target())?.credential)
            assertEquals(1, slot.writes)
        }
    }

    @Test
    fun failedHistoryWritesReleaseUnverifiableBodiesButBusyKeepsSelection() = runTest {
        val store = ControlledStore(TestLedger())
        WorkbenchData(store, fakeClient()) { FixtureSlot() }.use { repo ->
            val request = repo.save(sampleConfig, key = KeyUpdate.Replace("session")).request()
            repo.send(request) {}
            repo.pin(request.runId, true)
            store.before = { fail(StorageIssue.Busy) }
            expectIssue(StorageIssue.Busy) { repo.clearHistory() }
            store.before = {}
            assertTrue(repo.refresh().history.single().pinned)
            store.before = { fail(StorageIssue.Unconfirmed) }
            expectIssue(StorageIssue.Unconfirmed) { repo.deleteRun(request.runId) }
            store.before = {}
            val item = repo.refresh().history.single()
            assertFalse(item.pinned)
            assertNull(item.snapshot.request)
            assertNull(item.snapshot.output)
        }
    }

    @Test
    fun revokedSourceCannotBeResurrectedByRestoringOldSummary() = runTest {
        val db = TestLedger()
        WorkbenchData(db, fakeClient()) { FixtureSlot() }.use { repo ->
            val service = repo.save(sampleConfig, key = KeyUpdate.Replace("session"))
            val request = service.request()
            repo.send(request) {}
            repo.pin(request.runId, true)
            val original = db.state.edit()
            val reuse = repo.prepareReuse(request.runId, service.request())
            History(db).clearHistory()
            assertEquals(StorageIssue.Stale, repo.send(reuse.draft, reuse, reuse.confirm()) {}.storageIssue)
            db.state = original
            val item = repo.refresh().history.single()
            assertNull(item.snapshot.output)
            assertFalse(item.pinned)
        }
    }
}

private class ControlledStore(private val db: TestLedger) : LedgerStore by db {
    var remaining: Int? = null
    var before: () -> Unit = {}
    var afterRead: suspend () -> Unit = {}

    override suspend fun <T> access(change: (Ledger) -> T): T {
        before()
        remaining?.let {
            if (it <= 0) fail(StorageIssue.Busy)
            remaining = it - 1
        }
        return db.access(change).also { afterRead() }
    }
}
