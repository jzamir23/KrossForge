package io.github.jiangwz.krossforge.buildlogic.architecture

data class Violation(
    val rule: String,
    val subject: String,
    val message: String,
)

data class ProjectEdge(
    val from: String,
    val to: String,
    val sourceSet: String,
    val scope: String,
)

data class ArchitectureResult(
    val kinds: Map<String, ModuleKind>,
    val edges: List<ProjectEdge>,
    val wasmClosures: Map<String, List<String>>,
    /** 各模块生产 source set 声明的外部依赖数（按坐标去重），用于在报告里确认取数没有落空。 */
    val externalCounts: Map<String, Int>,
    /** 受限制品的实际声明位置：制品名 -> 「模块（source set）」列表。 */
    val restrictedUsage: Map<String, List<String>>,
    val violations: List<Violation>,
) {
    val moduleCount: Int
        get() = kinds.values.count { it.layer != Layer.ROOT && it.layer != Layer.CONTAINER }

    /** 去重后的「模块 -> 模块」依赖数，不区分 source set 与 scope。 */
    val dependencyCount: Int
        get() = edges.map { it.from to it.to }.distinct().size
}

/**
 * 架构规则：依据 docs/architecture/module-boundaries.md 的依赖方向与边界约束。
 *
 * 规则只读 [ArchitectureModel]。新增模块、放行新的跨层依赖或受限制品时，
 * 先修改此处与文档，再让检查通过，而不是绕过检查。
 */
object ArchitectureRules {
    const val CLASSIFICATION = "module-classification"
    const val NO_CYCLES = "no-cycles"
    const val LAYER_DIRECTION = "layer-direction"
    const val CLIENT_PRODUCT_ISOLATION = "client-product-isolation"
    const val DOMAIN_PURITY = "domain-purity"
    const val UI_LIBRARY_SCOPE = "ui-library-scope"
    const val RESTRICTED_ARTIFACT = "restricted-artifact"
    const val WASM_ISOLATION = "wasm-isolation"
    const val EXPLICIT_API = "explicit-api"
    const val MODEL_SANITY = "model-sanity"

    fun evaluate(model: ArchitectureModel): ArchitectureResult = Evaluation(model).run()
}

private val CORE = Layer.FOUNDATION_CORE
private val PRESENTATION = Layer.FOUNDATION_PRESENTATION

/** Domain 生产代码允许的外部库（组 + 构件名前缀）；其余一律视为越界。 */
private val domainAllowed = listOf(
    "org.jetbrains.kotlin" to "kotlin-stdlib",
    "org.jetbrains.kotlinx" to "kotlinx-coroutines-core",
    "org.jetbrains.kotlinx" to "kotlinx-datetime",
)

/** 拥有 UI 的层；其余层引入 Compose / Navigation / Coil / androidx.activity 即违规。 */
private val uiLayers = setOf(PRESENTATION, Layer.PRODUCT, Layer.APP_CLIENT)

/** 必须启用 `explicitApi()` 严格模式的层。 */
private val explicitApiLayers = setOf(CORE, PRESENTATION, Layer.DOMAIN, Layer.DATA)

/** wasmJs 主编译不得包含的 source set 名前缀（后随大写字母或结尾）。 */
private val nonWebSourceSetPrefixes = listOf(
    "nonWeb", "jvm", "android", "ios", "apple", "native",
    "macos", "linux", "mingw", "tvos", "watchos", "desktop",
)

private val wasmIncompatibleKtorClient =
    Regex("^ktor-client-(cio|android|darwin|darwin-legacy|okhttp|java|curl|winhttp|apache5?|jetty(-jakarta)?)(-.+)?$")

private val wasmIncompatibleSqlDelightDrivers = setOf(
    "android-driver",
    "native-driver",
    "sqlite-driver",
    "jdbc-driver",
)

private class Restriction(
    val title: String,
    val matches: (DeclaredDependency) -> Boolean,
    val allowedIn: (ProjectModel, ModuleKind) -> Boolean,
    val reason: String,
)

