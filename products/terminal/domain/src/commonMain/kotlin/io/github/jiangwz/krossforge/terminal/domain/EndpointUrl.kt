package io.github.jiangwz.krossforge.terminal.domain

// 主机只接受可跨引擎一致解析的 DNS 名、规范十进制 IPv4 和方括号 IPv6。
private val endpointUrl = Regex("""(https?)://(\[[0-9A-Fa-f:]+]|[a-zA-Z0-9.-]+)(?::([0-9]+))?([/?][^#]*)?""")
private val dnsLabel = Regex("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")
private val numericLabel = Regex("(?:[0-9]+|0x[0-9a-f]+)")

internal fun validateEndpointUrl(url: String): Boolean {
    require(url.none { it.isWhitespace() || it.code < 32 || it.code == 127 || it == '\\' }) { "URL 含非法字符" }
    val match = requireNotNull(endpointUrl.matchEntire(url)) { "请输入绝对 HTTP(S) URL" }
    val (_, scheme, authority, port) = match.groupValues
    require(port.isEmpty() || port.toIntOrNull() in 1..65535) { "端口无效" }
    val host = authority.lowercase()
    val local = when {
        host.startsWith('[') -> isLocalIpv6(host.removeSurrounding("[", "]"))
        host == "localhost" -> true
        else -> isLocalHostName(host)
    }
    require(scheme == "https" || local) { "公网目标需要 HTTPS" }
    return local
}

private fun isLocalHostName(host: String): Boolean {
    val parts = host.split('.')
    require(host.length <= 253 && parts.all(dnsLabel::matches)) { "主机名无效" }
    if (!numericLabel.matches(parts.last())) return false
    require(parts.size == 4) { "IPv4 地址无效" }
    val octets = parts.map { part ->
        val number = part.toIntOrNull()
        require(number != null && number in 0..255 && number.toString() == part) { "IPv4 地址无效" }
        number
    }
    return when (octets[0]) {
        10, 127 -> true
        169 -> octets[1] == 254
        172 -> octets[1] in 16..31
        192 -> octets[1] == 168
        else -> false
    }
}

private fun isLocalIpv6(address: String): Boolean {
    val halves = address.split("::")
    require(halves.size <= 2) { "IPv6 地址无效" }
    fun words(part: String): List<Int> = if (part.isEmpty()) emptyList() else part.split(':').map {
        require(it.length in 1..4) { "IPv6 地址无效" }
        it.toInt(16)
    }
    val left = words(halves.first())
    val right = words(halves.getOrElse(1) { "" })
    val missing = 8 - left.size - right.size
    require(if (halves.size == 1) missing == 0 else missing > 0) { "IPv6 地址无效" }
    val groups = left + List(missing) { 0 } + right
    return groups[0] in 0xfc00..0xfdff || groups[0] in 0xfe80..0xfebf ||
        (groups.take(7).all { it == 0 } && groups.last() == 1)
}
