package io.github.jiangwz.krossforge.core.security

import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Platform
import com.sun.jna.Pointer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import java.lang.ref.WeakReference
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SecureStorageTest {
    @Test
    fun rejectionOnlyClearsTheCredentialRevisionUsedByTheSession() = runTest {
        val backend = FakeBackend()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val first = SecureStorageOperations(backend, dispatcher, defaultSlotKey("test.security", "slot"))
        val second = SecureStorageOperations(backend, dispatcher, defaultSlotKey("test.security", "slot"))
        assertEquals(SecureStorageMode.DeviceKeystore, first.mode)
        assertTrue(first.save("fixture-old"))
        val old = assertIs<StoredSecret.Found>(first.read())
        assertTrue(second.save("fixture-new"))
        assertEquals(SecretRemoval.Replaced, first.clearIfCurrent(old))
        val recent = assertIs<StoredSecret.Found>(second.saveForSession("fixture-old"))
        assertEquals(SecretRemoval.Replaced, first.clearIfCurrent(old))
        backend.locked = true
        assertEquals(SecretRemoval.Unavailable, second.clearIfCurrent(recent))
        backend.locked = false
        assertEquals(SecretRemoval.Absent, second.clearIfCurrent(recent))
        assertSame(StoredSecret.Missing, first.read())
    }

    @Test
    fun missingFailureAndRecoveryAreDistinct() = runTest {
        val backend = FakeBackend()
        val store = SecureStorageOperations(
            backend,
            StandardTestDispatcher(testScheduler),
            defaultSlotKey("test.security", "slot"),
        )
        assertSame(StoredSecret.Missing, store.read())
        assertTrue(store.clear())
        assertTrue(store.save("fixture-credential"))
        backend.locked = true
        assertSame(StoredSecret.Unavailable, store.read())
        assertFalse(store.save("fixture-replacement"))
        assertFalse(store.clear())
        backend.locked = false
        assertEquals("fixture-credential", assertIs<StoredSecret.Found>(store.read()).value)
        assertTrue(store.clear())
        assertSame(StoredSecret.Missing, store.read())
    }

    @Test
    fun foundDoesNotPrintCredentialAndInvalidInputNeverReachesBackend() = runTest {
        val backend = FakeBackend()
        val store = SecureStorageOperations(
            backend,
            StandardTestDispatcher(testScheduler),
            defaultSlotKey("test.security", "slot"),
        )
        assertFalse(StoredSecret.Found("fixture-credential").toString().contains("fixture-credential"))
        assertFalse(store.save("   "))
        assertFalse(store.save("fixture\u0000suffix"))
        assertSame(StoredSecret.Missing, store.read())
    }

    @Test
    fun backendCancellationPropagatesWithoutPoisoningFollowingCalls() = runTest {
        val backend = FakeBackend()
        val store = SecureStorageOperations(
            backend,
            StandardTestDispatcher(testScheduler),
            defaultSlotKey("test.security", "slot"),
        )
        backend.cancel = true
        assertFailsWith<CancellationException> { store.read() }
        assertFailsWith<CancellationException> { store.save("fixture-credential") }
        assertFailsWith<CancellationException> { store.clear() }
        backend.cancel = false
        assertSame(StoredSecret.Missing, store.read())
    }

    @Test
    fun windowsCredentialStructureHasExpectedNativeSize() {
        assertEquals(if (Native.POINTER_SIZE == 8) 80 else 52, WindowsCredential().size())
    }

    @Test
    fun resolvesMacKeychainSymbolsWithoutOpeningAnyKeychain() {
        if (!Platform.isMac()) return
        val security = NativeLibrary.getInstance(MAC_SECURITY_FRAMEWORK)
        MacKeychainApi::class.java.declaredMethods.forEach { method ->
            assertTrue(com.sun.jna.Pointer.nativeValue(security.getFunction(method.name)) != 0L)
        }
    }

    @Test
    fun rejectsSharedMacJavaEvenWhenLauncherPropertyLooksValid() = runTest {
        if (!Platform.isMac()) return@runTest
        val testIdentity = MacKeychainIdentity(
            appBundleName = "TestBundle.app",
            executableName = "TestApp",
            signingIdentifier = "com.example.test",
        )
        val property = "jpackage.app-path"
        val previous = System.getProperty(property)
        System.setProperty(property, "/Applications/TestBundle.app/Contents/MacOS/TestApp")
        try {
            assertFalse(isMacLauncherAuthorized(testIdentity))
            val store = createSecureStorage(
                service = "com.example.test.security",
                account = "token",
                macIdentity = testIdentity,
            )
            assertSame(StoredSecret.Unavailable, store.read())
            assertFalse(store.save("fixture-unused"))
            assertFalse(store.clear())
        } finally {
            if (previous == null) System.clearProperty(property) else System.setProperty(property, previous)
        }
    }

    @Test
    fun macPathMustIdentifyBundleLauncherNotBundledJava() {
        val testIdentity = MacKeychainIdentity(
            appBundleName = "TestBundle.app",
            executableName = "TestApp",
            signingIdentifier = "com.example.test",
        )
        val bundle = "/Applications/TestBundle.app"
        assertTrue(isMacLauncherPath("$bundle/Contents/MacOS/TestApp", testIdentity))
        assertTrue(isMacLauncherPath("/TestBundle.app/Contents/MacOS/TestApp", testIdentity))
        for (invalid in listOf(
            "$bundle/Contents/runtime/Contents/Home/bin/java",
            "$bundle/Contents/MacOS/../MacOS/TestApp",
            "$bundle/Contents/./MacOS/TestApp",
            "/Applications//TestBundle.app/Contents/MacOS/TestApp",
            "$bundle/Contents/MacOS/TestApp/",
            "Applications/TestBundle.app/Contents/MacOS/TestApp",
            "/Applications/FakeTestBundle.app/Contents/MacOS/TestApp",
            "$bundle/Contents/MacOS/TestApp\u0000",
        )) {
            assertFalse(isMacLauncherPath(invalid, testIdentity), "不应放行非规范路径：$invalid")
        }
    }

    @Test
    fun customMacIdentityMatchesOwnBundleAndRejectsUnsafeValues() {
        val terminal = MacKeychainIdentity(
            appBundleName = "KrossForgeTerminal.app",
            executableName = "KrossForgeTerminal",
            signingIdentifier = "io.github.jiangwz.krossforge.terminal",
        )
        assertTrue(isMacLauncherPath("/Applications/KrossForgeTerminal.app/Contents/MacOS/KrossForgeTerminal", terminal))
        assertFalse(isMacLauncherPath("/Applications/KrossForge.app/Contents/MacOS/KrossForge", terminal))
        assertFalse(isMacLauncherPath("Applications/KrossForgeTerminal.app/Contents/MacOS/KrossForgeTerminal", terminal))

        assertFailsWith<IllegalArgumentException> {
            MacKeychainIdentity("KrossForgeTerminal", "KrossForgeTerminal", "io.github.test")
        }
        assertFailsWith<IllegalArgumentException> {
            MacKeychainIdentity("../Evil.app", "KrossForgeTerminal", "io.github.test")
        }
        assertFailsWith<IllegalArgumentException> {
            MacKeychainIdentity(".app", "KrossForgeTerminal", "io.github.test")
        }
        assertFailsWith<IllegalArgumentException> {
            MacKeychainIdentity("Bad.app", "bin/evil", "io.github.test")
        }
        assertFailsWith<IllegalArgumentException> {
            MacKeychainIdentity("Bad.app", "..", "io.github.test")
        }
        assertFailsWith<IllegalArgumentException> {
            MacKeychainIdentity("Bad.app", "Bin", "")
        }
        assertFailsWith<IllegalArgumentException> {
            MacKeychainIdentity("Bad.app", "Bin", "id\" or true")
        }
        assertFailsWith<IllegalArgumentException> {
            MacKeychainIdentity("Bad.app", "Bin", "id with space")
        }
    }

    @Test
    fun linuxAllowsOnlyStandardSingleUnixEndpointAndService() {
        val path = Path.of("/run/user/1000/bus")
        val standard = "unix:path=$path"
        assertEquals(path, standardSecretBusPath(1000, standard, null, null))
        assertEquals(
            path,
            standardSecretBusPath(1000, "$standard,guid=${"a".repeat(32)}", "org.freedesktop.secrets", null),
        )
        for (address in listOf(
            null,
            "",
            "autolaunch:",
            "tcp:host=127.0.0.1,port=4242",
            "unix:abstract=test",
            "unix:path=/tmp/bus",
            "unix:path=/run/user/1001/bus",
            "$standard;$standard",
            "$standard,path=/tmp/bus",
            "$standard,guid=bad",
        )) {
            assertNull(standardSecretBusPath(1000, address, null, null))
        }
        assertNull(standardSecretBusPath(1000, standard, "org.example.OtherService", null))
        assertNull(standardSecretBusPath(1000, standard, null, "message"))
    }

    @Test
    fun linuxNativeBindingsArePinnedForProcessLifetime() {
        if (!Platform.isLinux()) return
        // 测试自身不持有强引用。缺少可选原生库时无法验证句柄，不吞掉其他初始化错误。
        val reference = try {
            WeakReference(LinuxNativeBindings.get())
        } catch (_: UnsatisfiedLinkError) {
            return
        }
        repeat(8) { LinuxSecureStorage("fixture-service", "fixture-account") }
        repeat(3) { System.gc() }
        val first = checkNotNull(reference.get())
        assertSame(first, LinuxNativeBindings.get())
        assertSame(first.secretLibrary, Native.getNativeLibrary(first.secret))
        assertSame(first.glibLibrary, Native.getNativeLibrary(first.glib))
        assertSame(first.gioLibrary, Native.getNativeLibrary(first.dbus))
        assertSame(first.gioLibrary, Native.getNativeLibrary(first.socketApi))
        assertSame(first.gobjectLibrary, Native.getNativeLibrary(first.gobject))
        assertSame(first.libcLibrary, Native.getNativeLibrary(first.libc))
        assertTrue(Pointer.nativeValue(first.secretLibrary.getFunction("secret_service_get_sync")) != 0L)
        assertTrue(Pointer.nativeValue(first.glibLibrary.getFunction("g_str_hash")) != 0L)
    }

    @Test
    fun independentSlotsDoNotInvalidateEachOthersRevisions() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val slotA = SecureStorageOperations(FakeBackend(), dispatcher, defaultSlotKey("svc.a", "shared"))
        val slotB = SecureStorageOperations(FakeBackend(), dispatcher, defaultSlotKey("svc.b", "shared"))

        val storedA = assertIs<StoredSecret.Found>(slotA.saveForSession("token-a"))
        assertTrue(slotB.save("token-b"))

        assertEquals(SecretRemoval.Absent, slotA.clearIfCurrent(storedA))
        assertSame(StoredSecret.Missing, slotA.read())
        assertEquals("token-b", assertIs<StoredSecret.Found>(slotB.read()).value)
    }

    private class FakeBackend : SecureStorageBackend {
        var locked = false
        var cancel = false
        private var secret: String? = null

        private fun checkAvailable() {
            if (cancel) throw CancellationException()
            check(!locked)
        }

        override fun read(): StoredSecret {
            checkAvailable()
            return secret?.let(StoredSecret::Found) ?: StoredSecret.Missing
        }

        override fun save(value: String): Boolean {
            checkAvailable()
            secret = value
            return true
        }

        override fun clear(): Boolean {
            checkAvailable()
            secret = null
            return true
        }
    }
}
