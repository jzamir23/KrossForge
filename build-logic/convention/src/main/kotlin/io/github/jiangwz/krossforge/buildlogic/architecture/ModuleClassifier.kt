package io.github.jiangwz.krossforge.buildlogic.architecture

/** 模块在分层中的位置，由 Gradle 项目路径推导，见 docs/architecture/module-boundaries.md。 */
enum class Layer(val title: String) {
    ROOT("根项目"),
    CONTAINER("目录容器"),
    FOUNDATION_CORE("Foundation Core"),
    FOUNDATION_PRESENTATION("Foundation Presentation"),
    DOMAIN("产品 Domain"),
    DATA("产品 Data"),
    PRODUCT("产品装配"),
    APP_CLIENT("客户端宿主"),
    APP_SERVER("服务端宿主"),
    UNKNOWN("未归类"),
}

/**
 * [family] 标识模块所属业务域：
 * - Domain / Data：同领域族（如 `explorer`、`terminal`）的 Domain 与 Data 才允许互相依赖；
 * - Product（当路径为 `:products:<领域>:app` 时）：产品装配只允许依赖同领域族的 Domain / Data，禁止跨产品耦合。
 */
data class ModuleKind(
    val layer: Layer,
    val family: String? = null,
)

object ModuleClassifier {
    /** 以这些后缀结尾的 `:apps:*` 模块视为服务端宿主，不得依赖任何 UI。 */
    private val serverSuffixes = listOf("Gateway", "Server")

    fun classify(project: ProjectModel, allPaths: Set<String>): ModuleKind {
        val path = project.path
        if (path == ":") return ModuleKind(Layer.ROOT)
        // 只有子项目、没有 Kotlin 代码的中间目录（如 `:foundation`、`:products:explorer`）。
        val hasChildren = allPaths.any { it.startsWith("$path:") }
        if (hasChildren && !project.hasKotlin) return ModuleKind(Layer.CONTAINER)

        val segments = path.removePrefix(":").split(':')
        return when (segments.first()) {
            "foundation" -> classifyFoundation(segments)
            "products" -> classifyProduct(segments)
            "apps" -> classifyApp(segments)
            else -> ModuleKind(Layer.UNKNOWN)
        }
    }

    private fun classifyFoundation(segments: List<String>): ModuleKind = when {
        segments.size != 3 -> ModuleKind(Layer.UNKNOWN)
        segments[1] == "core" -> ModuleKind(Layer.FOUNDATION_CORE)
        segments[1] == "presentation" -> ModuleKind(Layer.FOUNDATION_PRESENTATION)
        else -> ModuleKind(Layer.UNKNOWN)
    }

    private fun classifyProduct(segments: List<String>): ModuleKind = when {
        segments.size == 2 -> ModuleKind(Layer.PRODUCT)
        segments.size != 3 -> ModuleKind(Layer.UNKNOWN)
        segments[2] == "domain" -> ModuleKind(Layer.DOMAIN, segments[1])
        segments[2] == "data" -> ModuleKind(Layer.DATA, segments[1])
        segments[2] == "app" -> ModuleKind(Layer.PRODUCT, segments[1])
        else -> ModuleKind(Layer.UNKNOWN)
    }

    private fun classifyApp(segments: List<String>): ModuleKind = when {
        segments.size != 2 -> ModuleKind(Layer.UNKNOWN)
        serverSuffixes.any { segments[1].endsWith(it) } -> ModuleKind(Layer.APP_SERVER)
        else -> ModuleKind(Layer.APP_CLIENT)
    }
}
