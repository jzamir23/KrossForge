pluginManagement {
    // Convention Plugins 与架构/质量检查集中在 build-logic。
    includeBuild("build-logic")
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    // Kotlin 的 Node/Yarn 配置会临时添加项目仓库。优先使用此处集中声明的仓库，
    // 其中也包括受限的工具分发仓库。
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        ivy {
            name = "Node.js distributions"
            url = uri("https://nodejs.org/dist")
            patternLayout {
                artifact("v[revision]/[artifact](-v[revision]-[classifier]).[ext]")
            }
            metadataSources { artifact() }
            content { includeModule("org.nodejs", "node") }
        }
        ivy {
            name = "Yarn distributions"
            url = uri("https://github.com/yarnpkg/yarn/releases/download")
            patternLayout {
                artifact("v[revision]/[artifact](-v[revision]).[ext]")
            }
            metadataSources { artifact() }
            content { includeModule("com.yarnpkg", "yarn") }
        }
        ivy {
            name = "Binaryen distributions"
            url = uri("https://github.com/WebAssembly/binaryen/releases/download")
            patternLayout {
                artifact("version_[revision]/binaryen-version_[revision]-[classifier].[ext]")
            }
            metadataSources { artifact() }
            content { includeModule("com.github.webassembly", "binaryen") }
        }
    }
}

rootProject.name = "KrossForge"
include(
    ":apps:androidApp",
    ":apps:desktopApp",
    ":apps:webApp",
    ":apps:terminalAndroidApp",
    ":apps:terminalDesktopApp",
    ":apps:terminalWebApp",
    ":apps:workbenchAndroidApp",
    ":apps:workbenchDesktopApp",
    ":apps:workbenchWebApp",
    ":foundation:core:logging",
    ":foundation:core:preferences",
    ":foundation:core:security",
    ":foundation:presentation:appframe",
    ":foundation:presentation:designsystem",
    ":products:explorer:domain",
    ":products:explorer:data",
    ":products:showcase",
    ":products:terminal:app",
    ":products:terminal:domain",
    ":products:terminal:data",
    ":products:workbench:domain",
    ":products:workbench:app",
    ":products:workbench:data",
)
