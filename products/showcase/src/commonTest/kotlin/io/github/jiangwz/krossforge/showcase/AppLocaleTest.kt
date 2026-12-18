package io.github.jiangwz.krossforge.showcase

import io.github.jiangwz.krossforge.showcase.resources.Res
import io.github.jiangwz.krossforge.showcase.resources.allStringResources
import io.github.jiangwz.krossforge.showcase.resources.showcase_title
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AppLocaleTest {
    @Test
    fun systemResolvesCurrentLanguageWithoutKeepingAnInitialSnapshot() {
        listOf("zh", "zh-CN", "zh-Hans-CN", "zh-TW", "ZH_cn").forEach { tag ->
            assertEquals(AppLanguage.Chinese, resolveLanguage(LanguageMode.System, tag))
        }
        listOf("ja", "ja-JP", "ja-Jpan-JP", "JA_jp").forEach { tag ->
            assertEquals(AppLanguage.Japanese, resolveLanguage(LanguageMode.System, tag))
        }
        listOf("en", "en-US", "fr-FR", "", "zho", "jpn").forEach { tag ->
            assertEquals(AppLanguage.English, resolveLanguage(LanguageMode.System, tag))
        }
        assertEquals(AppLanguage.Chinese, resolveLanguage(LanguageMode.System, "zh-CN"))
        assertEquals(AppLanguage.English, resolveLanguage(LanguageMode.System, "en-US"))
    }

    @Test
    fun manualSelectionIsIndependentOfHostLanguage() {
        listOf("en-US", "zh-CN", "ja-JP", "fr-FR").forEach { tag ->
            assertEquals(AppLanguage.English, resolveLanguage(LanguageMode.English, tag))
            assertEquals(AppLanguage.Chinese, resolveLanguage(LanguageMode.Chinese, tag))
            assertEquals(AppLanguage.Japanese, resolveLanguage(LanguageMode.Japanese, tag))
        }
    }

    @Test
    fun allTranslationsMatchTheBaseKeysUsedByWebPreload() {
        val resources = Res.allStringResources
        val english = baseStringResources()
        assertTrue(english.isNotEmpty())
        for ((language, prefix) in listOf(AppLanguage.Chinese to "zh_", AppLanguage.Japanese to "ja_")) {
            val translatedKeys = resources.keys.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }.toSet()
            assertEquals(english.keys, translatedKeys, language.tag)
            english.forEach { (key, resource) ->
                assertEquals(resources.getValue(prefix + key), localizedResource(resource, language), key)
            }
        }
        english.values.forEach { assertEquals(it, localizedResource(it, AppLanguage.English)) }
    }

    @Test
    fun explorerKeysAreIncludedInEveryLanguagePreload() {
        val required = setOf(
            "open", "entry_note", "title", "tab_explore", "tab_bookmarks", "search_label",
            "cache_banner", "detail_overview", "detail_releases", "detail_contributors",
            "token_dialog_title", "token_save", "token_clear", "issue_network", "issue_rate_limited",
        ).map { "explorer_$it" }
        val base = baseStringResources()
        val resources = Res.allStringResources
        for (key in required) {
            assertTrue(key in base, "预读缺少 $key")
            val resource = base.getValue(key)
            for (language in AppLanguage.entries) {
                assertEquals(resources.getValue(language.resourcePrefix + key), localizedResource(resource, language), key)
            }
        }
    }

    @Test
    fun independentLanguageSelectionsDoNotMutateSharedResources() {
        val resource = Res.string.showcase_title
        val chinese = localizedResource(resource, AppLanguage.Chinese)
        val english = localizedResource(resource, AppLanguage.English)
        val japanese = localizedResource(resource, AppLanguage.Japanese)
        assertNotEquals(english, chinese)
        assertNotEquals(english, japanese)
        assertNotEquals(chinese, japanese)
        assertEquals(english, resource)
        assertEquals(chinese, localizedResource(resource, AppLanguage.Chinese))
        assertEquals(japanese, localizedResource(resource, AppLanguage.Japanese))
        assertEquals(english, localizedResource(resource, AppLanguage.English))
    }
}
