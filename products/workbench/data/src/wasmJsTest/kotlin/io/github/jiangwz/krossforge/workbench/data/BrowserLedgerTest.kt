@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.core.preferences.createAppPreferences
import io.github.jiangwz.krossforge.core.security.InMemorySecureStorage
import io.github.jiangwz.krossforge.workbench.domain.CredentialState
import io.github.jiangwz.krossforge.workbench.domain.KeyUpdate
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import io.github.jiangwz.krossforge.workbench.domain.StorageMode
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BrowserLedgerTest {
    @Test
    fun concurrentUpdatesAndPrivateKeys() = runTest {
        withContext(Dispatchers.Default) {
            val namespace = "krossforge.workbench.test.${uuid()}"
            val prefs = createAppPreferences(namespace)
            val left = WorkbenchData(BrowserLedger(prefs), fakeClient()) { InMemorySecureStorage() }
            val right = WorkbenchData(BrowserLedger(createAppPreferences(namespace)), fakeClient()) { InMemorySecureStorage() }
            try {
                assertEquals(StorageMode.SharedBrowser, left.mode)
                val a = async { left.save(sampleConfig, key = KeyUpdate.Replace("synthetic-a", true)) }
                val b = async { right.save(sampleConfig, key = KeyUpdate.Replace("synthetic-b")) }
                val service = a.await()
                b.await()
                assertEquals(2, left.refresh().services.size)
                assertEquals(CredentialState.Session, service.credential)
                assertEquals(StorageIssue.MissingCredential, right.send(service.request()) {}.storageIssue)
                right.save(sampleConfig, service.target, KeyUpdate.Replace("synthetic-c"))
                assertEquals(StorageIssue.Stale, left.send(service.request()) {}.storageIssue)
                assertTrue(left.refresh().services.all { it.credential == CredentialState.Missing })
                assertFalse(assertNotNull(prefs.getString("snapshot")).contains("synthetic-"))
            } finally {
                left.close()
                right.close()
                prefs.clear()
            }
        }
    }

    @Test
    fun windowClearsHistoryWhileRequestRuns() = runTest {
        withContext(Dispatchers.Default) {
            val namespace = "krossforge.workbench.test.${uuid()}"
            val prefs = createAppPreferences(namespace)
            val started = CompletableDeferred<Unit>()
            val finish = CompletableDeferred<Unit>()
            val client = fakeClient {
                started.complete(Unit)
                finish.await()
                respond("", HttpStatusCode.Forbidden)
            }
            val repo = WorkbenchData(BrowserLedger(prefs), client) { InMemorySecureStorage() }
            try {
                val service = repo.save(sampleConfig, key = KeyUpdate.Replace("synthetic-a"))
                val running = async { repo.send(service.request()) {} }
                started.await()
                val cleared = CompletableDeferred<Boolean>()
                clearFromOtherWindow(WorkbenchLock, ":$namespace:snapshot") { cleared.complete(it) }
                assertTrue(cleared.await())
                finish.complete(Unit)
                assertEquals(StorageIssue.Stale, running.await().storageIssue)
                assertTrue(repo.refresh().history.isEmpty())
                assertEquals(1L, repo.refresh().epoch)
            } finally {
                finish.complete(Unit)
                repo.close()
                prefs.clear()
            }
        }
    }

    @Test
    fun runtimeQuotaFailureAndForeignDataNeverReplaceOriginal() = runTest {
        withContext(Dispatchers.Default) {
            val prefs = createAppPreferences("krossforge.workbench.test.${uuid()}")
            val repo = WorkbenchData(BrowserLedger(prefs), fakeClient()) { InMemorySecureStorage() }
            try {
                val target = repo.save(sampleConfig, key = KeyUpdate.Replace("old"))
                val original = prefs.getString("snapshot")
                val previous = rejectWrites()
                try {
                    expectIssue(StorageIssue.Unavailable) { repo.save(sampleConfig, target.target, KeyUpdate.Replace("new")) }
                    expectIssue(StorageIssue.Unavailable) { repo.clearHistory() }
                    assertEquals(StorageMode.MemoryOnly, browserLedger().mode)
                } finally {
                    restoreWrites(previous)
                }
                assertEquals(original, prefs.getString("snapshot"))
                assertEquals(null, repo.send(target.request()) {}.storageIssue)
                for (bad in listOf("broken", """{"version":9,"epoch":0,"providers":{},"runs":[]}""", "x".repeat(524289))) {
                    prefs.putString("snapshot", bad)
                    expectIssue(StorageIssue.ProtectedData) { repo.clearHistory() }
                    assertEquals(bad, prefs.getString("snapshot"))
                }
            } finally {
                repo.close()
                prefs.clear()
            }
        }
    }

    @Test
    fun oversizedCommitKeepsSharedSnapshotAndOtherNamespaces() = runTest {
        withContext(Dispatchers.Default) {
            val prefix = "krossforge.workbench.test.${uuid()}"
            val prefs = createAppPreferences(prefix)
            val other = createAppPreferences("$prefix.terminal")
            val store = BrowserLedger(prefs)
            try {
                other.putString("snapshot", "unchanged")
                History(store).clearHistory()
                val original = prefs.getString("snapshot")
                expectIssue(StorageIssue.Capacity) {
                    store.access { db ->
                        repeat(550) {
                            val id = uuid()
                            val config = Profile("test", "https://service.example/".padEnd(1024, 'a'), "model", false, 1, 0, false)
                            db.providers[id] = Entry(id, 1, config)
                        }
                    }
                }
                assertEquals(original, prefs.getString("snapshot"))
                assertEquals("unchanged", other.getString("snapshot"))
            } finally {
                prefs.clear()
                other.clear()
            }
        }
    }

    @Test
    fun missingLocksStartEmptyAndContentionDoesNotDowngrade() = runTest {
        withContext(Dispatchers.Default) {
            val original = hideLocks()
            try {
                val memory = browserLedger()
                assertEquals(StorageMode.MemoryOnly, memory.mode)
                assertTrue(memory.access { it.providers.isEmpty() })
            } finally {
                restoreLocks(original)
            }
            val store = browserLedger()
            val ready = CompletableDeferred<Unit>()
            val release = holdLock(WorkbenchLock) { ready.complete(Unit) }
            try {
                ready.await()
                expectIssue(StorageIssue.Busy) { store.access { } }
                assertEquals(StorageMode.SharedBrowser, store.mode)
            } finally {
                release()
            }
        }
    }
}

