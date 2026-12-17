package app.tfdn.lirelle.feature.history.achievements

import app.tfdn.lirelle.core.testing.FakeAchievementsRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AchievementsGroupingTest {

    private val catalogue = FakeAchievementsRepository.sampleCatalogue()
    private val hints = FakeAchievementsRepository.sampleHints()

    @Test
    fun `groups tiered series into single evolving card with next unearned primary`() {
        val cards = groupAchievements(
            catalogue = catalogue,
            hints = hints,
            selectedCategoryKey = "reading",
            statusFilter = AchievementStatusFilter.All,
        )
        assertEquals(2, cards.size)

        val series = cards.first { it.isSeries }
        assertEquals(2, series.totalTierCount)
        assertEquals(1, series.earnedTierCount)
        assertEquals("pages_read_2", series.primary.key)
    }

    @Test
    fun `filters by earned and upcoming status`() {
        val earned = groupAchievements(catalogue, hints, null, AchievementStatusFilter.Earned)
        val upcoming = groupAchievements(catalogue, hints, null, AchievementStatusFilter.Upcoming)

        assertTrue(earned.all { it.anyEarned })
        assertTrue(upcoming.all { !it.allEarned })
        assertTrue(earned.any { it.isSeries })
        assertTrue(upcoming.any { it.isSeries })
        assertTrue(upcoming.any { it.primary.hidden && !it.primary.earned })
    }

    @Test
    fun `filters by category key and attaches hints`() {
        val libraryCards = groupAchievements(catalogue, hints, "library", AchievementStatusFilter.All)
        assertEquals(2, libraryCards.size)
        val critic = libraryCards.first { it.primary.key == "critic_3" }
        assertNotNull(critic.hint)
        assertEquals("unrated_finished", critic.hint?.kind)
    }
}
