package io.github.jiangwz.krossforge.core.preferences

import com.russhwolf.settings.Settings

private val preferenceNamespacePattern = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")

internal fun validatePreferenceNamespace(value: String) {
    require(
        value.isNotEmpty() &&
            value.length <= 128 &&
            ".." !in value &&
            preferenceNamespacePattern.matches(value),
    ) {
        "偏好存储命名空间只允许字母、数字及 . _ - 字符，且不得包含连续点号"
    }
}

internal fun validatePreferenceNodePath(path: String) {
    require(
        path.isNotEmpty() &&
            path.length <= 128 &&
            !path.startsWith('/') &&
            !path.endsWith('/'),
    ) {
        "JVM 偏好节点路径须为非空相对段路径"
    }
    val segments = path.split('/')
    // java.util.prefs.Preferences.MAX_NAME_LENGTH 限制的是单个节点。
    require(segments.all { it.length in 1..80 && ".." !in it && preferenceNamespacePattern.matches(it) }) {
        "JVM 偏好节点每段最长 80 个字符，只允许字母、数字及 . _ - 字符"
    }
}

/** 应用轻量偏好键值存储端口，仅用于非敏感设置与缓存，不得保存凭据或密钥。 */
public interface AppPreferences {
    public fun getString(key: String): String?
    public fun putString(key: String, value: String)
    public fun remove(key: String)
    public fun clear()
}

/** 内存实现的轻量偏好存储，用于单元测试及浏览器受限环境回退。 */
public class InMemoryAppPreferences : AppPreferences {
    private val entries: MutableMap<String, String> = linkedMapOf()

    override fun getString(key: String): String? = entries[key]

    override fun putString(key: String, value: String) {
        entries[key] = value
    }

    override fun remove(key: String) {
        entries.remove(key)
    }

    override fun clear() {
        entries.clear()
    }
}

internal class SettingsAppPreferences(
    private val settings: Settings,
    private val prefix: String = "",
    legacyKeyGroups: Set<String> = emptySet(),
) : AppPreferences {
    // 冒号不能出现在命名空间中。旧版点分键仅保留产品明确声明的分组。
    private val namespace = if (prefix.isEmpty()) "" else ":$prefix:"
    private val legacyPrefixes = legacyKeyGroups.map { group ->
        require(prefix.isNotEmpty() && '.' !in group && preferenceNamespacePattern.matches(group))
        "$prefix.$group."
    }

    private fun scopedKey(key: String): String {
        if (legacyPrefixes.isEmpty()) return namespace + key
        val legacyKey = "$prefix.$key"
        return if (legacyPrefixes.any { legacyKey.startsWith(it) }) legacyKey else namespace + key
    }

    override fun getString(key: String): String? = settings.getStringOrNull(scopedKey(key))

    override fun putString(key: String, value: String) {
        settings.putString(scopedKey(key), value)
    }

    override fun remove(key: String) {
        settings.remove(scopedKey(key))
    }

    override fun clear() {
        if (namespace.isEmpty()) {
            settings.clear()
            return
        }
        val keys = settings.keys.filter { key ->
            key.startsWith(namespace) || legacyPrefixes.any { key.startsWith(it) }
        }
        for (key in keys) {
            settings.remove(key)
        }
    }
}
