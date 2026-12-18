package io.github.jiangwz.krossforge.explorer.data

import io.github.jiangwz.krossforge.core.preferences.InMemoryAppPreferences
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** 验证基于偏好的搜索历史存储去重、上限裁剪及损坏数据恢复。 */
class PreferencesSearchHistoryStoreTest {
    @Test
    fun persistsDeduplicatesCapsAndRecoversFromCorruptedJson() = runTest {
        val prefs = InMemoryAppPreferences()
        val store = PreferencesSearchHistoryStore(prefs)
        assertEquals(emptyList(), store.load())

        (1..6).forEach { store.record("repo-$it") }
        store.record("   ")
        val updated = store.record(" Repo-4 ")
        val expected = listOf("Repo-4", "repo-6", "repo-5", "repo-3", "repo-2")
        assertEquals(expected, updated)
        assertEquals(expected, PreferencesSearchHistoryStore(prefs).load())

        prefs.putString("explorer.search.history", "{not-json")
        assertEquals(emptyList(), PreferencesSearchHistoryStore(prefs).load())
    }
}
