package app.tfdn.lirelle.feature.comics.page

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import app.tfdn.lirelle.core.comics.PageState
import app.tfdn.lirelle.core.comics.settings.ComicSettings
import app.tfdn.lirelle.core.comics.settings.Direction
import app.tfdn.lirelle.core.comics.settings.PageTransition
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.feature.comics.ComicNavigation
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.TestScope
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Verifies tap and swipe page turns under each [PageTransition] mode in [ComicSpreadView].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class ComicSpreadTransitionTest {

    @get:Rule(order = 0)
    val images = PageImages()

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val recording = RecordingNavigation()
    private var state by mutableStateOf(album(spreadIndex = 5))

    private val navigation = object : ComicNavigation by recording {
        override fun next() {
            recording.next()
            if (state.spreadIndex < state.spreads.lastIndex) {
                state = state.copy(spreadIndex = state.spreadIndex + 1, forward = true)
            }
        }

        override fun previous() {
            recording.previous()
            if (state.spreadIndex > 0) {
                state = state.copy(spreadIndex = state.spreadIndex - 1, forward = false)
            }
        }
    }

    private fun show(transition: PageTransition) {
        state = album(spreadIndex = 5, settings = ComicSettings(pageTransition = transition))
        compose.setContent {
            LirelleTheme { ComicSpreadView(state, navigation, onToggleBars = {}) }
        }
        compose.waitForIdle()
    }

    @Test
    fun `none turns immediately on tap without waiting for an animation`() {
        show(PageTransition.None)
        compose.mainClock.autoAdvance = false

        val viewport = compose.viewport()
        compose.onNodeWithTag(ComicSpreadTag).performTouchInput {
            click(Offset(viewport.width * 0.9f, viewport.height * 0.5f))
        }
        compose.mainClock.advanceTimeByFrame()

        assertThat(recording.calls).containsExactly("next")
        assertThat(state.spreadIndex).isEqualTo(6)
    }

    @Test
    fun `none still turns on a horizontal swipe`() {
        show(PageTransition.None)

        val viewport = compose.viewport()
        compose.onNodeWithTag(ComicSpreadTag).performTouchInput {
            swipe(
                start = Offset(viewport.width * 0.85f, viewport.height * 0.5f),
                end = Offset(viewport.width * 0.15f, viewport.height * 0.5f),
                durationMillis = 200,
            )
        }
        compose.waitForIdle()

        assertThat(recording.calls).containsExactly("next")
        assertThat(state.spreadIndex).isEqualTo(6)
    }

    @Test
    fun `cover turns cleanly on tap and swipe`() {
        show(PageTransition.Cover)

        val viewport = compose.viewport()
        compose.onNodeWithTag(ComicSpreadTag).performTouchInput {
            click(Offset(viewport.width * 0.9f, viewport.height * 0.5f))
        }
        compose.waitForIdle()
        assertThat(state.spreadIndex).isEqualTo(6)

        compose.onNodeWithTag(ComicSpreadTag).performTouchInput {
            swipe(
                start = Offset(viewport.width * 0.15f, viewport.height * 0.5f),
                end = Offset(viewport.width * 0.85f, viewport.height * 0.5f),
                durationMillis = 200,
            )
        }
        compose.waitForIdle()
        assertThat(state.spreadIndex).isEqualTo(5)
        assertThat(recording.calls).containsExactly("next", "previous").inOrder()
    }

    @Test
    fun `fade turns cleanly on tap and swipe`() {
        show(PageTransition.Fade)

        val viewport = compose.viewport()
        compose.onNodeWithTag(ComicSpreadTag).performTouchInput {
            click(Offset(viewport.width * 0.9f, viewport.height * 0.5f))
        }
        compose.waitForIdle()
        assertThat(state.spreadIndex).isEqualTo(6)

        compose.onNodeWithTag(ComicSpreadTag).performTouchInput {
            swipe(
                start = Offset(viewport.width * 0.15f, viewport.height * 0.5f),
                end = Offset(viewport.width * 0.85f, viewport.height * 0.5f),
                durationMillis = 200,
            )
        }
        compose.waitForIdle()
        assertThat(state.spreadIndex).isEqualTo(5)
        assertThat(recording.calls).containsExactly("next", "previous").inOrder()
    }

    @Test
    fun `hidden cover and fade neighbours do not intercept Retry button taps on the visible failed page`() {
        val failed = PageState.Failed(ApiError.ServerFailed)
        state = album(
            spreadIndex = 5,
            pages = mapOf(4 to failed, 5 to failed, 6 to failed),
            settings = ComicSettings(pageTransition = PageTransition.Cover),
        )
        compose.setContent {
            LirelleTheme { ComicSpreadView(state, navigation, onToggleBars = {}) }
        }
        listOf(PageTransition.Cover, PageTransition.Fade).forEach { mode ->
            recording.calls.clear()
            state = state.copy(settings = state.settings.copy(pageTransition = mode))
            compose.waitForIdle()

            compose.onNodeWithText("Try again").performClick()
            compose.waitForIdle()

            assertThat(recording.calls).containsExactly("retry 5")
        }
    }

    @Test
    fun `none backward turn keeps pending count so panel-by-panel records Arriving Last`() {
        val slide = SpreadSlide(index = 5)
        val lane = SlideLane(
            width = 1000f,
            gap = 0f,
            direction = Direction.LeftToRight,
            room = SlideRoom(back = true, forward = true),
            flingVelocity = 400f,
            transition = PageTransition.None,
        )
        val sliding = SpreadSliding(slide, index = 5, lane = lane, navigation = recording, scope = TestScope())

        sliding.turn(Turn.Back)

        assertThat(sliding.pending).isEqualTo(-1)
        assertThat(recording.calls).containsExactly("previous")
        // Once the reader follows to spread 4, the offset returns to 0 with no pending turns.
        val after = SpreadSliding(slide, index = 4, lane = lane, navigation = recording, scope = TestScope())
        after.follow()
        assertThat(after.offset).isEqualTo(0f)
        assertThat(after.pending).isEqualTo(0)
    }
}
