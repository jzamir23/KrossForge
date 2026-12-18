package io.github.jiangwz.krossforge.core.security

import com.sun.jna.Memory
import com.sun.jna.Platform
import com.sun.jna.Pointer
import kotlinx.coroutines.Dispatchers

public fun createSecureStorage(
    service: String,
    account: String,
    macIdentity: MacKeychainIdentity,
): SecureStorage {
    validateStorageIdentifier(service)
    validateStorageIdentifier(account)
    return SecureStorageOperations(
        DesktopSecureStorage(service, account, macIdentity),
        Dispatchers.IO,
        defaultSlotKey(service, account),
    )
}

private class DesktopSecureStorage(
    private val service: String,
    private val account: String,
    private val macIdentity: MacKeychainIdentity,
) : SecureStorageBackend {
    override fun read(): StoredSecret = withPlatform(StoredSecret.Unavailable, SecureStorageBackend::read)
    override fun save(value: String): Boolean = withPlatform(false) { it.save(value) }
    override fun clear(): Boolean = withPlatform(false, SecureStorageBackend::clear)

    // 每次重新尝试装载和访问；锁定、会话未就绪或 native 库缺失不是永久状态。
    private fun <T> withPlatform(unavailable: T, action: (SecureStorageBackend) -> T): T = try {
        when {
            Platform.isMac() -> action(MacSecureStorage(service, account, macIdentity))
            Platform.isWindows() -> action(WindowsSecureStorage(service, account))
            Platform.isLinux() -> action(LinuxSecureStorage(service, account))
            else -> unavailable
        }
    } catch (_: LinkageError) {
        unavailable
    }
}

internal inline fun <T> withSecretBytes(value: String, action: (Memory, Int) -> T): T {
    val bytes = value.encodeToByteArray(throwOnInvalidSequence = true)
    try {
        return Memory(bytes.size.toLong() + 1).use { buffer ->
            try {
                buffer.write(0, bytes, 0, bytes.size)
                buffer.setByte(bytes.size.toLong(), 0)
                action(buffer, bytes.size)
            } finally {
                buffer.clear()
            }
        }
    } finally {
        bytes.fill(0)
    }
}

internal fun Pointer.decodeSecret(size: Int): StoredSecret {
    check(size > 0)
    val bytes = getByteArray(0, size)
    return try {
        StoredSecret.Found(bytes.decodeToString(throwOnInvalidSequence = true))
    } finally {
        bytes.fill(0)
    }
}
