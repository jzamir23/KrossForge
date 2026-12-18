package io.github.jiangwz.krossforge.showcase

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeLayout
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeSpacing
import io.github.jiangwz.krossforge.presentation.designsystem.WindowWidthClass
import io.github.jiangwz.krossforge.showcase.resources.Res
import io.github.jiangwz.krossforge.showcase.resources.action_increment
import io.github.jiangwz.krossforge.showcase.resources.action_reset
import io.github.jiangwz.krossforge.showcase.resources.appearance_note
import io.github.jiangwz.krossforge.showcase.resources.badge_version
import io.github.jiangwz.krossforge.showcase.resources.explorer_entry_note
import io.github.jiangwz.krossforge.showcase.resources.explorer_open
import io.github.jiangwz.krossforge.showcase.resources.footer_tagline
import io.github.jiangwz.krossforge.showcase.resources.foundation_adaptive_breakpoints
import io.github.jiangwz.krossforge.showcase.resources.foundation_adaptive_desc
import io.github.jiangwz.krossforge.showcase.resources.foundation_adaptive_title
import io.github.jiangwz.krossforge.showcase.resources.foundation_design_system_desc
import io.github.jiangwz.krossforge.showcase.resources.foundation_design_system_title
import io.github.jiangwz.krossforge.showcase.resources.foundation_presentation_desc
import io.github.jiangwz.krossforge.showcase.resources.foundation_presentation_title
import io.github.jiangwz.krossforge.showcase.resources.interactions_count
import io.github.jiangwz.krossforge.showcase.resources.label_appearance
import io.github.jiangwz.krossforge.showcase.resources.label_language
import io.github.jiangwz.krossforge.showcase.resources.language_en
import io.github.jiangwz.krossforge.showcase.resources.language_ja
import io.github.jiangwz.krossforge.showcase.resources.language_note
import io.github.jiangwz.krossforge.showcase.resources.language_system
import io.github.jiangwz.krossforge.showcase.resources.language_zh
import io.github.jiangwz.krossforge.showcase.resources.layout_single_column
import io.github.jiangwz.krossforge.showcase.resources.layout_two_columns
import io.github.jiangwz.krossforge.showcase.resources.platform_info_note
import io.github.jiangwz.krossforge.showcase.resources.reset_note
import io.github.jiangwz.krossforge.showcase.resources.section_foundation
import io.github.jiangwz.krossforge.showcase.resources.section_make_it_yours
import io.github.jiangwz.krossforge.showcase.resources.section_running_here
import io.github.jiangwz.krossforge.showcase.resources.section_targets
import io.github.jiangwz.krossforge.showcase.resources.showcase_subtitle
import io.github.jiangwz.krossforge.showcase.resources.showcase_title
import io.github.jiangwz.krossforge.showcase.resources.target_android
import io.github.jiangwz.krossforge.showcase.resources.target_ios
import io.github.jiangwz.krossforge.showcase.resources.target_linux
import io.github.jiangwz.krossforge.showcase.resources.target_macos
import io.github.jiangwz.krossforge.showcase.resources.target_web
import io.github.jiangwz.krossforge.showcase.resources.target_windows
import io.github.jiangwz.krossforge.showcase.resources.targets_note
import io.github.jiangwz.krossforge.showcase.resources.theme_dark
import io.github.jiangwz.krossforge.showcase.resources.theme_light
import io.github.jiangwz.krossforge.showcase.resources.theme_system
import io.github.jiangwz.krossforge.showcase.resources.width_class_compact
import io.github.jiangwz.krossforge.showcase.resources.width_class_expanded
import io.github.jiangwz.krossforge.showcase.resources.width_class_medium
import io.github.jiangwz.krossforge.showcase.resources.window_width_class_format

