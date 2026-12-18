package io.github.jiangwz.krossforge.showcase

internal typealias ThemeMode = io.github.jiangwz.krossforge.presentation.appframe.ThemeMode
internal typealias LanguageMode = io.github.jiangwz.krossforge.presentation.appframe.LanguageMode

internal data class ShowcaseState(
    val theme: ThemeMode = ThemeMode.System,
    val language: LanguageMode = LanguageMode.System,
    val interactions: Int = 0,
) {
    init {
        require(interactions >= 0) { "Interaction count must be non-negative" }
    }

    // 饱和递增可避免长时间运行的会话溢出为负数。
    fun increment(): ShowcaseState =
        if (interactions == Int.MAX_VALUE) this else copy(interactions = interactions + 1)

    fun reset(): ShowcaseState = copy(interactions = 0)

    fun selectTheme(theme: ThemeMode): ShowcaseState = copy(theme = theme)

    fun selectLanguage(language: LanguageMode): ShowcaseState = copy(language = language)
}