private val restrictions = listOf(
    Restriction(
        title = "Kermit",
        matches = { it.group == "co.touchlab" },
        allowedIn = { project, _ -> project.path == ":foundation:core:logging" },
        reason = "应用日志统一经 AppLogger，Kermit 只留在 :foundation:core:logging",
    ),
    Restriction(
        title = "Multiplatform Settings",
        matches = { it.group == "com.russhwolf" },
        allowedIn = { project, _ -> project.path == ":foundation:core:preferences" },
        reason = "偏好存储由 AppPreferences 隔离，Multiplatform Settings 只留在 :foundation:core:preferences",
    ),
    Restriction(
        title = "JNA",
        matches = { it.group == "net.java.dev.jna" },
        allowedIn = { project, _ -> project.path == ":foundation:core:security" },
        reason = "系统凭据库调用属于 :foundation:core:security 的平台适配",
    ),
    Restriction(
        title = "Ktor 服务端",
        matches = { it.group == "io.ktor" && it.name.startsWith("ktor-server") },
        allowedIn = { _, kind -> kind.layer == Layer.APP_SERVER },
        reason = "HTTP 服务端只属于网关宿主",
    ),
    Restriction(
        title = "Ktor 客户端",
        matches = { it.group == "io.ktor" && it.name.startsWith("ktor-client") },
        allowedIn = { _, kind -> kind.layer == Layer.DATA || kind.layer == Layer.APP_SERVER },
        reason = "HTTP 客户端与引擎属于 Data 适配器和服务端宿主",
    ),
    Restriction(
        title = "SQLDelight",
        matches = { it.group == "app.cash.sqldelight" },
        allowedIn = { _, kind -> kind.layer == Layer.DATA || kind.layer == Layer.APP_SERVER },
        reason = "本地数据库访问属于 Data 或服务端宿主",
    ),
    Restriction(
        title = "SQLite JDBC",
        matches = { it.group == "org.xerial" && it.name == "sqlite-jdbc" },
        allowedIn = { _, kind -> kind.layer == Layer.DATA || kind.layer == Layer.APP_SERVER },
        reason = "SQLite JDBC 驱动只属于 Data 或服务端宿主",
    ),
    Restriction(
        title = "Koin",
        matches = { it.group == "io.insert-koin" },
        allowedIn = { _, kind ->
            kind.layer in setOf(Layer.DATA, Layer.PRODUCT, Layer.APP_CLIENT, Layer.APP_SERVER)
        },
        reason = "DI 容器只在 Data、产品装配与宿主组合根内使用，不进入 Domain 或 Foundation",
    ),
)

private fun DeclaredDependency.isUiLibrary(): Boolean {
    val group = group ?: return false
    return group == "org.jetbrains.compose" || group.startsWith("org.jetbrains.compose.") ||
        group == "androidx.compose" || group.startsWith("androidx.compose.") ||
        group == "androidx.activity" ||
        group == "org.jetbrains.androidx.navigation" ||
        group == "io.coil-kt.coil3"
}

private fun DeclaredDependency.isWasmIncompatible(): Boolean {
    val group = group ?: return false
    return when {
        group == "io.ktor" -> name.startsWith("ktor-server") || wasmIncompatibleKtorClient.matches(name)
        group == "net.java.dev.jna" -> true
        group == "org.xerial" -> name == "sqlite-jdbc"
        group == "app.cash.sqldelight" -> name in wasmIncompatibleSqlDelightDrivers
        group == "org.jetbrains.compose.desktop" || group.startsWith("org.jetbrains.compose.desktop.") -> true
        else -> false
    }
}

private fun isNonWebSourceSet(name: String): Boolean = nonWebSourceSetPrefixes.any { prefix ->
    name.startsWith(prefix) && (name.length == prefix.length || name[prefix.length].isUpperCase())
}

