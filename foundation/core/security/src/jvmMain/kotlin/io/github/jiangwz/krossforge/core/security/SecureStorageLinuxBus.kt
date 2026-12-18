package io.github.jiangwz.krossforge.core.security

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Platform
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

private const val SERVICE_NAME = "org.freedesktop.secrets"
private val dbusGuid = Regex("[0-9a-fA-F]{32}")

internal fun standardSecretBusPath(uid: Int, address: String?, service: String?, debug: String?): Path? {
    if (uid <= 0) return null
    if (service != null && service != SERVICE_NAME) return null
    if (!debug.isNullOrEmpty()) return null
    val path = Path.of("/run/user/$uid/bus")
    val standard = "unix:path=$path"
    if (!isStandardDbusAddress(address, standard)) return null
    return path
}

private fun isStandardDbusAddress(address: String?, standard: String): Boolean {
    if (address == standard) return true
    if (address == null || !address.startsWith("$standard,guid=")) return false
    return dbusGuid.matches(address.substringAfter(",guid="))
}

internal class LinuxSecretBus(
    private val dbus: LinuxGioDbusApi,
    private val socketApi: LinuxGioSocketApi,
    private val gobject: LinuxGObjectApi,
    private val glib: LinuxGlibApi,
) {
    private val libc = Native.load(Platform.C_LIBRARY_NAME, LinuxLibcApi::class.java)

    fun requireStandardEndpoint(): Endpoint {
        val uid = libc.getuid()
        check(uid == libc.geteuid())
        // 未显式指定标准地址也拒绝，避免 GLib 在缺少 socket 时自动启动或回退到其他总线。
        val path = checkNotNull(
            standardSecretBusPath(
                uid,
                env("DBUS_SESSION_BUS_ADDRESS"),
                env("SECRET_SERVICE_BUS_NAME"),
                env("G_DBUS_DEBUG"),
            ),
        )
        val runtime = attrs(path.parent)
        check(runtime["uid"] == uid && (runtime.getValue("mode") as Int) and 0xf1ff == 0x41c0) // 目录、0700
        val socket = attrs(path)
        check(socket["uid"] == uid && (socket.getValue("mode") as Int) and 0xf000 == 0xc000) // Unix socket
        return Endpoint(path, uid)
    }

    fun verifyConnection(service: Pointer, endpoint: Endpoint) {
        // 核验实际被使用的代理和 socket，不能只信任环境字符串或 GLib 的缓存连接。
        check(dbus.g_dbus_proxy_get_name(service) == SERVICE_NAME)
        val connection = checkNotNull(dbus.g_dbus_proxy_get_connection(service))
        val stream = checkNotNull(dbus.g_dbus_connection_get_stream(connection))
        check(gobject.g_type_check_instance_is_a(stream, dbus.g_unix_connection_get_type()) != 0)
        val address = checkNotNull(checked { socketApi.g_socket_connection_get_remote_address(stream, it) })
        try {
            check(gobject.g_type_check_instance_is_a(address, dbus.g_unix_socket_address_get_type()) != 0)
            check(socketApi.g_unix_socket_address_get_address_type(address) == 2) // G_UNIX_SOCKET_ADDRESS_PATH
            check(socketApi.g_unix_socket_address_get_path(address) == endpoint.path.toString())
        } finally {
            gobject.g_object_unref(address)
        }
        val socket = checkNotNull(socketApi.g_socket_connection_get_socket(stream))
        val credentials = checkNotNull(checked { socketApi.g_socket_get_credentials(socket, it) })
        try {
            check(checked { socketApi.g_credentials_get_unix_user(credentials, it) } == endpoint.uid)
        } finally {
            gobject.g_object_unref(credentials)
        }
    }

    private fun attrs(path: Path): Map<String, Any> =
        Files.readAttributes(path, "unix:uid,mode", LinkOption.NOFOLLOW_LINKS)

    private fun env(name: String): String? = libc.getenv(name)?.getString(0, "UTF-8")

    private fun <T> checked(call: (PointerByReference) -> T): T {
        val error = PointerByReference()
        val result = call(error)
        error.value?.let {
            glib.g_error_free(it)
            error("无法核验本地 Secret Service 连接")
        }
        return result
    }

    internal class Endpoint(val path: Path, val uid: Int)
}

private interface LinuxLibcApi : Library {
    fun getuid(): Int
    fun geteuid(): Int
    fun getenv(name: String): Pointer?
}
