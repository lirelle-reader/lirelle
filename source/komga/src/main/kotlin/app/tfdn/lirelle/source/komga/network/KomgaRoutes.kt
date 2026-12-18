package app.tfdn.lirelle.source.komga.network

import app.tfdn.lirelle.source.komga.network.dto.ApiKeyRequest
import app.tfdn.lirelle.source.komga.network.dto.UserDto
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType

/** The header a key goes in, on every route. */
internal const val ApiKeyHeader = "X-API-Key"

/**
 * The header that carries a session instead of a cookie: asked for empty, the server answers the session it opened
 * in it, and a request that carries it back is of that session.
 */
internal const val SessionHeader = "X-Auth-Token"

/** The cookie that carries a session in a browser: what a provider's sign-in leaves in the WebView. */
internal const val SessionCookie = "KOMGA-SESSION"

/** The providers' route, from the server's address: what the probe asks first. */
internal const val ProvidersRoute = "api/v1/oauth2/providers"

/** The account's route, from the server's address. */
internal const val AccountRoute = "api/v2/users/me"

/**
 * What is asked of a Komga server without a profile: what tells it from another server, and signing in — the
 * account read and a key made with the session the sign-in opened, the session ended, a key revoked with itself.
 * Answers are read whole ([HttpResponse]): their status and headers say as much as their body.
 */
internal class KomgaPublicApi(private val client: HttpClient) {

    /** Public: a JSON array of `{name, registrationId}`, empty when no provider is set up. */
    suspend fun providers(serverUrl: String): HttpResponse =
        client.get(komgaUrl(serverUrl, "api", "v1", "oauth2", "providers"))

    /** Streams the providers' answer so a huge non-Komga web page is never buffered whole in memory. */
    suspend fun <T> streamProviders(serverUrl: String, block: suspend (HttpResponse) -> T): T =
        client.prepareGet(komgaUrl(serverUrl, "api", "v1", "oauth2", "providers")).execute(block)

    /** Asked without credentials, by the probe: Komga refuses it with a Basic challenge. */
    suspend fun anonymousAccount(serverUrl: String): HttpResponse =
        client.get(komgaUrl(serverUrl, "api", "v2", "users", "me"))

    /** A header left null is not sent: a session goes in its header or its cookie, never both empty. */
    suspend fun account(
        serverUrl: String,
        authorization: String?,
        session: String?,
        cookie: String? = null,
    ): HttpResponse = client.get(komgaUrl(serverUrl, "api", "v2", "users", "me")) {
        authorization?.let { header(HttpHeaders.Authorization, it) }
        session?.let { header(SessionHeader, it) }
        cookie?.let { header(HttpHeaders.Cookie, it) }
    }

    /** Reads the account proven by a key the user pasted: Komga creates no session for it. */
    suspend fun accountWithKey(serverUrl: String, key: String): HttpResponse =
        client.get(komgaUrl(serverUrl, "api", "v2", "users", "me")) {
            header(ApiKeyHeader, key)
        }

    suspend fun createKey(
        serverUrl: String,
        authorization: String?,
        session: String?,
        cookie: String?,
        request: ApiKeyRequest,
    ): HttpResponse = client.post(komgaUrl(serverUrl, "api", "v2", "users", "me", "api-keys")) {
        authorization?.let { header(HttpHeaders.Authorization, it) }
        session?.let { header(SessionHeader, it) }
        cookie?.let { header(HttpHeaders.Cookie, it) }
        contentType(ContentType.Application.Json)
        setBody(request)
    }

    /** Ends the session the request carries, in its header or its cookie: 204. */
    suspend fun logout(
        serverUrl: String,
        session: String?,
        cookie: String? = null,
    ): HttpResponse = client.post(komgaUrl(serverUrl, "api", "logout")) {
        session?.let { header(SessionHeader, it) }
        cookie?.let { header(HttpHeaders.Cookie, it) }
    }

    /** Revokes the key [keyId], proven by a key of the account: the key itself. */
    suspend fun revokeKey(serverUrl: String, key: String, keyId: String): HttpResponse =
        client.delete(komgaUrl(serverUrl, "api", "v2", "users", "me", "api-keys", keyId)) {
            header(ApiKeyHeader, key)
        }
}

/** What a Komga profile asks of its server about its own account, with its key (the authenticated client's). */
internal class KomgaAccountApi(private val client: HttpClient) {
    suspend fun account(serverUrl: String): UserDto =
        client.get(komgaUrl(serverUrl, "api", "v2", "users", "me")).bodyOrThrow()
}
