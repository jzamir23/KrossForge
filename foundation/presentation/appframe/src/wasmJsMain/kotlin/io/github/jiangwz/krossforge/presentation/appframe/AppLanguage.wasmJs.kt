@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.jiangwz.krossforge.presentation.appframe

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

@Composable
public actual fun systemLanguageTag(): String {
    var languageTag by remember { mutableStateOf(readSystemLanguageTag()) }
    DisposableEffect(Unit) {
        val stopListening = observeLanguageChanges { languageTag = readSystemLanguageTag() }
        onDispose { stopListening() }
    }
    return languageTag
}

private fun readSystemLanguageTag(): String =
    js("window.navigator.languages[0] || window.navigator.language || 'en'")

private fun observeLanguageChanges(onChange: () -> Unit): () -> Unit = js(
    """
    {
        const listener = () => onChange();
        window.addEventListener('languagechange', listener);
        return () => window.removeEventListener('languagechange', listener);
    }
    """
)
