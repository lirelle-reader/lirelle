package app.tfdn.lirelle.feature.comics.page

import app.tfdn.lirelle.core.comics.settings.PageTransition
import kotlin.math.abs

/** Maximum black scrim alpha drawn over the spread staying underneath in [PageTransition.Cover]. */
internal const val CoverScrimAlpha = 0.25f

/**
 * How one of the three spread slots (`place` in `-1, 0, +1`) is drawn during a transition.
 *
 * @property translationX horizontal offset in pixels from the viewport origin.
 * @property alpha slot opacity in `0f..1f`.
 * @property scrimAlpha opacity of the darkening scrim painted over the spread (`0f` when none).
 * @property edgeShadow whether the slot casts a subtle shadow on its edge while sliding over another spread.
 */
internal data class SpreadSlotVisual(
    val translationX: Float,
    val alpha: Float,
    val scrimAlpha: Float = 0f,
    val edgeShadow: Boolean = false,
)

/**
 * Constant draw order of a slot for a given [transition]: higher values draw on top.
 *
 * Because this depends only on [transition] and [place], slots never relayout during a transition animation.
 */
internal fun slotZIndex(transition: PageTransition, place: Int): Float = when (transition) {
    PageTransition.Slide -> 0f
    PageTransition.Cover -> (place + 1).toFloat()
    PageTransition.Fade -> if (place == 0) 0f else 1f
    PageTransition.None -> if (place == 0) 1f else 0f
}

/**
 * Whether slots paint an opaque background behind their pages so letterbox margins do not bleed onto a spread
 * underneath during [PageTransition.Cover] or dip brightness mid-way through [PageTransition.Fade].
 */
internal fun slotHasOpaqueBackground(transition: PageTransition): Boolean =
    transition == PageTransition.Cover || transition == PageTransition.Fade

/**
 * Visual properties of the slot at [place] (`-1` previous, `0` current, `+1` next) when the slide is at
 * [rawOffset] pixels and [step] is the signed distance to the next spread (`nextPlace`).
 */
internal fun slotVisual(
    transition: PageTransition,
    place: Int,
    rawOffset: Float,
    step: Float,
    room: SlideRoom,
): SpreadSlotVisual {
    val progress = if (step == 0f) 0f else (rawOffset / -step).coerceIn(-1f, 1f)
    return when (transition) {
        PageTransition.Slide -> SpreadSlotVisual(translationX = rawOffset + place * step, alpha = 1f)
        PageTransition.Cover -> coverVisual(place, rawOffset, step, progress, room)
        PageTransition.Fade -> fadeVisual(place, step, progress, room)
        PageTransition.None -> SpreadSlotVisual(
            translationX = if (place == 0) 0f else place * step,
            alpha = if (place == 0) 1f else 0f,
        )
    }
}

private fun coverVisual(
    place: Int,
    rawOffset: Float,
    step: Float,
    progress: Float,
    room: SlideRoom,
): SpreadSlotVisual = when {
    progress > 0f && room.forward -> when (place) {
        0 -> SpreadSlotVisual(translationX = 0f, alpha = 1f, scrimAlpha = CoverScrimAlpha * progress)
        1 -> SpreadSlotVisual(translationX = rawOffset + step, alpha = 1f, edgeShadow = true)
        else -> SpreadSlotVisual(translationX = place * step, alpha = 0f)
    }
    progress < 0f && room.back -> when (place) {
        -1 -> SpreadSlotVisual(translationX = 0f, alpha = 1f, scrimAlpha = CoverScrimAlpha * (1f - abs(progress)))
        0 -> SpreadSlotVisual(translationX = rawOffset, alpha = 1f, edgeShadow = true)
        else -> SpreadSlotVisual(translationX = place * step, alpha = 0f)
    }
    // At rest or pulling against a resisting edge (first/last spread): keep tactile bounce on the current spread,
    // and keep hidden neighbours off-viewport so they never intercept pointer hit-testing.
    else -> SpreadSlotVisual(
        translationX = if (place == 0) rawOffset else place * step,
        alpha = if (place == 0) 1f else 0f,
    )
}

private fun fadeVisual(place: Int, step: Float, progress: Float, room: SlideRoom): SpreadSlotVisual = when {
    progress > 0f && room.forward -> when (place) {
        0 -> SpreadSlotVisual(translationX = 0f, alpha = 1f)
        1 -> SpreadSlotVisual(translationX = 0f, alpha = progress)
        else -> SpreadSlotVisual(translationX = place * step, alpha = 0f)
    }
    progress < 0f && room.back -> when (place) {
        0 -> SpreadSlotVisual(translationX = 0f, alpha = 1f)
        -1 -> SpreadSlotVisual(translationX = 0f, alpha = abs(progress))
        else -> SpreadSlotVisual(translationX = place * step, alpha = 0f)
    }
    else -> SpreadSlotVisual(
        translationX = if (place == 0) 0f else place * step,
        alpha = if (place == 0) 1f else 0f,
    )
}
