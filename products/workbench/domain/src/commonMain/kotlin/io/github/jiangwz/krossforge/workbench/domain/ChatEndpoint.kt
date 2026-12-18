package io.github.jiangwz.krossforge.workbench.domain

private val address = Regex("""https://(\[[0-9a-fA-F:]+]|[a-zA-Z0-9.-]+)(?::([0-9]+))?(/[-a-zA-Z0-9._~!$&'()*+,=:@;/]*)?""")
private val label = Regex("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")
private val numeric = Regex("(?:[0-9]+|0x[0-9a-f]*)")

/** 仅接受可由四种引擎一致发送的完整 ASCII HTTPS 地址。预览、凭据绑定与请求共用此值。 */
public fun canonicalChatEndpoint(input: String): String? {
    if (input.length > 1024) return null
    return address.matchEntire(input)?.let { normalize(it) }
}

private fun normalize(match: MatchResult): String? {
    val (host, portText, pathText) = match.destructured
    val port = portText.ifEmpty { "443" }.toIntOrNull() ?: 0
    val path = pathText.ifEmpty { "/" }
    val invalidPath = "//" in path || path.split('/').any { it == "." || it == ".." }
    if (port !in 1..65535 || invalidPath) return null
    val authority = canonicalHost(host.lowercase())
    val suffix = if (port == 443) "" else ":$port"
    return authority?.let { "https://$it$suffix$path" }?.takeIf { it.length <= 1024 }
}

private fun canonicalHost(host: String): String? {
    if (host.startsWith('[')) return ipv6(host.drop(1).dropLast(1))
    val labels = host.split('.')
    if (host.length > 253 || !labels.all(label::matches)) return null
    if (!numeric.matches(labels.last())) return host
    return host.takeIf {
        labels.size == 4 && labels.all { part ->
            val number = part.toIntOrNull()
            number != null && number in 0..255 && number.toString() == part
        }
    }
}

private fun ipv6(host: String): String? {
    val halves = host.split("::")
    if (halves.size > 2) return null
    fun words(part: String) = if (part.isEmpty()) emptyList() else part.split(':')
    val left = words(halves.first())
    val right = words(halves.getOrNull(1).orEmpty())
    val missing = 8 - left.size - right.size
    if (if (halves.size == 1) missing != 0 else missing <= 0) return null
    val groups = left + List(missing) { "0" } + right
    return groups.takeIf { it.all { group -> group.length in 1..4 } }?.let(::renderIpv6)
}

private fun renderIpv6(groups: List<String>): String {
    val values = groups.map { it.toInt(16).toString(16) }
    val start = values.indices.maxBy { index -> values.drop(index).takeWhile { it == "0" }.size }
    val count = values.drop(start).takeWhile { it == "0" }.size
    val canonical = if (count < 2) values.joinToString(":") else {
        values.take(start).joinToString(":") + "::" + values.drop(start + count).joinToString(":")
    }
    return "[$canonical]"
}
