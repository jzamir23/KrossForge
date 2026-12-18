package io.github.jiangwz.krossforge.showcase.explorer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import io.github.jiangwz.krossforge.explorer.data.ExplorerDataPlatform
import io.github.jiangwz.krossforge.explorer.data.createExplorerDataPlatform

@Composable
internal actual fun rememberExplorerDataPlatformFactory(): () -> ExplorerDataPlatform {
    val context = LocalContext.current.applicationContext
    return remember(context) { { createExplorerDataPlatform(context) } }
}
