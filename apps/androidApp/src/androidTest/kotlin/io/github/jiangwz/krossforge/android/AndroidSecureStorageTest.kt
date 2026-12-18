package io.github.jiangwz.krossforge.android

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.jiangwz.krossforge.core.security.StoredSecret
import io.github.jiangwz.krossforge.core.security.createSecureStorage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AndroidSecureStorageTest {
    @Test
    fun distinctServicesWithSameAccountRemainIsolated() = runBlocking {
        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val storeA = createSecureStorage(context, service = "test.krossforge.svcA", account = "shared")
        val storeB = createSecureStorage(context, service = "test.krossforge.svcB", account = "shared")
        try {
            assertTrue(storeA.save("secret-a"))
            assertTrue(storeB.save("secret-b"))

            val readA = storeA.read() as StoredSecret.Found
            val readB = storeB.read() as StoredSecret.Found
            assertEquals("secret-a", readA.value)
            assertEquals("secret-b", readB.value)

            assertTrue(storeA.clear())
            assertEquals(StoredSecret.Missing, storeA.read())
            assertEquals("secret-b", (storeB.read() as StoredSecret.Found).value)
        } finally {
            storeA.clear()
            storeB.clear()
        }
    }
}