private class Evaluation(private val model: ArchitectureModel) {
    private val allPaths = model.projects.map { it.path }.toSet()
    private val kinds = model.projects.associate { it.path to ModuleClassifier.classify(it, allPaths) }
    private val edges = model.projects
        .flatMap { project ->
            project.dependencies
                .filter { it.isProject }
                .map { ProjectEdge(project.path, it.projectPath.orEmpty(), it.sourceSet, it.scope) }
        }
        .distinct()
        .sortedWith(compareBy({ it.from }, { it.to }, { it.sourceSet }, { it.scope }))

    /** 生产代码（非测试 source set）里声明的外部依赖。 */
    private val productionExternals = model.projects.flatMap { project ->
        project.dependencies
            .filter { !it.isProject && !isTestSourceSet(it.sourceSet) }
            .map { Triple(project, kinds.getValue(project.path), it) }
    }

    fun run(): ArchitectureResult {
        val violations = classification() + cycles() + layerDirection() + clientProductIsolation() +
            domainPurity() + uiLibraryScope() + restrictedArtifacts() + wasmIsolation() + explicitApi() + modelSanity()
        return ArchitectureResult(
            kinds = kinds.toSortedMap(),
            edges = edges,
            wasmClosures = model.projects
                .mapNotNull { project -> project.multiplatform?.wasmClosure?.let { project.path to it } }
                .toMap()
                .toSortedMap(),
            externalCounts = productionExternals
                .map { (project, _, dep) -> project.path to dep.coordinate }
                .distinct()
                .groupingBy { it.first }
                .eachCount()
                .toSortedMap(),
            restrictedUsage = restrictions
                .associate { restriction ->
                    restriction.title to productionExternals
                        .filter { (_, _, dep) -> restriction.matches(dep) }
                        .map { (project, _, dep) -> "${project.path}（${dep.sourceSet}）" }
                        .distinct()
                        .sorted()
                }
                .filterValues { it.isNotEmpty() },
            violations = violations.sortedWith(compareBy({ it.rule }, { it.subject }, { it.message })),
        )
    }

    private fun classification() = kinds.filterValues { it.layer == Layer.UNKNOWN }.keys.map { path ->
        Violation(
            ArchitectureRules.CLASSIFICATION,
            path,
            "无法按路径归入分层。新模块须位于 :foundation:core:*、:foundation:presentation:*、" +
                ":products:<产品>、:products:<领域>:domain|data|app 或 :apps:* 下；" +
                "确需新层时先更新 module-boundaries.md 与 ArchitectureRules。",
        )
    }

    private fun cycles(): List<Violation> {
        val graph = edges.groupBy({ it.from }, { it.to }).mapValues { (_, targets) -> targets.distinct() }
        val index = mutableMapOf<String, Int>()
        val low = mutableMapOf<String, Int>()
        val stack = ArrayDeque<String>()
        val onStack = mutableSetOf<String>()
        val components = mutableListOf<List<String>>()
        var counter = 0

        fun visit(node: String) {
            index[node] = counter
            low[node] = counter
            counter++
            stack.addLast(node)
            onStack += node
            for (next in graph[node].orEmpty()) {
                if (next !in index) {
                    visit(next)
                    low[node] = minOf(low.getValue(node), low.getValue(next))
                } else if (next in onStack) {
                    low[node] = minOf(low.getValue(node), index.getValue(next))
                }
            }
            if (low[node] == index[node]) {
                val component = mutableListOf<String>()
                do {
                    val member = stack.removeLast()
                    onStack -= member
                    component += member
                } while (member != node)
                components += component.sorted()
            }
        }
        for (path in allPaths.sorted()) {
            if (path !in index) visit(path)
        }
        return components
            .filter { it.size > 1 || it.single() in graph[it.single()].orEmpty() }
            .map { members ->
                Violation(
                    ArchitectureRules.NO_CYCLES,
                    members.first(),
                    "项目依赖成环：${members.joinToString(" <-> ")}。",
                )
            }
    }

