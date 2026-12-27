package io.github.jiangwz.krossforge.core.security

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.NativeLong
import com.sun.jna.Platform
import com.sun.jna.Pointer
import com.sun.jna.ptr.NativeLongByReference
import com.sun.jna.ptr.PointerByReference

internal class LinuxSecureStorage(
    private val serviceName: String,
    private val account: String,
) : SecureStorageBackend {
    private val bindings = LinuxNativeBindings.get()
    private val secret = bindings.secret
    private val glib = bindings.glib
    private val dbus = bindings.dbus
    private val socketApi = bindings.socketApi
    private val gobject = bindings.gobject
    private val bus = LinuxSecretBus(dbus, socketApi, gobject, glib, bindings.libc)

    override fun read(): StoredSecret = withCollection { _, collection, attributes ->
        withItems(collection, attributes, SEARCH_ALL or SEARCH_UNLOCK or SEARCH_LOAD_SECRETS) { items ->
            if (items.isEmpty()) return@withItems StoredSecret.Missing
            val item = items.single()
            if (secret.secret_item_get_locked(item) != 0) return@withItems StoredSecret.Unavailable
            val value = secret.secret_item_get_secret(item) ?: return@withItems StoredSecret.Unavailable
            try {
                // Linux ABI 中 size_t 与 unsigned long 等宽。
                val length = NativeLongByReference()
                val bytes = checkNotNull(secret.secret_value_get(value, length))
                val size = length.value.toLong()
                check(size in 1..Int.MAX_VALUE.toLong())
                bytes.decodeSecret(size.toInt())
            } finally {
                secret.secret_value_unref(value)
            }
        }
    }

    override fun save(value: String): Boolean = withCollection { service, collection, attributes ->
        // 显式使用已存在的默认集合路径，不让 libsecret 创建集合或回退到会话集合。
        val path = checkNotNull(dbus.g_dbus_proxy_get_object_path(collection))
        withSecretBytes(value) { bytes, size ->
            val secretValue = checkNotNull(
                secret.secret_value_new(bytes, NativeLong(size.toLong(), true), "text/plain"),
            )
            try {
                checked { error ->
                    secret.secret_service_store_sync(
                        service,
                        null,
                        attributes,
                        path,
                        "KrossForge Secret ($account)",
                        secretValue,
                        null,
                        error,
                    )
                } != 0
            } finally {
                secret.secret_value_unref(secretValue)
            }
        }
    }

    override fun clear(): Boolean = withCollection { _, collection, attributes ->
        // secret_password_clear 可能忽略锁住的条目，必须区分锁定与不存在。
        withItems(collection, attributes, SEARCH_ALL or SEARCH_UNLOCK) { items ->
            items.none { secret.secret_item_get_locked(it) != 0 } && items.all { item ->
                checked { error -> secret.secret_item_delete_sync(item, null, error) } != 0
            }
        }
    }

    private fun <T> withCollection(action: (Pointer, Pointer, Pointer) -> T): T = withService { service ->
        val collection = checkNotNull(
            checked { error ->
                secret.secret_collection_for_alias_sync(service, "default", 0, null, error)
            },
        )
        try {
            check(checkNotNull(dbus.g_dbus_proxy_get_object_path(collection)) != SESSION_PATH)
            val attributes = checkNotNull(
                glib.g_hash_table_new(
                    bindings.glibLibrary.getFunction("g_str_hash"),
                    bindings.glibLibrary.getFunction("g_str_equal"),
                ),
            )
            try {
                withSecretBytes("application") { key, _ ->
                    withSecretBytes("$serviceName/$account") { value, _ ->
                        glib.g_hash_table_insert(attributes, key, value)
                        action(service, collection, attributes)
                    }
                }
            } finally {
                glib.g_hash_table_unref(attributes)
            }
        } finally {
            gobject.g_object_unref(collection)
        }
    }

    private fun <T> withService(action: (Pointer) -> T): T {
        val endpoint = bus.requireStandardEndpoint()
        val service = checkNotNull(checked { error -> secret.secret_service_get_sync(0, null, error) })
        try {
            bus.verifyConnection(service, endpoint)
            return action(service)
        } finally {
            gobject.g_object_unref(service)
        }
    }

    private fun <T> withItems(collection: Pointer, attributes: Pointer, flags: Int, action: (List<Pointer>) -> T): T {
        val list =
            checked { error -> secret.secret_collection_search_sync(collection, null, attributes, flags, null, error) }
        try {
            val items = generateSequence(list) { it.getPointer(Native.POINTER_SIZE.toLong()) }
                .map { checkNotNull(it.getPointer(0)) }
                .toList()
            return action(items)
        } finally {
            generateSequence(list) { it.getPointer(Native.POINTER_SIZE.toLong()) }
                .forEach { gobject.g_object_unref(it.getPointer(0)) }
            glib.g_list_free(list)
        }
    }

    private fun <T> checked(call: (PointerByReference) -> T): T {
        val error = PointerByReference()
        val result = call(error)
        error.value?.let {
            glib.g_error_free(it)
            error("Secret Service 不可用")
        }
        return result
    }

    private companion object {
        const val SEARCH_ALL = 1 shl 1
        const val SEARCH_UNLOCK = 1 shl 2
        const val SEARCH_LOAD_SECRETS = 1 shl 3
        const val SESSION_PATH = "/org/freedesktop/secrets/collection/session"
    }
}

