package io.github.jiangwz.krossforge.presentation.appframe

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration

@Composable
public actual fun systemLanguageTag(): String {
    val locales = LocalConfiguration.current.locales
    return if (locales.isEmpty) "en" else locales[0].toLanguageTag()
}