    private fun layerDirection() = edges.mapNotNull { edge ->
        val from = kinds[edge.from] ?: return@mapNotNull null
        val to = kinds[edge.to] ?: return@mapNotNull null
        // 未归类的模块已由 classification 规则报告，这里不重复。
        if (from.layer == Layer.UNKNOWN || to.layer == Layer.UNKNOWN || isAllowedLayerDependency(edge.from, from, to)) {
            return@mapNotNull null
        }
        Violation(
            ArchitectureRules.LAYER_DIRECTION,
            edge.from,
            "${from.layer.title} 不得依赖 ${to.layer.title} ${edge.to}（${edge.sourceSet} 的 ${edge.scope}）。",
        )
    }

    private fun clientProductIsolation(): List<Violation> = model.projects.mapNotNull { project ->
        if (kinds[project.path]?.layer != Layer.APP_CLIENT) return@mapNotNull null
        val directProducts = edges
            .filter { it.from == project.path && kinds[it.to]?.layer == Layer.PRODUCT }
            .map { it.to }
            .distinct()
            .sorted()
        if (directProducts.size <= 1) return@mapNotNull null
        Violation(
            ArchitectureRules.CLIENT_PRODUCT_ISOLATION,
            project.path,
            "客户端宿主只能依赖单个产品装配模块，当前同时声明了：${directProducts.joinToString()}。",
        )
    }

    private fun domainPurity() = productionExternals
        .filter { (_, kind, dep) ->
            kind.layer == Layer.DOMAIN &&
                domainAllowed.none { (group, namePrefix) -> dep.group == group && dep.name.startsWith(namePrefix) }
        }
        .map { (project, _, dep) ->
            Violation(
                ArchitectureRules.DOMAIN_PURITY,
                project.path,
                "Domain 生产代码只允许 Kotlin 标准库、kotlinx-coroutines-core 与 kotlinx-datetime，" +
                    "但 ${dep.sourceSet} 声明了 ${dep.coordinate}。",
            )
        }

    private fun uiLibraryScope() = productionExternals
        .filter { (_, kind, dep) -> dep.isUiLibrary() && kind.layer !in uiLayers }
        .map { (project, kind, dep) ->
            Violation(
                ArchitectureRules.UI_LIBRARY_SCOPE,
                project.path,
                "${kind.layer.title} 不得引入 UI 库 ${dep.coordinate}（${dep.sourceSet}）；" +
                    "UI 仅限 Presentation、产品装配与客户端宿主。",
            )
        }

    private fun restrictedArtifacts() = productionExternals.flatMap { (project, kind, dep) ->
        restrictions
            .filter { it.matches(dep) && !it.allowedIn(project, kind) }
            .map {
                Violation(
                    ArchitectureRules.RESTRICTED_ARTIFACT,
                    project.path,
                    "${it.title} ${dep.coordinate}（${dep.sourceSet}）不应出现在${kind.layer.title}：${it.reason}。",
                )
            }
    }

    private fun wasmIsolation() = model.projects.flatMap { project ->
        val closure = project.multiplatform?.wasmClosure ?: return@flatMap emptyList()
        val sourceSetViolations = closure.filter(::isNonWebSourceSet).map { name ->
            Violation(
                ArchitectureRules.WASM_ISOLATION,
                project.path,
                "wasmJs 主编译的 source set 闭包包含非 Web 的 $name；直连、CLI 与设备凭据实现不得编入 Wasm。",
            )
        }
        val dependencyViolations = project.dependencies
            .filter { !it.isProject && it.sourceSet in closure && it.isWasmIncompatible() }
            .map { dep ->
                Violation(
                    ArchitectureRules.WASM_ISOLATION,
                    project.path,
                    "${dep.sourceSet} 属于 wasmJs 闭包，却声明了 Wasm 不可用的 ${dep.coordinate}。",
                )
            }
        sourceSetViolations + dependencyViolations
    }