/**
 * 在进程内复用 Linux 原生绑定。JNA 以弱引用缓存原生库，短生命周期的后端被回收时，
 * libsecret 可能被卸载，而 GLib 中注册的 GType 仍然存在。此时重新加载并注册同名类型
 * 可能使下一次凭据操作永久阻塞。这里只保留库和接口，不共享连接、凭据或请求状态。
 */
internal class LinuxNativeBindings private constructor(
    val secret: LinuxSecretApi,
    val glib: LinuxGlibApi,
    val dbus: LinuxGioDbusApi,
    val socketApi: LinuxGioSocketApi,
    val gobject: LinuxGObjectApi,
    val libc: LinuxLibcApi,
    val secretLibrary: NativeLibrary,
    val glibLibrary: NativeLibrary,
    val gioLibrary: NativeLibrary,
    val gobjectLibrary: NativeLibrary,
    val libcLibrary: NativeLibrary,
) {
    companion object {
        private const val SECRET_LIBRARY = "secret-1"
        private const val GLIB_LIBRARY = "glib-2.0"
        private const val GIO_LIBRARY = "gio-2.0"
        private const val GOBJECT_LIBRARY = "gobject-2.0"

        @Volatile
        private var cached: LinuxNativeBindings? = null

        fun get(): LinuxNativeBindings = cached ?: load()

        @Synchronized
        private fun load(): LinuxNativeBindings {
            cached?.let { return it }
            // 任一装载抛 LinkageError 时不做任何缓存，失败不是永久状态。
            val secret = Native.load(SECRET_LIBRARY, LinuxSecretApi::class.java)
            val glib = Native.load(GLIB_LIBRARY, LinuxGlibApi::class.java)
            val dbus = Native.load(GIO_LIBRARY, LinuxGioDbusApi::class.java)
            val socketApi = Native.load(GIO_LIBRARY, LinuxGioSocketApi::class.java)
            val gobject = Native.load(GOBJECT_LIBRARY, LinuxGObjectApi::class.java)
            val libc = Native.load(Platform.C_LIBRARY_NAME, LinuxLibcApi::class.java)
            val bindings = LinuxNativeBindings(
                secret = secret,
                glib = glib,
                dbus = dbus,
                socketApi = socketApi,
                gobject = gobject,
                libc = libc,
                // 直接保留接口实际使用的句柄，避免再按库名查找。
                secretLibrary = Native.getNativeLibrary(secret),
                glibLibrary = Native.getNativeLibrary(glib),
                gioLibrary = Native.getNativeLibrary(dbus),
                gobjectLibrary = Native.getNativeLibrary(gobject),
                libcLibrary = Native.getNativeLibrary(libc),
            )
            cached = bindings
            return bindings
        }
    }
}

internal interface LinuxSecretApi : Library {
    fun secret_service_get_sync(flags: Int, cancel: Pointer?, error: PointerByReference): Pointer?

    fun secret_collection_for_alias_sync(
        service: Pointer,
        alias: String,
        flags: Int,
        cancel: Pointer?,
        error: PointerByReference,
    ): Pointer?

    fun secret_collection_search_sync(
        collection: Pointer,
        schema: Pointer?,
        attributes: Pointer,
        flags: Int,
        cancel: Pointer?,
        error: PointerByReference,
    ): Pointer?

    fun secret_service_store_sync(
        service: Pointer,
        schema: Pointer?,
        attributes: Pointer,
        collection: String,
        label: String,
        value: Pointer,
        cancel: Pointer?,
        error: PointerByReference,
    ): Int

    fun secret_item_get_locked(item: Pointer): Int
    fun secret_item_get_secret(item: Pointer): Pointer?
    fun secret_item_delete_sync(item: Pointer, cancel: Pointer?, error: PointerByReference): Int
    fun secret_value_new(bytes: Pointer, length: NativeLong, type: String): Pointer?
    fun secret_value_get(value: Pointer, length: NativeLongByReference): Pointer?
    fun secret_value_unref(value: Pointer)
}

internal interface LinuxGlibApi : Library {
    fun g_hash_table_new(hash: Pointer, equal: Pointer): Pointer?
    fun g_hash_table_insert(table: Pointer, key: Pointer, value: Pointer): Int
    fun g_hash_table_unref(table: Pointer)
    fun g_list_free(list: Pointer?)
    fun g_error_free(error: Pointer)
}

internal interface LinuxGioDbusApi : Library {
    fun g_dbus_proxy_get_object_path(proxy: Pointer): String?
    fun g_dbus_proxy_get_name(proxy: Pointer): String?
    fun g_dbus_proxy_get_connection(proxy: Pointer): Pointer?
    fun g_dbus_connection_get_stream(connection: Pointer): Pointer?
    fun g_unix_connection_get_type(): NativeLong
    fun g_unix_socket_address_get_type(): NativeLong
}

internal interface LinuxGioSocketApi : Library {
    fun g_socket_connection_get_socket(connection: Pointer): Pointer?
    fun g_socket_connection_get_remote_address(connection: Pointer, error: PointerByReference): Pointer?
    fun g_unix_socket_address_get_address_type(address: Pointer): Int
    fun g_unix_socket_address_get_path(address: Pointer): String?
    fun g_socket_get_credentials(socket: Pointer, error: PointerByReference): Pointer?
    fun g_credentials_get_unix_user(credentials: Pointer, error: PointerByReference): Int
}

internal interface LinuxGObjectApi : Library {
    fun g_object_unref(value: Pointer)
    fun g_type_check_instance_is_a(instance: Pointer, type: NativeLong): Int
}

internal interface LinuxLibcApi : Library {
    fun getuid(): Int
    fun geteuid(): Int
    fun getenv(name: String): Pointer?
}
