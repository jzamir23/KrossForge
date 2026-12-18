package io.github.jiangwz.krossforge.workbench.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.jiangwz.krossforge.core.security.MacKeychainIdentity
import io.github.jiangwz.krossforge.core.security.createSecureStorage
import io.github.jiangwz.krossforge.workbench.data.db.WorkbenchDatabase
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import io.github.jiangwz.krossforge.workbench.domain.WorkbenchRepository
import kotlinx.coroutines.Dispatchers
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.Properties

private fun home() = Path.of(System.getProperty("user.home"), ".krossforge")

/** 同一用户的凭据锁独立于数据库目录，不能在释放后删除文件。 */
internal class DesktopGuard(private val directory: Path = home().resolve("workbench-locks")) : FileGuard {
    override suspend fun <T> locked(key: String, block: suspend () -> T): T {
        val name = MessageDigest.getInstance("SHA-256").digest(key.encodeToByteArray()).toHexString()
        Files.createDirectories(directory)
        if (Files.isSymbolicLink(directory)) fail(StorageIssue.Unavailable)
        val file = directory.resolve("$name.lock")
        FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS).use { channel ->
            val lock = try {
                channel.tryLock()
            } catch (_: OverlappingFileLockException) {
                null
            } ?: fail(StorageIssue.Busy)
            lock.use { return block() }
        }
    }
}

internal fun desktopLedger(file: Path, guard: FileGuard = DesktopGuard()): SqlLedger {
    val path = file.toFile().canonicalFile.toPath()
    return SqlLedger(Dispatchers.IO, path.toString(), guard) {
        Files.createDirectories(path.parent)
        val options = Properties().apply {
            setProperty("foreign_keys", "on")
            setProperty("busy_timeout", "100")
        }
        JdbcSqliteDriver("jdbc:sqlite:$path", options, WorkbenchDatabase.Schema)
    }
}

public suspend fun createWorkbenchRepository(): WorkbenchRepository = kotlinx.coroutines.withContext(Dispatchers.IO) {
    val identity = MacKeychainIdentity("KrossForgeWorkbench.app", "KrossForgeWorkbench", SecurityService.removeSuffix(".security"))
    WorkbenchData(desktopLedger(home().resolve("workbench.db"))) { id ->
        createSecureStorage(service = SecurityService, account = "provider-$id", macIdentity = identity)
    }
}
