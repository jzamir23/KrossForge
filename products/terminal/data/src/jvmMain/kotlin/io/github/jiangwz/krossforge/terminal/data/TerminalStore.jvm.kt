package io.github.jiangwz.krossforge.terminal.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.jiangwz.krossforge.terminal.data.db.TerminalDatabase
import kotlinx.coroutines.Dispatchers
import java.nio.file.Files
import java.nio.file.Path

internal fun createTerminalStore(databasePath: Path? = null): TerminalStore = SqlTerminalStore(Dispatchers.IO) {
    val path = databasePath ?: Path.of(System.getProperty("user.home"), ".krossforge", "terminal.db")
    path.parent?.let(Files::createDirectories)
    JdbcSqliteDriver(url = "jdbc:sqlite:${path.toAbsolutePath()}", schema = TerminalDatabase.Schema)
}
