package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.core.security.InMemorySecureStorage
import io.github.jiangwz.krossforge.core.security.SecretRemoval
import io.github.jiangwz.krossforge.core.security.SecureStorage
import io.github.jiangwz.krossforge.core.security.SecureStorageMode
import io.github.jiangwz.krossforge.core.security.StoredSecret
import io.github.jiangwz.krossforge.terminal.domain.CredentialState
import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import io.github.jiangwz.krossforge.terminal.domain.EndpointProbeStatus
import io.github.jiangwz.krossforge.terminal.domain.ProbeRecord
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TerminalRepositoryTest {
    private val first = Endpoint(name = "A", url = "https://a.example")
    private val second = Endpoint(name = "B", url = "https://b.example")
    private val rejected = ProbeRecord(EndpointProbeStatus.AuthFailed, 1, 2, 401)

    @Test
    fun unauthorizedClearsOnlyTheCredentialThatWasSent() = runTest {
        val entered = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val repository = repository { _, token ->
            assertEquals("old", token)
            entered.complete(Unit)
            resume.await()
            rejected
        }
        repository.save(first)
        repository.save(second)
        repository.setToken(first, "old")
        repository.setToken(second, "other")
        val pending = async { repository.probe(first.id) }
        entered.await()
        repository.setToken(first, "new")
        resume.complete(Unit)
        pending.await()
        assertEquals(CredentialState.SessionOnly, repository.credentialState(first.id))
        repository.setToken(first, "old")
        repository.probe(first.id)
        assertEquals(CredentialState.Missing, repository.credentialState(first.id))
        assertEquals(CredentialState.SessionOnly, repository.credentialState(second.id))
        assertEquals(2, repository.history(first.id).first().size)
        repository.close()
    }

    @Test
    fun deletingAndRecreatingAnIdDiscardsOldResponsesAndSecrets() = runTest {
        val entered = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val repository = repository { _, _ ->
            entered.complete(Unit)
            resume.await()
            rejected
         }
        repository.save(first)
        repository.setToken(first, "old")
        val pending = async { repository.probe(first.id) }
        entered.await()
        assertTrue(repository.delete(first.id))
        repository.save(first)
        repository.setToken(first, "replacement")
        resume.complete(Unit)
        pending.await()
        assertEquals(emptyList(), repository.history(first.id).first())
        assertEquals(CredentialState.SessionOnly, repository.credentialState(first.id))
        repository.save(first.copy(name = "新名称"))
        assertEquals(CredentialState.SessionOnly, repository.credentialState(first.id))
        repository.save(first.copy(url = second.url))
        assertEquals(CredentialState.Missing, repository.credentialState(first.id))
        repository.close()
    }

    @Test
    fun lockedStoreUsesSessionAndKeepsTargetUntilRemovalCanFinish() = runTest {
        val deviceSlot = SwitchableDeviceSlot()
        val sent = mutableListOf<String?>()
        val repository = repository({ deviceSlot }) { _, token ->
            sent += token
            rejected
        }
        repository.save(first)
        assertEquals(CredentialState.StoredOnDevice, repository.setToken(first, "persisted"))

        deviceSlot.locked = true
        repository.save(second)
        assertEquals(CredentialState.SessionOnly, repository.setToken(second, "session-only"))
        repository.probe(second.id)
        assertEquals(CredentialState.Missing, repository.credentialState(second.id))
        assertTrue(repository.delete(second.id))

        assertEquals(CredentialState.SessionOnly, repository.setToken(first, "session"))
        repository.probe(first.id)
        assertEquals(CredentialState.Unavailable, repository.credentialState(first.id))
        assertFalse(repository.delete(first.id))
        assertEquals(listOf(first), repository.endpoints().first())

        deviceSlot.locked = false
        assertTrue(repository.delete(first.id))
        assertTrue(repository.endpoints().first().isEmpty())
        assertEquals(listOf<String?>("session-only", "session"), sent)
        repository.close()
    }

    @Test
    fun cancellingPatrolDiscardsPendingChecksAndAllowsRestart() = runTest {
        val entered = CompletableDeferred<Unit>()
        val hold = CompletableDeferred<ProbeRecord>()
        val repository = repository { _, _ ->
            entered.complete(Unit)
            hold.await()
         }
        repository.save(first)
        val patrol = launch { repository.runPatrol() }
        entered.await()
        assertFailsWith<IllegalStateException> { repository.runPatrol() }
        patrol.cancelAndJoin()
        assertTrue(repository.history(first.id).first().isEmpty())
        val restarted = launch(start = CoroutineStart.UNDISPATCHED) { repository.runPatrol() }
        repository.close()
        restarted.join()
    }

    @Test
    fun staleEditorCannotBindItsTokenToAnotherWindowsUrl() = runTest {
        val store = MemoryStore()
        val owner = repository(store = store) { _, token ->
            assertEquals(null, token)
            rejected
        }
        val editor = repository(store = store) { _, _ -> error("不应发起探测") }
        owner.save(first)
        val form = owner.endpoints().first().single()
        editor.save(first.copy(url = second.url))
        assertFailsWith<IllegalStateException> { owner.setToken(form, "private") }
        assertEquals(CredentialState.Missing, owner.credentialState(first.id))
        owner.probe(first.id)
        owner.close()
        editor.close()
    }

    @Test
    fun changingAddressPreservesAnInterveningWriteToTheSharedSlot() = runTest {
        val slot = InMemorySecureStorage()
        val store = MemoryStore()
        val other = repository({ slot }, store) { _, token ->
            assertEquals("new", token)
            rejected
        }
        val moved = first.copy(url = second.url)
        val interleaved = object : TerminalStore by store {
            override suspend fun saveTarget(endpoint: Endpoint): TargetSaveOutcome {
                val outcome = store.saveTarget(endpoint)
                if (endpoint == moved) other.setToken(moved, "new")
                return outcome
            }
        }
        val owner = repository({ slot }, interleaved) { _, _ -> error("不应发起探测") }
        owner.save(first)
        owner.setToken(first, "old")
        owner.save(moved)
        other.probe(moved.id)
        owner.close()
        other.close()
    }

    @Test
    fun otherWindowCannotSendSessionTokenToAnEditedUrl() = runTest {
        val store = MemoryStore()
        val sent = mutableListOf<String?>()
        val owner = repository(store = store) { _, token ->
            sent += token
            rejected
        }
        val editor = repository(store = store) { _, _ -> error("不应发起探测") }
        owner.save(first)
        owner.setToken(first, "private")
        editor.save(first.copy(url = first.url + "/another-service"))
        assertEquals(CredentialState.Missing, owner.credentialState(first.id))
        owner.probe(first.id)
        assertEquals(listOf<String?>(null), sent)
        owner.close()
        editor.close()
    }

    @Test
    fun renamingWhileRequestIsRunningPreservesHistoryAndConditionalCleanup() = runTest {
        val entered = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val repository = repository { _, _ ->
            entered.complete(Unit)
            resume.await()
            rejected
        }
        repository.save(first)
        repository.setToken(first, "rejected")
        val pending = async { repository.probe(first.id) }
        entered.await()
        repository.save(first.copy(name = "新名称"))
        resume.complete(Unit)
        pending.await()
        assertEquals(CredentialState.Missing, repository.credentialState(first.id))
        assertEquals(listOf(rejected), repository.history(first.id).first())
        repository.close()
    }

    @Test
    fun rejectedTokenIsWithheldWhileDeviceRemovalNeedsRetry() = runTest {
        val backing = InMemorySecureStorage()
        var locked = true
        val slot = object : SecureStorage by backing {
            override suspend fun clearIfCurrent(stored: StoredSecret.Found): SecretRemoval =
                if (locked) SecretRemoval.Unavailable else backing.clearIfCurrent(stored)
        }
        val tokens = mutableListOf<String?>()
        val repository = repository({ slot }) { _, token ->
            tokens += token
            rejected
        }
        repository.save(first)
        repository.setToken(first, "invalid")
        repository.probe(first.id)
        assertEquals(CredentialState.Unavailable, repository.credentialState(first.id))
        repository.probe(first.id)
        locked = false
        assertEquals(CredentialState.Missing, repository.credentialState(first.id))
        assertEquals(listOf("invalid", null), tokens)
        repository.close()
    }

    @Test
    fun unavailableKeystoreWithoutSavedDeviceTokenAllowsUrlEditClearAndDelete() = runTest {
        val unavailable = object : SecureStorage {
            override val mode: SecureStorageMode = SecureStorageMode.DeviceKeystore
            override suspend fun read(): StoredSecret = StoredSecret.Unavailable
            override suspend fun save(value: String): Boolean = false
            override suspend fun saveForSession(value: String): StoredSecret.Found? = null
            override suspend fun clear(): Boolean = false
            override suspend fun clearIfCurrent(stored: StoredSecret.Found): SecretRemoval = SecretRemoval.Unavailable
        }
        val sent = mutableListOf<String?>()
        val repository = repository({ unavailable }) { _, token ->
            sent += token
            ProbeRecord(EndpointProbeStatus.Connected, 1, 2, 200)
        }
        repository.save(first)
        assertEquals(CredentialState.Missing, repository.credentialState(first.id))
        val moved = first.copy(url = second.url)
        repository.save(moved)
        assertEquals(listOf(moved), repository.endpoints().first())
        assertEquals(CredentialState.SessionOnly, repository.setToken(moved, "temp-token"))
        repository.probe(moved.id)
        assertEquals(listOf<String?>("temp-token"), sent)
        val back = moved.copy(url = first.url)
        repository.save(back)
        assertEquals(CredentialState.Missing, repository.credentialState(back.id))
        assertEquals(CredentialState.SessionOnly, repository.setToken(back, "temp-two"))
        assertTrue(repository.clearToken(back.id))
        assertEquals(CredentialState.Missing, repository.credentialState(back.id))
        assertTrue(repository.delete(back.id))
        assertTrue(repository.endpoints().first().isEmpty())
        repository.close()
    }

    @Test
    fun persistedDeviceTokenSurvivesTransientLockDuringUrlEditsWithoutLeakingOnUnlock() = runTest {
        val deviceSlot = SwitchableDeviceSlot()
        val sent = mutableListOf<String?>()
        val repository = repository({ deviceSlot }) { _, token ->
            sent += token
            ProbeRecord(EndpointProbeStatus.Connected, 1, 2, 200)
        }
        repository.save(first)
        assertEquals(CredentialState.StoredOnDevice, repository.setToken(first, "device-secret"))

        deviceSlot.locked = true
        assertFalse(repository.delete(first.id))
        assertEquals(listOf(first), repository.endpoints().first())
        val moved = first.copy(url = second.url)
        repository.save(moved)
        // 锁定时改址再改回原 URL，仍应令旧代数设备凭据永久失效。
        repository.save(first)

        deviceSlot.locked = false
        assertEquals(CredentialState.Missing, repository.credentialState(first.id))
        repository.probe(first.id)
        assertEquals(listOf<String?>(null), sent)
        assertTrue(repository.delete(first.id))
        repository.close()
    }

    private fun repository(
        slot: (String) -> SecureStorage = { InMemorySecureStorage() },
        store: TerminalStore = MemoryStore(),
        check: suspend (Endpoint, String?) -> ProbeRecord,
    ) = DefaultTerminalRepository(store, TerminalCredentials(slot), object : EndpointProbe {
        override suspend fun check(endpoint: Endpoint, token: String?): ProbeRecord = check.invoke(endpoint, token)
        override fun close() = Unit
    })

    private class MemoryStore : TerminalStore {
        private val targets = mutableMapOf<String, StoredEndpointState>()
        private val records = mutableMapOf<String, MutableList<ProbeRecord>>()
        override suspend fun states(): List<StoredEndpointState> = targets.values.toList()
        override suspend fun saveTarget(endpoint: Endpoint): TargetSaveOutcome {
            val previous = targets[endpoint.id]
            val urlChanged = previous != null && previous.endpoint.url != endpoint.url
            val nextGeneration = if (urlChanged) previous.credentialGeneration + 1L else (previous?.credentialGeneration ?: 0L)
            val current = StoredEndpointState(endpoint, previous?.hasDeviceToken ?: false, nextGeneration)
            targets[endpoint.id] = current
            return TargetSaveOutcome(previous, current)
        }

        override suspend fun updateDeviceToken(id: String, generation: Long, present: Boolean) {
            val current = targets[id] ?: return
            if (current.credentialGeneration == generation) targets[id] = current.copy(hasDeviceToken = present)
        }

        override suspend fun delete(id: String) {
            targets.remove(id)
            records.remove(id)
        }

        override suspend fun history(id: String) = records[id].orEmpty().toList()
        override suspend fun append(endpoint: Endpoint, record: ProbeRecord): Boolean {
            if (targets[endpoint.id]?.endpoint?.url != endpoint.url) return false
            records.getOrPut(endpoint.id) { mutableListOf() }.add(0, record)
            return true
        }

        override suspend fun clearHistory(id: String) {
            records.remove(id)
        }

        override fun close() = Unit
    }

    private class SwitchableDeviceSlot(private val backing: InMemorySecureStorage = InMemorySecureStorage()) : SecureStorage {
        var locked = false
        override val mode: SecureStorageMode = SecureStorageMode.DeviceKeystore
        override suspend fun read(): StoredSecret = if (locked) StoredSecret.Unavailable else backing.read()
        override suspend fun save(value: String): Boolean = if (locked) false else backing.save(value)
        override suspend fun saveForSession(value: String): StoredSecret.Found? =
            if (locked) null else backing.saveForSession(value)
        override suspend fun clear(): Boolean = if (locked) false else backing.clear()
        override suspend fun clearIfCurrent(stored: StoredSecret.Found): SecretRemoval =
            if (locked) SecretRemoval.Unavailable else backing.clearIfCurrent(stored)
    }
}
