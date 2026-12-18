package io.github.jiangwz.krossforge.core.preferences

import com.russhwolf.settings.ExperimentalSettingsImplementation
import com.russhwolf.settings.PreferencesSettings
import java.util.prefs.Preferences

@OptIn(ExperimentalSettingsImplementation::class)
public fun createAppPreferences(name: String): AppPreferences {
    validatePreferenceNodePath(name)
    return SettingsAppPreferences(PreferencesSettings(Preferences.userRoot().node(name)))
}
