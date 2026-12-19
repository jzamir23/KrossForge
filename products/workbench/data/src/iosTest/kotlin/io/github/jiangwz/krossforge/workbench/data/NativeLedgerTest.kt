package io.github.jiangwz.krossforge.workbench.data

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import io.github.jiangwz.krossforge.workbench.data.db.WorkbenchDatabase
import io.github.jiangwz.krossforge.workbench.domain.KeyUpdate
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.test.runTest
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalForeignApi::class)
class NativeLedgerTest {
    @Test
    fun newerNativeSchemaIsProtectedAcrossReopen() = runTest {
        val name = "future-${uuid()}.db"
        val path = NSTemporaryDirectory()
        try {
            val driver = NativeSqliteDriver(WorkbenchDatabase.Schema, name, onConfiguration = { config ->
                config.copy(extendedConfig = config.extendedConfig.copy(basePath = path))
            })
            try {
                driver.execute(null, "PRAGMA user_version = 42", 0).value
            } finally {
                driver.close()
            }
            repeat(2) {
                expectIssue(StorageIssue.ProtectedData) { History(nativeLedger(name, path)).clearHistory() }
            }
        } finally {
            removeFixture(path, name)
        }
    }

    @Test
    fun nativeDriverReopensWithForeignKeysAndWithoutBodies() = runTest {
        val name = "fixture-${uuid()}.db"
        val path = NSTemporaryDirectory()
        val slot = FixtureSlot()
        try {
            WorkbenchData(nativeLedger(name, path), fakeClient()) { slot }.use { repo ->
                val service = repo.save(sampleConfig, key = KeyUpdate.Replace("synthetic", true))
                assertNull(repo.send(service.request()) {}.storageIssue)
                assertEquals("private-output", repo.refresh().history.single().snapshot.output)
            }
            WorkbenchData(nativeLedger(name, path), fakeClient()) { slot }.use { repo ->
                val state = repo.refresh()
                assertNull(state.history.single().snapshot.output)
                repo.remove(state.services.single().target)
                assertTrue(repo.refresh().history.isEmpty())
            }
        } finally {
            removeFixture(path, name)
        }
    }

    private fun removeFixture(path: String, name: String) {
        for (suffix in listOf("", "-wal", "-shm", "-journal")) {
            NSFileManager.defaultManager.removeItemAtPath("$path/$name$suffix", null)
        }
    }
}
