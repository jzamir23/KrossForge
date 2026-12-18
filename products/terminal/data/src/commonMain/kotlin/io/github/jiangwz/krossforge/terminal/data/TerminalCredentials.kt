package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.core.security.InMemorySecureStorage
import io.github.jiangwz.krossforge.core.security.SecretRemoval
import io.github.jiangwz.krossforge.core.security.SecureStorage
import io.github.jiangwz.krossforge.core.security.SecureStorageMode
import io.github.jiangwz.krossforge.core.security.StoredSecret
import io.github.jiangwz.krossforge.terminal.domain.CredentialState
import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import io.github.jiangwz.krossforge.terminal.domain.isValidTerminalToken

/** 由仓库互斥访问。每个 UUID 对应一个设备或会话槽位，并绑定目标 URL 与凭据代数。 */
internal class TerminalCredentials(private val factory: (String) -> SecureStorage) {
    private val slots = mutableMapOf<String, SecureStorage>()
    private val session = mutableMapOf<String, InMemorySecureStorage>()
    private val pendingRemoval = mutableMapOf<String, PendingRemoval>()

    private fun slot(id: String): SecureStorage = slots.getOrPut(id) { factory(id) }

    suspend fun state(target: StoredEndpointState): Pair<CredentialState, Boolean> {
        val id = target.endpoint.id
        val pending = pendingRemoval.retry(id)
        val hasSession = sessionSnapshot(session[id], target.endpoint, target.credentialGeneration) != null
        return when {
            hasSession -> CredentialState.SessionOnly to (pending?.staleSlotAbsent == true)
            pending?.stillBlocked == true && pending.waitRemoval -> CredentialState.Unavailable to false
            !target.hasDeviceToken -> CredentialState.Missing to false
            else -> readDeviceState(slot(id), target, pendingRemoval)
        }
    }

    suspend fun set(endpoint: Endpoint, generation: Long, token: String): Pair<CredentialState, Boolean> {
        require(isValidTerminalToken(token)) { "Token 内容或长度无效" }
        val storage = slot(endpoint.id)
        val bound = bindTokenPayload(endpoint, generation, token)
        if (storage.save(bound)) {
            session.remove(endpoint.id)?.clear()
            pendingRemoval.remove(endpoint.id)
            return storage.toCredentialState() to true
        }
        val memory = session.getOrPut(endpoint.id) { InMemorySecureStorage() }
        check(memory.save(bound))
        return CredentialState.SessionOnly to false
    }

    suspend fun snapshot(target: StoredEndpointState): Pair<TokenSnapshot?, Boolean> {
        val id = target.endpoint.id
        val pending = pendingRemoval.retry(id)
        val sessionSnapshot = sessionSnapshot(session[id], target.endpoint, target.credentialGeneration)
        return when {
            sessionSnapshot != null -> sessionSnapshot to (pending?.staleSlotAbsent == true)
            pending?.stillBlocked == true && pending.waitRemoval -> null to false
            !target.hasDeviceToken -> null to false
            else -> readDeviceSnapshot(slot(id), target, pendingRemoval)
        }
    }

    // 改址清理只在确认曾落盘时尝试读取旧值；遇到密钥库不可用不抛出异常。
    suspend fun tryReadSlotSnapshotForCleanup(id: String): TokenSnapshot? {
        val storage = slot(id)
        val record = storage.read() as? StoredSecret.Found ?: return null
        return TokenSnapshot(storage, record, value = "", fromDeviceSlot = true)
    }

    suspend fun reject(id: String, snapshot: TokenSnapshot, waitRemoval: Boolean): SecretRemoval {
        val removal = snapshot.remove()
        if (removal == SecretRemoval.Unavailable && snapshot.fromDeviceSlot) {
            pendingRemoval[id] = PendingRemoval(snapshot, waitRemoval)
        }
        return removal
    }

    suspend fun clearSessionOnly(id: String) {
        session.remove(id)?.clear()
    }

    suspend fun clearDeviceSlot(id: String): Boolean {
        val cleared = slot(id).clear()
        session.remove(id)?.clear()
        if (cleared) {
            slots.remove(id)
            pendingRemoval.remove(id)
        }
        return cleared
    }

    fun release() {
        pendingRemoval.clear()
        session.clear()
        slots.clear()
    }
}

