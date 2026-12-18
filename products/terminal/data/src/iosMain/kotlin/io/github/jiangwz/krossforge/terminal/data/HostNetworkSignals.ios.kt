@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.terminal.domain.HostNetworkStatus
import io.github.jiangwz.krossforge.terminal.domain.NetworkTransport
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import platform.Network.nw_interface_type_cellular
import platform.Network.nw_interface_type_wifi
import platform.Network.nw_interface_type_wired
import platform.Network.nw_path_get_status
import platform.Network.nw_path_monitor_cancel
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_status_satisfied
import platform.Network.nw_path_status_unsatisfied
import platform.Network.nw_path_t
import platform.Network.nw_path_uses_interface_type
import platform.darwin.dispatch_get_main_queue

internal fun iosHostNetworkSignals(): Flow<HostNetworkSignal> = callbackFlow {
    val monitor = nw_path_monitor_create()
    if (monitor == null) {
        trySend(HostNetworkSignal(HostNetworkStatus.Unknown))
        close()
        return@callbackFlow
    }
    nw_path_monitor_set_queue(monitor, dispatch_get_main_queue())
    nw_path_monitor_set_update_handler(monitor) { path -> trySend(path.toNetworkSignal()) }
    nw_path_monitor_start(monitor)
    awaitClose { nw_path_monitor_cancel(monitor) }
}

private fun nw_path_t.toNetworkSignal(): HostNetworkSignal {
    if (this == null) return HostNetworkSignal(HostNetworkStatus.Unknown)
    return when (nw_path_get_status(this)) {
        nw_path_status_satisfied -> HostNetworkSignal(HostNetworkStatus.Online, transport())
        nw_path_status_unsatisfied -> HostNetworkSignal(HostNetworkStatus.Offline)
        else -> HostNetworkSignal(HostNetworkStatus.Unknown)
    }
}

private fun nw_path_t.transport(): NetworkTransport = when {
    nw_path_uses_interface_type(this, nw_interface_type_wifi) -> NetworkTransport.Wifi
    nw_path_uses_interface_type(this, nw_interface_type_cellular) -> NetworkTransport.Cellular
    nw_path_uses_interface_type(this, nw_interface_type_wired) -> NetworkTransport.Ethernet
    else -> NetworkTransport.Other
}
