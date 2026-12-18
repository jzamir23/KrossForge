package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.terminal.domain.HostNetworkObserver
import io.github.jiangwz.krossforge.terminal.domain.TerminalCredentialStore
import io.github.jiangwz.krossforge.terminal.domain.TerminalRepository
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.dsl.onClose

/** 所有 Domain 端口共享同一平台实例，局部 Koin 容器关闭时一并释放。 */
public fun terminalDataModule(platform: TerminalDataPlatform): Module = module {
    single(createdAtStart = true) { platform } onClose { it?.close() }
    single<TerminalRepository> { get<TerminalDataPlatform>().repository }
    single<TerminalCredentialStore> { get<TerminalRepository>() }
    single<HostNetworkObserver> { get<TerminalDataPlatform>().hostNetworkObserver }
}
