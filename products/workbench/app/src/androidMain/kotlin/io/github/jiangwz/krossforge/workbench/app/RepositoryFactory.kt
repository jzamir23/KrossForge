package io.github.jiangwz.krossforge.workbench.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import io.github.jiangwz.krossforge.workbench.data.createWorkbenchRepository
import io.github.jiangwz.krossforge.workbench.domain.WorkbenchRepository

@Composable
internal actual fun repositoryFactory(): suspend () -> WorkbenchRepository {
    val app = LocalContext.current.applicationContext
    return { createWorkbenchRepository(app) }
}
