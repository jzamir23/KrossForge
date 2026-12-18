package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.workbench.domain.ChatRequest
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.HistoryItem
import io.github.jiangwz.krossforge.workbench.domain.RequestReuse
import io.github.jiangwz.krossforge.workbench.domain.RunHistory
import io.github.jiangwz.krossforge.workbench.domain.RunSnapshot
import io.github.jiangwz.krossforge.workbench.domain.StorageFailure
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlin.time.Clock

/** 本地正文和固定选择只在已确认存在的历史项上有效。 */
internal class History(private val store: LedgerStore) : RunHistory {
    private val bodies = linkedMapOf<String, RunSnapshot>()
    private val pinned = mutableSetOf<String>()
    private var epoch = -1L
    private val guarded = HistoryGuard(::release)

    fun close() = guarded.close()

    suspend fun <T> refresh(render: (Ledger, List<HistoryItem>) -> T): T = guarded {
        val db = read()
        render(db, db.runs.map {
            HistoryItem(it.completed, bodies[it.id] ?: RunSnapshot(it.decode()), it.id in pinned)
        })
    }

    override suspend fun clearHistory() = guarded {
        store.access {
            it.epoch++
            it.runs.clear()
        }
        release()
    }

    override suspend fun deleteRun(id: String) = guarded {
        store.access { db ->
            if (!db.runs.removeAll { it.id == id }) fail(StorageIssue.Stale)
        }
        bodies.remove(id)
        pinned.remove(id)
        Unit
    }

    override suspend fun pin(id: String, selected: Boolean) = guarded {
        if (read().runs.none { it.id == id }) fail(StorageIssue.Stale)
        if (selected && id !in pinned && pinned.size >= 2) fail(StorageIssue.Capacity)
        if (selected) pinned.add(id) else pinned.remove(id)
        Unit
    }

    override suspend fun prepareReuse(id: String, draft: ChatRequest): RequestReuse = guarded {
        read()
        val source = bodies[id] ?: fail(StorageIssue.Stale)
        RequestReuse.prepare(source, draft) ?: fail(StorageIssue.Invalid)
    }

    suspend fun source(reuse: RequestReuse?): Long? = guarded {
        if (reuse == null) return@guarded null
        if (bodies[reuse.source.runId]?.request !== reuse.source) fail(StorageIssue.Stale)
        epoch
    }

    suspend fun complete(snapshot: RunSnapshot, authorized: Long) = guarded {
        val request = checkNotNull(snapshot.request)
        val record = snapshot.summary.encode(Clock.System.now().toEpochMilliseconds())
        val db = store.access { ledger ->
            if (ledger.epoch != authorized) fail(StorageIssue.Stale)
            val provider = ledger.current(request.target)
            if (snapshot.summary.diagnostics.status == 401 && request.target.bearer) {
                ledger.providers[provider.id] = provider.copy(config = provider.config.copy(unauthorized = true))
            }
            ledger.append(record)
            ledger
        }
        reconcile(db)
        if (db.runs.any { it.id == record.id }) bodies[record.id] = snapshot
        while (bodies.size > 10) bodies.remove(bodies.keys.first { it !in pinned })
    }

    private suspend fun read(): Ledger = try {
        store.access { it }.also(::reconcile)
    } catch (failure: StorageFailure) {
        release()
        throw failure
    }

    private fun reconcile(db: Ledger) {
        if (db.epoch != epoch) release()
        epoch = db.epoch
        val ids = db.runs.map { it.id }.toSet()
        bodies.keys.retainAll(ids)
        pinned.retainAll(ids)
    }

    private fun release() {
        pinned.clear()
        bodies.clear()
        epoch = -1
    }
}

private class HistoryGuard(private val release: () -> Unit) {
    private val mutex = Mutex()
    private val closed = MutableStateFlow(false)

    // close 可能从 UI 线程到达，不能阻塞或并发清理正在更新的集合。
    fun close() {
        closed.value = true
        clearIfClosed()
    }

    private fun clearIfClosed() {
        if (closed.value && mutex.tryLock()) {
            try {
                release()
            } finally {
                mutex.unlock()
            }
        }
    }

    suspend operator fun <T> invoke(block: suspend () -> T): T {
        mutex.lock()
        return try {
            if (closed.value) fail(StorageIssue.Unavailable)
            block()
        } finally {
            mutex.unlock()
            clearIfClosed()
        }
    }
}

internal class Authorization(val request: ChatRequest, private val reuse: RequestReuse?, private val sourceEpoch: Long?) {
    var epoch: Long = -1
        private set
    val stopped = kotlinx.coroutines.CompletableDeferred<Unit>()
    val done = kotlinx.coroutines.CompletableDeferred<Unit>()

    fun validate(db: Ledger) {
        if (db.runs.any { it.id == request.runId }) fail(StorageIssue.Stale)
        if (reuse != null && (db.epoch != sourceEpoch || db.runs.none { it.id == reuse.source.runId })) fail(StorageIssue.Stale)
        if (stopped.isCompleted) fail(StorageIssue.Stale)
        epoch = db.epoch
    }
}
