@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.terminal.domain.HostNetworkStatus
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

internal fun browserHostNetworkSignals(): Flow<HostNetworkSignal> = callbackFlow {
    val unsubscribe = watchBrowserNetwork { online ->
        val status = when (online) {
            1 -> HostNetworkStatus.Online
            0 -> HostNetworkStatus.Offline
            else -> HostNetworkStatus.Unknown
        }
        trySend(HostNetworkSignal(status))
    }
    awaitClose { unsubscribe() }
}

// 保留同一 JS 监听函数以正确注销；缺失浏览器信号时保持 Unknown。
private fun watchBrowserNetwork(notify: (Int) -> Unit): () -> Unit = js(
    """(() => {
        const update = () => {
            const online = globalThis.navigator?.onLine;
            notify(online === true ? 1 : online === false ? 0 : -1);
        };
        globalThis.addEventListener("online", update);
        globalThis.addEventListener("offline", update);
        update();
        return () => {
            globalThis.removeEventListener("online", update);
            globalThis.removeEventListener("offline", update);
        };
    })()""",
)
