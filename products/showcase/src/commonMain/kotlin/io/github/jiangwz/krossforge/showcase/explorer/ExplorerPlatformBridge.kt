package io.github.jiangwz.krossforge.showcase.explorer

import androidx.compose.runtime.Composable
import io.github.jiangwz.krossforge.explorer.data.ExplorerDataPlatform

@Composable
internal expect fun rememberExplorerDataPlatformFactory(): () -> ExplorerDataPlatform
