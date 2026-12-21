package io.github.jiangwz.krossforge.workbench.app

import androidx.compose.ui.window.ComposeUIViewController
import io.github.jiangwz.krossforge.core.logging.createPlatformAppLogger
import io.github.jiangwz.krossforge.presentation.appframe.AppStartupSession
import platform.UIKit.UIViewController

// SwiftUI 重建控制器时复用同一进程的启动会话。
private val startup = AppStartupSession(createPlatformAppLogger(), "KrossForge Workbench", "Workbench")

@Suppress("FunctionNaming")
public fun MainViewController(): UIViewController = ComposeUIViewController {
    WorkbenchApp(
        platformName = "iOS",
        stopOnBackground = { true },
        startup = startup,
    )
}
