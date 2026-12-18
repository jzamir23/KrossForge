package io.github.jiangwz.krossforge.buildlogic.architecture

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.KotlinBaseExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/** 读取 Kotlin Gradle 插件扩展；与取数器分开，使不含 Kotlin 的项目不会触及这些类型。 */
internal object KotlinFacts {
    fun hasKotlin(project: Project): Boolean = project.extensions.findByName("kotlin") != null

    fun explicitApi(project: Project): String? =
        (project.extensions.findByName("kotlin") as? KotlinBaseExtension)?.explicitApi?.name

    fun multiplatform(project: Project): MultiplatformModel? {
        val kotlin = project.extensions.findByName("kotlin") as? KotlinMultiplatformExtension ?: return null
        val wasmMain = kotlin.targets.findByName("wasmJs")?.compilations?.findByName("main")
        return MultiplatformModel(
            sourceSets = kotlin.sourceSets.names.sorted(),
            wasmClosure = wasmMain?.allKotlinSourceSets?.map { it.name }?.sorted(),
        )
    }
}
