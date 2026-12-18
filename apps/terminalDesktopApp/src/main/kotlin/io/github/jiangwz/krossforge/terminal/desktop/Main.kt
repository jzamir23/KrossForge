package io.github.jiangwz.krossforge.terminal.desktop

import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.jiangwz.krossforge.core.logging.AppLogger
import io.github.jiangwz.krossforge.core.logging.createPlatformAppLogger
import io.github.jiangwz.krossforge.core.logging.warn
import io.github.jiangwz.krossforge.presentation.appframe.AppStartupSession
import io.github.jiangwz.krossforge.terminal.app.TerminalApp
import java.io.IOException
import javax.imageio.ImageIO

private const val DesktopIconTag = "DesktopWindow"
private const val WindowIconResourcePath = "icons/krossforge.png"

fun main() {
    // 桌面端优先开启系统代理探测，便于 JVM HTTP 客户端兼容本机代理设置
    if (System.getProperty("java.net.useSystemProxies") == null) {
        System.setProperty("java.net.useSystemProxies", "true")
    }
    val logger = createPlatformAppLogger()
    val startup = AppStartupSession(logger, "KrossForge Terminal", "Terminal")
    val windowIcon = loadWindowIcon(logger)
    val osName = System.getProperty("os.name")
    val platform = when {
        osName.startsWith("Mac", ignoreCase = true) -> "macOS"
        osName.startsWith("Windows", ignoreCase = true) -> "Windows"
        osName.startsWith("Linux", ignoreCase = true) -> "Linux"
        else -> osName
    }
    val platformDetails = "$osName ${System.getProperty("os.version")} · " +
        "${System.getProperty("os.arch")} · JVM ${System.getProperty("java.version")}"
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "KrossForge Terminal",
            icon = windowIcon,
            state = rememberWindowState(width = 1100.dp, height = 800.dp),
        ) {
            TerminalApp(platformName = platform, platformDetails = platformDetails, startup = startup)
        }
    }
}

private fun loadWindowIcon(logger: AppLogger): Painter? = try {
    val stream = Thread.currentThread().contextClassLoader?.getResourceAsStream(WindowIconResourcePath)
    if (stream == null) {
        logger.warn(DesktopIconTag) { "Window icon resource missing: $WindowIconResourcePath" }
        null
    } else {
        stream.use { input ->
            ImageIO.read(input)?.toComposeImageBitmap()?.let(::BitmapPainter)
        }
    }
} catch (error: IOException) {
    logger.warn(DesktopIconTag) { "Failed to load window icon: ${error::class.simpleName}" }
    null
}
