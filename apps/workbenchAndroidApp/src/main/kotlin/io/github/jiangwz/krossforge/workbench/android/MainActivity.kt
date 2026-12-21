package io.github.jiangwz.krossforge.workbench.android

import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.jiangwz.krossforge.core.logging.createPlatformAppLogger
import io.github.jiangwz.krossforge.presentation.appframe.AppStartupSession
import io.github.jiangwz.krossforge.workbench.app.WorkbenchApp

// 进程内共用启动会话，Activity 重建时不重复记录首帧。
private val startup = AppStartupSession(createPlatformAppLogger(), "KrossForge Workbench", "Workbench")

class MainActivity : ComponentActivity() {
    private var resolvedDarkTheme = false

    // Activity 的配置监听会保留首次设置的闭包，每次都要读取最新主题。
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
        enableEdgeToEdge(statusBarStyle, navigationBarStyle)
        setContent {
            WorkbenchApp(
                platformName = "Android",
                stopOnBackground = { !isChangingConfigurations },
                startup = startup,
                onDarkThemeChanged = { darkTheme ->
                    if (resolvedDarkTheme != darkTheme) {
                        resolvedDarkTheme = darkTheme
                        enableEdgeToEdge(statusBarStyle, navigationBarStyle)
                    }
                },
            )
        }
    }
}
