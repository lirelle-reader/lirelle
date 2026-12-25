package app.tfdn.lirelle.feature.comics.page

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import app.tfdn.lirelle.core.comics.settings.ComicSettings
import app.tfdn.lirelle.core.comics.settings.PageTransition
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.feature.comics.ComicNavigation
import com.google.common.truth.Truth.assertThat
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
}
