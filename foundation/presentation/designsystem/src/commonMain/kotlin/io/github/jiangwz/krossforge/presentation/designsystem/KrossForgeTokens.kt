package io.github.jiangwz.krossforge.presentation.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 共享的逻辑间距刻度；不受物理像素和字体缩放影响。 */
public object KrossForgeSpacing {
    public val extraSmall: Dp = 4.dp
    public val small: Dp = 8.dp
    public val medium: Dp = 16.dp
    public val large: Dp = 24.dp
    public val extraLarge: Dp = 32.dp
}

/** 布局限制用于约束相对尺寸，不会缩放整个界面。 */
public object KrossForgeLayout {
    public val mediumWindowMinWidth: Dp = 600.dp
    public val expandedWindowMinWidth: Dp = 840.dp
    public val contentMaxWidth: Dp = 1200.dp
    public val minimumPaneWidth: Dp = 280.dp
    public const val horizontalGutterFraction: Float = 0.04f
}

public val KrossForgeShapes: Shapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)
