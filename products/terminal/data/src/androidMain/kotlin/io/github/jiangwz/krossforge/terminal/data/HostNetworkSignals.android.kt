package io.github.jiangwz.krossforge.terminal.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import io.github.jiangwz.krossforge.terminal.domain.HostNetworkStatus
import io.github.jiangwz.krossforge.terminal.domain.NetworkTransport
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

internal fun androidHostNetworkSignals(context: Context): Flow<HostNetworkSignal> {
    val manager = context.getSystemService(ConnectivityManager::class.java)
        ?: return flowOf(HostNetworkSignal(HostNetworkStatus.Unknown))
    return callbackFlow<DefaultNetwork<Network>?> {
        // 从 API 26 起系统保证 onAvailable 后立即发送能力，直接使用事件携带的快照。
        val tracker = DefaultNetworkTracker<Network>(waitForCapabilities = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            trySend(it)
        }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = tracker.available(network)

            override fun onLost(network: Network) = tracker.lost(network)

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                tracker.capabilities(network, networkCapabilities.transport())
            }
        }
        manager.registerDefaultNetworkCallback(callback)
        try {
            tracker.initialize(manager.activeNetwork)
            awaitClose()
        } finally {
            manager.unregisterNetworkCallback(callback)
        }
    }.conflate().map { current ->
        // 默认网络丢失时以 onLost 为准，重查 activeNetwork 可能仍得到刚断开的网络。
        if (current == null) return@map HostNetworkSignal(HostNetworkStatus.Offline)
        val transport = current.transport ?: manager.getNetworkCapabilities(current.network)?.transport()
            ?: return@map HostNetworkSignal(HostNetworkStatus.Unknown)
        HostNetworkSignal(HostNetworkStatus.Online, transport)
    }.catch { failure ->
        if (failure !is SecurityException) throw failure
        emit(HostNetworkSignal(HostNetworkStatus.Unknown))
    }
}

private fun NetworkCapabilities.transport(): NetworkTransport = when {
    hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkTransport.Wifi
    hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkTransport.Cellular
    hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkTransport.Ethernet
    else -> NetworkTransport.Other
}
