package app.tfdn.lirelle.core.network

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.parseUrl
import kotlinx.serialization.json.Json

/**
 * Per-profile credential provider for iOS Ktor Darwin clients.
 *
 * Credentials are only attached to requests whose origin (`scheme`, `host`, effective `port`)
 * matches [serverUrl], preventing credential leaks to third-party or redirect targets.
 */
interface IosSessionAuthorizer {
    /** Base URL of the profile's server (credentials are restricted to this origin). */
    val serverUrl: String

    /** Returns the `(headerName, headerValue)` credential to attach, or null when unauthenticated. */
    suspend fun authHeader(): Pair<String, String>?

    /**
     * Called once after a `401 Unauthorized` from [serverUrl] with [sentHeaderValue].
     * Returns true when a fresh credential is now available and the request should be retried once.
     */
    suspend fun onUnauthorized(sentHeaderValue: String?): Boolean = false

    /**
     * Optionally rewrites a same-origin [URLBuilder] before sending (for example Kavita's image, page,
     * and PDF routes that require the API key as a query parameter in addition to the header).
     */
    fun rewriteSameOriginUrl(url: URLBuilder) = Unit

    /** Request/socket timeout in milliseconds for long file transfers (EPUB/comic/audio downloads). */
    val longTransferTimeoutMs: Long get() = DefaultLongTransferTimeoutMs
}

/**
 * Builds an authenticated Ktor Darwin [HttpClient] that attaches [authorizer]'s header on same-origin
 * requests and performs a single retry after `401` when [IosSessionAuthorizer.onUnauthorized] succeeds.
 */
fun newIosAuthenticatedKtorClient(
    agent: UserAgent,
    authorizer: IosSessionAuthorizer,
    json: Json? = DefaultKtorJson,
    followRedirects: Boolean = true,
    requestTimeoutMs: Long = DefaultRequestTimeoutMs,
): HttpClient {
    val client = newIosKtorClient(
        agent = agent,
        json = json,
        followRedirects = followRedirects,
        requestTimeoutMs = requestTimeoutMs,
    )
    client.plugin(HttpSend).intercept { request ->
        val serverOrigin = parseUrl(authorizer.serverUrl)
        val requestUrl = request.url.build()
        val sameOrigin = serverOrigin != null && isSameOrigin(requestUrl, serverOrigin)
        var sentValue: String? = null
        if (sameOrigin) {
            val header = authorizer.authHeader()
            if (header != null && !request.headers.contains(header.first)) {
                request.headers.append(header.first, header.second)
                sentValue = header.second
            }
            authorizer.rewriteSameOriginUrl(request.url)
        }
        val firstCall = execute(request)
        if (sameOrigin && firstCall.response.status == HttpStatusCode.Unauthorized) {
            if (authorizer.onUnauthorized(sentValue)) {
                val refreshed = authorizer.authHeader()
                if (refreshed != null) {
                    request.headers.remove(refreshed.first)
                    request.headers.append(refreshed.first, refreshed.second)
                    authorizer.rewriteSameOriginUrl(request.url)
                    return@intercept execute(request)
                }
            }
        }
        firstCall
    }
    return client
}

internal fun isSameOrigin(request: Url, server: Url): Boolean =
    request.protocol.name.equals(server.protocol.name, ignoreCase = true) &&
        request.host.equals(server.host, ignoreCase = true) &&
        request.port == server.port
