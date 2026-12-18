package io.github.jiangwz.krossforge.explorer.data

internal actual fun isBrowserTransportFailure(failure: Throwable): Boolean = false

internal actual val sendExplicitUserAgent: Boolean = true
