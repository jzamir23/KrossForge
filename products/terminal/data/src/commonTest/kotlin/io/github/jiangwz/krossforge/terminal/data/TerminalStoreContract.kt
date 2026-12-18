package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import io.github.jiangwz.krossforge.terminal.domain.EndpointProbeStatus
import io.github.jiangwz.krossforge.terminal.domain.ProbeRecord
import io.github.jiangwz.krossforge.terminal.domain.ProbeTransportFailure
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 在 SQLite 文件与浏览器偏好适配器上运行相同的读写和重开验收。 */
internal suspend fun verifyTerminalStore(open: () -> TerminalStore) {
    val first = Endpoint(name = "A", url = "https://a.example", notes = "设备巡检")
    val other = Endpoint(name = "B", url = "https://b.example")
    val record = ProbeRecord(EndpointProbeStatus.Connected, 100, 25, 204)
    val timeout = ProbeRecord(EndpointProbeStatus.Unreachable, 100, 1000, null, ProbeTransportFailure.Timeout)
    val renamed = first.copy(name = "更新后的 A", notes = "编辑后")
    open().use { store ->
        store.save(first)
        store.save(other)
        repeat(55) { index -> store.append(first, record.copy(checkedAtMillis = index.toLong())) }
        store.append(first, record.copy(checkedAtMillis = 0))
        store.append(first, record)
        store.append(first, timeout)
        store.append(other, record)
        store.save(renamed)
    }
    open().use { store ->
        assertEquals(setOf(renamed, other), store.endpoints().toSet())
        val history = store.history(first.id)
        assertEquals(50, history.size)
        assertEquals(listOf(timeout, record), history.take(2))
        assertEquals((54 downTo 7).map(Int::toLong), history.drop(2).map { it.checkedAtMillis })
        store.clearHistory(other.id)
        assertTrue(store.history(other.id).isEmpty())
        assertEquals(history, store.history(first.id))
        val moved = renamed.copy(url = "https://moved.example")
        store.save(moved)
        assertFalse(store.append(first, record))
        assertEquals(history, store.history(first.id))
        assertTrue(store.append(moved, record))
        store.delete(first.id)
        assertFalse(store.append(moved, record))
        assertTrue(store.history(first.id).isEmpty())
        assertEquals(listOf(other), store.endpoints())
        store.save(renamed)
        assertTrue(store.history(first.id).isEmpty())
    }
}
