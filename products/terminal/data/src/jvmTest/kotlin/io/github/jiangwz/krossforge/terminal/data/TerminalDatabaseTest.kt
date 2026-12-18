package io.github.jiangwz.krossforge.terminal.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.jiangwz.krossforge.terminal.data.db.TerminalDatabase
import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import io.github.jiangwz.krossforge.terminal.domain.EndpointProbeStatus
import io.github.jiangwz.krossforge.terminal.domain.ProbeRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TerminalDatabaseTest {
    @Test
    fun fileStoreReopensAndBoundsEachHistory() = runTest {
        val path = Files.createTempFile("terminal-store", ".db")
        try {
            verifyTerminalStore { createTerminalStore(path) }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun upgradesPopulatedV1FileThroughProductionDriver() = runTest {
        val path = Files.createTempFile("terminal-v1", ".db")
        val id = "35a32806-ea6b-4858-b9f2-4e1f06e366c0"
        try {
            assertNotNull(javaClass.getResourceAsStream("/1.db")).use { source ->
                Files.newOutputStream(path).use(source::copyTo)
            }
            DriverManager.getConnection("jdbc:sqlite:$path").use { db ->
                db.createStatement().use { statement ->
                    statement.executeQuery("PRAGMA user_version").use {
                        assertTrue(it.next())
                        assertEquals(1, it.getInt(1))
                    }
                    statement.executeUpdate("INSERT INTO endpoint VALUES ('$id', 'v1', 'https://service.example', 30, 2000, 1000)")
                    statement.executeUpdate("INSERT INTO probe_record VALUES (1, '$id', 'Unreachable', 123, 17, NULL)")
                }
            }

            createTerminalStore(path).use { store ->
                val migrated = store.endpoints().single()
                assertEquals(id, migrated.id)
                assertEquals("", migrated.notes)
                assertEquals(listOf(ProbeRecord(EndpointProbeStatus.Unreachable, 123, 17, null)), store.history(id))
                store.save(migrated.copy(notes = "升级后可编辑"))
            }
            assertEquals(3, readSchemaVersion(path))
            createTerminalStore(path).use { assertEquals("升级后可编辑", it.endpoints().single().notes) }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun foreignKeysAndUnknownEnumsRemainSafeAcrossInPlaceEdits() = runTest {
        val path = Files.createTempFile("terminal-fk", ".db")
        val target = Endpoint(name = "FK", url = "https://fk.example")
        val record = ProbeRecord(EndpointProbeStatus.Connected, 100, 12, 200)
        try {
            val driver = JdbcSqliteDriver(
                url = "jdbc:sqlite:${path.toAbsolutePath()}",
                properties = Properties().apply { setProperty("foreign_keys", "true") },
                schema = TerminalDatabase.Schema,
            )
            SqlTerminalStore(Dispatchers.IO) { driver }.use { store ->
                store.save(target)
                assertTrue(store.append(target, record))
                // 外键开启时原地编辑目标不得触发级联删除冲突。
                store.save(target.copy(name = "FK 更新后", url = "https://fk-next.example"))
                assertEquals(listOf(record), store.history(target.id))
            }
            DriverManager.getConnection("jdbc:sqlite:$path").use { db ->
                db.createStatement().use { statement ->
                    statement.executeUpdate(
                        "INSERT INTO probe_record (endpoint_id, status, checked_at, latency, http_status, transport_failure) " +
                            "VALUES ('${target.id}', 'FutureStatus', 200, 9, 418, 'FutureCause')",
                    )
                }
            }
            createTerminalStore(path).use { store ->
                val unknownFirst = store.history(target.id).first()
                assertEquals(ProbeRecord(EndpointProbeStatus.Unknown, 200, 9, 418, null), unknownFirst)
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    private fun readSchemaVersion(path: Path): Int = DriverManager.getConnection("jdbc:sqlite:$path").use { db ->
        db.createStatement().use { statement ->
            statement.executeQuery("PRAGMA user_version").use { result ->
                assertTrue(result.next())
                result.getInt(1)
            }
        }
    }
}
