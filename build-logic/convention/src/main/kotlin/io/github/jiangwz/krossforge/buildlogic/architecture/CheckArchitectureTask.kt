package io.github.jiangwz.krossforge.buildlogic.architecture

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

@DisableCachingByDefault(because = "检查开销很小，且结论必须基于当前的项目结构")
abstract class CheckArchitectureTask : DefaultTask() {
    @get:Input
    abstract val model: Property<ArchitectureModel>

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val result = ArchitectureRules.evaluate(model.get())
        val reportFile = report.get().asFile
        reportFile.parentFile.mkdirs()
        reportFile.writeText(result.render())

        if (result.violations.isNotEmpty()) {
            val details = result.violations.joinToString("\n") { "  [${it.rule}] ${it.subject}：${it.message}" }
            throw GradleException("架构检查发现 ${result.violations.size} 项违规（报告：${reportFile.path}）：\n$details")
        }
        logger.lifecycle(
            "架构检查通过：模块 ${result.moduleCount} 个，项目依赖 ${result.dependencyCount} 条，" +
                "wasmJs 闭包 ${result.wasmClosures.size} 个。",
        )
    }
}
