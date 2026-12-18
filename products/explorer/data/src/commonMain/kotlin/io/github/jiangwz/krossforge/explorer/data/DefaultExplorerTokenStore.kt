package io.github.jiangwz.krossforge.explorer.data

import io.github.jiangwz.krossforge.core.logging.AppLogger
import io.github.jiangwz.krossforge.core.logging.info
import io.github.jiangwz.krossforge.core.security.SecureStorage
import io.github.jiangwz.krossforge.core.security.SecureStorageMode
import io.github.jiangwz.krossforge.core.security.StoredSecret
import io.github.jiangwz.krossforge.explorer.domain.ExplorerIssue
import io.github.jiangwz.krossforge.explorer.domain.ExplorerResult
import io.github.jiangwz.krossforge.explorer.domain.ExplorerTokenStore
import io.github.jiangwz.krossforge.explorer.domain.TokenPersistenceMode
import io.github.jiangwz.krossforge.explorer.domain.TokenStatus
import io.github.jiangwz.krossforge.explorer.domain.isValidGitHubToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class DefaultExplorerTokenStore(
    private val secureStorage: SecureStorage,
    private val logger: AppLogger,
) : ExplorerTokenStore {
    private val mutex = Mutex()
    private var activeToken: String? = null
    private var activeStoredSecret: StoredSecret.Found? = null

    private val tokenStatusFlow = MutableStateFlow(
        TokenStatus(
            configured = false,
            persistenceMode = secureStorage.mode.toDomain(),
            storageAvailable = secureStorage.mode == SecureStorageMode.SessionMemory,
        ),
    )

    override fun observeTokenStatus(): StateFlow<TokenStatus> = tokenStatusFlow.asStateFlow()

    override suspend fun initialize() {
        val status = mutex.withLock {
            when (val stored = secureStorage.read()) {
                is StoredSecret.Found -> {
                    activeToken = stored.value
                    activeStoredSecret = stored
                    TokenStatus(true, secureStorage.mode.toDomain(), true)
                }

                StoredSecret.Missing -> {
                    val mode = if (activeToken != null && secureStorage.mode == SecureStorageMode.DeviceKeystore) {
                        TokenPersistenceMode.SessionMemory
                    } else {
                        secureStorage.mode.toDomain()
                    }
                    TokenStatus(activeToken != null, mode, true)
                }

                StoredSecret.Unavailable -> {
                    TokenStatus(activeToken != null, TokenPersistenceMode.SessionMemory, false)
                }
            }
        }
        tokenStatusFlow.value = status
    }

    override suspend fun saveToken(token: String): ExplorerResult<TokenStatus> {
        val trimmed = token.trim()
        if (!isValidGitHubToken(trimmed)) {
            return ExplorerResult.Failed(ExplorerIssue.Unauthorized)
        }
        val status = mutex.withLock {
            val saved = secureStorage.saveForSession(trimmed)
            activeToken = trimmed
            activeStoredSecret = saved
            if (saved != null) {
                TokenStatus(true, secureStorage.mode.toDomain(), true)
            } else {
                TokenStatus(true, TokenPersistenceMode.SessionMemory, false)
            }
        }
        tokenStatusFlow.value = status
        logger.info(Tag) { "已配置可选 GitHub Token：mode=${status.persistenceMode}" }
        return ExplorerResult.Ok(status)
    }

    override suspend fun clearToken(): TokenStatus {
        val status = mutex.withLock {
            val cleared = secureStorage.clear()
            activeToken = null
            activeStoredSecret = null
            TokenStatus(
                configured = false,
                persistenceMode = secureStorage.mode.toDomain(),
                storageAvailable = cleared || secureStorage.mode == SecureStorageMode.SessionMemory,
            )
        }
        tokenStatusFlow.value = status
        logger.info(Tag) { "已清除 GitHub Token" }
        return status
    }

    suspend fun currentSnapshot(): TokenSnapshot = mutex.withLock {
        TokenSnapshot(activeToken, activeStoredSecret)
    }

    suspend fun handleAuthRejection(issue: ExplorerIssue, usedStored: StoredSecret.Found?) {
        if (issue != ExplorerIssue.Unauthorized) return
        val status = mutex.withLock {
            if (usedStored != null) {
                secureStorage.clearIfCurrent(usedStored)
            }
            if (usedStored == activeStoredSecret) {
                activeToken = null
                activeStoredSecret = null
            }
            TokenStatus(
                configured = activeToken != null,
                persistenceMode = secureStorage.mode.toDomain(),
                storageAvailable = tokenStatusFlow.value.storageAvailable,
            )
        }
        tokenStatusFlow.value = status
    }

    data class TokenSnapshot(val token: String?, val stored: StoredSecret.Found?)

    private companion object {
        const val Tag = "GitHubExplorer"
    }
}

private fun SecureStorageMode.toDomain(): TokenPersistenceMode = when (this) {
    SecureStorageMode.DeviceKeystore -> TokenPersistenceMode.DeviceKeystore
    SecureStorageMode.SessionMemory -> TokenPersistenceMode.SessionMemory
}
