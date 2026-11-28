package app.tfdn.lirelle.source.audiobookshelf.network

import app.tfdn.lirelle.core.network.AccountPictures
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response

private val DefaultPatience = 5.minutes

/** The route of an item's audio file, by the end of its path: a server may be served under a path of its own. */
private val AudioFilePath = Regex(".*/api/items/[^/]+/file/[^/]+")

/** An Audiobookshelf account has no picture the app shows: the profile's avatar is its initial. */
internal object AbsAccountPictures : AccountPictures {
    override fun pictureUrl(server: String, avatarUrl: String): HttpUrl? = null
}

/**
 * Waits longer for the bytes of an audio file than for an ordinary answer: Audiobookshelf's long transfers
 * ([app.tfdn.lirelle.core.network.di.LongTransfer]), told by their path (`api/items/:id/file/:ino`). A file is
 * streamed by ranges while the player plays it, and a slow server, or a transfer that stalls for a moment, goes on
 * instead of being cut, as BookOrbit's and Kavita's files do. The item, the progress and the rest are ordinary
 * answers.
 */
internal class AbsFilePatience(private val patience: Duration = DefaultPatience) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        if (!AudioFilePath.matches(chain.request().url.encodedPath)) return chain.proceed(chain.request())
        val millis = patience.inWholeMilliseconds.toInt()
        return chain.withReadTimeout(millis, TimeUnit.MILLISECONDS).proceed(chain.request())
    }
}
