package app.tfdn.lirelle.source.bookorbit.network

import app.tfdn.lirelle.core.library.model.normalizeRating
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/**
 * Encodes a star rating for BookOrbit's rating endpoints: whole stars as JSON integers (`1..5`), half-stars
 * as decimals (`0.5, 1.5, …, 4.5`), and null as an explicit `{"rating": null}` so the field is cleared.
 */
internal fun ratingJson(stars: Float?): JsonObject = buildJsonObject {
    val value = when {
        stars == null -> JsonNull
        stars % 1f == 0f -> JsonPrimitive(stars.toInt())
        else -> JsonPrimitive(stars.toDouble())
    }
    put("rating", value)
}

/**
 * Ensures a rating written to BookOrbit respects the server's capabilities: whole stars and null pass straight
 * through without asking `app-info`; a half-star is kept only when the server announces `half-star-ratings`,
 * and otherwise rounded to the nearest whole star.
 */
internal suspend fun ServerFeatures.wireRating(stars: Float?): Float? {
    if (stars == null) return null
    val normalized = normalizeRating(stars.toDouble(), halfStars = true) ?: return null
    if (normalized % 1f == 0f) return normalized
    return if (has(ServerFeatures.HalfStarRatings)) {
        normalized
    } else {
        normalizeRating(normalized.toDouble(), halfStars = false)
    }
}
