package io.github.jiangwz.krossforge.showcase.navigation

import kotlinx.serialization.Serializable

@Serializable
internal data object HomeRoute

@Serializable
internal data object ExplorerListRoute

@Serializable
internal data class ExplorerDetailRoute(
    val owner: String,
    val repo: String,
)
