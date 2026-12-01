package app.tfdn.lirelle.core.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.testing.DeviceRule
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StarRatingTest {

    @get:Rule(order = 0)
    val device = DeviceRule(qualifiers = "fr-w411dp-h891dp", fontScale = 1.0f)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `display announces half-star rating in locale format`() {
        compose.setContent {
            LirelleTheme { StarRatingDisplay(rating = 3.5f) }
        }

        compose.onNodeWithTag(StarRatingRowTag).assertDoesNotExist()
        compose.onNode(
            androidx.compose.ui.test.hasContentDescription("Noté 3,5 sur 5"),
        ).assertIsDisplayed()
    }

    @Test
    fun `half-star tap cycles whole then half then cleared, and clear button clears immediately`() {
        var rating by mutableStateOf<Float?>(null)
        val emitted = mutableListOf<Float?>()

        compose.setContent {
            LirelleTheme {
                StarRatingInput(
                    rating = rating,
                    halfStars = true,
                    enabled = true,
                    onRate = {
                        emitted += it
                        rating = it
                    },
                )
            }
        }

        compose.onNodeWithTag(StarRatingClearTag).assertDoesNotExist()

        compose.onNodeWithTag(starRatingStarTag(4)).performClick()
        assertThat(rating).isEqualTo(4f)
        compose.onNodeWithTag(starRatingStarTag(4)).assertIsSelected()
        compose.onNodeWithTag(StarRatingClearTag).assertIsDisplayed()

        compose.onNodeWithTag(starRatingStarTag(4)).performClick()
        assertThat(rating).isEqualTo(3.5f)
        compose.onNodeWithTag(starRatingStarTag(4)).assertIsSelected()
        compose.onNodeWithTag(starRatingStarTag(4))
            .assertContentDescriptionEquals("Effacer la note")

        compose.onNodeWithTag(starRatingStarTag(4)).performClick()
        assertThat(rating).isNull()

        compose.onNodeWithTag(starRatingStarTag(3)).performClick()
        assertThat(rating).isEqualTo(3f)
        compose.onNodeWithTag(StarRatingClearTag).performClick()
        assertThat(rating).isNull()
        assertThat(emitted).containsExactly(4f, 3.5f, null, 3f, null).inOrder()
    }

    @Test
    fun `whole-star mode toggles selected star to null without offering half stars`() {
        var rating by mutableStateOf<Float?>(null)

        compose.setContent {
            LirelleTheme {
                StarRatingInput(
                    rating = rating,
                    halfStars = false,
                    enabled = true,
                    onRate = { rating = it },
                )
            }
        }

        compose.onNodeWithTag(starRatingStarTag(4)).performClick()
        assertThat(rating).isEqualTo(4f)
        compose.onNodeWithTag(starRatingStarTag(4)).performClick()
        assertThat(rating).isNull()
    }

    @Test
    fun `horizontal drag commits only once on release`() {
        var rating by mutableStateOf<Float?>(null)
        val emitted = mutableListOf<Float?>()

        compose.setContent {
            LirelleTheme {
                StarRatingInput(
                    rating = rating,
                    halfStars = true,
                    enabled = true,
                    onRate = {
                        emitted += it
                        rating = it
                    },
                )
            }
        }

        compose.onNodeWithTag(StarRatingRowTag).performTouchInput {
            down(Offset(width * 0.1f, centerY))
            moveTo(Offset(width * 0.4f, centerY))
            moveTo(Offset(width * 0.65f, centerY))
            up()
        }

        assertThat(emitted).containsExactly(3.5f)
        assertThat(rating).isEqualTo(3.5f)
    }
}
