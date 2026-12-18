package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.terminal.domain.HostNetworkStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.net.NetworkInterface
import java.net.SocketException

// JVM 没有跨桌面系统的默认路由变更回调或可靠的物理介质类型，只在观察期间采样本机接口。
internal fun desktopHostNetworkSignals(): Flow<HostNetworkSignal> = flow {
    while (true) {
        emit(HostNetworkSignal(desktopHostStatus()))
        delay(3_000)
    }
}.flowOn(Dispatchers.IO)

private fun desktopHostStatus(): HostNetworkStatus = try {
    val interfaces = NetworkInterface.getNetworkInterfaces()
    when {
        interfaces == null -> HostNetworkStatus.Unknown
        interfaces.asSequence().any { it.isUp && !it.isLoopback && it.inetAddresses.hasMoreElements() } -> HostNetworkStatus.Online
        else -> HostNetworkStatus.Offline
    }
} catch (_: SocketException) {
    HostNetworkStatus.Unknown
} catch (_: SecurityException) {
    HostNetworkStatus.Unknown
}
