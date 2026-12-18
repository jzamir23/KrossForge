package io.github.jiangwz.krossforge.presentation.appframe

import androidx.compose.runtime.Composable
import io.github.jiangwz.krossforge.core.logging.AppLogger
import org.jetbrains.compose.resources.StringResource

@Composable
public actual fun rememberPreparedTextResources(
    allResources: Map<String, StringResource>,
    language: AppLanguage,
    logger: AppLogger?,
    logTag: String,
): PreparedTextResources = immediateTextResources(language)
