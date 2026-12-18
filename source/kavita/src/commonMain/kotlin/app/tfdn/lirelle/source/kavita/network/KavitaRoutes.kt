package app.tfdn.lirelle.source.kavita.network

import app.tfdn.lirelle.source.kavita.network.dto.AuthKeyRequest
import app.tfdn.lirelle.source.kavita.network.dto.KavitaUserDto
import app.tfdn.lirelle.source.kavita.network.dto.LoginRequest
import io.ktor.client.HttpClient
import io.ktor.client.request.accept
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType

/** The header a key goes in, on every route. */
internal const val ApiKeyHeader = "x-api-key"

/**
 * The cookie that carries a session in a browser: what a provider's sign-in leaves in the WebView. A long one is
 * cut in pieces, each named after it (`.AspNetCore.CookiesC1`, `.AspNetCore.CookiesC2`…).
 */
internal const val SessionCookie = ".AspNetCore.Cookies"

/** The health route, from the server's address: what the probe asks first. */
internal const val HealthRoute = "api/Health"

/** Where a provider's sign-in begins, from the server's address: a page, not a route of the API. */
internal const val ProviderSignInPage = "oidc/login"

/**
 * What is asked of a Kavita server without a profile: what tells it from another server, and signing in — the
 * account read, a key made with the session the sign-in opened, the account's keys listed, a key deleted. Answers
 * come with their status ([HttpResponse]), which says as much as their body; the two public ones are streamed so
 * whoever asks reads within a bound.
 */
class KavitaPublicApi(private val client: HttpClient) {

    /**
     * Public: the plain text `Ok`. Streamed so whoever asks reads as much as an honest answer is long ([textUpTo]),
     * and never buffers a large non-Kavita page whole in memory. Explicitly requests `text/plain` so Ktor's
     * `ContentNegotiation` `Accept: application/json` does not cause ASP.NET Core to return a JSON-quoted `"Ok"`.
     */
    suspend fun <T> streamHealth(serverUrl: String, block: suspend (HttpResponse) -> T): T =
        client.prepareGet(kavitaUrl(serverUrl, "api", "Health")) {
            accept(ContentType.Text.Plain)
        }.execute(block)

    /**
     * Public, answered even when no provider is set up: `{enabled, disablePasswordAuthentication, providerName}`.
     * Streamed so whoever asks reads it within its bound ([textUpTo]).
     */
    suspend fun <T> streamOidcSettings(serverUrl: String, block: suspend (HttpResponse) -> T): T =
        client.prepareGet(kavitaUrl(serverUrl, "api", "Settings", "oidc")).execute(block)

    /**
     * Opens a session with a password: the account, with the session's tokens. The password is in the body: the
     * sign-in's client sends it to no other server ([kavitaSignInClient]).
     */
    internal suspend fun login(serverUrl: String, request: LoginRequest): HttpResponse =
        client.post(kavitaUrl(serverUrl, "api", "Account", "login")) {
            contentType(ContentType.Application.Json)
            setBody(request)
        }

    /** The account of a key, or of a provider's session in its cookie. A header left null is not sent. */
    suspend fun account(serverUrl: String, key: String?, cookie: String?): HttpResponse =
        client.get(kavitaUrl(serverUrl, "api", "Account")) {
            key?.let { header(ApiKeyHeader, it) }
            cookie?.let { header(HttpHeaders.Cookie, it) }
        }

    /** Makes a key with a session: a password's, in [authorization], or a provider's, in its [cookie]. */
    internal suspend fun createKey(
        serverUrl: String,
        authorization: String?,
        cookie: String?,
        request: AuthKeyRequest,
    ): HttpResponse = client.post(kavitaUrl(serverUrl, "api", "Account", "create-auth-key")) {
        authorization?.let { header(HttpHeaders.Authorization, it) }
        cookie?.let { header(HttpHeaders.Cookie, it) }
        contentType(ContentType.Application.Json)
        setBody(request)
    }

    /** Every key of the account, each in clear. */
    suspend fun keys(serverUrl: String, key: String): HttpResponse =
        client.get(kavitaUrl(serverUrl, "api", "Account", "auth-keys")) {
            header(ApiKeyHeader, key)
        }

    /** Deletes the key [keyId], proven by [key], a key of the account. */
    suspend fun deleteKey(serverUrl: String, key: String, keyId: String): HttpResponse =
        client.delete(kavitaUrl(serverUrl, "api", "Account", "auth-key")) {
            header(ApiKeyHeader, key)
            parameter("authKeyId", keyId)
        }
}

/** What a Kavita profile asks of its server about its own account, with its key (the authenticated client's). */
class KavitaAccountApi(private val client: HttpClient) {
    internal suspend fun account(serverUrl: String): KavitaUserDto =
        client.get(kavitaUrl(serverUrl, "api", "Account")).bodyOrThrow()
}
