package io.github.jiangwz.krossforge.presentation.appframe

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import platform.Foundation.NSCurrentLocaleDidChangeNotification
import platform.Foundation.NSLocale
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.preferredLanguages
import platform.UIKit.UIApplicationDidBecomeActiveNotification

@Composable
public actual fun systemLanguageTag(): String {
    var languageTag by remember { mutableStateOf(readSystemLanguageTag()) }
    DisposableEffect(Unit) {
        val center = NSNotificationCenter.defaultCenter
        val observers = listOf(
            NSCurrentLocaleDidChangeNotification,
            UIApplicationDidBecomeActiveNotification,
        ).map { name ->
            center.addObserverForName(name, `object` = null, queue = NSOperationQueue.mainQueue) {
                languageTag = readSystemLanguageTag()
            }
        }
        onDispose { observers.forEach(center::removeObserver) }
    }
    return languageTag
}

private fun readSystemLanguageTag(): String = NSLocale.preferredLanguages.firstOrNull() as? String ?: "en"
