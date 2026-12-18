package io.github.jiangwz.krossforge.showcase

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeColumnScrollbar
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeLazyListScrollbar

/** 在 LazyColumn 右侧渲染与当前平台交互习惯一致的纵向滚动条。 */
@Composable
fun ShowcaseLazyListScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    KrossForgeLazyListScrollbar(listState = listState, modifier = modifier)
}

/** 在垂直 ScrollState 容器右侧渲染与当前平台交互习惯一致的纵向滚动条。 */
@Composable
fun ShowcaseColumnScrollbar(
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
) {
    KrossForgeColumnScrollbar(scrollState = scrollState, modifier = modifier)
}
