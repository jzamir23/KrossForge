package io.github.jiangwz.krossforge.terminal.data

import android.content.Context
import io.github.jiangwz.krossforge.core.security.createSecureStorage

public fun createTerminalDataPlatform(context: Context): TerminalDataPlatform {
    val app = context.applicationContext
    return assembleTerminalPlatform(createTerminalStore(app), androidHostNetworkSignals(app)) { id ->
        createSecureStorage(app, service = TerminalSecurityService, account = "endpoint-$id")
    }
}
