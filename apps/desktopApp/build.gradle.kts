import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("krossforge.jvm")
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

dependencies {
    implementation(project(":products:showcase"))
    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutines.swing)
}

compose.desktop {
    application {
        mainClass = "io.github.jiangwz.krossforge.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            // 裁剪后的 jlink 运行时默认不含 SQLDelight JDBC、Preferences 与 ECDHE TLS 模块，需显式打包。
            modules(
                "java.instrument",
                "java.management",
                "java.prefs",
                "java.sql",
                "jdk.crypto.ec",
                "jdk.unsupported",
            )
            packageName = "KrossForge"
            packageVersion = libs.versions.krossforge.get()
            description = "KrossForge Showcase — Kotlin Multiplatform Foundation"
            vendor = "KrossForge contributors"
            macOS {
                bundleID = "io.github.jiangwz.krossforge.showcase"
                packageVersion = libs.versions.macosPackage.get()
                iconFile.set(project.file("icons/krossforge.icns"))
            }
            windows {
                menuGroup = "KrossForge"
                shortcut = true
                iconFile.set(project.file("icons/krossforge.ico"))
            }
            linux {
                iconFile.set(project.file("src/main/resources/icons/krossforge.png"))
            }
        }
    }
}
