package io.github.jiangwz.krossforge.showcase

import androidx.compose.ui.unit.Dp
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeLayout
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeSpacing
import io.github.jiangwz.krossforge.presentation.designsystem.WindowWidthClass
import io.github.jiangwz.krossforge.presentation.designsystem.windowWidthClass

internal data class ShowcaseLayout(
    val widthClass: WindowWidthClass,
    val contentWidth: Dp,
    val horizontalPadding: Dp,
    val useTwoColumns: Boolean,
)

internal fun showcaseLayout(availableWidth: Dp, fontScale: Float): ShowcaseLayout {
    require(fontScale.isFinite() && fontScale > 0f) {
        "Font scale must be finite and positive: $fontScale"
    }
    val widthClass = windowWidthClass(availableWidth)
    val contentWidth = availableWidth.coerceAtMost(KrossForgeLayout.contentMaxWidth)
    val horizontalPadding = (contentWidth * KrossForgeLayout.horizontalGutterFraction)
        .coerceIn(KrossForgeSpacing.medium, KrossForgeSpacing.extraLarge)
    // 按比例调整面板的最小可读宽度，而不改变 Text 的 sp 字号；字体缩放由 Compose 处理。
    val minimumPaneWidth = KrossForgeLayout.minimumPaneWidth * fontScale.coerceAtLeast(1f)
    val availablePaneSpace = contentWidth - horizontalPadding * 2 - KrossForgeSpacing.large
    return ShowcaseLayout(
        widthClass = widthClass,
        contentWidth = contentWidth,
        horizontalPadding = horizontalPadding,
        useTwoColumns = widthClass != WindowWidthClass.Compact &&
                availablePaneSpace >= minimumPaneWidth * 2,
    )
}
