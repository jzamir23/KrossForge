package io.github.jiangwz.krossforge.showcase.explorer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.jiangwz.krossforge.explorer.data.ExplorerDataPlatform
import io.github.jiangwz.krossforge.explorer.data.createExplorerDataPlatform

@Composable
internal actual fun rememberExplorerDataPlatformFactory(): () -> ExplorerDataPlatform =
    remember { { createExplorerDataPlatform() } }
