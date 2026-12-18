package io.github.jiangwz.krossforge.buildlogic.architecture

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ArchitectureRulesTest {
    @Test
    fun repositoryLayoutPasses() {
        val result = evaluate(repositoryProjects())

        assertEquals(emptyList(), result.violations)
        assertEquals(11, result.moduleCount)
        assertEquals(15, result.dependencyCount)
    }

    @Test
    fun pathsMapToLayers() {
        val paths = repositoryProjects().map { it.path }.toSet()
        fun layer(path: String) =
            ModuleClassifier.classify(repositoryProjects().single { it.path == path }, paths).layer

        assertEquals(Layer.ROOT, layer(":"))
        assertEquals(Layer.CONTAINER, layer(":products:explorer"))
        assertEquals(Layer.FOUNDATION_CORE, layer(":foundation:core:logging"))
        assertEquals(Layer.FOUNDATION_CORE, layer(":foundation:core:preferences"))
        assertEquals(Layer.FOUNDATION_CORE, layer(":foundation:core:security"))
        assertEquals(Layer.FOUNDATION_PRESENTATION, layer(":foundation:presentation:appframe"))
        assertEquals(Layer.FOUNDATION_PRESENTATION, layer(":foundation:presentation:designsystem"))
        assertEquals(Layer.PRODUCT, layer(":products:showcase"))
        assertEquals(Layer.DOMAIN, layer(":products:explorer:domain"))
        assertEquals(Layer.DATA, layer(":products:explorer:data"))
        assertEquals(Layer.APP_CLIENT, layer(":apps:androidApp"))
    }

    @Test
    fun unclassifiedModulesAreRejected() {
        val result = evaluate(
            repositoryProjects() + projectModel(":tools:codegen") + projectModel(":products:explorer:domain:extra"),
        )

        assertEquals(
            listOf(
                ArchitectureRules.CLASSIFICATION to ":products:explorer:domain:extra",
                ArchitectureRules.CLASSIFICATION to ":tools:codegen",
            ),
            result.found(),
        )
    }

    @Test
    fun dependencyCycleIsReportedWithItsMembers() {
        val result = evaluate(
            repositoryProjects().adding(":foundation:core:logging", projectDependency(":products:showcase")),
        )

        assertEquals(
            listOf(
                ArchitectureRules.LAYER_DIRECTION to ":foundation:core:logging",
                ArchitectureRules.NO_CYCLES to ":foundation:core:logging",
            ),
            result.found(),
        )
        val cycleMessage = result.violations.first { it.rule == ArchitectureRules.NO_CYCLES }.message
        val expectedCycle = ":foundation:core:logging <-> :foundation:presentation:appframe <-> " +
            ":products:explorer:data <-> :products:showcase"
        assertTrue(expectedCycle in cycleMessage)
    }

    @Test
    fun layerDirectionRejectsUpwardSidewaysAndCrossDomainEdges() {
        val illegal = listOf(
            ":foundation:core:logging" to ":products:billing:domain",
            ":foundation:presentation:designsystem" to ":products:explorer:data",
            ":products:explorer:domain" to ":foundation:presentation:designsystem",
            ":products:explorer:data" to ":products:billing:domain",
            ":apps:androidApp" to ":apps:desktopApp",
            ":" to ":apps:androidApp",
            ":products:explorer" to ":foundation:core:logging",
        )
        for ((from, to) in illegal) {
            val projects = repositoryProjects() + projectModel(":products:billing:domain", multiplatform = commonOnly())
            val result = evaluate(projects.adding(from, projectDependency(to)))

            assertEquals(listOf(ArchitectureRules.LAYER_DIRECTION to from), result.found(), "$from -> $to")
        }
    }

    @Test
    fun domainMayOnlyDeclareAllowedLibrariesInProduction() {
        val result = evaluate(
            repositoryProjects().adding(
                ":products:explorer:domain",
                libraryDependency("org.jetbrains.kotlin", "kotlin-stdlib"),
                libraryDependency("org.jetbrains.kotlinx", "kotlinx-coroutines-core"),
                libraryDependency("org.jetbrains.kotlinx", "kotlinx-datetime", sourceSet = "commonMain"),
                libraryDependency("org.jetbrains.kotlinx", "kotlinx-serialization-json"),
                libraryDependency("io.ktor", "ktor-client-core"),
                libraryDependency("org.jetbrains.compose.runtime", "runtime"),
                libraryDependency("io.insert-koin", "koin-core"),
                libraryDependency("io.ktor", "ktor-client-mock", sourceSet = "commonTest"),
            ),
        )

        val purity = result.violations.filter { it.rule == ArchitectureRules.DOMAIN_PURITY }
        assertEquals(
            listOf(
                "io.insert-koin:koin-core",
                "io.ktor:ktor-client-core",
                "org.jetbrains.compose.runtime:runtime",
                "org.jetbrains.kotlinx:kotlinx-serialization-json",
            ),
            purity.map { it.message.substringAfter("声明了 ").removeSuffix("。") }.sorted(),
        )
        assertEquals(
            setOf(
                ArchitectureRules.DOMAIN_PURITY,
                ArchitectureRules.RESTRICTED_ARTIFACT,
                ArchitectureRules.UI_LIBRARY_SCOPE,
            ),
            result.violations.map { it.rule }.toSet(),
        )
    }

    @Test
    fun uiLibrariesStayInUiLayers() {
        val cases = listOf(
            ":products:explorer:data" to libraryDependency("org.jetbrains.compose.foundation", "foundation", "jvmMain"),
            ":products:explorer:data" to libraryDependency("io.coil-kt.coil3", "coil-compose"),
            ":products:explorer:data" to libraryDependency("org.jetbrains.androidx.navigation", "navigation-compose"),
            ":foundation:core:logging" to libraryDependency("org.jetbrains.compose.runtime", "runtime"),
            ":products:explorer:domain" to libraryDependency("androidx.compose.ui", "ui"),
            ":products:explorer:domain" to libraryDependency("io.coil-kt.coil3", "coil-compose"),
        )
        for ((path, dependency) in cases) {
            val result = evaluate(repositoryProjects().adding(path, dependency))

            assertTrue(
                result.violations.any { it.rule == ArchitectureRules.UI_LIBRARY_SCOPE && it.subject == path },
                "$path ${dependency.coordinate}",
            )
        }
    }

    @Test
    fun restrictedArtifactsAreRejectedOutsideTheirOwners() {
        val cases = listOf(
            Triple(":products:showcase", libraryDependency("co.touchlab", "kermit"), "Kermit"),
            Triple(":products:explorer:data", libraryDependency("co.touchlab", "kermit", "jvmMain"), "Kermit"),
            Triple(":products:showcase", libraryDependency("com.russhwolf", "multiplatform-settings"), "Multiplatform Settings"),
            Triple(":products:explorer:data", libraryDependency("com.russhwolf", "multiplatform-settings"), "Multiplatform Settings"),
            Triple(":products:explorer:data", libraryDependency("net.java.dev.jna", "jna", "jvmMain"), "JNA"),
            Triple(":products:showcase", libraryDependency("net.java.dev.jna", "jna"), "JNA"),
            Triple(":products:explorer:data", libraryDependency("io.ktor", "ktor-server-cio", "jvmMain"), "Ktor 服务端"),
            Triple(":products:showcase", libraryDependency("io.ktor", "ktor-client-core"), "Ktor 客户端"),
            Triple(":foundation:core:logging", libraryDependency("io.ktor", "ktor-client-core"), "Ktor 客户端"),
            Triple(":products:showcase", libraryDependency("app.cash.sqldelight", "runtime"), "SQLDelight"),
            Triple(":products:showcase", libraryDependency("org.xerial", "sqlite-jdbc"), "SQLite JDBC"),
            Triple(":foundation:core:logging", libraryDependency("io.insert-koin", "koin-core"), "Koin"),
            Triple(":foundation:core:security", libraryDependency("io.insert-koin", "koin-core"), "Koin"),
            Triple(":foundation:presentation:designsystem", libraryDependency("io.insert-koin", "koin-compose"), "Koin"),
        )
        for ((path, dependency, title) in cases) {
            val result = evaluate(repositoryProjects().adding(path, dependency))

            assertTrue(
                result.violations.any {
                    it.rule == ArchitectureRules.RESTRICTED_ARTIFACT && it.subject == path && title in it.message
                },
                "$title in $path",
            )
        }
    }

    @Test
    fun testSourceSetsAreExemptFromProductionLibraryRules() {
        val result = evaluate(
            repositoryProjects()
                .adding(":products:showcase", libraryDependency("co.touchlab", "kermit", "commonTest"))
                .adding(":products:explorer:domain", libraryDependency("io.ktor", "ktor-client-mock", "jvmTest"))
                .adding(
                    ":foundation:core:logging",
                    libraryDependency("org.jetbrains.compose.runtime", "runtime", "androidInstrumentedTest"),
                ),
        )

        assertEquals(emptyList(), result.violations)
        assertEquals(
            listOf("test", "commonTest", "jvmTest", "androidInstrumentedTest", "debugUnitTest").map(::isTestSourceSet),
            List(5) { true },
        )
        assertEquals(
            listOf("main", "dev", "commonMain", "jvmMain", "wasmJsMain").map(::isTestSourceSet),
            List(5) { false },
        )
    }

    @Test
    fun wasmClosureRejectsNonWebSourceSets() {
        val flagged = listOf(
            "nonWebMain", "jvmMain", "androidMain", "iosMain", "appleMain", "nativeMain", "desktopMain", "macosArm64Main",
        )
        for (name in flagged) {
            val result = evaluate(
                repositoryProjects().replacing(":products:explorer:data") {
                    it.copy(multiplatform = it.multiplatform!!.copy(wasmClosure = listOf("commonMain", "webMain", name)))
                },
            )

            assertTrue(
                result.violations.any { it.rule == ArchitectureRules.WASM_ISOLATION && "非 Web 的 $name" in it.message },
                name,
            )
        }
    }

    @Test
    fun wasmClosureRejectsLibrariesThatCannotRunInTheBrowser() {
        val incompatible = listOf(
            libraryDependency("io.ktor", "ktor-client-cio", "wasmJsMain"),
            libraryDependency("io.ktor", "ktor-client-okhttp", "webMain"),
            libraryDependency("io.ktor", "ktor-client-darwin", "wasmJsMain"),
            libraryDependency("io.ktor", "ktor-server-core", "commonMain"),
            libraryDependency("net.java.dev.jna", "jna", "wasmJsMain"),
            libraryDependency("org.xerial", "sqlite-jdbc", "wasmJsMain"),
            libraryDependency("app.cash.sqldelight", "android-driver", "wasmJsMain"),
            libraryDependency("app.cash.sqldelight", "native-driver", "wasmJsMain"),
            libraryDependency("app.cash.sqldelight", "sqlite-driver", "wasmJsMain"),
            libraryDependency("org.jetbrains.compose.desktop", "desktop-jvm", "wasmJsMain"),
        )
        for (dependency in incompatible) {
            val result = evaluate(repositoryProjects().adding(":products:explorer:data", dependency))

            assertTrue(
                result.violations.any { it.rule == ArchitectureRules.WASM_ISOLATION },
                "${dependency.sourceSet} ${dependency.coordinate}",
            )
        }

        val compatible = evaluate(
            repositoryProjects().adding(
                ":products:explorer:data",
                libraryDependency("io.ktor", "ktor-client-js", "wasmJsMain"),
                libraryDependency("app.cash.sqldelight", "runtime", "commonMain"),
            ),
        )
        assertEquals(emptyList(), compatible.violations)
    }

    @Test
    fun libraryLayersRequireStrictExplicitApi() {
        val libraries = listOf(
            ":foundation:core:logging",
            ":foundation:core:preferences",
            ":foundation:core:security",
            ":foundation:presentation:appframe",
            ":foundation:presentation:designsystem",
            ":products:explorer:domain",
            ":products:explorer:data",
        )
        for (path in libraries) {
            for (mode in listOf(null, "Disabled", "Warning")) {
                val result = evaluate(repositoryProjects().replacing(path) { it.copy(explicitApi = mode) })

                assertEquals(listOf(ArchitectureRules.EXPLICIT_API to path), result.found(), "$path $mode")
            }
        }
    }

    @Test
    fun emptyExtractionDoesNotPassSilently() {
        val withoutEdges = repositoryProjects().map {
            it.copy(dependencies = it.dependencies.filterNot { dep -> dep.isProject })
        }
        val withoutRoot = repositoryProjects().filterNot { it.path == ":" }
        val withoutCommonMain = repositoryProjects().replacing(":products:explorer:domain") {
            it.copy(multiplatform = it.multiplatform!!.copy(sourceSets = listOf("jvmMain")))
        }
        val wasmWithoutCommonMain = repositoryProjects().replacing(":products:explorer:domain") {
            it.copy(multiplatform = it.multiplatform!!.copy(wasmClosure = listOf("wasmJsMain")))
        }

        for (projects in listOf(withoutEdges, withoutRoot, withoutCommonMain, wasmWithoutCommonMain)) {
            assertEquals(listOf(ArchitectureRules.MODEL_SANITY to "model"), evaluate(projects).found())
        }
    }

    @Test
    fun reportDescribesEvidenceAndEveryViolation() {
        val passing = evaluate(repositoryProjects()).render()
        assertTrue("结果：通过" in passing)
        assertTrue(":products:explorer:data -> :products:explorer:domain  [commonMain/api]" in passing)
        assertTrue("Kermit  :foundation:core:logging（commonMain）" in passing)
        assertTrue("Multiplatform Settings  :foundation:core:preferences（commonMain）" in passing)
        assertTrue("JNA  :foundation:core:security（jvmMain）" in passing)

        val failing = evaluate(
            repositoryProjects().adding(":foundation:core:logging", projectDependency(":products:showcase", "commonMain")),
        ).render()
        assertFalse("结果：通过" in failing)
        assertTrue("[layer-direction] :foundation:core:logging" in failing)
    }

    @Test
    fun scopedProductAppAllowsOwnFamilyAndRejectsCrossProductEdges() {
        val withTerminal = repositoryProjects() + listOf(
            container(":products:terminal"),
            projectModel(
                ":products:terminal:domain",
                listOf(libraryDependency("org.jetbrains.kotlinx", "kotlinx-coroutines-core")),
                multiplatform = commonOnly(),
            ),
            projectModel(
                ":products:terminal:data",
                listOf(
                    projectDependency(":products:terminal:domain", scope = "api"),
                    projectDependency(":foundation:core:logging", scope = "api"),
                    projectDependency(":foundation:core:preferences", scope = "api"),
                    projectDependency(":foundation:core:security", scope = "api"),
                ),
                multiplatform = commonOnly(),
            ),
            projectModel(
                ":products:terminal:app",
                listOf(
                    projectDependency(":foundation:core:logging", scope = "api"),
                    projectDependency(":foundation:core:preferences", scope = "api"),
                    projectDependency(":foundation:core:security"),
                    projectDependency(":foundation:presentation:appframe", scope = "api"),
                    projectDependency(":foundation:presentation:designsystem"),
                    projectDependency(":products:terminal:domain", scope = "api"),
                    projectDependency(":products:terminal:data"),
                ),
                explicitApi = "Disabled",
                multiplatform = commonOnly(),
            ),
            projectModel(
                ":apps:terminalDesktopApp",
                listOf(projectDependency(":products:terminal:app", "main")),
                explicitApi = null,
            ),
        )
        val paths = withTerminal.map { it.path }.toSet()
        val appKind = ModuleClassifier.classify(withTerminal.single { it.path == ":products:terminal:app" }, paths)
        assertEquals(ModuleKind(Layer.PRODUCT, "terminal"), appKind)
        assertEquals(emptyList(), evaluate(withTerminal).violations)

        for (forbidden in listOf(":products:explorer:domain", ":products:explorer:data", ":products:showcase")) {
            val bad = evaluate(withTerminal.adding(":products:terminal:app", projectDependency(forbidden)))
            assertEquals(
                listOf(ArchitectureRules.LAYER_DIRECTION to ":products:terminal:app"),
                bad.found(),
                "跨产品依赖 $forbidden 应被拒绝",
            )
        }

        // 既有 :products:showcase 也只能消费 explorer 域，禁止反过来依赖 terminal 域。
        for (forbidden in listOf(":products:terminal:domain", ":products:terminal:data")) {
            val bad = evaluate(withTerminal.adding(":products:showcase", projectDependency(forbidden)))
            assertEquals(
                listOf(ArchitectureRules.LAYER_DIRECTION to ":products:showcase"),
                bad.found(),
                "Showcase 不得跨产品依赖 $forbidden",
            )
        }

        // 客户端宿主不得绕过装配层直连 Domain / Data。
        for (bypass in listOf(":products:explorer:domain", ":products:explorer:data", ":products:terminal:domain")) {
            val bad = evaluate(withTerminal.adding(":apps:androidApp", projectDependency(bypass, "main")))
            assertEquals(
                listOf(ArchitectureRules.LAYER_DIRECTION to ":apps:androidApp"),
                bad.found(),
                "客户端宿主不得直连 $bypass",
            )
        }

        // 单一客户端宿主只能依赖一个产品装配模块，禁止同时装入两套产品。
        val dualProductHost = evaluate(withTerminal.adding(":apps:androidApp", projectDependency(":products:terminal:app", "main")))
        assertEquals(
            listOf(ArchitectureRules.CLIENT_PRODUCT_ISOLATION to ":apps:androidApp"),
            dualProductHost.found(),
        )
    }

    private fun evaluate(projects: List<ProjectModel>) = ArchitectureRules.evaluate(ArchitectureModel(projects))

    private fun ArchitectureResult.found() = violations.map { it.rule to it.subject }

    private fun List<ProjectModel>.adding(path: String, vararg dependencies: DeclaredDependency) =
        replacing(path) { it.copy(dependencies = it.dependencies + dependencies) }

    private fun List<ProjectModel>.replacing(path: String, change: (ProjectModel) -> ProjectModel) =
        map { if (it.path == path) change(it) else it }
}

