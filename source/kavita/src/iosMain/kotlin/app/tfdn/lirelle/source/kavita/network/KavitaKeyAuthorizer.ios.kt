package app.tfdn.lirelle.source.kavita.network

import app.tfdn.lirelle.core.network.IosSessionAuthorizer
import app.tfdn.lirelle.core.session.Credential
import app.tfdn.lirelle.core.session.Session
import app.tfdn.lirelle.core.session.profile.ProfileSession
import io.ktor.http.URLBuilder
import io.ktor.http.encodedPath
import okio.IOException

internal const val ApiKeyParameter = "apiKey"

/**
 * iOS [IosSessionAuthorizer] for Kavita: attaches `x-api-key` to same-origin requests, appends the
 * `apiKey` query parameter on Kavita's image/page/PDF routes, and marks the profile expired on 401.
 */
internal class KavitaKeyAuthorizer(private val session: ProfileSession) : IosSessionAuthorizer {

    override val serverUrl: String
        get() = session.session.value.serverUrl

    override suspend fun authHeader(): Pair<String, String> {
        val signInNeeded = session.signInNeeded.value
        val known = session.session.value
        if (signInNeeded) throw IOException("The key was refused: nothing is asked in the profile's name")
        return ApiKeyHeader to known.key().key
    }

    override suspend fun onUnauthorized(sentHeaderValue: String?): Boolean {
        val held = session.session.value.key()
        if (held.key == sentHeaderValue) session.expire(refused = held)
        val signInNeeded = session.signInNeeded.value
        val now = session.session.value.key()
        if (signInNeeded || now.key == sentHeaderValue) {
            throw IOException("The server refused the key: nothing is asked in the profile's name")
        }
        return true
    }

    override fun rewriteSameOriginUrl(url: URLBuilder) {
        val path = url.encodedPath
        if (!carriesKey(path)) return
        val signInNeeded = session.signInNeeded.value
        val key = (session.session.value.credential as? Credential.ApiKey)?.key
        if (signInNeeded || key == null) return
        url.parameters.remove(ApiKeyParameter)
        url.parameters.append(ApiKeyParameter, key)
    }

    private fun carriesKey(path: String): Boolean =
        path.contains(ImageRoutes) || path.endsWith(PageRoute) || path.endsWith(PdfRoute)

    private fun Session.key(): Credential.ApiKey =
        credential as? Credential.ApiKey ?: throw IOException("The session holds no key: nothing is asked in its name")

    private companion object {
        const val ImageRoutes = "/api/Image/"
        const val PageRoute = "/api/Reader/image"
        const val PdfRoute = "/api/Reader/pdf"
    }
}
