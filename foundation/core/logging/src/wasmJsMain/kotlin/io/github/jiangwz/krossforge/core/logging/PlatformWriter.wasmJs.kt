package io.github.jiangwz.krossforge.core.logging

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.platformLogWriter

internal actual fun platformWriter(): LogWriter = platformLogWriter()
