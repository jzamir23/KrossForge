package io.github.jiangwz.krossforge.workbench.app

import android.content.ClipData
import androidx.compose.ui.platform.ClipEntry

internal actual fun summaryClip(text: String): ClipEntry = ClipEntry(ClipData.newPlainText("Workbench", text))
