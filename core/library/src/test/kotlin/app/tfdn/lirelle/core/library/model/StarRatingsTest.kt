package app.tfdn.lirelle.core.library.model

import com.google.common.truth.Truth.assertThat
import java.util.Locale
import org.junit.Test

class StarRatingsTest {

    @Test
    fun `normalizeRating keeps whole and half stars and drops out-of-range values`() {
        assertThat(normalizeRating(null)).isNull()
        assertThat(normalizeRating(Double.NaN)).isNull()
        assertThat(normalizeRating(Double.POSITIVE_INFINITY)).isNull()
        assertThat(normalizeRating(0.0)).isNull()
        assertThat(normalizeRating(0.4)).isNull()
        assertThat(normalizeRating(5.5)).isNull()

        assertThat(normalizeRating(0.5)).isEqualTo(0.5f)
        assertThat(normalizeRating(3.5)).isEqualTo(3.5f)
        assertThat(normalizeRating(4.0)).isEqualTo(4f)
        assertThat(normalizeRating(5.0)).isEqualTo(5f)
        assertThat(normalizeRating(3.49)).isEqualTo(3.5f)
    }

    @Test
    fun `normalizeRating in whole-star mode rejects half below one and rounds to integers`() {
        assertThat(normalizeRating(0.5, halfStars = false)).isNull()
        assertThat(normalizeRating(3.5, halfStars = false)).isEqualTo(4f)
        assertThat(normalizeRating(4.0, halfStars = false)).isEqualTo(4f)
    }

    @Test
    fun `clampRating clamps and snaps user ratings for half-star and whole-star modes`() {
        assertThat(clampRating(9f, halfStars = true)).isEqualTo(5f)
        assertThat(clampRating(0f, halfStars = true)).isEqualTo(0.5f)
        assertThat(clampRating(3.5f, halfStars = true)).isEqualTo(3.5f)
        assertThat(clampRating(Float.NaN, halfStars = true)).isEqualTo(0.5f)

        assertThat(clampRating(9f, halfStars = false)).isEqualTo(5f)
        assertThat(clampRating(0.5f, halfStars = false)).isEqualTo(1f)
        assertThat(clampRating(3.5f, halfStars = false)).isEqualTo(4f)
    }

    @Test
    fun `formatRating omits trailing zero and follows locale decimal separator`() {
        assertThat(formatRating(4f, Locale.FRENCH)).isEqualTo("4")
        assertThat(formatRating(3.5f, Locale.FRENCH)).isEqualTo("3,5")
        assertThat(formatRating(3.5f, Locale.US)).isEqualTo("3.5")
        assertThat(formatRating(0.5f, Locale.FRENCH)).isEqualTo("0,5")
    }

    @Test
    fun `nextStarRating cycles whole to half to null when half stars are enabled`() {
        assertThat(nextStarRating(null, star = 4, halfStars = true)).isEqualTo(4f)
        assertThat(nextStarRating(4f, star = 4, halfStars = true)).isEqualTo(3.5f)
        assertThat(nextStarRating(3.5f, star = 4, halfStars = true)).isNull()
        assertThat(nextStarRating(3.5f, star = 2, halfStars = true)).isEqualTo(2f)
        assertThat(nextStarRating(1f, star = 1, halfStars = true)).isEqualTo(0.5f)
        assertThat(nextStarRating(0.5f, star = 1, halfStars = true)).isNull()
    }

    @Test
    fun `nextStarRating toggles whole to null when half stars are off`() {
        assertThat(nextStarRating(null, star = 4, halfStars = false)).isEqualTo(4f)
        assertThat(nextStarRating(4f, star = 4, halfStars = false)).isNull()
        assertThat(nextStarRating(4f, star = 3, halfStars = false)).isEqualTo(3f)
    }

    @Test
    fun `ratingFromFraction maps horizontal drag across stars`() {
        assertThat(ratingFromFraction(0f, halfStars = true)).isEqualTo(0.5f)
        assertThat(ratingFromFraction(0.05f, halfStars = true)).isEqualTo(0.5f)
        assertThat(ratingFromFraction(0.15f, halfStars = true)).isEqualTo(1f)
        assertThat(ratingFromFraction(0.65f, halfStars = true)).isEqualTo(3.5f)
        assertThat(ratingFromFraction(1f, halfStars = true)).isEqualTo(5f)
        assertThat(ratingFromFraction(1.4f, halfStars = true)).isEqualTo(5f)

        assertThat(ratingFromFraction(0f, halfStars = false)).isEqualTo(1f)
        assertThat(ratingFromFraction(0.25f, halfStars = false)).isEqualTo(2f)
        assertThat(ratingFromFraction(1f, halfStars = false)).isEqualTo(5f)
    }
}
