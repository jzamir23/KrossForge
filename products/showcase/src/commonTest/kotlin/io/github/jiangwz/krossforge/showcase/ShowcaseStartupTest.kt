package io.github.jiangwz.krossforge.showcase

import io.github.jiangwz.krossforge.core.logging.AppLogger
import io.github.jiangwz.krossforge.core.logging.LogLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ShowcaseStartupTest {
    @Test
    fun logsOneAcceptedFramePerLaunchAndNotifiesHostBeforeLogging() {
        val events = mutableListOf<String>()
        val logger = AppLogger { level, tag, message -> events += "$level/$tag: ${message()}" }
        val startup = ShowcaseStartup(logger) { events.add("Ready") }

        repeat(3) { startup.reportFirstFrame("Android") }
        assertEquals(listOf("Ready", androidLine), events)

        // 新进程不从上次界面保存状态读取日志标记。
        ShowcaseStartup(logger).reportFirstFrame("Android")
        assertEquals(listOf("Ready", androidLine, androidLine), events)
    }

    @Test
    fun aHostThatRejectsReadyDoesNotLogSuccess() {
        val messages = mutableListOf<String>()
        val logger = AppLogger { level, tag, message ->
            assertEquals(LogLevel.Info, level)
            assertEquals("KrossForge", tag)
            messages += message()
        }
        var acceptReady = false
        val startup = ShowcaseStartup(logger) { acceptReady }

        startup.reportFirstFrame("Web")
        assertTrue(messages.isEmpty())

        acceptReady = true
        startup.reportFirstFrame("Web")
        startup.reportFirstFrame("Web")
        assertEquals(listOf("我是 Web 平台，KrossForge 已启动，UI 首帧绘制完成。"), messages)
    }

    private val androidLine = "Info/KrossForge: 我是 Android 平台，KrossForge 已启动，UI 首帧绘制完成。"
}
