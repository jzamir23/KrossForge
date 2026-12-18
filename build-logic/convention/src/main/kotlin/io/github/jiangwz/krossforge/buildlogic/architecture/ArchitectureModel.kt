package io.github.jiangwz.krossforge.buildlogic.architecture

import java.io.Serializable

/**
 * 从实际 Gradle 项目取得的依赖事实。
 *
 * 规则引擎只读取此模型，因此可以脱离 Gradle 做单元测试；
 * 所有集合都按固定顺序排列，保证作为任务输入时指纹稳定。
 */
data class ArchitectureModel(
    val projects: List<ProjectModel>,
) : Serializable

data class ProjectModel(
    val path: String,
    /** 是否应用了 Kotlin 插件（含 AGP 内置 Kotlin）。 */
    val hasKotlin: Boolean,
    /** `explicitApi` 的模式名（`Strict`、`Warning`、`Disabled`），未配置时为 null。 */
    val explicitApi: String?,
    val dependencies: List<DeclaredDependency>,
    /** 仅 Kotlin Multiplatform 项目提供。 */
    val multiplatform: MultiplatformModel?,
) : Serializable

/** 项目在构建脚本里显式声明的依赖（不含解析后的传递依赖）。 */
data class DeclaredDependency(
    /** 依赖所属的 source set 名；JVM/Android 项目的主代码为 `main`。 */
    val sourceSet: String,
    /** `api`、`implementation`、`compileOnly` 或 `runtimeOnly`。 */
    val scope: String,
    /** 项目依赖的 Gradle 路径；外部依赖为 null。 */
    val projectPath: String?,
    val group: String?,
    val name: String,
) : Serializable {
    val isProject: Boolean get() = projectPath != null

    val coordinate: String get() = if (group.isNullOrEmpty()) name else "$group:$name"
}

data class MultiplatformModel(
    val sourceSets: List<String>,
    /** wasmJs 主编译包含的全部 source set（含经 `dependsOn` 传递的）；没有 wasmJs 目标时为 null。 */
    val wasmClosure: List<String>?,
) : Serializable

/** 判断 source set 是否属于测试代码；测试代码不受生产依赖规则约束。 */
fun isTestSourceSet(name: String): Boolean = name == "test" || name.startsWith("test") || name.contains("Test")
