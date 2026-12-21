package io.github.jiangwz.krossforge.workbench.app

import androidx.compose.ui.platform.ClipEntry

internal actual fun summaryClip(text: String): ClipEntry {
    check(canCopyText())
    return ClipEntry.withPlainText(text)
}

@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
private fun canCopyText(): Boolean = js("!!globalThis.navigator.clipboard?.writeText")
