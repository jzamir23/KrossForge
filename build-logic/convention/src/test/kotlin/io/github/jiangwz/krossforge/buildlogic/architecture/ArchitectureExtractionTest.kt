package io.github.jiangwz.krossforge.buildlogic.architecture

import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArchitectureExtractionTest {
    @Test
    fun bucketNamesMapToSourceSetAndScope() {
        val expected = mapOf(
            "implementation" to ("main" to "implementation"),
            "api" to ("main" to "api"),
            "compileOnly" to ("main" to "compileOnly"),
            "runtimeOnly" to ("main" to "runtimeOnly"),
            "compileOnlyApi" to ("main" to "api"),
            "testImplementation" to ("test" to "implementation"),
            "commonMainApi" to ("commonMain" to "api"),
            "androidMainCompileOnly" to ("androidMain" to "compileOnly"),
            "wasmJsMainImplementation" to ("wasmJsMain" to "implementation"),
            "jvmTestRuntimeOnly" to ("jvmTest" to "runtimeOnly"),
            "debugAndroidTestImplementation" to ("debugAndroidTest" to "implementation"),
        )
        for ((name, parsed) in expected) {
            assertEquals(parsed, ArchitectureModelExtractor.parseBucketName(name), name)
        }

        val notDeclarations = listOf(
            "jvmMainCompilationImplementation",
            "jvmTestCompilationRuntimeOnly",
            "runtimeClasspath",
            "kotlinCompilerPluginClasspath",
            "lintChecks",
        )
        for (name in notDeclarations) {
            assertNull(ArchitectureModelExtractor.parseBucketName(name), name)
        }
    }

    @Test
    fun extractorReadsProjectAndExternalDependencies() {
        val root = rootProject()
        val logging = root.javaModule("foundation", "core", "logging")
        val showcase = root.javaModule("products", "showcase")
        showcase.dependencies.add("api", logging)
        showcase.dependencies.add("implementation", "org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
        showcase.dependencies.add("testImplementation", "junit:junit:4.13.2")
        // 文件依赖没有坐标，不属于架构关心的对象。
        showcase.dependencies.add("implementation", showcase.files("local.jar"))

        val extracted = ArchitectureModelExtractor.extract(root).projects.associateBy { it.path }

        assertEquals(
            listOf(
                DeclaredDependency("main", "api", ":foundation:core:logging", null, "logging"),
                DeclaredDependency("main", "implementation", null, "org.jetbrains.kotlinx", "kotlinx-coroutines-core"),
                DeclaredDependency("test", "implementation", null, "junit", "junit"),
            ),
            extracted.getValue(":products:showcase").dependencies,
        )
        assertEquals(
            listOf(":", ":foundation", ":foundation:core", ":foundation:core:logging", ":products", ":products:showcase"),
            extracted.keys.toList(),
        )
        assertFalse(extracted.getValue(":products:showcase").hasKotlin)
    }

    @Test
    fun extractorReadsKotlinExtensionFacts() {
        val root = rootProject()
        val jvm = root.child("jvmModule")
        jvm.pluginManager.apply("org.jetbrains.kotlin.jvm")
        jvm.extensions.getByType(KotlinJvmProjectExtension::class.java).explicitApi()

        val multiplatform = root.child("kmpModule")
        multiplatform.pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        multiplatform.extensions.getByType(KotlinMultiplatformExtension::class.java).jvm()

        val extracted = ArchitectureModelExtractor.extract(root).projects.associateBy { it.path }

        assertTrue(extracted.getValue(":jvmModule").hasKotlin)
        assertEquals("Strict", extracted.getValue(":jvmModule").explicitApi)
        assertNull(extracted.getValue(":jvmModule").multiplatform)
        val kmp = assertNotNull(extracted.getValue(":kmpModule").multiplatform)
        assertTrue("commonMain" in kmp.sourceSets)
        // 没有 wasmJs 目标时不得编造闭包，否则 Wasm 规则会对不存在的目标空转。
        assertNull(kmp.wasmClosure)
    }

    @Test
    fun checkTaskFailsWhenFoundationDependsOnProduct() {
        val root = rootProject()
        val logging = root.javaModule("foundation", "core", "logging")
        val showcase = root.javaModule("products", "showcase")
        root.pluginManager.apply(ArchitectureConventionPlugin::class.java)
        logging.dependencies.add("implementation", showcase)

        val failure = assertFailsWith<GradleException> { checkTask(root).check() }

        assertTrue("[layer-direction] :foundation:core:logging" in failure.message.orEmpty())
        assertTrue("1 项违规" in reportOf(root).readText())
    }

    @Test
    fun checkTaskPassesAndIsWiredIntoCheck() {
        val root = rootProject()
        val logging = root.javaModule("foundation", "core", "logging")
        val showcase = root.javaModule("products", "showcase")
        root.pluginManager.apply(ArchitectureConventionPlugin::class.java)
        showcase.dependencies.add("api", logging)

        checkTask(root).check()

        assertTrue("结果：通过" in reportOf(root).readText())
        val checkDependencies = root.tasks.getByName("check").taskDependencies.getDependencies(null).map { it.name }
        assertTrue("checkArchitecture" in checkDependencies)
    }

    @Test
    fun pluginOnlyAppliesToRootProject() {
        val root = rootProject()
        val child = root.javaModule("products", "showcase")

        val failure = assertFailsWith<Exception> { child.pluginManager.apply(ArchitectureConventionPlugin::class.java) }

        assertTrue(generateSequence<Throwable>(failure) { it.cause }.any { it is IllegalArgumentException })
    }

    private fun rootProject(): Project = ProjectBuilder.builder().withName("krossforge").build()

    private fun Project.child(name: String): Project =
        findProject(name) ?: ProjectBuilder.builder().withName(name).withParent(this).build()

    private fun Project.javaModule(vararg names: String): Project =
        names.fold(this) { parent, name -> parent.child(name) }.also { it.pluginManager.apply("java-library") }

    private fun checkTask(root: Project) = root.tasks.getByName("checkArchitecture") as CheckArchitectureTask

    private fun reportOf(root: Project) =
        root.layout.buildDirectory.file("reports/architecture/architecture-report.txt").get().asFile
}
