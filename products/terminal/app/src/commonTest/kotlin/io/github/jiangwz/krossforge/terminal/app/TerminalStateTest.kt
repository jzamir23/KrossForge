package io.github.jiangwz.krossforge.terminal.app

import io.github.jiangwz.krossforge.terminal.app.resources.Res
import io.github.jiangwz.krossforge.terminal.app.resources.allStringResources
import io.github.jiangwz.krossforge.terminal.domain.CredentialState
import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import io.github.jiangwz.krossforge.terminal.domain.EndpointProbeStatus
import io.github.jiangwz.krossforge.terminal.domain.HostNetworkStatus
import io.github.jiangwz.krossforge.terminal.domain.ProbeRecord
import io.github.jiangwz.krossforge.terminal.domain.ProbeTransportFailure
import io.github.jiangwz.krossforge.terminal.domain.TerminalRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TerminalStateTest {
    private val endpoint = Endpoint(name = "private-name", url = "https://private.example/path?secret=hidden", notes = "private-note")
    private val unknown = ProbeRecord(EndpointProbeStatus.Unknown, 1000, 7, null)

    @Test
    fun editorValidatesThresholdsAndPreservesIdentity() {
        val draft = Draft(endpoint)
        assertEquals(endpoint, draft.validate(endpoint, ""))
        assertNull(draft.copy(url = "http://example.org").validate(null, ""))
        assertNotNull(draft.copy(url = "http://127.0.0.1").validate(null, ""))
        assertNull(draft.copy(timeout = "xxx").validate(null, ""))
        assertNull(draft.copy(slow = "5001").validate(null, ""))
        assertNull(draft.copy(name = " ").validate(null, ""))
        assertNull(draft.validate(null, "a".repeat(513)))
        assertNull(draft.validate(null, "a b"))
        assertEquals(endpoint.id, draft.copy(name = "New").validate(endpoint, "a".repeat(512))?.id)
    }

    @Test
    fun localPermissionOnlyAppliesToLanAddresses() {
        assertFalse(endpoint.requiresLanAccess)
        assertFalse(endpoint.copy(url = "http://localhost:9000").requiresLanAccess)
        assertFalse(endpoint.copy(url = "http://127.0.0.2:8080").requiresLanAccess)
        assertFalse(endpoint.copy(url = "http://[::1]:8080").requiresLanAccess)
        assertFalse(endpoint.copy(url = "http://[0:0:0:0:0:0:0:1]:8080").requiresLanAccess)
        assertFalse(endpoint.copy(url = "http://[::0001]").requiresLanAccess)
        assertTrue(endpoint.copy(url = "http://192.168.1.1").requiresLanAccess)
        assertTrue(endpoint.copy(url = "https://[fd00::1]").requiresLanAccess)
    }

    @Test
    fun onlyOpaqueWebFailuresUseBrowserHints() {
        assertEquals(Failure.Opaque, unknown.failure(HostNetworkStatus.Online, true))
        assertEquals(Failure.Offline, unknown.failure(HostNetworkStatus.Offline, true))
        assertEquals(Failure.Other, unknown.failure(HostNetworkStatus.Offline, false))
        assertEquals(Failure.Other, unknown.copy(httpStatus = 404).failure(HostNetworkStatus.Offline, true))
        val timeout = unknown.copy(transportFailure = ProbeTransportFailure.Timeout)
        assertEquals(Failure.Timeout, timeout.failure(HostNetworkStatus.Offline, true))
    }

    @Test
    fun summaryOmitsAllUserDataAndFindsLatestErrorAfterRecovery() {
        val healthy = ProbeRecord(EndpointProbeStatus.Connected, 2000, 38, 200)
        val target = Target(endpoint, listOf(healthy, unknown))
        val text = target.diagnostic()
        assertTrue("100%" in text && "38 ms" in text)
        assertEquals(unknown, target.error)
        listOf("private", "example", "path", "secret", "hidden", endpoint.id).forEach { assertFalse(it in text) }
        assertEquals("—", Target(endpoint, emptyList()).summary.availabilityText())
    }

    @Test
    fun staleEditCannotOverwriteNewAddressOrCredential() = runTest {
        val repository = FakeRepository()
        val changed = endpoint.copy(url = "https://other.example")
        repository.save(changed)
        assertEquals(Notice.Stale, repository.saveDraft(endpoint, endpoint, "sample"))
        assertEquals(changed, repository.endpoints().first().single())
        assertEquals(0, repository.writes)
    }

    @Test
    fun reportsSessionFallbackAndPartialSaveWithoutDuplicatingTarget() = runTest {
        val repository = FakeRepository()
        assertTrue(repository.dashboard().first().targets.isEmpty())
        assertEquals(Notice.Session, repository.saveDraft(null, endpoint, "sample"))
        assertNull(repository.saveDraft(endpoint, endpoint, ""))
        assertEquals(1, repository.writes)
        repository.locked = true
        val renamed = endpoint.copy(name = "new")
        assertEquals(Notice.TokenFailed, repository.saveDraft(endpoint, renamed, "sample"))
        assertEquals(renamed, repository.dashboard().first().targets.single().endpoint)
    }

    @Test
    fun errorAndCancellationAreNeverConvertedToStorageFailure() = runTest {
        assertFailsWith<CancellationException> { attempt<Unit> { throw CancellationException() } }
        assertFailsWith<AssertionError> { attempt<Unit> { throw AssertionError("fatal") } }
    }

    @Test
    fun timestampPadsWholeMinutesWithSeconds() {
        assertEquals("—", timestamp(null))
        val formatted = timestamp(60_000L)
        assertEquals(19, formatted.length)
        assertTrue(formatted.endsWith(":00"))
    }

    @Test
    fun resourcesHaveMatchingLanguageKeys() {
        val keys = Res.allStringResources.keys
        val base = keys.filterNot { it.startsWith("zh_") || it.startsWith("ja_") }.toSet()
        assertTrue("add_target" in base)
        assertEquals(base + base.map { "zh_$it" } + base.map { "ja_$it" }, keys)
    }
}

private class FakeRepository : TerminalRepository {
    private val targets = MutableStateFlow(emptyList<Endpoint>())
    var writes = 0
    var locked = false

    override fun endpoints() = targets

    override fun history(id: String) = flowOf(emptyList<ProbeRecord>())

    override suspend fun save(endpoint: Endpoint) {
        targets.value = listOf(endpoint)
    }

    override suspend fun setToken(endpoint: Endpoint, token: String): CredentialState {
        check(!locked)
        writes++
        return CredentialState.SessionOnly
    }

    override suspend fun credentialState(id: String) = error("未调用")

    override suspend fun clearToken(id: String) = error("未调用")

    override suspend fun delete(id: String) = error("未调用")

    override suspend fun clearHistory(id: String) = error("未调用")

    override suspend fun probe(id: String) = error("未调用")

    override suspend fun runPatrol() = error("未调用")

    override fun close() = Unit
}
