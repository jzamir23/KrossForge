package io.github.jiangwz.krossforge.presentation.designsystem

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.defaultScrollbarStyle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** 桌面端直接使用 Compose 可拖拽纵向滚动条。 */
@Composable
public actual fun KrossForgeLazyListScrollbar(
    listState: LazyListState,
    modifier: Modifier,
) {
    Box(modifier = modifier) {
        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(listState),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .padding(end = 2.dp, top = 4.dp, bottom = 4.dp)
                .testTag("vertical-scrollbar"),
            style = desktopScrollbarStyle(),
        )
    }
}

/** 桌面端为普通垂直滚动容器挂载可拖拽纵向滚动条。 */
@Composable
public actual fun KrossForgeColumnScrollbar(
    scrollState: ScrollState,
    modifier: Modifier,
) {
    Box(modifier = modifier) {
        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(scrollState),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .padding(end = 2.dp, top = 4.dp, bottom = 4.dp)
                .testTag("vertical-scrollbar"),
            style = desktopScrollbarStyle(),
        )
    }
}

@Composable
private fun desktopScrollbarStyle(): ScrollbarStyle {
    val thumbBase = MaterialTheme.colorScheme.onSurfaceVariant
    return defaultScrollbarStyle().copy(
        minimalHeight = 32.dp,
        thickness = 8.dp,
        shape = RoundedCornerShape(4.dp),
        unhoverColor = thumbBase.copy(alpha = 0.36f),
        hoverColor = thumbBase.copy(alpha = 0.72f),
    )
}
