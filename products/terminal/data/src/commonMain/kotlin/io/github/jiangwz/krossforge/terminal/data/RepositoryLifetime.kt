package io.github.jiangwz.krossforge.terminal.data

import kotlinx.coroutines.flow.MutableStateFlow

internal class RepositoryLifetime(private val onClosing: () -> Unit, private val onReleased: () -> Unit) {
    private val lifetime = MutableStateFlow(Lifetime())

    suspend fun <T : Any> operation(action: suspend () -> T): T =
        checkNotNull(whileOpen(action)) { "仓库已关闭" }

    // 关闭后拒绝新请求，正在执行的操作释放最后一份使用权时再关闭驱动和网络客户端。
    private data class Lifetime(val users: Int = 0, val closed: Boolean = false)

    suspend fun <T> whileOpen(action: suspend () -> T): T? {
        while (true) {
            val state = lifetime.value
            if (state.closed) return null
            if (lifetime.compareAndSet(state, state.copy(users = state.users + 1))) break
        }
        return try {
            action()
        } finally {
            release(closing = false)
        }
    }

    fun close() {
        release(closing = true)
    }

    private fun release(closing: Boolean) {
        while (true) {
            val old = lifetime.value
            if (closing && old.closed) return
            val next = if (closing) old.copy(closed = true) else old.copy(users = old.users - 1)
            if (lifetime.compareAndSet(old, next)) {
                if (closing) {
                    onClosing()
                }
                if (next.closed && next.users == 0) {
                    onReleased()
                }
                return
            }
        }
    }
}
