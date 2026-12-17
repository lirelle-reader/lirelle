package app.tfdn.lirelle.feature.book.sessions

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.LibraryRepository
import app.tfdn.lirelle.core.library.model.BookSessionItem
import app.tfdn.lirelle.core.library.model.BookSessionType
import app.tfdn.lirelle.core.library.model.BookSessionsPage
import app.tfdn.lirelle.core.library.model.BookSessionsStats
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.testing.MainDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BookSessionsViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private val emptyStats = BookSessionsStats(
        totalSessions = 3,
        totalSeconds = 3600L,
        avgDurationSeconds = 1200L,
        longestSessionSeconds = 1800L,
        firstSessionAt = Instant.parse("2026-12-07T19:00:00Z"),
        latestEndProgress = 64.0,
        paceProgressDelta = 40.0,
        paceDurationSeconds = 3600L,
        dailySummary = emptyList(),
        progressPoints = emptyList(),
        bySource = emptyList(),
    )

    private fun session(id: Long, type: BookSessionType, attemptId: Long?) = BookSessionItem(
        id = id,
        startedAt = Instant.parse("2026-12-15T14:00:00Z") - id.minutes,
        endedAt = null,
        durationSeconds = 900L,
        progressDelta = 4.0,
        endProgress = 64.0,
        type = type,
        source = "android",
        deviceLabel = null,
        attemptId = attemptId,
    )

    @Test
    fun `lazy opens, filters by media and read scope, paginates, and retries on failure`() = runTest {
        val page1 = BookSessionsPage(
            items = listOf(
                session(1L, BookSessionType.Read, attemptId = 2L),
                session(2L, BookSessionType.Listen, attemptId = 2L),
            ),
            total = 3,
            page = 1,
            pageSize = 2,
            stats = emptyStats,
        )
        val page2 = BookSessionsPage(
            items = listOf(session(3L, BookSessionType.Read, attemptId = 1L)),
            total = 3,
            page = 2,
            pageSize = 2,
            stats = emptyStats,
        )
        var fail = true
        val repo = object : LibraryRepository by throwingLibraryRepo() {
            override suspend fun bookSessions(bookId: BookId, page: Int, pageSize: Int): ApiResult<BookSessionsPage> {
                if (fail) return ApiResult.Failure(ApiError.Unexpected)
                return ApiResult.Success(if (page == 1) page1 else page2)
            }
        }

        val vm = BookSessionsViewModel("bo:42", repo)
        assertThat(vm.state.value.sheetOpen).isFalse()

        vm.open()
        advanceUntilIdle()
        assertThat(vm.state.value.sheetOpen).isTrue()
        assertThat(vm.state.value.error).isTrue()

        fail = false
        vm.retry()
        advanceUntilIdle()
        assertThat(vm.state.value.error).isFalse()
        assertThat(vm.state.value.items).hasSize(2)
        assertThat(vm.state.value.hasMore).isTrue()
        assertThat(vm.state.value.hasMultipleMediaTypes).isTrue()

        vm.selectMediaFilter(SessionMediaFilter.Listen)
        assertThat(vm.state.value.filteredItems.map { it.id }).containsExactly(2L)

        vm.selectMediaFilter(SessionMediaFilter.All)
        vm.loadMore()
        advanceUntilIdle()
        assertThat(vm.state.value.items).hasSize(3)
        assertThat(vm.state.value.hasMore).isFalse()
        assertThat(vm.state.value.hasMultipleReads).isTrue()
        assertThat(vm.state.value.filteredItems.map { it.id }).containsExactly(1L, 2L)

        vm.selectReadScope(SessionReadScope.All)
        assertThat(vm.state.value.filteredItems.map { it.id }).containsExactly(1L, 2L, 3L)

        vm.close()
        assertThat(vm.state.value.sheetOpen).isFalse()
    }
}

private fun throwingLibraryRepo(): LibraryRepository = java.lang.reflect.Proxy.newProxyInstance(
    LibraryRepository::class.java.classLoader,
    arrayOf(LibraryRepository::class.java),
) { _, method, _ -> error("Unexpected call: ${method.name}") } as LibraryRepository
