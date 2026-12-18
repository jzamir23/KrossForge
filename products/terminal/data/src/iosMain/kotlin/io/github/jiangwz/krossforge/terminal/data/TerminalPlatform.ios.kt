package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.core.security.createSecureStorage

public fun createTerminalDataPlatform(): TerminalDataPlatform =
    assembleTerminalPlatform(createTerminalStore(), iosHostNetworkSignals()) { id ->
        createSecureStorage(service = TerminalSecurityService, account = "endpoint-$id")
    }
