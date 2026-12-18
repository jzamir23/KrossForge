import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode

plugins {
    id("krossforge.kmp.compose")
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    explicitApi = ExplicitApiMode.Disabled
    android {
        namespace = "io.github.jiangwz.krossforge.terminal.app"
        androidResources {
            enable = true
        }
    }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "KrossForgeTerminalShared"
            isStatic = true
            binaryOption("bundleId", "io.github.jiangwz.krossforge.terminal.shared")
            linkerOpts("-lsqlite3")
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":foundation:core:logging"))
            api(project(":foundation:presentation:appframe"))
            implementation(project(":foundation:presentation:designsystem"))
            implementation(project(":products:terminal:domain"))
            implementation(project(":products:terminal:data"))
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.datetime)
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
    packageOfResClass = "io.github.jiangwz.krossforge.terminal.app.resources"
}
