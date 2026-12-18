package app.tfdn.lirelle.source.audiobookshelf.network

import app.tfdn.lirelle.core.network.newKtorClient
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import okhttp3.OkHttpClient

/**
 * A sign-in through an Audiobookshelf server's identity provider, as the app makes it: the first call, whose
 * redirect is the provider's page, and the exchange of the code the provider gave. Through a client that follows no
 * redirect ([absOidcApi]): the first call's is the browser's to open, and the exchange's is a failure.
 */
internal class AbsOidcApi(private val client: HttpClient) {

    /**
     * Begins the sign-in, returning to [returnAddress] with [state]: a 302 to the provider's page, with the cookies
     * of the sign-in's session, when the server allows that address; a 400 otherwise.
     */
    suspend fun begin(
        serverUrl: String,
        codeChallenge: String,
        returnAddress: String,
        state: String,
    ): HttpResponse = client.get(absUrl(serverUrl, "auth", "openid")) {
        parameter("response_type", "code")
        parameter("code_challenge", codeChallenge)
        parameter("code_challenge_method", "S256")
        parameter("redirect_uri", returnAddress)
        parameter("state", state)
    }

    /**
     * Exchanges [code] for the session, with the [cookies] of the first call: the same answer as a password sign-in
     * on success; a redirect to the server's web sign-in page when the exchange fails; 400 when the sign-in's session
     * is gone.
     */
    suspend fun exchange(
        serverUrl: String,
        state: String,
        code: String,
        codeVerifier: String,
        cookies: String?,
    ): HttpResponse = client.get(absUrl(serverUrl, "auth", "openid", "callback")) {
        parameter("state", state)
        parameter("code", code)
        parameter("code_verifier", codeVerifier)
        cookies?.let { header(HttpHeaders.Cookie, it) }
    }
}

/**
 * The OkHttp client of a sign-in through the provider, made from the sign-in's ([absSignInClient]): it follows no
 * redirect, on either call. The first call's leads to the provider's page, which the browser opens with its own
 * cookies; the exchange's leads to the server's web sign-in page, and means the exchange failed. Nor does OkHttp
 * send either again after a connection failure (`retryOnConnectionFailure`): a code is good for one exchange, which
 * a replay would spend — on a sign-in that then fails — and the first call opens a sign-in's session on the server.
 */
internal fun absOidcClient(publicClient: OkHttpClient): OkHttpClient = absSignInClient(publicClient).newBuilder()
    .followRedirects(false)
    .followSslRedirects(false)
    .retryOnConnectionFailure(false)
    .build()

/** The provider sign-in API backed by [absOidcClient], with redirects disabled in both OkHttp and Ktor. */
internal fun absOidcApi(publicClient: OkHttpClient): AbsOidcApi = AbsOidcApi(
    newKtorClient(absOidcClient(publicClient), AbsJson, followRedirects = false, delegateRedirectsToOkHttp = true),
)
