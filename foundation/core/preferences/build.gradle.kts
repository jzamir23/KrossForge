plugins {
    id("krossforge.kmp.library")
}

kotlin {
    android {
        namespace = "io.github.jiangwz.krossforge.core.preferences"
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.multiplatform.settings)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.multiplatform.settings.test)
        }
    }
}
