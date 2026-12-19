package io.github.jiangwz.krossforge.workbench.data

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import io.github.jiangwz.krossforge.core.security.createSecureStorage
import io.github.jiangwz.krossforge.workbench.data.db.WorkbenchDatabase
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import io.github.jiangwz.krossforge.workbench.domain.WorkbenchRepository
import kotlinx.coroutines.Dispatchers

public fun createWorkbenchRepository(context: Context): WorkbenchRepository {
    val app = context.applicationContext
    val store = SqlLedger(Dispatchers.IO) {
        val callback = object : AndroidSqliteDriver.Callback(WorkbenchDatabase.Schema) {
            override fun onConfigure(db: SupportSQLiteDatabase) {
                db.setForeignKeyConstraintsEnabled(true)
            }

            override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                fail(StorageIssue.ProtectedData)
            }

            override fun onCorruption(db: SupportSQLiteDatabase) {
                // 保留原始文件，由使用者决定如何恢复。
                fail(StorageIssue.ProtectedData)
            }
        }
        AndroidSqliteDriver(WorkbenchDatabase.Schema, app, "workbench.db", callback = callback)
    }
    return WorkbenchData(store) { id -> createSecureStorage(app, service = SecurityService, account = "provider-$id") }
}
