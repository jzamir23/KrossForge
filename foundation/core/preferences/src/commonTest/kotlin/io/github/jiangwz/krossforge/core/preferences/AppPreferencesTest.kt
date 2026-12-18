package io.github.jiangwz.krossforge.core.preferences

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class AppPreferencesTest {
    @Test
    fun inMemoryPreferencesSupportsReadWriteRemoveAndClear() {
        val prefs = InMemoryAppPreferences()
        assertNull(prefs.getString("theme"))
        prefs.putString("theme", "Dark")
        prefs.putString("language", "Chinese")
        assertEquals("Dark", prefs.getString("theme"))
        assertEquals("Chinese", prefs.getString("language"))

        prefs.remove("theme")
        assertNull(prefs.getString("theme"))
        assertEquals("Chinese", prefs.getString("language"))

        prefs.clear()
        assertNull(prefs.getString("language"))
    }

    @Test
    fun prefixedSettingsScopesReadsAndClearsOnlyOwnNamespace() {
        val backing = MapSettings()
        val first = SettingsAppPreferences(backing, prefix = "first")
        val second = SettingsAppPreferences(backing, prefix = "second")

        first.putString("key", "value-1")
        second.putString("key", "value-2")
        assertEquals("value-1", first.getString("key"))
        assertEquals("value-2", second.getString("key"))

        first.clear()
        assertNull(first.getString("key"))
        assertEquals("value-2", second.getString("key"))
    }

    @Test
    fun nestedNamespacesKeepExistingGroupsAndNewKeysIsolated() {
        val backing = MapSettings()
        backing.putString("suite.ui.theme", "dark")
        backing.putString("suite.other.targets.v1", "history")
        val parent = SettingsAppPreferences(backing, "suite", setOf("ui"))
        val child = SettingsAppPreferences(backing, "suite.other", setOf("targets"))
        assertEquals("dark", parent.getString("ui.theme"))
        assertEquals("history", child.getString("targets.v1"))
        assertNull(parent.getString("other.targets.v1"))
        parent.putString("other.targets.v1", "different")
        parent.remove("other.targets.v1")
        child.putString("new", "value")
        parent.putString("other.new", "parent")
        assertEquals("value", child.getString("new"))
        parent.clear()
        assertNull(backing.getStringOrNull("suite.ui.theme"))
        assertNull(parent.getString("other.new"))
        assertEquals("history", child.getString("targets.v1"))
        assertEquals("value", child.getString("new"))
        child.clear()
        assertNull(backing.getStringOrNull("suite.other.targets.v1"))
        assertNull(child.getString("new"))
    }

    @Test
    fun jvmNodeLengthIsBoundedPerSegmentAndPerPath() {
        validatePreferenceNodePath("a".repeat(80) + "/" + "b".repeat(47))
        assertFailsWith<IllegalArgumentException> { validatePreferenceNodePath("root/" + "a".repeat(81)) }
        assertFailsWith<IllegalArgumentException> { validatePreferenceNodePath("a".repeat(80) + "/" + "b".repeat(48)) }
    }

    @Test
    fun preferenceNamespaceAndNodePathValidationAcceptsExpectedFormatsAndRejectsUnsafeInputs() {
        for (valid in listOf("krossforge_prefs", "io.github.jiangwz.krossforge.prefs", "krossforge", "terminal")) {
            validatePreferenceNamespace(valid)
        }
        val invalidNamespaces = listOf("", "../evil", "/abs/path", "trailing/", "a/b", "bad..dot", "bad space", "a".repeat(129))
        for (invalid in invalidNamespaces) {
            assertFailsWith<IllegalArgumentException>(invalid) { validatePreferenceNamespace(invalid) }
        }

        for (validPath in listOf("io/github/jiangwz/krossforge/prefs", "io/github/jiangwz/krossforge/terminal/prefs", "single")) {
            validatePreferenceNodePath(validPath)
        }
        val invalidPaths = listOf("", "../evil", "/abs/path", "trailing/", "a//b", "a/../b", "bad space", "a".repeat(129))
        for (invalidPath in invalidPaths) {
            assertFailsWith<IllegalArgumentException>(invalidPath) { validatePreferenceNodePath(invalidPath) }
        }
    }
}
