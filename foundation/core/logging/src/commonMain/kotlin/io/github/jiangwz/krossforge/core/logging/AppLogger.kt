package io.github.jiangwz.krossforge.core.logging

public enum class LogLevel {
    Debug,
    Info,
    Warn,
    Error,
}

/** 由组合根注入的日志入口。消息延迟构造，不得包含凭据或个人敏感信息。 */
public fun interface AppLogger {
    public fun log(level: LogLevel, tag: String, message: () -> String)
}

public fun AppLogger.debug(tag: String, message: () -> String): Unit = log(LogLevel.Debug, tag, message)
public fun AppLogger.info(tag: String, message: () -> String): Unit = log(LogLevel.Info, tag, message)
public fun AppLogger.warn(tag: String, message: () -> String): Unit = log(LogLevel.Warn, tag, message)
public fun AppLogger.error(tag: String, message: () -> String): Unit = log(LogLevel.Error, tag, message)
