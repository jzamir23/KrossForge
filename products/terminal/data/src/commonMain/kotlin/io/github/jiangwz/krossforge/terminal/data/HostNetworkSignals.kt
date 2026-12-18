package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.terminal.domain.HostNetworkObserver
import io.github.jiangwz.krossforge.terminal.domain.HostNetworkState
import io.github.jiangwz.krossforge.terminal.domain.HostNetworkStatus
import io.github.jiangwz.krossforge.terminal.domain.NetworkTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlin.time.Clock

internal data class HostNetworkSignal(
    val status: HostNetworkStatus,
    val transport: NetworkTransport = NetworkTransport.Unknown,
)

internal class PlatformHostNetworkObserver(
    signals: Flow<HostNetworkSignal>,
    scope: CoroutineScope,
) : HostNetworkObserver {
    // 多个页面共享一个系统观察器，仅在有订阅者时注册。重复回调不刷新最近变更时间。
    override val states: Flow<HostNetworkState> = signals
        .distinctUntilChanged()
        .map { HostNetworkState(it.status, it.transport, Clock.System.now().toEpochMilliseconds()) }
        .shareIn(scope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), replay = 1)
}
