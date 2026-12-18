package io.github.jiangwz.krossforge.terminal.data

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import io.github.jiangwz.krossforge.terminal.data.db.TerminalDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

internal fun createTerminalStore(): TerminalStore = SqlTerminalStore(Dispatchers.IO) {
    NativeSqliteDriver(TerminalDatabase.Schema, "krossforge_terminal.db")
}
