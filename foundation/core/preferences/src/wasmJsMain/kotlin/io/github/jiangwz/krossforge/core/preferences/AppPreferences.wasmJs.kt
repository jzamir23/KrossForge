package io.github.jiangwz.krossforge.core.preferences

import com.russhwolf.settings.StorageSettings
import kotlin.js.ExperimentalWasmJsInterop

/** [legacyKeyGroups] 仅用于兼容既有的 namespace.group.key，须由产品声明独占的历史分组。 */
public fun createAppPreferences(namespace: String, legacyKeyGroups: Set<String> = emptySet()): AppPreferences {
    validatePreferenceNamespace(namespace)
    if (!isLocalStorageWritable()) return InMemoryAppPreferences()
    return SettingsAppPreferences(StorageSettings(), namespace, legacyKeyGroups)
}

@OptIn(ExperimentalWasmJsInterop::class)
private fun isLocalStorageWritable(): Boolean = js(
    """(() => {
        try {
            const key = '__krossforge_probe__';
            globalThis.localStorage.setItem(key, '1');
            globalThis.localStorage.removeItem(key);
            return true;
        } catch (_e) {
            return false;
        }
    })()""",
)
