package io.github.jiangwz.krossforge.presentation.designsystem

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Android 端显示轻量级触控纵向滚动指示条。 */
@Composable
public actual fun KrossForgeLazyListScrollbar(
    listState: LazyListState,
    modifier: Modifier,
) {
    TouchScrollbarIndicator(listState, modifier)
}

/** Android 端为普通垂直滚动容器显示轻量级触控纵向滚动指示条。 */
@Composable
public actual fun KrossForgeColumnScrollbar(
    scrollState: ScrollState,
    modifier: Modifier,
) {
    TouchScrollbarIndicator(scrollState, modifier)
}
