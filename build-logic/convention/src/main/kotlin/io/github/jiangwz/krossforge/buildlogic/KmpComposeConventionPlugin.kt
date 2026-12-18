package io.github.jiangwz.krossforge.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/** 使用 Compose Multiplatform 的 KMP 库：在 [KmpLibraryConventionPlugin] 之上加入 Compose 插件。 */
class KmpComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("krossforge.kmp.library")
            pluginManager.apply("org.jetbrains.compose")
            pluginManager.apply("org.jetbrains.kotlin.plugin.compose")

            extensions.configure<KotlinMultiplatformExtension> {
                @OptIn(ExperimentalWasmDsl::class)
                wasmJs {
                    // 浏览器测试运行器需要通过 webpack 打包 Skiko 运行时。
                    binaries.executable()
                }
            }
        }
    }
}
