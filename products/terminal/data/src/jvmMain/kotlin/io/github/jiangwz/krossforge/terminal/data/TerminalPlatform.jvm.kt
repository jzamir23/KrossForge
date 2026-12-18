package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.core.security.MacKeychainIdentity
import io.github.jiangwz.krossforge.core.security.createSecureStorage
import java.nio.file.Path

public fun createTerminalDataPlatform(databasePath: Path? = null): TerminalDataPlatform {
    val identity = MacKeychainIdentity(
        appBundleName = "KrossForgeTerminal.app",
        executableName = "KrossForgeTerminal",
        signingIdentifier = "io.github.jiangwz.krossforge.terminal",
    )
    return assembleTerminalPlatform(createTerminalStore(databasePath), desktopHostNetworkSignals()) { id ->
        createSecureStorage(service = TerminalSecurityService, account = "endpoint-$id", macIdentity = identity)
    }
}
