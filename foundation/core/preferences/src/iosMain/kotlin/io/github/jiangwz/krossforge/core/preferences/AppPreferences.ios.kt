package io.github.jiangwz.krossforge.core.preferences

import com.russhwolf.settings.NSUserDefaultsSettings
import platform.Foundation.NSUserDefaults

public fun createAppPreferences(name: String): AppPreferences {
    validatePreferenceNamespace(name)
    val defaults = NSUserDefaults(suiteName = name)
    return SettingsAppPreferences(NSUserDefaultsSettings(defaults))
}
