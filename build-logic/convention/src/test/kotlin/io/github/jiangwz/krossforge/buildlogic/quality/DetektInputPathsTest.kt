package io.github.jiangwz.krossforge.buildlogic.quality

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

class DetektInputPathsTest {
    @Test
    fun collapsesModuleSourcesToSrcDirectoriesAndKeepsScripts() {
        val tempRoot = Files.createTempDirectory("krossforge-detekt-paths").toFile()
        try {
            val files = listOf(
                File(tempRoot, "products/terminal/app/src/commonMain/kotlin/TerminalApp.kt"),
                File(tempRoot, "products/terminal/app/src/commonTest/kotlin/TerminalStateTest.kt"),
                File(tempRoot, "foundation/core/logging/src/jvmMain/kotlin/Logger.kt"),
                File(tempRoot, "build-logic/convention/src/main/kotlin/Plugin.kt"),
                File(tempRoot, "products/terminal/app/build.gradle.kts"),
                File(tempRoot, "build.gradle.kts"),
                File(tempRoot, "settings.gradle.kts"),
            )

            assertEquals(
                listOf(
                    "build-logic/convention/src",
                    "build.gradle.kts",
                    "foundation/core/logging/src",
                    "products/terminal/app/build.gradle.kts",
                    "products/terminal/app/src",
                    "settings.gradle.kts",
                ),
                detektInputPaths(tempRoot, files),
            )
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun returnsEmptyListWhenNoFilesGiven() {
        val tempRoot = Files.createTempDirectory("krossforge-detekt-empty").toFile()
        try {
            assertEquals(emptyList(), detektInputPaths(tempRoot, emptyList()))
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
