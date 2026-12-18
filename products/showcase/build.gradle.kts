import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode

plugins {
    id("krossforge.kmp.compose")
    alias(libs.plugins.kotlin.serialization)
}

val generateShowcaseVersion = tasks.register("generateShowcaseVersion") {
    val version = libs.versions.krossforge.get()
    val outputDirectory = layout.buildDirectory.dir("generated/showcaseVersion/commonMain/kotlin")
    inputs.property("version", version)
    outputs.dir(outputDirectory)
    doLast {
        val source = outputDirectory.get().file("ShowcaseVersion.kt").asFile
        source.parentFile.mkdirs()
        source.writeText(
            """
            package io.github.jiangwz.krossforge.showcase

            internal const val ShowcaseVersion = "$version"
            """.trimIndent() + "\n",
        )
    }
}

kotlin {
    // 产品装配层沿用此前未启用显式 API 的状态；约定插件默认开启。
    explicitApi = ExplicitApiMode.Disabled
    android {
        namespace = "io.github.jiangwz.krossforge.showcase"
        androidResources {
            enable = true
        }
    }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "KrossForgeShared"
            isStatic = true
            binaryOption("bundleId", "io.github.jiangwz.krossforge.shared")
            linkerOpts("-lsqlite3")
        }
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(generateShowcaseVersion)
        }
        commonMain.dependencies {
            api(project(":foundation:core:logging"))
            api(project(":foundation:core:preferences"))
            implementation(project(":foundation:core:security"))
            api(project(":foundation:presentation:appframe"))
            implementation(project(":foundation:presentation:designsystem"))
            api(project(":products:explorer:domain"))
            implementation(project(":products:explorer:data"))
            implementation(libs.kotlinx.coroutines.core)
            api(libs.compose.runtime)
            api(libs.compose.ui)
            implementation(libs.compose.runtime.saveable)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.components.resources)
            api(libs.jetbrains.navigation.compose)
            implementation(libs.jetbrains.lifecycle.viewmodel.compose)
            implementation(libs.jetbrains.lifecycle.runtime.compose)
            implementation(libs.koin.core)
            implementation(libs.koin.compose)
            implementation(libs.koin.compose.viewmodel)
            implementation(libs.coil.compose)
            implementation(libs.coil.network.ktor3)
        }
        jvmMain.dependencies {
            implementation(libs.kotlinx.coroutines.swing)
        }
        jvmTest.dependencies {
            // Compose Resources 的桌面环境检测会读取 Skiko 系统主题，需要当前宿主的原生运行时。
            implementation(compose.desktop.currentOs)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

compose.resources {
    packageOfResClass = "io.github.jiangwz.krossforge.showcase.resources"
}