private class PendingRemoval(val snapshot: TokenSnapshot, val waitRemoval: Boolean)
private class RetryResult(val stillBlocked: Boolean, val waitRemoval: Boolean, val staleSlotAbsent: Boolean)

private suspend fun readDeviceState(
    storage: SecureStorage,
    target: StoredEndpointState,
    pendingRemoval: MutableMap<String, PendingRemoval>,
): Pair<CredentialState, Boolean> = when (val record = storage.read()) {
    StoredSecret.Unavailable -> CredentialState.Unavailable to false
    StoredSecret.Missing -> CredentialState.Missing to true
    is StoredSecret.Found -> {
        if (record.tokenFor(target.endpoint, target.credentialGeneration) != null) {
            storage.toCredentialState() to false
        } else {
            CredentialState.Missing to pendingRemoval.clearStale(target.endpoint.id, storage, record)
        }
    }
}

private suspend fun readDeviceSnapshot(
    storage: SecureStorage,
    target: StoredEndpointState,
    pendingRemoval: MutableMap<String, PendingRemoval>,
): Pair<TokenSnapshot?, Boolean> {
    val record = storage.read() as? StoredSecret.Found ?: return null to false
    val token = record.tokenFor(target.endpoint, target.credentialGeneration)
    return if (token != null) {
        TokenSnapshot(storage, record, token, fromDeviceSlot = true) to false
    } else {
        null to pendingRemoval.clearStale(target.endpoint.id, storage, record)
    }
}

private suspend fun MutableMap<String, PendingRemoval>.clearStale(
    id: String,
    storage: SecureStorage,
    record: StoredSecret.Found,
): Boolean {
    val removal = storage.clearIfCurrent(record)
    if (removal == SecretRemoval.Unavailable) {
        this[id] = PendingRemoval(TokenSnapshot(storage, record, value = "", fromDeviceSlot = true), waitRemoval = false)
        return false
    }
    return removal == SecretRemoval.Absent
}

private suspend fun MutableMap<String, PendingRemoval>.retry(id: String): RetryResult? {
    val pending = this[id] ?: return null
    val removal = pending.snapshot.remove()
    if (removal == SecretRemoval.Unavailable) {
        return RetryResult(stillBlocked = true, waitRemoval = pending.waitRemoval, staleSlotAbsent = false)
    }
    remove(id)
    return RetryResult(stillBlocked = false, waitRemoval = false, staleSlotAbsent = removal == SecretRemoval.Absent)
}

private suspend fun sessionSnapshot(
    memory: InMemorySecureStorage?,
    endpoint: Endpoint,
    generation: Long,
): TokenSnapshot? {
    val found = memory?.read() as? StoredSecret.Found ?: return null
    val token = found.tokenFor(endpoint, generation) ?: return null
    return TokenSnapshot(memory, found, token, fromDeviceSlot = false)
}

private fun SecureStorage.toCredentialState(): CredentialState = if (mode == SecureStorageMode.SessionMemory) {
    CredentialState.SessionOnly
} else {
    CredentialState.StoredOnDevice
}

private fun bindTokenPayload(endpoint: Endpoint, generation: Long, token: String): String =
    if (generation == 0L) "${endpoint.url}\n$token" else "#$generation\n${endpoint.url}\n$token"

// 同一目标可被其他窗口改址并在锁定期间递增代数。仅向匹配 URL 与当前代数的目标释放 Token。
private fun StoredSecret.Found.tokenFor(endpoint: Endpoint, generation: Long): String? {
    val payload = if (value.startsWith('#')) {
        val storedGeneration = value.substring(1).substringBefore('\n').toLongOrNull() ?: return null
        if (storedGeneration != generation) return null
        value.substringAfter('\n', "")
    } else {
        if (generation != 0L) return null
        value
    }
    if (payload.substringBefore('\n') != endpoint.url) return null
    return payload.substringAfter('\n', "").takeIf(::isValidTerminalToken)
}

internal class TokenSnapshot(
    private val storage: SecureStorage,
    private val record: StoredSecret.Found,
    val value: String,
    val fromDeviceSlot: Boolean,
) {
    suspend fun remove(): SecretRemoval = storage.clearIfCurrent(record)
}
