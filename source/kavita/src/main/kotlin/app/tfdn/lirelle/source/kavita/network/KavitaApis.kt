package app.tfdn.lirelle.source.kavita.network

import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.call.body
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import io.ktor.http.isSuccess
import io.ktor.serialization.ContentConvertException
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readBuffer
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * How Kavita's answers are read, and its requests written: a field it adds later is ignored, and a null the app
 * sends is written as Kavita's own page writes it (a key that never expires).
 */
internal val KavitaJson: Json = Json { ignoreUnknownKeys = true }

/**
 * Builds an absolute URL from a normalised Kavita [serverUrl] (without trailing slash, keeping any base path such as
 * `https://host/kavita`) and [pathSegments] (each segment percent-encoded).
 */
internal fun kavitaUrl(serverUrl: String, vararg pathSegments: String): String =
    URLBuilder(serverUrl).apply {
        appendPathSegments(pathSegments.toList(), encodeSlash = true)
    }.buildString()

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
 * Returns the deserialised body of a 2xx answer, or throws [KavitaHttpException] for any non-2xx or empty 204 answer.
 * What a refusal of Kavita's says in its body may be a stack trace, and is never read into an error.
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
    if (!status.isSuccess() || status == HttpStatusCode.NoContent) throw KavitaHttpException(status.value)
}
