package io.github.jiangwz.krossforge.workbench.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.jiangwz.krossforge.workbench.data.db.WorkbenchDatabase
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.CredentialState
import io.github.jiangwz.krossforge.workbench.domain.KeyUpdate
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

internal fun databaseTest(block: suspend (Path, SqlLedger) -> Unit) {
    val root = Files.createTempDirectory("workbench-")
    try {
        val file = root.resolve("workbench.db")
        val store = desktopLedger(file, DesktopGuard(root.resolve("locks")))
        runBlocking { block(file, store) }
    } finally {
        check(root.toFile().deleteRecursively())
    }
}

internal fun Path.sql(statement: String) {
    DriverManager.getConnection("jdbc:sqlite:$this").use { db -> db.createStatement().use { it.execute(statement) } }
}

class SqlLedgerTest {
    @Test
    fun migratesPopulatedVersionOneAndRestoresOnlySummaries() = databaseTest { path, store ->
        val id = uuid()
        assertNotNull(javaClass.getResourceAsStream("/1.db")).use { Files.copy(it, path) }
        val profile = Profile("v1", sampleConfig.endpoint, "fixture", true, 1, 0, false)
        path.sql("INSERT INTO provider VALUES ('$id', 1, '${Json.encodeToString(profile)}')")
        val slot = FixtureSlot()
        WorkbenchData(store, fakeClient()) { slot }.use { repo ->
            val old = repo.refresh().services.single()
            assertEquals(id, old.target.providerId)
            val service = repo.save(sampleConfig, old.target, KeyUpdate.Replace("private-key", true))
            val run = repo.send(service.request()) {}
            assertIs<ChatResult.Attempt>(run.result)
            assertEquals("private-output", repo.refresh().history.single().snapshot.output)
        }
        assertFalse(Files.readAllBytes(path).decodeToString().contains("private-"))
        WorkbenchData(store, fakeClient()) { slot }.use { repo ->
            val workspace = repo.refresh()
            val item = workspace.history.single().snapshot
            assertEquals(null, item.request)
            assertEquals(null, item.output)
            assertEquals("fixture", item.summary.target.model)
            assertEquals(CredentialState.Device, workspace.services.single().credential)
            repo.clearHistory()
            assertEquals(1L, repo.refresh().epoch)
            assertNotNull(slot.saved)
            repo.remove(workspace.services.single().target)
        }
        assertTrue(store.access { it.providers.isEmpty() && it.runs.isEmpty() })
    }

    @Test
    fun clearingOneProductPreservesSiblingFilesAndCredentialSlots() = databaseTest { path, store ->
        val otherFiles = listOf("explorer.db", "terminal.db").map { path.resolveSibling(it) }
        otherFiles.forEach { Files.writeString(it, "sibling") }
        val others = listOf("showcase", "terminal").associate { "io.github.jiangwz.krossforge.$it.security" to FixtureSlot() }
        others.values.forEach { it.save("unchanged") }
        val slots = others.toMutableMap()
        WorkbenchData(store, fakeClient()) { id -> slots.getOrPut("$SecurityService/provider-$id") { FixtureSlot() } }.use { repo ->
            val first = repo.save(sampleConfig, key = KeyUpdate.Replace("first", true))
            val second = repo.save(sampleConfig, key = KeyUpdate.Replace("second", true))
            repo.send(first.request()) {}
            repo.clearHistory()
            repo.remove(first.target)
            assertEquals(null, repo.send(second.request()) {}.storageIssue)
            assertEquals(1, repo.refresh().history.size)
        }
        otherFiles.forEach { assertEquals("sibling", Files.readString(it)) }
        others.values.forEach { assertEquals("unchanged", it.saved) }
    }

    @Test
    fun preservesUnknownSchemasAndMalformedData() = databaseTest { path, store ->
        store.access { }
        path.sql("PRAGMA user_version = 42")
        expectIssue(StorageIssue.ProtectedData) { History(store).clearHistory() }
        path.sql("PRAGMA user_version = 2")
        path.sql("INSERT INTO provider VALUES ('${uuid()}', 1, 'malformed', NULL)")
        val before = Files.readAllBytes(path)
        expectIssue(StorageIssue.ProtectedData) { History(store).clearHistory() }
        assertTrue(before.contentEquals(Files.readAllBytes(path)))
    }

    @Test
    fun rollbackAndLostCommitReplyAreDistinct() = databaseTest { file, store ->
        store.access { }
        file.sql("CREATE TRIGGER rollback_epoch BEFORE UPDATE ON history_state BEGIN SELECT RAISE(ABORT, 'fixture'); END")
        expectIssue(StorageIssue.Unavailable) { History(store).clearHistory() }
        assertEquals(0L, store.access { it.epoch })
        file.sql("DROP TRIGGER rollback_epoch")
        var lose = true
        var refuseReopen = false
        val broken = SqlLedger(Dispatchers.IO, file.toString(), DesktopGuard(file.parent.resolve("locks"))) {
            if (!lose && refuseReopen) error("核对连接不可用")
            val props = Properties().apply { setProperty("foreign_keys", "on") }
            val actual = JdbcSqliteDriver("jdbc:sqlite:$file", props, WorkbenchDatabase.Schema)
            object : SqlDriver by actual {
                override fun close() {
                    actual.close()
                    if (lose) {
                        lose = false
                        error("模拟提交后回执丢失")
                    }
                }
            }
        }
        History(broken).clearHistory()
        assertEquals(1L, store.access { it.epoch })
        lose = true
        refuseReopen = true
        expectIssue(StorageIssue.Unconfirmed) { History(broken).clearHistory() }
        assertEquals(2L, store.access { it.epoch })
    }

    @Test
    fun sameJvmRejectsOverlappingSlotsAndReleasesOnCancellation() = databaseTest { path, store ->
        val id = uuid()
        val other = desktopLedger(path.resolveSibling("another.db"), DesktopGuard(path.parent.resolve("locks")))
        val acquired = CompletableDeferred<Unit>()
        kotlinx.coroutines.coroutineScope {
            val task = launch {
                store.slot(id) {
                    acquired.complete(Unit)
                    awaitCancellation()
                }
            }
            acquired.await()
            expectIssue(StorageIssue.Busy) { other.slot(id) { error("不应进入") } }
            other.slot(uuid()) { }
            task.cancelAndJoin()
            other.slot(id) { }
        }
    }
}
