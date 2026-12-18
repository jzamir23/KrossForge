package io.github.jiangwz.krossforge.showcase

import androidx.compose.runtime.Composable
import io.github.jiangwz.krossforge.presentation.appframe.resolveAppLanguage
import io.github.jiangwz.krossforge.presentation.appframe.scopedStringResource
import io.github.jiangwz.krossforge.showcase.resources.Res
import io.github.jiangwz.krossforge.showcase.resources.allStringResources
import org.jetbrains.compose.resources.StringResource
import io.github.jiangwz.krossforge.presentation.appframe.baseStringResources as frameBaseStringResources
import io.github.jiangwz.krossforge.presentation.appframe.localizedResource as frameLocalizedResource

internal typealias AppLanguage = io.github.jiangwz.krossforge.presentation.appframe.AppLanguage

internal fun baseStringResources(): Map<String, StringResource> =
    frameBaseStringResources(Res.allStringResources)

internal fun resolveLanguage(mode: LanguageMode, systemLanguageTag: String): AppLanguage =
    resolveAppLanguage(mode, systemLanguageTag)

internal fun localizedResource(resource: StringResource, language: AppLanguage): StringResource =
    frameLocalizedResource(Res.allStringResources, resource, language)

@Composable
internal fun appStringResource(resource: StringResource, vararg formatArgs: Any): String =
    scopedStringResource(Res.allStringResources, resource, *formatArgs)