private fun clearFromOtherWindow(lock: String, key: String, done: (Boolean) -> Unit): Unit = js(
    """{
        const peer = window.open('about:blank', '_blank', 'popup,width=360,height=240');
        if (!peer) { done(false); return; }
        peer.navigator.locks.request(lock, () => {
            if (peer.document.visibilityState !== 'visible' || document.visibilityState !== 'visible') throw new Error();
            const data = JSON.parse(peer.localStorage.getItem(key));
            if (data.epoch !== 0 || data.version !== 1) throw new Error();
            data.epoch += 1;
            data.runs = [];
            peer.localStorage.setItem(key, JSON.stringify(data));
        }).then(() => { peer.close(); done(true); }, () => { peer.close(); done(false); });
    }""",
)

private fun holdLock(key: String, ready: () -> Unit): () -> Unit = js(
    """{
        let release;
        navigator.locks.request(key, () => new Promise(resolve => { release = resolve; ready(); }));
        return () => release();
    }""",
)

private fun rejectWrites(): JsAny = js(
    """{
        const prior = Storage.prototype.setItem;
        Storage.prototype.setItem = () => { throw new DOMException('fixture', 'QuotaExceededError'); };
        return prior;
    }""",
)

private fun restoreWrites(prior: JsAny): Unit = js("Storage.prototype.setItem = prior")
private fun hideLocks(): JsAny? = js(
    """{
        const prior = Object.getOwnPropertyDescriptor(navigator, 'locks');
        Object.defineProperty(navigator, 'locks', { configurable: true, value: undefined });
        return prior ?? null;
    }""",
)
private fun restoreLocks(prior: JsAny?): Unit = js(
    """{
        if (prior) Object.defineProperty(navigator, 'locks', prior);
        else delete navigator.locks;
    }""",
)
