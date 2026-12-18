package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

private const val EXTERNAL_REFRESH_MILLIS = 5_000L

/** 目标修改和凭据变更共用互斥锁。探测请求在锁外执行。 */
internal class TerminalAccess(private val store: TerminalStore, probe: EndpointProbe, credentials: TerminalCredentials) {
    val mutex = Mutex()
    val targetChanges = MutableStateFlow(0L)
    val recordChanges = MutableStateFlow(0L)
    val lifetime = RepositoryLifetime(
        onClosing = {
            targetChanges.value = -1
            recordChanges.value = -1
        },
        onReleased = {
            credentials.release()
            try {
                probe.close()
            } finally {
                store.close()
            }
        },
    )

    // 订阅期间本地写入立即唤醒，定期重读其他进程或标签页的提交。关闭和取消均结束等待。
    fun <T : Any> observe(changes: StateFlow<Long>, read: suspend () -> T): Flow<T> = flow {
        while (true) {
            val revision = changes.value
            val snapshot = lifetime.whileOpen { mutex.withLock { read() } } ?: break
            emit(snapshot)
            withTimeoutOrNull(EXTERNAL_REFRESH_MILLIS) { changes.first { it != revision } }
        }
    }.distinctUntilChanged()

    suspend fun <T : Any> withTarget(id: String, action: suspend (Endpoint) -> T): T =
        withTargetState(id) { action(it.endpoint) }

    suspend fun <T : Any> withTargetState(id: String, action: suspend (StoredEndpointState) -> T): T = lifetime.operation {
        mutex.withLock {
            action(requireNotNull(store.state(id)) { "目标不存在" })
        }
    }

    fun targetsChanged() = signal(targetChanges)

    fun historyChanged() = signal(recordChanges)

    private fun signal(flow: MutableStateFlow<Long>) {
        val current = flow.value
        if (current >= 0) flow.compareAndSet(current, current + 1)
    }
}
