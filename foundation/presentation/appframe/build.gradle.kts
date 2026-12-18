plugins {
    id("krossforge.kmp.compose")
}

kotlin {
    android {
        namespace = "io.github.jiangwz.krossforge.presentation.appframe"
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":foundation:core:logging"))
            api(libs.compose.runtime)
            api(libs.compose.ui)
            api(libs.compose.components.resources)
            implementation(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}
