package io.github.jiangwz.krossforge.showcase

import androidx.lifecycle.ViewModel
import io.github.jiangwz.krossforge.core.preferences.AppPreferences
import org.koin.core.KoinApplication

internal data class ShowcaseScope(
    val preferences: AppPreferences,
    val koinApp: KoinApplication,
)

/** 在宿主 ViewModelStore 内持有局部 Koin 容器与平台适配器，避免配置变更重建时提前关闭数据库或网络客户端。 */
internal class ShowcaseScopeViewModel(
    scopeFactory: () -> ShowcaseScope,
) : ViewModel() {
    val scope: ShowcaseScope = scopeFactory()

    override fun onCleared() {
        scope.koinApp.close()
    }
}
