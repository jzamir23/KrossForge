package io.github.jiangwz.krossforge.explorer.data

import io.github.jiangwz.krossforge.core.preferences.AppPreferences
import io.github.jiangwz.krossforge.explorer.domain.ExplorerSearchHistoryLimit
import io.github.jiangwz.krossforge.explorer.domain.ExplorerSearchHistoryStore
import io.github.jiangwz.krossforge.explorer.domain.recordSearchHistory
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException

/** 基于轻量偏好的搜索历史适配器，限制最大条目并隔离存储键与 JSON 格式。 */
internal class PreferencesSearchHistoryStore(
    private val preferences: AppPreferences,
    private val limit: Int = ExplorerSearchHistoryLimit,
) : ExplorerSearchHistoryStore {
    private val mutex = Mutex()

    override suspend fun load(): List<String> = mutex.withLock { readEntriesLocked() }

    override suspend fun record(rawQuery: String): List<String> = mutex.withLock {
        val current = readEntriesLocked()
        val updated = recordSearchHistory(current, rawQuery, limit)
        if (updated != current) {
            preferences.putString(KeySearchHistory, ExplorerJson.encodeToString(updated))
        }
        updated
    }

    private fun readEntriesLocked(): List<String> {
        val raw = preferences.getString(KeySearchHistory) ?: return emptyList()
        return try {
            ExplorerJson.decodeFromString<List<String>>(raw)
                .map(String::trim)
                .filter(String::isNotEmpty)
                .take(limit.coerceAtLeast(0))
        } catch (_: SerializationException) {
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList()
        }
    }

    private companion object {
        const val KeySearchHistory = "explorer.search.history"
    }
}
