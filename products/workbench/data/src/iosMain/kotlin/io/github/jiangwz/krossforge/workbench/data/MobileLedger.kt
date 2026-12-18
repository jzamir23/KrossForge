package io.github.jiangwz.krossforge.workbench.data

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import io.github.jiangwz.krossforge.core.security.createSecureStorage
import io.github.jiangwz.krossforge.workbench.data.db.WorkbenchDatabase
import io.github.jiangwz.krossforge.workbench.domain.WorkbenchRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

internal fun nativeLedger(name: String, directory: String? = null): SqlLedger = SqlLedger(Dispatchers.IO) {
    NativeSqliteDriver(WorkbenchDatabase.Schema, name, onConfiguration = { config ->
        config.copy(extendedConfig = config.extendedConfig.copy(foreignKeyConstraints = true, basePath = directory))
    })
}

public fun createWorkbenchRepository(): WorkbenchRepository =
    WorkbenchData(nativeLedger("workbench.db")) { id -> createSecureStorage(service = SecurityService, account = "provider-$id") }
