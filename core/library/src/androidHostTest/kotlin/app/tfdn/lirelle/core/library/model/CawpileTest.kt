package app.tfdn.lirelle.core.library.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CawpileTest {

    @Test
    fun cawpileScoreComputesOneDecimalAverage() {
        assertThat(cawpileScore(CawpileScores(1, 1, 1, 1, 1, 1, 1))).isEqualTo(1.0)
        assertThat(cawpileScore(CawpileScores(10, 10, 10, 10, 10, 10, 10))).isEqualTo(10.0)
        // 62 / 7 = 8.8571... -> 8.9
        assertThat(cawpileScore(CawpileScores(9, 10, 9, 8, 9, 8, 9))).isEqualTo(8.9)
        // 60 / 7 = 8.5714... -> 8.6
        assertThat(cawpileScore(CawpileScores(9, 9, 9, 8, 9, 8, 8))).isEqualTo(8.6)
        // 50 / 7 = 7.1428... -> 7.1
        assertThat(cawpileScore(CawpileScores(7, 7, 7, 7, 7, 7, 8))).isEqualTo(7.1)
    }

    @Test
    fun cawpileStarsHalfStarFormulaMatchesBookOrbit() {
        assertThat(cawpileStars(1.0, halfStars = true)).isEqualTo(0.5f)
        assertThat(cawpileStars(1.4, halfStars = true)).isEqualTo(0.5f)
        assertThat(cawpileStars(1.6, halfStars = true)).isEqualTo(1.0f)
        assertThat(cawpileStars(7.0, halfStars = true)).isEqualTo(3.5f)
        assertThat(cawpileStars(8.6, halfStars = true)).isEqualTo(4.5f)
        assertThat(cawpileStars(8.9, halfStars = true)).isEqualTo(4.5f)
        assertThat(cawpileStars(9.0, halfStars = true)).isEqualTo(4.5f)
        assertThat(cawpileStars(9.5, halfStars = true)).isEqualTo(5.0f)
        assertThat(cawpileStars(10.0, halfStars = true)).isEqualTo(5.0f)
    }

    @Test
    fun cawpileStarsWholeStarBandingMatchesBookOrbit() {
        assertThat(cawpileStars(1.0, halfStars = false)).isEqualTo(1f)
        assertThat(cawpileStars(2.2, halfStars = false)).isEqualTo(1f)
        assertThat(cawpileStars(2.3, halfStars = false)).isEqualTo(2f)
        assertThat(cawpileStars(4.5, halfStars = false)).isEqualTo(2f)
        assertThat(cawpileStars(4.6, halfStars = false)).isEqualTo(3f)
        assertThat(cawpileStars(6.9, halfStars = false)).isEqualTo(3f)
        assertThat(cawpileStars(7.0, halfStars = false)).isEqualTo(4f)
        assertThat(cawpileStars(8.9, halfStars = false)).isEqualTo(4f)
        assertThat(cawpileStars(9.0, halfStars = false)).isEqualTo(5f)
        assertThat(cawpileStars(10.0, halfStars = false)).isEqualTo(5f)
    }

    @Test
    fun cawpileStarsChangedByHandDetectsOverrideAndClear() {
        val rating = CawpileRating(CawpileVariant.Fiction, CawpileScores(9, 10, 9, 8, 9, 8, 9))
        assertThat(rating.score).isEqualTo(8.9)
        assertThat(cawpileStarsChangedByHand(null, 4.5f, halfStars = true)).isFalse()
        assertThat(cawpileStarsChangedByHand(rating, 4.5f, halfStars = true)).isFalse()
        assertThat(cawpileStarsChangedByHand(rating, 5.0f, halfStars = true)).isTrue()
        assertThat(cawpileStarsChangedByHand(rating, null, halfStars = true)).isTrue()
        assertThat(cawpileStarsChangedByHand(rating, 4.0f, halfStars = false)).isFalse()
        assertThat(cawpileStarsChangedByHand(rating, 5.0f, halfStars = false)).isTrue()
    }

    @Test
    fun formatCawpileScoreFormatsTenPlainAndOthersToOneDecimal() {
        assertThat(formatCawpileScore(10.0, "en-US")).isEqualTo("10")
        assertThat(formatCawpileScore(10.0, "fr-FR")).isEqualTo("10")
        assertThat(formatCawpileScore(8.9, "en-US")).isEqualTo("8.9")
        assertThat(formatCawpileScore(8.9, "fr-FR")).isEqualTo("8,9")
        assertThat(formatCawpileScore(7.0, "en-US")).isEqualTo("7.0")
        assertThat(formatCawpileScore(7.0, "fr-FR")).isEqualTo("7,0")
    }

    @Test
    fun scoresValidityAndSlotAccess() {
        val scores = CawpileScores(1, 2, 3, 4, 5, 6, 7)
        assertThat(scores.isValid()).isTrue()
        assertThat(scores[CawpileSlot.C]).isEqualTo(1)
        assertThat(scores[CawpileSlot.E]).isEqualTo(7)
        assertThat(scores.with(CawpileSlot.P, 10).p).isEqualTo(10)
        assertThat(scores.with(CawpileSlot.C, 0).isValid()).isFalse()
        assertThat(scores.with(CawpileSlot.E, 11).isValid()).isFalse()
    }
}
