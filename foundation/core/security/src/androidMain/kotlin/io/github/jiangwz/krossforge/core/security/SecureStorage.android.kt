package io.github.jiangwz.krossforge.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

public fun createSecureStorage(
    context: Context,
    service: String,
    account: String,
): SecureStorage {
    validateStorageIdentifier(service)
    validateStorageIdentifier(account)
    return SecureStorageOperations(
        AndroidSecureStorage(context.applicationContext, service, account),
        Dispatchers.IO,
        defaultSlotKey(service, account),
    )
}

internal fun androidSecretDigest(service: String, account: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest("$service\u0000$account".encodeToByteArray())
    return buildString(digest.size * 2) {
        for (byte in digest) {
            val value = byte.toInt() and 0xff
            if (value < 0x10) append('0')
            append(value.toString(16))
        }
    }
}

internal fun androidKeystoreAlias(service: String, account: String): String =
    "krossforge.secret.${androidSecretDigest(service, account)}.v1"

internal fun androidSecretFileName(service: String, account: String): String =
    "krossforge-secret-${androidSecretDigest(service, account)}-v1.enc"

private const val KEYSTORE = "AndroidKeyStore"
private const val FORMAT: Byte = 1
private const val IV_SIZE = 12
private const val TAG_BITS = 128
private const val MAX_SECRET_BYTES = 16 * 1024
private const val MAX_RECORD_BYTES = 1 + IV_SIZE + MAX_SECRET_BYTES + TAG_BITS / 8

private class AndroidSecureStorage(
    private val context: Context,
    service: String,
    account: String,
) : SecureStorageBackend {
    // 密钥别名与密文文件名共同绑定 service 与 account 的定长摘要，避免不同产品或同分隔符命名碰撞。
    private val alias = androidKeystoreAlias(service, account)
    private val fileName = androidSecretFileName(service, account)

    private fun file(): AtomicFile = AtomicFile(File(checkNotNull(context.noBackupFilesDir), fileName))
    private fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    override fun read(): StoredSecret {
        val file = file()
        val record = try {
            file.readRecord()
        } catch (missing: FileNotFoundException) {
            if (file.isAbsent()) return StoredSecret.Missing
            throw missing
        } catch (_: IOException) {
            return StoredSecret.Unavailable
        }
        return try {
            val secret = keyStore().getKey(alias, null) as? SecretKey ?: return StoredSecret.Unavailable
            check(record.size > 1 + IV_SIZE + TAG_BITS / 8 && record[0] == FORMAT)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(TAG_BITS, record, 1, IV_SIZE))
            val plaintext = cipher.doFinal(record, 1 + IV_SIZE, record.size - 1 - IV_SIZE)
            try {
                StoredSecret.Found(plaintext.decodeToString(throwOnInvalidSequence = true))
            } finally {
                plaintext.fill(0)
            }
        } catch (_: GeneralSecurityException) {
            StoredSecret.Unavailable
        }
    }

    override fun save(value: String): Boolean {
        val plaintext = value.encodeToByteArray(throwOnInvalidSequence = true)
        val record = try {
            if (plaintext.size > MAX_SECRET_BYTES) return false
            val secret = keyStore().getKey(alias, null) as? SecretKey ?: generateKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            // 由 AndroidKeyStore 随机生成 IV，不自行复用或派生。
            cipher.init(Cipher.ENCRYPT_MODE, secret)
            check(cipher.iv.size == IV_SIZE)
            byteArrayOf(FORMAT) + cipher.iv + cipher.doFinal(plaintext)
        } catch (_: GeneralSecurityException) {
            return false
        } finally {
            plaintext.fill(0)
        }
        val file = file()
        val stream = file.startWrite()
        var finished = false
        try {
            stream.write(record)
            stream.fd.sync()
            file.finishWrite(stream)
            finished = true
        } finally {
            if (!finished) file.failWrite(stream)
        }
        return try {
            file.readRecord().contentEquals(record)
        } catch (_: IOException) {
            false
        }
    }

    override fun clear(): Boolean {
        val file = file()
        file.delete()
        if (!file.isAbsent()) return false
        return try {
            val store = keyStore()
            if (store.containsAlias(alias)) store.deleteEntry(alias)
            !store.containsAlias(alias)
        } catch (_: GeneralSecurityException) {
            false
        }
    }

    private fun generateKey(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
        init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        generateKey()
    }

    private fun AtomicFile.readRecord(): ByteArray = openRead().use { stream ->
        val buffer = ByteArray(MAX_RECORD_BYTES + 1)
        var size = 0
        while (size < buffer.size) {
            val count = stream.read(buffer, size, buffer.size - size)
            if (count < 0) break
            size += count
        }
        check(size <= MAX_RECORD_BYTES)
        buffer.copyOf(size)
    }

    private fun AtomicFile.isAbsent(): Boolean = listOf("", ".bak", ".new").all { suffix ->
        try {
            Os.stat(baseFile.path + suffix)
            false
        } catch (error: ErrnoException) {
            if (error.errno != OsConstants.ENOENT) throw error
            true
        }
    }
}
