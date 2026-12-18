package io.github.jiangwz.krossforge.core.preferences

import android.content.Context
import com.russhwolf.settings.SharedPreferencesSettings

public fun createAppPreferences(
    context: Context,
    name: String,
): AppPreferences {
    validatePreferenceNamespace(name)
    val sharedPrefs = context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)
    return SettingsAppPreferences(SharedPreferencesSettings(sharedPrefs))
}
