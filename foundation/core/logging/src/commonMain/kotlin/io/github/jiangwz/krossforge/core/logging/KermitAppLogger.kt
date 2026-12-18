package io.github.jiangwz.krossforge.core.logging

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import co.touchlab.kermit.StaticConfig

/** 创建拥有独立过滤配置的日志实例，不修改 Kermit 全局 Logger。 */
public fun createPlatformAppLogger(minLevel: LogLevel = LogLevel.Info): AppLogger =
    kermitAppLogger(minLevel, platformWriter())

internal fun kermitAppLogger(minLevel: LogLevel, writer: LogWriter): AppLogger {
    val logger = Logger(StaticConfig(minSeverity = minLevel.toSeverity(), logWriterList = listOf(writer)))
    return AppLogger { level, tag, message ->
        logger.logBlock(level.toSeverity(), tag, throwable = null, message = message)
    }
}

private fun LogLevel.toSeverity(): Severity = when (this) {
    LogLevel.Debug -> Severity.Debug
    LogLevel.Info -> Severity.Info
    LogLevel.Warn -> Severity.Warn
    LogLevel.Error -> Severity.Error
}

internal expect fun platformWriter(): LogWriter
