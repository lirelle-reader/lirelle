package app.tfdn.lirelle.feature.book

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.testing.DeviceRule
import app.tfdn.lirelle.core.testing.assertAllTextFits
import app.tfdn.lirelle.core.testing.sampleBookDetail
import app.tfdn.lirelle.core.ui.R as UiR
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.annotation.GraphicsMode

/**
 * The book rating modal and editable rating chip fit in EN and FR on narrow phones and tablets up to 2x text size.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BookRatingFitTest(screen: String, language: String, fontScale: Float) {

    @get:Rule(order = 0)
    val device = DeviceRule(qualifiers = "$language-$screen", fontScale = fontScale)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `editable rating chip and modal texts fit without clipping`() {
        val book = sampleBookDetail(id = "12").copy(rating = 3.5f, canRate = true, halfStarRatings = true)
        compose.setContent {
            LirelleTheme {
                FactsBlock(book = book, ratings = true, onEditRating = {})
            }
        }
        val texts = compose.assertAllTextFits()
        assertThat(texts.filter { it.isEllipsized }).isEmpty()
    }

    @Test
    fun `rating modal texts fit with error shown`() {
        compose.setContent {
            LirelleTheme {
                BookRatingModal(
                    title = "Le Comte de Monte-Cristo",
                    rating = 3.5f,
                    halfStars = true,
                    saving = false,
                    error = true,
                    onRate = {},
                    onDismiss = {},
                )
            }
        }
        val clear = compose.activity.getString(UiR.string.star_rating_clear)
        val close = compose.activity.getString(R.string.book_rating_close)
        val texts = compose.assertAllTextFits(wrappingLabels = setOf(clear, close))
        assertThat(texts.filter { it.isEllipsized }).isEmpty()
    }

    companion object {
        @JvmStatic
        @Parameters(name = "{0} {1} x{2}")
        fun cases(): List<Array<Any>> = listOf("w320dp-h640dp", "w411dp-h891dp", "w1280dp-h800dp").flatMap { screen ->
            listOf("en", "fr").flatMap { language ->
                listOf(1.0f, 2.0f).map { scale -> arrayOf<Any>(screen, language, scale) }
            }
        }
    }
}
