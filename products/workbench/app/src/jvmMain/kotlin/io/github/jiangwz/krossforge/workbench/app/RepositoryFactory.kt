package io.github.jiangwz.krossforge.workbench.app

import androidx.compose.runtime.Composable
import io.github.jiangwz.krossforge.workbench.data.createWorkbenchRepository
import io.github.jiangwz.krossforge.workbench.domain.WorkbenchRepository

@Composable
internal actual fun repositoryFactory(): suspend () -> WorkbenchRepository {
    return { createWorkbenchRepository() }
}
