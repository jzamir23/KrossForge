package io.github.jiangwz.krossforge.terminal.android

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import io.github.jiangwz.krossforge.core.logging.createPlatformAppLogger
import io.github.jiangwz.krossforge.presentation.appframe.AppStartupSession
import io.github.jiangwz.krossforge.terminal.app.TerminalApp
import kotlinx.coroutines.CompletableDeferred

// 冷启动按进程计数，Activity 重建不重记；不从 savedInstanceState 恢复标记。
private val startup = AppStartupSession(createPlatformAppLogger(), "KrossForge Terminal", "Terminal")

class MainActivity : ComponentActivity() {
    private var pendingAccess: CompletableDeferred<Boolean>? = null
    private val requestAccess = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pendingAccess?.complete(granted)
        pendingAccess = null
    }

    private suspend fun localNetworkAccess(): Boolean {
        if (Build.VERSION.SDK_INT < 37) return true
        val permission = Manifest.permission.ACCESS_LOCAL_NETWORK
        if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) return true
        val existing = pendingAccess
        val result = existing ?: CompletableDeferred<Boolean>().also { created ->
            pendingAccess = created
            runCatching { requestAccess.launch(permission) }.onFailure {
                if (pendingAccess === created) pendingAccess = null
                created.complete(false)
            }
        }
        return result.await()
    }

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
            TerminalApp(
                platformName = "Android",
                platformDetails = "Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}",
                startup = startup,
                localNetworkAccess = ::localNetworkAccess,
                onDarkThemeChanged = { darkTheme ->
                    if (resolvedDarkTheme != darkTheme) {
                        resolvedDarkTheme = darkTheme
                        updateSystemBars()
                    }
                },
            )
        }
    }

    override fun onDestroy() {
        pendingAccess?.cancel()
        pendingAccess = null
        super.onDestroy()
    }

    private fun updateSystemBars() {
        // auto 保留 API 24/25 的深色导航栏 fallback，以及 API 29+ 的系统对比度保护。
        enableEdgeToEdge(statusBarStyle, navigationBarStyle)
    }
}
