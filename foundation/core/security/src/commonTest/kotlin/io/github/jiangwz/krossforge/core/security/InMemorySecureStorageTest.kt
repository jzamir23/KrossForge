package io.github.jiangwz.krossforge.core.security

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class InMemorySecureStorageTest {
    @Test
    fun memoryStorageMaintainsRevisionsAndRejectsInvalidValues() = runTest {
        val storage = InMemorySecureStorage()
        assertEquals(SecureStorageMode.SessionMemory, storage.mode)
        assertSame(StoredSecret.Missing, storage.read())

        assertFalse(storage.save("   "))
        assertFalse(storage.save("abc\u0000def"))
        assertNull(storage.saveForSession(""))

        val first = assertNotNull(storage.saveForSession("token-one"))
        assertFalse(first.toString().contains("token-one"))
        assertEquals("token-one", assertIs<StoredSecret.Found>(storage.read()).value)

        val second = assertNotNull(storage.saveForSession("token-two"))
        assertEquals(SecretRemoval.Replaced, storage.clearIfCurrent(first))
        assertEquals("token-two", assertIs<StoredSecret.Found>(storage.read()).value)

        assertEquals(SecretRemoval.Absent, storage.clearIfCurrent(second))
        assertSame(StoredSecret.Missing, storage.read())
        assertTrue(storage.clear())
    }
}
