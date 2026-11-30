package app.tfdn.lirelle.source.komga.network

import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.network.AccountPictures
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.Response

private val DefaultPatience = 5.minutes

/** The route of a book's whole file, by the end of its path (a server may be served under a path of its own). */
private val WholeFilePath = Regex(".*/api/v1/books/[^/]+/file")

/** Komga gives an account no picture: the profile's avatar is its initial. */
internal object KomgaAccountPictures : AccountPictures {
    override fun pictureUrl(server: String, avatarUrl: String): HttpUrl? = null
}

/** The address of the whole file of [fileId] on [serverUrl] (base path kept). */
internal fun bookFileUrl(serverUrl: String, fileId: FileId): String =
    serverUrl.toHttpUrl().newBuilder()
        .addPathSegments("api/v1/books")
        .addPathSegment(fileId.value)
        .addPathSegment("file")
        .build()
        .toString()

/**
 * Waits longer for the bytes of a book's whole file (`GET api/v1/books/:id/file`, an EPUB or a PDF, which can run to
 * tens of megabytes) than for an ordinary answer. Komga's long transfers
 * ([app.tfdn.lirelle.core.network.di.LongTransfer]) are told by their path ([WholeFilePath]).
 */
internal class KomgaFilePatience(private val patience: Duration = DefaultPatience) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        if (!WholeFilePath.matches(chain.request().url.encodedPath)) return chain.proceed(chain.request())
        val millis = patience.inWholeMilliseconds.toInt()
        return chain.withReadTimeout(millis, TimeUnit.MILLISECONDS).proceed(chain.request())
    }
}
