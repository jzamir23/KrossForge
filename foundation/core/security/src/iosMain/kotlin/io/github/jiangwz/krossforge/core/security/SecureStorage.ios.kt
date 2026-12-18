@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.jiangwz.krossforge.core.security

import kotlinx.cinterop.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import platform.CoreFoundation.*
import platform.Security.*

public fun createSecureStorage(
    service: String,
    account: String,
): SecureStorage {
    validateStorageIdentifier(service)
    validateStorageIdentifier(account)
    return SecureStorageOperations(
        IosSecureStorage(service, account),
        Dispatchers.IO,
        defaultSlotKey(service, account),
    )
}

private class IosSecureStorage(
    private val service: String,
    private val account: String,
) : SecureStorageBackend {
    override fun read(): StoredSecret = withQuery { query ->
        memScoped {
            CFDictionarySetValue(query, kSecReturnData, kCFBooleanTrue)
            val result = alloc<CFTypeRefVar>()
            result.value = null
            val status = SecItemCopyMatching(query, result.ptr)
            val data = result.value
            try {
                when (status) {
                    errSecItemNotFound -> StoredSecret.Missing
                    errSecSuccess -> {
                        check(data != null && CFGetTypeID(data) == CFDataGetTypeID())
                        val size = CFDataGetLength(data.reinterpret())
                        check(size in 1..Int.MAX_VALUE.toLong())
                        val bytes = checkNotNull(CFDataGetBytePtr(data.reinterpret())).readBytes(size.toInt())
                        try {
                            StoredSecret.Found(bytes.decodeToString(throwOnInvalidSequence = true))
                        } finally {
                            bytes.fill(0)
                        }
                    }

                    else -> StoredSecret.Unavailable
                }
            } finally {
                data?.let { CFRelease(it) }
            }
        }
    }

    override fun save(value: String): Boolean {
        val bytes = value.encodeToByteArray(throwOnInvalidSequence = true)
        try {
            return bytes.usePinned { pinned ->
                val data = checkNotNull(CFDataCreate(null, pinned.addressOf(0).reinterpret(), bytes.size.toLong()))
                try {
                    withQuery { query ->
                        withDictionary { changes ->
                            CFDictionarySetValue(changes, kSecValueData, data)
                            CFDictionarySetValue(
                                changes,
                                kSecAttrAccessible,
                                kSecAttrAccessibleWhenUnlockedThisDeviceOnly,
                            )
                            // 优先原地更新，避免先删除后写入失败导致凭据丢失。
                            when (SecItemUpdate(query, changes)) {
                                errSecSuccess -> true
                                errSecItemNotFound -> {
                                    CFDictionarySetValue(query, kSecValueData, data)
                                    CFDictionarySetValue(
                                        query,
                                        kSecAttrAccessible,
                                        kSecAttrAccessibleWhenUnlockedThisDeviceOnly,
                                    )
                                    SecItemAdd(query, null) == errSecSuccess
                                }

                                else -> false
                            }
                        }
                    }
                } finally {
                    CFRelease(data)
                }
            }
        } finally {
            bytes.fill(0)
        }
    }

    override fun clear(): Boolean = withQuery { query ->
        when (SecItemDelete(query)) {
            errSecSuccess, errSecItemNotFound -> true
            else -> false
        }
    }

    private fun <T> withQuery(action: (CFMutableDictionaryRef) -> T): T = withDictionary { query ->
        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
        CFDictionarySetValue(query, kSecAttrSynchronizable, kCFBooleanFalse)
        addIdentifier(query, kSecAttrService, service)
        addIdentifier(query, kSecAttrAccount, account)
        action(query)
    }

    private fun addIdentifier(query: CFMutableDictionaryRef, attribute: CFStringRef?, value: String) {
        val string = checkNotNull(CFStringCreateWithCString(null, value, kCFStringEncodingUTF8))
        try {
            CFDictionarySetValue(query, attribute, string)
        } finally {
            CFRelease(string)
        }
    }

    private fun <T> withDictionary(action: (CFMutableDictionaryRef) -> T): T = memScoped {
        val dictionary = checkNotNull(
            CFDictionaryCreateMutable(
                null,
                0,
                kCFTypeDictionaryKeyCallBacks.ptr,
                kCFTypeDictionaryValueCallBacks.ptr,
            ),
        )
        try {
            action(dictionary)
        } finally {
            CFRelease(dictionary)
        }
    }
}
