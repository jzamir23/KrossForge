package io.github.jiangwz.krossforge.buildlogic

import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType

/** 主构建共享的版本目录（gradle/libs.versions.toml）。 */
internal val Project.libs: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

internal fun VersionCatalog.versionOf(alias: String): String =
    findVersion(alias)
        .orElseThrow { IllegalStateException("版本目录缺少 versions.$alias") }
        .requiredVersion
