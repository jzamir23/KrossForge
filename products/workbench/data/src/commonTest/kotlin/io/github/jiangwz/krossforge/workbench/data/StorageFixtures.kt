package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.core.security.SecretRemoval
import io.github.jiangwz.krossforge.core.security.SecureStorage
import io.github.jiangwz.krossforge.core.security.SecureStorageMode
import io.github.jiangwz.krossforge.core.security.StoredSecret
import io.github.jiangwz.krossforge.workbench.domain.ChatOptions
import io.github.jiangwz.krossforge.workbench.domain.ChatRequest
import io.github.jiangwz.krossforge.workbench.domain.Service
import io.github.jiangwz.krossforge.workbench.domain.ServiceConfig
import io.github.jiangwz.krossforge.workbench.domain.StorageFailure
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import io.github.jiangwz.krossforge.workbench.domain.StorageMode
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

internal val sampleConfig = ServiceConfig("网关", "https://service.example/chat", "fixture", true)
internal fun Service.request(text: String = "private-prompt") = ChatRequest(uuid(), target, model, text, ChatOptions(false))

internal fun fakeClient(handler: MockRequestHandler = {
    respond(
        """{"choices":[{"message":{"content":"private-output"},"finish_reason":"stop"}]}""",
        headers = headersOf(HttpHeaders.ContentType, "application/json"),
    )
}): HttpClient = HttpClient(MockEngine(handler)) { chatPolicy() }

internal suspend fun expectIssue(issue: StorageIssue, action: suspend () -> Unit) {
    assertEquals(issue, assertFailsWith<StorageFailure> { action() }.issue)
}

internal class TestLedger : LedgerStore {
    var state = Ledger()
    var writesDisabled = false
    override val mode = StorageMode.Database
    override suspend fun <T> slot(id: String, action: suspend () -> T): T = action()
    override suspend fun <T> access(change: (Ledger) -> T): T {
        val copy = state.edit()
        val value = change(copy)
        if (copy != state && writesDisabled) fail(StorageIssue.Unavailable)
        state = copy.validate()
        return value
    }
}

internal class FixtureSlot : SecureStorage {
    override val mode = SecureStorageMode.DeviceKeystore
    var saved: String? = null
    var locked = false
    var refuse = false
    var replace = false
    var writes = 0
    var beforeClear: () -> Unit = {}

    override suspend fun read() = if (locked) StoredSecret.Unavailable else saved?.let { StoredSecret.Found(it) } ?: StoredSecret.Missing
    override suspend fun clear(): Boolean = error("禁止无条件清除")
    override suspend fun save(value: String): Boolean {
        writes++
        if (!refuse) saved = value
        return !refuse
    }

    override suspend fun clearIfCurrent(stored: StoredSecret.Found): SecretRemoval {
        if (replace) saved = "unrecognized"
        if (stored.value != saved) return SecretRemoval.Replaced
        beforeClear()
        saved = null
        return SecretRemoval.Absent
    }
}
