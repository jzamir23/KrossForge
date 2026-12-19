package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.workbench.domain.ChatRequest
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.HistoryItem
import io.github.jiangwz.krossforge.workbench.domain.RequestReuse
import io.github.jiangwz.krossforge.workbench.domain.RunHistory
import io.github.jiangwz.krossforge.workbench.domain.RunSnapshot
import io.github.jiangwz.krossforge.workbench.domain.Service
import io.github.jiangwz.krossforge.workbench.domain.StorageFailure
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import io.github.jiangwz.krossforge.workbench.domain.Workspace
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

/** 本地正文和固定选择只在已确认存在的历史项上有效。 */
internal class History(private val store: LedgerStore) : RunHistory {
    private val cache = HistoryCache()
    private val guarded = HistoryGuard(cache::release)

    fun close() = guarded.close()

    suspend fun refresh(services: (Ledger) -> List<Service>): Workspace = guarded {
        // 在同一次存储访问内清理失效密钥并读取服务状态，避免旧配置与新凭据混用。
        val (db, snapshot) = store.access { it to services(it) }
        cache.reconcile(db)
        val items = db.runs.map {
            HistoryItem(it.completed, cache.bodies[it.id] ?: RunSnapshot(it.decode()), it.id in cache.pinned)
        }
        Workspace(snapshot, items, db.epoch)
    }

    override suspend fun clearHistory() = guarded {
        store.access {
            it.epoch++
            it.runs.clear()
        }
        cache.release()
    }

    override suspend fun deleteRun(id: String) = guarded {
        store.access { db ->
            cache.reconcile(db)
            if (!db.runs.removeAll { it.id == id }) fail(StorageIssue.Stale)
        }
        cache.remove(id)
    }

    suspend fun forgetProvider(provider: String) = guarded.cleanup { cache.forgetProvider(provider) }

    override suspend fun pin(id: String, selected: Boolean) = guarded {
        val record = read().runs.firstOrNull { it.id == id } ?: fail(StorageIssue.Stale)
        cache.pin(record, selected)
    }

    override suspend fun prepareReuse(id: String, draft: ChatRequest): RequestReuse = guarded {
        read()
        val source = cache.bodies[id] ?: fail(StorageIssue.Stale)
        RequestReuse.prepare(source, draft) ?: fail(StorageIssue.Invalid)
    }

    // 与终态写入共用历史互斥。只在短事务中授权，不跨安全区读取或 HTTP 持锁。
    suspend fun authorize(call: Authorization, prune: (Ledger) -> Unit): Entry = guarded {
        store.access { db ->
            cache.reconcile(db)
            prune(db)
            val entry = db.current(call.request.target)
            call.validate(db, cache.bodies)
            entry
        }
    }

    suspend fun complete(snapshot: RunSnapshot, authorized: Long) = guarded {
        val request = checkNotNull(snapshot.request)
        val record = snapshot.summary.encode(Clock.System.now().toEpochMilliseconds())
        val db = store.access { ledger ->
            cache.reconcile(ledger)
            if (ledger.epoch != authorized) fail(StorageIssue.Stale)
            val provider = ledger.current(request.target)
            if (snapshot.summary.diagnostics.status == 401 && request.target.bearer) {
                ledger.providers[provider.id] = provider.copy(config = provider.config.copy(unauthorized = true))
            }
            ledger.append(record)
            ledger
        }
        cache.reconcile(db)
        if (db.runs.any { it.id == record.id }) cache.add(record.id, snapshot)
    }

    private suspend fun read(): Ledger = store.access { it }.also(cache::reconcile)
}

private class HistoryCache {
    val bodies = linkedMapOf<String, RunSnapshot>()
    val pinned = mutableMapOf<String, String>()
    private var epoch = -1L

    fun add(id: String, snapshot: RunSnapshot) {
        bodies[id] = snapshot
        while (bodies.size > 10) bodies.remove(bodies.keys.first { it !in pinned })
    }

    fun pin(record: Summary, selected: Boolean) {
        val id = record.id
        if (selected && id !in pinned && pinned.size >= 2) fail(StorageIssue.Capacity)
        if (selected) pinned[id] = record.provider else pinned.remove(id)
    }

    fun remove(id: String) {
        bodies.remove(id)
        pinned.remove(id)
    }

    fun forgetProvider(provider: String) {
        bodies.entries.removeAll { it.value.request?.target?.providerId == provider }
        pinned.entries.removeAll { it.value == provider }
    }

    fun reconcile(db: Ledger) {
        if (db.epoch != epoch) release()
        epoch = db.epoch
        val ids = db.runs.map { it.id }.toSet()
        bodies.keys.retainAll(ids)
        pinned.keys.retainAll(ids)
    }

    fun release() {
        pinned.clear()
        bodies.clear()
        epoch = -1
    }
}

internal class HistoryGuard(private val release: () -> Unit) {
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

    // 删除已提交，关闭时缓存由 close 释放，无需再读库或报告写入失败。
    suspend fun cleanup(action: () -> Unit) = locked { action() }

    suspend operator fun <T> invoke(block: suspend () -> T): T = locked {
        try {
            if (closed.value) fail(StorageIssue.Unavailable)
            block()
        } catch (failure: StorageFailure) {
            when (failure.issue) {
                StorageIssue.Unconfirmed, StorageIssue.ProtectedData, StorageIssue.Unavailable -> release()
                else -> Unit
            }
            throw failure
        }
    }

    private suspend fun <T> locked(block: suspend () -> T): T = try {
        mutex.withLock { block() }
    } finally {
        // 取锁期间也可能被取消。即使尚未进入临界区，仍须在锁归还后检查关闭状态。
        clearIfClosed()
    }
}

internal class Authorization(val request: ChatRequest, private val reuse: RequestReuse?) {
    var epoch: Long = -1
        private set
    val stopped = kotlinx.coroutines.CompletableDeferred<Unit>()
    val done = kotlinx.coroutines.CompletableDeferred<Unit>()

    fun validate(db: Ledger, bodies: Map<String, RunSnapshot>) {
        if (db.runs.any { it.id == request.runId }) fail(StorageIssue.Stale)
        if (reuse != null && bodies[reuse.source.runId]?.request !== reuse.source) fail(StorageIssue.Stale)
        if (stopped.isCompleted) fail(StorageIssue.Stale)
        epoch = db.epoch
    }
}
