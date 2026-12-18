package io.github.jiangwz.krossforge.terminal.data

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import io.github.jiangwz.krossforge.terminal.data.db.TerminalDatabase
import kotlinx.coroutines.Dispatchers

internal fun createTerminalStore(context: Context): TerminalStore {
    val application = context.applicationContext
    return SqlTerminalStore(Dispatchers.IO) {
        AndroidSqliteDriver(TerminalDatabase.Schema, application, "krossforge_terminal.db")
    }
}
