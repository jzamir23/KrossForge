package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.core.security.SecretRemoval
import io.github.jiangwz.krossforge.core.security.SecureStorage
import io.github.jiangwz.krossforge.core.security.SecureStorageMode
import io.github.jiangwz.krossforge.core.security.StoredSecret
import io.github.jiangwz.krossforge.workbench.domain.ChatTarget
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue

internal fun String.validKey(): Boolean = length in 1..512 && all { it.code in 33..126 }

/** 版本、代际和规范 HTTPS 目标不能包含换行。密钥必须是可见 ASCII。 */
internal class BoundKey(private val target: ChatTarget, val value: String) {
    fun matches(current: ChatTarget): Boolean = target.providerId == current.providerId &&
        target.endpoint == current.endpoint && target.credentialGeneration == current.credentialGeneration && current.bearer

    fun payload(): String {
        val text = "v1\n${target.credentialGeneration}\n${target.endpoint}\n$value"
        if (!value.validKey() || text.encodeToByteArray().size > 2560) fail(StorageIssue.Invalid)
        return text
    }
}

private fun StoredSecret.Found.matches(profile: Profile): Boolean {
    val prefix = "v1\n${profile.generation}\n${profile.endpoint}\n"
    return value.startsWith(prefix) && value.substring(prefix.length).validKey()
}

internal class DeviceSlot(private val storage: SecureStorage) {
    private fun blocked(): Nothing = fail(StorageIssue.CredentialLocked)

    suspend fun read(profile: Profile): String {
        val secret = inspect() ?: fail(StorageIssue.MissingCredential)
        if (!secret.matches(profile)) blocked()
        return secret.value.substringAfterLast('\n')
    }

    private suspend fun inspect(): StoredSecret.Found? {
        if (storage.mode != SecureStorageMode.DeviceKeystore) blocked()
        return when (val value = storage.read()) {
            StoredSecret.Missing -> null
            StoredSecret.Unavailable -> blocked()
            is StoredSecret.Found -> value
        }
    }

    /** 失效标记已提交。只采纳匹配预留代际的新值，不用进程内修订号跨重启判断。 */
    suspend fun reconcile(old: Profile, pending: Pending, prepared: BoundKey?): Profile? {
        val next = pending.next
        if (storage.mode == SecureStorageMode.SessionMemory && !old.device && prepared != null) {
            return next?.copy(device = false)
        }
        return reconcileDevice(old, pending, prepared)
    }

    private suspend fun reconcileDevice(old: Profile, pending: Pending, prepared: BoundKey?): Profile? {
        val next = pending.next
        val existing = inspect()
        if (existing != null) {
            if (pending.replacing && next?.device == true && existing.matches(next)) return next
            if (!old.device || !existing.matches(old)) blocked()
            val removed = storage.clearIfCurrent(existing)
            if (removed == SecretRemoval.Unavailable || inspect() != null) blocked()
        }
        return if (next?.device == true && prepared != null) write(next, prepared) else next?.copy(device = false)
    }

    private suspend fun write(next: Profile, prepared: BoundKey): Profile {
        val payload = prepared.payload()
        val saved = storage.save(payload)
        val actual = inspect()
        return when {
            actual?.value == payload -> next
            !saved && actual == null -> next.copy(device = false)
            else -> blocked()
        }
    }
}
