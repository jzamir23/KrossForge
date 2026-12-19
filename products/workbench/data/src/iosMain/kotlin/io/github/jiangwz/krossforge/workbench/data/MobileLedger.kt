package io.github.jiangwz.krossforge.workbench.data

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import co.touchlab.sqliter.getVersion
import io.github.jiangwz.krossforge.core.security.createSecureStorage
import io.github.jiangwz.krossforge.workbench.data.db.WorkbenchDatabase
import io.github.jiangwz.krossforge.workbench.domain.WorkbenchRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

internal fun nativeLedger(name: String, directory: String? = null): SqlLedger = SqlLedger(Dispatchers.IO) {
    NativeSqliteDriver(WorkbenchDatabase.Schema, name, onConfiguration = { config ->
        config.copy(
            extendedConfig = config.extendedConfig.copy(foreignKeyConstraints = true, basePath = directory),
            lifecycleConfig = config.lifecycleConfig.copy(onCreateConnection = { connection ->
                // SQLiter 在迁移前调用此回调。回调抛错时驱动尚未接管连接清理。
                var accepted = false
                try {
                    config.lifecycleConfig.onCreateConnection(connection)
                    checkStored(connection.getVersion() in 0..config.version)
                    accepted = true
                } finally {
                    if (!accepted) connection.close()
                }
            }),
        )
    })
}

public fun createWorkbenchRepository(): WorkbenchRepository =
    WorkbenchData(nativeLedger("workbench.db")) { id -> createSecureStorage(service = SecurityService, account = "provider-$id") }
