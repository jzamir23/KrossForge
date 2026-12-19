package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.workbench.domain.ChatTarget
import io.github.jiangwz.krossforge.workbench.domain.KeyUpdate
import io.github.jiangwz.krossforge.workbench.domain.ServiceConfig
import io.github.jiangwz.krossforge.workbench.domain.StorageFailure
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import io.github.jiangwz.krossforge.workbench.domain.StorageMode
import io.github.jiangwz.krossforge.workbench.domain.canonicalChatEndpoint
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

internal fun fail(issue: StorageIssue): Nothing = throw StorageFailure(issue)
internal fun checkStored(valid: Boolean) {
    if (!valid) fail(StorageIssue.ProtectedData)
}

internal fun uuid() = Uuid.random().toString()
internal fun String.isId(): Boolean = Uuid.parseHexDashOrNull(this)?.toString() == this

internal fun String.isLabel(limit: Int): Boolean = isNotBlank() && length <= limit && none { it.isISOControl() } &&
    try {
        encodeToByteArray(throwOnInvalidSequence = true).size <= limit
    } catch (_: CharacterCodingException) {
        false
    }

internal fun ServiceConfig.checked(key: KeyUpdate): ServiceConfig {
    if (key is KeyUpdate.Replace && (!bearer || !key.value.validKey())) fail(StorageIssue.Invalid)
    val address = canonicalChatEndpoint(endpoint)
    if (address == null || !name.isLabel(120) || !model.isLabel(256)) fail(StorageIssue.Invalid)
    return ServiceConfig(name, address, model, bearer)
}

@Serializable
internal data class Profile(
    val name: String,
    val endpoint: String,
    val model: String,
    val bearer: Boolean,
    val version: Long,
    val generation: Long,
    val device: Boolean,
    val unauthorized: Boolean = false,
) {
    fun validate() {
        checkStored(name.isLabel(120) && model.isLabel(256) && canonicalChatEndpoint(endpoint) == endpoint)
        checkStored(version > 0 && generation >= 0 && (!device || bearer))
    }

    override fun toString() = "Profile(***)"
}

@Serializable
internal data class Pending(val next: Profile?, val replacing: Boolean)

@Serializable
internal data class Entry(val id: String, val revision: Long, val config: Profile, val pending: Pending? = null) {
    fun target() = ChatTarget(id, revision, config.version, config.generation, config.endpoint, config.bearer)

    fun validate() {
        checkStored(id.isId() && revision > 0)
        config.validate()
        val change = pending ?: return
        val next = change.next
        checkStored(!change.replacing || next?.bearer == true)
        if (next != null) {
            next.validate()
            val expected = config.version + if (next.endpoint == config.endpoint) 0 else 1
            checkStored(next.generation == config.generation + 1 && next.version == expected)
            checkStored(!next.device || change.replacing)
        }
    }
}

/** 单次同步事务的工作副本。记录本身不可变，失败时直接丢弃副本。 */
@Serializable
internal data class Ledger(
    val version: Int,
    var epoch: Long,
    val providers: MutableMap<String, Entry>,
    val runs: MutableList<Summary>,
) {
    constructor() : this(1, 0, mutableMapOf(), mutableListOf())

    fun edit() = copy(providers = providers.toMutableMap(), runs = runs.toMutableList())

    fun current(target: ChatTarget): Entry {
        val entry = providers[target.providerId] ?: fail(StorageIssue.Stale)
        if (entry.target() != target) fail(StorageIssue.Stale)
        if (entry.pending != null) fail(StorageIssue.CredentialLocked)
        return entry
    }

    fun validate(): Ledger {
        checkStored(version == 1 && epoch >= 0)
        providers.forEach { (id, value) ->
            checkStored(id == value.id)
            value.validate()
        }
        checkStored(runs.size <= 50 && runs.distinctBy { it.id }.size == runs.size)
        runs.forEach { it.validate(providers[it.provider]) }
        return this
    }

    fun append(summary: Summary) {
        if (runs.any { it.id == summary.id }) fail(StorageIssue.Stale)
        runs.add(0, summary)
        runs.sortByDescending { it.completed }
        if (runs.size > 50) runs.removeLast()
    }
}

internal interface LedgerStore {
    val mode: StorageMode
    suspend fun <T> access(change: (Ledger) -> T): T
    suspend fun <T> slot(id: String, action: suspend () -> T): T
}
