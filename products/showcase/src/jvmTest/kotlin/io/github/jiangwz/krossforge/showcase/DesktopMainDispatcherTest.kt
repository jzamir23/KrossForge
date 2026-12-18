package io.github.jiangwz.krossforge.showcase

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.ServiceLoader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 验证桌面 JVM 目标已包含 MainDispatcherFactory SPI 并可调度到 Main 调度器。 */
class DesktopMainDispatcherTest {
    @Test
    fun mainDispatcherFactoryServiceLoaderAndDispatchWork() = runBlocking {
        val factoryClass = Class.forName("kotlinx.coroutines.internal.MainDispatcherFactory")
        val providers = ServiceLoader.load(factoryClass, factoryClass.classLoader).toList()
        assertTrue(providers.isNotEmpty(), "应通过 kotlinx-coroutines-swing 提供 MainDispatcherFactory 实现")

        val executedOnMain = withTimeout(5_000L) {
            withContext(Dispatchers.Main) { "main-ok" }
        }
        assertEquals("main-ok", executedOnMain)
    }
}
