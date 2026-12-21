package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.core.security.SecretRemoval
import io.github.jiangwz.krossforge.core.security.SecureStorage
import io.github.jiangwz.krossforge.core.security.SecureStorageMode
import io.github.jiangwz.krossforge.core.security.StoredSecret
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.CredentialState
import io.github.jiangwz.krossforge.workbench.domain.KeyUpdate
import io.github.jiangwz.krossforge.workbench.domain.StorageFailure
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 仅在隔离临时目录跨测试进程模拟设备安全区，内容只允许合成凭据。 */
private class DiskFixture(private val file: Path, private val checkpoint: (String) -> Unit = {}) : SecureStorage {
    override val mode = SecureStorageMode.DeviceKeystore

    override suspend fun read(): StoredSecret {
        val value = if (Files.exists(file)) StoredSecret.Found(Files.readString(file)) else StoredSecret.Missing
        checkpoint("read")
        return value
    }

    override suspend fun save(value: String): Boolean {
        Files.writeString(file, value)
        checkpoint("written")
        return true
    }

    override suspend fun clear(): Boolean = error("不应无条件删除")

    override suspend fun clearIfCurrent(stored: StoredSecret.Found): SecretRemoval {
        if (Files.readString(file) != stored.value) return SecretRemoval.Replaced
        Files.delete(file)
        checkpoint("cleared")
        return SecretRemoval.Absent
    }
}

internal object Worker {
    @JvmStatic
    fun main(args: Array<String>) = runBlocking {
        val path = Path.of(args[0])
        val operation = args[1]
        val store = desktopLedger(path, DesktopGuard(path.parent.resolve("locks")))
        val vault = DiskFixture(path.resolveSibling("synthetic")) { point ->
            if (point == operation) waitAtBarrier(path)
        }
        val client = fakeClient {
            waitAtBarrier(path)
            respond("", HttpStatusCode.Forbidden)
        }
        WorkbenchData(store, client) { vault }.use { repo ->
            val target = repo.refresh().services.single()
            when (operation) {
                "clear" -> repo.clearHistory()
                "finish" -> check(repo.send(target.request()) {}.storageIssue == StorageIssue.Stale)
                "lock" -> store.access { waitAtBarrier(path) }
                else -> {
                    repo.save(sampleConfig, target.target, KeyUpdate.Replace("second", true))
                    Unit
                }
            }
        }
    }

    private fun waitAtBarrier(path: Path) {
        Files.createFile(path.resolveSibling("ready"))
        check(System.`in`.read() == 1)
    }
}

private suspend fun child(file: Path, task: String, barrier: (suspend (Process) -> Unit)? = null) {
    val loader = Worker::class.java.classLoader as? URLClassLoader
    val classpath = loader?.getURLs()?.joinToString(File.pathSeparator) { File(it.toURI()).path }
        ?: System.getProperty("java.class.path")
    val args = file.resolveSibling("worker.args")
    Files.writeString(args, "-cp \"" + classpath.replace('\\', '/') + "\"")
    val java = Path.of(System.getProperty("java.home"), "bin", "java")
    val ready = file.resolveSibling("ready")
    Files.deleteIfExists(ready)
    val process = ProcessBuilder(java.toString(), "@$args", Worker::class.java.name, file.toString(), task)
        .redirectErrorStream(true).redirectOutput(file.resolveSibling("log").toFile()).start()
    try {
        if (barrier != null) {
            withTimeout(30000) {
                while (process.isAlive && !Files.exists(ready)) delay(20)
            }
            check(Files.exists(ready)) { Files.readString(file.resolveSibling("log")).take(400) }
            barrier(process)
        }
        check(process.waitFor(30, TimeUnit.SECONDS))
        if (task == "clear" || task == "finish") {
            check(process.exitValue() == 0) { Files.readString(file.resolveSibling("log")).take(400) }
        }
    } finally {
        process.destroyForcibly().waitFor(10, TimeUnit.SECONDS)
    }
}

// 强制终止后，进程退出通知可能早于系统释放文件锁。探测时不访问数据库或凭据。
private suspend fun SqlLedger.slotAvailable(id: String): Boolean = try {
    slot(id) { true }
} catch (failure: StorageFailure) {
    if (failure.issue != StorageIssue.Busy) throw failure
    false
}

private suspend fun SqlLedger.awaitSlotRelease(id: String, step: String) {
    val released = withTimeoutOrNull(2_000) {
        while (!slotAvailable(id)) delay(20)
        true
    }
    assertTrue(released == true, "子进程在 $step 退出后，凭据槽位锁未在 2 秒内释放")
}

class ProcessLedgerTest {
    @Test
    fun otherProcessCannotTouchSlotAndKilledWriterRecoversAtEachCheckpoint() {
        for (step in listOf("read", "cleared", "written")) {
            databaseTest { file, store ->
                val slot = DiskFixture(file.resolveSibling("synthetic"))
                WorkbenchData(store, fakeClient()) { slot }.use { repo ->
                    val old = repo.save(sampleConfig, key = KeyUpdate.Replace("first", true))
                    child(file, step) { process ->
                        expectIssue(StorageIssue.Busy) { repo.remove(old.target) }
                        assertFalse(store.slotAvailable(old.target.providerId), "子进程在 $step 时应仍持有槽位锁")
                        assertEquals(CredentialState.Pending, repo.refresh().services.single().credential)
                        store.slot(uuid()) { }
                        process.destroyForcibly()
                    }
                    store.awaitSlotRelease(old.target.providerId, step)
                    val restored = assertNotNull(repo.recover(old.target))
                    assertEquals(if (step == "written") CredentialState.Device else CredentialState.Missing, restored.credential)
                    val value = slot.read()
                    if (step == "written") assertTrue((value as StoredSecret.Found).value.endsWith("second"))
                    else assertEquals(StoredSecret.Missing, value)
                    repo.remove(restored.target)
                }
            }
        }
    }

    @Test
    fun lateCompletionAndClearInBothOrdersWithRealFileLock() = databaseTest { file, store ->
        val slot = DiskFixture(file.resolveSibling("synthetic"))
        WorkbenchData(store, fakeClient()) { slot }.use { repo ->
            val service = repo.save(sampleConfig, key = KeyUpdate.Replace("first", true))
            val request = service.request()
            assertEquals(null, repo.send(request) {}.storageIssue)
            repo.pin(request.runId, true)
            child(file, "lock") { process ->
                expectIssue(StorageIssue.Busy) { repo.clearHistory() }
                process.destroyForcibly()
            }
            assertTrue(repo.refresh().history.single().pinned)
            child(file, "clear")
            assertTrue(repo.refresh().history.isEmpty())
            child(file, "finish") { process ->
                repo.clearHistory()
                process.outputStream.apply { write(1); flush() }
            }
            assertTrue(repo.refresh().history.isEmpty())
            assertEquals(2L, repo.refresh().epoch)
            assertEquals(null, repo.send(service.request()) {}.storageIssue)
        }
    }
}