    private fun explicitApi() = model.projects
        .filter { it.hasKotlin && kinds.getValue(it.path).layer in explicitApiLayers && it.explicitApi != "Strict" }
        .map {
            Violation(
                ArchitectureRules.EXPLICIT_API,
                it.path,
                "${kinds.getValue(it.path).layer.title} 须启用 explicitApi() 严格模式（当前：${it.explicitApi ?: "未配置"}）。",
            )
        }

    /** 防止取数失败导致规则空转：模型必须真实反映项目结构。 */
    private fun modelSanity(): List<Violation> {
        val problems = mutableListOf<String>()
        if (model.projects.none { it.path == ":" }) problems += "模型缺少根项目"
        val modules = kinds.values.count { it.layer != Layer.ROOT && it.layer != Layer.CONTAINER }
        if (modules > 1 && edges.isEmpty()) problems += "存在 $modules 个模块却没有任何项目依赖边"
        for (project in model.projects) {
            val multiplatform = project.multiplatform ?: continue
            if ("commonMain" !in multiplatform.sourceSets) {
                problems += "${project.path} 是 KMP 项目但模型中没有 commonMain"
            }
            val closure = multiplatform.wasmClosure
            if (closure != null && "commonMain" !in closure) {
                problems += "${project.path} 的 wasmJs 闭包不含 commonMain"
            }
        }
        return problems.map { Violation(ArchitectureRules.MODEL_SANITY, "model", "$it，取数可能不完整。") }
    }
}

private fun isAllowedLayerDependency(fromPath: String, from: ModuleKind, to: ModuleKind): Boolean = when (from.layer) {
    CORE -> to.layer == CORE
    PRESENTATION -> to.layer == CORE || to.layer == PRESENTATION
    Layer.DOMAIN, Layer.DATA -> to.layer == CORE || (to.layer == Layer.DOMAIN && to.family == from.family)
    Layer.PRODUCT -> to.layer in setOf(CORE, PRESENTATION) ||
        (to.layer in setOf(Layer.DOMAIN, Layer.DATA) && to.family == productFamily(fromPath, from))
    // 客户端宿主只能依赖 Foundation 与单一产品装配层，禁止绕过装配层直连 Domain / Data。
    Layer.APP_CLIENT -> to.layer in setOf(CORE, PRESENTATION, Layer.PRODUCT)
    Layer.APP_SERVER -> to.layer in setOf(CORE, Layer.DOMAIN, Layer.DATA)
    else -> false
}

private fun productFamily(path: String, kind: ModuleKind): String =
    kind.family ?: when (path) {
        ":products:showcase" -> "explorer"
        else -> path.removePrefix(":products:")
    }

fun ArchitectureResult.render(): String = buildString {
    appendLine("KrossForge 架构检查报告")
    appendLine("模块 $moduleCount 个，项目依赖 $dependencyCount 条，wasmJs 闭包 ${wasmClosures.size} 个。")
    appendLine()
    appendLine("模块分层：")
    kinds.filterValues { it.layer != Layer.ROOT && it.layer != Layer.CONTAINER }.forEach { (path, kind) ->
        val family = kind.family?.let { "（$it）" }.orEmpty()
        appendLine("  $path  ${kind.layer.title}$family  外部生产依赖 ${externalCounts[path] ?: 0} 个")
    }
    appendLine()
    appendLine("项目依赖：")
    edges.forEach { appendLine("  ${it.from} -> ${it.to}  [${it.sourceSet}/${it.scope}]") }
    appendLine()
    appendLine("wasmJs 主编译 source set 闭包：")
    wasmClosures.forEach { (path, closure) -> appendLine("  $path  ${closure.joinToString(", ")}") }
    appendLine()
    appendLine("受限制品声明位置（生产 source set）：")
    restrictedUsage.forEach { (title, locations) -> appendLine("  $title  ${locations.joinToString("、")}") }
    appendLine()
    if (violations.isEmpty()) {
        appendLine("结果：通过")
    } else {
        appendLine("结果：${violations.size} 项违规")
        violations.forEach { appendLine("  [${it.rule}] ${it.subject}：${it.message}") }
    }
}