private fun projectModel(
    path: String,
    dependencies: List<DeclaredDependency> = emptyList(),
    hasKotlin: Boolean = true,
    explicitApi: String? = "Strict",
    multiplatform: MultiplatformModel? = null,
) = ProjectModel(path, hasKotlin, explicitApi, dependencies, multiplatform)

private fun container(path: String) = projectModel(path, hasKotlin = false, explicitApi = null)

private fun projectDependency(path: String, sourceSet: String = "commonMain", scope: String = "implementation") =
    DeclaredDependency(sourceSet, scope, path, null, path.substringAfterLast(':'))

private fun libraryDependency(
    group: String,
    name: String,
    sourceSet: String = "commonMain",
    scope: String = "implementation",
) = DeclaredDependency(sourceSet, scope, null, group, name)

private fun commonOnly() = MultiplatformModel(
    sourceSets = listOf("commonMain"),
    wasmClosure = listOf("commonMain", "wasmJsMain", "webMain"),
)

/** 与真实仓库同构的 11 个模块；其余测试在此基础上增减依赖，因此它必须零违规。 */
private fun repositoryProjects(): List<ProjectModel> = listOf(
    container(":"),
    container(":apps"),
    container(":foundation"),
    container(":foundation:core"),
    container(":foundation:presentation"),
    container(":products"),
    container(":products:explorer"),
    projectModel(
        ":foundation:core:logging",
        listOf(libraryDependency("co.touchlab", "kermit")),
        multiplatform = commonOnly(),
    ),
    projectModel(
        ":foundation:core:preferences",
        listOf(libraryDependency("com.russhwolf", "multiplatform-settings")),
        multiplatform = commonOnly(),
    ),
    projectModel(
        ":foundation:core:security",
        listOf(
            libraryDependency("org.jetbrains.kotlinx", "kotlinx-coroutines-core"),
            libraryDependency("net.java.dev.jna", "jna", "jvmMain"),
        ),
        multiplatform = MultiplatformModel(
            sourceSets = listOf("commonMain", "jvmMain", "nonWebMain", "wasmJsMain", "webMain"),
            wasmClosure = listOf("commonMain", "wasmJsMain", "webMain"),
        ),
    ),
    projectModel(
        ":foundation:presentation:appframe",
        listOf(
            projectDependency(":foundation:core:logging", scope = "api"),
            libraryDependency("org.jetbrains.compose.runtime", "runtime"),
        ),
        multiplatform = commonOnly(),
    ),
    projectModel(
        ":foundation:presentation:designsystem",
        listOf(libraryDependency("org.jetbrains.compose.foundation", "foundation")),
        multiplatform = commonOnly(),
    ),
    projectModel(
        ":products:explorer:domain",
        listOf(
            libraryDependency("org.jetbrains.kotlinx", "kotlinx-coroutines-core"),
            libraryDependency("org.jetbrains.kotlinx", "kotlinx-datetime"),
        ),
        multiplatform = commonOnly(),
    ),
    projectModel(
        ":products:explorer:data",
        listOf(
            projectDependency(":products:explorer:domain", scope = "api"),
            projectDependency(":foundation:core:logging", scope = "api"),
            projectDependency(":foundation:core:preferences", scope = "api"),
            projectDependency(":foundation:core:security", scope = "api"),
            libraryDependency("io.ktor", "ktor-client-core"),
            libraryDependency("io.ktor", "ktor-client-js", "wasmJsMain"),
            libraryDependency("io.ktor", "ktor-client-cio", "jvmMain"),
            libraryDependency("io.insert-koin", "koin-core", scope = "api"),
            libraryDependency("app.cash.sqldelight", "runtime"),
            libraryDependency("app.cash.sqldelight", "sqlite-driver", "jvmMain"),
            libraryDependency("org.xerial", "sqlite-jdbc", "jvmMain"),
            libraryDependency("io.ktor", "ktor-client-mock", "commonTest"),
        ),
        multiplatform = MultiplatformModel(
            sourceSets = listOf("commonMain", "jvmMain", "nonWebMain", "wasmJsMain", "webMain"),
            wasmClosure = listOf("commonMain", "wasmJsMain", "webMain"),
        ),
    ),
    projectModel(
        ":products:showcase",
        listOf(
            projectDependency(":foundation:core:logging", scope = "api"),
            projectDependency(":foundation:core:preferences", scope = "api"),
            projectDependency(":foundation:core:security"),
            projectDependency(":foundation:presentation:appframe", scope = "api"),
            projectDependency(":foundation:presentation:designsystem"),
            projectDependency(":products:explorer:domain", scope = "api"),
            projectDependency(":products:explorer:data"),
            libraryDependency("org.jetbrains.compose.runtime", "runtime"),
            libraryDependency("org.jetbrains.androidx.navigation", "navigation-compose", scope = "api"),
            libraryDependency("io.coil-kt.coil3", "coil-compose"),
            libraryDependency("io.coil-kt.coil3", "coil-network-ktor3"),
            libraryDependency("io.insert-koin", "koin-compose"),
        ),
        explicitApi = "Disabled",
        multiplatform = commonOnly(),
    ),
    projectModel(
        ":apps:androidApp",
        listOf(
            projectDependency(":products:showcase", "main"),
            libraryDependency("androidx.activity", "activity-compose", "main"),
        ),
        explicitApi = null,
    ),
    projectModel(":apps:desktopApp", listOf(projectDependency(":products:showcase", "main")), explicitApi = null),
    projectModel(
        ":apps:webApp",
        listOf(projectDependency(":products:showcase", "wasmJsMain")),
        explicitApi = null,
        multiplatform = commonOnly(),
    ),
)
