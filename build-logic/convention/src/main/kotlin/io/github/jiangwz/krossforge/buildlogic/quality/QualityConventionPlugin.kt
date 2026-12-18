package io.github.jiangwz.krossforge.buildlogic.quality

import io.github.jiangwz.krossforge.buildlogic.architecture.CheckArchitectureTask
import io.github.jiangwz.krossforge.buildlogic.libs
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.file.ConfigurableFileTree
import org.gradle.api.file.FileCollection
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.JavaExec
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskProvider
import org.gradle.kotlin.dsl.register
import org.gradle.language.base.plugins.LifecycleBasePlugin
import org.gradle.process.CommandLineArgumentProvider
import java.io.File

/**
 * 根项目插件：以 CLI fat jar 运行 ktlint 与 Detekt，并汇总为 `qualityCheck`。
 *
 * 不使用二者的 Gradle 插件：Detekt 2.0 的 Gradle 插件仍为 Alpha，对 KMP + AGP 9 的适配没有保证；
 * CLI 在独立 JVM 中以 light 模式只做语法级分析，不依赖各 target 的编译类路径。
 * 规则取舍、基线维护与升级方式见 docs/guides/static-analysis.md。
 */
class QualityConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        require(target == target.rootProject) { "krossforge.quality 只能应用于根项目" }
        target.pluginManager.apply("lifecycle-base")

        val ktlintCli = target.toolClasspath("ktlintCli", "ktlint-cli")
        val detektCli = target.toolClasspath("detektCli", "detekt-cli")

        val ktlintCheck = target.registerKtlint("ktlintCheck", ktlintCli, format = false)
        target.registerKtlint("ktlintFormat", ktlintCli, format = true)
        val detekt = target.registerDetekt("detekt", detektCli, createBaseline = false)
        target.registerDetekt("detektBaseline", detektCli, createBaseline = true)

        val strings = target.fileTree("products") {
            include("**/src/commonMain/composeResources/values/*.xml")
            ExcludedDirectories.forEach { exclude("**/$it/**") }
        }
        val localizedStrings = target.tasks.register<CheckLocalizedStringsTask>("checkLocalizedStrings") {
            group = LifecycleBasePlugin.VERIFICATION_GROUP
            description = "逐产品核对英、中、日文案键及格式占位符。"
            resourcesXml.from(strings)
        }
        val qualityCheck = target.tasks.register("qualityCheck") {
            group = LifecycleBasePlugin.VERIFICATION_GROUP
            description = "汇总架构边界、三语文案、Foundation ABI、ktlint 与 Detekt 检查，不运行各平台的单元测试。"
            dependsOn(ktlintCheck, detekt, localizedStrings)
            // 按类型引用，架构检查插件是否应用都不影响本插件。
            dependsOn(target.tasks.withType(CheckArchitectureTask::class.java))
        }
        target.tasks.named("check") { dependsOn(qualityCheck) }
    }
}

/** 不参与检查的目录：构建输出、工具缓存、依赖目录及 IDE / Xcode 本地状态。 */
private val ExcludedDirectories = listOf(
    "build", ".gradle", ".kotlin", ".idea", "kotlin-js-store", "node_modules", "xcuserdata",
)

private const val KtlintMainClass = "com.pinterest.ktlint.Main"
private const val DetektMainClass = "dev.detekt.cli.Main"
private const val KtlintReports = "build/reports/ktlint"
private const val DetektReports = "build/reports/detekt"
private const val DetektConfig = "config/detekt/detekt.yml"
private const val DetektBaseline = "config/detekt/baseline.xml"

/** CLI 退出码非 0 时，在已打印的发现之后补充可执行的处理提示。 */
private fun JavaExec.failWithHint(hint: String) {
    isIgnoreExitValue = true
    doLast {
        val exitCode = executionResult.get().exitValue
        if (exitCode != 0) throw GradleException("$name 失败（退出码 $exitCode）。$hint")
    }
}

/** 解析 fat jar（classifier `all`）。坐标取自版本目录，版本只在 libs.versions.toml 维护一处。 */
private fun Project.toolClasspath(configurationName: String, libraryAlias: String): Configuration {
    val library = libs.findLibrary(libraryAlias)
        .orElseThrow { IllegalStateException("版本目录缺少 libraries.$libraryAlias") }
        .get()
    val configuration = configurations.create(configurationName) {
        description = "$libraryAlias 的可执行 fat jar（classifier=all）。"
        isCanBeConsumed = false
        isCanBeResolved = true
        // fat jar 已自带全部依赖，关闭传递解析以避免重复引入。
        isTransitive = false
    }
    val notation = with(library) { "${module.group}:${module.name}:${versionConstraint.requiredVersion}:all" }
    dependencies.add(configuration.name, notation)
    return configuration
}

