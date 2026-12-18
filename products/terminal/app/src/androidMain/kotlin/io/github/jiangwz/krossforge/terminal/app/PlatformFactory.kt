package io.github.jiangwz.krossforge.terminal.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import io.github.jiangwz.krossforge.terminal.data.TerminalDataPlatform
import io.github.jiangwz.krossforge.terminal.data.createTerminalDataPlatform

@Composable
internal actual fun terminalPlatformFactory(): () -> TerminalDataPlatform {
    val context = LocalContext.current.applicationContext
    return { createTerminalDataPlatform(context) }
}
