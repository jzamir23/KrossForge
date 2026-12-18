package io.github.jiangwz.krossforge.showcase

import androidx.compose.ui.window.ComposeUIViewController
import io.github.jiangwz.krossforge.core.logging.createPlatformAppLogger
import platform.UIKit.UIDevice
import platform.UIKit.UIViewController

// SwiftUI 重建控制器时仍属于同一进程启动会话。
private val startup = ShowcaseStartup(createPlatformAppLogger())

// Swift 宿主按此名称调用，保持 PascalCase 以对齐 UIKit 控制器工厂的惯例。
@Suppress("FunctionNaming")
fun MainViewController(): UIViewController = ComposeUIViewController {
    ShowcaseApp(
        platformName = "iOS",
        platformDetails = UIDevice.currentDevice.systemName + " " + UIDevice.currentDevice.systemVersion,
        startup = startup,
    )
}
