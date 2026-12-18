package io.github.jiangwz.krossforge.terminal.domain

import kotlin.uuid.Uuid

/** 已通过校验的监控目标。凭据保存在独立槽位。 */
public data class Endpoint(
    public val id: String = Uuid.random().toString(),
    public val name: String,
    public val url: String,
    public val intervalSeconds: Int = 30,
    public val timeoutMillis: Int = 5_000,
    public val slowMillis: Int = 1_000,
    public val notes: String = "",
) {
    public val isLocalTarget: Boolean = validateEndpointUrl(url)

    init {
        require(Uuid.parse(id).toString() == id) { "目标 ID 必须是规范 UUID" }
        require(name.isNotBlank()) { "目标名称为空" }
        require(intervalSeconds in setOf(15, 30, 60)) { "巡检间隔无效" }
        require(timeoutMillis in 1_000..15_000 && slowMillis in 1..timeoutMillis) { "探测阈值无效" }
    }
}

/** 仅接受可安全加入 HTTP Bearer 请求头的单个 Token。 */
public fun isValidTerminalToken(token: String): Boolean =
    token.length in 1..512 && token.all { it.code in 33..126 }
