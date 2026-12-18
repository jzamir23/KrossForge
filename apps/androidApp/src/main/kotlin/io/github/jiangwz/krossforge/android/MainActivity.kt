package io.github.jiangwz.krossforge.android

import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.jiangwz.krossforge.core.logging.createPlatformAppLogger
import io.github.jiangwz.krossforge.showcase.ShowcaseApp
import io.github.jiangwz.krossforge.showcase.ShowcaseStartup

// 冷启动按进程计数，Activity 重建不重记；不从 savedInstanceState 恢复标记。
private val startup = ShowcaseStartup(createPlatformAppLogger())

class MainActivity : ComponentActivity() {
    private var resolvedDarkTheme = false

    // Activity 1.13.0 的配置监听保留首次 setup 闭包；样式必须读取最新主题，不能捕获初始值。
    private val statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) {
        resolvedDarkTheme
    }
    private val navigationBarStyle = SystemBarStyle.auto(
        lightScrim = Color.argb(0xe6, 0xff, 0xff, 0xff),
        darkScrim = Color.argb(0x80, 0x1b, 0x1b, 0x1b),
    ) { resolvedDarkTheme }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        resolvedDarkTheme =
            resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        updateSystemBars()
        setContent {
            ShowcaseApp(
                platformName = "Android",
                platformDetails = "Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}",
                startup = startup,
                onDarkThemeChanged = { darkTheme ->
                    if (resolvedDarkTheme != darkTheme) {
                        resolvedDarkTheme = darkTheme
                        updateSystemBars()
                    }
                },
            )
        }
    }

    private fun updateSystemBars() {
        // auto 保留 API 24/25 的深色导航栏 fallback，以及 API 29+ 的系统对比度保护。
        enableEdgeToEdge(statusBarStyle, navigationBarStyle)
    }
}
