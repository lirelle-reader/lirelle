package app.tfdn.lirelle.core.library.model

import app.tfdn.lirelle.core.ids.platform.formatDecimal
import kotlin.math.floor
import kotlin.math.roundToInt

/** Lowest valid score for a single CAWPILE criterion. */
const val CawpileScoreMin = 1

/** Highest valid score for a single CAWPILE criterion. */
const val CawpileScoreMax = 10

private const val CawpileSlotCount = 7
private const val TenthsPerUnit = 10.0
private const val HalfRoundOffset = 5
private const val BandFiveMin = 9.0
private const val BandFourMin = 7.0
private const val BandThreeMin = 4.6
private const val BandTwoMin = 2.3
private const val WholeFive = 5f
private const val WholeFour = 4f
private const val WholeThree = 3f
private const val WholeTwo = 2f
private const val WholeOne = 1f
private const val DecimalProbe = 1.5

/** Which set of criterion labels a CAWPILE rating uses. */
enum class CawpileVariant { Fiction, NonFiction }

/** The seven fixed CAWPILE criteria in canonical order. */
enum class CawpileSlot { C, A, W, P, I, L, E }

/** One whole number from [CawpileScoreMin] to [CawpileScoreMax] per CAWPILE criterion. */
data class CawpileScores(
    val c: Int,
    val a: Int,
    val w: Int,
    val p: Int,
    val i: Int,
    val l: Int,
    val e: Int,
) {
    operator fun get(slot: CawpileSlot): Int = when (slot) {
        CawpileSlot.C -> c
        CawpileSlot.A -> a
        CawpileSlot.W -> w
        CawpileSlot.P -> p
        CawpileSlot.I -> i
        CawpileSlot.L -> l
        CawpileSlot.E -> e
    }

    fun with(slot: CawpileSlot, value: Int): CawpileScores = when (slot) {
        CawpileSlot.C -> copy(c = value)
        CawpileSlot.A -> copy(a = value)
        CawpileSlot.W -> copy(w = value)
        CawpileSlot.P -> copy(p = value)
        CawpileSlot.I -> copy(i = value)
        CawpileSlot.L -> copy(l = value)
        CawpileSlot.E -> copy(e = value)
    }

    /** True when every slot is within `1..10`. */
    fun isValid(): Boolean = CawpileSlot.entries.all { get(it) in CawpileScoreMin..CawpileScoreMax }
}

/** A complete CAWPILE rating with its precomputed 1-decimal average [score]. */
data class CawpileRating(
    val variant: CawpileVariant,
    val scores: CawpileScores,
    val score: Double = cawpileScore(scores),
)

/** The result of saving or deleting a CAWPILE rating on a book or reading attempt. */
data class CawpileRatingResult(
    val rating: Float?,
    val cawpile: CawpileRating?,
)

/** Mean of the seven scores, rounded to one decimal place (matching `@bookorbit/types`). */
fun cawpileScore(scores: CawpileScores): Double {
    val sum = scores.c + scores.a + scores.w + scores.p + scores.i + scores.l + scores.e
    return ((sum * TenthsPerUnit) / CawpileSlotCount).roundToInt() / TenthsPerUnit
}

/**
 * Converts a CAWPILE [score] (`1.0..10.0`) into stars.
 *
 * When [halfStars] is true (`cawpile-half-stars`), rounds to a whole number and halves it (`0.5..5.0`).
 * Otherwise bands into whole stars (`9.0+ -> 5`, `7.0+ -> 4`, `4.6+ -> 3`, `2.3+ -> 2`, `< 2.3 -> 1`).
 */
fun cawpileStars(score: Double, halfStars: Boolean = true): Float {
    if (!halfStars) {
        return when {
            score >= BandFiveMin -> WholeFive
            score >= BandFourMin -> WholeFour
            score >= BandThreeMin -> WholeThree
            score >= BandTwoMin -> WholeTwo
            else -> WholeOne
        }
    }
    val tenths = (score * TenthsPerUnit).roundToInt()
        .coerceIn(CawpileScoreMin * TenthsPerUnit.toInt(), CawpileScoreMax * TenthsPerUnit.toInt())
    return (floor((tenths + HalfRoundOffset) / TenthsPerUnit).toInt() / 2f)
}

/**
 * True when a saved CAWPILE rating exists and the currently displayed [stars] differ from what
 * [cawpile] computes (including when stars were cleared manually).
 */
fun cawpileStarsChangedByHand(
    cawpile: CawpileRating?,
    stars: Float?,
    halfStars: Boolean = true,
): Boolean {
    if (cawpile == null) return false
    return stars != cawpileStars(cawpile.score, halfStars)
}

/** Formats a CAWPILE score with one decimal digit, or plain `"10"` for a perfect ten. */
fun formatCawpileScore(score: Double, localeTag: String): String {
    if (score >= CawpileScoreMax.toDouble()) {
        return formatDecimal(CawpileScoreMax.toDouble(), maxFractionDigits = 0, localeTag = localeTag)
    }
    val formatted = formatDecimal(score, maxFractionDigits = 1, localeTag = localeTag)
    val decimalSep = formatDecimal(DecimalProbe, maxFractionDigits = 1, localeTag = localeTag).getOrNull(1) ?: '.'
    if (decimalSep in formatted) return formatted
    val zero = formatDecimal(0.0, maxFractionDigits = 0, localeTag = localeTag)
    return "$formatted$decimalSep$zero"
}
