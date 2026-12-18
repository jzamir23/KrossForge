import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    `kotlin-dsl`
}

group = "io.github.jiangwz.krossforge.buildlogic"

// build-logic 由 Gradle 守护进程（JDK 21）编译并加载，字节码保持与应用模块一致的 17。
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // 仅用于编译期类型。运行期类由根项目声明的插件（apply false）统一加载，
    // 避免同一插件被多个类加载器重复加载。
    compileOnly(libs.kotlin.gradle.plugin)
    compileOnly(libs.android.gradle.plugin)

    testImplementation(libs.junit)
    testImplementation(kotlin("test-junit"))
    // ProjectBuilder 测试会真实应用 Kotlin 插件来核对取数所依赖的 KGP API。
    testImplementation(libs.kotlin.gradle.plugin)
}

gradlePlugin {
    plugins {
        register("kmpLibrary") {
            id = "krossforge.kmp.library"
            implementationClass = "io.github.jiangwz.krossforge.buildlogic.KmpLibraryConventionPlugin"
        }
        register("kmpCompose") {
            id = "krossforge.kmp.compose"
            implementationClass = "io.github.jiangwz.krossforge.buildlogic.KmpComposeConventionPlugin"
        }
        register("jvm") {
            id = "krossforge.jvm"
            implementationClass = "io.github.jiangwz.krossforge.buildlogic.JvmConventionPlugin"
        }
        register("architecture") {
            id = "krossforge.architecture"
            implementationClass =
                "io.github.jiangwz.krossforge.buildlogic.architecture.ArchitectureConventionPlugin"
        }
        register("quality") {
            id = "krossforge.quality"
            implementationClass =
                "io.github.jiangwz.krossforge.buildlogic.quality.QualityConventionPlugin"
        }
    }
}
