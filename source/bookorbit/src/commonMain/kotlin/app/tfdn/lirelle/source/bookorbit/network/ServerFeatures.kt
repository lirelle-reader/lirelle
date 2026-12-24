package app.tfdn.lirelle.source.bookorbit.network

import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.bookorbit.network.dto.AppInfoDto
import io.ktor.http.isSuccess
import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.IOException

private val SemverPrefix = Regex("""^v?(\d+)\.(\d+)(?:\.(\d+))?""")

/**
 * What the open profile's server says it can do: the `version` and `features` of `GET app-info`. A BookOrbit
 * server refuses a parameter it does not know, so what a later version added is sent only to a server that
 * supports it.
 *
 * Asked once and kept for the profile's session: a server upgraded meanwhile is seen at the next start of the
 * app. A read that failed keeps nothing, so the next question asks again; until then the server has no feature.
 */
@OptIn(ExperimentalAtomicApi::class)
class ServerFeatures internal constructor(
    private val api: ApiProvider<AccountApi>,
    private val errors: ErrorMapper,
    private val serverUrl: () -> String?,
) {
    private val reading = Mutex()
    private val attestedLock = Mutex()

    @Volatile
    private var appInfo: AppInfoDto? = null

    private val attestedRoutes = AtomicReference(AttestedState.Unknown)

    suspend fun has(feature: String): Boolean = feature in all()

    /** All features announced by the server, empty when the server could not be asked. */
    suspend fun all(): Set<String> = info()?.features?.toSet().orEmpty()

    /** Since 3.11.0: comic and DjVu files accept page-level notes (`page: { page }`) on annotation routes. */
    suspend fun supportsPageNotes(): Boolean = isAtLeast(Version311Major, Version311Minor)

    /** Since 3.11.0: deleted books can be removed from reading history via `DELETE reading-history/:attemptId`. */
    suspend fun supportsHistoryRemoval(): Boolean = isAtLeast(Version311Major, Version311Minor)

    /**
     * Whether the connected BookOrbit server accepts unattested JWT requests on routes guarded by
     * `@RequireAppAttest()` upstream. Probed lazily once per profile session; transient/network failures
     * are not cached and retry on the next call.
     */
    suspend fun supportsAttestedRoutes(): Boolean =
        probeAttestedRoutesOutcome() == AttestedProbeOutcome.Unlocked

    /**
     * Same lazy probe as [supportsAttestedRoutes], preserving the distinction between a confirmed locked
     * server ([AttestedProbeOutcome.Locked]) and a transient probe failure ([AttestedProbeOutcome.Failed]).
     */
    internal suspend fun probeAttestedRoutesOutcome(): AttestedProbeOutcome {
        val cached = attestedRoutes.load()
        if (cached != AttestedState.Unknown) {
            return if (cached == AttestedState.Unlocked) {
                AttestedProbeOutcome.Unlocked
            } else {
                AttestedProbeOutcome.Locked
            }
        }
        return attestedLock.withLock {
            val current = attestedRoutes.load()
            if (current != AttestedState.Unknown) {
                return@withLock if (current == AttestedState.Unlocked) {
                    AttestedProbeOutcome.Unlocked
                } else {
                    AttestedProbeOutcome.Locked
                }
            }
            when (val outcome = probeAttested()) {
                AttestedProbeOutcome.Unlocked ->
                    if (attestedRoutes.compareAndSet(AttestedState.Unknown, AttestedState.Unlocked)) {
                        AttestedProbeOutcome.Unlocked
                    } else {
                        AttestedProbeOutcome.Locked
                    }
                AttestedProbeOutcome.Locked -> {
                    val _ = attestedRoutes.compareAndSet(AttestedState.Unknown, AttestedState.Locked)
                    AttestedProbeOutcome.Locked
                }
                is AttestedProbeOutcome.Failed ->
                    if (attestedRoutes.load() == AttestedState.Locked) AttestedProbeOutcome.Locked else outcome
            }
        }
    }

    /**
     * Records that attestation-gated routes are currently refused (e.g. if a server re-enables attestation
     * mid-session), preventing further calls for this profile session.
     */
    fun markAttestedRoutesLocked() {
        attestedRoutes.store(AttestedState.Locked)
    }

    internal sealed interface AttestedProbeOutcome {
        data object Unlocked : AttestedProbeOutcome
        data object Locked : AttestedProbeOutcome
        data class Failed(val error: ApiError) : AttestedProbeOutcome
    }

    private enum class AttestedState { Unknown, Unlocked, Locked }

    private suspend fun isAtLeast(major: Int, minor: Int): Boolean =
        info()?.version?.let { versionAtLeast(it, major, minor) } == true

    private suspend fun info(): AppInfoDto? = appInfo ?: reading.withLock {
        appInfo ?: run {
            val url = serverUrl() ?: return@run null
            val answer = errors.call(CallKind.Authenticated) { api.forServer(url).appInfo() }
            (answer as? ApiResult.Success)?.value
        }?.also { appInfo = it }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun probeAttested(): AttestedProbeOutcome {
        val url = serverUrl() ?: return AttestedProbeOutcome.Failed(ApiError.SessionExpired)
        val response = try {
            api.forServer(url).probeAttestedRoutes()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: IOException) {
            return AttestedProbeOutcome.Failed(errors.map(error, CallKind.Authenticated))
        } catch (error: Exception) {
            return AttestedProbeOutcome.Failed(errors.map(error, CallKind.Authenticated))
        }
        val status = response.status.value
        val body = if (response.status.isSuccess()) null else response.readErrorBody()
        return when {
            response.status.isSuccess() -> AttestedProbeOutcome.Unlocked
            status == HttpNotFound -> AttestedProbeOutcome.Locked
            status == HttpForbidden && errors.isAttestationErrorBody(body) -> AttestedProbeOutcome.Locked
            else -> AttestedProbeOutcome.Failed(
                errors.map(BookOrbitHttpException(status, body), CallKind.Authenticated),
            )
        }
    }

    companion object {
        private const val Version311Major = 3
        private const val Version311Minor = 11
        private const val HttpForbidden = 403
        private const val HttpNotFound = 404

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

        /** Since 3.13.0: optional CAWPILE ratings on books and reading history (`cawpile` fields and routes). */
        const val CawpileRatings = "cawpile-ratings"

        /** Since 3.13.0: CAWPILE scores convert to half-stars (`0.5..5.0`) rather than whole-star bands. */
        const val CawpileHalfStars = "cawpile-half-stars"

        /** Whether a server semantic version string such as `"3.11.0"` is at least `[major].[minor].0`. */
        internal fun versionAtLeast(version: String, major: Int, minor: Int): Boolean {
            val match = SemverPrefix.find(version.trim()) ?: return false
            val vMajor = match.groupValues[1].toIntOrNull() ?: return false
            val vMinor = match.groupValues[2].toIntOrNull() ?: return false
            return vMajor > major || (vMajor == major && vMinor >= minor)
        }
    }
}
