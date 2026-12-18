package io.github.jiangwz.krossforge.web

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import androidx.navigation.ExperimentalBrowserHistoryApi
import androidx.navigation.bindToBrowserNavigation
import io.github.jiangwz.krossforge.core.logging.createPlatformAppLogger
import io.github.jiangwz.krossforge.showcase.ShowcaseApp
import io.github.jiangwz.krossforge.showcase.ShowcaseStartup
import io.github.jiangwz.krossforge.showcase.ShowcaseTextResourceState

@OptIn(ExperimentalComposeUiApi::class, ExperimentalBrowserHistoryApi::class)
fun main() {
    val startup = ShowcaseStartup(createPlatformAppLogger(), ::notifyHostReady)
    ComposeViewport(viewportContainerId = "app") {
        ShowcaseApp(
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

private fun notifyHostTextResources(state: ShowcaseTextResourceState) {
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
