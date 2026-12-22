package io.github.jiangwz.krossforge.workbench.web

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import androidx.navigation.ExperimentalBrowserHistoryApi
import androidx.navigation.bindToBrowserNavigation
import io.github.jiangwz.krossforge.core.logging.createPlatformAppLogger
import io.github.jiangwz.krossforge.presentation.appframe.AppStartupSession
import io.github.jiangwz.krossforge.presentation.appframe.AppTextResourceState
import io.github.jiangwz.krossforge.workbench.app.WorkbenchApp

@OptIn(ExperimentalComposeUiApi::class, ExperimentalBrowserHistoryApi::class)
fun main() {
    val startup = AppStartupSession(createPlatformAppLogger(), "KrossForge Workbench", "Workbench", ::notifyHostReady)
    ComposeViewport(viewportContainerId = "app") {
        if (!rememberWorkbenchFontReady()) return@ComposeViewport
        WorkbenchApp(
            platformName = "Web",
            bindExit = ::onPageExit,
            onTextResourceStateChanged = ::notifyHostTextResources,
            onNavHostReady = { it.bindToBrowserNavigation() },
            startup = startup,
        )
    }
}

@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
private fun notifyHostReady(): Boolean = js("globalThis.krossforgeAppReady()")

private fun notifyHostTextResources(state: AppTextResourceState) {
    updateHostTextResources(
        state.requestedLanguageTag,
        state.displayedLanguageTag,
        state.phase.name.lowercase(),
        state.retry,
    )
}

@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
private fun updateHostTextResources(
    requested: String,
    displayed: String?,
    phase: String,
    retry: () -> Unit,
): Unit = js("globalThis.krossforgeTextResources(requested, displayed, phase, retry)")

// 切换标签仅隐藏页面。离开页面或进入浏览器的前进后退缓存时才停止。
@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
private fun onPageExit(stop: () -> Unit): () -> Unit =
    js("(() => { window.addEventListener('pagehide', stop); return () => window.removeEventListener('pagehide', stop); })()")