@Composable
internal fun ShowcaseScreen(
    platformName: String,
    platformDetails: String,
    state: ShowcaseState,
    onThemeSelected: (ThemeMode) -> Unit,
    onLanguageSelected: (LanguageMode) -> Unit,
    onIncrement: () -> Unit,
    onReset: () -> Unit,
    onOpenExplorer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            val layout = showcaseLayout(maxWidth, LocalDensity.current.fontScale)
            val scrollState = rememberScrollState()
            Box(
                modifier = Modifier.fillMaxSize().testTag("page-scroll").verticalScroll(scrollState),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = layout.contentWidth)
                        .fillMaxWidth()
                        .testTag("page-content")
                        .padding(
                            horizontal = layout.horizontalPadding,
                            vertical = KrossForgeSpacing.large,
                        ),
                    verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.large),
                ) {
                    Header(layout)
                    ExplorerEntry(onOpenExplorer)
                    if (!layout.useTwoColumns) {
                        PlatformCard(platformName, platformDetails)
                        InteractionCard(
                            state = state,
                            onThemeSelected = onThemeSelected,
                            onLanguageSelected = onLanguageSelected,
                            onIncrement = onIncrement,
                            onReset = onReset,
                        )
                        FoundationCard()
                        TargetsCard()
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.large),
                        ) {
                            Column(
                                Modifier.weight(1f).testTag("pane-primary"),
                                verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.large),
                            ) {
                                PlatformCard(platformName, platformDetails)
                                FoundationCard()
                            }
                            Column(
                                Modifier.weight(1f).testTag("pane-secondary"),
                                verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.large),
                            ) {
                                InteractionCard(
                                    state = state,
                                    onThemeSelected = onThemeSelected,
                                    onLanguageSelected = onLanguageSelected,
                                    onIncrement = onIncrement,
                                    onReset = onReset,
                                )
                                TargetsCard()
                            }
                        }
                    }
                    Text(
                        appStringResource(Res.string.footer_tagline),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            ShowcaseColumnScrollbar(
                scrollState = scrollState,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@Composable
private fun ExplorerEntry(onOpenExplorer: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small)) {
        Button(onClick = onOpenExplorer, modifier = Modifier.testTag("explorer-open")) {
            Text(appStringResource(Res.string.explorer_open))
        }
        SupportingText(appStringResource(Res.string.explorer_entry_note))
    }
}

