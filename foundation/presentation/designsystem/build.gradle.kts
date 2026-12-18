plugins {
    id("krossforge.kmp.compose")
}

kotlin {
    android {
        namespace = "io.github.jiangwz.krossforge.presentation.designsystem"
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.compose.runtime)
            api(libs.compose.ui)
            api(libs.compose.foundation)
            api(libs.compose.material3)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}
