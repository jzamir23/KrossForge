package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.core.security.SecureStorage
import io.github.jiangwz.krossforge.terminal.domain.HostNetworkObserver
import io.github.jiangwz.krossforge.terminal.domain.TerminalRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow

internal const val TerminalSecurityService = "io.github.jiangwz.krossforge.terminal.security"

/** 产品组合根持有，退出时关闭网络观察、探测客户端与本地存储。 */
public class TerminalDataPlatform internal constructor(
    public val repository: TerminalRepository,
    signals: Flow<HostNetworkSignal>,
) : AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    public val hostNetworkObserver: HostNetworkObserver = PlatformHostNetworkObserver(signals, scope)

    override fun close() {
        scope.cancel()
        repository.close()
    }
}

internal fun assembleTerminalPlatform(
    store: TerminalStore,
    signals: Flow<HostNetworkSignal>,
    slot: (String) -> SecureStorage,
): TerminalDataPlatform {
    val probe = runCatching(::createEndpointProbe).onFailure { store.close() }.getOrThrow()
    return TerminalDataPlatform(DefaultTerminalRepository(store, TerminalCredentials(slot), probe), signals)
}
