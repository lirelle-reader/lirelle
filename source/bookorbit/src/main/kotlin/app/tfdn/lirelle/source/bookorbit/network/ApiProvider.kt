package app.tfdn.lirelle.source.bookorbit.network

import app.tfdn.lirelle.core.ids.platform.PlatformConcurrentMap
import app.tfdn.lirelle.core.network.newKtorClient
import io.ktor.client.HttpClient
import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import io.ktor.http.isSuccess
import io.ktor.serialization.ContentConvertException
import io.ktor.utils.io.readBuffer
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okio.IOException

/** No honest error body from BookOrbit is longer; the rest of a longer one is not read. */
internal const val MaxErrorBodyBytes = 64L * 1024

/** A non-2xx HTTP answer from BookOrbit, carrying its status [code] and bounded [rawBody] for [ErrorMapper]. */
internal class BookOrbitHttpException(
    val code: Int,
    val rawBody: String? = null,
    message: String = "HTTP $code",
) : Exception(message)

/**
 * Builds an absolute BookOrbit API URL from a normalised [serverUrl] (without trailing slash, keeping any base path
 * such as `https://host/bookorbit`) and [pathSegments] under `/api/v1/` (each segment percent-encoded).
 */
internal fun bookOrbitUrl(serverUrl: String, vararg pathSegments: String): String =
    URLBuilder(serverUrl).apply {
        appendPathSegments(listOf("api", "v1") + pathSegments, encodeSlash = true)
    }.buildString()

/** Adds a query parameter only when [value] is non-null: BookOrbit rejects unknown or null parameters with 400. */
internal fun HttpRequestBuilder.optionalParameter(name: String, value: Any?) {
    if (value != null) parameter(name, value)
}

/**
 * Reads up to [MaxErrorBodyBytes] of a response body as UTF-8 text, swallowing I/O failures to null so error mapping
 * never masks the HTTP status with a secondary read error.
 */
internal suspend fun HttpResponse.readErrorBody(): String? = try {
    bodyAsChannel().readBuffer(MaxErrorBodyBytes).readByteArray().decodeToString()
} catch (_: IOException) {
    null
}

/**
 * Returns the deserialised body of a 2xx answer, or throws [BookOrbitHttpException] carrying the bounded error body
 * for any non-2xx or empty 204 answer.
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
internal suspend fun HttpResponse.ensureSuccessBody() {
    if (!status.isSuccess() || status == HttpStatusCode.NoContent) {
        throw BookOrbitHttpException(status.value, readErrorBody())
    }
}

/** Throws [BookOrbitHttpException] carrying the bounded error body when the status is not 2xx. */
internal suspend fun HttpResponse.ensureSuccess() {
    if (!status.isSuccess()) {
        throw BookOrbitHttpException(status.value, readErrorBody())
    }
}

/**
 * Builds a Ktor-backed API service for a given server. The server address is chosen at runtime,
 * so the instance cannot be created once at startup. Instances are cached per address, sharing one
 * Ktor [HttpClient] backed by [client].
 *
 * When [delegateRedirectsToOkHttp] is `true` (the default for authenticated and token-refresh clients),
 * OkHttp follows redirects so its auth interceptors guard credentials across hops. When `false` (used for
 * [BookOrbitProbe]), OkHttp redirects are disabled so Ktor follows them and updates `response.request.url`
 * to the final answering address.
 */
class ApiProvider<T : Any> internal constructor(
    client: OkHttpClient,
    json: Json = ApiJson,
    delegateRedirectsToOkHttp: Boolean = true,
    private val create: (HttpClient, String) -> T,
) {
    private val httpClient: HttpClient = newKtorClient(
        okHttp = if (delegateRedirectsToOkHttp) {
            client
        } else {
            client.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        },
        json = json,
        followRedirects = true,
        delegateRedirectsToOkHttp = delegateRedirectsToOkHttp,
    )
    private val cache = PlatformConcurrentMap<String, T>()

    /** [serverUrl] is a normalised address without trailing slash. */
    fun forServer(serverUrl: String): T = cache.getOrPut(serverUrl) {
        create(httpClient, serverUrl)
    }
}