@Composable
private fun Header(layout: ShowcaseLayout) {
    val widthClassLabel = appStringResource(
        when (layout.widthClass) {
            WindowWidthClass.Compact -> Res.string.width_class_compact
            WindowWidthClass.Medium -> Res.string.width_class_medium
            WindowWidthClass.Expanded -> Res.string.width_class_expanded
        },
    )
    val columnsLabel = appStringResource(
        if (layout.useTwoColumns) Res.string.layout_two_columns else Res.string.layout_single_column,
    )
    Column(verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small)) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ) {
            Text(
                appStringResource(Res.string.badge_version, ShowcaseVersion),
                modifier = Modifier.padding(
                    horizontal = KrossForgeSpacing.medium,
                    vertical = KrossForgeSpacing.extraSmall,
                ),
                style = MaterialTheme.typography.labelLarge,
            )
        }
        Text(appStringResource(Res.string.showcase_title), style = MaterialTheme.typography.headlineLarge)
        Text(
            appStringResource(Res.string.showcase_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = appStringResource(Res.string.window_width_class_format, widthClassLabel, columnsLabel),
            modifier = Modifier.testTag("layout-info"),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun PlatformCard(platformName: String, platformDetails: String) {
    SectionCard(appStringResource(Res.string.section_running_here)) {
        Text(platformName, style = MaterialTheme.typography.headlineSmall)
        Text(platformDetails, style = MaterialTheme.typography.bodyMedium)
        SupportingText(appStringResource(Res.string.platform_info_note))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InteractionCard(
    state: ShowcaseState,
    onThemeSelected: (ThemeMode) -> Unit,
    onLanguageSelected: (LanguageMode) -> Unit,
    onIncrement: () -> Unit,
    onReset: () -> Unit,
) {
    SectionCard(appStringResource(Res.string.section_make_it_yours)) {
        Text(appStringResource(Res.string.label_appearance), style = MaterialTheme.typography.titleSmall)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small),
            verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small),
        ) {
            ThemeMode.entries.forEach { theme ->
                val label = appStringResource(
                    when (theme) {
                        ThemeMode.System -> Res.string.theme_system
                        ThemeMode.Light -> Res.string.theme_light
                        ThemeMode.Dark -> Res.string.theme_dark
                    },
                )
                FilterChip(
                    selected = state.theme == theme,
                    onClick = { onThemeSelected(theme) },
                    label = { Text(label) },
                    modifier = Modifier.testTag(
                        when (theme) {
                            ThemeMode.System -> "theme-system"
                            ThemeMode.Light -> "theme-light"
                            ThemeMode.Dark -> "theme-dark"
                        },
                    ),
                )
            }
        }
        SupportingText(appStringResource(Res.string.appearance_note))

        Text(appStringResource(Res.string.label_language), style = MaterialTheme.typography.titleSmall)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small),
            verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small),
        ) {
            LanguageMode.entries.forEach { language ->
                val label = appStringResource(
                    when (language) {
                        LanguageMode.System -> Res.string.language_system
                        LanguageMode.English -> Res.string.language_en
                        LanguageMode.Chinese -> Res.string.language_zh
                        LanguageMode.Japanese -> Res.string.language_ja
                    },
                )
                FilterChip(
                    selected = state.language == language,
                    onClick = { onLanguageSelected(language) },
                    label = { Text(label) },
                    modifier = Modifier.testTag(
                        when (language) {
                            LanguageMode.System -> "lang-system"
                            LanguageMode.English -> "lang-en"
                            LanguageMode.Chinese -> "lang-zh"
                            LanguageMode.Japanese -> "lang-ja"
                        },
                    ),
                )
            }
        }
        SupportingText(appStringResource(Res.string.language_note))

        Text(
            text = appStringResource(Res.string.interactions_count, state.interactions),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.testTag("count").semantics { liveRegion = LiveRegionMode.Polite },
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small),
            verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small),
        ) {
            Button(onClick = onIncrement, modifier = Modifier.testTag("increment")) {
                Text(appStringResource(Res.string.action_increment))
            }
            OutlinedButton(onClick = onReset, modifier = Modifier.testTag("reset")) {
                Text(appStringResource(Res.string.action_reset))
            }
        }
        SupportingText(appStringResource(Res.string.reset_note))
    }
}

@Composable
private fun FoundationCard() {
    val mediumMin = KrossForgeLayout.mediumWindowMinWidth.value.toInt()
    val expandedMin = KrossForgeLayout.expandedWindowMinWidth.value.toInt()
    SectionCard(appStringResource(Res.string.section_foundation)) {
        Text(appStringResource(Res.string.foundation_design_system_title), style = MaterialTheme.typography.titleMedium)
        SupportingText(appStringResource(Res.string.foundation_design_system_desc))
        Text(appStringResource(Res.string.foundation_adaptive_title), style = MaterialTheme.typography.titleMedium)
        SupportingText(appStringResource(Res.string.foundation_adaptive_breakpoints, mediumMin, expandedMin))
        SupportingText(appStringResource(Res.string.foundation_adaptive_desc))
        Text(appStringResource(Res.string.foundation_presentation_title), style = MaterialTheme.typography.titleMedium)
        SupportingText(appStringResource(Res.string.foundation_presentation_desc))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TargetsCard() {
    val targets = listOf(
        Res.string.target_android,
        Res.string.target_ios,
        Res.string.target_windows,
        Res.string.target_macos,
        Res.string.target_linux,
        Res.string.target_web,
    )
    SectionCard(appStringResource(Res.string.section_targets)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small),
            verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small),
        ) {
            targets.forEach { targetRes ->
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        appStringResource(targetRes),
                        modifier = Modifier.padding(
                            horizontal = KrossForgeSpacing.medium,
                            vertical = KrossForgeSpacing.small,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
        SupportingText(appStringResource(Res.string.targets_note))
    }
}

@Composable
internal fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.padding(KrossForgeSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.medium),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

@Composable
private fun SupportingText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
