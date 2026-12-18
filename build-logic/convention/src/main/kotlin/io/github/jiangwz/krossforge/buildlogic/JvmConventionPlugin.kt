package io.github.jiangwz.krossforge.buildlogic

import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.BasePluginExtension
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.findByType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmCompilerOptions
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

/** 纯 JVM 模块（桌面宿主、网关）：统一工具链为 JDK 21、字节码目标为 17，并按项目路径设置唯一构建物名称。 */
class JvmConventionPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        with(project) {
            pluginManager.apply("org.jetbrains.kotlin.jvm")

            val artifactBaseName = uniqueArtifactBaseName()
            extensions.findByType<BasePluginExtension>()?.archivesName?.set(artifactBaseName)

            val javaVersion = libs.versionOf("java").toInt()
            val bytecodeVersion = libs.versionOf("jvmTarget")

            extensions.configure<KotlinJvmProjectExtension> {
                jvmToolchain(javaVersion)
                compilerOptions.jvmTarget.set(JvmTarget.fromTarget(bytecodeVersion))
                target.compilations.matching { it.name == "main" }.configureEach {
                    compileTaskProvider.configure {
                        (this as? KotlinCompilationTask<*>)?.compilerOptions {
                            if (this is KotlinJvmCompilerOptions) moduleName.set(artifactBaseName)
                        }
                    }
                }
            }
            extensions.configure<JavaPluginExtension> {
                sourceCompatibility = JavaVersion.toVersion(bytecodeVersion)
                targetCompatibility = JavaVersion.toVersion(bytecodeVersion)
            }
        }
    }
}
