package io.github.jiangwz.krossforge.presentation.appframe

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalWindowInfo
import java.util.Locale

@Composable
public actual fun systemLanguageTag(): String {
    // 窗口重新获得焦点时也重读；JVM 的默认 Locale 不保证随 OS 设置自动变化。
    @Suppress("UNUSED_VARIABLE")
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    return Locale.getDefault().toLanguageTag()
}
