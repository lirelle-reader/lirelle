package app.tfdn.lirelle.source.bookorbit.network

import app.tfdn.lirelle.core.network.ApiResult
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * What the open profile's server says it can do: the `features` of `GET app-info`. A BookOrbit server refuses a
 * parameter it does not know, so what a later version added is sent only to a server that announces it.
 *
 * Asked once and kept for the profile's session: a server upgraded meanwhile is seen at the next start of the
 * app. A read that failed keeps nothing, so the next question asks again; until then the server has no feature.
 */
internal class ServerFeatures(
    private val api: ApiProvider<AccountApi>,
    private val errors: ErrorMapper,
    private val serverUrl: () -> String?,
) {
    private val reading = Mutex()

    @Volatile
    private var announced: Set<String>? = null

    suspend fun has(feature: String): Boolean = feature in all()

    /** All features announced by the server, empty when the server could not be asked. */
    suspend fun all(): Set<String> = (announced ?: read()).orEmpty()

    private suspend fun read(): Set<String>? = reading.withLock {
        announced ?: ask()?.also { announced = it }
    }

    private suspend fun ask(): Set<String>? {
        val url = serverUrl() ?: return null
        val answer = errors.call(CallKind.Authenticated) { api.forServer(url).appInfo().features.toSet() }
        return (answer as? ApiResult.Success)?.value
    }

    companion object {
        /** Since 3.10.0: linked books are editions of one work, and the books of an author can be folded. */
        const val BookEditions = "book-editions"

        /** Since 3.11.0: personal ratings accept half-star increments (`0.5..5`) and expose `ratingExact`. */
        const val HalfStarRatings = "half-star-ratings"

        /** Since 3.11.0: any reader with viewer access can rate a book via `PATCH /books/:id/personal-rating`. */
        const val PersonalBookRating = "personal-book-rating"

        /** Since 3.11.0: series distinguish volumes, chapters, and issues, and `series/:id/books` accepts `unit`. */
        const val SeriesUnits = "series-units"

        /** Since 3.11.0: chapters and issues are ordered run by run (`seriesVolumeIndex`, e.g. `v2 #1`). */
        const val SeriesRuns = "series-runs"
    }
}
