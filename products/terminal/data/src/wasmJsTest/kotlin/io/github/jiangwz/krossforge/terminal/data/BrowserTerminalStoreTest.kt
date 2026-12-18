@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.core.preferences.InMemoryAppPreferences
import io.github.jiangwz.krossforge.core.preferences.createAppPreferences
import io.github.jiangwz.krossforge.core.security.InMemorySecureStorage
import io.github.jiangwz.krossforge.terminal.domain.CredentialState
import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import io.github.jiangwz.krossforge.terminal.domain.EndpointProbeStatus
import io.github.jiangwz.krossforge.terminal.domain.ProbeRecord
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.uuid.Uuid

class BrowserTerminalStoreTest {
    @Test
    fun rejectedAddressWriteRetainsTheOriginalSessionToken() = runTest {
        val preferences = createAppPreferences("krossforge.terminal.test.${Uuid.random()}")
        val store = BrowserTerminalStore(preferences)
        val probe = object : EndpointProbe {
            override suspend fun check(endpoint: Endpoint, token: String?): ProbeRecord = error("不应发起探测")
            override fun close() = Unit
        }
        val repository = DefaultTerminalRepository(store, TerminalCredentials { InMemorySecureStorage() }, probe)
        val target = Endpoint(name = "原目标", url = "https://a.example")
        try {
            repository.save(target)
            assertEquals(CredentialState.SessionOnly, repository.setToken(target, "session"))
            val originalLocks = restrictLocks(true)
            try {
                assertFailsWith<IllegalStateException> { repository.save(target.copy(url = "https://b.example")) }
            } finally {
                restoreLocks(originalLocks)
            }
            assertEquals(target, store.endpoints().single())
            assertEquals(CredentialState.SessionOnly, repository.credentialState(target.id))
        } finally {
            repository.close()
            preferences.clear()
        }
    }

    @Test
    fun legacyRecordRetainsUnknownFailureCause() = runTest {
        val id = Uuid.random().toString()
        val preferences = createAppPreferences("krossforge.terminal.test.$id")
        try {
            preferences.putString(
                "targets.v1",
                """{"$id":{"name":"A","url":"https://a.example","intervalSeconds":30,"timeoutMillis":2000,"slowMillis":1000,
                    "history":[{"status":"Unreachable","time":123,"latency":17,"httpStatus":null}]}}""",
            )
            BrowserTerminalStore(preferences).use {
                assertEquals(listOf(ProbeRecord(EndpointProbeStatus.Unreachable, 123, 17, null)), it.history(id))
            }
        } finally {
            preferences.clear()
        }
    }

    @Test
    fun preferencesReopenAndBoundEachHistory() = runTest {
        val namespace = "krossforge.terminal.test.${Uuid.random()}"
        try {
            verifyTerminalStore { BrowserTerminalStore(createAppPreferences(namespace)) }
        } finally {
            createAppPreferences(namespace).clear()
        }
    }

    @Test
    fun queuedWriterMergesTheOtherDocumentsCommitAndCancellationSkipsWrite() = runTest {
        val namespace = "krossforge.terminal.test.${Uuid.random()}"
        val preferences = createAppPreferences(namespace)
        val store = BrowserTerminalStore(preferences)
        val other = Endpoint(name = "另一窗口", url = "https://a.example")
        val local = Endpoint(name = "当前窗口", url = "https://b.example")
        try {
            store.save(other)
            val externalCommit = requireNotNull(preferences.getString("targets.v1"))
            val stale = other.copy(url = "https://previous.example")
            store.save(stale)
            val holder = suspendCoroutine { continuation ->
                holdLockInFrame(TerminalWriteLockName, { continuation.resume(it) }) {
                    continuation.resumeWithException(IllegalStateException("同源测试窗口无法获取锁"))
                }
            }
            val writer = launch(start = CoroutineStart.UNDISPATCHED) { store.save(local) }
            val pendingRecord = async(start = CoroutineStart.UNDISPATCHED) {
                store.append(stale, ProbeRecord(EndpointProbeStatus.Connected, 123, 10, 200))
            }
            try {
                assertFalse(writer.isCompleted)
                assertFalse(pendingRecord.isCompleted)
                val cancelled = launch(start = CoroutineStart.UNDISPATCHED) { store.delete(other.id) }
                cancelled.cancelAndJoin()
                preferences.putString("targets.v1", externalCommit)
            } finally {
                releaseFrameLock(holder)
            }
            writer.join()
            assertFalse(pendingRecord.await())
            assertEquals(emptyList(), store.history(other.id))
            // 再排队一次，确保先前被取消的删除即使曾留在锁队列中也有机会执行。
            store.clearHistory(local.id)
            assertEquals(setOf(other, local), store.endpoints().toSet())
        } finally {
            preferences.clear()
        }
    }

