package io.github.jiangwz.krossforge.core.security

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal interface SecureStorageBackend {
    fun read(): StoredSecret
    fun save(value: String): Boolean
    fun clear(): Boolean
}

private val secretMutex = Mutex()
private val slotRevisions: MutableMap<String, Any> = mutableMapOf()
private val identifierPattern = Regex("[a-zA-Z0-9._-]+")

internal fun defaultSlotKey(service: String, account: String): String = "$service\u0000$account"

internal fun validateStorageIdentifier(value: String) {
    require(value.isNotEmpty() && value.length <= 128 && identifierPattern.matches(value)) {
        "安全存储标识只允许字母、数字及 . _ - 字符"
    }
}

internal class SecureStorageOperations(
    private val backend: SecureStorageBackend,
    private val dispatcher: CoroutineDispatcher,
    private val slotKey: String,
) : SecureStorage {
    override val mode: SecureStorageMode = SecureStorageMode.DeviceKeystore

    override suspend fun read(): StoredSecret = operate(StoredSecret.Unavailable) {
        when (val record = backend.read()) {
            is StoredSecret.Found -> StoredSecret.Found(record.value, currentRevision())
            else -> record
        }
    }

    override suspend fun save(value: String): Boolean = saveForSession(value) != null

    override suspend fun saveForSession(value: String): StoredSecret.Found? = operate(null) {
        // 统一拒绝空白及 NUL，防止 C 字符串截断后误报保存成功。
        if (value.isBlank() || '\u0000' in value || !backend.save(value)) return@operate null
        StoredSecret.Found(value, bumpRevision())
    }

    override suspend fun clear(): Boolean = operate(false, ::clearRecord)

    override suspend fun clearIfCurrent(stored: StoredSecret.Found): SecretRemoval =
        operate(SecretRemoval.Unavailable) {
            when (val current = backend.read()) {
                StoredSecret.Missing -> SecretRemoval.Absent
                StoredSecret.Unavailable -> SecretRemoval.Unavailable
                is StoredSecret.Found -> when {
                    current.value != stored.value || stored.revision !== currentRevision() -> SecretRemoval.Replaced
                    clearRecord() -> SecretRemoval.Absent
                    else -> SecretRemoval.Unavailable
                }
            }
        }

    private fun clearRecord(): Boolean {
        if (!backend.clear()) return false
        bumpRevision()
        return true
    }

    private fun currentRevision(): Any = slotRevisions.getOrPut(slotKey) { Any() }

    private fun bumpRevision(): Any = Any().also { slotRevisions[slotKey] = it }

    private suspend fun <T> operate(unavailable: T, action: () -> T): T = withContext(dispatcher) {
        secretMutex.withLock {
            currentCoroutineContext().ensureActive()
            val result = try {
                action()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                unavailable
            }
            currentCoroutineContext().ensureActive()
            result
        }
    }
}