/** 仓库内所有 Kotlin 源码与脚本；任务以此作为输入，保证未改动时可 UP-TO-DATE。 */
private fun Project.sourceTree(vararg extraIncludes: String): ConfigurableFileTree =
    fileTree(rootDir) {
        include("**/*.kt", "**/*.kts", *extraIncludes)
        ExcludedDirectories.forEach { exclude("**/$it/**") }
    }

private fun Project.registerKtlint(name: String, cli: Configuration, format: Boolean): TaskProvider<JavaExec> =
    tasks.register<JavaExec>(name) {
        classpath = cli
        mainClass.set(KtlintMainClass)
        workingDir = rootDir
        args("--relative")
        if (format) {
            group = "formatting"
            description = "ktlint 自动修正可修复的格式问题；直接改写源码，运行后请检查 git diff。"
            args("-F")
        } else {
            group = LifecycleBasePlugin.VERIFICATION_GROUP
            description = "ktlint 检查导入、空行与冗余语法等格式问题（规则见 .editorconfig）。"
            args("--reporter=plain", "--reporter=checkstyle,output=$KtlintReports/ktlint.xml")
            inputs.files(sourceTree("**/.editorconfig"))
                .withPropertyName("sources")
                .withPathSensitivity(PathSensitivity.RELATIVE)
            outputs.dir(layout.projectDirectory.dir(KtlintReports)).withPropertyName("reports")
        }
        args("**/*.kt", "**/*.kts")
        args(ExcludedDirectories.map { "!**/$it/**" })
        failWithHint(
            if (format) "ktlint 无法完成格式化，见上方输出。" else "可运行 ./gradlew ktlintFormat 自动修正可修复的发现。",
        )
    }

private fun Project.registerDetekt(name: String, cli: Configuration, createBaseline: Boolean): TaskProvider<JavaExec> {
    val rootDirectory = rootDir
    val inputFiles = sourceTree()
    return tasks.register<JavaExec>(name) {
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        classpath = cli
        mainClass.set(DetektMainClass)
        workingDir = rootDirectory
        // 仅向 Detekt 传入源码根目录与独立脚本，避免并发编译期间扫描 build/ 下临时字节码产生竞态异常。
        argumentProviders.add(DetektInputProvider(rootDirectory, inputFiles))
        // light 模式只做语法级分析，部分需要类型解析的规则不会运行；这样不依赖任何 target 的编译类路径。
        args("--analysis-mode", "light", "--build-upon-default-config", "--parallel", "--base-path", ".")
        args("-c", DetektConfig, "-b", DetektBaseline)
        args("--excludes", ExcludedDirectories.joinToString(",") { "**/$it/**" })
        if (createBaseline) {
            description = "把当前 Detekt 发现冻结为 $DetektBaseline；只应在评审认可后运行。"
            args("-cb")
            // 基线是维护动作，每次都要实际执行。
            outputs.upToDateWhen { false }
            failWithHint("Detekt 无法生成基线，见上方输出。")
        } else {
            description = "Detekt 静态分析（light 模式）；基线内的既有发现不再报告，新增发现会失败。"
            for ((format, extension) in listOf("html" to "html", "checkstyle" to "xml", "sarif" to "sarif")) {
                args("-r", "$format:$DetektReports/detekt.$extension")
            }
            inputs.files(inputFiles)
                .withPropertyName("sources")
                .withPathSensitivity(PathSensitivity.RELATIVE)
            inputs.files(DetektConfig, DetektBaseline)
                .withPropertyName("configuration")
                .withPathSensitivity(PathSensitivity.RELATIVE)
            outputs.dir(layout.projectDirectory.dir(DetektReports)).withPropertyName("reports")
            failWithHint(
                "请修复新增发现；确需冻结既有问题时运行 ./gradlew detektBaseline，并在评审中说明原因。",
            )
        }
    }
}

private class DetektInputProvider(
    @get:Internal val rootDirectory: File,
    @get:Internal val sources: FileCollection,
) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> {
        val paths = detektInputPaths(rootDirectory, sources.files)
        return if (paths.isEmpty()) emptyList() else listOf("-i", paths.joinToString(File.pathSeparator))
    }
}

/** 将源树文件规约至所属 `src` 目录或脚本本身，去重排序后传给 `detekt -i`。 */
internal fun detektInputPaths(rootDirectory: File, files: Collection<File>): List<String> {
    val base = rootDirectory.canonicalFile.toPath()
    return files.asSequence()
        .map { file ->
            val target = file.canonicalFile.toPath()
            if (target.startsWith(base)) base.relativize(target).joinToString("/") else file.invariantSeparatorsPath
        }
        .filter { it.isNotEmpty() }
        .map { relative ->
            val segments = relative.split('/')
            val srcIndex = segments.indexOf("src")
            if (srcIndex >= 0) segments.subList(0, srcIndex + 1).joinToString("/") else relative
        }
        .distinct()
        .sorted()
        .toList()
}
