package io.github.jiangwz.krossforge.buildlogic.architecture

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.register

/** 根项目插件：注册 `checkArchitecture`，并接入根项目的 `check`。 */
class ArchitectureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        require(target == target.rootProject) { "krossforge.architecture 只能应用于根项目" }
        target.pluginManager.apply("lifecycle-base")

        val checkArchitecture = target.tasks.register<CheckArchitectureTask>("checkArchitecture") {
            group = "verification"
            description = "按 module-boundaries.md 检查模块分层、依赖方向、产物归属与 Wasm 隔离。"
            // 在配置阶段末尾（所有项目配置完成后）才求值，因此能看到 KGP 的最终结果。
            model.set(target.provider { ArchitectureModelExtractor.extract(target) })
            report.set(target.layout.buildDirectory.file("reports/architecture/architecture-report.txt"))
        }
        target.tasks.named("check") { dependsOn(checkArchitecture) }
    }
}
