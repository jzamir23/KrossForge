import io.github.jiangwz.krossforge.buildlogic.protectSkikoWasmCalls
import org.jetbrains.compose.web.tasks.UnpackSkikoWasmRuntimeTask
import org.jetbrains.kotlin.gradle.targets.js.webpack.KotlinWebpack

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.kmp.library) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.sqldelight) apply false
    id("krossforge.architecture")
    id("krossforge.quality")
}

configure(listOf(project(":apps:webApp"), project(":apps:terminalWebApp"), project(":apps:workbenchWebApp"))) {
    val productionConfig = rootProject.file("config/webpack.config.d")
    tasks.withType<KotlinWebpack>().configureEach {
        if (name == "wasmJsBrowserProductionWebpack") {
            // 共享目录不在各宿主默认输入内，配置变化时也要重新打包。
            inputs.dir(productionConfig).withPathSensitivity(PathSensitivity.RELATIVE)
            webpackConfigApplier {
                configDirectory = productionConfig
                devtool = null // 生产分发不携带含源码的 JS 映射，开发构建仍可调试。
            }
        }
    }

    // 仅处理 Web 宿主解包后的副本，不修改依赖缓存或其他平台的 Skiko。
    tasks.withType<UnpackSkikoWasmRuntimeTask>().configureEach {
        val module = outputDir.file("skiko.mjs")
        doLast {
            val file = module.get().asFile
            file.writeText(protectSkikoWasmCalls(file.readText()))
        }
    }
}

// 检查器单元测试与 Foundation ABI 黄金基线均须纳入质量门禁。
tasks.named("qualityCheck") {
    dependsOn(gradle.includedBuild("build-logic").task(":convention:test"))
}

subprojects {
    if (path.startsWith(":foundation:")) {
        pluginManager.withPlugin("krossforge.kmp.library") {
            rootProject.tasks.named("qualityCheck") {
                dependsOn(tasks.named("checkKotlinAbi"))
            }
        }
    }
}

allprojects {
    // Gradle 解析依赖和 Wasm KLib 的默认标识都使用 group:name，同名的产品子模块按领域区分。
    val baseGroup = "io.github.jiangwz.krossforge"
    val parentPath = path.substringBeforeLast(':')
    group = if (parentPath.startsWith(":products:")) baseGroup + parentPath.replace(':', '.') else baseGroup
    version = rootProject.libs.versions.krossforge.get()
}
