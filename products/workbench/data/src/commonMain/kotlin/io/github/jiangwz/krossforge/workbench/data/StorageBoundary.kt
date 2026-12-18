package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.workbench.domain.StorageFailure
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json

internal inline fun <T> storageBoundary(action: () -> T): T = try {
    action()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (known: StorageFailure) {
    throw known
} catch (_: Exception) {
    fail(StorageIssue.Unavailable)
}

internal inline fun <reified T> decodeStored(text: String): T = try {
    Json.decodeFromString<T>(text)
} catch (_: IllegalArgumentException) {
    fail(StorageIssue.ProtectedData)
}
