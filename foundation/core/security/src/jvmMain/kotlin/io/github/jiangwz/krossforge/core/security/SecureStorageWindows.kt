package io.github.jiangwz.krossforge.core.security

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary

internal class WindowsSecureStorage(
    service: String,
    private val account: String,
) : SecureStorageBackend {
    private val api = Native.load("Advapi32", WindowsCredentialApi::class.java)
    private val target = WString("$service/$account")

    override fun read(): StoredSecret {
        val output = PointerByReference()
        if (api.CredReadW(target, GENERIC, 0, output) == 0) {
            return if (Native.getLastError() == ERROR_NOT_FOUND) StoredSecret.Missing else StoredSecret.Unavailable
        }
        val pointer = checkNotNull(output.value)
        try {
            val item = WindowsCredential(pointer).apply { read() }
            check(item.type == GENERIC && item.blobSize in 1..MAX_BLOB)
            return checkNotNull(item.blob).decodeSecret(item.blobSize)
        } finally {
            api.CredFree(pointer)
        }
    }

    override fun save(value: String): Boolean = withSecretBytes(value) { buffer, size ->
        if (size > MAX_BLOB) return@withSecretBytes false
        val item = WindowsCredential().apply {
            type = GENERIC
            targetName = target
            blobSize = size
            blob = buffer
            // 仅同一台设备上的当前用户；不用可漫游的 CRED_PERSIST_ENTERPRISE。
            persist = LOCAL_MACHINE
            userName = WString(account)
        }
        api.CredWriteW(item, 0) != 0
    }

    override fun clear(): Boolean = api.CredDeleteW(target, GENERIC, 0) != 0 || Native.getLastError() == ERROR_NOT_FOUND

    private companion object {
        const val GENERIC = 1
        const val LOCAL_MACHINE = 2
        const val ERROR_NOT_FOUND = 1168
        const val MAX_BLOB = 2560
    }
}

private interface WindowsCredentialApi : StdCallLibrary {
    fun CredReadW(target: WString, type: Int, flags: Int, output: PointerByReference): Int
    fun CredWriteW(credential: WindowsCredential, flags: Int): Int
    fun CredDeleteW(target: WString, type: Int, flags: Int): Int
    fun CredFree(buffer: Pointer)
}

// FILETIME 为两个 DWORD（四字节对齐），不能用 JVM Long 代替其 ABI 布局。
@Structure.FieldOrder(
    "flags", "type", "targetName", "comment", "lastWrittenLow", "lastWrittenHigh", "blobSize", "blob",
    "persist", "attributeCount", "attributes", "targetAlias", "userName",
)
internal class WindowsCredential(pointer: Pointer? = null) : Structure(pointer) {
    @JvmField
    var flags: Int = 0

    @JvmField
    var type: Int = 0

    @JvmField
    var targetName: WString? = null

    @JvmField
    var comment: WString? = null

    @JvmField
    var lastWrittenLow: Int = 0

    @JvmField
    var lastWrittenHigh: Int = 0

    @JvmField
    var blobSize: Int = 0

    @JvmField
    var blob: Pointer? = null

    @JvmField
    var persist: Int = 0

    @JvmField
    var attributeCount: Int = 0

    @JvmField
    var attributes: Pointer? = null

    @JvmField
    var targetAlias: WString? = null

    @JvmField
    var userName: WString? = null
}
