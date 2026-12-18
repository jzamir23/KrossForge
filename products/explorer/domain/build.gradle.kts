plugins {
    id("krossforge.kmp.library")
}

kotlin {
    android {
        namespace = "io.github.jiangwz.krossforge.explorer.domain"
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.datetime)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
