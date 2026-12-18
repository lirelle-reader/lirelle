package app.tfdn.lirelle.source.audiobookshelf.network

import app.tfdn.lirelle.core.network.newKtorClient
import app.tfdn.lirelle.source.audiobookshelf.network.dto.AbsLoginRequest
import app.tfdn.lirelle.source.audiobookshelf.network.dto.AbsUserDto
import io.ktor.client.HttpClient
import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.ContentConvertException
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readBuffer
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/** How Audiobookshelf's answers are read: a field it adds later, and the many the app does not read, are ignored. */
internal val AbsJson: Json = Json { ignoreUnknownKeys = true }

/**
 * Builds an absolute URL from a normalised Audiobookshelf [serverUrl] (without trailing slash, keeping any base path
 * such as `https://host/audiobookshelf`) and [pathSegments] (each segment percent-encoded).
 */
internal fun absUrl(serverUrl: String, vararg pathSegments: String): String =
    URLBuilder(serverUrl).apply {
        appendPathSegments(pathSegments.toList(), encodeSlash = true)
    }.buildString()

/**
 * What is asked of an Audiobookshelf server without a profile: what tells it from another server and how it signs
 * in, a sign-in, and the end of a session. Answers come with their status ([HttpResponse]), which says as much as
 * their body.
 */
internal class AbsPublicApi(private val client: HttpClient) {

    /**
     * Public: `{app, serverVersion, authMethods, authFormData…}`. Streamed so whoever asks reads it within a bound
     * ([textUpTo]), and never buffers a large non-Audiobookshelf page whole in memory.
     */
    suspend fun <T> streamStatus(serverUrl: String, block: suspend (HttpResponse) -> T): T =
        client.prepareGet(absUrl(serverUrl, StatusRoute)).execute(block)

    /**
     * Opens a session with a password, the tokens in the answer. The password is in the body: the sign-in's client
     * sends it to no other server ([absSignInClient]).
     */
    suspend fun login(serverUrl: String, request: AbsLoginRequest): HttpResponse =
        client.post(absUrl(serverUrl, LoginRoute)) {
            header(ReturnTokensHeader, "true")
            contentType(ContentType.Application.Json)
            setBody(request)
        }

    /** Closes the session of [refreshToken] on the server. */
    suspend fun logout(serverUrl: String, refreshToken: String): HttpResponse =
        client.post(absUrl(serverUrl, LogoutRoute)) {
            header(RefreshTokenHeader, refreshToken)
        }

    /**
     * Renews the session of [refreshToken]: the new pair in the answer, the refresh token sent then refused (at
     * once below 2.35, after a grace of ten minutes from it). Only [AbsTokenRefresher] asks it.
     */
    suspend fun refresh(serverUrl: String, refreshToken: String): HttpResponse =
        client.post(absUrl(serverUrl, "auth", "refresh")) {
            header(RefreshTokenHeader, refreshToken)
        }
}

/** What is asked of an Audiobookshelf server about the account its access token proves. */
class AbsAccountApi(private val client: HttpClient) {

    /** The account: its id, its username and its permissions. */
    internal suspend fun me(serverUrl: String): AbsUserDto =
        client.get(absUrl(serverUrl, "api", "me")).bodyOrThrow()
}

/**
 * What Audiobookshelf's sign-in asks of its servers, through the sign-in's client made from the public one
 * ([publicClient]): the agent of the app on every request, and nothing that proves an account along a redirect to
 * another server.
 */
internal fun absPublicApi(publicClient: OkHttpClient): AbsPublicApi =
    AbsPublicApi(newKtorClient(absSignInClient(publicClient), AbsJson, delegateRedirectsToOkHttp = true))

/**
 * The text of this channel when it is no longer than [most] bytes; null when it is longer. No more than [most] + 1
 * bytes are read from the network.
 */
internal suspend fun ByteReadChannel.textUpTo(most: Long): String? {
    val bytes = readBuffer(most + 1).readByteArray()
    closedCause?.let { throw it }
    return if (bytes.size > most) null else bytes.decodeToString()
}

/**
 * Returns the deserialised body of a 2xx answer, or throws [AbsHttpException] for any non-2xx or empty 204 answer.
 * What a refusal says in its body is never read into an error.
 */
internal suspend inline fun <reified T> HttpResponse.bodyOrThrow(): T {
    ensureSuccessBody()
    return try {
        body()
    } catch (failure: ContentConvertException) {
        throw SerializationException("Unexpected response body", failure)
    } catch (failure: NoTransformationFoundException) {
        throw SerializationException("Unexpected response content type", failure)
    }
}

@PublishedApi
internal fun HttpResponse.ensureSuccessBody() {
    if (!status.isSuccess() || status == HttpStatusCode.NoContent) throw AbsHttpException(status.value)
}

/** Throws [AbsHttpException] when the status is not 2xx, without reading the body. */
internal fun HttpResponse.ensureSuccess() {
    if (!status.isSuccess()) throw AbsHttpException(status.value)
}
