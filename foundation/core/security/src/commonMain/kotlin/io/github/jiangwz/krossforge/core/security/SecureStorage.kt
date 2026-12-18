package io.github.jiangwz.krossforge.core.security

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

public enum class SecureStorageMode {
    DeviceKeystore,
    SessionMemory,
}

public enum class SecretRemoval {
    Absent,
    Replaced,
    Unavailable,
}

public sealed interface StoredSecret {
    /** 不用 data class，避免将凭据明文纳入默认字符串表示或日志输出。 */
    public class Found internal constructor(
        public val value: String,
        internal val revision: Any?,
    ) : StoredSecret {
        public constructor(value: String) : this(value, null)

        override fun toString(): String = "StoredSecret.Found(***)"
    }

    public data object Missing : StoredSecret

    public data object Unavailable : StoredSecret
}

/** 跨平台敏感凭据存储契约。设备不支持硬件/系统安全区时只允许明确退化为会话内存。 */
public interface SecureStorage {
    public val mode: SecureStorageMode

    public suspend fun read(): StoredSecret

    public suspend fun save(value: String): Boolean

    public suspend fun clear(): Boolean

    /** 返回本次保存的凭据快照，用于会话后续的条件清理。 */
    public suspend fun saveForSession(value: String): StoredSecret.Found? =
        if (save(value)) StoredSecret.Found(value) else null

    /** 仅删除仍与 [stored] 一致的记录，防止旧会话误删新写入的凭据。 */
    public suspend fun clearIfCurrent(stored: StoredSecret.Found): SecretRemoval = SecretRemoval.Unavailable
}

/** 仅留在当前进程内存中的凭据容器，适用于 Web 等无设备硬件密钥库的环境。 */
public class InMemorySecureStorage : SecureStorage {
    private val mutex = Mutex()
    private var currentValue: String? = null
    private var revision = Any()

    override val mode: SecureStorageMode = SecureStorageMode.SessionMemory

    override suspend fun read(): StoredSecret = mutex.withLock {
        val value = currentValue ?: return@withLock StoredSecret.Missing
        StoredSecret.Found(value, revision)
    }

    override suspend fun save(value: String): Boolean = saveForSession(value) != null

    override suspend fun saveForSession(value: String): StoredSecret.Found? = mutex.withLock {
        if (value.isBlank() || '\u0000' in value) return@withLock null
        currentValue = value
        revision = Any()
        StoredSecret.Found(value, revision)
    }

    override suspend fun clear(): Boolean = mutex.withLock {
        currentValue = null
        revision = Any()
        true
    }

    override suspend fun clearIfCurrent(stored: StoredSecret.Found): SecretRemoval = mutex.withLock {
        val value = currentValue ?: return@withLock SecretRemoval.Absent
        if (value != stored.value || stored.revision !== revision) {
            SecretRemoval.Replaced
        } else {
            currentValue = null
            revision = Any()
            SecretRemoval.Absent
        }
    }
}
