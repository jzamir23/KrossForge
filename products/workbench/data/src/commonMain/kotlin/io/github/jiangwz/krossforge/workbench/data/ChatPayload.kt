package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.workbench.domain.FinishReason
import io.github.jiangwz.krossforge.workbench.domain.TokenUsage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

internal sealed interface ChatPayload {
    data object Error : ChatPayload
    data object Invalid : ChatPayload

    class Part(
        val text: String?,
        val reason: FinishReason?,
        val usage: TokenUsage?,
        val refusal: Boolean,
        val toolCall: Boolean,
    ) : ChatPayload
}

/** 未知字段不作为诊断文本输出。只把识别的正文、枚举与计数交给领域层。 */
internal fun parsePayload(data: String, streaming: Boolean): ChatPayload {
    val root = Json.parseToJsonElement(data) as? JsonObject ?: return ChatPayload.Invalid
    if (root.present("error")) return ChatPayload.Error
    val choices = root["choices"] as? JsonArray ?: return ChatPayload.Invalid
    val usage = (root["usage"] as? JsonObject)?.usage()
    if (streaming && choices.isEmpty()) return ChatPayload.Part(null, null, usage, false, false)
    val choice = choices.singleOrNull() as? JsonObject ?: return ChatPayload.Invalid
    if ("index" in choice && choice["index"] != JsonPrimitive(0)) return ChatPayload.Invalid
    return choice.decodeChoice(streaming, usage)
}

private fun JsonObject.decodeChoice(streaming: Boolean, usage: TokenUsage?): ChatPayload {
    val reason = reason()
    val key = if (streaming) "delta" else "message"
    val body = when {
        this[key] is JsonObject -> getValue(key) as JsonObject
        streaming && reason != null && !present(key) -> JsonObject(emptyMap())
        else -> return ChatPayload.Invalid
    }
    return body.part(streaming, reason, usage)
}

private fun JsonObject.part(streaming: Boolean, reason: FinishReason?, usage: TokenUsage?): ChatPayload {
    val content = this["content"] as? JsonPrimitive
    val text = content?.takeIf { it.isString }?.content
    val refusal = when (val value = this["refusal"]) {
        null, JsonNull -> false
        is JsonPrimitive -> if (value.isString) value.content.isNotEmpty() else return ChatPayload.Invalid
        else -> return ChatPayload.Invalid
    }
    val calls = this["tool_calls"].hasEntries<JsonArray> { isNotEmpty() } ?: return ChatPayload.Invalid
    val legacy = this["function_call"].hasEntries<JsonObject> { isNotEmpty() } ?: return ChatPayload.Invalid
    val toolCall = calls || legacy
    if (present("content") && text == null) return ChatPayload.Invalid
    val missingMessage = "content" !in this && !refusal && !toolCall
    if (!streaming && missingMessage) return ChatPayload.Invalid
    return ChatPayload.Part(text, reason, usage, refusal, toolCall)
}

private inline fun <reified T : JsonElement> JsonElement?.hasEntries(nonEmpty: T.() -> Boolean): Boolean? = when (this) {
    null, JsonNull -> false
    is T -> nonEmpty()
    else -> null
}

private fun JsonObject.present(key: String) = this[key]?.let { it != JsonNull } == true

private fun JsonObject.reason(): FinishReason? = when (this["finish_reason"]) {
    null, JsonNull -> null
    JsonPrimitive("stop") -> FinishReason.Stop
    JsonPrimitive("length") -> FinishReason.Length
    JsonPrimitive("content_filter") -> FinishReason.Filtered
    JsonPrimitive("tool_calls"), JsonPrimitive("function_call") -> FinishReason.Tools
    else -> FinishReason.Unknown
}

private fun JsonObject.usage(): TokenUsage = TokenUsage(
    count("prompt_tokens"),
    count("completion_tokens"),
    count("total_tokens"),
)

private fun JsonObject.count(key: String): Long? = (this[key] as? JsonPrimitive)
    ?.takeUnless { it.isString }
    ?.longOrNull
    ?.takeIf { it >= 0 }
