package app.tfdn.lirelle.core.downloads.di

import app.tfdn.lirelle.core.downloads.offline.KeptImageFetcher
import app.tfdn.lirelle.core.downloads.offline.replaceWith
import app.tfdn.lirelle.core.downloads.store.DownloadFolders
import app.tfdn.lirelle.core.network.IosSessionAuthorizer
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.network.newIosAuthenticatedKtorClient
import app.tfdn.lirelle.core.session.profile.ProfileCloser
import app.tfdn.lirelle.core.session.profile.ProfileScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.IntoSet
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.IOException
import okio.Path
import okio.buffer
import okio.use

private const val ImageBlockBytes = 16 * 1024

/**
 * iOS [KeptImageFetcher] backed by an authenticated Ktor Darwin client with no JSON `Accept` header
 * (so Komga serves binary cover images instead of returning HTTP 406).
 */
class IosKeptImageFetcher(private val client: HttpClient) : KeptImageFetcher {

    override suspend fun fetchInto(url: String, target: Path, folders: DownloadFolders): Boolean =
        target.replaceWith(folders) { part ->
            try {
                client.prepareGet(url).execute { response ->
                    if (!response.status.isSuccess()) return@execute false
                    val channel = response.bodyAsChannel()
                    val block = ByteArray(ImageBlockBytes)
                    folders.fileSystem.sink(part).buffer().use { sink ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = channel.readAvailable(block)
                            if (read < 0) break
                            sink.write(block, 0, read)
                        }
                        sink.flush()
                    }
                    true
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                false
            } catch (_: IllegalArgumentException) {
                false
            }
        }

    fun close() {
        client.close()
    }
}

/** iOS-specific offline download bindings: authenticated Ktor cover fetcher closed when the profile closes. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object DownloadsOfflinePlatformModule {

    @Provides
    @SingleIn(ProfileScope::class)
    fun iosKeptImageFetcher(
        agent: UserAgent,
        authorizer: IosSessionAuthorizer,
    ): IosKeptImageFetcher = IosKeptImageFetcher(
        newIosAuthenticatedKtorClient(agent = agent, authorizer = authorizer, json = null),
    )

    @Provides
    @IntoSet
    fun closeKeptImageFetcher(fetcher: IosKeptImageFetcher): ProfileCloser = ProfileCloser { fetcher.close() }
}

@ContributesTo(ProfileScope::class)
interface DownloadsOfflinePlatformBindings {

    @Binds
    fun keptImageFetcher(fetcher: IosKeptImageFetcher): KeptImageFetcher
}