    @Test
    fun unavailableLockKeepsSharedValuesReadableAndAllowsIsolatedMemory() = runTest {
        val namespace = "krossforge.terminal.test.${Uuid.random()}"
        val preferences = createAppPreferences(namespace)
        val store = BrowserTerminalStore(preferences)
        val target = Endpoint(name = "保留目标", url = "https://a.example")
        try {
            store.save(target)
            for (rejectRequest in listOf(false, true)) {
                val original = restrictLocks(rejectRequest)
                try {
                    assertFailsWith<IllegalStateException> { store.delete(target.id) }
                    assertEquals(listOf(target), store.endpoints())
                    val isolated = BrowserTerminalStore(InMemoryAppPreferences())
                    isolated.save(target)
                    assertEquals(listOf(target), isolated.endpoints())
                } finally {
                    restoreLocks(original)
                }
            }
        } finally {
            preferences.clear()
        }
    }

    @Test
    fun malformedJsonAndUnknownProbeEnumsDegradeWithoutBreakingStore() = runTest {
        val validId = Uuid.random().toString()
        val namespace = "krossforge.terminal.test.${Uuid.random()}"
        val preferences = createAppPreferences(namespace)
        try {
            preferences.putString("targets.v1", "{not-valid-json")
            BrowserTerminalStore(preferences).use { store ->
                assertEquals(emptyList(), store.endpoints())
            }

            preferences.putString(
                "targets.v1",
                """{"bad-id":{"name":"损坏","url":"ftp://bad","intervalSeconds":30,"timeoutMillis":2000,"slowMillis":1000},
                    "$validId":{"name":"正常","url":"https://ok.example","intervalSeconds":30,"timeoutMillis":2000,"slowMillis":1000,
                    "history":[{"status":"FutureStatus","time":10,"latency":5,"httpStatus":429,"transportFailure":"FutureCause"}]}}""",
            )
            BrowserTerminalStore(preferences).use { store ->
                val expectedValid = Endpoint(id = validId, name = "正常", url = "https://ok.example", timeoutMillis = 2_000)
                assertEquals(listOf(expectedValid), store.endpoints())
                assertEquals(
                    listOf(ProbeRecord(EndpointProbeStatus.Unknown, 10, 5, 429, null)),
                    store.history(validId),
                )
                val second = Endpoint(name = "新增", url = "https://added.example")
                store.save(second)
                assertEquals(setOf(validId, second.id), store.endpoints().map { it.id }.toSet())
            }
        } finally {
            preferences.clear()
        }
    }
}

private fun holdLockInFrame(name: String, acquired: (JsAny) -> Unit, failed: () -> Unit): Unit = js(
    """{
        const frame = document.createElement('iframe');
        document.body.appendChild(frame);
        frame.contentWindow.navigator.locks.request(name, () => new Promise(resolve => {
            acquired({ frame, resolve });
        })).then(() => frame.remove(), () => { frame.remove(); failed(); });
    }""",
)

private fun releaseFrameLock(holder: JsAny): Unit = js("holder.resolve()")

private fun restrictLocks(rejectRequest: Boolean): JsAny? = js(
    """{
        const original = Object.getOwnPropertyDescriptor(navigator, 'locks');
        const value = rejectRequest ? { request: () => Promise.reject(new Error()) } : undefined;
        Object.defineProperty(navigator, 'locks', { configurable: true, value });
        return original ?? null;
    }""",
)

private fun restoreLocks(original: JsAny?): Unit = js(
    """{
        if (original) Object.defineProperty(navigator, 'locks', original);
        else delete navigator.locks;
    }""",
)
