package io.github.jiangwz.krossforge.workbench.app

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry

@OptIn(ExperimentalComposeUiApi::class)
internal actual fun summaryClip(text: String): ClipEntry = ClipEntry.withPlainText(text)
