package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.workbench.domain.KeyUpdate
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
            for (suffix in listOf("", "-wal", "-shm", "-journal")) {
                NSFileManager.defaultManager.removeItemAtPath("$path/$name$suffix", null)
            }
        }
    }
}
