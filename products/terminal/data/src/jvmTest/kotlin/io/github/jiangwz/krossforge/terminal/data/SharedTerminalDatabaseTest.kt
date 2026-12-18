package io.github.jiangwz.krossforge.terminal.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.jiangwz.krossforge.core.security.InMemorySecureStorage
import io.github.jiangwz.krossforge.terminal.data.db.TerminalDatabase
import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import io.github.jiangwz.krossforge.terminal.domain.EndpointProbeStatus
import io.github.jiangwz.krossforge.terminal.domain.ProbeRecord
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SharedTerminalDatabaseTest {
    private val first = Endpoint(name = "A", url = "https://a.example", intervalSeconds = 15)
    private val moved = first.copy(url = "https://b.example")
    private val result = ProbeRecord(EndpointProbeStatus.Connected, 123, 10, 200)

    @Test
    fun patrolTracksAnotherConnectionsEditsAndStopsWhenClosed() = runTest {
        withStores { reader, writer ->
            val visited = mutableListOf<String>()
            val owner = repository(reader) { visited += it.url }
            val editor = repository(writer)
            owner.save(first)
            val patrol = launch { owner.runPatrol() }
            runCurrent()
            assertEquals(listOf(first.url), visited)
            editor.save(moved)
            advanceTimeBy(15_001)
            assertEquals(listOf(first.url, moved.url), visited)
            editor.delete(first.id)
            advanceTimeBy(30_000)
            assertEquals(listOf(first.url, moved.url), visited)
            editor.save(first)
            advanceTimeBy(10_000)
            assertEquals(first.url, visited.last())
            owner.close()
            runCurrent()
            assertTrue(patrol.isCompleted)
            editor.close()
        }
    }

    @Test
    fun historySubscriberSeesExternalAppendAndClear() = runTest {
        withStores { reader, writer ->
            val owner = repository(reader)
            val editor = repository(writer)
            editor.save(first)
            val history = mutableListOf<List<ProbeRecord>>()
            val collector = launch { owner.history(first.id).collect { history += it } }
            runCurrent()
            editor.probe(first.id)
            advanceTimeBy(10_000)
            editor.clearHistory(first.id)
            advanceTimeBy(10_000)
            assertEquals(listOf(emptyList(), listOf(result), emptyList()), history)
            collector.cancelAndJoin()
            owner.close()
            editor.close()
        }
    }

    @Test
    fun urlChangeBetweenProbeAndWriteDiscardsTheOldResponse() = runTest {
        withStores { reader, writer ->
            val editor = repository(writer)
            val interleaved = object : TerminalStore by reader {
                override suspend fun append(endpoint: Endpoint, record: ProbeRecord): Boolean {
                    editor.save(moved)
                    return reader.append(endpoint, record)
                }
            }
            val owner = repository(interleaved)
            owner.save(first)
            assertEquals(result, owner.probe(first.id))
            assertEquals(moved, editor.endpoints().first().single())
            assertTrue(editor.history(first.id).first().isEmpty())
            owner.close()
            editor.close()
        }
    }

    private fun repository(store: TerminalStore, onProbe: (Endpoint) -> Unit = {}) =
        DefaultTerminalRepository(store, TerminalCredentials { InMemorySecureStorage() }, object : EndpointProbe {
            override suspend fun check(endpoint: Endpoint, token: String?): ProbeRecord {
                onProbe(endpoint)
                return result
            }

            override fun close() = Unit
        })

    private suspend fun TestScope.withStores(action: suspend (TerminalStore, TerminalStore) -> Unit) {
        val path = Files.createTempFile("terminal-shared", ".db")
        val dispatcher = StandardTestDispatcher(testScheduler)
        fun open() = SqlTerminalStore(dispatcher) {
            JdbcSqliteDriver(url = "jdbc:sqlite:${path.toAbsolutePath()}", schema = TerminalDatabase.Schema)
        }
        try {
            open().use { reader -> open().use { writer -> action(reader, writer) } }
        } finally {
            Files.deleteIfExists(path)
        }
    }
}
