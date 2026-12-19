package io.github.jiangwz.krossforge.workbench.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import io.github.jiangwz.krossforge.workbench.data.db.WorkbenchDatabase
import io.github.jiangwz.krossforge.workbench.data.db.WorkbenchQueries
import io.github.jiangwz.krossforge.workbench.domain.StorageFailure
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import io.github.jiangwz.krossforge.workbench.domain.StorageMode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

internal const val SecurityService = "io.github.jiangwz.krossforge.workbench.security"

internal interface FileGuard {
    suspend fun <T> locked(key: String, block: suspend () -> T): T
}

/** 文件锁必须在本进程独占之后获取，移动端仅支持单进程。 */
private val held = MutableStateFlow(emptySet<String>())

private suspend fun <T> exclusive(key: String, guard: FileGuard?, action: suspend () -> T): T {
    while (true) {
        val current = held.value
        if (key in current) fail(StorageIssue.Busy)
        if (held.compareAndSet(current, current + key)) break
    }
    return try {
        if (guard == null) action() else guard.locked(key, action)
    } finally {
        held.update { it - key }
    }
}

internal class SqlLedger(
    private val io: CoroutineDispatcher,
    private val path: String = "workbench.db",
    private val guard: FileGuard? = null,
    private val open: () -> SqlDriver,
) : LedgerStore {
    override val mode = StorageMode.Database

    override suspend fun <T> slot(id: String, action: suspend () -> T): T = withContext(io) {
        storageBoundary { exclusive("$SecurityService/provider-$id", guard, action) }
    }

    override suspend fun <T> access(change: (Ledger) -> T): T = withContext(io) {
        storageBoundary {
            // 仅重试尚未取得库锁的操作。事务或提交结果不明时绝不重放回调。
            repeat(3) { attempt ->
                var acquired = false
                try {
                    return@withContext exclusive("db:$path", guard) {
                        acquired = true
                        transact(change)
                    }
                } catch (failure: StorageFailure) {
                    if (acquired || failure.issue != StorageIssue.Busy || attempt >= 2) throw failure
                    delay(20L shl attempt)
                }
            }
            fail(StorageIssue.Busy)
        }
    }

    private fun <T> transact(change: (Ledger) -> T): T {
        val operation = uuid()
        var result: Committing<T>? = null
        return try {
            storageBoundary {
                connection { driver, sql ->
                    sql.transactionWithResult {
                        driver.verifyConnection()
                        val before = sql.read()
                        val after = before.edit()
                        val value = change(after)
                        if (before != after) {
                            sql.persist(before, after.validate(), operation)
                            result = Committing(value)
                        }
                        value
                    }
                }
            }
        } catch (failure: StorageFailure) {
            val pending = result ?: throw failure
            // 提交回执丢失时，用新连接在同一库锁内核对本次操作。
            val committed = try {
                storageBoundary { connection { _, sql -> sql.state().executeAsOne().operation == operation } }
            } catch (_: StorageFailure) {
                false
            }
            if (!committed) fail(StorageIssue.Unconfirmed)
            pending.value
        }
    }

    private fun <T> connection(action: (SqlDriver, WorkbenchQueries) -> T): T {
        val driver = open()
        return try {
            action(driver, WorkbenchDatabase(driver).workbenchQueries)
        } finally {
            driver.close()
        }
    }
}

private class Committing<T>(val value: T)

private fun SqlDriver.verifyConnection() {
    fun pragma(name: String) = executeQuery(null, "PRAGMA $name", { cursor ->
        checkStored(cursor.next().value)
        QueryResult.Value(cursor.getLong(0))
    }, 0).value
    checkStored(pragma("foreign_keys") == 1L && pragma("user_version") == WorkbenchDatabase.Schema.version)
}

private fun WorkbenchQueries.read(): Ledger {
    val services = services { id, revision, config, pending ->
        Entry(id, revision, decodeStored(config), pending?.let { decodeStored<Pending>(it) })
    }.executeAsList()
    val runs = history { id, provider, time, json ->
        Summary(id, provider, time, decodeStored(json))
    }.executeAsList()
    return Ledger(1, state().executeAsOne().epoch, services.associateBy { it.id }.toMutableMap(), runs.toMutableList()).validate()
}

private fun WorkbenchQueries.persist(old: Ledger, new: Ledger, operation: String) {
    val from = old.runs.map { it.id }.toSet()
    val to = new.runs.map { it.id }.toSet()
    (from - to).forEach { removeRun(it) }
    (old.providers.keys - new.providers.keys).forEach { removeService(it) }
    new.providers.forEach { (id, entry) ->
        if (old.providers[id] != entry) {
            val config = Json.encodeToString(entry.config)
            val pending = entry.pending?.let { Json.encodeToString(it) }
            if (id in old.providers) editService(entry.revision, config, pending, id)
            else addService(id, entry.revision, config, pending)
        }
    }
    new.runs.filterNot { it.id in from }.forEach { addRun(it.id, it.provider, it.completed, Json.encodeToString(it.details)) }
    saveState(new.epoch, operation)
}
