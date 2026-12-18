package io.github.jiangwz.krossforge.core.logging

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.OSLogWriter

// 通过 Kermit 的固定格式 C 桥接写 OSLog，不在 Kotlin/Native 调用 NSLog 可变参数。
internal actual fun platformWriter(): LogWriter = OSLogWriter(
    subsystem = "io.github.jiangwz.krossforge",
    category = "Kotlin",
    // 动态消息在 Apple 日志中可见；调用方只能传入不含敏感信息的文案。
    publicLogging = true,
)
