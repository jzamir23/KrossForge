package io.github.jiangwz.krossforge.presentation.appframe

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** 应用作用域内支持的共享显示语言。 */
public enum class AppLanguage(
    public val tag: String,
    public val resourcePrefix: String,
) {
    English("en", ""),
    Chinese("zh-Hans", "zh_"),
    Japanese("ja", "ja_"),
}

private val translatedPrefixes = AppLanguage.entries.map { it.resourcePrefix }.filter { it.isNotEmpty() }

/** 仅在组件树根作用域内传播的显式语言选择。 */
public val LocalAppLanguage: ProvidableCompositionLocal<AppLanguage> = staticCompositionLocalOf {
    AppLanguage.English
}

/** 只读取宿主系统语言标签；手动切换不修改进程 Locale、浏览器属性或系统偏好。 */
@Composable
public expect fun systemLanguageTag(): String

/** 结合用户的 [LanguageMode] 选择与宿主 [systemLanguageTag] 解析实际展示的 [AppLanguage]。 */
public fun resolveAppLanguage(mode: LanguageMode, systemLanguageTag: String): AppLanguage = when (mode) {
    LanguageMode.English -> AppLanguage.English
    LanguageMode.Chinese -> AppLanguage.Chinese
    LanguageMode.Japanese -> AppLanguage.Japanese
    LanguageMode.System -> when (systemLanguageTag.substringBefore('-').substringBefore('_').lowercase()) {
        "zh" -> AppLanguage.Chinese
        "ja" -> AppLanguage.Japanese
        else -> AppLanguage.English
    }
}

/** 提取去除翻译前缀后的英文基准字符串资源映射，供 Web 预读与多语种键对齐校验复用。 */
public fun baseStringResources(allResources: Map<String, StringResource>): Map<String, StringResource> =
    allResources.filterKeys { key -> translatedPrefixes.none { key.startsWith(it) } }

// 当前 CMP 没有公开的局部语言环境 provider，显式映射资源键以避免全局语言副作用和内部 API。
public fun localizedResource(
    allResources: Map<String, StringResource>,
    resource: StringResource,
    language: AppLanguage,
): StringResource =
    if (language.resourcePrefix.isEmpty()) resource
    else allResources.getValue(language.resourcePrefix + resource.key)

/** 按 [LocalAppLanguage] 在当前组件树作用域内解析并读取对应语言文案。 */
@Composable
public fun scopedStringResource(
    allResources: Map<String, StringResource>,
    resource: StringResource,
    vararg formatArgs: Any,
): String {
    val language = LocalAppLanguage.current
    val localized = remember(allResources, resource, language) {
        localizedResource(allResources, resource, language)
    }
    return stringResource(localized, *formatArgs)
}
