package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.core.security.SecureStorage
import io.github.jiangwz.krossforge.workbench.domain.ChatTarget
import io.github.jiangwz.krossforge.workbench.domain.CredentialState
import io.github.jiangwz.krossforge.workbench.domain.KeyUpdate
import io.github.jiangwz.krossforge.workbench.domain.Service
import io.github.jiangwz.krossforge.workbench.domain.ServiceConfig
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import io.github.jiangwz.krossforge.workbench.domain.StorageMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

internal class Providers(private val store: LedgerStore, private val factory: (String) -> SecureStorage) {
    private val closed = MutableStateFlow(false)
    private val keys = MutableStateFlow(emptyMap<String, BoundKey>())

    fun service(entry: Entry): Service {
        val state = when {
            entry.pending != null -> CredentialState.Pending
            entry.config.device -> CredentialState.Device
            keys.value[entry.id]?.matches(entry.target()) == true -> CredentialState.Session
            else -> CredentialState.Missing
        }
        return Service(entry.target(), entry.config.name, entry.config.model, state, entry.config.unauthorized)
    }

    fun prune(ledger: Ledger) {
        keys.update { map ->
            map.filter { (id, key) ->
                val current = ledger.providers[id]
                current != null && current.pending == null && key.matches(current.target())
            }
        }
    }

    fun release() {
        closed.value = true
        keys.value = emptyMap()
    }

    private fun remember(id: String, prepared: BoundKey) {
        keys.update { if (closed.value) emptyMap() else it + (id to prepared) }
    }

    private fun validateKey(config: ServiceConfig, key: KeyUpdate) {
        if (key is KeyUpdate.Replace && (!config.bearer || !key.value.validKey())) fail(StorageIssue.Invalid)
    }

    suspend fun save(config: ServiceConfig, previous: ChatTarget?, key: KeyUpdate): Service {
        val checked = config.checked()
        validateKey(config, key)
        val id = previous?.providerId ?: uuid()
        return store.slot(id) {
            val plan = store.access { db ->
                val old = previous?.let(db::current) ?: initial(id, checked)
                val next = old.plan(checked, key, store.mode)
                if (previous == null && id in db.providers) fail(StorageIssue.Stale)
                db.providers[id] = next
                next
            }
            val target = plan.pending?.next?.let { plan.copy(config = it) } ?: plan
            val prepared = (key as? KeyUpdate.Replace)?.let { BoundKey(target.target(), it.value) }
            val completed = if (plan.pending == null) plan else checkNotNull(finish(plan, prepared))
            if (prepared != null && !completed.config.device) remember(id, prepared)
            else if (completed.config.generation != previous?.credentialGeneration) keys.update { it - id }
            service(completed)
        }
    }

    suspend fun remove(target: ChatTarget) = store.slot(target.providerId) {
        val pending = store.access { db ->
            val old = db.current(target)
            if (old.config.device) {
                old.copy(pending = Pending(null, false)).also { db.providers[old.id] = it }
            } else {
                db.forget(old.id)
                null
            }
        }
        if (pending != null) finish(pending, null)
        keys.update { it - target.providerId }
    }

    suspend fun recover(target: ChatTarget): Service? = store.slot(target.providerId) {
        val current = store.access { it.providers[target.providerId] } ?: fail(StorageIssue.Stale)
        if (current.target() != target || current.pending == null) fail(StorageIssue.Stale)
        keys.update { it - current.id }
        finish(current, null)?.let(::service)
    }

    private suspend fun finish(record: Entry, prepared: BoundKey?): Entry? {
        val change = checkNotNull(record.pending)
        val config = DeviceSlot(factory(record.id)).reconcile(record.config, change, prepared)
        return store.access { db ->
            if (db.providers[record.id] != record) fail(StorageIssue.Stale)
            if (config == null) {
                db.forget(record.id)
                null
            } else {
                Entry(record.id, record.revision + 1, config).also { db.providers[record.id] = it }
            }
        }
    }

    suspend fun authorize(target: ChatTarget, verify: (Ledger) -> Unit): ChatAccess = store.slot(target.providerId) {
        val session = keys.value[target.providerId]?.takeIf { it.matches(target) }
        val entry = store.access { db ->
            prune(db)
            db.current(target).also { verify(db) }
        }
        val token = when {
            !target.bearer -> null
            entry.config.device -> DeviceSlot(factory(entry.id)).read(entry.config)
            else -> session?.value ?: fail(StorageIssue.MissingCredential)
        }
        ChatAccess(target, token)
    }
}

private fun Ledger.forget(id: String) {
    providers.remove(id)
    runs.removeAll { it.provider == id }
}

private fun initial(id: String, draft: ServiceConfig): Entry = with(draft) {
    Entry(id, 1, Profile(name, endpoint, model, bearer, 1, 0, false))
}

private fun Entry.plan(draft: ServiceConfig, key: KeyUpdate, mode: StorageMode): Entry {
    val moved = config.endpoint != draft.endpoint
    val invalidate = moved || config.bearer != draft.bearer || key != KeyUpdate.Keep
    val replace = key as? KeyUpdate.Replace
    val persist = if (invalidate) replace?.remember == true && mode == StorageMode.Database else config.device
    val next = Profile(
        draft.name, draft.endpoint, draft.model, draft.bearer,
        config.version + if (moved) 1 else 0,
        config.generation + if (invalidate) 1 else 0,
        persist, !invalidate && config.unauthorized,
    )
    return if (invalidate && (config.device || persist)) {
        copy(pending = Pending(next, replace != null))
    } else {
        Entry(id, revision + 1, next)
    }
}
