package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.terminal.domain.NetworkTransport

// 仅初始快照与 API 24/25 的可用通知需要在回调外补查传输类型。
internal data class DefaultNetwork<N : Any>(val network: N, val transport: NetworkTransport? = null)

// 注册协程和系统回调线程可能交错，状态变更和非阻塞发送必须保持相同顺序。
internal class DefaultNetworkTracker<N : Any>(
    private val waitForCapabilities: Boolean,
    private val publish: (DefaultNetwork<N>?) -> Unit,
) {
    private var current: N? = null
    private var receivedCallback = false

    @Synchronized
    fun initialize(network: N?) {
        if (receivedCallback) return
        current = network
        publish(network?.let { DefaultNetwork(it) })
    }

    @Synchronized
    fun available(network: N) {
        receivedCallback = true
        current = network
        if (!waitForCapabilities) publish(DefaultNetwork(network))
    }

    @Synchronized
    fun capabilities(network: N, transport: NetworkTransport) {
        if (current == network) publish(DefaultNetwork(network, transport))
    }

    @Synchronized
    fun lost(network: N) {
        if (current != network) return
        current = null
        publish(null)
    }
}
