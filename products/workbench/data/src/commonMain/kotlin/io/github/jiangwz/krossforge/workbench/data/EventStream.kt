package io.github.jiangwz.krossforge.workbench.data

internal const val MaxEventBytes = 256 * 1024

/** UTF-8 多字节序列中不会出现 CR 或 LF。保留整行原始字节，跨块字符只在行完整后解码。 */
internal class EventStream(private val dispatch: (String, String) -> Unit) {
    private val line = ByteArray(MaxEventBytes)
    private var length = 0
    private var eventBytes = 0
    private var afterCr = false
    private var firstLine = true
    private var type = ""
    private val data = StringBuilder()

    fun accept(byte: Byte): Boolean {
        val crlf = afterCr && byte == 10.toByte()
        afterCr = byte == 13.toByte()
        if (!crlf || eventBytes != 0) eventBytes++
        if (eventBytes > MaxEventBytes) return false
        when {
            crlf -> Unit
            afterCr || byte == 10.toByte() -> finishLine()
            else -> line[length++] = byte
        }
        return true
    }

    private fun finishLine() {
        val raw = line.decodeToString(0, length, throwOnInvalidSequence = true)
        val value = if (firstLine) raw.removePrefix("\uFEFF") else raw
        firstLine = false
        length = 0
        if (value.isEmpty()) {
            if (data.isNotEmpty()) dispatch(type, data.substring(0, data.length - 1))
            data.clear()
            type = ""
            eventBytes = 0
        } else {
            val field = value.substringBefore(':')
            val content = value.substringAfter(':', "").removePrefix(" ")
            when (field) {
                "data" -> data.append(content).append('\n')
                "event" -> type = content
            }
        }
    }

    fun validateTrailingBytes() {
        if (length > 0) line.decodeToString(0, length, throwOnInvalidSequence = true)
    }
}
