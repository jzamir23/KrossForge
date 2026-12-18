package io.github.jiangwz.krossforge.core.security

import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference

internal const val MAC_SECURITY_FRAMEWORK = "/System/Library/Frameworks/Security.framework/Versions/A/Security"
internal const val MAC_CORE_FOUNDATION =
    "/System/Library/Frameworks/CoreFoundation.framework/Versions/A/CoreFoundation"

private val safeNamePattern = Regex("^[A-Za-z0-9][A-Za-z0-9._ -]{0,127}$")
private val signingIdentifierPattern = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,254}$")

/**
 * macOS 打包产物访问默认 Keychain 的应用身份描述，由调用方产品显式传入。
 */
public data class MacKeychainIdentity(
    public val appBundleName: String,
    public val executableName: String,
    public val signingIdentifier: String,
) {
    init {
        require(appBundleName.endsWith(".app") && isSafeBundleSegment(appBundleName.removeSuffix(".app"))) {
            "appBundleName 须为合法的 *.app 目录名"
        }
        require(isSafeBundleSegment(executableName)) {
            "executableName 须为合法的单段可执行文件名"
        }
        require(signingIdentifierPattern.matches(signingIdentifier)) {
            "signingIdentifier 含非法字符"
        }
    }
}

private fun isSafeBundleSegment(value: String): Boolean {
    if (value != value.trim() || value == "." || value == "..") return false
    return safeNamePattern.matches(value)
}

// 按 macOS POSIX 路径语义校验，避免在 Windows 上经默认文件系统解析 "/..." 时误判为非绝对路径。
internal fun isMacLauncherPath(
    path: String,
    identity: MacKeychainIdentity,
): Boolean {
    if (!path.startsWith("/") || path.contains('\u0000')) return false
    val expectedSuffix = listOf(identity.appBundleName, "Contents", "MacOS", identity.executableName)
    val segments = path.substring(1).split('/')
    return segments.size >= expectedSuffix.size &&
        segments.none { it.isEmpty() || it == "." || it == ".." } &&
        segments.takeLast(expectedSuffix.size) == expectedSuffix
}

internal fun isMacLauncherAuthorized(
    identity: MacKeychainIdentity,
): Boolean {
    val proc = Native.load("/usr/lib/libproc.dylib", MacProcApi::class.java)
    val launcher = Memory(4096).use { path -> // PROC_PIDPATHINFO_MAXSIZE = 4 * MAXPATHLEN。
        val pid = Math.toIntExact(ProcessHandle.current().pid())
        if (proc.proc_pidpath(pid, path, path.size().toInt()) <= 0) return false
        path.getString(0, "UTF-8")
    }
    if (!isMacLauncherPath(launcher, identity)) return false

    val security = Native.load(MAC_SECURITY_FRAMEWORK, MacSigningApi::class.java)
    val core = Native.load(MAC_CORE_FOUNDATION, MacSigningCoreApi::class.java)
    val text = core.CFStringCreateWithCString(
        null,
        "identifier \"${identity.signingIdentifier}\"",
        0x08000100,
    ) ?: return false
    try {
        return core.withRetainedCode({ security.SecRequirementCreateWithString(text, 0, it) }) { requirement ->
            core.withRetainedCode({ security.SecCodeCopySelf(0, it) }) { code ->
                // 校验当前运行的代码，再校验磁盘签名及 bundle 资源封印；允许有效的 ad-hoc 签名。
                security.SecCodeCheckValidity(code, 0, requirement) == 0 &&
                    core.withRetainedCode({ security.SecCodeCopyStaticCode(code, 0, it) }) { staticCode ->
                        security.SecStaticCodeCheckValidity(staticCode, 1 shl 4, requirement) == 0
                    }
            }
        }
    } finally {
        core.CFRelease(text)
    }
}

private inline fun MacSigningCoreApi.withRetainedCode(
    copy: (PointerByReference) -> Int,
    check: (Pointer) -> Boolean,
): Boolean {
    val output = PointerByReference()
    if (copy(output) != 0) return false
    val value = output.value ?: return false
    return try {
        check(value)
    } finally {
        CFRelease(value)
    }
}

private interface MacProcApi : Library {
    fun proc_pidpath(pid: Int, buffer: Pointer, size: Int): Int
}

private interface MacSigningApi : Library {
    fun SecRequirementCreateWithString(text: Pointer, flags: Int, requirement: PointerByReference): Int
    fun SecCodeCopySelf(flags: Int, code: PointerByReference): Int
    fun SecCodeCheckValidity(code: Pointer, flags: Int, requirement: Pointer): Int
    fun SecCodeCopyStaticCode(code: Pointer, flags: Int, staticCode: PointerByReference): Int
    fun SecStaticCodeCheckValidity(code: Pointer, flags: Int, requirement: Pointer): Int
}

private interface MacSigningCoreApi : Library {
    fun CFStringCreateWithCString(allocator: Pointer?, text: String, encoding: Int): Pointer?
    fun CFRelease(value: Pointer)
}
