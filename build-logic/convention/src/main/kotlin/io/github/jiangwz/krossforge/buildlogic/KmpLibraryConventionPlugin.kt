package io.github.jiangwz.krossforge.buildlogic

import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.BasePluginExtension
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.findByType
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJsCompilerOptions
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmCompilerOptions
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinNativeCompilerOptions
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

/**
 * KMP 库模块的公共配置：Android（KMP 库插件）、JVM、iOS（真机与模拟器 arm64）和 wasmJs 目标。
 *
 * 模块仍需自行声明 Android `namespace` 与依赖；`explicitApi()` 默认启用，
 * 确需关闭的产品模块在自身脚本中显式设置。同时按模块路径设置唯一构建物前缀，避免同名子模块（如多个 domain/data/app）产生 KLib / JAR 命名冲突。
 */
class KmpLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("org.jetbrains.kotlin.multiplatform")
            pluginManager.apply("com.android.kotlin.multiplatform.library")

            val artifactBaseName = uniqueArtifactBaseName()
            extensions.findByType<BasePluginExtension>()?.archivesName?.set(artifactBaseName)

            val javaVersion = libs.versionOf("java").toInt()
            val bytecodeTarget = JvmTarget.fromTarget(libs.versionOf("jvmTarget"))
            val compileSdkVersion = libs.versionOf("androidCompileSdk").toInt()
            val minSdkVersion = libs.versionOf("androidMinSdk").toInt()

            extensions.configure<KotlinMultiplatformExtension> {
                explicitApi()
                if (path.startsWith(":foundation:")) {
                    @OptIn(ExperimentalAbiValidation::class)
                    abiValidation {
                        // 缺失 Apple 目标时，推断可能把 Wasm 独有声明提升为公共 API。检查与更新都要求完整目标。
                        keepLocallyUnsupportedTargets.set(false)
                    }
                }
                jvmToolchain(javaVersion)
                targets.withType<KotlinMultiplatformAndroidLibraryTarget>().configureEach {
                    compileSdk = compileSdkVersion
                    minSdk = minSdkVersion
                    compilerOptions.jvmTarget.set(bytecodeTarget)
                    withHostTestBuilder {}.configure {}
                }
                jvm {
                    compilerOptions.jvmTarget.set(bytecodeTarget)
                }
                iosArm64()
                iosSimulatorArm64()
                @OptIn(ExperimentalWasmDsl::class)
                wasmJs {
                    browser {
                        testTask {
                            useKarma { useChromeHeadless() }
                        }
                    }
                }
                configureUniqueModuleNames(this@with, artifactBaseName)
            }
        }
    }
}

private fun KotlinMultiplatformExtension.configureUniqueModuleNames(project: Project, artifactBaseName: String) {
    // 仅收紧主编译产物模块名，保留各目标 test/hostTest 编译的独立默认命名，且不影响应用宿主产物名（如 krossforge.js、KrossForgeShared）。
    val klibUniqueName = project.provider {
        val groupPrefix = project.group.toString().trim()
        if (groupPrefix.isNotEmpty()) "$groupPrefix:$artifactBaseName" else artifactBaseName
    }
    targets.configureEach {
        compilations.matching { it.name == "main" }.configureEach {
            compileTaskProvider.configure {
                (this as? KotlinCompilationTask<*>)?.compilerOptions {
                    when (this) {
                        is KotlinJvmCompilerOptions -> moduleName.set(artifactBaseName)
                        is KotlinJsCompilerOptions -> {
                            moduleName.set(artifactBaseName)
                            // 与 Native KLib 保持相同的 unique_name，供 Kotlin ABI 校验合并多目标 .klib.api。
                            freeCompilerArgs.add(klibUniqueName.map { "-Xir-module-name=$it" })
                        }
                        is KotlinNativeCompilerOptions -> moduleName.set(klibUniqueName)
                    }
                }
            }
        }
    }
}

internal fun Project.uniqueArtifactBaseName(): String {
    val suffix = path.removePrefix(":").replace(':', '-').ifEmpty { name }
    return "krossforge-$suffix"
}
