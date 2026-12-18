package io.github.jiangwz.krossforge.showcase.explorer

import io.github.jiangwz.krossforge.explorer.domain.ExplorerIssue
import io.github.jiangwz.krossforge.explorer.domain.ExplorerResult
import io.github.jiangwz.krossforge.explorer.domain.RepositoryContributor
import io.github.jiangwz.krossforge.explorer.domain.RepositoryDetail
import io.github.jiangwz.krossforge.explorer.domain.RepositoryRelease
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ExplorerDetailViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun displaysCachedDetailThenSyncsRemotePartialIssuesAndBookmarkState() = runTest(testDispatcher) {
        val repo = FakeExplorerRepository()
        val cachedDetail = detailRecord(partialIssue = null)
        repo.cachedDetails["JetBrains/compose-multiplatform"] = cachedDetail
        val gate = CompletableDeferred<Unit>()
        repo.onFetchDetail = { _, _ ->
            gate.await()
            ExplorerResult.Ok(detailRecord(partialIssue = ExplorerIssue.RateLimited(null)))
        }

        val viewModel = ExplorerDetailViewModel("JetBrains", "compose-multiplatform", repo)
        testScheduler.runCurrent()
        assertNotNull(viewModel.state.value.detail)
        assertTrue(viewModel.state.value.showingCachedData)

        gate.complete(Unit)
        advanceUntilIdle()
        val detail = assertNotNull(viewModel.state.value.detail)
        assertFalse(viewModel.state.value.showingCachedData)
        assertEquals(ExplorerIssue.RateLimited(null), detail.partialIssue)
        assertEquals(1, detail.releases.size)
        assertEquals(1, detail.contributors.size)

        viewModel.toggleBookmark()
        advanceUntilIdle()
        assertTrue(assertNotNull(viewModel.state.value.detail).summary.isBookmarked)
    }

    private fun detailRecord(partialIssue: ExplorerIssue?): RepositoryDetail = RepositoryDetail(
        summary = summary(101L, "JetBrains/compose-multiplatform"),
        defaultBranch = "master",
        licenseName = "Apache-2.0",
        homepageUrl = "https://jetbrains.com/compose-multiplatform",
        isArchived = false,
        watchersCount = 18000,
        releases = listOf(
            RepositoryRelease(
                id = 1L,
                tagName = "v1.12.2",
                name = "Compose 1.12.2",
                publishedAt = FixedInstant,
                isPrerelease = false,
                htmlUrl = "https://github.com/JetBrains/compose-multiplatform/releases/tag/v1.12.2",
            ),
        ),
        contributors = listOf(
            RepositoryContributor(
                id = 2L,
                login = "contributor",
                avatarUrl = "https://avatars.githubusercontent.com/u/2",
                contributions = 50,
                htmlUrl = "https://github.com/contributor",
            ),
        ),
        fetchedAt = FixedInstant,
        partialIssue = partialIssue,
    )
}
