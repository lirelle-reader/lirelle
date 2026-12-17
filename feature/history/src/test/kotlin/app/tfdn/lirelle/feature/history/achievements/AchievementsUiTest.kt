package app.tfdn.lirelle.feature.history.achievements

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.testing.DeviceRule
import app.tfdn.lirelle.core.testing.FakeAchievementsRepository
import app.tfdn.lirelle.core.testing.assertAllTextFits
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.annotation.GraphicsMode

@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AchievementsUiTest(
    language: String,
    private val width: Int,
    fontScale: Float,
) {

    @get:Rule(order = 0)
    val device = DeviceRule(qualifiers = "$language-w${width}dp-h800dp-xhdpi", fontScale = fontScale)

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val catalogue = FakeAchievementsRepository.sampleCatalogue()
    private val hints = FakeAchievementsRepository.sampleHints()
    private val widthClass: WindowWidthClass
        get() = if (width >= 840) WindowWidthClass.Expanded else WindowWidthClass.Compact

    @Test
    fun `achievements screen fits without text overflow`() {
        val state = AchievementsUiState(
            supported = true,
            catalogue = catalogue,
            hints = hints,
        )
        compose.setContent {
            CompositionLocalProvider(LocalWindowWidthClass provides widthClass) {
                LirelleTheme {
                    AchievementsScreen(
                        state = state,
                        onSelectCategory = {},
                        onSelectStatus = {},
                        onSelectCard = {},
                        onRefresh = {},
                        onBack = {},
                        onOpenBook = {},
                    )
                }
            }
        }
        compose.onNodeWithTag(AchievementsScreenTag).assertIsDisplayed()
        compose.assertAllTextFits()
    }

    @Test
    fun `summary card and celebration dialog fit without text overflow`() {
        compose.setContent {
            CompositionLocalProvider(LocalWindowWidthClass provides widthClass) {
                LirelleTheme {
                    AchievementSummaryCard(catalogue = catalogue, onOpenAchievements = {})
                }
            }
        }
        compose.onNodeWithTag(AchievementSummaryCardTag).assertIsDisplayed()
        compose.assertAllTextFits()
    }

    @Test
    fun `celebration modal content fits without text overflow`() {
        val celebration = FakeAchievementsRepository.sampleCelebration()
        compose.setContent {
            CompositionLocalProvider(LocalWindowWidthClass provides widthClass) {
                LirelleTheme {
                    AchievementCelebrationContent(
                        celebration = celebration,
                        showSkipAll = true,
                        onContinue = {},
                        onDismiss = {},
                        onSkipAll = {},
                        onOpenBook = {},
                        onOpenCatalogue = {},
                    )
                }
            }
        }
        compose.onNodeWithTag(AchievementCelebrationDialogTag).assertIsDisplayed()
        compose.assertAllTextFits()
    }

    companion object {
        @JvmStatic
        @Parameters(name = "{0}, {1} dp, font scale {2}")
        fun conditions(): List<Array<Any>> = listOf(
            arrayOf("en", 360, 1.0f),
            arrayOf("fr", 360, 2.0f),
            arrayOf("fr", 900, 1.5f),
        )
    }
}
