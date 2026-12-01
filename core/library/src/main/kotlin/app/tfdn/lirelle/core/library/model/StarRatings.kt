package app.tfdn.lirelle.core.library.model

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Highest star rating a book or read can hold. */
const val MaxStarRating = 5

private const val MinHalfStar = 0.5
private const val MinWholeStar = 1.0
private const val HalfStepsPerStar = 2.0
private const val HalfStep = 0.5f

/**
 * Normalises a raw numeric rating from a server into the valid star scale (`0.5..5.0` by `0.5` when
 * [halfStars] is true, `1..5` integers otherwise). Returns null for null, non-finite, or out-of-range values.
 */
fun normalizeRating(value: Double?, halfStars: Boolean = true): Float? {
    if (value == null || !value.isFinite()) return null
    val min = if (halfStars) MinHalfStar else MinWholeStar
    if (value < min || value > MaxStarRating.toDouble()) return null
    return if (halfStars) {
        (value * HalfStepsPerStar).roundToInt().toFloat() / HalfStepsPerStar.toFloat()
    } else {
        value.roundToInt().toFloat()
    }
}

/**
 * Clamps and snaps a user-supplied rating onto the valid star scale (`0.5..5.0` by `0.5` when
 * [halfStars] is true, `1..5` integers otherwise).
 */
fun clampRating(value: Float, halfStars: Boolean = true): Float {
    val min = if (halfStars) MinHalfStar else MinWholeStar
    val clamped = if (value.isFinite()) value.toDouble().coerceIn(min, MaxStarRating.toDouble()) else min
    return if (halfStars) {
        (clamped * HalfStepsPerStar).roundToInt().toFloat() / HalfStepsPerStar.toFloat()
    } else {
        clamped.roundToInt().toFloat()
    }
}

/** Formats a star rating with at most one fractional digit (e.g. "4" or "3,5" in French, "3.5" in English). */
fun formatRating(rating: Float, locale: Locale): String =
    NumberFormat.getNumberInstance(locale).apply {
        maximumFractionDigits = 1
        minimumFractionDigits = 0
    }.format(rating)

/**
 * The next rating after tapping [star] (`1..5`) when the current rating is [current].
 *
 * When [halfStars] is true, tapping a star cycles whole → half → cleared (`n → n - 0.5 → null`), so whole-star
 * ratings stay a single tap while every star keeps a full touch target. Without [halfStars], tapping the chosen
 * star clears it.
 */
fun nextStarRating(current: Float?, star: Int, halfStars: Boolean): Float? {
    val whole = star.coerceIn(1, MaxStarRating).toFloat()
    if (!halfStars) return if (current == whole) null else whole
    val half = whole - HalfStep
    return when (current) {
        whole -> half
        half -> null
        else -> whole
    }
}

/**
 * The rating matching a horizontal position [fraction] (`0..1`, in reading direction) along the 5-star row.
 * Never returns null: dragging picks a value in `0.5..5.0` (or `1..5` when [halfStars] is false).
 */
fun ratingFromFraction(fraction: Float, halfStars: Boolean): Float {
    val clamped = fraction.coerceIn(0f, 1f)
    return if (halfStars) {
        val steps = ceil(clamped * MaxStarRating * 2f).toInt().coerceIn(1, MaxStarRating * 2)
        steps * HalfStep
    } else {
        ceil(clamped * MaxStarRating).toInt().coerceIn(1, MaxStarRating).toFloat()
    }
}
