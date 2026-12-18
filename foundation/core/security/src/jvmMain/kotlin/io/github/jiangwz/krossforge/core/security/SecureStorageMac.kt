package io.github.jiangwz.krossforge.core.security

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference

// 使用默认钥匙串的 generic password；不执行 security CLI，也不要求应用 entitlement。
internal class MacSecureStorage(
    baseService: String,
    private val account: String,
    private val macIdentity: MacKeychainIdentity,
) : SecureStorageBackend {
    private val service = "$baseService.packaged-v1"
    private val security = Native.load(MAC_SECURITY_FRAMEWORK, MacKeychainApi::class.java)
    private val core = Native.load(MAC_CORE_FOUNDATION, MacKeychainCoreApi::class.java)
    private val serviceSize = service.encodeToByteArray().size
    private val accountSize = account.encodeToByteArray().size

    override fun read(): StoredSecret = withDefaultKeychain { keychain ->
        val size = IntByReference()
        val password = PointerByReference()
        val status = find(keychain, size, password, null)
        val pointer = password.value
        try {
            when (status) {
                0 -> checkNotNull(pointer).decodeSecret(size.value)
                ITEM_NOT_FOUND -> StoredSecret.Missing
                else -> StoredSecret.Unavailable
            }
        } finally {
            if (pointer != null) security.SecKeychainItemFreeContent(null, pointer)
        }
    }

    override fun save(value: String): Boolean = withSecretBytes(value) { bytes, size ->
        withDefaultKeychain { keychain ->
            withItem(keychain) { status, item ->
                when (status) {
                    0 -> security.SecKeychainItemModifyAttributesAndData(checkNotNull(item), null, size, bytes) == 0
                    ITEM_NOT_FOUND -> security.SecKeychainAddGenericPassword(
                        keychain,
                        serviceSize,
                        service,
                        accountSize,
                        account,
                        size,
                        bytes,
                        null,
                    ) == 0

                    else -> false
                }
            }
        }
    }

    override fun clear(): Boolean = withDefaultKeychain { keychain ->
        withItem(keychain) { status, item ->
            when (status) {
                0 -> {
                    val deleted = security.SecKeychainItemDelete(checkNotNull(item))
                    deleted == 0 || deleted == ITEM_NOT_FOUND
                }

                ITEM_NOT_FOUND -> true
                else -> false
            }
        }
    }

    private fun <T> withDefaultKeychain(action: (Pointer) -> T): T {
        check(isMacLauncherAuthorized(macIdentity))
        val output = PointerByReference()
        check(security.SecKeychainCopyDefault(output) == 0)
        val keychain = checkNotNull(output.value)
        try {
            val state = IntByReference()
            check(security.SecKeychainGetStatus(keychain, state) == 0 && state.value and UNLOCKED != 0)
            return action(keychain)
        } finally {
            core.CFRelease(keychain)
        }
    }

    private fun <T> withItem(keychain: Pointer, action: (Int, Pointer?) -> T): T {
        val item = PointerByReference()
        val status = find(keychain, null, null, item)
        return try {
            action(status, item.value)
        } finally {
            item.value?.let(core::CFRelease)
        }
    }

    private fun find(
        keychain: Pointer,
        size: IntByReference?,
        bytes: PointerByReference?,
        item: PointerByReference?,
    ): Int = security.SecKeychainFindGenericPassword(
        keychain,
        serviceSize,
        service,
        accountSize,
        account,
        size,
        bytes,
        item,
    )

    private companion object {
        const val UNLOCKED = 1
        const val ITEM_NOT_FOUND = -25300
    }
}

internal interface MacKeychainApi : Library {
    fun SecKeychainCopyDefault(keychain: PointerByReference): Int
    fun SecKeychainGetStatus(keychain: Pointer, status: IntByReference): Int

    fun SecKeychainFindGenericPassword(
        keychain: Pointer?,
        serviceSize: Int,
        service: String,
        accountSize: Int,
        account: String,
        size: IntByReference?,
        data: PointerByReference?,
        item: PointerByReference?,
    ): Int

    fun SecKeychainAddGenericPassword(
        keychain: Pointer?,
        serviceSize: Int,
        service: String,
        accountSize: Int,
        account: String,
        size: Int,
        data: Pointer,
        item: PointerByReference?,
    ): Int

    fun SecKeychainItemModifyAttributesAndData(item: Pointer, attributes: Pointer?, size: Int, data: Pointer): Int
    fun SecKeychainItemDelete(item: Pointer): Int
    fun SecKeychainItemFreeContent(attributes: Pointer?, data: Pointer): Int
}

private interface MacKeychainCoreApi : Library {
    fun CFRelease(value: Pointer)
}
