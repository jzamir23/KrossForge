package io.github.jiangwz.krossforge.showcase

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.CreationExtras
import io.github.jiangwz.krossforge.core.preferences.InMemoryAppPreferences
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.koin.dsl.onClose
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** 验证 ShowcaseScopeViewModel 在宿主 ViewModelStore 存活期间复用容器，并在 clear 后释放资源。 */
class ShowcaseScopeViewModelTest {
    @Test
    fun retainsKoinScopeAcrossLookupsAndClosesOnStoreClear() {
        var creations = 0
        var closed = false
        val store = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: KClass<T>, extras: CreationExtras): T =
                ShowcaseScopeViewModel {
                    creations++
                    ShowcaseScope(
                        preferences = InMemoryAppPreferences(),
                        koinApp = koinApplication {
                            modules(
                                module {
                                    single(createdAtStart = true) { "resource-handle" } onClose { closed = true }
                                },
                            )
                        },
                    )
                } as T
        }

        val provider = ViewModelProvider.create(store, factory)
        val first = provider["krossforge-showcase-scope", ShowcaseScopeViewModel::class]
        val second = provider["krossforge-showcase-scope", ShowcaseScopeViewModel::class]

        assertSame(first.scope.koinApp, second.scope.koinApp)
        assertEquals(1, creations)
        assertFalse(closed)

        store.clear()
        assertTrue(closed)
    }
}
