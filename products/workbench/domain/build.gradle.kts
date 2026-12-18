plugins {
    id("krossforge.kmp.library")
}

kotlin {
    android {
        namespace = "io.github.jiangwz.krossforge.workbench.domain"
    }
    sourceSets {
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}
