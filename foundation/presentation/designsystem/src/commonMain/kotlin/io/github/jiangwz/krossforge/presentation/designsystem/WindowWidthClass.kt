package io.github.jiangwz.krossforge.presentation.designsystem

import androidx.compose.ui.unit.Dp

/** 可用内容区域的宽度，与设备或平台无关。 */
public enum class WindowWidthClass {
    Compact,
    Medium,
    Expanded,
}

/** 拒绝未指定、无穷大或负宽度，避免静默地将其归入错误类别。 */
public fun windowWidthClass(width: Dp): WindowWidthClass {
    require(width.value.isFinite() && width.value >= 0f) {
        "Window width must be finite and non-negative: $width"
    }
    return when {
        width < KrossForgeLayout.mediumWindowMinWidth -> WindowWidthClass.Compact
        width < KrossForgeLayout.expandedWindowMinWidth -> WindowWidthClass.Medium
        else -> WindowWidthClass.Expanded
    }
}
