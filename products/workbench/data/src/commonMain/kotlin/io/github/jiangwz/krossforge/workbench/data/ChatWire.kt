package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.workbench.domain.ChatOptions
import io.github.jiangwz.krossforge.workbench.domain.ChatRequest
import io.github.jiangwz.krossforge.workbench.domain.RejectedParameter
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

internal const val ErrorBytes = 16 * 1024

internal fun ChatRequest.requestBody(): String = buildJsonObject {
    put("model", model)
    putJsonArray("messages") {
        system?.let { add(message("system", it)) }
        add(message("user", user))
    }
    put("stream", options.streaming)
    options.temperature?.let { put("temperature", it) }
    options.maxCompletionTokens?.let { put("max_completion_tokens", it) }
    if (options.includeUsage) putJsonObject("stream_options") { put("include_usage", true) }
}.toString()

private fun message(role: String, text: String) = buildJsonObject {
    put("role", role)
    put("content", text)
}

internal fun retryAfter(code: Int, raw: String?): Int? = raw
    ?.takeIf { code == 429 && it.all { c -> c in '0'..'9' } }
    ?.toIntOrNull()?.takeIf { it in 0..86400 }

/** 只接受已发送参数与已知错误码的组合，原始错误消息永不返回。 */
internal fun ChatOptions.rejectedParameter(text: String): RejectedParameter? {
    if (text.length > ErrorBytes || text.encodeToByteArray().size > ErrorBytes) return null
    val error = try {
        (Json.parseToJsonElement(text) as? JsonObject)?.get("error") as? JsonObject
    } catch (_: SerializationException) {
        null
    } ?: return null
    val code = (error["code"] as? JsonPrimitive)?.content
    if (code !in setOf("unsupported_parameter", "unknown_parameter", "unsupported_value")) return null
    return when ((error["param"] as? JsonPrimitive)?.content) {
        "temperature" -> RejectedParameter.Temperature.takeIf { temperature != null }
        "max_completion_tokens" -> RejectedParameter.MaxCompletionTokens.takeIf { maxCompletionTokens != null }
        "stream_options", "stream_options.include_usage" -> RejectedParameter.IncludeUsage.takeIf { includeUsage }
        else -> null
    }
}
