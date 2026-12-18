package app.tfdn.lirelle.source.komga.network

import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.network.DefaultKtorJson
import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.call.body
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import io.ktor.http.isSuccess
import io.ktor.serialization.ContentConvertException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * How Komga's answers are read: a field it adds later is ignored (its answers grow, `notableEntities` came in
 * 1.29.0), and a null it leaves out is no error.
 */
internal val KomgaJson: Json = DefaultKtorJson

/**
 * Builds an absolute URL from a normalised Komga [serverUrl] (without trailing slash, keeping any base path such as
 * `https://host/komga`) and [pathSegments] (each segment percent-encoded).
 */
internal fun komgaUrl(serverUrl: String, vararg pathSegments: String): String =
    URLBuilder(serverUrl).apply {
        appendPathSegments(pathSegments.toList(), encodeSlash = true)
    }.buildString()

/** The address of the whole file of [fileId] on [serverUrl] (base path kept). */
internal fun bookFileUrl(serverUrl: String, fileId: FileId): String =
    komgaUrl(serverUrl, "api", "v1", "books", fileId.value, "file")

/**
 * Returns the deserialised body of a 2xx answer, or throws [KomgaHttpException] for any non-2xx or empty 204 answer.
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
    if (!status.isSuccess() || status == HttpStatusCode.NoContent) throw KomgaHttpException(status.value)
}
