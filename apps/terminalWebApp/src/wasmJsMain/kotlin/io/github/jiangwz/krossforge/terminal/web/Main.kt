package io.github.jiangwz.krossforge.terminal.web

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import androidx.navigation.ExperimentalBrowserHistoryApi
import androidx.navigation.bindToBrowserNavigation
import io.github.jiangwz.krossforge.core.logging.createPlatformAppLogger
import io.github.jiangwz.krossforge.presentation.appframe.AppStartupSession
import io.github.jiangwz.krossforge.presentation.appframe.AppTextResourceState
import io.github.jiangwz.krossforge.terminal.app.TerminalApp

@OptIn(ExperimentalComposeUiApi::class, ExperimentalBrowserHistoryApi::class)
fun main() {
    val startup = AppStartupSession(createPlatformAppLogger(), "KrossForge Terminal", "Terminal", ::notifyHostReady)
    ComposeViewport(viewportContainerId = "app") {
        TerminalApp(
            platformName = "Web",
            platformDetails = "Kotlin/Wasm · Compose Multiplatform · WasmGC browser",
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
