package io.github.jiangwz.krossforge.terminal.data

import app.cash.sqldelight.db.SqlDriver
import io.github.jiangwz.krossforge.terminal.data.db.TerminalDatabase
import io.github.jiangwz.krossforge.terminal.data.db.TerminalQueries
import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import io.github.jiangwz.krossforge.terminal.domain.ProbeRecord
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext

internal class SqlTerminalStore(
    private val io: CoroutineDispatcher,
    private val openDriver: () -> SqlDriver,
) : TerminalStore {
    // 容量为一的槽位串行交接驱动。首次访问才在 I/O 线程打开，关闭时让进行中的事务先结束。
    private val drivers = Channel<SqlDriver?>(1, onUndeliveredElement = { it?.close() }).apply { trySend(null) }

    private suspend fun <T> query(action: TerminalQueries.() -> T): T = withContext(io) {
        var driver = drivers.receive()
        try {
            val active = driver ?: openDriver().also { driver = it }
            TerminalDatabase(active).terminalQueries.action()
        } finally {
            if (drivers.trySend(driver).isFailure) driver?.close()
        }
    }

    override suspend fun states(): List<StoredEndpointState> = query {
        selectEndpointStates { id, name, url, interval, timeout, slow, notes, hasDeviceToken, generation ->
            DecodedEndpointRow(
                toStoredEndpointState(id, name, url, interval, timeout, slow, notes, hasDeviceToken, generation),
            )
        }.executeAsList().mapNotNull { it.state }
    }

    override suspend fun state(id: String): StoredEndpointState? = query {
        selectEndpointStateById(id) { rowId, name, url, interval, timeout, slow, notes, hasDeviceToken, generation ->
            DecodedEndpointRow(
                toStoredEndpointState(rowId, name, url, interval, timeout, slow, notes, hasDeviceToken, generation),
            )
        }.executeAsOneOrNull()?.state
    }

    override suspend fun saveTarget(endpoint: Endpoint): TargetSaveOutcome = query {
        transactionWithResult {
            val previous = selectEndpointStateById(endpoint.id) { rowId, name, url, interval, timeout, slow, notes, hasToken, generation ->
                DecodedEndpointRow(toStoredEndpointState(rowId, name, url, interval, timeout, slow, notes, hasToken, generation))
            }.executeAsOneOrNull()?.state
            val urlChanged = previous != null && previous.endpoint.url != endpoint.url
            val nextGeneration = if (urlChanged) previous.credentialGeneration + 1L else (previous?.credentialGeneration ?: 0L)
            val hasDeviceToken = previous?.hasDeviceToken ?: false
            val deviceTokenFlag = if (hasDeviceToken) 1L else 0L
            // 原地 UPDATE 后按需 INSERT OR IGNORE，避免 INSERT OR REPLACE 隐式删除触发外键冲突或丢失记录。
            updateEndpoint(
                endpoint.name,
                endpoint.url,
                endpoint.intervalSeconds.toLong(),
                endpoint.timeoutMillis.toLong(),
                endpoint.slowMillis.toLong(),
                endpoint.notes,
                deviceTokenFlag,
                nextGeneration,
                endpoint.id,
            )
            insertEndpointIfAbsent(
                endpoint.id,
                endpoint.name,
                endpoint.url,
                endpoint.intervalSeconds.toLong(),
                endpoint.timeoutMillis.toLong(),
                endpoint.slowMillis.toLong(),
                endpoint.notes,
                deviceTokenFlag,
                nextGeneration,
            )
            TargetSaveOutcome(
                previous = previous,
                current = StoredEndpointState(endpoint, hasDeviceToken, nextGeneration),
            )
        }
    }

    override suspend fun updateDeviceToken(id: String, generation: Long, present: Boolean) {
        query { updateDeviceTokenState(if (present) 1L else 0L, id, generation) }
    }

    override suspend fun delete(id: String) {
        query {
            transaction {
                deleteRecords(id)
                deleteEndpoint(id)
            }
        }
    }

    override suspend fun history(id: String): List<ProbeRecord> = query {
        selectHistory(id) { status, time, latency, code, failure ->
            ProbeRecord(parseProbeStatus(status), time, latency, code?.toInt(), parseTransportFailure(failure))
        }.executeAsList()
    }

    override suspend fun append(endpoint: Endpoint, record: ProbeRecord): Boolean = query {
        transactionWithResult {
            if (lookupEndpoint(endpoint.id, endpoint.url).executeAsOneOrNull() == null) return@transactionWithResult false
            appendRecord(
                endpoint.id,
                record.status.name,
                record.checkedAtMillis,
                record.latencyMillis,
                record.httpStatus?.toLong(),
                record.transportFailure?.name,
            )
            trimHistory(endpoint.id, HISTORY_LIMIT.toLong())
            true
        }
    }

    override suspend fun clearHistory(id: String) {
        query { deleteRecords(id) }
    }

    override fun close() {
        drivers.cancel()
    }
}

private class DecodedEndpointRow(val state: StoredEndpointState?)

private fun toStoredEndpointState(
    id: String,
    name: String,
    url: String,
    interval: Long,
    timeout: Long,
    slow: Long,
    notes: String,
    hasDeviceToken: Long,
    credentialGeneration: Long,
): StoredEndpointState? = runCatching {
    StoredEndpointState(
        endpoint = Endpoint(id, name, url, interval.toInt(), timeout.toInt(), slow.toInt(), notes),
        hasDeviceToken = hasDeviceToken != 0L,
        credentialGeneration = credentialGeneration,
    )
}.getOrNull()
