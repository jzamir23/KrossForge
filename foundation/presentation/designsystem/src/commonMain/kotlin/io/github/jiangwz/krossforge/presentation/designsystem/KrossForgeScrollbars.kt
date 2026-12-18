package io.github.jiangwz.krossforge.presentation.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

private const val DefaultMinThumbFraction = 0.08f
private const val IdleTrackAlpha = 0.10f
private const val IdleThumbAlpha = 0.38f
private const val ActiveThumbAlpha = 0.75f
private val TouchScrollbarWidth = 4.dp
private val TouchScrollbarEndPadding = 3.dp
private val TouchScrollbarVerticalPadding = 6.dp

internal data class ScrollbarThumbMetrics(
    val topFraction: Float,
    val heightFraction: Float,
)

/** 在 LazyColumn 右侧渲染与当前平台交互习惯一致的纵向滚动条。 */
@Composable
public expect fun KrossForgeLazyListScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier,
)

/** 在垂直 ScrollState 容器右侧渲染与当前平台交互习惯一致的纵向滚动条。 */
@Composable
public expect fun KrossForgeColumnScrollbar(
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
)

internal fun scrollbarThumbMetrics(
    scrollOffset: Int,
    contentSize: Int,
    viewportSize: Int,
): ScrollbarThumbMetrics? {
    if (contentSize == Int.MAX_VALUE || scrollOffset == Int.MAX_VALUE) return null
    if (viewportSize <= 0 || contentSize <= viewportSize) return null
    val thumbHeight = (viewportSize.toFloat() / contentSize).coerceAtLeast(DefaultMinThumbFraction)
    val maxOffset = contentSize - viewportSize
    val progress = scrollOffset.coerceIn(0, maxOffset).toFloat() / maxOffset
    return ScrollbarThumbMetrics((1f - thumbHeight) * progress, thumbHeight)
}

@Composable
internal fun TouchScrollbarIndicator(state: ScrollableState, modifier: Modifier) {
    val indicator = state.scrollIndicatorState ?: return
    if (!state.canScrollBackward && !state.canScrollForward) return
    // 滑动时加深滑块，静止时保留位置提示。
    val thumbAlpha by animateFloatAsState(
        targetValue = if (state.isScrollInProgress) ActiveThumbAlpha else IdleThumbAlpha,
        label = "touchScrollbarThumbAlpha",
    )
    val baseColor = MaterialTheme.colorScheme.onSurfaceVariant
    Box(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .padding(end = TouchScrollbarEndPadding, top = TouchScrollbarVerticalPadding, bottom = TouchScrollbarVerticalPadding)
                .width(TouchScrollbarWidth)
                .testTag("vertical-scrollbar"),
        ) {
            // Compose 的内容范围包含首尾留白；在绘制阶段读取偏移以避免逐像素重组。
            val content = indicator.contentSize
            val viewport = indicator.viewportSize
            val offset = when {
                !state.canScrollBackward -> 0
                !state.canScrollForward -> content - viewport
                else -> indicator.scrollOffset
            }
            val thumb = scrollbarThumbMetrics(offset, content, viewport) ?: return@Canvas
            val cornerRadius = CornerRadius(size.width / 2f, size.width / 2f)
            drawRoundRect(
                color = baseColor.copy(alpha = IdleTrackAlpha),
                cornerRadius = cornerRadius,
            )
            drawRoundRect(
                color = baseColor.copy(alpha = thumbAlpha),
                topLeft = Offset(0f, thumb.topFraction * size.height),
                size = Size(size.width, thumb.heightFraction * size.height),
                cornerRadius = cornerRadius,
            )
        }
    }
}
