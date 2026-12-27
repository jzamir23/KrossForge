package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.CredentialState
import io.github.jiangwz.krossforge.workbench.domain.KeyUpdate
import io.github.jiangwz.krossforge.workbench.domain.NotSent
import io.github.jiangwz.krossforge.workbench.domain.Outcome
import io.github.jiangwz.krossforge.workbench.domain.ServiceConfig
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkbenchDataTest {
    @Test
    fun deviceKeyIsBoundToDestinationAndUnknownReplacementSurvives() = runTest {
        val db = TestLedger()
        val slot = FixtureSlot()
        WorkbenchData(db, fakeClient()) { slot }.use { repo ->
            val original = repo.save(sampleConfig, key = KeyUpdate.Replace("private-key", true))
            val rename = ServiceConfig("重命名", sampleConfig.endpoint, "next", true)
            val updated = repo.save(rename, original.target)
            assertEquals(1, slot.writes)
            assertEquals(original.target.credentialGeneration, updated.target.credentialGeneration)
            assertEquals(original.target.targetVersion, updated.target.targetVersion)
            val moved = repo.save(ServiceConfig("新", "https://new.example/path", "new", true), updated.target)
            assertNull(slot.saved)
            assertEquals(CredentialState.Missing, moved.credential)
            assertEquals(StorageIssue.MissingCredential, repo.send(moved.request()) {}.storageIssue)
            val rebound = repo.save(sampleConfig, moved.target, KeyUpdate.Replace("other", true))
            slot.replace = true
            expectIssue(StorageIssue.CredentialLocked) { repo.remove(rebound.target) }
            assertEquals(CredentialState.Pending, repo.refresh().services.single().credential)
            expectIssue(StorageIssue.CredentialLocked) { repo.recover(rebound.target) }
            assertEquals("unrecognized", slot.saved)
        }
    }

    @Test
    fun lockedVaultAndConfirmedEmptyFallback() = runTest {
        val db = TestLedger()
        val slot = FixtureSlot()
        val repo = WorkbenchData(db, fakeClient()) { slot }
        slot.refuse = true
        val session = repo.save(sampleConfig, key = KeyUpdate.Replace("first", true))
        assertEquals(CredentialState.Session, session.credential)
        slot.refuse = false
        val device = repo.save(sampleConfig, session.target, KeyUpdate.Replace("second", true))
        slot.locked = true
        expectIssue(StorageIssue.CredentialLocked) { repo.save(sampleConfig, device.target, KeyUpdate.Clear) }
        repo.close()
        WorkbenchData(db, fakeClient()) { slot }.use { restarted ->
            assertEquals(StorageIssue.CredentialLocked, restarted.send(device.request()) {}.storageIssue)
            slot.locked = false
            assertEquals(CredentialState.Missing, restarted.recover(device.target)?.credential)
            assertNull(slot.saved)
        }
    }

    @Test
    fun confirmationIsBoundToDraftTargetKeyAndLiveHistory() = runTest {
        val db = TestLedger()
        val slot = FixtureSlot()
        val sent = mutableListOf<String?>()
        val client = fakeClient {
            sent += it.headers[HttpHeaders.Authorization]
            respond("", HttpStatusCode.Forbidden)
        }
        WorkbenchData(db, client) { slot }.use { repo ->
            val first = repo.save(sampleConfig, key = KeyUpdate.Replace("alpha"))
            val a = first.request()
            repo.send(a) {}
            repo.pin(a.runId, true)
            val other = repo.save(sampleConfig, key = KeyUpdate.Replace("beta"))
            val b = other.request()
            val cross = repo.prepareReuse(a.runId, b)
            assertEquals(NotSent.ConfirmationRequired, assertIs<ChatResult.Rejected>(repo.send(b) {}.result).reason)
            assertEquals(NotSent.ConfirmationRequired, assertIs<ChatResult.Rejected>(repo.send(b, cross) {}.result).reason)
            repo.send(b, cross, cross.confirm()) {}
            val change = ServiceConfig("新", "https://service.example:8443/moved", "fixture", true)
            val moved = repo.save(change, first.target, KeyUpdate.Replace("gamma"))
            val draft = moved.request()
            val stale = repo.prepareReuse(a.runId, draft)
            assertTrue(stale.requiresConfirmation)
            val current = repo.save(change, moved.target, KeyUpdate.Replace("delta"))
            assertEquals(StorageIssue.Stale, repo.send(draft, stale, stale.confirm()) {}.storageIssue)
            val final = current.request()
            val reuse = repo.prepareReuse(a.runId, final)
            repo.send(final, reuse, reuse.confirm()) {}
            val deleted = repo.prepareReuse(a.runId, current.request())
            History(db).deleteRun(a.runId)
            assertEquals(StorageIssue.Stale, repo.send(deleted.draft, deleted, deleted.confirm()) {}.storageIssue)
            assertFalse(repo.refresh().history.any { it.pinned })
            assertEquals(listOf<String?>("Bearer alpha", "Bearer beta", "Bearer delta"), sent)
        }
    }

    @Test
    fun lateUnauthorizedAndClearDoNotModifyReplacement() = runTest {
        val db = TestLedger()
        val slot = FixtureSlot()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val client = fakeClient {
            started.complete(Unit)
            release.await()
            respond("private-error", HttpStatusCode.Unauthorized)
        }
        WorkbenchData(db, client) { slot }.use { first ->
            val service = first.save(sampleConfig, key = KeyUpdate.Replace("old", true))
            val running = async { first.send(service.request()) {} }
            started.await()
            WorkbenchData(db, fakeClient()) { slot }.use { other ->
                other.save(sampleConfig, service.target, KeyUpdate.Replace("new", true))
                release.complete(Unit)
                assertEquals(StorageIssue.Stale, running.await().storageIssue)
                assertFalse(other.refresh().services.single().checkCredential)
                assertTrue(other.refresh().history.isEmpty())
                val current = other.refresh().services.single()
                first.send(current.request()) {}
                assertTrue(other.refresh().services.single().checkCredential)
                assertTrue(slot.saved!!.endsWith("new"))
            }
        }
    }

    @Test
    fun attemptSurvivesHistoryFailureWithoutReplay() = runTest {
        val db = TestLedger()
        var posts = 0
        val client = fakeClient {
            posts++
            db.writesDisabled = true
            respond("private-error", HttpStatusCode.BadRequest)
        }
        WorkbenchData(db, client) { FixtureSlot() }.use { repo ->
            val service = repo.save(sampleConfig, key = KeyUpdate.Replace("synthetic"))
            val run = repo.send(service.request()) {}
            assertEquals(StorageIssue.Unavailable, run.storageIssue)
            assertEquals(Outcome.HttpError, assertIs<ChatResult.Attempt>(run.result).diagnostics.outcome)
            assertEquals(1, posts)
            assertTrue(repo.refresh().history.isEmpty())
        }
    }

    @Test
    fun bodiesAreBoundedAndNeverSerialized() = runTest {
        val db = TestLedger()
        WorkbenchData(db, fakeClient()) { FixtureSlot() }.use { repo ->
            val service = repo.save(sampleConfig, key = KeyUpdate.Replace("private-key"))
            val first = service.request()
            repo.send(first) {}
            repo.pin(first.runId, true)
            repeat(11) { repo.send(service.request()) {} }
            val history = repo.refresh().history
            assertEquals(10, history.count { it.snapshot.output != null })
            assertEquals("private-output", history.single { it.pinned }.snapshot.output)
            assertFalse(Json.encodeToString(db.state).contains("private-"))
            assertFalse(Json.encodeToString(db.state.runs).contains("https://"))
            repeat(41) { repo.send(service.request()) {} }
            assertEquals(50, repo.refresh().history.size)
            repo.remove(service.target)
            assertTrue(repo.refresh().history.isEmpty())
        }
    }

    @Test
    fun localRotationStopsAndJoinsBeforeChangingDeviceKey() = runTest {
        val started = CompletableDeferred<Unit>()
        val exited = CompletableDeferred<Unit>()
        val client = HttpClient(MockEngine) {
            chatPolicy()
            engine {
                // 让模拟请求与换钥共用测试调度器，避免取消后的 finally 在其他线程延迟执行。
                dispatcher = StandardTestDispatcher(testScheduler)
                addHandler {
                    started.complete(Unit)
                    try {
                        awaitCancellation()
                    } finally {
                        exited.complete(Unit)
                    }
                }
            }
        }
        val slot = FixtureSlot()
        WorkbenchData(TestLedger(), client) { slot }.use { repo ->
            val service = repo.save(sampleConfig, key = KeyUpdate.Replace("old", true))
            val run = async { repo.send(service.request()) {} }
            slot.beforeClear = {
                assertTrue(run.isCompleted, "清除设备密钥前应等待发送完成")
                assertTrue(exited.isCompleted, "清除设备密钥前模拟请求应已退出")
            }
            started.await()
            expectIssue(StorageIssue.Invalid) {
                repo.save(ServiceConfig("", sampleConfig.endpoint, "model", true), service.target)
            }
            expectIssue(StorageIssue.Invalid) {
                repo.save(sampleConfig, service.target, KeyUpdate.Replace("invalid key"))
            }
            assertFalse(exited.isCompleted)
            repo.save(sampleConfig, service.target, KeyUpdate.Clear)
            assertTrue(exited.isCompleted)
            assertEquals(Outcome.Stopped, assertIs<ChatResult.Attempt>(run.await().result).diagnostics.outcome)
            assertNull(slot.saved)
        }
    }

    @Test
    fun clearRevokesDerivedDraftButNotIndependentInputAndCloseRevokesAccess() = runTest {
        val db = TestLedger()
        val repo = WorkbenchData(db, fakeClient()) { FixtureSlot() }
        val service = repo.save(sampleConfig, key = KeyUpdate.Replace("session"))
        val first = service.request()
        repo.send(first) {}
        val reuse = repo.prepareReuse(first.runId, service.request())
        val independent = service.request()
        History(db).clearHistory()
        assertEquals(StorageIssue.Stale, repo.send(reuse.draft, reuse, reuse.confirm()) {}.storageIssue)
        assertEquals(null, repo.send(independent) {}.storageIssue)
        repo.close()
        expectIssue(StorageIssue.Unavailable) { repo.clearHistory() }
        assertEquals(NotSent.Closed, assertIs<ChatResult.Rejected>(repo.send(service.request()) {}.result).reason)
        assertEquals(1, db.state.runs.size)
    }

    @Test
    fun validatesBoundariesBeforeAccessingVault() = runTest {
        val slot = FixtureSlot()
        WorkbenchData(TestLedger(), fakeClient()) { slot }.use { repo ->
            for (value in listOf("", "a b", "密钥", "a".repeat(513))) {
                expectIssue(StorageIssue.Invalid) { repo.save(sampleConfig, key = KeyUpdate.Replace(value, true)) }
            }
            val endpoint = "https://a.example/".padEnd(1024, 'x')
            val config = ServiceConfig("名".repeat(40), endpoint, "x".repeat(256), true)
            repo.save(config, key = KeyUpdate.Replace("a".repeat(512), true))
            assertTrue(slot.saved!!.encodeToByteArray().size <= 2560)
            assertEquals(1, slot.writes)
        }
    }
}
