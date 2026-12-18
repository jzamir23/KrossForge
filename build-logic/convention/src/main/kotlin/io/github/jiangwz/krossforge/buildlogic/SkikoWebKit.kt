package io.github.jiangwz.krossforge.buildlogic

// WebKit 329421 / CMP-10986：Safari 27.2 在 JS 尾调用 Wasm 时可能传错浮点参数。
// 保留 Skiko 的延迟绑定。try 内的调用不处于尾位置，压缩后也不会被折回尾调用。
private val skikoExport = Regex(
    """export let (\w+) = \(\.\.\.a\) => (\(\1 = loadedWasm\._\["\1"\]\)\(\.\.\.a\))""",
)

fun protectSkikoWasmCalls(source: String): String {
    val expected = Regex.fromLiteral("loadedWasm._[").findAll(source).count()
    var changed = 0
    val result = skikoExport.replace(source) { match ->
        val (name, call) = match.destructured
        changed++
        "export let $name = (...a) => { try { return $call } catch (error) { throw error } }"
    }
    check(changed > 0 && changed == expected) {
        "Skiko Wasm 导出格式变化（匹配 $changed/$expected），请复核 CMP-10986 兼容处理。"
    }
    return result
}
