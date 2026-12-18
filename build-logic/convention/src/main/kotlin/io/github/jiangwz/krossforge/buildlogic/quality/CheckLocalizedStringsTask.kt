package io.github.jiangwz.krossforge.buildlogic.quality

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@DisableCachingByDefault(because = "直接检查各产品的少量源文案，无输出文件")
abstract class CheckLocalizedStringsTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val resourcesXml: ConfigurableFileCollection

    @TaskAction
    fun check() {
        val parser = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }.newDocumentBuilder()
        require(!resourcesXml.isEmpty) { "未找到产品文案 XML" }
        resourcesXml.files.groupBy(File::getParentFile).forEach { (directory, files) ->
            val strings = mutableMapOf<String, String>()
            files.forEach { file ->
                val nodes = parser.parse(file).getElementsByTagName("string")
                for (index in 0 until nodes.length) {
                    val element = nodes.item(index) as Element
                    val key = element.getAttribute("name")
                    require(strings.put(key, element.textContent) == null) { "$file 重复定义 $key" }
                }
            }
            checkTranslations(strings, directory.path)
            logger.lifecycle("{} 已检查 {} 条文案", directory, strings.size)
        }
    }
}

private val prefixes = listOf("zh_", "ja_")
private val placeholder = Regex("""%%|%(?:[0-9]+\$)?[a-zA-Z]""")

// 允许译文调整参数顺序，同时保留参数位置、类型与重复次数。转义百分号不消耗参数。
private fun String.arguments(): List<String> =
    placeholder.findAll(this).map { it.value }.filterNot { it == "%%" }.sorted().toList()

internal fun checkTranslations(strings: Map<String, String>, source: String = "") {
    val base = strings.filterKeys { key -> prefixes.none { key.startsWith(it) } }
    prefixes.forEach { prefix ->
        val translated = strings.filterKeys { it.startsWith(prefix) }.mapKeys { it.key.removePrefix(prefix) }
        require(base.keys == translated.keys) {
            "$source $prefix 缺少 ${base.keys - translated.keys}，多出 ${translated.keys - base.keys}"
        }
        base.forEach { (key, text) ->
            val expected = text.arguments()
            val actual = translated.getValue(key).arguments()
            require(expected == actual) { "$source $prefix$key 占位符不一致，期望 $expected，实际 $actual" }
        }
    }
}
