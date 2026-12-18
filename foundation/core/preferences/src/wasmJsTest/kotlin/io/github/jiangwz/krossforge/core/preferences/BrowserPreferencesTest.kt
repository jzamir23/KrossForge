package io.github.jiangwz.krossforge.core.preferences

import com.russhwolf.settings.StorageSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

class BrowserPreferencesTest {
    @Test
    fun clearingParentKeepsNestedProductDataAcrossReopen() {
        val name = "suite.${Uuid.random()}"
        val storage = StorageSettings()
        val parent = createAppPreferences(name, setOf("ui", "cache"))
        val child = createAppPreferences("$name.other", setOf("targets"))
        try {
            storage.putString("$name.ui.theme", "dark")
            storage.putString("$name.other.targets.v1", "history")
            assertEquals("dark", parent.getString("ui.theme"))
            assertNull(parent.getString("other.targets.v1"))
            parent.putString("cache.item", "cached")
            assertEquals("cached", storage.getStringOrNull("$name.cache.item"))
            child.putString("new", "value")
            parent.clear()
            assertNull(storage.getStringOrNull("$name.cache.item"))
            val reopened = createAppPreferences("$name.other", setOf("targets"))
            assertEquals("history", reopened.getString("targets.v1"))
            assertEquals("value", reopened.getString("new"))
        } finally {
            parent.clear()
            child.clear()
        }
    }
}
