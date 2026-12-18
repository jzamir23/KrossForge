package io.github.jiangwz.krossforge.buildlogic.architecture

import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.Dependency
import org.gradle.api.artifacts.ProjectDependency

/**
 * 在配置阶段末尾从实际 Gradle 项目提取 [ArchitectureModel]。
 *
 * 依赖取自各项目的「声明依赖桶」配置，按配置名推导 source set 与 scope；
 * 这样 KMP、JVM 和 AGP 应用模块走同一条路径（AGP 内置 Kotlin 的应用模块在
 * Kotlin 扩展里并不暴露 `main` source set）。KMP 项目另外读取 `dependsOn` 关系。
 */
object ArchitectureModelExtractor {
    private val scopeSuffixes = listOf(
        "Api" to "api",
        "Implementation" to "implementation",
        "CompileOnly" to "compileOnly",
        "RuntimeOnly" to "runtimeOnly",
    )

    fun extract(root: Project): ArchitectureModel =
        ArchitectureModel(root.allprojects.sortedBy { it.path }.map(::extractProject))

    private fun extractProject(project: Project) = ProjectModel(
        path = project.path,
        hasKotlin = KotlinFacts.hasKotlin(project),
        explicitApi = KotlinFacts.explicitApi(project),
        dependencies = declaredDependencies(project),
        multiplatform = KotlinFacts.multiplatform(project),
    )

    private fun declaredDependencies(project: Project): List<DeclaredDependency> = project.configurations
        .filter { it.isDependencyBucket() }
        .flatMap { configuration ->
            val (sourceSet, scope) = parseBucketName(configuration.name) ?: return@flatMap emptyList()
            configuration.dependencies.mapNotNull { toDeclared(sourceSet, scope, it) }
        }
        .distinct()
        .sortedWith(
            compareBy(
                { it.sourceSet },
                { it.scope },
                { it.projectPath.orEmpty() },
                { it.group.orEmpty() },
                { it.name },
            ),
        )

    private fun Configuration.isDependencyBucket() = isCanBeDeclared && !isCanBeResolved && !isCanBeConsumed

    /** `commonMainApi` -> (`commonMain`, `api`)；无前缀的 `implementation` 属于 `main`。 */
    internal fun parseBucketName(name: String): Pair<String, String>? {
        val (suffix, scope) = scopeSuffixes.firstOrNull { (suffix, scope) ->
            name == scope || name.length > suffix.length && name.endsWith(suffix)
        } ?: return null
        val prefix = name.removeSuffix(suffix)
        return when {
            name == scope -> "main" to scope
            // KGP 为每个编译单独生成的关联配置（如 jvmTestCompilationImplementation），不是 source set 的声明依赖。
            prefix.endsWith("Compilation") -> null
            prefix == "compileOnly" -> "main" to scope
            else -> prefix to scope
        }
    }

    private fun toDeclared(sourceSet: String, scope: String, dependency: Dependency): DeclaredDependency? = when {
        dependency is ProjectDependency ->
            DeclaredDependency(sourceSet, scope, dependency.path, null, dependency.name)
        // 文件集合与 KGP 关联编译的占位依赖没有坐标，不属于架构关心的依赖。
        dependency.group == null && dependency.name == "unspecified" -> null
        else -> DeclaredDependency(sourceSet, scope, null, dependency.group, dependency.name)
    }
}
