package app.tfdn.lirelle.feature.history.achievements

import app.tfdn.lirelle.core.library.model.AchievementCelebration
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.testing.FakeAchievementsRepository
import app.tfdn.lirelle.core.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AchievementsViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun `loads catalogue and hints on init and supports filtering`() = runTest {
        val repo = FakeAchievementsRepository()
        val viewModel = AchievementsViewModel(repo)
        advanceUntilIdle()

        val state = viewModel.state.value
        assertTrue(state.supported)
        assertFalse(state.loading)
        assertFalse(state.loadError)
        assertEquals(2, state.catalogue?.totalEarned)
        assertEquals(1, state.hints.size)
        assertEquals(4, state.cards.size)

        viewModel.selectCategory("reading")
        assertEquals(2, viewModel.state.value.cards.size)

        viewModel.selectStatusFilter(AchievementStatusFilter.Earned)
        assertTrue(viewModel.state.value.cards.all { it.anyEarned })
    }

    @Test
    fun `handles error and retry`() = runTest {
        val repo = FakeAchievementsRepository().apply {
            nextError = ApiError.ServerUnreachable
        }
        val viewModel = AchievementsViewModel(repo)
        advanceUntilIdle()

        assertTrue(viewModel.state.value.loadError)
        assertTrue(viewModel.state.value.supported)

        repo.nextError = null
        viewModel.refresh()
        advanceUntilIdle()

        assertFalse(viewModel.state.value.loadError)
        assertEquals(5, viewModel.state.value.catalogue?.totalAvailable)
    }

    @Test
    fun `celebration viewModel chains with skipAll on second modal, stops on dismiss, and drains on skipAll`() =
        runTest {
            val first = FakeAchievementsRepository.sampleCelebration()
            val second = AchievementCelebration(
                claimId = "claim-2",
                achievement = first.achievement.copy(key = "second_badge", name = "Second Badge"),
            )
            val third = AchievementCelebration(
                claimId = "claim-3",
                achievement = first.achievement.copy(key = "third_badge", name = "Third Badge"),
            )
            val repo = FakeAchievementsRepository().apply {
                pendingCelebrations.addAll(listOf(first, second, third))
            }
            val viewModel = CelebrationViewModel(repo)

            viewModel.checkCelebrations(force = true)
            advanceUntilIdle()
            assertEquals("claim-1", viewModel.current.value?.celebration?.claimId)
            assertFalse(viewModel.current.value?.showSkipAll ?: true)

            viewModel.acknowledgeAndContinue()
            advanceUntilIdle()
            assertEquals(listOf("claim-1"), repo.acknowledgedIds)
            assertEquals("claim-2", viewModel.current.value?.celebration?.claimId)
            assertTrue(viewModel.current.value?.showSkipAll ?: false)

            viewModel.skipAllRemaining()
            advanceUntilIdle()
            assertEquals(listOf("claim-1", "claim-2", "claim-3"), repo.acknowledgedIds)
            assertNull(viewModel.current.value)
        }

    @Test
    fun `celebration viewModel acknowledgeAndStop does not chain next celebration`() = runTest {
        val first = FakeAchievementsRepository.sampleCelebration()
        val second = AchievementCelebration(
            claimId = "claim-2",
            achievement = first.achievement.copy(key = "second_badge", name = "Second Badge"),
        )
        val repo = FakeAchievementsRepository().apply {
            pendingCelebrations.addAll(listOf(first, second))
        }
        val viewModel = CelebrationViewModel(repo)

        viewModel.checkCelebrations(force = true)
        advanceUntilIdle()
        assertEquals("claim-1", viewModel.current.value?.celebration?.claimId)

        viewModel.acknowledgeAndStop()
        advanceUntilIdle()
        assertEquals(listOf("claim-1"), repo.acknowledgedIds)
        assertNull(viewModel.current.value)
        assertEquals(1, repo.pendingCelebrations.size)
    }
}
