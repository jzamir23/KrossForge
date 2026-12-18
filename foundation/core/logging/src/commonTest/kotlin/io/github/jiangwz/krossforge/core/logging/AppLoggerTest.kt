package io.github.jiangwz.krossforge.core.logging

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Severity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

class AppLoggerTest {
    @Test
    fun forwardsAllLevelsWithTagAndUnmodifiedMessage() {
        val writer = RecordingWriter()
        val log = kermitAppLogger(LogLevel.Debug, writer)

        log.debug("App") { "调试 100%" }
        log.info("App") { "已就绪" }
        log.warn("Resources") { "可重试" }
        log.error("Resources") { "失败" }

        assertEquals(
            listOf(
                Entry(Severity.Debug, "App", "调试 100%"),
                Entry(Severity.Info, "App", "已就绪"),
                Entry(Severity.Warn, "Resources", "可重试"),
                Entry(Severity.Error, "Resources", "失败"),
            ),
            writer.entries,
        )
    }

    @Test
    fun filtersBeforeEvaluatingMessageWithoutChangingOtherLoggerInstances() {
        val writer = RecordingWriter()
        val quiet = kermitAppLogger(LogLevel.Warn, writer)
        val verbose = kermitAppLogger(LogLevel.Debug, writer)

        quiet.debug("Quiet") { fail("过滤掉的消息不应求值") }
        quiet.info("Quiet") { fail("过滤掉的消息不应求值") }
        verbose.debug("Verbose") { "保留调试" }
        quiet.warn("Quiet") { "保留警告" }

        assertEquals(
            listOf(Entry(Severity.Debug, "Verbose", "保留调试"), Entry(Severity.Warn, "Quiet", "保留警告")),
            writer.entries,
        )
    }

    private data class Entry(val level: Severity, val tag: String, val message: String)

    private class RecordingWriter : LogWriter() {
        val entries = mutableListOf<Entry>()

        override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
            entries += Entry(severity, tag, message)
        }
    }
}
