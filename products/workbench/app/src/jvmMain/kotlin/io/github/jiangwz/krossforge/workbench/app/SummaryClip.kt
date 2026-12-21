package io.github.jiangwz.krossforge.workbench.app

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import java.awt.datatransfer.StringSelection

@OptIn(ExperimentalComposeUiApi::class)
internal actual fun summaryClip(text: String): ClipEntry = ClipEntry(StringSelection(text))
