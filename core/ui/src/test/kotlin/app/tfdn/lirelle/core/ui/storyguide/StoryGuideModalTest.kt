package app.tfdn.lirelle.core.ui.storyguide

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.library.model.ScopedStoryEntity
import app.tfdn.lirelle.core.library.model.ScopedStoryGuide
import app.tfdn.lirelle.core.library.model.ScopedStorySummary
import app.tfdn.lirelle.core.library.model.ScopedStoryTie
import app.tfdn.lirelle.core.library.model.StoryEntityKind
import app.tfdn.lirelle.core.library.model.StoryGuideCutoff
import app.tfdn.lirelle.core.library.model.StorySpot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class StoryGuideModalTest {

    @get:Rule
    val rule = createComposeRule()

    private val scopedGuide = ScopedStoryGuide(
        cutoff = StoryGuideCutoff.Position(section = 2, offset = 0),
        currentSectionTitle = "Chapter 2",
        summaries = listOf(
            ScopedStorySummary(sectionIndex = 1, sectionTitle = "Chapter 1", text = "Watson meets Holmes."),
        ),
        entities = listOf(
            ScopedStoryEntity(
                key = "holmes",
                name = "Sherlock Holmes",
                kind = StoryEntityKind.Character,
                aliases = listOf("Mr. Holmes"),
                line = "Consulting detective.",
                profile = "Brilliant detective living at 221B Baker Street.",
                firstSpot = StorySpot(1, 10, "Sherlock Holmes"),
                ties = listOf(
                    ScopedStoryTie(
                        key = "holmes|roommate_of|watson",
                        label = "roommate of",
                        otherKey = "watson",
                        otherName = "Dr. Watson",
                        otherKind = StoryEntityKind.Character,
                        outgoing = true,
                        quotes = listOf(StorySpot(1, 30, "We inspected the rooms at 221B Baker Street.")),
                    ),
                ),
            ),
            ScopedStoryEntity(
                key = "watson",
                name = "Dr. Watson",
                kind = StoryEntityKind.Character,
                aliases = emptyList(),
                line = "Army doctor.",
                profile = "Returned from Afghanistan and shares rooms with Holmes.",
                firstSpot = StorySpot(1, 1, "Watson"),
                ties = emptyList(),
            ),
            ScopedStoryEntity(
                key = "baker-street",
                name = "221B Baker Street",
                kind = StoryEntityKind.Place,
                aliases = emptyList(),
                line = "London lodgings.",
                profile = null,
                firstSpot = StorySpot(1, 30, "221B Baker Street"),
                ties = emptyList(),
            ),
        ),
    )

    @Test
    fun compactModal_navigatesRecapToWorldToDetailAndFollowsTie() {
        rule.setContent {
            CompositionLocalProvider(LocalWindowWidthClass provides WindowWidthClass.Compact) {
                LirelleTheme {
                    StoryGuideModal(
                        bookTitle = "A Study in Scarlet",
                        guide = scopedGuide,
                        progressPercent = 34,
                        onDismiss = {},
                    )
                }
            }
        }

        rule.onNodeWithText("Watson meets Holmes.").assertIsDisplayed()
        rule.onNodeWithText("Cast & world").performClick()
        rule.onNodeWithText("Sherlock Holmes").assertIsDisplayed()
        rule.onNodeWithText("Places (1)").performClick()
        rule.onNodeWithText("221B Baker Street").assertIsDisplayed()
        rule.onNodeWithText("All (3)").performClick()

        rule.onNodeWithText("Sherlock Holmes").performClick()
        rule.onNodeWithText("Brilliant detective living at 221B Baker Street.").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Dr. Watson").performScrollTo().performClick()
        rule.onNodeWithText("Returned from Afghanistan and shares rooms with Holmes.")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun expandedDialog_showsMasterDetailSplitAtLargeFontScale() {
        rule.setContent {
            CompositionLocalProvider(
                LocalWindowWidthClass provides WindowWidthClass.Expanded,
                LocalDensity provides Density(density = 1f, fontScale = 2.0f),
            ) {
                LirelleTheme {
                    Box(Modifier.width(1200.dp)) {
                        StoryGuideModal(
                            bookTitle = "A Study in Scarlet",
                            guide = scopedGuide,
                            progressPercent = 34,
                            onDismiss = {},
                        )
                    }
                }
            }
        }

        rule.onNodeWithText("Cast & world").performClick()
        rule.onAllNodesWithText("Sherlock Holmes").assertCountEquals(2)
        rule.onNodeWithText("Brilliant detective living at 221B Baker Street.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun recapList_rendersMultipleSummariesForSameSectionWithoutKeyCollision() {
        val multiPartGuide = scopedGuide.copy(
            summaries = listOf(
                ScopedStorySummary(sectionIndex = 7, sectionTitle = "Chapter 7", text = "First part of chapter 7."),
                ScopedStorySummary(sectionIndex = 7, sectionTitle = "Chapter 7", text = "Second part of chapter 7."),
            ),
        )

        rule.setContent {
            CompositionLocalProvider(LocalWindowWidthClass provides WindowWidthClass.Compact) {
                LirelleTheme {
                    StoryGuideModal(
                        bookTitle = "Red Mars",
                        guide = multiPartGuide,
                        progressPercent = 45,
                        onDismiss = {},
                    )
                }
            }
        }

        rule.onNodeWithText("First part of chapter 7.").assertIsDisplayed()
        rule.onNodeWithText("Second part of chapter 7.").assertIsDisplayed()
    }
}
