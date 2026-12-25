package app.tfdn.lirelle.feature.comics.page

import app.tfdn.lirelle.core.comics.settings.PageTransition
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SpreadTransitionTest {

    private val both = SlideRoom(back = true, forward = true)
    private val first = SlideRoom(back = false, forward = true)
    private val last = SlideRoom(back = true, forward = false)

    @Test
    fun `slide places all three spreads side by side`() {
        val step = 1016f
        val offset = -508f

        assertThat(slotVisual(PageTransition.Slide, -1, offset, step, both))
            .isEqualTo(SpreadSlotVisual(translationX = -1524f, alpha = 1f))
        assertThat(slotVisual(PageTransition.Slide, 0, offset, step, both))
            .isEqualTo(SpreadSlotVisual(translationX = -508f, alpha = 1f))
        assertThat(slotVisual(PageTransition.Slide, 1, offset, step, both))
            .isEqualTo(SpreadSlotVisual(translationX = 508f, alpha = 1f))
        assertThat(slotHasOpaqueBackground(PageTransition.Slide)).isFalse()
    }

    @Test
    fun `cover forward slides next spread over fixed current spread with scrim`() {
        val step = 1000f
        val offset = -500f // progress = +0.5

        val prev = slotVisual(PageTransition.Cover, -1, offset, step, both)
        val curr = slotVisual(PageTransition.Cover, 0, offset, step, both)
        val next = slotVisual(PageTransition.Cover, 1, offset, step, both)

        assertThat(prev.alpha).isEqualTo(0f)
        assertThat(curr).isEqualTo(
            SpreadSlotVisual(translationX = 0f, alpha = 1f, scrimAlpha = CoverScrimAlpha * 0.5f),
        )
        assertThat(next).isEqualTo(SpreadSlotVisual(translationX = 500f, alpha = 1f, edgeShadow = true))
        assertThat(slotZIndex(PageTransition.Cover, 1)).isGreaterThan(slotZIndex(PageTransition.Cover, 0))
        assertThat(slotHasOpaqueBackground(PageTransition.Cover)).isTrue()
    }

    @Test
    fun `cover backward slides current spread away to reveal previous spread underneath`() {
        val step = 1000f
        val offset = 500f // progress = -0.5

        val prev = slotVisual(PageTransition.Cover, -1, offset, step, both)
        val curr = slotVisual(PageTransition.Cover, 0, offset, step, both)
        val next = slotVisual(PageTransition.Cover, 1, offset, step, both)

        assertThat(prev).isEqualTo(
            SpreadSlotVisual(translationX = 0f, alpha = 1f, scrimAlpha = CoverScrimAlpha * 0.5f),
        )
        assertThat(curr).isEqualTo(SpreadSlotVisual(translationX = 500f, alpha = 1f, edgeShadow = true))
        assertThat(next.alpha).isEqualTo(0f)
        assertThat(slotZIndex(PageTransition.Cover, 0)).isGreaterThan(slotZIndex(PageTransition.Cover, -1))
    }

    @Test
    fun `cover works in RTL where step is negative`() {
        val step = -1000f
        val offset = 400f // forward in RTL -> progress = +0.4

        val curr = slotVisual(PageTransition.Cover, 0, offset, step, both)
        val next = slotVisual(PageTransition.Cover, 1, offset, step, both)

        assertThat(curr.translationX).isEqualTo(0f)
        assertThat(curr.scrimAlpha).isWithin(0.001f).of(CoverScrimAlpha * 0.4f)
        assertThat(next.translationX).isEqualTo(-600f)
        assertThat(next.edgeShadow).isTrue()
    }

    @Test
    fun `cover preserves resisting edge bounce on first and last spread`() {
        val step = 1000f

        val onLast = slotVisual(PageTransition.Cover, 0, rawOffset = -120f, step = step, room = last)
        assertThat(onLast).isEqualTo(SpreadSlotVisual(translationX = -120f, alpha = 1f))

        val onFirst = slotVisual(PageTransition.Cover, 0, rawOffset = 120f, step = step, room = first)
        assertThat(onFirst).isEqualTo(SpreadSlotVisual(translationX = 120f, alpha = 1f))
    }

    @Test
    fun `fade crossfades incoming spread in place without horizontal shift`() {
        val step = 1000f

        // Forward half-way
        assertThat(slotVisual(PageTransition.Fade, 0, -500f, step, both))
            .isEqualTo(SpreadSlotVisual(translationX = 0f, alpha = 1f))
        assertThat(slotVisual(PageTransition.Fade, 1, -500f, step, both))
            .isEqualTo(SpreadSlotVisual(translationX = 0f, alpha = 0.5f))
        assertThat(slotVisual(PageTransition.Fade, -1, -500f, step, both).alpha).isEqualTo(0f)

        // Backward quarter-way
        assertThat(slotVisual(PageTransition.Fade, -1, 250f, step, both))
            .isEqualTo(SpreadSlotVisual(translationX = 0f, alpha = 0.25f))
        assertThat(slotVisual(PageTransition.Fade, 0, 250f, step, both))
            .isEqualTo(SpreadSlotVisual(translationX = 0f, alpha = 1f))
        assertThat(slotVisual(PageTransition.Fade, 1, 250f, step, both).alpha).isEqualTo(0f)

        // Neighbours draw above current so they fade in cleanly over an opaque background
        assertThat(slotZIndex(PageTransition.Fade, 1)).isGreaterThan(slotZIndex(PageTransition.Fade, 0))
        assertThat(slotZIndex(PageTransition.Fade, -1)).isGreaterThan(slotZIndex(PageTransition.Fade, 0))
        assertThat(slotHasOpaqueBackground(PageTransition.Fade)).isTrue()
    }

    @Test
    fun `none keeps current spread fixed and hides neighbours`() {
        val step = 1000f

        assertThat(slotVisual(PageTransition.None, 0, -400f, step, both))
            .isEqualTo(SpreadSlotVisual(translationX = 0f, alpha = 1f))
        assertThat(slotVisual(PageTransition.None, 1, -400f, step, both))
            .isEqualTo(SpreadSlotVisual(translationX = step, alpha = 0f))
        assertThat(slotVisual(PageTransition.None, -1, 400f, step, both))
            .isEqualTo(SpreadSlotVisual(translationX = -step, alpha = 0f))
    }

    @Test
    fun `hidden neighbours at rest stay off-viewport in cover and fade`() {
        val step = 1000f
        listOf(PageTransition.Cover, PageTransition.Fade).forEach { mode ->
            assertThat(slotVisual(mode, -1, 0f, step, both))
                .isEqualTo(SpreadSlotVisual(translationX = -step, alpha = 0f))
            assertThat(slotVisual(mode, 1, 0f, step, both))
                .isEqualTo(SpreadSlotVisual(translationX = step, alpha = 0f))
        }
    }

    @Test
    fun `transition durations match each mode`() {
        assertThat(transitionMillis(1000f, 1000f, PageTransition.None)).isEqualTo(0)
        assertThat(transitionMillis(1000f, 1000f, PageTransition.Fade)).isEqualTo(300)
        assertThat(transitionMillis(100f, 1000f, PageTransition.Fade)).isEqualTo(120)
        assertThat(transitionMillis(1000f, 1000f, PageTransition.Slide)).isEqualTo(280)
        assertThat(transitionMillis(1000f, 1000f, PageTransition.Cover)).isEqualTo(280)
    }
}
